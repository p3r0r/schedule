package com.defu3.raspisanie.core;

import java.util.Collection;

// Подбираю группу, даже если человек написал с опечаткой или латинскими буквами:
// "ис 21", "ИС21", "иc-21". Сначала всё нормализую, потом меряю "расстояние"
// между строками (сколько букв надо поменять) и беру самый близкий вариант.

public final class GroupMatcher {
    private GroupMatcher() { }

    // Латиницу, похожую на кириллицу, заменяю на русские буквы,
    // убираю пробелы/тире/точки/слэши и поднимаю в верхний регистр.
    public static String normalize(String s) {
        String up = s.toUpperCase().replaceAll("[\\s\\-_./]", "");
        String lat = "ABCEHKMOPTXY";
        String cyr = "АВСЕНКМОРТХУ";
        StringBuilder out = new StringBuilder();
        for (int i = 0; i < up.length(); i++) {
            char c = up.charAt(i);
            int idx = lat.indexOf(c);
            out.append(idx >= 0 ? cyr.charAt(idx) : c);
        }
        return out.toString();
    }

    // Найти самую похожую группу из списка. maxErrors — сколько ошибок прощаем (обычно 1).
    // Вернёт null, если ничего достаточно близкого нет (чтобы не угадывать вслепую).
    public static String findBest(String input, Collection<String> groups, int maxErrors) {
        String target = normalize(input);
        String best = null;
        int bestDist = Integer.MAX_VALUE;
        int ties = 0; // сколько групп на одинаково малом расстоянии

        for (String g : groups) {
            int d = levenshtein(target, normalize(g));
            if (d == 0) return g; // точное совпадение — сразу ответ
            if (d < bestDist) {
                bestDist = d;
                best = g;
                ties = 1;
            } else if (d == bestDist) {
                ties++;
            }
        }
        // Подходит, только если ошибок мало И кандидат единственный.
        return (bestDist <= maxErrors && ties == 1) ? best : null;
    }

    // Классический алгоритм: минимальное число вставок/удалений/замен букв.
    public static int levenshtein(String a, String b) {
        int[] prev = new int[b.length() + 1];
        int[] cur = new int[b.length() + 1];
        for (int j = 0; j <= b.length(); j++) prev[j] = j;
        for (int i = 1; i <= a.length(); i++) {
            cur[0] = i;
            for (int j = 1; j <= b.length(); j++) {
                int cost = a.charAt(i - 1) == b.charAt(j - 1) ? 0 : 1;
                cur[j] = Math.min(Math.min(cur[j - 1] + 1, prev[j] + 1), prev[j - 1] + cost);
            }
            int[] t = prev;
            prev = cur;
            cur = t;
        }
        return prev[b.length()];
    }
}
