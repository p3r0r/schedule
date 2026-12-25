package com.defu3.raspisanie.core;

import java.io.IOException;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

// Складываю оба источника в один список: на каждую дату оставляю один лучший файл
// (PDF с сайта > PDF с яндекса > DOCX). Кэширую результат на пару минут, чтобы
// не дёргать сеть на каждый тап. Если источники упали — отдаю прошлый список.

public final class Catalog {
    private static final long TTL_MS = 2 * 60 * 1000;

    private List<Model.ScheduleFile> cached;
    private long cachedAt;

    // Обновить список. Если force=false и кэш свежий — просто отдаю кэш.
    public synchronized List<Model.ScheduleFile> refresh(boolean force) throws IOException {
        if (!force && cached != null && System.currentTimeMillis() - cachedAt < TTL_MS) {
            return cached;
        }

        List<Model.ScheduleFile> site = null;
        List<Model.ScheduleFile> yandex = null;
        boolean siteOk = false;
        boolean yandexOk = false;
        try {
            site = Sources.fromSite(Sources.SITE_URL);
            siteOk = true;
        } catch (IOException ignored) {
            // разберёмся ниже
        }
        try {
            yandex = Sources.fromYandex(Sources.YANDEX_URL);
            yandexOk = true;
        } catch (IOException ignored) {
            // разберёмся ниже
        }

        // Сайт почти всегда пустой (всё лежит на яндексе), поэтому пустой сайт не должен
        // прятать ошибку яндекса — иначе покажу "расписания нет", хотя просто нет сети.
        if (!siteOk && !yandexOk) {
            if (cached != null) return cached;
            throw new IOException("Не удалось обновить расписание. Проверь интернет и повтори.");
        }
        if (!yandexOk && (site == null || site.isEmpty())) {
            if (cached != null) return cached;
            throw new IOException("Не удалось обновить расписание. Проверь интернет и повтори.");
        }

        List<Model.ScheduleFile> merged = merge(site, yandex);
        if (merged.isEmpty() && cached != null) {
            return cached; // не затираем хороший список пустым
        }
        cached = merged;
        cachedAt = System.currentTimeMillis();
        return merged;
    }

    // Файлы на конкретную дату (после merge это максимум один).
    public List<Model.ScheduleFile> candidates(LocalDate date) {
        List<Model.ScheduleFile> out = new ArrayList<Model.ScheduleFile>();
        if (cached == null || date == null) return out;
        for (Model.ScheduleFile file : cached) {
            if (date.equals(file.date)) out.add(file);
        }
        return out;
    }

    // Все даты по убыванию (свежие сверху).
    public List<LocalDate> dates() {
        List<LocalDate> out = new ArrayList<LocalDate>();
        if (cached != null) {
            for (Model.ScheduleFile file : cached) {
                if (file.date != null && !out.contains(file.date)) out.add(file.date);
            }
        }
        out.sort(new Comparator<LocalDate>() {
            public int compare(LocalDate a, LocalDate b) {
                return b.compareTo(a);
            }
        });
        return out;
    }

    // На одну дату оставляю один лучший документ.
    private static List<Model.ScheduleFile> merge(
            List<Model.ScheduleFile> siteFiles, List<Model.ScheduleFile> yandexFiles) {
        Map<LocalDate, Model.ScheduleFile> selected = new HashMap<LocalDate, Model.ScheduleFile>();
        addCandidates(selected, siteFiles);
        addCandidates(selected, yandexFiles);

        List<Model.ScheduleFile> result = new ArrayList<Model.ScheduleFile>(selected.values());
        result.sort(new Comparator<Model.ScheduleFile>() {
            public int compare(Model.ScheduleFile a, Model.ScheduleFile b) {
                return b.date.compareTo(a.date);
            }
        });
        return result;
    }

    private static void addCandidates(Map<LocalDate, Model.ScheduleFile> selected,
                                      List<Model.ScheduleFile> candidates) {
        if (candidates == null) return;
        for (Model.ScheduleFile candidate : candidates) {
            if (candidate == null || candidate.date == null || candidate.url == null || candidate.url.isEmpty()) {
                continue;
            }
            Model.ScheduleFile existing = selected.get(candidate.date);
            if (existing == null || priority(candidate) < priority(existing)) {
                selected.put(candidate.date, candidate);
            }
        }
    }

    private static int priority(Model.ScheduleFile file) {
        if (file.format == Model.ScheduleFile.Format.PDF) {
            return file.sourceId != null && file.sourceId.startsWith("website:") ? 0 : 1;
        }
        return 2;
    }
}
