package com.defu3.raspisanie;

import android.content.Context;

import com.defu3.raspisanie.core.DateParser;
import com.defu3.raspisanie.core.Model;
import com.defu3.raspisanie.core.PdfParser;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

// Проверяю, не появилась ли новая дата в источниках. При самом первом запуске просто
// запоминаю текущие даты (базовый снимок), дальше шлю уведомление только о новых.

public final class UpdateChecker {
    private UpdateChecker() { }

    public static String check(Context context, boolean post) {
        try {
            Store store = new Store(context);
            Repo repo = new Repo(store);
            List<Model.ScheduleFile> files = repo.files(true);

            LocalDate today = DateParser.today();
            Set<String> current = new LinkedHashSet<String>();
            for (Model.ScheduleFile file : files) {
                if (file.date != null && !file.date.isBefore(today)) current.add(file.date.toString());
            }

            Set<String> seen = store.seen();
            if (seen.isEmpty()) {
                store.setSeen(current);
                return "Исходные даты запомнены. Уведомление придёт, когда появится новая.";
            }

            List<LocalDate> fresh = new ArrayList<LocalDate>();
            for (String iso : current) {
                if (!seen.contains(iso)) fresh.add(LocalDate.parse(iso));
            }
            Set<String> merged = new LinkedHashSet<String>(seen);
            merged.addAll(current);
            store.setSeen(merged);

            if (fresh.isEmpty()) return "Новых дат нет.";
            Collections.sort(fresh);
            LocalDate newest = fresh.get(fresh.size() - 1);

            String group = store.group();
            String body;
            if (group.isEmpty()) {
                body = "Появилось расписание на " + DateParser.format(newest)
                        + ". Открой приложение и выбери группу.";
            } else {
                Repo.Result result = repo.schedule(newest, group);
                if (result.ok && result.day != null) {
                    body = "Группа " + group + ":\n" + plain(result.day);
                } else {
                    body = "Появилось расписание на " + DateParser.format(newest) + ".";
                }
            }

            if (post && store.notifyEnabled()) {
                Notifier.post(context, "Новое расписание на " + DateParser.format(newest), body, newest);
            }
            return "Новое расписание на " + DateParser.format(newest) + ".";
        } catch (Exception e) {
            return "Проверить не удалось: " + e.getMessage();
        }
    }

    // Простой текст для уведомления.
    private static String plain(Model.Day day) {
        StringBuilder sb = new StringBuilder();
        if (day.talks) sb.append("Разговоры о важном: 08:30–09:00\n");
        for (Model.Lesson lesson : day.lessons) {
            String subject = PdfParser.subject(lesson);
            String teacher = PdfParser.teacher(lesson);
            sb.append(lesson.number).append(". ")
                    .append(subject.isEmpty() ? "Окно" : subject);
            if (!teacher.isEmpty()) sb.append(" — ").append(teacher);
            sb.append('\n');
        }
        return sb.toString().trim();
    }
}
