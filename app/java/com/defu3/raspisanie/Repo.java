package com.defu3.raspisanie;

import com.defu3.raspisanie.core.Catalog;
import com.defu3.raspisanie.core.DateParser;
import com.defu3.raspisanie.core.GroupMatcher;
import com.defu3.raspisanie.core.Model;
import com.defu3.raspisanie.core.Processor;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

// Всё общение с сетью и парсерами. Методы вызываю из фонового потока,
// результаты кэширую, чтобы не качать один и тот же PDF по десять раз.

public final class Repo {
    // Результат запроса расписания: либо готовый Day, либо текст ошибки.
    public static final class Result {
        public boolean ok;
        public String message = "";
        public Model.Day day;
        public Model.ScheduleFile file;
        public byte[] bytes; // пригодится для кнопки "открыть оригинал"
    }

    private final Store store;
    private final Catalog catalog = new Catalog();
    private final LinkedHashMap<String, byte[]> bytesCache = new LinkedHashMap<String, byte[]>();
    private final LinkedHashMap<String, Map<String, Model.Day>> parsedCache =
            new LinkedHashMap<String, Map<String, Model.Day>>();

    public Repo(Store store) {
        this.store = store;
    }

    public List<Model.ScheduleFile> files(boolean force) throws Exception {
        return catalog.refresh(force);
    }

    // Список групп из самого свежего файла. PDF — основной, DOCX — запасной.
    public List<String> groups() throws Exception {
        List<Model.ScheduleFile> files = catalog.refresh(false);
        Model.ScheduleFile pdf = null;
        Model.ScheduleFile docx = null;
        for (Model.ScheduleFile file : files) {
            if (pdf == null && file.format == Model.ScheduleFile.Format.PDF) pdf = file;
            if (docx == null && file.format == Model.ScheduleFile.Format.DOCX) docx = file;
        }

        Set<String> groups = new LinkedHashSet<String>();
        Model.ScheduleFile[] reps = pdf != null
                ? new Model.ScheduleFile[]{pdf, docx}
                : new Model.ScheduleFile[]{docx};
        for (Model.ScheduleFile rep : reps) {
            if (rep == null) continue;
            try {
                groups.addAll(parsed(rep).keySet());
                if (!groups.isEmpty()) break; // одного свежего PDF достаточно
            } catch (Exception ignored) {
                // попробуем DOCX
            }
        }

        if (groups.isEmpty()) {
            groups.addAll(store.groups());
        } else {
            store.setGroups(new ArrayList<String>(groups));
        }
        return new ArrayList<String>(groups);
    }

    // Расписание группы на дату. Перебираю файлы этой даты, пока не найдём группу.
    public Result schedule(LocalDate date, String group) {
        Result first = load(date, group, false);
        // Если файл не скачался — возможно, ссылки Яндекса в каталоге устарели
        // или сеть на телефоне только что «проснулась». Обновляем каталог и пробуем ещё раз,
        // с короткой паузой перед последней попыткой.
        for (int attempt = 0; attempt < 2 && !first.ok && first.file != null && first.bytes == null; attempt++) {
            if (attempt > 0) {
                try {
                    Thread.sleep(700);
                } catch (InterruptedException e) {
                    Thread.currentThread().interrupt();
                    break;
                }
            }
            first = load(date, group, true);
        }
        return first;
    }

    private Result load(LocalDate date, String group, boolean forceCatalog) {
        Result result = new Result();
        try {
            // TTL каталога — 2 минуты; при устаревшем кэше ссылки на скачивание
            // у Яндекса могут уже не работать, поэтому обновляем перед загрузкой.
            catalog.refresh(forceCatalog);
            List<Model.ScheduleFile> candidates = catalog.candidates(date);
            if (candidates.isEmpty()) {
                result.message = "На " + DateParser.format(date) + " расписания пока нет.";
                return result;
            }

            String lastError = "";
            boolean parsedAny = false;
            boolean downloadedAny = false;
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

    public byte[] original(Model.ScheduleFile file) throws Exception {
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
        trim(parsedCache, 6);
        parsedCache.put(key, parsed);
        return parsed;
    }

    private byte[] bytesOf(Model.ScheduleFile file) throws Exception {
        String key = file.key();
        byte[] cached = bytesCache.get(key);
        if (cached != null) return cached;
        byte[] bytes = Processor.download(file);
        trim(bytesCache, 6);
        bytesCache.put(key, bytes);
        return bytes;
    }

    // Оставляю в кэше максимум max элементов, удаляю самые старые.
    private static void trim(LinkedHashMap<?, ?> map, int max) {
        while (map.size() > max) {
            Iterator<?> it = map.keySet().iterator();
            if (it.hasNext()) {
                it.next();
                it.remove();
            }
        }
    }

    // Достаю самую глубокую причину ошибки — её текст обычно понятнее для пользователя.
    private static String msg(Exception e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) t = t.getCause();
        return t.getMessage() == null ? "Неизвестная ошибка" : t.getMessage();
    }
}
