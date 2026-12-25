package com.defu3.raspisanie;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONArray;
import org.json.JSONException;

import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

// Сохраняю настройки между запусками: группу, уведомления, список групп и
// уже "виденные" даты (чтобы не рассылать уведомления за старьё). Всё это
// обычные строки в SharedPreferences — надёжнее, чем свой файл.

public final class Store {
    private final SharedPreferences prefs;

    public Store(Context context) {
        prefs = context.getApplicationContext()
                .getSharedPreferences("raspisanie", Context.MODE_PRIVATE);
    }

    public String group() {
        return prefs.getString("group", "");
    }

    public void setGroup(String group) {
        prefs.edit().putString("group", group == null ? "" : group).apply();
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

    public List<String> groups() {
        return list("groups");
    }

    public void setGroups(List<String> groups) {
        put("groups", groups);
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
