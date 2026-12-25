import com.defu3.teachers.core.Model;
import com.defu3.teachers.core.Processor;
import com.defu3.teachers.core.Sources;
import com.defu3.teachers.core.TeacherParser;
import org.apache.pdfbox.pdmodel.PDDocument;
import org.apache.pdfbox.text.PDFTextStripper;
import org.json.JSONArray;
import org.json.JSONObject;

import java.nio.file.Files;
import java.nio.file.Path;
import java.text.Collator;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.TreeMap;
import java.util.TreeSet;
import java.util.regex.Pattern;

final class TeacherIndex {
    private static final Pattern LOCAL_DATE = Pattern.compile("(\\d{2})\\.(\\d{2})\\.*(20\\d{2})");

    public static void main(String[] args) throws Exception {
        Path output = Path.of(args[0]);
        List<Model.ScheduleFile> files;
        if (args.length > 1) {
            files = localFiles(Path.of(args[1]));
        } else {
            files = Sources.fromYandex(Sources.YANDEX_URL);
            if (files.isEmpty()) throw new IllegalStateException("Public disk returned no schedule files");
            files.addAll(Sources.fromSite(Sources.SITE_URL));
        }
        files.sort(Comparator.comparingInt(file -> file.sourceId.startsWith("website:") ? 0
                : file.format == Model.ScheduleFile.Format.PDF ? 1 : 2));

        var names = new TreeSet<String>(Collator.getInstance(Locale.forLanguageTag("ru-RU")));
        var days = new TreeMap<LocalDate, JSONObject>();
        for (var file : files) {
            if ((file.name + " " + file.sourceId).toLowerCase(Locale.ROOT).contains("аттестац")) continue;
            Map<String, List<Model.TeacherLesson>> teachers;
            try {
                byte[] bytes = file.sourceId.equals("local") ? Files.readAllBytes(Path.of(file.url)) : Processor.download(file);
                teachers = teachers(file, bytes);
            } catch (Exception e) {
                throw new IllegalStateException("Cannot index " + file.name + " (" + file.date + ")", e);
            }
            if (teachers.isEmpty()) throw new IllegalStateException("No teacher lessons in " + file.name);
            JSONObject day = days.computeIfAbsent(file.date, date -> new JSONObject());
            for (var teacher : teachers.entrySet()) {
                names.add(teacher.getKey());
                if (day.has(teacher.getKey())) continue;
                JSONArray lessons = new JSONArray();
                for (var lesson : teacher.getValue()) {
                    lessons.put(new JSONObject().put("slot", lesson.number).put("subject", lesson.subject)
                            .put("room", lesson.room).put("groups", lesson.groups));
                }
                JSONObject original = new JSONObject();
                if (file.sourceId.startsWith("website:")) original.put("url", file.url);
                if (file.sourceId.startsWith("yandex:")) {
                    original.put("path", file.sourceId.substring(7, file.sourceId.lastIndexOf('|')));
                }
                original.put("name", file.originalName).put("kind", file.format.name().toLowerCase(Locale.ROOT));
                day.put(teacher.getKey(), new JSONObject().put("lessons", lessons).put("file", original));
            }
        }
        if (names.isEmpty()) throw new IllegalStateException("Teacher index is empty");
        Path daily = Files.createDirectories(output.resolve("teacher-days"));
        for (var day : days.entrySet()) Files.writeString(daily.resolve(day.getKey() + ".json"), day.getValue().toString());
        Files.writeString(output.resolve("teachers.json"), new JSONObject().put("names", new JSONArray(names))
                .put("aliases", new JSONObject(TeacherParser.ALIASES))
                .put("dates", new JSONArray(days.keySet().stream().map(LocalDate::toString).toList())).toString());
        System.out.printf("%d teachers, %d files, %d days%n", names.size(), files.size(), days.size());
    }

    private static Map<String, List<Model.TeacherLesson>> teachers(Model.ScheduleFile file, byte[] bytes) throws Exception {
        if (file.format == Model.ScheduleFile.Format.DOCX) {
            var teachers = TeacherParser.fromDocx(bytes);
            if (!teachers.isEmpty()) return teachers;
        }
        return TeacherParser.fromGroups(Processor.parse(file, bytes, data -> {
            try (PDDocument pdf = PDDocument.load(data)) {
                var text = new PDFTextStripper();
                text.setSortByPosition(true);
                return text.getText(pdf);
            }
        }));
    }

    private static List<Model.ScheduleFile> localFiles(Path root) throws Exception {
        List<Model.ScheduleFile> files = new ArrayList<>();
        try (var paths = Files.walk(root)) {
            for (Path path : paths.filter(Files::isRegularFile).sorted().toList()) {
                String name = path.getFileName().toString();
                var date = LOCAL_DATE.matcher(name);
                if (!date.find() || !(name.endsWith(".pdf") || name.endsWith(".docx"))) continue;
                var file = new Model.ScheduleFile();
                file.date = LocalDate.of(Integer.parseInt(date.group(3)), Integer.parseInt(date.group(2)),
                        Integer.parseInt(date.group(1)));
                file.name = name;
                file.url = path.toString();
                file.sourceId = "local";
                file.format = name.endsWith(".pdf") ? Model.ScheduleFile.Format.PDF : Model.ScheduleFile.Format.DOCX;
                files.add(file);
            }
        }
        return files;
    }
}
