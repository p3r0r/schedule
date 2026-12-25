package com.defu3.raspisanie.core;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;

// Общие типы, которыми обмениваются парсеры, источники и экран.
// Вынес в один класс, чтобы не таскать импорты по всем файлам.

public final class Model {
    private Model() { }

    // Один файл расписания (PDF или DOCX) на конкретную дату.
    public static class ScheduleFile {
        public enum Format { PDF, DOCX }

        public LocalDate date;
        public String url;            // прямая ссылка на скачивание
        public String name;           // имя файла, показываю в списке
        public String originalName;   // имя с расширением, для кнопки "открыть оригинал"
        public Format format = Format.PDF;
        public String sourceId;       // стабильный ключ файла (без временного URL)
        public String pageUrl;        // ссылка на источник, запасной вариант

        // По этому ключу кэширую: он не меняется, пока файл тот же.
        public String key() {
            return sourceId == null || sourceId.isEmpty() ? url : sourceId;
        }
    }

    // Одна пара. Текст храню сырым, на предмет/препода делю в PdfParser.
    public static class Lesson {
        public int number;
        public String text = "";
    }

    // Расписание одной группы на один день.
    public static class Day {
        public String group;
        public boolean talks; // были ли в этот день "Разговоры о важном"
        public final List<Lesson> lessons = new ArrayList<Lesson>();
    }
}
