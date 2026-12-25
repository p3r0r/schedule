package com.defu3.raspisanie;

import android.animation.TimeInterpolator;
import android.content.Context;
import android.content.res.AssetManager;
import android.graphics.Bitmap;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.animation.DecelerateInterpolator;
import android.view.animation.PathInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

// Хелперы темы: палитра, отступы, фабрики простых вьюх, матовое стекло и пружинные анимации.
// Всё оформление собрано здесь, чтобы MainActivity не превращался в кашу из drawable.

final class Ui {
    // Основная тема (фон и подложки): светлая, тёмная (по умолчанию) или AMOLED (чистый чёрный).
    static final String BASE_LIGHT = "light";
    static final String BASE_DARK = "dark";
    static final String BASE_AMOLED = "amoled";

    // Акцент (цветовая тема поверх основной).
    static final String THEME_GREEN = "green";   // мятный (по умолчанию)
    static final String THEME_CYAN = "cyan";     // голубой
    static final String THEME_BLUE = "blue";     // синий
    static final String THEME_VIOLET = "violet"; // фиолетовый
    static final String THEME_PINK = "pink";     // розовый
    static final String THEME_AMBER = "amber";   // янтарный

    // палитра (зависит от основной темы, см. applyTheme), поэтому не final
    static int BG;          // базовый фон
    static int PANEL;       // стеклянные панели (полупрозрачные)
    static int PANEL2;      // вторая подложка (прозрачнее)
    static int LINE;        // линии/рамки
    static int EDGE;        // кромка стекла
    static int TEXT;        // основной текст
    static int MUTED;       // приглушённый текст
    static int RED;         // ошибки/удаление
    static int HANDLE;      // «ручка» шторки
    static int SHEET_TOP, SHEET_BOT, SHEET_TOP_BLUR, SHEET_BOT_BLUR; // цвета шторки (без blur / поверх blur)
    private static int GLASS_TOP, GLASS_MID, GLASS_BOT; // градиент стеклянных карточек
    private static String BASE = BASE_DARK;             // текущая база (нужна пресетам стекла)
    static final int ON_ACCENT = 0xFF07130D; // текст на акцентной заливке: тёмный — читается на любом пастельном акценте

    // акцент (меняется цветовой темой)
    static int ACCENT;       // заливка: кнопки, активные вкладки, выбранные даты
    static int ACCENT_TEXT;  // акцент для текста/иконок на подложке (на светлой теме — затемнённый)
    static int ACCENT_BG;    // подложка с лёгким акцентом
    static int ACCENT_LINE;  // акцентная рамка

    static {
        applyTheme(BASE_DARK, THEME_GREEN);
    }

    static boolean isTheme(String theme) {
        return THEME_GREEN.equals(theme) || THEME_CYAN.equals(theme) || THEME_BLUE.equals(theme)
                || THEME_VIOLET.equals(theme) || THEME_PINK.equals(theme) || THEME_AMBER.equals(theme);
    }

    static boolean isBase(String base) {
        return BASE_LIGHT.equals(base) || BASE_DARK.equals(base) || BASE_AMOLED.equals(base);
    }

    // Применяю основную тему (фон/подложки/текст) и акцент. Неизвестные значения → тёмная + мятный.
    // После смены темы экран пересобирается заново (buildRoot), чтобы перекрасились все вьюхи.
    static void applyTheme(String base, String theme) {
        BASE = base;
        if (BASE_AMOLED.equals(base)) {
            BG = 0xFF000000; // AMOLED — просто чёрный фон, без бликов и картинок
            PANEL = 0xCC1C1C20;
            PANEL2 = 0x991C1C20;
            LINE = 0x26FFFFFF;
            EDGE = 0x4DFFFFFF;
            TEXT = 0xFFFFFFFF;
            MUTED = 0xFF9CA3AF;
            RED = 0xFFFF6B6B;
            HANDLE = 0x66FFFFFF;
            SHEET_TOP = 0xFA141417;
            SHEET_BOT = 0xF20B0B0D;
            SHEET_TOP_BLUR = 0xCC1E1E23;
            SHEET_BOT_BLUR = 0xB8141417;
            // карточки/кнопки чуть темнее, чтобы по яркости не выделялись на фоне матового дока
            GLASS_TOP = 0xE61A1A1E;
            GLASS_MID = 0xE6131316;
            GLASS_BOT = 0xE60D0D0F;
        } else if (BASE_LIGHT.equals(base)) {
            BG = 0xFFFFFFFF; // светлая — чистый белый фон
            PANEL = 0xB3FFFFFF;
            PANEL2 = 0xCCDDE5F0;
            LINE = 0x1A0B1220;
            EDGE = 0x1F0B1220; // на белом кромка стекла — тонкая тёмная линия
            TEXT = 0xFF0B1220;
            MUTED = 0xFF5B6472;
            RED = 0xFFD92D20;
            HANDLE = 0x660B1220;
            SHEET_TOP = 0xFAFFFFFF;
            SHEET_BOT = 0xF2F5F7FB;
            SHEET_TOP_BLUR = 0xD9FFFFFF;
            SHEET_BOT_BLUR = 0xCCF4F6FA;
            GLASS_TOP = 0xF7FFFFFF;
            GLASS_MID = 0xEDFFFFFF;
            GLASS_BOT = 0xE6F1F4F9;
        } else {
            BG = 0xFF06080D; // тёмная — сплошной тёмный фон
            PANEL = 0xB3151A24;
            PANEL2 = 0x8C1A2030;
            LINE = 0x33FFFFFF;
            EDGE = 0x59FFFFFF;
            TEXT = 0xFFFFFFFF;
            MUTED = 0xFF9CA3AF;
            RED = 0xFFFF6B6B;
            HANDLE = 0x66FFFFFF;
            SHEET_TOP = 0xF5161B26;
            SHEET_BOT = 0xED121722;
            SHEET_TOP_BLUR = 0xC71D2433;
            SHEET_BOT_BLUR = 0xB3121722;
            GLASS_TOP = 0xCC202940;
            GLASS_MID = 0xC0161C29;
            GLASS_BOT = 0xB80F131C;
        }

        int accent, accentText;
        if (THEME_CYAN.equals(theme)) { accent = 0xFF6BE8FF; accentText = 0xFF0B7C99; }
        else if (THEME_BLUE.equals(theme)) { accent = 0xFF7CB8FF; accentText = 0xFF2563C4; }
        else if (THEME_VIOLET.equals(theme)) { accent = 0xFFB79CFF; accentText = 0xFF5B3FC4; }
        else if (THEME_PINK.equals(theme)) { accent = 0xFFFF8FB8; accentText = 0xFFC2256A; }
        else if (THEME_AMBER.equals(theme)) { accent = 0xFFFFC46B; accentText = 0xFF9A5B00; }
        else { accent = 0xFF7CFFB2; accentText = 0xFF15855A; }
        ACCENT = accent;
        boolean light = BASE_LIGHT.equals(base);
        ACCENT_TEXT = light ? accentText : accent; // на светлом фоне пастель не читается — берём глубокий оттенок
        ACCENT_BG = (accent & 0x00FFFFFF) | (light ? 0x33000000 : 0x1A000000);
        ACCENT_LINE = (accent & 0x00FFFFFF) | 0x4D000000;
    }

    static int dpi(Context c, float v) {
        return Math.round(v * c.getResources().getDisplayMetrics().density);
    }

    // скруглённая подложка
    static GradientDrawable bg(int radius, int color) {
        GradientDrawable d = new GradientDrawable();
        d.setCornerRadius(radius);
        d.setColor(color);
        return d;
    }

    static GradientDrawable bg(int radius, int color, int stroke, int strokeWidth) {
        GradientDrawable d = bg(radius, color);
        d.setStroke(strokeWidth, stroke);
        return d;
    }

    // «Стеклянная» подложка: диагональный градиент (светлее вверху слева) + светлая кромка.
    static GradientDrawable glassBg(Context c, int radiusDp) {
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR,
                new int[]{GLASS_TOP, GLASS_MID, GLASS_BOT});
        d.setCornerRadius(dpi(c, radiusDp));
        d.setStroke(dpi(c, 1), EDGE);
        return d;
    }

    // Акцентное «стекло»: прозрачная тонированная заливка с градиентом и акцентной кромкой.
    // Использую вместо сплошной заливки акцентом (активная вкладка, выбранная дата, плитки настроек).
    static GradientDrawable accentGlass(Context c, int radiusDp) {
        int rgb = ACCENT & 0x00FFFFFF;
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{
                rgb | 0x66000000, rgb | 0x3D000000, rgb | 0x24000000
        });
        d.setCornerRadius(dpi(c, radiusDp));
        d.setStroke(dpi(c, 1), rgb | 0x8C000000);
        return d;
    }

    // ---------- шрифты ----------

    // Inter (открытый аналог SF Pro из iOS) лежит в assets/fonts; один вариативный файл,
    // начертание задаю осью wght. Если шрифт не загрузился — молча остаёмся на системном.
    private static Typeface REGULAR, BOLD;

    private static void initFonts(Context c) {
        if (REGULAR != null) return;
        try {
            AssetManager am = c.getApplicationContext().getAssets();
            REGULAR = new Typeface.Builder(am, "fonts/Inter.ttf").setFontVariationSettings("'wght' 430").build();
            BOLD = new Typeface.Builder(am, "fonts/Inter.ttf").setFontVariationSettings("'wght' 700").build();
            if (REGULAR == null || BOLD == null) throw new IllegalStateException("font");
        } catch (Throwable t) {
            REGULAR = Typeface.DEFAULT;
            BOLD = Typeface.DEFAULT_BOLD;
        }
    }

    static Typeface fontRegular(Context c) {
        initFonts(c);
        return REGULAR;
    }

    static Typeface fontBold(Context c) {
        initFonts(c);
        return BOLD;
    }

    static TextView text(Context c, String s, float size, int color, boolean bold) {
        TextView t = new TextView(c);
        t.setText(s == null ? "" : s);
        t.setTextSize(size);
        t.setTextColor(color);
        t.setTypeface(bold ? fontBold(c) : fontRegular(c));
        return t;
    }

    static TextView text(Context c, String s, float size, int color) {
        return text(c, s, size, color, false);
    }

    static LinearLayout row(Context c) {
        LinearLayout l = new LinearLayout(c);
        l.setOrientation(LinearLayout.HORIZONTAL);
        l.setGravity(Gravity.CENTER_VERTICAL);
        return l;
    }

    // кнопка-стекло со скруглённой подложкой и пружинным откликом на нажатие
    static View button(Context c, String label, int textColor, View.OnClickListener onClick) {
        TextView t = text(c, label, 13, textColor, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(dpi(c, 14), dpi(c, 11), dpi(c, 14), dpi(c, 11));
        t.setBackground(glassBg(c, 13));
        t.setOnClickListener(onClick);
        pressable(t);
        return t;
    }

    // вертикальный отступ
    static void gap(LinearLayout parent, Context c, int dpValue) {
        View v = new View(c);
        v.setLayoutParams(new LinearLayout.LayoutParams(1, dpi(c, dpValue)));
        parent.addView(v);
    }

    // ---------- стекло и размытие ----------

    // Фон приложения: сплошной цвет темы (белый / тёмный / чёрный AMOLED), без бликов и узоров.
    static View glass(Context c) {
        return new GlassView(c);
    }

    static final class GlassView extends View {
        GlassView(Context c) {
            super(c);
        }

        @Override
        protected void onDraw(Canvas canvas) {
            canvas.drawColor(BG);
        }
    }

    // Плавающая матовая панель (шапка, нижний док): рисует под собой размытую уменьшенную
    // копию прокручиваемого контента, сверху — морозный тон и тонкую кромку. Размытие своё:
    // несколько проходов box-blur по маленькому растру — быстро, без сторонних библиотек.
    static final class BlurPanel extends FrameLayout {
        private static final float DOWNSCALE = 4f; // копия в 4 раза меньше — размывать дёшево
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG | Paint.FILTER_BITMAP_FLAG);
        private final Paint edgePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final Path shape = new Path();
        private final RectF rect = new RectF();
        private View source;
        private float radius;
        private int tintTop, tintBottom;
        private int edgeColor;
        private float edgeWidth;
        private int blurRadius;
        private Bitmap small;
        private Canvas smallCanvas;
        private int[] blurTmp;
        private boolean dirty = true;

        BlurPanel(Context c) {
            super(c);
            setWillNotDraw(false);
            edgePaint.setStyle(Paint.Style.STROKE);
        }

        // Что размывать под панелью (обычно прокручиваемый контент; панель не должна быть его потомком).
        void setSource(View src) {
            source = src;
            dirty = true;
            invalidate();
        }

        // Переснять размытый фон (после скролла, смены экрана, сдвига панели).
        void refresh() {
            dirty = true;
            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            int w = getWidth(), h = getHeight();
            if (w <= 0 || h <= 0) return;
            float r = Math.min(radius, Math.min(w, h) / 2f);
            rect.set(0, 0, w, h);
            shape.reset();
            shape.addRoundRect(rect, r, r, Path.Direction.CW);
            int save = canvas.save();
            canvas.clipPath(shape);

            boolean blurOn = source != null && source.getWidth() > 0 && source.getHeight() > 0;
            if (blurOn) {
                int bw = Math.max(1, Math.round(w / DOWNSCALE));
                int bh = Math.max(1, Math.round(h / DOWNSCALE));
                if (small == null || small.getWidth() != bw || small.getHeight() != bh) {
                    small = Bitmap.createBitmap(bw, bh, Bitmap.Config.ARGB_8888);
                    smallCanvas = new Canvas(small);
                    blurTmp = new int[bw * bh];
                    dirty = true;
                }
                if (dirty) {
                    dirty = false;
                    snapshot(bw, bh, w, h);
                }
                canvas.drawBitmap(small, null, rect, paint);
            } else {
                canvas.drawColor(BG);
            }
            // морозный тон: сверху светлее, к низу плотнее
            paint.setShader(new LinearGradient(0, 0, 0, h, tintTop, tintBottom, Shader.TileMode.CLAMP));
            canvas.drawRect(0, 0, w, h, paint);
            paint.setShader(null);
            canvas.restoreToCount(save);

            edgePaint.setColor(edgeColor);
            edgePaint.setStrokeWidth(edgeWidth);
            canvas.drawPath(shape, edgePaint);
        }

        private void snapshot(int bw, int bh, int w, int h) {
            small.eraseColor(BG);
            int[] srcLoc = new int[2], myLoc = new int[2];
            source.getLocationInWindow(srcLoc);
            getLocationInWindow(myLoc);
            smallCanvas.save();
            smallCanvas.scale(1f / DOWNSCALE, 1f / DOWNSCALE);
            // draw(Canvas) не применяет собственный скролл вьюхи — учитываю его вручную
            int sx = source.getScrollX(), sy = source.getScrollY();
            smallCanvas.translate(srcLoc[0] - sx - myLoc[0], srcLoc[1] - sy - myLoc[1]);
            // рисуем только полосу контента, попадающую под панель
            float ox = myLoc[0] - srcLoc[0] + sx, oy = myLoc[1] - srcLoc[1] + sy;
            smallCanvas.clipRect(ox, oy, ox + w, oy + h);
            source.draw(smallCanvas);
            smallCanvas.restore();

            small.getPixels(blurTmp, 0, bw, 0, 0, bw, bh);
            blur(blurTmp, bw, bh, blurRadius);
            small.setPixels(blurTmp, 0, bw, 0, 0, bw, bh);
        }

        // Три прохода box-blur (горизонталь + вертикаль): на маленьком растре даёт мягкое матовое размытие.
        private static void blur(int[] pix, int w, int h, int r) {
            if (r <= 0 || w <= 0 || h <= 0) return;
            int[] tmp = new int[pix.length];
            for (int pass = 0; pass < 3; pass++) {
                boxH(pix, tmp, w, h, r);
                boxV(tmp, pix, w, h, r);
            }
        }

        private static void boxH(int[] in, int[] out, int w, int h, int r) {
            int div = 2 * r + 1;
            for (int y = 0; y < h; y++) {
                int row = y * w;
                int sa = 0, sr = 0, sg = 0, sb = 0;
                for (int i = -r; i <= r; i++) {
                    int c = in[row + clamp(i, 0, w - 1)];
                    sa += c >>> 24;
                    sr += (c >> 16) & 255;
                    sg += (c >> 8) & 255;
                    sb += c & 255;
                }
                for (int x = 0; x < w; x++) {
                    out[row + x] = ((sa / div) << 24) | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                    int oldC = in[row + clamp(x - r, 0, w - 1)];
                    int newC = in[row + clamp(x + r + 1, 0, w - 1)];
                    sa += (newC >>> 24) - (oldC >>> 24);
                    sr += ((newC >> 16) & 255) - ((oldC >> 16) & 255);
                    sg += ((newC >> 8) & 255) - ((oldC >> 8) & 255);
                    sb += (newC & 255) - (oldC & 255);
                }
            }
        }

        private static void boxV(int[] in, int[] out, int w, int h, int r) {
            int div = 2 * r + 1;
            for (int x = 0; x < w; x++) {
                int sa = 0, sr = 0, sg = 0, sb = 0;
                for (int i = -r; i <= r; i++) {
                    int c = in[clamp(i, 0, h - 1) * w + x];
                    sa += c >>> 24;
                    sr += (c >> 16) & 255;
                    sg += (c >> 8) & 255;
                    sb += c & 255;
                }
                for (int y = 0; y < h; y++) {
                    out[y * w + x] = ((sa / div) << 24) | ((sr / div) << 16) | ((sg / div) << 8) | (sb / div);
                    int oldC = in[clamp(y - r, 0, h - 1) * w + x];
                    int newC = in[clamp(y + r + 1, 0, h - 1) * w + x];
                    sa += (newC >>> 24) - (oldC >>> 24);
                    sr += ((newC >> 16) & 255) - ((oldC >> 16) & 255);
                    sg += ((newC >> 8) & 255) - ((oldC >> 8) & 255);
                    sb += (newC & 255) - (oldC & 255);
                }
            }
        }

        private static int clamp(int v, int lo, int hi) {
            return v < lo ? lo : (v > hi ? hi : v);
        }
    }

    // Пресет матовой панели под текущую тему: полупрозрачный тон оставляет видимым размытый контент.
    static BlurPanel blurPanel(Context c, int radiusDp) {
        boolean light = BASE_LIGHT.equals(BASE);
        boolean amoled = BASE_AMOLED.equals(BASE);
        BlurPanel p = new BlurPanel(c);
        p.radius = dpi(c, radiusDp);
        p.tintTop = light ? 0x99FFFFFF : (amoled ? 0x9E0D0D10 : 0xA6121722);
        p.tintBottom = light ? 0x8CFFFFFF : (amoled ? 0x8C000000 : 0x8C080B11);
        p.edgeColor = light ? 0x240B1220 : 0x47FFFFFF;
        p.edgeWidth = dpi(c, 1);
        p.blurRadius = light ? 5 : 6;
        return p;
    }

    // Стеклянная коробка под иконку-кнопку (кружок ⚙ и т.п.).
    static FrameLayout glassBox(Context c, int radiusDp) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(glassBg(c, radiusDp));
        return f;
    }

    // Стеклянная «таблетка»: активная — акцентная, обычная — матовая.
    static FrameLayout glassChip(Context c, int radiusDp, boolean active) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(active ? accentGlass(c, radiusDp) : glassBg(c, radiusDp));
        return f;
    }

    // Карточка-стекло (FrameLayout-обёртка, контент кладётся внутрь).
    static FrameLayout glassCard(Context c, int radiusDp, int pad) {
        FrameLayout f = new FrameLayout(c);
        f.setBackground(glassBg(c, radiusDp));
        f.setPadding(pad, pad, pad, pad);
        return f;
    }

    // Фон нижней шторки: скруглены только верхние углы; при системном blur — полупрозрачнее, чтобы фон просвечивал.
    static GradientDrawable sheetBg(Context c, int radiusDp, boolean blur) {
        int top = blur ? SHEET_TOP_BLUR : SHEET_TOP, bot = blur ? SHEET_BOT_BLUR : SHEET_BOT;
        GradientDrawable d = new GradientDrawable(GradientDrawable.Orientation.TOP_BOTTOM, new int[]{top, bot});
        float r = dpi(c, radiusDp);
        d.setCornerRadii(new float[]{r, r, r, r, 0, 0, 0, 0});
        d.setStroke(dpi(c, 1), EDGE);
        return d;
    }

    // ---------- пружинные анимации ----------

    // Пружинный интерполятор: затухающие колебания вокруг цели, x(1) = 1.
    // decay — скорость затухания, freq — жёсткость (freq > decay). Чем меньше decay, тем заметнее отскок.
    static TimeInterpolator spring(float decay, float freq) {
        final float d = decay;
        final float w = (float) Math.sqrt(freq * freq - decay * decay);
        final float end = springAt(1f, d, w);
        return new TimeInterpolator() {
            public float getInterpolation(float t) {
                return springAt(t, d, w) / end;
            }
        };
    }

    private static float springAt(float t, float d, float w) {
        return 1f - (float) (Math.exp(-d * t) * (Math.cos(w * t) + d / w * Math.sin(w * t)));
    }

    // упругая пружина — ТОЛЬКО для отклика кнопок на нажатие
    static TimeInterpolator bouncy() {
        return spring(5.0f, 12.5f);
    }

    // Кривая в духе Apple (как у листов и переходов в iOS): быстрый разгон, мягкое торможение, без отскока.
    static TimeInterpolator apple() {
        return new PathInterpolator(0.32f, 0.72f, 0f, 1f);
    }

    // Отклик на нажатие: сжатие + возврат пружиной. Возвращаю false,
    // чтобы не перехватывать клик — штатный OnClickListener продолжает работать.
    static void pressable(final View v) {
        final float pressed = 0.93f;
        v.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View view, MotionEvent e) {
                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    view.animate().cancel();
                    view.animate().scaleX(pressed).scaleY(pressed).alpha(0.8f)
                            .setDuration(80).setInterpolator(new DecelerateInterpolator()).start();
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    view.animate().cancel();
                    view.animate().scaleX(1f).scaleY(1f).alpha(1f)
                            .setDuration(460).setInterpolator(bouncy()).start();
                }
                return false;
            }
        });
    }

    // Появление блока: мягкий подъём снизу с лёгким увеличением (кривая Apple, без отскока).
    static void popIn(final View v, int delayMs) {
        Context c = v.getContext();
        v.animate().cancel();
        v.setAlpha(0f);
        v.setTranslationX(0f); // сбрасываю возможный сдвиг от прерванного slideIn
        v.setTranslationY(dpi(c, 22));
        v.setScaleX(0.97f);
        v.setScaleY(0.97f);
        v.animate().alpha(1f).translationY(0f).scaleX(1f).scaleY(1f)
                .setStartDelay(delayMs).setDuration(420)
                .setInterpolator(apple()).start();
    }

    // Смена вкладки «как у Apple»: новый экран плавно въезжает сбоку и проявляется (dx > 0 — справа).
    static void slideIn(final View v, float dx, int delayMs) {
        Context c = v.getContext();
        v.animate().cancel();
        v.setAlpha(0f);
        v.setTranslationX(dx);
        v.setTranslationY(dpi(c, 8));
        v.setScaleX(0.985f);
        v.setScaleY(0.985f);
        v.animate().alpha(1f).translationX(0f).translationY(0f).scaleX(1f).scaleY(1f)
                .setStartDelay(delayMs).setDuration(480)
                .setInterpolator(apple()).start();
    }
}
