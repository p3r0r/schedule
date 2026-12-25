package com.defu3.raspisanie.core;

import java.io.IOException;
import java.util.List;
import java.util.Map;

// Скачиваю файл и разбираю его в "группа -> пары". PDF отдаю внешнему извлекателю
// текста (на телефоне это PdfBox), DOCX разбираю сам — это zip с xml.

public final class Processor {
    private static final int MAX_FILE = 15 * 1024 * 1024;

    // На телефоне это PdfBox, но ядру неважно, откуда текст — так удобнее тестировать.
    public interface PdfText {
        String text(byte[] bytes) throws Exception;
    }

    private Processor() { }

    public static byte[] download(Model.ScheduleFile file) throws Exception {
        if (file == null || file.url == null || file.url.isEmpty()) {
            throw new IOException("Нет ссылки на файл");
        }
        return Http.getBytes(file.url, MAX_FILE);
    }

    public static Map<String, Model.Day> parse(Model.ScheduleFile file, byte[] bytes, PdfText pdf) throws Exception {
        if (file.format == Model.ScheduleFile.Format.PDF) {
            String text = pdf.text(bytes);
            if (text == null || text.trim().isEmpty()) {
                throw new IOException("PDF без текстового слоя (похоже, это скан)");
            }
            return PdfParser.parse(text);
        }

        // DOCX: пробую несколько вариантов таблицы, беру тот, где больше групп и пар.
        List<String> candidates = DocxParser.candidates(bytes);
        Map<String, Model.Day> best = null;
        long bestScore = Long.MIN_VALUE;
        for (String candidate : candidates) {
            Map<String, Model.Day> parsed = PdfParser.parse(candidate);
            long score = score(parsed);
            if (score > bestScore) {
                best = parsed;
                bestScore = score;
            }
        }
        if (best == null || best.isEmpty()) {
            throw new IOException("Не удалось распознать группы и пары в DOCX");
        }
        return best;
    }

    private static long score(Map<String, Model.Day> parsed) {
        long s = parsed.size() * 1_000_000L;
        for (Model.Day day : parsed.values()) {
            s += day.lessons.size() * 1_000L;
            for (Model.Lesson lesson : day.lessons) {
                if (lesson.text != null && !lesson.text.trim().isEmpty()) {
                    s += 10 + Math.min(lesson.text.length(), 200);
                }
            }
        }
        return s;
    }
}
