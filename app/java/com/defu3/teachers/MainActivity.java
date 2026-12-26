package com.defu3.teachers;

import android.Manifest;
import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Color;
import android.graphics.RenderEffect;
import android.graphics.Shader;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.HapticFeedbackConstants;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.view.WindowInsets;
import android.view.WindowInsetsController;
import android.view.WindowManager;
import android.view.animation.AccelerateInterpolator;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.HorizontalScrollView;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import com.defu3.teachers.core.DateParser;
import com.defu3.teachers.core.GroupMatcher;
import com.defu3.teachers.core.Model;
import com.defu3.teachers.core.PdfParser;
import com.defu3.teachers.core.TeacherParser;

import java.io.File;
import java.io.FileOutputStream;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

// Главный (и единственный) экран. Весь UI собираю вручную из обычных вьюх,
// без WebView и прочего. Три вкладки внизу: расписание, звонки, настройки.
// Плюс отдельный режим "выбор группы", когда группа ещё не задана.

public class MainActivity extends Activity {
    private static final int REQ_NOTIFY = 33;

    // Три сетки пар — ровно как в расписании звонков.
    private static final String[] TIMES_MONDAY = {"09:10 – 10:40", "11:00 – 12:30", "12:50 – 14:20", "14:30 – 16:00"};
    private static final String[] TIMES_WEEKDAY = {"08:30 – 10:00", "10:20 – 11:50", "12:10 – 13:40", "13:50 – 15:20"};
    private static final String[] TIMES_SAT = {"08:30 – 09:50", "10:00 – 11:20", "11:30 – 12:50", "13:00 – 14:20"};
    private static final String TALKS_TIME = "08:30 – 09:00";

    private final ExecutorService exec = Executors.newSingleThreadExecutor();

    private Store store;
    private Repo repo;
    private boolean teacherMode; // true — преподы, false — студенты (группы); переключается тапом по заголовку

    private LinearLayout body;   // контент, пересобираю под каждую вкладку
    private Ui.BlurPanel header; // плавающая матовая шапка (размывает контент под собой)
    private Ui.BlurPanel nav;    // нижний док: матовая панель, бегущая пилюля и ряд вкладок
    // отступы системных панелей (edge-to-edge): экран рисуется и под статус-баром, и под жестовой полоской
    private int insetTop, insetBottom, insetLeft, insetRight, insetIme;
    private View navPill;        // акцентная «пилюля», скользящая под активной вкладкой
    private View backdrop;       // корневой экран — его размывает системный blur под шторкой
    private LinearLayout navRow; // ряд вкладок (ловит касания всей полосой)
    private final View[] navItems = new View[3];
    private final TextView[] navLabels = new TextView[3];
    private final ImageView[] navIcons = new ImageView[3];
    private int navHover = -1;       // вкладка, подсвеченная сейчас (при удержании — под пальцем)
    private boolean navDragging;     // палец зажат на док-панели и ездит по вкладкам
    private ValueAnimator navPillAnim; // текущая анимация «стекания» пилюли на вкладку
    private TextView gear;
    private TextView headerTitle; // заголовок шапки: заодно кнопка переключения «преподаватели ↔ студенты»
    private TextView headerHint;  // подсказка под заголовком, как сменить режим
    private LinearLayout headerSwitch; // заголовок + подсказка: единая кликабельная область

    private int tab;             // 0 расписание, 1 звонки, 2 настройки
    private boolean groupMode;   // показываем выбор группы

    private List<String> groups = new ArrayList<String>();
    private List<LocalDate> dates = new ArrayList<LocalDate>();
    private LocalDate selected;
    private int scheduleRequest;
    private Repo.Result result;  // последний результат расписания (null = грузим)
    private boolean datesLoaded; // даты уже загрузили (успешно или с ошибкой)
    private boolean notifyAsked;
    private String pendingDate;

    private boolean introPending; // идёт смена экрана — карточкам можно «выезжать» каскадом
    private int shownTab = -1;    // вкладка, которая сейчас на экране (для направления перехода)
    private ScrollView scroller;  // прокрутка контента
    private View sheetOverlay;    // открытая шторка (оверлей поверх контента)
    private Runnable sheetClose;  // как её закрыть (для кнопки «назад»)

    // Матовые панели переснимают размытый фон только когда под ними что-то меняется
    // (скролл — по слушателю, смена экрана/анимация — коротким циклом refresh).
    private final Handler glassHandler = new Handler(Looper.getMainLooper());
    private long wakeUntil;
    private final Runnable chromeWake = new Runnable() {
        public void run() {
            if (header != null) header.refresh();
            if (nav != null) nav.refresh();
            if (SystemClock.uptimeMillis() < wakeUntil) glassHandler.postDelayed(this, 32);
        }
    };

    // Кого сейчас ищем в расписании: преподавателя или студенческую группу.
    private String selectedPerson() {
        return teacherMode ? store.teacher() : store.studentGroup();
    }

    // Переключение режима по тапу на заголовок шапки.
    private void switchMode() {
        teacherMode = !teacherMode;
        store.setTeacherMode(teacherMode);
        tab = 0;
        groupMode = false;
        result = null;
        selected = null;
        dates = new ArrayList<LocalDate>();
        datesLoaded = false;
        shownTab = -1;
        if (headerTitle != null) {
            headerTitle.setText(teacherMode ? "Teachers'" : "Students'");
            if (headerHint != null) {
                headerHint.setText(teacherMode ? "Нажми, чтобы сменить на ученика"
                        : "Нажми, чтобы сменить на преподавателя");
            }
        }
        showScreen();
        loadDates(false);
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        PdfBox.init(this);
        Notifier.channel(this);
        store = new Store(this);
        teacherMode = store.teacherMode();
        Ui.applyTheme(store.baseTheme(), store.theme());
        repo = new Repo(store);

        Intent intent = getIntent();
        if (intent != null) pendingDate = intent.getStringExtra("date");

        applyBars();
        setContentView(buildRoot());
        showScreen();
        if (!selectedPerson().isEmpty()) {
            loadDates(false);
            maybeAskNotifications();
        }
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        if (intent != null) {
            pendingDate = intent.getStringExtra("date");
            if (pendingDate != null && !selectedPerson().isEmpty()) {
                tab = 0;
                groupMode = false;
                selected = null; // чтобы дата из уведомления применилась, даже если приложение уже открыто
                loadDates(false);
            }
        }
    }

    @Override
    protected void onResume() {
        super.onResume();
        if (!selectedPerson().isEmpty() && store.notifyEnabled() && notificationsGranted()) {
            Notifier.schedule(this, true);
        }
    }

    @Override
    protected void onDestroy() {
        super.onDestroy();
        exec.shutdownNow();
    }

    // ---------- каркас ----------

    private View buildRoot() {
        // фон — сплошной цвет темы (без бликов и картинок)
        FrameLayout frame = new FrameLayout(this);
        backdrop = frame;
        frame.addView(Ui.glass(this), new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // шапка — матовая панель: размывает контент, уходящий под неё при прокрутке
        header = Ui.blurPanel(this, 26);
        header.setPadding(Ui.dpi(this, 18), Ui.dpi(this, 9), Ui.dpi(this, 9), Ui.dpi(this, 9));
        headerTitle = Ui.text(this, teacherMode ? "Teachers'" : "Students'", 17, Ui.TEXT, true);
        headerHint = Ui.text(this, teacherMode ? "Нажми, чтобы сменить на ученика"
                : "Нажми, чтобы сменить на преподавателя", 10.5f, Ui.MUTED);
        headerHint.setPadding(0, Ui.dpi(this, 1), 0, 0);
        headerSwitch = new LinearLayout(this);
        headerSwitch.setOrientation(LinearLayout.VERTICAL);
        headerSwitch.addView(headerTitle);
        headerSwitch.addView(headerHint);
        headerSwitch.setContentDescription("Переключить режим");
        FrameLayout.LayoutParams titleLp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER_VERTICAL);
        titleLp.rightMargin = Ui.dpi(this, 46);
        headerSwitch.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                switchMode();
            }
        });
        Ui.pressable(headerSwitch);
        header.addView(headerSwitch, titleLp);
        gear = Ui.text(this, "⚙", 19, Ui.TEXT, true);
        gear.setTypeface(android.graphics.Typeface.DEFAULT_BOLD); // в Inter нет символа шестерёнки
        gear.setGravity(Gravity.CENTER);
        FrameLayout gearGlass = Ui.glassBox(this, 19); // стеклянный кружок-кнопка
        gearGlass.addView(gear, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        gearGlass.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                tab = 2;
                showScreen();
            }
        });
        Ui.pressable(gearGlass);
        header.addView(gearGlass, new FrameLayout.LayoutParams(
                Ui.dpi(this, 38), Ui.dpi(this, 38), Gravity.END | Gravity.CENTER_VERTICAL));
        header.setElevation(Ui.dpi(this, 8));
        frame.addView(header, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.TOP));
        header.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                applyInsets();
            }
        });

        // контент прокручивается под шапкой и доком: так стекло бара по-настоящему
        // просвечивает карточки, а не лежит на глухой тёмной подложке
        scroller = new ScrollView(this);
        scroller.setFillViewport(true);
        scroller.setVerticalScrollBarEnabled(false);
        scroller.setClipToPadding(false);
        body = new LinearLayout(this);
        body.setOrientation(LinearLayout.VERTICAL);
        body.setPadding(Ui.dpi(this, 16), Ui.dpi(this, 4), Ui.dpi(this, 16), Ui.dpi(this, 16));
        scroller.addView(body);
        frame.addView(scroller, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));
        header.setSource(scroller); // под шапкой — размываемый контент
        scroller.setOnScrollChangeListener(new View.OnScrollChangeListener() {
            public void onScrollChange(View v, int sx, int sy, int osx, int osy) {
                if (header != null) header.refresh();
                if (nav != null) nav.refresh();
            }
        });

        // нижнее меню — плавающая матовая «док-панель»: иконки + подписи,
        // а под активной вкладкой ездит акцентная пилюля. Панель можно зажать и, не отпуская,
        // водить пальцем по вкладкам (как в Telegram) — подсветка следует за пальцем.
        nav = Ui.blurPanel(this, 999); // полностью скруглённая капсула — как у активной пилюли
        nav.setSource(scroller); // под доком — тот же размываемый контент
        FrameLayout inner = new FrameLayout(this);
        int np = Ui.dpi(this, 6);
        inner.setPadding(np, np, np, np);
        navPill = new View(this);
        navPill.setBackground(Ui.accentGlass(this, 999)); // та же капсульная форма, что и у дока
        inner.addView(navPill, new FrameLayout.LayoutParams(0, FrameLayout.LayoutParams.MATCH_PARENT));
        navRow = new LinearLayout(this);
        navRow.setOrientation(LinearLayout.HORIZONTAL);
        addNavItem(navRow, "Расписание", R.drawable.ic_nav_schedule, 0);
        addNavItem(navRow, "Звонки", R.drawable.ic_nav_bells, 1);
        addNavItem(navRow, "Настройки", R.drawable.ic_nav_settings, 2);
        inner.addView(navRow, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        nav.addView(inner, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));
        navRow.setOnTouchListener(new View.OnTouchListener() {
            public boolean onTouch(View v, MotionEvent e) {
                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    navDragging = true;
                    navHover = -1;
                    navFollow(e.getX()); // пилюля сразу «подтекает» под палец
                    nav.refresh();       // док сдвигается по дуге — переснимаю фон под ним
                    return true;
                }
                if (action == MotionEvent.ACTION_MOVE) {
                    if (navDragging) {
                        navFollow(e.getX());
                        nav.refresh();
                    }
                    return true;
                }
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    boolean was = navDragging;
                    navDragging = false;
                    if (!was) return true;
                    wakeChrome(360); // пока док возвращается на место, размытие обновляется каждый кадр
                    // бар плавно соскальзывает обратно в центр (без отскоков и подпрыгиваний)
                    nav.animate().cancel();
                    nav.animate().translationX(0f).translationY(0f).setDuration(340)
                            .setInterpolator(Ui.apple()).start();
                    int target = action == MotionEvent.ACTION_UP && navHover >= 0 ? navHover : tab;
                    tintNav(target);
                    if (target != tab) {
                        tab = target;
                        showScreen(); // переключаю экран на вкладку, где отпустили палец
                    } else {
                        movePill(target, true); // пилюля мягко «стекает» на вкладку
                    }
                    return true;
                }
                return false;
            }
        });
        nav.setElevation(Ui.dpi(this, 8));
        frame.addView(nav, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM));
        nav.addOnLayoutChangeListener(new View.OnLayoutChangeListener() {
            public void onLayoutChange(View v, int l, int t, int r, int b, int ol, int ot, int or, int ob) {
                applyInsets();
            }
        });

        frame.setOnApplyWindowInsetsListener(new View.OnApplyWindowInsetsListener() {
            @SuppressWarnings("deprecation")
            public WindowInsets onApplyWindowInsets(View v, WindowInsets insets) {
                if (Build.VERSION.SDK_INT >= 30) {
                    insetTop = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()).top;
                    insetBottom = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()).bottom;
                    insetLeft = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()).left;
                    insetRight = insets.getInsets(WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout()).right;
                    insetIme = insets.getInsets(WindowInsets.Type.ime()).bottom;
                } else {
                    // до Android 11 системные отступы приходят «по старинке»; клавиатура там уже в нижнем
                    insetTop = insets.getSystemWindowInsetTop();
                    insetBottom = insets.getSystemWindowInsetBottom();
                    insetLeft = insets.getSystemWindowInsetLeft();
                    insetRight = insets.getSystemWindowInsetRight();
                    insetIme = 0;
                }
                applyInsets();
                return insets;
            }
        });
        applyInsets(); // начальные отступы до прихода первых insets (совпадут после layout)
        frame.requestApplyInsets();
        return frame;
    }

    // Раскладываю плавающие шапку и док с учётом системных панелей и клавиатуры.
    // Контент получает padding, чтобы крайние карточки можно было доскроллить над доком,
    // а сама прокрутка при этом не обрезается — карточки уходят под стекло.
    private void applyInsets() {
        if (header == null || scroller == null || nav == null) return;
        int gap = Ui.dpi(this, 10);
        int side = Ui.dpi(this, 12);
        setMargins(header, insetLeft + side, insetTop + gap, insetRight + side, 0);
        setMargins(nav, insetLeft + side, 0, insetRight + side, insetBottom + gap);

        int headerH = Math.max(header.getHeight(), Ui.dpi(this, 56));
        int navH = Math.max(nav.getHeight(), Ui.dpi(this, 64));
        int top = insetTop + gap + headerH + Ui.dpi(this, 6);
        // запас снизу: док + зазор, а когда открыта клавиатура — ещё и её высота
        int bottom = insetBottom + gap + navH + Ui.dpi(this, 14);
        if (insetIme > 0) bottom = Math.max(bottom, insetIme + Ui.dpi(this, 14));
        int pl = insetLeft, pr = insetRight;
        if (scroller.getPaddingLeft() != pl || scroller.getPaddingTop() != top
                || scroller.getPaddingRight() != pr || scroller.getPaddingBottom() != bottom) {
            scroller.setPadding(pl, top, pr, bottom);
            header.refresh(); // панели сдвинулись — переснимаю фон под ними
            nav.refresh();
        }
    }

    private static void setMargins(View v, int l, int t, int r, int b) {
        ViewGroup.MarginLayoutParams lp = (ViewGroup.MarginLayoutParams) v.getLayoutParams();
        if (lp.leftMargin == l && lp.topMargin == t && lp.rightMargin == r && lp.bottomMargin == b) return;
        lp.setMargins(l, t, r, b);
        v.setLayoutParams(lp);
    }

    // Одна вкладка дока: иконка + подпись; сама вкладка — вертикальный столбик.
    private TextView addNavItem(LinearLayout row, String label, int iconRes, final int index) {
        LinearLayout item = new LinearLayout(this);
        item.setOrientation(LinearLayout.VERTICAL);
        item.setGravity(Gravity.CENTER);
        item.setPadding(0, Ui.dpi(this, 8), 0, Ui.dpi(this, 7));
        ImageView icon = new ImageView(this);
        icon.setImageResource(iconRes);
        item.addView(icon, new LinearLayout.LayoutParams(Ui.dpi(this, 21), Ui.dpi(this, 21)));
        TextView t = Ui.text(this, label, 10.5f, Ui.MUTED, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(0, Ui.dpi(this, 2), 0, 0);
        item.addView(t);
        navItems[index] = item;
        navLabels[index] = t;
        navIcons[index] = icon;
        row.addView(item, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        return t;
    }

    // Цвета иконки/подписи под вкладку index. Возвращаю true, если подсвеченная вкладка сменилась.
    private boolean tintNav(int index) {
        boolean changed = navHover != index;
        int prev = navHover;
        navHover = index;
        for (int i = 0; i < navItems.length; i++) {
            int color = i == index ? Ui.ACCENT_TEXT : Ui.MUTED;
            navLabels[i].setTextColor(color);
            navIcons[i].setImageTintList(ColorStateList.valueOf(color));
        }
        if (changed) {
            // подсвеченная вкладка «подпрыгивает» и остаётся чуть крупнее, прежняя — обратно
            if (prev >= 0 && prev < navItems.length) {
                navItems[prev].animate().scaleX(1f).scaleY(1f).setDuration(220)
                        .setInterpolator(Ui.apple()).start();
            }
            navItems[index].animate().scaleX(1.05f).scaleY(1.05f).setDuration(260)
                    .setInterpolator(Ui.apple()).start();
        }
        return changed;
    }

    // Палец зажат и ведёт по доку: «жидкая» пилюля едет за пальцем (без скачков между вкладками)
    // и растягивается в сторону движения, как в Telegram. Ничего не масштабирую — пилюля всегда
    // внутри ряда и высотой ровно во вкладку, поэтому вёрстка не разъезжается.
    private void navFollow(float x) {
        View first = navItems[0];
        if (first == null || first.getWidth() == 0) return;
        if (navPillAnim != null) navPillAnim.cancel();
        nav.animate().cancel();
        int n = navItems.length;
        float w = first.getWidth();
        float rowLeft = first.getLeft(), rowRight = navItems[n - 1].getRight();

        // ближайшая к пальцу вкладка — её и подсвечиваем (+ лёгкая вибрация при смене)
        int nearest = 0;
        float best = Float.MAX_VALUE;
        for (int i = 0; i < n; i++) {
            float d = Math.abs(navItems[i].getLeft() + w / 2f - x);
            if (d < best) {
                best = d;
                nearest = i;
            }
        }
        if (tintNav(nearest) && nav != null) nav.performHapticFeedback(HapticFeedbackConstants.CLOCK_TICK);

        // непрерывная позиция: центр пилюли следует за пальцем (0..n-1), за краями — упирается
        float pos = (x - rowLeft) / w - 0.5f; // палец в центре вкладки i → pos == i
        pos = Math.max(0f, Math.min(n - 1f, pos));
        float left = rowLeft + pos * w;
        // «перелив»: чем дальше пилюля от центра ближайшей вкладки, тем шире (до ~22%)
        float off = Math.min(0.5f, Math.abs(left - navItems[nearest].getLeft()) / w);
        float width = w * (1f + off * 0.44f);
        left = Math.max(rowLeft, Math.min(rowRight - width, left - (width - w) / 2f));
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) navPill.getLayoutParams();
        lp.width = Math.round(width);
        lp.height = navItems[nearest].getHeight();
        navPill.setLayoutParams(lp);
        navPill.setTranslationX(left);

        // Бар чуть-чуть смещается за пилюлей по дуге малого радиуса (≈9dp): по горизонтали — к пальцу
        // (до 6dp), по вертикали — лёгкое «провисание» dy = dx²/2R (до 2dp). Без масштаба и отскоков.
        float half = (rowRight - rowLeft) / 2f - w / 2f; // ход центра пилюли от центра дока
        float u = half <= 0 ? 0f
                : Math.max(-1f, Math.min(1f, (left + width / 2f - (rowLeft + rowRight) / 2f) / half));
        nav.setTranslationX(Ui.dpi(this, 6f) * u);
        nav.setTranslationY(Ui.dpi(this, 2f) * u * u);
    }

    // «Бужу» матовые панели на время анимации/движения фона: размытый фон переснимается
    // каждые ~32 мс, затем панели снова рисуются только по событию (скролл, смена экрана).
    private void wakeChrome(int ms) {
        if (header == null || nav == null) return;
        wakeUntil = SystemClock.uptimeMillis() + Math.max(ms, 60);
        glassHandler.removeCallbacks(chromeWake);
        glassHandler.post(chromeWake);
    }

    // Привожу док к выбранной вкладке после перерисовки экрана (без тактильного отклика).
    private void selectNav(int index, boolean animate) {
        tintNav(index);
        movePill(index, animate);
    }

    // Пилюля «стекает» на вкладку index: плавно меняются и позиция, и ширина/высота (кривая Apple).
    private void movePill(final int index, final boolean animate) {
        if (navPill == null || navItems[index] == null) return;
        navPill.post(new Runnable() {
            public void run() {
                final View item = navItems[index];
                if (item.getWidth() == 0) return; // док ещё не разложен (онбординг)
                final FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) navPill.getLayoutParams();
                final float toLeft = item.getLeft(), toW = item.getWidth(), toH = item.getHeight();
                if (navPillAnim != null) navPillAnim.cancel();
                if (!animate || lp.width == 0) {
                    lp.width = (int) toW;
                    lp.height = (int) toH;
                    navPill.setLayoutParams(lp);
                    navPill.setTranslationX(toLeft);
                    return;
                }
                final float fromLeft = navPill.getTranslationX(), fromW = lp.width, fromH = lp.height;
                if (fromW == toW && fromH == toH && fromLeft == toLeft) return;
                ValueAnimator va = ValueAnimator.ofFloat(0f, 1f);
                va.setDuration(300);
                va.setInterpolator(Ui.apple());
                va.addUpdateListener(new ValueAnimator.AnimatorUpdateListener() {
                    public void onAnimationUpdate(ValueAnimator a) {
                        float t = a.getAnimatedFraction();
                        lp.width = Math.round(fromW + (toW - fromW) * t);
                        lp.height = Math.round(fromH + (toH - fromH) * t);
                        navPill.setLayoutParams(lp);
                        navPill.setTranslationX(fromLeft + (toLeft - fromLeft) * t);
                    }
                });
                navPillAnim = va;
                va.start();
            }
        });
    }

    // Собираю текущий экран по состоянию.
    private void showScreen() {
        boolean switchingTab = shownTab != tab;
        // направление перехода: на вкладку правее — экран влетает справа, левее — слева
        int dir = shownTab < 0 || !switchingTab ? 0 : (tab > shownTab ? 1 : -1);
        shownTab = tab;
        if (switchingTab && scroller != null) scroller.scrollTo(0, 0);

        body.removeAllViews();
        introPending = true; // карточки, созданные во время отрисовки, получат каскадное появление
        if (selectedPerson().isEmpty() || groupMode) {
            nav.setVisibility(View.GONE);
            gear.setVisibility(View.GONE);
            renderOnboarding();
        } else {
            nav.setVisibility(View.VISIBLE);
            gear.setVisibility(View.VISIBLE);
            selectNav(tab, switchingTab);
            if (tab == 0) renderMain();
            else if (tab == 1) renderBells();
            else renderSettings();
        }
        introPending = false;
        wakeChrome(700); // стекло шапки/дока видит анимацию контента под собой
        // плавная смена экрана: при смене вкладки — пружинный влёт сбоку, иначе — мягкий подъём снизу
        if (dir != 0) Ui.slideIn(body, dir * Ui.dpi(this, 44), 0);
        else Ui.popIn(body, 0);
    }

    // ---------- выбор группы ----------

    private void renderOnboarding() {
        Ui.gap(body, this, 12);
        body.addView(Ui.text(this, teacherMode ? "ДТК · ПРЕПОДАВАТЕЛИ" : "ДТК · РАСПИСАНИЕ", 11, Ui.MUTED, true));
        TextView h = Ui.text(this, teacherMode ? "Выбери преподавателя" : "Выбери группу", 30, Ui.TEXT, true);
        h.setPadding(0, Ui.dpi(this, 6), 0, Ui.dpi(this, 8));
        body.addView(h);
        body.addView(Ui.text(this, teacherMode ? "Пары, кабинеты и группы на каждый учебный день."
                : "Все пары, звонки и уведомления о новом расписании.", 13, Ui.MUTED));

        Ui.gap(body, this, 16);

        final EditText search = new EditText(this);
        search.setHint(teacherMode ? "Начни вводить: Семенова, Варданян…" : "Начни вводить: КСК-4, 22.1…");
        search.setHintTextColor(Ui.MUTED);
        search.setTextColor(Ui.TEXT);
        search.setTypeface(Ui.fontRegular(this));
        search.setSingleLine(true);
        search.setPadding(Ui.dpi(this, 14), Ui.dpi(this, 12), Ui.dpi(this, 14), Ui.dpi(this, 12));
        search.setBackground(Ui.glassBg(this, 14));
        body.addView(search);

        Ui.gap(body, this, 12);

        final TextView hint = Ui.text(this, teacherMode ? "Загружаю список преподавателей…" : "Загружаю список групп…", 12, Ui.MUTED);
        body.addView(hint);

        final LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        body.addView(list);

        final Runnable fill = new Runnable() {
            public void run() {
                String q = search.getText().toString().trim().toLowerCase(java.util.Locale.ROOT).replace('ё', 'е');
                list.removeAllViews();
                for (String item : groups) {
                    if (!q.isEmpty() && (teacherMode ? !matchesTeacher(item, q)
                            : !item.toLowerCase(java.util.Locale.ROOT).contains(q))) continue;
                    list.addView(groupButton(item));
                }
                if (groups.isEmpty()) hint.setText(teacherMode ? "Загружаю список преподавателей…" : "Загружаю список групп…");
                else if (list.getChildCount() == 0) hint.setText(teacherMode
                        ? "Ничего не нашлось. Проверь фамилию." : "Ничего не нашлось. Проверь название.");
                else hint.setText("Найдено: " + list.getChildCount());
            }
        };

        search.addTextChangedListener(new TextWatcher() {
            public void beforeTextChanged(CharSequence s, int a, int b, int c) { }
            public void onTextChanged(CharSequence s, int a, int b, int c) { fill.run(); }
            public void afterTextChanged(Editable s) { }
        });

        loadGroups(list, hint);
    }

    // Поиск по ФИО: подстрока («Семенова», «семенова ен»), слитная запись без пробелов/точек,
    // а при опечатке — небольшое расстояние Левенштейна до фамилии.
    private static boolean matchesTeacher(String teacher, String q) {
        String t = teacher.toLowerCase(java.util.Locale.ROOT).replace('ё', 'е');
        if (t.contains(q)) return true;
        String compactT = t.replaceAll("[\\s.]+", "");
        String compactQ = q.replaceAll("[\\s.]+", "");
        if (compactQ.isEmpty() || compactT.contains(compactQ)) return true;
        if (compactQ.length() < 4) return false;
        String surname = t.split(" ")[0];
        return GroupMatcher.levenshtein(compactQ, surname) <= (compactQ.length() >= 6 ? 2 : 1);
    }

    private View groupButton(final String group) {
        TextView t = Ui.text(this, group, 14, Ui.TEXT, true);
        t.setPadding(Ui.dpi(this, 14), Ui.dpi(this, 12), Ui.dpi(this, 14), Ui.dpi(this, 12));
        t.setBackground(Ui.glassBg(this, 13));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT);
        lp.setMargins(0, 0, 0, Ui.dpi(this, 8));
        t.setLayoutParams(lp);
        t.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) {
                selectGroup(group);
            }
        });
        return t;
    }

    private void loadGroups(final LinearLayout list, final TextView hint) {
        exec.execute(new Runnable() {
            public void run() {
                try {
                    final List<String> loaded = teacherMode ? repo.teachers() : repo.studentGroups();
                    post(new Runnable() {
                        public void run() {
                            groups = loaded;
                            hint.setText(groups.isEmpty() ? (teacherMode
                                    ? "Список преподавателей пуст. Проверь интернет и обнови."
                                    : "Список групп пуст. Проверь интернет и обнови.")
                                    : "Найдено: " + groups.size());
                            list.removeAllViews();
                            for (String group : groups) list.addView(groupButton(group));
                        }
                    });
                } catch (Exception e) {
                    final String message = message(e);
                    post(new Runnable() {
                        public void run() {
                            hint.setText(message);
                        }
                    });
                }
            }
        });
    }

    private void selectGroup(final String group) {
        if (teacherMode) store.setTeacher(group);
        else store.setStudentGroup(group);
        groupMode = false;
        tab = 0;
        result = null;
        selected = null;
        dates = new ArrayList<LocalDate>();
        datesLoaded = false;
        showScreen();
        loadDates(false);
        maybeAskNotifications();
    }

    // ---------- расписание ----------

    private void renderMain() {
        LocalDate today = DateParser.today();
        String dateTitle = selected != null ? DateParser.label(selected)
                : DateParser.label(today);
        String subtitle = selected != null ? DateParser.weekday(selected)
                : DateParser.weekday(today);

        body.addView(Ui.text(this, "РАСПИСАНИЕ", 11, Ui.MUTED, true));
        TextView h = Ui.text(this, dateTitle, 30, Ui.TEXT, true);
        h.setPadding(0, Ui.dpi(this, 6), 0, Ui.dpi(this, 4));
        body.addView(h);
        body.addView(Ui.text(this, subtitle, 13, Ui.MUTED));

        Ui.gap(body, this, 16);

        // карточка группы — настоящее стекло с преломлением фона
        FrameLayout groupCard = Ui.glassCard(this, 20, 0);
        LinearLayout groupRow = glassRow();
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.addView(Ui.text(this, teacherMode ? "МОЙ ПРЕПОДАВАТЕЛЬ" : "МОЯ ГРУППА", 10, Ui.MUTED, true));
        info.addView(Ui.text(this, selectedPerson(), 21, Ui.TEXT, true));
        groupRow.addView(info, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        groupRow.addView(Ui.button(this, "Сменить", Ui.TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                groupMode = true;
                groups = new ArrayList<String>();
                showScreen();
            }
        }));
        groupCard.addView(groupRow, glassChild());
        body.addView(groupCard, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
        if (introPending) Ui.popIn(groupCard, 0);

        Ui.gap(body, this, 12);

        // быстрые действия
        LinearLayout quick = Ui.row(this);
        quick.addView(quickAction("Сегодня", false, new View.OnClickListener() {
            public void onClick(View v) { jumpTo(DateParser.today()); }
        }));
        quick.addView(quickAction("Завтра", false, new View.OnClickListener() {
            public void onClick(View v) { jumpTo(DateParser.today().plusDays(1)); }
        }));
        quick.addView(quickAction("Даты", false, new View.OnClickListener() {
            public void onClick(View v) { showDatesDialog(); }
        }));
        quick.addView(quickAction("Обновить", true, new View.OnClickListener() {
            public void onClick(View v) { loadDates(true); }
        }));
        body.addView(quick);
        if (introPending) Ui.popIn(quick, 45);

        Ui.gap(body, this, 12);

        if (!datesLoaded) {
            body.addView(Ui.text(this, "Загружаю даты…", 12, Ui.MUTED));
            return;
        }

        if (dates.isEmpty()) {
            renderError("В источниках пока нет расписания.");
            return;
        }

        // лента дат
        View strip = dateStrip();
        body.addView(strip);
        if (introPending) Ui.popIn(strip, 90);
        Ui.gap(body, this, 12);

        // сами пары
        if (result == null) {
            body.addView(Ui.text(this, "Загружаю пары…", 12, Ui.MUTED));
        } else if (!result.ok) {
            renderError(result.message);
        } else {
            if (teacherMode) renderTeacherSchedule(result);
            else renderStudentSchedule(result.day);
        }
    }

    private View quickAction(String label, boolean last, View.OnClickListener onClick) {
        final TextView t = Ui.text(this, label, 11, Ui.MUTED, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dpi(this, 4), Ui.dpi(this, 11), Ui.dpi(this, 4), Ui.dpi(this, 11));
        FrameLayout g = Ui.glassChip(this, 14, false);
        g.addView(t, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
        g.setOnClickListener(onClick);
        Ui.pressable(g);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(0, 0, last ? 0 : Ui.dpi(this, 8), 0);
        g.setLayoutParams(lp);
        return g;
    }

    private View dateStrip() {
        HorizontalScrollView scroll = new HorizontalScrollView(this);
        scroll.setHorizontalScrollBarEnabled(false);
        LinearLayout strip = new LinearLayout(this);
        strip.setOrientation(LinearLayout.HORIZONTAL);
        strip.setPadding(0, 0, Ui.dpi(this, 4), 0);
        final View[] selectedChip = new View[1];

        for (final LocalDate date : dates) {
            boolean isSelected = date.equals(selected);
            TextView chip = Ui.text(this,
                    DateParser.format(date).substring(0, 5), 13, isSelected ? Ui.ACCENT_TEXT : Ui.TEXT, true);
            chip.setGravity(Gravity.CENTER);
            chip.setPadding(Ui.dpi(this, 13), Ui.dpi(this, 9), Ui.dpi(this, 13), Ui.dpi(this, 9));
            FrameLayout glassChip = Ui.glassChip(this, 14, isSelected);
            glassChip.addView(chip, new FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.WRAP_CONTENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.CENTER));
            glassChip.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    selectDate(date);
                }
            });
            Ui.pressable(glassChip);
            if (isSelected) selectedChip[0] = glassChip;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.WRAP_CONTENT, LinearLayout.LayoutParams.WRAP_CONTENT);
            lp.setMargins(0, 0, Ui.dpi(this, 8), 0);
            strip.addView(glassChip, lp);
        }
        scroll.addView(strip);
        // выбранная дата может быть далеко в ленте — прокручиваю к ней, чтобы активный чип был виден
        scroll.post(new Runnable() {
            public void run() {
                if (selectedChip[0] != null) {
                    scroll.scrollTo(Math.max(0, selectedChip[0].getLeft() - Ui.dpi(MainActivity.this, 24)), 0);
                }
            }
        });
        return scroll;
    }

    // Контейнеры внутри стеклянной карточки: дети позиционируются как в FrameLayout.
    private LinearLayout glassRow() {
        LinearLayout l = Ui.row(this);
        int h = Ui.dpi(this, 16), v = Ui.dpi(this, 14);
        l.setPadding(h, v, h, v);
        return l;
    }

    private LinearLayout glassColumn() {
        LinearLayout l = new LinearLayout(this);
        l.setOrientation(LinearLayout.VERTICAL);
        int h = Ui.dpi(this, 16), v = Ui.dpi(this, 14);
        l.setPadding(h, v, h, v);
        return l;
    }

    private FrameLayout.LayoutParams glassChild() {
        return new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT);
    }

    // Каскадное появление блока при смене экрана (порядковый номер ограничиваю, чтобы не ждать долго).
    private void intro(View v, int order) {
        if (introPending) Ui.popIn(v, Math.min(order, 8) * 45);
    }

    private void renderTeacherSchedule(Repo.Result r) {
        int order = 0;
        int count = 0;
        for (Model.TeacherLesson lesson : r.lessons) {
            String subject = lesson.subject == null ? "" : lesson.subject;
            boolean window = subject.isEmpty();
            if (!window) count++;
            String low = subject.toLowerCase(java.util.Locale.ROOT);
            String time = low.contains("разговоры о важном") ? TALKS_TIME : pairTime(lesson.number, selected);

            // Вторая строка карточки: кабинет и группы, у которых преподаватель ведёт пару.
            StringBuilder detail = new StringBuilder();
            if (!lesson.room.isEmpty()) detail.append(TeacherParser.roomLabel(lesson.room));
            if (!lesson.groups.isEmpty()) {
                if (detail.length() > 0) detail.append(" · ");
                detail.append("гр. ").append(lesson.groups);
            }

            View card = lessonCard(lesson.number, time, subject, detail.toString(), window);
            body.addView(card);
            intro(card, order++);
            Ui.gap(body, this, 10);
        }
        if (r.lessons.isEmpty()) {
            body.addView(Ui.text(this, "В этот день пар нет.", 13, Ui.MUTED));
        } else {
            body.addView(Ui.text(this, count == 0 ? "Нет пар" : count + " " + plural(count), 12, Ui.MUTED));
        }

        Ui.gap(body, this, 6);
        View original = Ui.button(this, "Открыть оригинал", Ui.TEXT, new View.OnClickListener() {
            public void onClick(View v) { openOriginal(); }
        });
        body.addView(original);
        intro(original, order++);
    }

    // Студенческий режим: расписание выбранной группы (как в отдельном приложении Schedule).
    private void renderStudentSchedule(Model.Day day) {
        int order = 0;
        int count = 0;
        if (day.talks) {
            FrameLayout talks = Ui.glassCard(this, 18, 0);
            LinearLayout talksRow = Ui.row(this);
            talksRow.setPadding(Ui.dpi(this, 14), Ui.dpi(this, 12), Ui.dpi(this, 14), Ui.dpi(this, 12));
            LinearLayout col = new LinearLayout(this);
            col.setOrientation(LinearLayout.VERTICAL);
            col.addView(Ui.text(this, "Разговоры о важном", 14, Ui.ACCENT_TEXT, true));
            col.addView(Ui.text(this, TALKS_TIME, 12, Ui.MUTED));
            talksRow.addView(col);
            talks.addView(talksRow, glassChild());
            body.addView(talks, new LinearLayout.LayoutParams(
                    LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));
            intro(talks, order++);
            Ui.gap(body, this, 10);
        }
        for (Model.Lesson lesson : day.lessons) {
            String subject = PdfParser.subject(lesson);
            String teacher = PdfParser.teacher(lesson);
            boolean window = subject.isEmpty();
            if (!window) count++;
            View card = lessonCard(lesson.number, pairTime(lesson.number, selected), subject, teacher, window);
            body.addView(card);
            intro(card, order++);
            Ui.gap(body, this, 10);
        }
        if (day.lessons.isEmpty()) {
            body.addView(Ui.text(this, "В этот день пар нет.", 13, Ui.MUTED));
        } else {
            body.addView(Ui.text(this, count == 0 ? "Нет пар" : count + " " + plural(count), 12, Ui.MUTED));
        }
        Ui.gap(body, this, 6);
        View original = Ui.button(this, "Открыть оригинал", Ui.TEXT, new View.OnClickListener() {
            public void onClick(View v) { openOriginal(); }
        });
        body.addView(original);
        intro(original, order++);
    }

    private View lessonCard(int number, String time, String subject, String teacher, boolean window) {
        FrameLayout card = Ui.glassCard(this, 18, 0);
        LinearLayout line = Ui.row(this);
        line.setPadding(Ui.dpi(this, 14), Ui.dpi(this, window ? 10 : 13),
                Ui.dpi(this, 14), Ui.dpi(this, window ? 10 : 13));
        Ui.pressable(card);

        TextView num = Ui.text(this, String.valueOf(number), 15, window ? Ui.MUTED : Ui.ACCENT_TEXT, true);
        num.setGravity(Gravity.CENTER);
        num.setBackground(window
                ? Ui.bg(Ui.dpi(this, 12), Ui.PANEL2, Ui.LINE, Ui.dpi(this, 1))
                : Ui.accentGlass(this, 12));
        LinearLayout.LayoutParams numLp = new LinearLayout.LayoutParams(
                Ui.dpi(this, window ? 34 : 42), Ui.dpi(this, window ? 34 : 42));
        numLp.setMargins(0, 0, Ui.dpi(this, 12), 0);
        line.addView(num, numLp);

        LinearLayout col = new LinearLayout(this);
        col.setOrientation(LinearLayout.VERTICAL);
        if (window) {
            col.addView(Ui.text(this, "Окно" + (time.isEmpty() ? "" : " · " + time), 12.5f, Ui.MUTED));
        } else {
            if (!time.isEmpty()) col.addView(Ui.text(this, time, 10.5f, Ui.MUTED, true));
            col.addView(Ui.text(this, subject, 15, Ui.TEXT, true));
            if (!teacher.isEmpty()) col.addView(Ui.text(this, teacher, 12.5f, Ui.MUTED));
        }
        line.addView(col, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        card.addView(line, glassChild());
        return card;
    }

    private void renderError(String message) {
        body.addView(Ui.text(this, message, 13, Ui.RED));
        Ui.gap(body, this, 10);
        if (result != null && result.file != null) {
            body.addView(Ui.button(this, "Открыть оригинал", Ui.TEXT, new View.OnClickListener() {
                public void onClick(View v) { openOriginal(); }
            }));
            Ui.gap(body, this, 8);
        }
        body.addView(Ui.button(this, "Повторить", Ui.TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                if (dates.isEmpty()) loadDates(true);
                else loadSchedule(selected);
            }
        }));
    }

    // Время пары зависит от дня: понедельник, вторник–пятница или суббота.
    private String pairTime(int n, LocalDate date) {
        String[] times = TIMES_WEEKDAY;
        if (date != null) {
            int dow = date.getDayOfWeek().getValue();
            if (dow == 1) times = TIMES_MONDAY;
            else if (dow == 6) times = TIMES_SAT;
        }
        return (n >= 1 && n <= times.length) ? times[n - 1] : "";
    }

    private void jumpTo(LocalDate date) {
        for (LocalDate d : dates) {
            if (d.equals(date)) {
                selectDate(d);
                return;
            }
        }
        toast("На эту дату расписания пока нет");
    }

    private void selectDate(LocalDate date) {
        selected = date;
        result = null;
        showScreen();
        loadSchedule(date);
    }

    private void loadDates(final boolean force) {
        final boolean asTeacher = teacherMode;
        exec.execute(new Runnable() {
            public void run() {
                try {
                    final List<LocalDate> list = repo.dates(force, asTeacher);
                    // Сортирую: сначала будущее (по возрастанию), потом прошлое (по убыванию).
                    final LocalDate today = DateParser.today();
                    java.util.Collections.sort(list, new java.util.Comparator<LocalDate>() {
                        public int compare(LocalDate a, LocalDate b) {
                            boolean ap = a.isBefore(today);
                            boolean bp = b.isBefore(today);
                            if (ap != bp) return ap ? 1 : -1;
                            return ap ? b.compareTo(a) : a.compareTo(b);
                        }
                    });
                    post(new Runnable() {
                        public void run() {
                            if (teacherMode != asTeacher) return;
                            dates = list;
                            datesLoaded = true;
                            if (list.isEmpty()) {
                                selected = null;
                                result = new Repo.Result();
                                result.message = "В источниках пока нет расписания.";
                                showScreen();
                                return;
                            }
                            if (selected == null || !list.contains(selected)) {
                                selected = pickDate(list);
                            }
                            showScreen();
                            loadSchedule(selected);
                        }
                    });
                } catch (Exception e) {
                    final String message = message(e);
                    post(new Runnable() {
                        public void run() {
                            if (!dates.isEmpty()) {
                                toast(message); // старые данные остаются на экране
                            } else {
                                datesLoaded = true;
                                selected = null;
                                result = new Repo.Result();
                                result.message = message;
                                showScreen();
                            }
                        }
                    });
                }
            }
        });
    }

    // Первая дата списка: он уже отсортирован (сегодня/будущее в начале).
    private LocalDate pickDate(List<LocalDate> list) {
        if (list.isEmpty()) return null;
        if (pendingDate != null) {
            try {
                LocalDate pending = LocalDate.parse(pendingDate);
                pendingDate = null;
                if (list.contains(pending)) return pending;
            } catch (RuntimeException ignored) {
                pendingDate = null;
            }
        }
        return list.get(0);
    }

    private void loadSchedule(final LocalDate date) {
        final int request = ++scheduleRequest;
        if (date == null || selectedPerson().isEmpty()) return;
        final String person = selectedPerson();
        final boolean asTeacher = teacherMode;
        exec.execute(new Runnable() {
            public void run() {
                final Repo.Result r = asTeacher ? repo.schedule(date, person) : repo.studentSchedule(date, person);
                post(new Runnable() {
                    public void run() {
                        if (request != scheduleRequest || !date.equals(selected)
                                || teacherMode != asTeacher || !person.equals(selectedPerson())) return;
                        result = r;
                        showScreen();
                    }
                });
            }
        });
    }

    // Шторка «Все даты» в духе Telegram: затемнение + панель, выезжающая снизу.
    // Закрывается свайпом вниз, тапом по затемнению или кнопкой «назад».
    private void showDatesDialog() {
        if (sheetOverlay != null) return; // уже открыта
        final ViewGroup content = (ViewGroup) findViewById(android.R.id.content);
        final FrameLayout wrap = new FrameLayout(this);
        wrap.setClickable(true);

        final View scrim = new View(this);
        scrim.setBackgroundColor(0xB3000000);
        wrap.addView(scrim, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        final boolean[] dragging = new boolean[1];
        final Runnable[] closeRef = new Runnable[1];

        // Панель сама ловит вертикальный свайп: тап уходит строкам, протяжка — шторке.
        final FrameLayout sheet = new FrameLayout(this) {
            float startY, lastY, vel;
            long lastT;

            @Override
            public boolean onInterceptTouchEvent(MotionEvent e) {
                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_DOWN) {
                    startY = e.getRawY();
                    lastY = startY;
                    lastT = e.getEventTime();
                    vel = 0;
                    dragging[0] = false;
                } else if (action == MotionEvent.ACTION_MOVE) {
                    track(e);
                    if (e.getRawY() - startY > Ui.dpi(getContext(), 8)) dragging[0] = true;
                }
                return dragging[0];
            }

            @Override
            public boolean onTouchEvent(MotionEvent e) {
                int action = e.getActionMasked();
                if (action == MotionEvent.ACTION_MOVE) track(e);
                float dy = e.getRawY() - startY;
                if (action == MotionEvent.ACTION_MOVE && dy > 0) {
                    setTranslationY(dy);
                    scrim.setAlpha(Math.max(0f, 1f - dy / Math.max(1, getHeight())));
                } else if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) {
                    if (getTranslationY() > getHeight() * 0.24f || vel > 1100f) {
                        closeRef[0].run(); // дотянул или хорошо подтолкнул — закрываем
                    } else if (getTranslationY() > 0) {
                        // не дотянул — плавно возвращаем на место (кривая Apple)
                        animate().translationY(0f).setDuration(300).setInterpolator(Ui.apple()).start();
                        scrim.animate().alpha(1f).setDuration(220).start();
                    }
                    dragging[0] = false;
                }
                return true;
            }

            // оценка скорости пальца (px/с) со сглаживанием
            void track(MotionEvent e) {
                long now = e.getEventTime();
                float y = e.getRawY();
                long dt = now - lastT;
                if (dt > 0) {
                    float v = (y - lastY) / dt * 1000f;
                    vel = vel == 0 ? v : vel * 0.5f + v * 0.5f;
                    lastY = y;
                    lastT = now;
                }
            }
        };
        sheet.setClickable(true);
        sheet.setElevation(Ui.dpi(this, 20));

        // Матовое стекло шторки: на Android 12+ фон под ней размывается системным RenderEffect,
        // поэтому сама панель полупрозрачная; снизу стекло уходит под жестовую полоску.
        boolean canBlur = Build.VERSION.SDK_INT >= 31;
        sheet.setBackground(Ui.sheetBg(this, 28, canBlur));

        LinearLayout sheetBody = new LinearLayout(this);
        sheetBody.setOrientation(LinearLayout.VERTICAL);
        sheetBody.setClickable(true);
        sheetBody.setPadding(0, Ui.dpi(this, 10), 0, Ui.dpi(this, 12) + insetBottom);
        sheet.addView(sheetBody, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT));

        // «ручка» для свайпа
        View handle = new View(this);
        handle.setBackground(Ui.bg(Ui.dpi(this, 3), Ui.HANDLE));
        LinearLayout.LayoutParams hlp = new LinearLayout.LayoutParams(Ui.dpi(this, 44), Ui.dpi(this, 5));
        hlp.gravity = Gravity.CENTER_HORIZONTAL;
        sheetBody.addView(handle, hlp);

        TextView title = Ui.text(this, "Все даты", 18, Ui.TEXT, true);
        title.setPadding(Ui.dpi(this, 22), Ui.dpi(this, 14), Ui.dpi(this, 22), Ui.dpi(this, 6));
        sheetBody.addView(title);

        LinearLayout list = new LinearLayout(this);
        list.setOrientation(LinearLayout.VERTICAL);
        list.setPadding(Ui.dpi(this, 12), 0, Ui.dpi(this, 12), Ui.dpi(this, 8));

        for (final LocalDate date : dates) {
            boolean past = date.isBefore(DateParser.today());
            boolean current = date.equals(selected);
            TextView t = Ui.text(this,
                    DateParser.label(date) + (past ? "  ·  прошло" : ""), 15,
                    current ? Ui.ACCENT_TEXT : (past ? Ui.MUTED : Ui.TEXT), true);
            t.setPadding(Ui.dpi(this, 12), Ui.dpi(this, 13), Ui.dpi(this, 12), Ui.dpi(this, 13));
            if (current) t.setBackground(Ui.accentGlass(this, 12));
            t.setOnClickListener(new View.OnClickListener() {
                public void onClick(View v) {
                    closeRef[0].run();
                    selectDate(date);
                }
            });
            list.addView(t);
        }
        // строки выезжают каскадом с пружиной, когда шторка уже выехала
        int rows = list.getChildCount();
        for (int i = 0; i < rows; i++) {
            View row = list.getChildAt(i);
            row.setAlpha(0f);
            row.setTranslationY(Ui.dpi(this, 16));
            row.animate().alpha(1f).translationY(0f).setStartDelay(120 + i * 28)
                    .setDuration(360).setInterpolator(Ui.apple()).start();
        }
        // Список дат может быть длинным: ограничиваю высоту 60% экрана, дальше — прокрутка.
        ScrollView scroll = new ScrollView(this) {
            @Override
            protected void onMeasure(int wSpec, int hSpec) {
                int max = (int) (getResources().getDisplayMetrics().heightPixels * 0.6f);
                super.onMeasure(wSpec, MeasureSpec.makeMeasureSpec(max, MeasureSpec.AT_MOST));
            }
        };
        scroll.setVerticalScrollBarEnabled(false);
        scroll.addView(list);
        sheetBody.addView(scroll, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        final Runnable close = new Runnable() {
            public void run() {
                if (sheetOverlay == null) return;
                sheetOverlay = null;
                sheetClose = null;
                blurBackdrop(false); // снимаю размытие сразу, пока шторка ещё уезжает
                wakeChrome(320);
                sheet.animate().cancel();
                sheet.animate().translationY(sheet.getHeight()).setDuration(220)
                        .setInterpolator(new AccelerateInterpolator()).start();
                scrim.animate().alpha(0f).setDuration(180).start();
                wrap.postDelayed(new Runnable() {
                    public void run() {
                        content.removeView(wrap);
                    }
                }, 230);
            }
        };
        closeRef[0] = close;
        sheetOverlay = wrap;
        sheetClose = close;
        scrim.setOnClickListener(new View.OnClickListener() {
            public void onClick(View v) { close.run(); }
        });

        FrameLayout.LayoutParams slp = new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.WRAP_CONTENT, Gravity.BOTTOM);
        wrap.addView(sheet, slp);
        content.addView(wrap, new FrameLayout.LayoutParams(
                FrameLayout.LayoutParams.MATCH_PARENT, FrameLayout.LayoutParams.MATCH_PARENT));

        // появляется: фон затемняется и размывается, шторка мягко выезжает снизу
        blurBackdrop(true);
        wakeChrome(500);
        scrim.setAlpha(0f);
        scrim.animate().alpha(1f).setDuration(260).start();
        wrap.post(new Runnable() {
            public void run() {
                sheet.setTranslationY(sheet.getHeight());
                sheet.animate().translationY(0f).setDuration(440).setInterpolator(Ui.apple()).start();
            }
        });
    }

    // Системное размытие фона под шторкой (Android 12+). На более старых версиях шторка просто плотнее.
    private void blurBackdrop(boolean on) {
        if (Build.VERSION.SDK_INT < 31 || backdrop == null) return;
        if (on) {
            float r = Ui.dpi(this, 18);
            backdrop.setRenderEffect(RenderEffect.createBlurEffect(r, r, Shader.TileMode.CLAMP));
        } else {
            backdrop.setRenderEffect(null);
        }
    }

    @Override
    public void onBackPressed() {
        if (sheetClose != null) sheetClose.run(); // сначала закрываем шторку
        else super.onBackPressed();
    }

    // ---------- звонки ----------

    private void renderBells() {
        body.addView(Ui.text(this, "ДТК · ЗВОНКИ", 11, Ui.MUTED, true));
        TextView h = Ui.text(this, "Расписание звонков", 26, Ui.TEXT, true);
        h.setPadding(0, Ui.dpi(this, 6), 0, Ui.dpi(this, 8));
        body.addView(h);
        body.addView(Ui.text(this, "Понедельник, вторник–пятница и суббота — разные сетки.", 13, Ui.MUTED));

        Ui.gap(body, this, 16);
        View mon = bellCard("Понедельник", "с разговорами", TIMES_MONDAY, true);
        body.addView(mon);
        intro(mon, 0);
        Ui.gap(body, this, 10);
        View week = bellCard("Вторник – пятница", "учебные дни", TIMES_WEEKDAY, false);
        body.addView(week);
        intro(week, 1);
        Ui.gap(body, this, 10);
        View sat = bellCard("Суббота", "короткий день", TIMES_SAT, false);
        body.addView(sat);
        intro(sat, 2);
    }

    private View bellCard(String title, String note, String[] times, boolean withTalks) {
        FrameLayout card = Ui.glassCard(this, 20, 0);
        LinearLayout col = glassColumn();
        LinearLayout head = Ui.row(this);
        head.addView(Ui.text(this, title, 14, Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        head.addView(Ui.text(this, note, 10, Ui.MUTED, true));
        col.addView(head);
        Ui.gap(col, this, 8);

        if (withTalks) col.addView(bellRow("Разговоры о важном", TALKS_TIME, true));
        for (int i = 0; i < times.length; i++) {
            col.addView(bellRow((i + 1) + " пара", times[i], false));
        }
        card.addView(col, glassChild());
        return card;
    }

    private View bellRow(String label, String time, boolean accent) {
        LinearLayout row = Ui.row(this);
        row.setPadding(0, Ui.dpi(this, 8), 0, Ui.dpi(this, 8));
        row.addView(Ui.text(this, label, 13, accent ? Ui.ACCENT_TEXT : Ui.TEXT, true),
                new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        row.addView(Ui.text(this, time, 13, accent ? Ui.ACCENT_TEXT : Ui.MUTED));
        return row;
    }

    // ---------- настройки ----------

    // Плитка выбора в настройках: активная залита акцентом, остальные — стекло.
    private View choice(String label, boolean active, View.OnClickListener onClick, boolean lastInRow) {
        TextView t = Ui.text(this, label, 12, active ? Ui.ACCENT_TEXT : Ui.TEXT, true);
        t.setGravity(Gravity.CENTER);
        t.setPadding(Ui.dpi(this, 4), Ui.dpi(this, 11), Ui.dpi(this, 4), Ui.dpi(this, 11));
        t.setBackground(active ? Ui.accentGlass(this, 13) : Ui.glassBg(this, 13));
        t.setOnClickListener(onClick);
        Ui.pressable(t);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1);
        lp.setMargins(0, 0, lastInRow ? 0 : Ui.dpi(this, 8), 0);
        t.setLayoutParams(lp);
        return t;
    }

    // Прозрачные системные панели + edge-to-edge: фон и контент продолжаются под статус-баром
    // и жестовой полоской, а значки панелей остаются светлыми/тёмными под текущую тему.
    private void applyBars() {
        Window w = getWindow();
        w.addFlags(WindowManager.LayoutParams.FLAG_DRAWS_SYSTEM_BAR_BACKGROUNDS);
        w.setStatusBarColor(Color.TRANSPARENT);
        w.setNavigationBarColor(Color.TRANSPARENT);
        if (Build.VERSION.SDK_INT >= 29) {
            // без системной полупрозрачной подложки под панелью навигации
            w.setStatusBarContrastEnforced(false);
            w.setNavigationBarContrastEnforced(false);
        }
        boolean light = Ui.BASE_LIGHT.equals(store.baseTheme());
        View decor = w.getDecorView();
        if (Build.VERSION.SDK_INT >= 30) {
            w.setDecorFitsSystemWindows(false);
            WindowInsetsController c = w.getInsetsController();
            if (c != null) {
                int mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
                        | WindowInsetsController.APPEARANCE_LIGHT_NAVIGATION_BARS;
                c.setSystemBarsAppearance(light ? mask : 0, mask);
            }
        } else {
            int flags = decor.getSystemUiVisibility()
                    | View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                    | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN
                    | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION;
            int lights = View.SYSTEM_UI_FLAG_LIGHT_STATUS_BAR | View.SYSTEM_UI_FLAG_LIGHT_NAVIGATION_BAR;
            decor.setSystemUiVisibility(light ? (flags | lights) : (flags & ~lights));
        }
    }

    // Применяю выбранные тему/акцент: пересобираю каркас целиком, чтобы перекрасились все вьюхи.
    private void applyLook() {
        Ui.applyTheme(store.baseTheme(), store.theme());
        applyBars();
        setContentView(buildRoot());
        shownTab = tab; // остаёмся на той же вкладке, просто мягко проявляем экран
        showScreen();
    }

    private void renderSettings() {
        body.addView(Ui.text(this, "ДТК · НАСТРОЙКИ", 11, Ui.MUTED, true));
        TextView h = Ui.text(this, "Настройки", 26, Ui.TEXT, true);
        h.setPadding(0, Ui.dpi(this, 6), 0, Ui.dpi(this, 8));
        body.addView(h);

        Ui.gap(body, this, 16);

        // группа
        FrameLayout groupCard = Ui.glassCard(this, 20, 0);
        LinearLayout groupRow = glassRow();
        LinearLayout info = new LinearLayout(this);
        info.setOrientation(LinearLayout.VERTICAL);
        info.addView(Ui.text(this, teacherMode ? "ПРЕПОДАВАТЕЛЬ" : "ГРУППА", 10, Ui.MUTED, true));
        info.addView(Ui.text(this, selectedPerson(), 18, Ui.TEXT, true));
        groupRow.addView(info, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        groupRow.addView(Ui.button(this, "Сменить", Ui.TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                groupMode = true;
                groups = new ArrayList<String>();
                showScreen();
            }
        }));
        groupCard.addView(groupRow, glassChild());
        body.addView(groupCard, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        Ui.gap(body, this, 10);

        // основная тема: светлая / тёмная / AMOLED
        FrameLayout baseCard = Ui.glassCard(this, 20, 0);
        LinearLayout baseCol = glassColumn();
        baseCol.addView(Ui.text(this, "ОСНОВНАЯ ТЕМА", 10, Ui.MUTED, true));
        Ui.gap(baseCol, this, 10);
        String[][] bases = {{"Светлая", Ui.BASE_LIGHT}, {"Тёмная", Ui.BASE_DARK}, {"AMOLED", Ui.BASE_AMOLED}};
        LinearLayout baseRow = Ui.row(this);
        for (int i = 0; i < bases.length; i++) {
            final String value = bases[i][1];
            baseRow.addView(choice(bases[i][0], value.equals(store.baseTheme()), new View.OnClickListener() {
                public void onClick(View v) {
                    if (value.equals(store.baseTheme())) return;
                    store.setBaseTheme(value);
                    applyLook();
                }
            }, i == bases.length - 1));
        }
        baseCol.addView(baseRow);
        baseCard.addView(baseCol, glassChild());
        body.addView(baseCard, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        Ui.gap(body, this, 10);

        // цвет акцента: два ряда по три плитки
        FrameLayout themeCard = Ui.glassCard(this, 20, 0);
        LinearLayout themeCol = glassColumn();
        themeCol.addView(Ui.text(this, "ЦВЕТ АКЦЕНТА", 10, Ui.MUTED, true));
        Ui.gap(themeCol, this, 10);
        String[][] themes = {
                {"Мятный", Ui.THEME_GREEN}, {"Голубой", Ui.THEME_CYAN}, {"Синий", Ui.THEME_BLUE},
                {"Фиолетовый", Ui.THEME_VIOLET}, {"Розовый", Ui.THEME_PINK}, {"Янтарный", Ui.THEME_AMBER},
        };
        for (int r = 0; r < 2; r++) {
            LinearLayout themeRow = Ui.row(this);
            for (int i = r * 3; i < r * 3 + 3; i++) {
                final String value = themes[i][1];
                themeRow.addView(choice(themes[i][0], value.equals(store.theme()), new View.OnClickListener() {
                    public void onClick(View v) {
                        if (value.equals(store.theme())) return;
                        store.setTheme(value);
                        applyLook();
                    }
                }, i % 3 == 2));
            }
            if (r == 0) Ui.gap(themeCol, this, 8);
            themeCol.addView(themeRow);
        }
        themeCard.addView(themeCol, glassChild());
        body.addView(themeCard, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        Ui.gap(body, this, 10);

        // уведомления
        FrameLayout notifyCard = Ui.glassCard(this, 20, 0);
        LinearLayout notifyRow = glassRow();
        LinearLayout ninfo = new LinearLayout(this);
        ninfo.setOrientation(LinearLayout.VERTICAL);
        ninfo.addView(Ui.text(this, "УВЕДОМЛЕНИЯ", 10, Ui.MUTED, true));
        ninfo.addView(Ui.text(this, "Сообщать о новом расписании", 13, Ui.TEXT));
        notifyRow.addView(ninfo, new LinearLayout.LayoutParams(0, LinearLayout.LayoutParams.WRAP_CONTENT, 1));
        final Switch sw = new Switch(this);
        sw.setChecked(store.notifyEnabled());
        // на стекле стандартный зелёный переключатель почти не виден — крашу в акцент темы
        sw.setThumbTintList(android.content.res.ColorStateList.valueOf(Ui.ACCENT_TEXT));
        sw.setTrackTintList(android.content.res.ColorStateList.valueOf(
                (Ui.ACCENT & 0x00FFFFFF) | (Ui.BASE_LIGHT.equals(store.baseTheme()) ? 0x55000000 : 0x66000000)));
        sw.setOnCheckedChangeListener(new android.widget.CompoundButton.OnCheckedChangeListener() {
            public void onCheckedChanged(android.widget.CompoundButton b, boolean checked) {
                store.setNotify(checked);
                if (checked && !notificationsGranted()) {
                    requestNotifications();
                } else {
                    Notifier.schedule(MainActivity.this, checked);
                }
            }
        });
        notifyRow.addView(sw);
        notifyCard.addView(notifyRow, glassChild());
        body.addView(notifyCard, new LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT, LinearLayout.LayoutParams.WRAP_CONTENT));

        Ui.gap(body, this, 10);

        body.addView(Ui.button(this, "Проверить обновления", Ui.TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                toast("Проверяю…");
                exec.execute(new Runnable() {
                    public void run() {
                        final String message = UpdateChecker.check(MainActivity.this, false);
                        post(new Runnable() {
                            public void run() { toast(message); }
                        });
                    }
                });
            }
        }));
        Ui.gap(body, this, 10);
        body.addView(Ui.button(this, "Тест уведомления", Ui.TEXT, new View.OnClickListener() {
            public void onClick(View v) {
                Notifier.test(MainActivity.this);
            }
        }));

        Ui.gap(body, this, 16);
        body.addView(Ui.text(this, "Источники: dtk-dz.ru и публичная папка Яндекс Диска.\n"
                + "Данные предоставляются как есть.", 11, Ui.MUTED));
    }

    // ---------- оригинал файла ----------

    private void openOriginal() {
        if (result == null || result.file == null) {
            toast("Сначала загрузите расписание");
            return;
        }
        exec.execute(new Runnable() {
            public void run() {
                try {
                    final Model.ScheduleFile file = result.file;
                    byte[] bytes = result.bytes != null ? result.bytes : repo.original(file);
                    final Uri uri = saveOriginal(bytes, file.originalName,
                            file.format == Model.ScheduleFile.Format.DOCX ? ".docx" : ".pdf");
                    post(new Runnable() {
                        public void run() {
                            Intent view = new Intent(Intent.ACTION_VIEW);
                            view.setDataAndType(uri, file.format == Model.ScheduleFile.Format.DOCX
                                    ? "application/vnd.openxmlformats-officedocument.wordprocessingml.document"
                                    : "application/pdf");
                            view.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION | Intent.FLAG_ACTIVITY_NEW_TASK);
                            try {
                                startActivity(view);
                            } catch (Exception e) {
                                toast("Не нашёл приложение для просмотра файла");
                            }
                        }
                    });
                } catch (Exception e) {
                    toast("Не удалось открыть файл: " + message(e));
                }
            }
        });
    }

    private Uri saveOriginal(byte[] bytes, String fileName, String extension) throws Exception {
        File dir = new File(getCacheDir(), "files");
        if (!dir.exists() && !dir.mkdirs()) throw new Exception("Нет доступа к кэшу");
        String safe = fileName == null ? "raspisanie" + extension
                : fileName.replace('\\', '_').replace('/', '_').replace("\"", "'")
                        .replaceAll("[\\r\\n\\p{Cntrl}]", "_").trim();
        if (!safe.toLowerCase().endsWith(extension)) safe += extension;
        File file = new File(dir, safe);
        FileOutputStream out = new FileOutputStream(file);
        try {
            out.write(bytes);
        } finally {
            out.close();
        }
        return FileProvider.uri(safe);
    }

    // ---------- уведомления и прочее ----------

    private void maybeAskNotifications() {
        if (notifyAsked) return;
        notifyAsked = true;
        if (!store.notifyEnabled() || notificationsGranted()) {
            Notifier.schedule(this, store.notifyEnabled());
            return;
        }
        requestNotifications();
    }

    private boolean notificationsGranted() {
        if (Build.VERSION.SDK_INT >= 33) {
            return checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS)
                    == PackageManager.PERMISSION_GRANTED;
        }
        return true; // до 33 разрешения не было
    }

    private void requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33) {
            requestPermissions(new String[]{Manifest.permission.POST_NOTIFICATIONS}, REQ_NOTIFY);
        }
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode != REQ_NOTIFY) return;
        boolean granted = grantResults.length > 0 && grantResults[0] == PackageManager.PERMISSION_GRANTED;
        store.setNotify(granted);
        Notifier.schedule(this, granted);
        toast(granted ? "Уведомления включены" : "Уведомления выключены");
    }

    private void toast(String message) {
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show();
    }

    private void post(Runnable r) {
        runOnUiThread(new Runnable() {
            public void run() {
                if (!isFinishing()) r.run();
            }
        });
    }

    private String message(Exception e) {
        Throwable t = e;
        while (t.getCause() != null && t.getCause() != t) t = t.getCause();
        return t.getMessage() == null ? "Неизвестная ошибка" : t.getMessage();
    }

    private String plural(int n) {
        int mod10 = n % 10;
        int mod100 = n % 100;
        if (mod10 == 1 && mod100 != 11) return "пара";
        if (mod10 >= 2 && mod10 <= 4 && (mod100 < 12 || mod100 > 14)) return "пары";
        return "пар";
    }
}
