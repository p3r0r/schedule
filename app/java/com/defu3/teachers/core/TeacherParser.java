package com.defu3.teachers.core;

import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Расписание преподавателей из тех же ежедневных документов, что и у студентов.
// Для DOCX читаю таблицы напрямую (Группа | № пары | Дисциплина | Преподаватель | Кабинет),
// для PDF — собираю из уже разобранных по группам пар (PdfParser).
public final class TeacherParser {
    private static final Pattern NAME = Pattern.compile(
            "([А-ЯЁ][а-яё]+(?:-[А-ЯЁ][а-яё]+)?)\\s+([А-ЯЁ])\\s*\\.?\\s*([А-ЯЁ])\\s*\\.?");
    private static final Pattern ROOM_TOKEN = Pattern.compile(
            "(?iu)спорт\\.?\\s*зал|чит\\.?\\s*зал|акт\\.?\\s*зал|рцп|с\\s*/?\\s*р|\\d+[а-яa-z]?");
    private static final Pattern RANGE = Pattern.compile("(\\d+)\\s*\\.?\\s*[-–—−]\\s*(\\d+)");
    private static final Pattern NUMBER = Pattern.compile("\\d+");
    private static final Pattern WHO_NAME = Pattern.compile(
            "[А-ЯЁ][а-яё]+(?:-[А-ЯЁ][а-яё]+)?\\s+[А-ЯЁ]\\.\\s*[А-ЯЁ]\\.?");
    private static final Pattern ROOM_AFTER = Pattern.compile("(?iu)каб\\.?\\s*([^;]+)");
    // «РЦП», «с/р», «Акт. зал» и т.п. в PDF иногда попадают в конец названия предмета.
    private static final Pattern SUBJ_ROOM = Pattern.compile(
            "(?iu)^(.*?)\\s+(рцп|акт\\.?\\s*зал|спорт\\.?\\s*зал|чит\\.?\\s*зал|с\\s*/?\\s*р)\\s*$");

    private TeacherParser() { }

    // DOCX: строки таблицы → преподаватель → список пар (номер, предмет, кабинет, группы).
    public static Map<String, List<Model.TeacherLesson>> fromDocx(byte[] bytes) {
        List<String[]> rows = DocxParser.tableRows(bytes);
        Collector out = new Collector();
        int cGroup = 0, cPair = 1, cSubject = 2, cTeacher = 3, cRoom = 4;
        String group = "";
        for (String[] cells : rows) {
            if (cells == null || cells.length == 0) continue;
            boolean any = false;
            for (String cell : cells) {
                if (!clean(cell).isEmpty()) {
                    any = true;
                    break;
                }
            }
            if (!any) continue;

            // Шапка таблицы повторяется перед каждым курсом — по ней и определяю номера колонок.
            int hGroup = findColumn(cells, "группа");
            int hTeacher = findColumn(cells, "преподаватель");
            if (hGroup >= 0 && hTeacher >= 0) {
                cGroup = hGroup;
                cTeacher = hTeacher;
                int hPair = findColumn(cells, "пары");
                int hSubject = findColumn(cells, "дисциплина");
                int hRoom = findColumn(cells, "кабинет");
                cPair = hPair >= 0 ? hPair : 1;
                cSubject = hSubject >= 0 ? hSubject : 2;
                cRoom = hRoom >= 0 ? hRoom : 4;
                continue;
            }

            if (cells.length < 5 || cRoom >= cells.length) continue;
            String g = clean(cells[cGroup]);
            if (!g.isEmpty()) group = canonicalGroup(g);
            String subject = clean(cells[cSubject]);
            String teacherCell = clean(cells[cTeacher]);
            String roomCell = clean(cells[cRoom]);
            if (group.isEmpty() || subject.isEmpty() || teacherCell.isEmpty()) continue;
            List<Integer> numbers = parseNumbers(cells[cPair]);
            if (numbers.isEmpty()) continue;
            List<String> teachers = splitTeachers(teacherCell);
            if (teachers.isEmpty()) continue;
            List<String> rooms = splitRooms(roomCell);
            for (int i = 0; i < teachers.size(); i++) {
                String room = roomFor(rooms, i, teachers.size());
                for (int n : numbers) out.add(teachers.get(i), n, subject, room, group);
            }
        }
        return out.finish();
    }

    // PDF-фолбэк: у нас уже есть группы с сырым текстом пар; вытаскиваю из него препода и кабинет.
    public static Map<String, List<Model.TeacherLesson>> fromGroups(Map<String, Model.Day> days) {
        Collector out = new Collector();
        if (days == null) return out.finish();
        for (Map.Entry<String, Model.Day> entry : days.entrySet()) {
            String group = canonicalGroup(entry.getKey());
            Model.Day day = entry.getValue();
            if (group.isEmpty() || day == null) continue;
            for (Model.Lesson lesson : day.lessons) {
                if (lesson.number < 1) continue;
                String subject = clean(PdfParser.subject(lesson));
                String who = clean(PdfParser.teacher(lesson));
                if (subject.isEmpty() || who.isEmpty()) continue;
                // «РЦП», «с/р» и «Акт. зал» иногда прилипают к предмету — вынимаю их в кабинет.
                String subjRoom = "";
                Matcher sm = SUBJ_ROOM.matcher(subject);
                if (sm.matches()) {
                    subject = clean(sm.group(1));
                    subjRoom = normalizeRoom(sm.group(2));
                }
                // Пояснение вроде «(по 1 часу)» — не часть названия предмета.
                subject = subject.replaceAll("(?iu)\\s*\\([^)]*час[^)]*\\)\\s*$", "").trim();
                if (subject.isEmpty()) continue;
                // PdfParser отдаёт «препод, каб. X» или «препод1, каб. X; препод2, каб. Y».
                for (String chunk : who.split(";")) {
                    String part = clean(chunk);
                    if (part.isEmpty()) continue;
                    List<String> names = new ArrayList<String>();
                    Matcher nm = WHO_NAME.matcher(part);
                    while (nm.find()) {
                        String name = canonicalTeacher(nm.group());
                        if (!name.isEmpty() && !names.contains(name)) names.add(name);
                    }
                    if (names.isEmpty()) continue;
                    String room = "";
                    Matcher rm = ROOM_AFTER.matcher(part);
                    if (rm.find()) room = normalizeRoom(rm.group(1));
                    if (room.isEmpty()) room = subjRoom;
                    for (String name : names) out.add(name, lesson.number, subject, room, group);
                }
            }
        }
        return out.finish();
    }

    // Как показывать кабинет в карточке пары: числовые — «каб. N», буквенные — как в документе.
    public static String roomLabel(String room) {
        if (room == null) return "";
        String r = room.trim();
        if (r.isEmpty()) return "";
        String low = r.toLowerCase(Locale.ROOT).replace('ё', 'е');
        String compact = low.replaceAll("\\s+", " ").trim();
        if (compact.matches("с\\s*/?\\s*р")) return "с/р";
        if (compact.equals("рцп")) return "РЦП";
        if (compact.matches("акт\\.?\\s*зал")) return "Акт. зал";
        if (compact.matches("спорт\\.?\\s*зал")) return "Спорт. зал";
        if (compact.matches("чит\\.?\\s*зал")) return "Чит. зал";
        if (Character.isDigit(r.charAt(0))) return "каб. " + r;
        return r;
    }

    // Привожу написание буквенных кабинетов к виду из документов.
    private static String normalizeRoom(String raw) {
        if (raw == null) return "";
        String r = raw.trim();
        if (r.isEmpty()) return "";
        String compact = r.toLowerCase(Locale.ROOT).replace('ё', 'е').replaceAll("\\s+", " ").trim();
        if (compact.matches("с\\s*/?\\s*р")) return "с/р";
        if (compact.equals("рцп")) return "РЦП";
        if (compact.matches("акт\\.?\\s*зал")) return "Акт. зал";
        if (compact.matches("спорт\\.?\\s*зал")) return "Спорт. зал";
        if (compact.matches("чит\\.?\\s*зал")) return "Чит. зал";
        return r;
    }

    private static List<Integer> parseNumbers(String cell) {
        List<Integer> nums = new ArrayList<Integer>();
        String s = clean(cell);
        if (s.isEmpty()) return nums;
        // «4. (по 1 часу)»: цифры из пояснений в скобках — не номер пары.
        s = s.replaceAll("\\([^)]*\\)", " ").trim();
        if (s.isEmpty()) return nums;
        Matcher r = RANGE.matcher(s);
        boolean range = false;
        while (r.find()) {
            // Диапазон должен стоять в самом начале ячейки (например «1-3» или «1.–3.»).
            if (!s.substring(0, r.start()).trim().isEmpty()) continue;
            try {
                int a = Integer.parseInt(r.group(1));
                int b = Integer.parseInt(r.group(2));
                if (a >= 1 && a <= 9 && b >= a && b <= 9) {
                    for (int n = a; n <= b; n++) if (!nums.contains(n)) nums.add(n);
                    range = true;
                }
            } catch (NumberFormatException ignored) { }
        }
        if (range) return nums;
        // Без диапазона берём только первый номер в начале ячейки: «4. (по 1 часу)» → 4.
        Matcher m = NUMBER.matcher(s);
        if (m.find() && s.substring(0, m.start()).trim().isEmpty()) {
            try {
                int n = Integer.parseInt(m.group());
                if (n >= 1 && n <= 9) nums.add(n);
            } catch (NumberFormatException ignored) { }
        }
        return nums;
    }

    private static List<String> splitTeachers(String raw) {
        List<String> out = new ArrayList<String>();
        String s = clean(raw);
        if (s.isEmpty() || s.equals("-") || s.equals("—") || s.equals("–")) return out;
        Matcher m = NAME.matcher(s);
        while (m.find()) addUnique(out, canonical(m.group(1), m.group(2), m.group(3)));
        if (!out.isEmpty()) return out;
        // Нестандартная запись — делю по разделителям и оставляю как есть.
        for (String part : s.split("[\\/;,]")) {
            String p = clean(part);
            if (p.isEmpty() || p.equals("-") || p.equals("—")) continue;
            Matcher mm = NAME.matcher(p);
            if (mm.find()) addUnique(out, canonical(mm.group(1), mm.group(2), mm.group(3)));
            else addUnique(out, p);
        }
        return out;
    }

    private static List<String> splitRooms(String raw) {
        List<String> out = new ArrayList<String>();
        String s = clean(raw);
        if (s.isEmpty() || s.equals("-") || s.equals("—")) return out;
        Matcher m = ROOM_TOKEN.matcher(s);
        while (m.find()) {
            String token = clean(m.group());
            if (!token.isEmpty()) out.add(token);
        }
        if (out.isEmpty()) out.add(s);
        return out;
    }

    // Кабинеты строки распределяю по преподавателям: один кабинет — всем, несколько — по порядку,
    // слитные цифры вроде «221222» делю на равные части.
    private static String roomFor(List<String> rooms, int index, int count) {
        if (rooms.isEmpty()) return "";
        if (rooms.size() == 1) {
            String only = rooms.get(0);
            if (count > 1 && only.matches("\\d+") && only.length() >= count * 2 && only.length() % count == 0) {
                int part = only.length() / count;
                return only.substring(index * part, (index + 1) * part);
            }
            return only;
        }
        if (index < rooms.size()) return rooms.get(index);
        return rooms.get(rooms.size() - 1);
    }

    // Опечатки в опубликованных расписаниях.
    public static final Map<String, String> ALIASES = Collections.singletonMap("Кнвзева Н.В.", "Князева Н.В.");

    private static String canonical(String surname, String first, String second) {
        String name = surname + " " + first.toUpperCase(Locale.ROOT) + "." + second.toUpperCase(Locale.ROOT) + ".";
        return ALIASES.getOrDefault(name, name);
    }

    public static String canonicalTeacher(String raw) {
        String s = clean(raw);
        Matcher m = NAME.matcher(s);
        if (m.find()) return canonical(m.group(1), m.group(2), m.group(3));
        return s;
    }

    private static String canonicalGroup(String raw) {
        String s = clean(raw);
        if (s.isEmpty()) return "";
        return s.toUpperCase(Locale.ROOT);
    }

    private static int findColumn(String[] cells, String word) {
        for (int i = 0; i < cells.length; i++) {
            if (clean(cells[i]).toLowerCase(Locale.ROOT).contains(word)) return i;
        }
        return -1;
    }

    private static void addUnique(List<String> list, String value) {
        if (value != null && !value.isEmpty() && !list.contains(value)) list.add(value);
    }

    // Убираю неразрывные пробелы и лишние пробелы, обрезаю края.
    private static String clean(String s) {
        if (s == null) return "";
        return s.replace('\u00A0', ' ').replaceAll("\\s+", " ").trim();
    }

    // Сборщик: копит пары по преподавателям и склеивает одинаковые (номер+предмет+кабинет) из разных групп.
    private static final class Collector {
        private final Map<String, LinkedHashMap<String, Raw>> data =
                new LinkedHashMap<String, LinkedHashMap<String, Raw>>();

        void add(String teacher, int number, String subject, String room, String group) {
            LinkedHashMap<String, Raw> map = data.get(teacher);
            if (map == null) {
                map = new LinkedHashMap<String, Raw>();
                data.put(teacher, map);
            }
            String key = number + "\u0001" + subject + "\u0001" + room;
            Raw raw = map.get(key);
            if (raw == null) {
                raw = new Raw(number, subject, room);
                map.put(key, raw);
            }
            if (group != null && !group.isEmpty()) raw.groups.add(group);
        }

        Map<String, List<Model.TeacherLesson>> finish() {
            Map<String, List<Model.TeacherLesson>> out = new LinkedHashMap<String, List<Model.TeacherLesson>>();
            for (Map.Entry<String, LinkedHashMap<String, Raw>> entry : data.entrySet()) {
                List<Raw> raws = new ArrayList<Raw>(entry.getValue().values());
                Collections.sort(raws, new Comparator<Raw>() {
                    public int compare(Raw a, Raw b) {
                        if (a.number != b.number) return a.number < b.number ? -1 : 1;
                        return a.subject.compareToIgnoreCase(b.subject);
                    }
                });
                List<Model.TeacherLesson> lessons = new ArrayList<Model.TeacherLesson>();
                for (Raw r : raws) {
                    StringBuilder groups = new StringBuilder();
                    for (String g : r.groups) {
                        if (groups.length() > 0) groups.append(", ");
                        groups.append(g);
                    }
                    lessons.add(new Model.TeacherLesson(r.number, r.subject, r.room, groups.toString()));
                }
                if (!lessons.isEmpty()) out.put(entry.getKey(), lessons);
            }
            return out;
        }
    }

    private static final class Raw {
        final int number;
        final String subject;
        final String room;
        final LinkedHashSet<String> groups = new LinkedHashSet<String>();

        Raw(int number, String subject, String room) {
            this.number = number;
            this.subject = subject;
            this.room = room;
        }
    }
}
