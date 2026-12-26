package com.defu3.teachers;

import android.content.Context;

import com.defu3.teachers.core.DateParser;
import com.defu3.teachers.core.Model;
import com.defu3.teachers.core.PdfParser;
import com.defu3.teachers.core.TeacherParser;

import java.time.LocalDate;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

// Проверка новых дат в источниках. Если появилось новое расписание — присылаю уведомление
// с парами выбранного преподавателя или группы (в зависимости от текущего режима).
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
            if (fresh.isEmpty()) return "Новых дат нет.";

            Collections.sort(fresh);
            LocalDate newest = fresh.get(fresh.size() - 1);
            String date = DateParser.format(newest);

            String body;
            if (store.teacherMode()) {
                String teacher = store.teacher();
                if (teacher.isEmpty()) {
                    body = "Появилось расписание на " + date + ". Открой приложение и выбери преподавателя.";
                } else {
                    Repo.Result result = repo.schedule(newest, teacher);
                    if (!result.ok) {
                        return "Не удалось проверить пары на " + date + ". " + result.message;
                    }
                    if (!result.lessons.isEmpty()) {
                        body = "Преподаватель " + result.teacher + ":\n" + plainTeachers(result.lessons);
                    } else {
                        body = "У преподавателя " + teacher + " на " + date + " пар нет.";
                    }
                }
            } else {
                String group = store.studentGroup();
                if (group.isEmpty()) {
                    body = "Появилось расписание на " + date + ". Открой приложение и выбери группу.";
                } else {
                    Repo.Result result = repo.studentSchedule(newest, group);
                    if (result.ok && result.day != null) {
                        body = "Группа " + group + ":\n" + plainDay(result.day);
                    } else {
                        body = "Появилось расписание на " + date + ".";
                    }
                }
            }

            if (post && store.notifyEnabled()) {
                Notifier.post(context, "Новое расписание на " + date, body, newest);
                seen.addAll(current);
                store.setSeen(seen);
            }
            return "Новое расписание на " + date + ".";
        } catch (Exception e) {
            return "Проверить не удалось: " + e.getMessage();
        }
    }

    // Короткая текстовая версия пар преподавателя для уведомления.
    private static String plainTeachers(List<Model.TeacherLesson> lessons) {
        StringBuilder sb = new StringBuilder();
        for (Model.TeacherLesson lesson : lessons) {
            sb.append(lesson.number).append(". ").append(lesson.subject.isEmpty() ? "Окно" : lesson.subject);
            if (!lesson.room.isEmpty()) sb.append(" — ").append(TeacherParser.roomLabel(lesson.room));
            if (!lesson.groups.isEmpty()) sb.append(" (гр. ").append(lesson.groups).append(")");
            sb.append('\n');
        }
        return sb.toString().trim();
    }

    // Короткая текстовая версия пар группы для уведомления (как в ученической версии).
    private static String plainDay(Model.Day day) {
        StringBuilder sb = new StringBuilder();
        if (day.talks) sb.append("Разговоры о важном: 08:30–09:00\n");
        for (Model.Lesson lesson : day.lessons) {
            String subject = PdfParser.subject(lesson);
            String teacher = PdfParser.teacher(lesson);
            sb.append(lesson.number).append(". ").append(subject.isEmpty() ? "Окно" : subject);
            if (!teacher.isEmpty()) sb.append(" — ").append(teacher);
            sb.append('\n');
        }
        return sb.toString().trim();
    }
}
