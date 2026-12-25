package com.defu3.raspisanie.core;

import java.time.LocalDate;
import java.time.ZoneId;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Превращаю то, что ввёл человек, в дату.
// Понимаю: "16.10.2026", "16-10", "16 октября", "завтра", "послезавтра".
// Если года нет — беру текущий, а если дата уже сильно в прошлом, кидаю на следующий год
// (например, в августе просят "1 сентября").

public final class DateParser {
    // Время считаю по Москве — колледж работает в этом часовом поясе.
    private static final ZoneId ZONE = ZoneId.of("Europe/Moscow");

    // Пары "кусочек названия -> номер месяца". "мая" — отдельно от "май",
    // а короткого "ма" нет, иначе "март" и "май" сливались бы в один месяц.
    private static final String[][] MONTHS = {
            {"янв", "1"}, {"фев", "2"}, {"мар", "3"}, {"апр", "4"}, {"май", "5"}, {"мая", "5"},
            {"июн", "6"}, {"июл", "7"}, {"авг", "8"}, {"сен", "9"}, {"окт", "10"}, {"ноя", "11"}, {"дек", "12"}
    };

    private static final String[] MONTH_NAMES = {
            "января", "февраля", "марта", "апреля", "мая", "июня",
            "июля", "августа", "сентября", "октября", "ноября", "декабря"
    };

    private static final String[] WEEKDAYS = {
            "понедельник", "вторник", "среда", "четверг", "пятница", "суббота", "воскресенье"
    };

    private static final Pattern NUMERIC = Pattern.compile(
            "(?<!\\d)(\\d{1,2})\\s*[.\\-/\\s]+\\s*(\\d{1,2})(?:\\s*[.\\-/\\s]+\\s*(\\d{2,4}))?(?!\\d)");
    private static final Pattern WORDY = Pattern.compile(
            "(?<!\\d)(\\d{1,2})\\s+([а-яё]+)(?:\\s+(20\\d{2}))?", Pattern.CASE_INSENSITIVE);

    private DateParser() { }

    // Сегодня по Москве — все "сегодня"/"завтра" считаю от него.
    public static LocalDate today() {
        return LocalDate.now(ZONE);
    }

    // Вернёт дату или null, если не понял строку.
    public static LocalDate parse(String input) {
        if (input == null) return null;
        String s = input.trim().toLowerCase(Locale.ROOT).replace('ё', 'е');
        s = s.replaceAll("^\\s*(?:на|к|до|с)\\s+", "");
        s = s.replaceAll("[.,!?;:]+$", "").trim();
        if (s.isEmpty()) return null;

        if (s.equals("сегодня")) return today();
        if (s.equals("завтра")) return today().plusDays(1);
        if (s.equals("послезавтра")) return today().plusDays(2);

        LocalDate now = today();

        // Сначала цифрами: 16.10.2026 / 16 10 2026 / 16/10
        Matcher m = NUMERIC.matcher(s);
        while (m.find()) {
            LocalDate date = build(Integer.parseInt(m.group(1)), Integer.parseInt(m.group(2)),
                    m.group(3) == null ? -1 : Integer.parseInt(m.group(3)), now);
            if (date != null) return date;
        }

        // Потом словами: 16 октября, 16 окт
        m = WORDY.matcher(s);
        while (m.find()) {
            int month = monthOf(m.group(2));
            if (month == 0) continue;
            LocalDate date = build(Integer.parseInt(m.group(1)), month,
                    m.group(3) == null ? -1 : Integer.parseInt(m.group(3)), now);
            if (date != null) return date;
        }
        return null;
    }

    private static LocalDate build(int day, int month, int year, LocalDate now) {
        try {
            boolean explicit = year > 0;
            if (!explicit) year = now.getYear();
            if (year < 100) year += 2000; // "26" -> 2026
            LocalDate date = LocalDate.of(year, month, day);
            if (!explicit && date.isBefore(now.minusDays(60))) date = date.plusYears(1);
            return date;
        } catch (RuntimeException e) {
            return null; // например, 31 февраля
        }
    }

    private static int monthOf(String word) {
        for (String[] m : MONTHS) {
            if (word.startsWith(m[0])) return Integer.parseInt(m[1]);
        }
        return 0;
    }

    // "23.11.2026" — для сообщений и подписей.
    public static String format(LocalDate date) {
        if (date == null) return "";
        return String.format(Locale.ROOT, "%02d.%02d.%d",
                date.getDayOfMonth(), date.getMonthValue(), date.getYear());
    }

    // "23 ноября" — для заголовков.
    public static String label(LocalDate date) {
        if (date == null) return "";
        return date.getDayOfMonth() + " " + MONTH_NAMES[date.getMonthValue() - 1];
    }

    // Полное название дня недели.
    public static String weekday(LocalDate date) {
        if (date == null) return "";
        return WEEKDAYS[date.getDayOfWeek().getValue() - 1];
    }
}
