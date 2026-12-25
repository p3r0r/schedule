package com.defu3.raspisanie;

import android.content.Context;

import com.tom_roush.pdfbox.android.PDFBoxResourceLoader;
import com.tom_roush.pdfbox.pdmodel.PDDocument;
import com.tom_roush.pdfbox.text.PDFTextStripper;

import java.io.IOException;

// Вытаскиваю текст из PDF. Это обёртка над PdfBox-Android — портом Apache PdfBox
// под Android. Вызвать init() один раз при старте, дальше просто text(bytes).

public final class PdfBox {
    private static boolean ready;

    public static synchronized void init(Context context) {
        if (!ready) {
            PDFBoxResourceLoader.init(context.getApplicationContext());
            ready = true;
        }
    }

    public static String text(byte[] bytes) throws IOException {
        PDDocument doc = PDDocument.load(bytes);
        try {
            PDFTextStripper stripper = new PDFTextStripper();
            stripper.setSortByPosition(true); // иначе колонки групп перемешиваются
            return stripper.getText(doc);
        } finally {
            try {
                doc.close();
            } catch (IOException ignored) { }
        }
    }
}
