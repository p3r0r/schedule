package com.defu3.teachers;

import com.defu3.teachers.core.Catalog;
import com.defu3.teachers.core.DateParser;
import com.defu3.teachers.core.GroupMatcher;
import com.defu3.teachers.core.Model;
import com.defu3.teachers.core.Processor;
import com.defu3.teachers.core.TeacherParser;

import java.text.Collator;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;

// Данные приложения для преподавателей: каталог файлов, кэш байтов/разбора и расписание по ФИО.
final class Repo {
    private final Store store;
    private final Catalog catalog = new Catalog();
    private final LinkedHashMap<String, byte[]> bytesCache = new LinkedHashMap<String, byte[]>();
    private final LinkedHashMap<String, Map<String, Model.Day>> parsedCache =
            new LinkedHashMap<String, Map<String, Model.Day>>();
    private final LinkedHashMap<String, Map<String, List<Model.TeacherLesson>>> teacherCache =
            new LinkedHashMap<String, Map<String, List<Model.TeacherLesson>>>();

    Repo(Store store) {
        this.store = store;
    }

    // Результат загрузки расписания преподавателя на дату.
    public static final class Result {
        public boolean ok;
        public String message = "";
        public String teacher = "";
        public final List<Model.TeacherLesson> lessons = new ArrayList<Model.TeacherLesson>();
        public Model.Day day;
        public Model.ScheduleFile file;
        public byte[] bytes;
    }

    // Список файлов всех источников (обновляется каталогом).
    List<Model.ScheduleFile> files(boolean force) throws Exception {
        return catalog.refresh(force);
    }

    // Список преподавателей: собираю из нескольких свежих документов, дополняю сохранёнными.
    List<String> groups() {
        LinkedHashSet<String> found = new LinkedHashSet<String>();
        try {
            List<Model.ScheduleFile> files = catalog.refresh(false);
            int parsedCount = 0;
            LinkedHashSet<LocalDate> usedDates = new LinkedHashSet<LocalDate>();
            for (Model.ScheduleFile file : files) {
                if (file.date == null || !usedDates.add(file.date)) continue;
                if (parsedCount >= 3) break; // трёх свежих дней достаточно, чтобы собрать всех преподавателей
                for (Model.ScheduleFile cand : catalog.candidates(file.date)) {
                    try {
                        Map<String, List<Model.TeacherLesson>> parsed = teachersOf(cand, bytesOf(cand));
                        if (!parsed.isEmpty()) {
                            found.addAll(parsed.keySet());
                            parsedCount++;
                            break;
                        }
                    } catch (Exception ignored) { }
                }
            }
        } catch (Exception ignored) { }
        if (found.isEmpty()) return new ArrayList<String>(store.teachers());
        LinkedHashSet<String> all = new LinkedHashSet<String>(found);
        all.addAll(store.teachers());
        List<String> sorted = new ArrayList<String>(all);
        Collections.sort(sorted, Collator.getInstance(new Locale("ru", "RU")));
        store.setTeachers(sorted);
        return sorted;
    }

    // ---------- студенческий режим ----------

    // Список групп: беру из первого удачного свежего документа (PDF или DOCX), дополняю сохранёнными.
    List<String> studentGroups() throws Exception {
        List<Model.ScheduleFile> files = catalog.refresh(false);
        Model.ScheduleFile pdf = null, docx = null;
        for (Model.ScheduleFile f : files) {
            if (pdf == null && f.format == Model.ScheduleFile.Format.PDF) pdf = f;
            if (docx == null && f.format == Model.ScheduleFile.Format.DOCX) docx = f;
        }
        List<Model.ScheduleFile> reps = new ArrayList<Model.ScheduleFile>();
        if (pdf != null) reps.add(pdf);
        if (docx != null) reps.add(docx);
        LinkedHashSet<String> groups = new LinkedHashSet<String>();
        for (Model.ScheduleFile rep : reps) {
            try {
                groups.addAll(parsed(rep).keySet());
                if (!groups.isEmpty()) break;
            } catch (Exception ignored) { }
        }
        if (groups.isEmpty()) groups.addAll(store.studentGroups());
        else store.setStudentGroups(new ArrayList<String>(groups));
        return new ArrayList<String>(groups);
    }

    // Расписание группы на дату (как в ученической версии).
    Result studentSchedule(LocalDate date, String group) {
        Result first = loadStudent(date, group, false);
        for (int attempt = 0; attempt < 2 && !first.ok && first.file != null && first.bytes == null; attempt++) {
            if (attempt > 0) {
                try {
                    Thread.sleep(700);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            first = loadStudent(date, group, true);
        }
        return first;
    }

    private Result loadStudent(LocalDate date, String group, boolean forceCatalog) {
        Result result = new Result();
        try {
            catalog.refresh(forceCatalog);
            List<Model.ScheduleFile> candidates = catalog.candidates(date);
            if (candidates.isEmpty()) {
                result.message = "На " + DateParser.format(date) + " расписания пока нет.";
                return result;
            }
            boolean parsedAny = false;
            boolean downloadedAny = false;
            String lastError = "";
            for (Model.ScheduleFile file : candidates) {
                if (result.file == null) result.file = file;
                byte[] bytes;
                try {
                    bytes = bytesOf(file);
                    downloadedAny = true;
                    if (result.bytes == null) result.bytes = bytes;
                } catch (Exception e) {
                    lastError = msg(e);
                    continue;
                }
                Map<String, Model.Day> parsed;
                try {
                    parsed = parsedOf(file, bytes);
                    parsedAny = true;
                } catch (Exception e) {
                    lastError = msg(e);
                    continue;
                }
                Model.Day day = parsed.get(group);
                if (day == null) day = parsed.get(GroupMatcher.findBest(group, parsed.keySet(), 1));
                if (day != null) {
                    result.ok = true;
                    result.day = day;
                    result.file = file;
                    result.bytes = bytes;
                    return result;
                }
            }
            if (parsedAny) {
                result.message = "В расписании на " + DateParser.format(date) + " группы " + group + " нет.";
            } else if (downloadedAny) {
                result.message = "Файл скачан, но распознать пары не удалось."
                        + (lastError.isEmpty() ? "" : " " + lastError);
            } else {
                result.message = "Не удалось скачать файл. Проверь интернет.";
            }
        } catch (Exception e) {
            result.message = msg(e);
        }
        return result;
    }

    // Расписание преподавателя на дату. Если сеть подвела на скачивании — пробую ещё раз.
    Result schedule(LocalDate date, String teacher) {
        Result first = load(date, teacher, false);
        for (int attempt = 0; attempt < 2 && !first.ok && first.file != null && first.bytes == null; attempt++) {
            if (attempt > 0) {
                try {
                    Thread.sleep(700);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            first = load(date, teacher, true);
        }
        return first;
    }

    private Result load(LocalDate date, String teacher, boolean forceCatalog) {
        Result result = new Result();
        try {
            catalog.refresh(forceCatalog);
            List<Model.ScheduleFile> candidates = catalog.candidates(date);
            if (candidates.isEmpty()) {
                result.message = "На " + DateParser.format(date) + " расписания пока нет.";
                return result;
            }
            boolean parsedAny = false;
            boolean downloadedAny = false;
            String lastError = "";
            for (Model.ScheduleFile file : candidates) {
                if (result.file == null) result.file = file;
                byte[] bytes;
                try {
                    bytes = bytesOf(file);
                    downloadedAny = true;
                    if (result.bytes == null) result.bytes = bytes;
                } catch (Exception e) {
                    lastError = msg(e);
                    continue;
                }
                Map<String, List<Model.TeacherLesson>> parsed;
                try {
                    parsed = teachersOf(file, bytes);
                    if (!parsed.isEmpty()) parsedAny = true;
                } catch (Exception e) {
                    lastError = msg(e);
                    continue;
                }
                if (parsed.isEmpty()) continue;
                String actual = teacher;
                List<Model.TeacherLesson> lessons = parsed.get(teacher);
                if (lessons == null) {
                    String best = GroupMatcher.findBest(teacher, parsed.keySet(), 1);
                    if (best != null) {
                        lessons = parsed.get(best);
                        actual = best;
                    }
                }
                if (lessons != null) {
                    result.ok = true;
                    result.teacher = actual;
                    result.lessons.addAll(lessons);
                    result.file = file;
                    result.bytes = bytes;
                    return result;
                }
            }
            if (parsedAny) {
                result.message = "У преподавателя " + teacher + " на " + DateParser.format(date) + " пар нет.";
            } else if (downloadedAny) {
                result.message = "Файл скачан, но распознать расписание не удалось."
                        + (lastError.isEmpty() ? "" : " " + lastError);
            } else {
                result.message = "Не удалось скачать файл. Проверь интернет.";
            }
        } catch (Exception e) {
            result.message = msg(e);
        }
        return result;
    }

    // Оригинальный документ (для кнопки «Открыть оригинал»).
    byte[] original(Model.ScheduleFile file) throws Exception {
        return bytesOf(file);
    }

    private Map<String, Model.Day> parsed(Model.ScheduleFile file) throws Exception {
        return parsedOf(file, bytesOf(file));
    }

    private Map<String, Model.Day> parsedOf(final Model.ScheduleFile file, byte[] bytes) throws Exception {
        String key = file.key();
        Map<String, Model.Day> cached = parsedCache.get(key);
        if (cached != null) return cached;
        Map<String, Model.Day> parsed = Processor.parse(file, bytes, new Processor.PdfText() {
            public String text(byte[] b) throws Exception {
                return PdfBox.text(b);
            }
        });
        parsedCache.put(key, parsed);
        trim(parsedCache, 6);
        return parsed;
    }

    // Разбор расписания преподавателей: DOCX читаю таблицей, PDF (и неудачный DOCX) — через группы.
    private Map<String, List<Model.TeacherLesson>> teachersOf(Model.ScheduleFile file, byte[] bytes) throws Exception {
        String key = file.key();
        Map<String, List<Model.TeacherLesson>> cached = teacherCache.get(key);
        if (cached != null) return cached;
        Map<String, List<Model.TeacherLesson>> parsed = null;
        if (file.format == Model.ScheduleFile.Format.DOCX) {
            try {
                parsed = TeacherParser.fromDocx(bytes);
            } catch (RuntimeException ignored) {
                parsed = null;
            }
        }
        if (parsed == null || parsed.isEmpty()) parsed = TeacherParser.fromGroups(parsedOf(file, bytes));
        teacherCache.put(key, parsed);
        trim(teacherCache, 8);
        return parsed;
    }

    private byte[] bytesOf(Model.ScheduleFile file) throws Exception {
        String key = file.key();
        byte[] cached = bytesCache.get(key);
        if (cached != null) return cached;
        byte[] bytes = Processor.download(file);
        bytesCache.put(key, bytes);
        trim(bytesCache, 6);
        return bytes;
    }

    private static void trim(LinkedHashMap<?, ?> map, int max) {
        while (map.size() > max) {
            Iterator<?> it = map.keySet().iterator();
            if (!it.hasNext()) break;
            it.next();
            it.remove();
        }
    }

    // Самая глубокая причина ошибки — она понятнее для пользователя, чем обёртка.
    private static String msg(Exception e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) t = t.getCause();
        String m = t.getMessage();
        return m == null || m.trim().isEmpty() ? "Неизвестная ошибка" : m;
    }
}
