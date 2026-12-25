package com.defu3.teachers;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

// Сохраняю настройки между запусками: режим, выбранных преподавателя/группу, уведомления,
// списки преподавателей и групп, а также "виденные" даты (чтобы не слать уведомления за старьё).

public final class Store {
    private final SharedPreferences prefs;

    public Store(Context context) {
        prefs = context.getApplicationContext()
                .getSharedPreferences("teachers_schedule", Context.MODE_PRIVATE);
        // Миграция со старой версии: там в ключах group/groups хранился преподаватель.
        if (!prefs.contains("teacher") && prefs.contains("group")) {
            prefs.edit().putString("teacher", prefs.getString("group", "")).apply();
        }
        if (!prefs.contains("teachers") && prefs.contains("groups")) {
            prefs.edit().putString("teachers", prefs.getString("groups", "[]")).apply();
        }
    }

    // Режим приложения: true — для преподавателей, false — для студентов.
    public boolean teacherMode() {
        return prefs.getBoolean("teacher_mode", true);
    }

    public void setTeacherMode(boolean on) {
        prefs.edit().putBoolean("teacher_mode", on).apply();
    }

    public String teacher() {
        return prefs.getString("teacher", "");
    }

    public void setTeacher(String teacher) {
        prefs.edit().putString("teacher", teacher == null ? "" : teacher).apply();
    }

    String teacherIndex() {
        return prefs.getString("teacher_index", "{}");
    }

    void setTeacherIndex(String index) {
        prefs.edit().putString("teacher_index", index).apply();
    }

    public String studentGroup() {
        return prefs.getString("student_group", "");
    }

    public void setStudentGroup(String group) {
        prefs.edit().putString("student_group", group == null ? "" : group).apply();
    }

    public List<String> studentGroups() {
        return list("student_groups");
    }

    public void setStudentGroups(List<String> groups) {
        put("student_groups", groups);
    }

    // Цвет акцента: green/cyan/blue/violet/pink/amber.
    public String theme() {
        String value = prefs.getString("theme", Ui.THEME_GREEN);
        return Ui.isTheme(value) ? value : Ui.THEME_GREEN; // старые значения ("amoled" и т.п.) → мятный
    }

    public void setTheme(String theme) {
        prefs.edit().putString("theme", theme == null ? Ui.THEME_GREEN : theme).apply();
    }

    // Основная тема: light/dark/amoled (по умолчанию тёмная).
    public String baseTheme() {
        String value = prefs.getString("base", Ui.BASE_DARK);
        return Ui.isBase(value) ? value : Ui.BASE_DARK;
    }

    public void setBaseTheme(String base) {
        prefs.edit().putString("base", base == null ? Ui.BASE_DARK : base).apply();
    }

    public boolean notifyEnabled() {
        return prefs.getBoolean("notify", true);
    }

    public void setNotify(boolean on) {
        prefs.edit().putBoolean("notify", on).apply();
    }

    public Set<String> seen() {
        return new LinkedHashSet<String>(list("seen"));
    }

    public void setSeen(Set<String> dates) {
        put("seen", new ArrayList<String>(dates));
    }

    // Список строк <-> JSON, чтобы не писать разбор дважды.
    private List<String> list(String key) {
        List<String> out = new ArrayList<String>();
        try {
            JSONArray array = new JSONArray(prefs.getString(key, "[]"));
            for (int i = 0; i < array.length(); i++) {
                String value = array.optString(i, "").trim();
                if (!value.isEmpty() && !out.contains(value)) out.add(value);
            }
        } catch (JSONException ignored) { }
        return out;
    }

    private void put(String key, List<String> values) {
        JSONArray array = new JSONArray();
        for (String value : new LinkedHashSet<String>(values)) array.put(value);
        prefs.edit().putString(key, array.toString()).apply();
    }
}
