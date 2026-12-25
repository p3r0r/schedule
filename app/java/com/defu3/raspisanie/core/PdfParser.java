package com.defu3.raspisanie.core;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Разбираю текст, вытащенный из PDF, в "группа -> пары".
//
// У колледжа вёрстка непостоянная:
//  - в понедельник название группы стоит в одной строке со временем "Разговоров о важном",
//    то есть ПЕРЕД парами ("КСК-4 08.30-09.00 ...");
//  - в остальные дни группа прилипает ко ВТОРОЙ паре, то есть ПОСЛЕ первой.
// Поэтому иду по строкам, блок группы начинаю по паре "1." или по строке, где группа
// стоит перед первой парой, а название, встреченное внутри блока, привязываю к блоку.

public final class PdfParser {
    // Буквенные группы колледжа. Если появятся новые специальности — добавить сюда же.
    private static final String PREFIXES = "КСК|ОП|ИС";
    private static final String GROUP_CORE =
            "(?:" + PREFIXES + ")[\\s-]*\\d+(?:\\.\\d+)?|(?:[1-9]\\d{1,2})(?:\\.\\d+)?";
    private static final Pattern GROUP = Pattern.compile(
            "^(" + GROUP_CORE + ")(?:\\s+(.*))?$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    // Номер пары — только 1..9, иначе строка времени "08.30-09.00" была бы парой 8.
    private static final Pattern PAIR = Pattern.compile("^([1-9])[.)]\\s*(.*)$");
    private static final Pattern PAIR_WORD = Pattern.compile(
            "^([1-9])\\s*пара\\s+(.*)$", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    // Заголовки шапки, которые не относятся ни к одной группе.
    private static final Pattern SKIP = Pattern.compile(
            "^(?:\\d+\\s*курс\\b.*|Группа\\s*(?:№|пары|дисциплина).*|Группа\\s*$|"
                    + "№\\s*пары.*|Дисциплина.*|Преподаватель.*|Кабинет.*|"
                    + "Утверждаю.*|Директор.*|Согласовано.*|Заместитель.*|_+.*|РАСПИСАНИЕ.*|НА\\s+\\d.*|"
                    + "[.\\-–—\\s]+)$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    // "Иванова И.И." и номер кабинета/спортзал.
    private static final Pattern TEACHER = Pattern.compile(
            "[А-ЯЁ][а-яё]+(?:-[А-ЯЁ][а-яё]+)?\\s+[А-ЯЁ]\\.\\s?[А-ЯЁ]\\.");
    private static final Pattern ROOM = Pattern.compile(
            "\\d+|Спорт\\.?\\s*зал|Чит\\.?\\s*зал", Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);
    private static final Pattern TRAILING_ROOM = Pattern.compile(
            "(?<![\\d.])(\\d{1,3}|Спорт\\.?\\s*зал|Чит\\.?\\s*зал)\\s*$",
            Pattern.CASE_INSENSITIVE | Pattern.UNICODE_CASE);

    private static final String TALKS = "разговоры о важном";

    private PdfParser() { }

    public static Map<String, Model.Day> parse(String text) {
        Map<String, Model.Day> result = new LinkedHashMap<String, Model.Day>();
        if (text == null) return result;
        String[] lines = text.replace('\r', '\n').split("\n");
        Model.Day current = null;
        String pending = null; // название группы, относящееся к следующему блоку

        for (int i = 0; i < lines.length; i++) {
            String line = lines[i].replace('\u00A0', ' ').trim();
            if (line.isEmpty() || SKIP.matcher(line).matches()) continue;

            // 1) Строка начинается с названия группы.
            Matcher g = GROUP.matcher(line);
            if (g.matches() && realGroup(g.group(1), g.group(2), next(lines, i))) {
                String group = canonical(g.group(1));
                String rest = g.group(2) == null ? "" : g.group(2).trim();
                Matcher p = pair(rest);
                if (p != null) {
                    if ("1".equals(p.group(1))) {            // "ОП-1 1. ..." в одной строке
                        current = block(result, group);
                        pending = null;
                    } else if (current == null || (current.group != null && !current.group.equals(group))) {
                        current = block(result, group);        // "10 2. Химия ..."
                    } else {
                        assign(result, current, group);
                    }
                    add(current, p.group(1), p.group(2));
                    continue;
                }

                if (current != null && current.group == null) {
                    assign(result, current, group);           // группа блока, который уже начался
                    if (!rest.isEmpty()) cont(current, rest);
                } else {
                    pending = group;                          // группа следующего блока (понедельник)
                }
                continue;
            }

            // 2) Обычная пара "2. Математика ...".
            Matcher p = pair(line);
            if (p != null) {
                if ("1".equals(p.group(1))) {
                    current = block(result, pending);
                    pending = null;
                }
                if (current != null) add(current, p.group(1), p.group(2));
                continue;
            }

            // 3) Продолжение прошлой пары (второй преподаватель, кабинет).
            if (current != null) cont(current, line);
        }

        // "Разговоры о важном" в этот день есть у всех групп — ставлю всем.
        if (text.toLowerCase().contains(TALKS)) {
            for (Model.Day day : result.values()) day.talks = true;
        }
        return result;
    }

    // Предмет без преподавателя.
    public static String subject(Model.Lesson lesson) {
        return details(lesson)[0];
    }

    // Преподаватель и кабинет одной строкой.
    public static String teacher(Model.Lesson lesson) {
        return details(lesson)[1];
    }

    // Разделяю сырую строку пары на {предмет, преподаватель}.
    private static String[] details(Model.Lesson lesson) {
        String text = lesson.text.replaceAll("\\s+", " ").trim();
        if (text.isEmpty()) return new String[]{"", ""};

        List<int[]> found = new ArrayList<int[]>();
        Matcher m = TEACHER.matcher(text);
        while (m.find()) found.add(new int[]{m.start(), m.end()});
        if (found.isEmpty()) return new String[]{text, ""}; // нет преподавателя — всё предмет

        List<String> teachers = new ArrayList<String>();
        List<String> rooms = new ArrayList<String>();
        StringBuilder subject = new StringBuilder();
        boolean teacherFirst = found.get(0)[0] == 0;

        if (!teacherFirst) {
            String before = text.substring(0, found.get(0)[0]).trim();
            Matcher tail = TRAILING_ROOM.matcher(before);
            if (tail.find()) {
                rooms.add(tail.group(1).trim());
                before = before.substring(0, tail.start()).trim();
            }
            subject.append(before);
        }

        for (int i = 0; i < found.size(); i++) {
            teachers.add(text.substring(found.get(i)[0], found.get(i)[1]));
            int end = (i + 1 < found.size()) ? found.get(i + 1)[0] : text.length();
            String segment = text.substring(found.get(i)[1], end).replace("/", " ").trim();

            // Достаю кабинеты и убираю их из хвоста предмета.
            List<String> segRooms = new ArrayList<String>();
            Matcher rm = ROOM.matcher(segment);
            StringBuffer clean = new StringBuffer();
            while (rm.find()) {
                segRooms.add(rm.group().trim());
                rm.appendReplacement(clean, " ");
            }
            rm.appendTail(clean);
            String leftover = clean.toString().replaceAll("\\s+", " ").trim();

            if (i == 0 && teacherFirst) {
                subject.append(leftover);
            } else if (!leftover.isEmpty()) {
                if (subject.length() > 0) subject.append(' ');
                subject.append(leftover);
            }
            rooms.addAll(segRooms);
        }

        // Выравниваю списки: кабинетов должно быть столько же, сколько преподавателей.
        if (rooms.isEmpty()) rooms.add("");
        if (rooms.size() == 1 && teachers.size() > 1) {
            String room = rooms.get(0);
            rooms.clear();
            for (int i = 0; i < teachers.size(); i++) rooms.add(room);
        } else {
            while (rooms.size() < teachers.size()) rooms.add("");
            for (int i = 0; i < rooms.size(); i++) {
                if (rooms.get(i).isEmpty()) {
                    if (i > 0 && !rooms.get(i - 1).isEmpty()) rooms.set(i, rooms.get(i - 1));
                    else if (i + 1 < rooms.size() && !rooms.get(i + 1).isEmpty()) rooms.set(i, rooms.get(i + 1));
                }
            }
        }

        boolean sameRoom = true;
        for (int i = 1; i < rooms.size() && i < teachers.size(); i++) {
            if (!rooms.get(i).equals(rooms.get(0))) {
                sameRoom = false;
                break;
            }
        }

        StringBuilder who = new StringBuilder();
        if (sameRoom) {
            for (int i = 0; i < teachers.size(); i++) {
                if (i > 0) who.append(", ");
                who.append(teachers.get(i));
            }
            if (!rooms.get(0).isEmpty()) who.append(", каб. ").append(rooms.get(0));
        } else {
            for (int i = 0; i < teachers.size(); i++) {
                if (i > 0) who.append("; ");
                who.append(teachers.get(i));
                if (i < rooms.size() && !rooms.get(i).isEmpty()) who.append(", каб. ").append(rooms.get(i));
            }
        }

        String cleanSubject = subject.toString().replaceAll("\\s+", " ").trim();
        // в DOCX в ячейку иногда попадает разделитель таблицы ". - ."
        cleanSubject = cleanSubject.replaceAll("(?:\\s+[.\\-–—])+\\s*$", "").trim();
        if (cleanSubject.isEmpty()) cleanSubject = text;
        return new String[]{cleanSubject, who.toString().trim()};
    }

    private static Matcher pair(String line) {
        Matcher p = PAIR.matcher(line);
        if (p.matches()) return p;
        p = PAIR_WORD.matcher(line);
        return p.matches() ? p : null;
    }

    private static Model.Day block(Map<String, Model.Day> result, String group) {
        if (group == null || group.isEmpty()) return new Model.Day();
        Model.Day existing = result.get(group);
        if (existing != null) return existing;
        Model.Day day = new Model.Day();
        day.group = group;
        result.put(group, day);
        return day;
    }

    private static void assign(Map<String, Model.Day> result, Model.Day day, String group) {
        if (day.group == null) {
            day.group = group;
            if (!result.containsKey(group)) result.put(group, day);
        }
    }

    private static void add(Model.Day day, String number, String text) {
        Model.Lesson lesson = new Model.Lesson();
        lesson.number = Integer.parseInt(number);
        lesson.text = text == null ? "" : text.trim();
        day.lessons.add(lesson);
    }

    private static void cont(Model.Day day, String line) {
        if (day.lessons.isEmpty()) return;
        if (line.toLowerCase().contains(TALKS)) return; // время "Разговоров" в пару не пишем
        Model.Lesson last = day.lessons.get(day.lessons.size() - 1);
        last.text = (last.text + " " + line).trim();
    }

    // Отличить настоящее название группы от одинокого числа-кабинета:
    // "42 08.30-09.00 ..." — это группа, а строка "222" без текста — номер кабинета.
    private static boolean realGroup(String rawGroup, String rest, String nextLine) {
        boolean letters = false;
        for (int i = 0; i < rawGroup.length(); i++) {
            if (Character.isLetter(rawGroup.charAt(i))) {
                letters = true;
                break;
            }
        }
        if (letters) return true;
        if (rest != null && !rest.trim().isEmpty()) {
            String lower = rest.toLowerCase();
            return !lower.matches("^(?:каб|ауд|корп|этаж|спорт|чит|зал)\\b.*");
        }
        if (nextLine == null) return false;
        String next = nextLine.trim();
        String lower = next.toLowerCase();
        return lower.contains(TALKS)
                || lower.matches(".*\\b\\d{1,2}[.:]\\d{2}\\s*[-–—].*")
                || PAIR.matcher(next).matches();
    }

    private static String next(String[] lines, int index) {
        for (int i = index + 1; i < lines.length; i++) {
            String v = lines[i].replace('\u00A0', ' ').trim();
            if (!v.isEmpty()) return v;
        }
        return null;
    }

    // "КСК 3" -> "КСК-3", "оп-4" -> "ОП-4"; числовые не трогаю ("22.1" остаётся "22.1").
    private static String canonical(String g) {
        String up = g.toUpperCase().replaceAll("\\s+", " ").trim();
        Matcher m = Pattern.compile("^(" + PREFIXES + ")\\s*-?\\s*(\\d+(?:\\.\\d+)?)$").matcher(up);
        if (m.matches()) return m.group(1) + "-" + m.group(2);
        return up;
    }
}
