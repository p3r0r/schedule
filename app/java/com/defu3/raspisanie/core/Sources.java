package com.defu3.raspisanie.core;

import org.json.JSONArray;
import org.json.JSONObject;

import java.io.IOException;
import java.io.UnsupportedEncodingException;
import java.net.URL;
import java.net.URLDecoder;
import java.net.URLEncoder;
import java.nio.charset.StandardCharsets;
import java.time.LocalDate;
import java.time.ZoneId;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

// Два источника расписаний:
//  - страница колледжа dtk-dz.ru (там прямые ссылки на PDF);
//  - публичная папка Яндекс Диска (там PDF и DOCX по месяцам).
// Оба складываю в один список ScheduleFile, чтобы дальше работать одинаково.

public final class Sources {
    public static final String SITE_URL = "https://dtk-dz.ru/raspisanie-zanyatij-2/";
    public static final String YANDEX_URL = "https://disk.yandex.ru/d/dixfX_wF6wcCmg";

    private static final String API = "https://cloud-api.yandex.net/v1/disk/public/resources";
    private static final int PAGE_SIZE = 500;
    private static final int MAX_DIRECTORIES = 100;
    private static final long MAX_FILE = 15L * 1024 * 1024;
    private static final ZoneId ZONE = ZoneId.of("Europe/Moscow");

    // ссылки в html
    private static final Pattern LINK = Pattern.compile(
            "(?is)<a\\b[^>]*?href\\s*=\\s*([\"'])(.*?)\\1[^>]*>(.*?)</a>");
    private static final Pattern TAG = Pattern.compile("(?is)<[^>]+>");

    // даты из имён файлов
    private static final Pattern FULL_DATE = Pattern.compile(
            "(?<!\\d)(\\d{1,2})\\s*[._\\-/]\\s*(\\d{1,2})\\s*[._\\-/\\s]{0,3}(20\\d{2})(?!\\d)");
    private static final Pattern NAMED_DATE = Pattern.compile(
            "(?iu)(?<!\\d)(\\d{1,2})\\s*(?:[-—]\\s*)?([а-яё]+)(?:\\s*(?:г\\.?|года))?\\s*(20\\d{2})?");
    private static final Pattern ACADEMIC_YEAR = Pattern.compile("(20\\d{2})\\s*[-–—/]\\s*20\\d{2}");

    private static final String[] MONTH_FULL = {
            "январь", "февраль", "март", "апрель", "май", "июнь",
            "июль", "август", "сентябрь", "октябрь", "ноябрь", "декабрь"
    };
    // Кусочки названий месяцев -> номер. Номера прописаны явно, чтобы не сбиться
    // на дубле "май"/"мая" (иначе всё после мая сдвинулось бы на один).
    private static final String[][] MONTH_MAP = {
            {"январ", "1"}, {"феврал", "2"}, {"мар", "3"}, {"апрел", "4"}, {"май", "5"}, {"мая", "5"},
            {"июн", "6"}, {"июл", "7"}, {"август", "8"}, {"сентябр", "9"}, {"октябр", "10"}, {"ноябр", "11"}, {"декабр", "12"}
    };

    private Sources() { }

    // ---------- сайт колледжа ----------

    public static List<Model.ScheduleFile> fromSite(String pageUrl) throws IOException {
        String html = Http.getText(pageUrl, 3 * 1024 * 1024);
        List<Model.ScheduleFile> result = new ArrayList<Model.ScheduleFile>();
        Matcher m = LINK.matcher(html);
        while (m.find()) {
            String href = unescape(m.group(2)).trim();
            if (!href.toLowerCase(Locale.ROOT).contains(".pdf")) continue;
            String resolved;
            try {
                resolved = new URL(new URL(pageUrl), href).toString();
            } catch (Exception e) {
                continue;
            }
            String text = unescape(TAG.matcher(m.group(3)).replaceAll(" "))
                    .replaceAll("\\s+", " ").trim();
            LocalDate date = dateFrom(text, "", 0);
            if (date == null) date = dateFrom(href, "", 0);
            if (date == null) continue;

            Model.ScheduleFile file = new Model.ScheduleFile();
            file.date = date;
            file.url = resolved;
            file.name = text.isEmpty() ? fileName(resolved) : text;
            file.originalName = fileName(resolved);
            file.format = Model.ScheduleFile.Format.PDF;
            file.sourceId = "website:" + resolved;
            file.pageUrl = pageUrl;
            result.add(file);
        }
        return result;
    }

    // ---------- Яндекс Диск ----------

    public static List<Model.ScheduleFile> fromYandex(String publicUrl) throws IOException {
        if (publicUrl == null || publicUrl.trim().isEmpty()) return new ArrayList<Model.ScheduleFile>();
        JSONObject root = metadata(publicUrl, "", 0);
        int academicYear = academicStartYear(root.optString("name", ""));
        String rootPublic = root.optString("public_url", publicUrl);

        Deque<String> dirs = new ArrayDeque<String>();
        dirs.add("");
        Set<String> visited = new HashSet<String>();
        List<Model.ScheduleFile> result = new ArrayList<Model.ScheduleFile>();

        while (!dirs.isEmpty() && visited.size() < MAX_DIRECTORIES) {
            String dir = dirs.removeFirst();
            String visitKey = dir.toLowerCase(Locale.ROOT);
            if (!visited.add(visitKey)) continue;

            JSONObject first;
            try {
                first = dir.isEmpty() ? root : metadata(publicUrl, dir, 0);
            } catch (IOException e) {
                // одна сломанная папка не должна прятать остальные
                if (dir.isEmpty()) throw e;
                continue;
            }

            List<JSONObject> items;
            try {
                items = readItems(publicUrl, first, dir);
            } catch (IOException e) {
                items = new ArrayList<JSONObject>();
                JSONObject embedded = first.optJSONObject("_embedded");
                if (embedded != null) appendItems(embedded.optJSONArray("items"), items);
            }

            for (JSONObject item : items) {
                String type = item.optString("type", "");
                String name = item.optString("name", "");
                String path = normalizePath(item.optString("path", join(dir, name)));
                if ("dir".equalsIgnoreCase(type)) {
                    if (!path.isEmpty()) dirs.addLast(path);
                    continue;
                }

                String lowerName = name.toLowerCase(Locale.ROOT);
                if (name.startsWith("~$") || lowerName.startsWith("._")) continue;

                Model.ScheduleFile.Format format;
                if (lowerName.endsWith(".pdf")) format = Model.ScheduleFile.Format.PDF;
                else if (lowerName.endsWith(".docx")) format = Model.ScheduleFile.Format.DOCX;
                else continue;

                long size = item.optLong("size", -1L);
                if (size > MAX_FILE) continue;

                LocalDate date = dateFrom(name, path, academicYear);
                if (date == null) continue;

                String download = item.optString("file", "");
                if (download.isEmpty()) download = downloadUrl(publicUrl, path);
                if (download.isEmpty()) continue;

                Model.ScheduleFile file = new Model.ScheduleFile();
                file.date = date;
                file.url = download;
                file.name = name;
                file.originalName = name;
                file.format = format;
                file.pageUrl = item.optString("public_url", rootPublic);
                String checksum = firstNonBlank(item.optString("md5", ""),
                        item.optString("sha256", ""), item.optString("revision", ""),
                        item.optString("modified", ""), item.optString("size", ""));
                file.sourceId = "yandex:" + path + "|" + checksum;
                result.add(file);
            }
        }

        result.sort(new Comparator<Model.ScheduleFile>() {
            public int compare(Model.ScheduleFile a, Model.ScheduleFile b) {
                return b.date.compareTo(a.date);
            }
        });
        return result;
    }

    private static JSONObject metadata(String publicUrl, String path, int offset) throws IOException {
        String url = API + "?public_key=" + encode(publicUrl) + "&limit=" + PAGE_SIZE + "&offset=" + offset;
        if (path != null && !path.isEmpty()) url += "&path=" + encode(normalizePath(path));
        String body = Http.getText(url, 6 * 1024 * 1024);
        JSONObject object;
        try {
            object = new JSONObject(body);
        } catch (Exception e) {
            throw new IOException("Яндекс Диск вернул некорректный ответ", e);
        }
        if (object.has("error")) {
            throw new IOException("Яндекс Диск: " + object.optString("message", "ошибка API"));
        }
        return object;
    }

    private static String downloadUrl(String publicUrl, String path) throws IOException {
        String url = API + "/download?public_key=" + encode(publicUrl) + "&path=" + encode(normalizePath(path));
        String body = Http.getText(url, 2 * 1024 * 1024);
        try {
            return new JSONObject(body).optString("href", "");
        } catch (Exception e) {
            throw new IOException("Яндекс Диск вернул некорректную ссылку", e);
        }
    }

    private static List<JSONObject> readItems(String publicUrl, JSONObject first, String path) throws IOException {
        List<JSONObject> result = new ArrayList<JSONObject>();
        JSONObject embedded = first.optJSONObject("_embedded");
        if (embedded == null) return result;
        appendItems(embedded.optJSONArray("items"), result);
        int total = embedded.optInt("total", result.size());
        int offset = result.size();
        while (offset < total) {
            JSONObject next;
            try {
                next = metadata(publicUrl, path, offset);
            } catch (IOException e) {
                break; // оставляю то, что уже прочитали
            }
            JSONObject nextEmbedded = next.optJSONObject("_embedded");
            if (nextEmbedded == null) break;
            int before = result.size();
            appendItems(nextEmbedded.optJSONArray("items"), result);
            int added = result.size() - before;
            if (added <= 0) break;
            offset += added;
        }
        return result;
    }

    private static void appendItems(JSONArray items, List<JSONObject> out) {
        if (items == null) return;
        for (int i = 0; i < items.length(); i++) {
            JSONObject item = items.optJSONObject(i);
            if (item != null) out.add(item);
        }
    }

    // ---------- дата из имени файла / пути ----------

    private static LocalDate dateFrom(String name, String path, int academicYear) {
        String text = name == null ? "" : name;

        // полная дата "16.10.2026", в том числе кривая "03.112026" или "05.11..2026"
        Matcher full = FULL_DATE.matcher(text + " " + (path == null ? "" : path));
        while (full.find()) {
            try {
                return LocalDate.of(Integer.parseInt(full.group(3)),
                        Integer.parseInt(full.group(2)), Integer.parseInt(full.group(1)));
            } catch (RuntimeException ignored) { }
        }

        // словами: "16 октября"
        Matcher named = NAMED_DATE.matcher(text);
        while (named.find()) {
            int month = monthOf(named.group(2));
            if (month == 0) continue;
            try {
                int day = Integer.parseInt(named.group(1));
                int year = named.group(3) == null ? yearForMonth(month, academicYear)
                        : Integer.parseInt(named.group(3));
                return LocalDate.of(year, month, day);
            } catch (RuntimeException ignored) { }
        }

        // "16.10" без года
        Matcher shortDate = Pattern.compile("(?<!\\d)(\\d{1,2})[._\\-/](\\d{1,2})(?![._\\-/]\\d)").matcher(text);
        while (shortDate.find()) {
            try {
                int day = Integer.parseInt(shortDate.group(1));
                int month = Integer.parseInt(shortDate.group(2));
                return LocalDate.of(yearForMonth(month, academicYear), month, day);
            } catch (RuntimeException ignored) { }
        }

        // файл назван только числом дня, а месяц задан папкой: "Расписание 12.pdf"
        int folderMonth = monthInPath(path);
        if (folderMonth > 0 && isScheduleName(text)) {
            Matcher day = Pattern.compile("(?<!\\d)(\\d{1,2})(?!\\d)").matcher(stripExtension(text));
            while (day.find()) {
                try {
                    int d = Integer.parseInt(day.group(1));
                    if (d >= 1 && d <= 31) {
                        return LocalDate.of(yearForMonth(folderMonth, academicYear), folderMonth, d);
                    }
                } catch (RuntimeException ignored) { }
            }
        }
        return null;
    }

    private static boolean isScheduleName(String name) {
        String lower = name.toLowerCase(Locale.ROOT);
        return lower.contains("расписание") || lower.contains("schedule");
    }

    private static int monthOf(String word) {
        if (word == null) return 0;
        String lower = word.toLowerCase(Locale.ROOT);
        for (String[] m : MONTH_MAP) {
            if (lower.startsWith(m[0])) return Integer.parseInt(m[1]);
        }
        return 0;
    }

    private static int monthInPath(String path) {
        if (path == null) return 0;
        String lower = path.toLowerCase(Locale.ROOT);
        for (int i = 0; i < MONTH_FULL.length; i++) {
            if (lower.contains(MONTH_FULL[i])) return i + 1;
        }
        for (String[] m : MONTH_MAP) {
            if (lower.contains(m[0])) return Integer.parseInt(m[1]);
        }
        return 0;
    }

    // Начало учебного года: из названия папки "2026-2027" или по текущей дате.
    private static int academicStartYear(String rootName) {
        if (rootName != null) {
            Matcher m = ACADEMIC_YEAR.matcher(rootName);
            if (m.find()) return Integer.parseInt(m.group(1));
        }
        LocalDate now = LocalDate.now(ZONE);
        return now.getMonthValue() >= 9 ? now.getYear() : now.getYear() - 1;
    }

    private static int yearForMonth(int month, int academicStartYear) {
        return month >= 9 ? academicStartYear : academicStartYear + 1;
    }

    // ---------- мелочи ----------

    private static String fileName(String url) {
        try {
            String name = url.substring(url.lastIndexOf('/') + 1);
            int query = name.indexOf('?');
            if (query >= 0) name = name.substring(0, query);
            return URLDecoder.decode(name, StandardCharsets.UTF_8.name());
        } catch (Exception e) {
            return "schedule.pdf";
        }
    }

    private static String normalizePath(String path) {
        if (path == null) return "";
        String result = path.trim().replace('\\', '/');
        if (result.startsWith("disk:")) result = result.substring("disk:".length());
        if (!result.startsWith("/")) result = "/" + result;
        while (result.contains("//")) result = result.replace("//", "/");
        return result;
    }

    private static String join(String directory, String child) {
        if (directory == null || directory.isEmpty() || "/".equals(directory)) return "/" + child;
        return directory.endsWith("/") ? directory + child : directory + "/" + child;
    }

    private static String stripExtension(String name) {
        return name.replaceFirst("(?i)\\.(?:docx|pdf)$", "");
    }

    private static String firstNonBlank(String... values) {
        for (String value : values) {
            if (value != null && !value.trim().isEmpty()) return value;
        }
        return "unknown";
    }

    private static String encode(String value) {
        try {
            return URLEncoder.encode(value, "UTF-8").replace("+", "%20");
        } catch (UnsupportedEncodingException e) {
            return value;
        }
    }

    private static String unescape(String text) {
        if (text == null) return "";
        String value = text.replace("&nbsp;", " ").replace("&amp;", "&")
                .replace("&quot;", "\"").replace("&#39;", "'")
                .replace("&lt;", "<").replace("&gt;", ">");
        Matcher numeric = Pattern.compile("&#(?:x([0-9a-fA-F]+)|(\\d+));").matcher(value);
        StringBuffer out = new StringBuffer();
        while (numeric.find()) {
            try {
                int code = numeric.group(1) != null
                        ? Integer.parseInt(numeric.group(1), 16)
                        : Integer.parseInt(numeric.group(2));
                numeric.appendReplacement(out, Matcher.quoteReplacement(new String(Character.toChars(code))));
            } catch (Exception ignored) {
                numeric.appendReplacement(out, Matcher.quoteReplacement(numeric.group()));
            }
        }
        numeric.appendTail(out);
        return out.toString();
    }
}
