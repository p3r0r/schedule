package com.defu3.raspisanie.core;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

// Маленькая обёртка над HttpURLConnection: таймауты, лимит на размер ответа
// и один повтор — сеть у студентов бывает капризная, а яндекс иногда тупит.

public final class Http {
    private static final int CONNECT_MS = 12000;
    private static final int READ_MS = 20000;
    private static final String UA = "Mozilla/5.0 (Linux; Android) RaspisanieDTK/1.0";

    private Http() { }

    public static byte[] getBytes(String url, int maxBytes) throws IOException {
        IOException last = null;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                return getBytesOnce(url, maxBytes);
            } catch (IOException e) {
                last = e;
                if (attempt == 0) sleep(400);
            }
        }
        throw last == null ? new IOException("Не удалось скачать " + url) : last;
    }

    public static String getText(String url, int maxBytes) throws IOException {
        return new String(getBytes(url, maxBytes), StandardCharsets.UTF_8);
    }

    private static byte[] getBytesOnce(String url, int maxBytes) throws IOException {
        if (url == null || url.isEmpty()) throw new IOException("Пустая ссылка");
        URL parsed = new URL(url);
        String protocol = parsed.getProtocol();
        if (!"http".equalsIgnoreCase(protocol) && !"https".equalsIgnoreCase(protocol)) {
            throw new IOException("Недопустимый протокол: " + protocol);
        }
        HttpURLConnection c = (HttpURLConnection) parsed.openConnection();
        c.setRequestMethod("GET");
        c.setConnectTimeout(CONNECT_MS);
        c.setReadTimeout(READ_MS);
        c.setInstanceFollowRedirects(true);
        c.setRequestProperty("User-Agent", UA);
        c.setRequestProperty("Accept-Encoding", "identity");
        try {
            int status = c.getResponseCode();
            if (status < 200 || status >= 300) {
                String msg = "HTTP " + status;
                if (status == 403) msg += " (доступ запрещён — возможно, требуется авторизация или IP блокировка)";
                else if (status == 404) msg += " (файл не найден на сервере)";
                else if (status == 500 || status >= 502) msg += " (ошибка на сервере источника)";
                throw new IOException(msg + " для " + url);
            }
            long len = c.getContentLengthLong();
            if (len > maxBytes) throw new IOException("Файл слишком большой: " + len + " байт");
            InputStream in = c.getInputStream();
            ByteArrayOutputStream out = new ByteArrayOutputStream(
                    len > 0 && len < Integer.MAX_VALUE ? (int) len : 64 * 1024);
            byte[] buf = new byte[8192];
            int n, total = 0;
            while ((n = in.read(buf)) != -1) {
                total += n;
                if (total > maxBytes) throw new IOException("Ответ превысил лимит");
                out.write(buf, 0, n);
            }
            in.close();
            return out.toByteArray();
        } finally {
            c.disconnect();
        }
    }

    private static void sleep(int ms) {
        try {
            Thread.sleep(ms);
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
    }
}
