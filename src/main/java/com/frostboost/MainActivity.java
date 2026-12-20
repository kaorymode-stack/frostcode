package com.frostboost;

import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;

import android.content.ActivityNotFoundException;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import android.content.res.Configuration;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Typeface;

import android.graphics.drawable.GradientDrawable;

import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;

import android.provider.Settings;

import android.util.Rational;
import android.util.TypedValue;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;

import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

import rikka.shizuku.Shizuku;

public class MainActivity extends Activity {

    private static final int BG = 0xFF02050B;
    private static final int WHITE = 0xFFF5F8FF;
    private static final int MUTED = 0xFF91A7C6;
    private static final int BLUE = 0xFF489EFF;
    private static final int CYAN = 0xFF71DEFF;
    private static final int GREEN = 0xFF50EDAF;
    private static final int RED = 0xFFFF607A;
    private static final int ORANGE = 0xFFFFB760;

    private static final int SHIZUKU_REQUEST = 2001;

    private static final String STANDOFF =
        "com.axlebolt.standoff2";

    private static final String SHIZUKU_APP =
        "moe.shizuku.privileged.api";

    private final Handler handler =
        new Handler(Looper.getMainLooper());

    private final ExecutorService worker =
        Executors.newSingleThreadExecutor();

    private final List<Game> applications =
        new ArrayList<>();

    private final Set<String> favorites =
        new HashSet<>();

    private final View[] pages = new View[4];

    private final TextView[] tabs = new TextView[4];

    private SharedPreferences prefs;

    private PowerManager power;

    private ActivityManager memory;

    private LinearLayout main;

    private LinearLayout mini;

    private LinearLayout homeGames;

    private LinearLayout library;

    private TextView thermal;

    private TextView ram;

    private TextView hz;

    private TextView battery;

    private TextView miniTemperature;

    private TextView miniStatus;

    private TextView shizukuStatus;

    private TextView selectedProfile;

    private TextView gameCount;

    private TemperatureRing ring;

    private TemperatureGraph graph;

    private boolean active;

    private boolean scanning;

    private boolean scanComplete;

    private int currentPage;

    private static final class Game {

        final String name;

        final String packageName;

        final boolean game;

        Game(
            String name,
            String packageName,
            boolean game
        ) {
            this.name = name;
            this.packageName = packageName;
            this.game = game;
        }
    }

    private final Runnable monitor = new Runnable() {

        @Override
        public void run() {
            if (!active) {
                return;
            }

            updateStats();

            handler.postDelayed(this, 2000L);
        }
    };

    private final Shizuku.OnRequestPermissionResultListener
        permissionListener =
            (requestCode, grantResult) -> {
                if (requestCode != SHIZUKU_REQUEST) {
                    return;
                }

                runOnUiThread(() -> {
                    if (isDestroyed()) {
                        return;
                    }

                    updateShizuku();

                    if (
                        grantResult ==
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        toast("Shizuku подключён");
                    } else {
                        toast("Разрешение не выдано");
                    }
                });
            };

    @Override
    protected void onCreate(Bundle savedState) {
        super.onCreate(savedState);

        prefs = getSharedPreferences(
            "frostboost",
            MODE_PRIVATE
        );

        favorites.addAll(
            prefs.getStringSet(
                "favorites",
                Collections.emptySet()
            )
        );

        power = (PowerManager)
            getSystemService(POWER_SERVICE);

        memory = (ActivityManager)
            getSystemService(ACTIVITY_SERVICE);

        getWindow().setStatusBarColor(BG);

        getWindow().setNavigationBarColor(BG);

        createInterface();

        Shizuku.addRequestPermissionResultListener(
            permissionListener
        );

        int page = savedState == null
            ? 0
            : savedState.getInt("page", 0);

        showPage(
            Math.max(0, Math.min(3, page))
        );

        showMini(isInPictureInPictureMode());
    }

    @Override
    protected void onStart() {
        super.onStart();

        active = true;

        handler.removeCallbacks(monitor);

        handler.post(monitor);

        scanApplications();
    }

    @Override
    protected void onResume() {
        super.onResume();

        updateShizuku();
    }

    @Override
    protected void onStop() {
        active = false;

        handler.removeCallbacks(monitor);

        super.onStop();
    }

    @Override
    protected void onSaveInstanceState(Bundle state) {
        state.putInt("page", currentPage);

        super.onSaveInstanceState(state);
    }

    @Override
    protected void onDestroy() {
        Shizuku.removeRequestPermissionResultListener(
            permissionListener
        );

        worker.shutdownNow();

        handler.removeCallbacksAndMessages(null);

        super.onDestroy();
    }

    private int dp(float value) {
        return Math.round(
            value * getResources()
                .getDisplayMetrics().density
        );
    }

    private LinearLayout column() {
        LinearLayout layout = new LinearLayout(this);

        layout.setOrientation(LinearLayout.VERTICAL);

        return layout;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);

        layout.setOrientation(LinearLayout.HORIZONTAL);

        layout.setGravity(Gravity.CENTER_VERTICAL);

        return layout;
    }

    private LinearLayout.LayoutParams size(
        int width,
        int height
    ) {
        return new LinearLayout.LayoutParams(
            width,
            height
        );
    }

    private LinearLayout.LayoutParams full() {
        return size(-1, -2);
    }

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(
            0,
            -2,
            1f
        );
    }

    private void gap(LinearLayout parent, int height) {
        parent.addView(
            new View(this),
            size(1, dp(height))
        );
    }

    private void space(LinearLayout parent, int width) {
        parent.addView(
            new View(this),
            size(dp(width), 1)
        );
    }

    private TextView text(
        String value,
        float fontSize,
        int color,
        boolean bold
    ) {
        TextView view = new TextView(this);

        view.setText(value);

        view.setTextColor(color);

        view.setTextSize(
            TypedValue.COMPLEX_UNIT_SP,
            fontSize
        );

        view.setTypeface(
            Typeface.create(
                "sans-serif",
                bold ? Typeface.BOLD : Typeface.NORMAL
            )
        );

        view.setIncludeFontPadding(false);

        return view;
    }

    private GradientDrawable glass(int radius) {
        GradientDrawable background =
            new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{
                    0xE51A345A,
                    0xD20D1D36,
                    0xE0071020
                }
            );

        background.setCornerRadius(dp(radius));

        background.setStroke(
            dp(1),
            0x408ABFFF
        );

        return background;
    }

    private GradientDrawable blueGlass() {
        GradientDrawable background =
            new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{
                    0xFF5BAAFF,
                    0xFF257CFF,
                    0xFF1248B8
                }
            );

        background.setCornerRadius(dp(48));

        background.setStroke(
            dp(1),
            0x80BBE7FF
        );

        return background;
    }

    private LinearLayout card() {
        LinearLayout layout = column();

        layout.setBackground(glass(30));

        layout.setPadding(
            dp(18),
            dp(18),
            dp(18),
            dp(18)
        );

        return layout;
    }

    private TextView button(
        String title,
        Runnable action
    ) {
        TextView button = text(
            title,
            16,
            WHITE,
            true
        );

        button.setGravity(Gravity.CENTER);

        button.setPadding(
            dp(13),
            dp(17),
            dp(13),
            dp(17)
        );

        button.setBackground(blueGlass());

        button.setElevation(dp(3));

        button.setOnClickListener(view -> {
            animatePress(view);
            action.run();
        });

        return button;
    }

    private TextView secondaryButton(
        String title,
        Runnable action
    ) {
        TextView button = button(title, action);

        button.setBackground(glass(35));

        button.setElevation(0);

        button.setTextColor(CYAN);

        return button;
    }

    private void animatePress(View view) {
        view.animate().cancel();

        view.animate()
            .scaleX(0.96f)
            .scaleY(0.96f)
            .setDuration(75)
            .withEndAction(() ->
                view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(150)
                    .start()
            )
            .start();
    }

    private LinearLayout page(int index) {
        ScrollView scroll = new ScrollView(this);

        scroll.setVerticalScrollBarEnabled(false);

        scroll.setOverScrollMode(
            View.OVER_SCROLL_NEVER
        );

        LinearLayout content = column();

        content.setPadding(
            dp(18),
            dp(20),
            dp(18),
            dp(24)
        );

        scroll.addView(
            content,
            new ScrollView.LayoutParams(-1, -2)
        );

        pages[index] = scroll;

        return content;
    }

    private void createInterface() {
        FrameLayout root = new FrameLayout(this);

        root.setBackground(
            new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{
                    0xFF07152B,
                    BG,
                    0xFF030914
                }
            )
        );

        main = column();

        root.addView(
            main,
            new FrameLayout.LayoutParams(-1, -1)
        );

        FrameLayout container = new FrameLayout(this);

        main.addView(
            container,
            new LinearLayout.LayoutParams(-1, 0, 1f)
        );

        buildHome(page(0));
        buildGames(page(1));
        buildEngine(page(2));
        buildSettings(page(3));

        for (View page : pages) {
            container.addView(
                page,
                new FrameLayout.LayoutParams(-1, -1)
            );
        }

        buildNavigation();

        buildMini(root);

        setContentView(root);
    }

    private void heading(
        LinearLayout parent,
        String title,
        String description
    ) {
        parent.addView(
            text(title, 31, WHITE, true)
        );

        gap(parent, 7);

        TextView subtitle = text(
            description,
            12,
            BLUE,
            true
        );

        subtitle.setLetterSpacing(0.06f);

        parent.addView(subtitle);

        gap(parent, 22);
    }

    private void buildHome(LinearLayout parent) {
        heading(
            parent,
            "FrostBoost",
            Build.MANUFACTURER.toUpperCase(
                Locale.ROOT
            ) + "  •  " + Build.MODEL
        );

        LinearLayout panel = card();

        panel.setGravity(Gravity.CENTER);

        ring = new TemperatureRing(this);

        panel.addView(
            ring,
            size(-1, dp(184))
        );

        thermal = text(
            "Получение данных…",
            14,
            GREEN,
            true
        );

        thermal.setGravity(Gravity.CENTER);

        panel.addView(thermal);

        gap(panel, 10);

        graph = new TemperatureGraph(this);

        panel.addView(
            graph,
            size(-1, dp(50))
        );

        parent.addView(panel, full());

        gap(parent, 13);

        LinearLayout stats = row();

        ram = makeStat(stats, "RAM", CYAN);

        space(stats, 8);

        hz = makeStat(stats, "Экран", BLUE);

        space(stats, 8);

        battery = makeStat(stats, "Заряд", GREEN);

        parent.addView(stats, full());

        gap(parent, 17);

        parent.addView(
            button(
                "⚡  ОПТИМИЗИРОВАТЬ",
                this::optimize
            ),
            full()
        );

        gap(parent, 11);

        parent.addView(
            secondaryButton(
                "◫  Монитор поверх игры",
                this::openMini
            ),
            full()
        );

        gap(parent, 23);

        LinearLayout section = row();

        section.addView(
            text("Мои игры", 22, WHITE, true),
            weight()
        );

        TextView add = text(
            "＋",
            26,
            CYAN,
            true
        );

        add.setGravity(Gravity.CENTER);

        add.setBackground(glass(25));

        add.setOnClickListener(
            v -> chooseGames()
        );

        section.addView(
            add,
            size(dp(46), dp(46))
        );

        parent.addView(section, full());

        gap(parent, 13);

        homeGames = column();

        parent.addView(homeGames, full());

        homeGames.addView(
            text("Поиск игр…", 14, MUTED, false)
        );
    }

    private TextView makeStat(
        LinearLayout parent,
        String title,
        int color
    ) {
        LinearLayout layout = column();

        layout.setGravity(Gravity.CENTER);

        layout.setBackground(glass(24));

        layout.setPadding(
            dp(3),
            dp(15),
            dp(3),
            dp(15)
        );

        layout.addView(
            text(title, 12, MUTED, false)
        );

        gap(layout, 8);

        TextView result = text(
            "—",
            16,
            color,
            true
        );

        result.setGravity(Gravity.CENTER);

        layout.addView(result);

        parent.addView(layout, weight());

        return result;
    }

    private void buildGames(LinearLayout parent) {
        heading(
            parent,
            "Игры",
            "GAME LIBRARY"
        );

        gameCount = text(
            "Поиск приложений…",
            15,
            MUTED,
            false
        );

        parent.addView(gameCount);

        gap(parent, 18);

        parent.addView(
            button(
                "＋  Добавить игры",
                this::chooseGames
            ),
            full()
        );

        gap(parent, 12);

        parent.addView(
            secondaryButton(
                "Обновить библиотеку",
                this::scanApplications
            ),
            full()
        );

        gap(parent, 18);

        parent.addView(
            text(
                "Удерживай карточку игры для " +
                "изменения избранного.",
                13,
                MUTED,
                false
            )
        );

        gap(parent, 17);

        library = column();

        parent.addView(library, full());
    }

    private void buildEngine(LinearLayout parent) {
        heading(
            parent,
            "Frost Engine",
            "PERFORMANCE CENTER"
        );

        LinearLayout connection = card();

        connection.addView(
            text(
                "Shizuku",
                21,
                WHITE,
                true
            )
        );

        gap(connection, 9);

        shizukuStatus = text(
            "Проверка соединения…",
            14,
            MUTED,
            true
        );

        connection.addView(shizukuStatus);

        gap(connection, 15);

        connection.addView(
            button(
                "Подключить Shizuku",
                this::connectShizuku
            ),
            full()
        );

        parent.addView(connection, full());

        gap(parent, 23);

        parent.addView(
            text(
                "Standoff 2",
                24,
                WHITE,
                true
            )
        );

        gap(parent, 11);

        LinearLayout profile = card();

        profile.addView(
            text(
                "Графический профиль",
                18,
                WHITE,
                true
            )
        );

        gap(profile, 10);

        selectedProfile = text(
            "",
            15,
            CYAN,
            true
        );

        profile.addView(selectedProfile);

        gap(profile, 15);

        profile.addView(
            secondaryButton(
                "Original  •  100%",
                () -> selectProfile(100)
            ),
            full()
        );

        gap(profile, 9);

        profile.addView(
            secondaryButton(
                "Balanced  •  85%",
                () -> selectProfile(85)
            ),
            full()
        );

        gap(profile, 9);

        profile.addView(
            secondaryButton(
                "Potato  •  70%",
                () -> selectProfile(70)
            ),
            full()
        );

        gap(profile, 9);

        profile.addView(
            secondaryButton(
                "Ultra Potato  •  50%",
                () -> selectProfile(50)
            ),
            full()
        );

        gap(profile, 15);

        profile.addView(
            text(
                "Профиль сохраняет целевые параметры. " +
                "Системное масштабирование не применено.",
                13,
                ORANGE,
                false
            )
        );

        parent.addView(profile, full());

        gap(parent, 16);

        parent.addView(
            button(
                "▶  Запустить Standoff 2",
                () -> launch(STANDOFF)
            ),
            full()
        );

        gap(parent, 23);

        parent.addView(
            text(
                "Управление",
                22,
                WHITE,
                true
            )
        );

        gap(parent, 13);

        parent.addView(
            secondaryButton(
                "◎  Sens Test",
                () -> startActivity(
                    new Intent(
                        this,
                        TouchTestActivity.class
                    )
                )
            ),
            full()
        );

        gap(parent, 11);

        parent.addView(
            secondaryButton(
                "Sens Fix • рекомендации",
                this::showSensitivityTips
            ),
            full()
        );

        gap(parent, 11);

        parent.addView(
            secondaryButton(
                "Настройки Potato",
                this::showPotatoTips
            ),
            full()
        );

        refreshProfile();
    }

    private void buildSettings(LinearLayout parent) {
        heading(
            parent,
            "Система",
            "DEVICE INFORMATION"
        );

        info(
            parent,
            "Производитель",
            Build.MANUFACTURER
        );

        info(
            parent,
            "Модель",
            Build.MODEL
        );

        info(
            parent,
            "Android",
            Build.VERSION.RELEASE
        );

        info(
            parent,
            "Android API",
            String.valueOf(Build.VERSION.SDK_INT)
        );

        info(
            parent,
            "Аппаратная платформа",
            Build.HARDWARE
        );

        if (Build.VERSION.SDK_INT >= 31) {
            info(
                parent,
                "Процессор",
                Build.SOC_MODEL
            );
        }

        long storage = getFilesDir().getUsableSpace();

        info(
            parent,
            "Свободное место",
            storage > 0
                ? String.format(
                    Locale.getDefault(),
                    "%.1f ГиБ",
                    storage / 1073741824.0
                )
                : "Нет данных"
        );

        gap(parent, 10);

        parent.addView(
            secondaryButton(
                "Настройки питания",
                () -> openSettings(
                    Settings.ACTION_BATTERY_SAVER_SETTINGS
                )
            ),
            full()
        );

        gap(parent, 12);

        parent.addView(
            secondaryButton(
                "Настройки приложений",
                () -> openSettings(
                    Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS
                )
            ),
            full()
        );

        gap(parent, 24);

        TextView footer = text(
            "FrostBoost 3.0.0\nLiquid Edition",
            14,
            MUTED,
            true
        );

        footer.setGravity(Gravity.CENTER);

        parent.addView(footer, full());
    }

    private void info(
        LinearLayout parent,
        String title,
        String value
    ) {
        LinearLayout panel = card();

        panel.addView(
            text(title, 13, MUTED, false)
        );

        gap(panel, 6);

        panel.addView(
            text(value, 17, WHITE, true)
        );

        parent.addView(panel, full());

        gap(parent, 11);
    }

    private void buildNavigation() {
        LinearLayout bar = row();

        bar.setBackground(glass(36));

        bar.setPadding(
            dp(5),
            dp(6),
            dp(5),
            dp(6)
        );

        String[] names = {
            "⌂\nГлавная",
            "◫\nИгры",
            "❄\nEngine",
            "⚙\nЕщё"
        };

        for (int i = 0; i < names.length; i++) {
            int index = i;

            TextView tab = text(
                names[i],
                13,
                MUTED,
                true
            );

            tab.setGravity(Gravity.CENTER);

            tab.setLineSpacing(dp(4), 1f);

            tab.setPadding(
                dp(2),
                dp(11),
                dp(2),
                dp(11)
            );

            tab.setOnClickListener(
                v -> showPage(index)
            );

            tabs[i] = tab;

            bar.addView(tab, weight());
        }

        LinearLayout.LayoutParams layout = full();

        layout.setMargins(
            dp(13),
            dp(5),
            dp(13),
            dp(12)
        );

        main.addView(bar, layout);
    }

    private void showPage(int index) {
        currentPage = index;

        for (int i = 0; i < pages.length; i++) {
            boolean selected = index == i;

            pages[i].setVisibility(
                selected ? View.VISIBLE : View.GONE
            );

            tabs[i].setTextColor(
                selected ? CYAN : MUTED
            );

            tabs[i].setBackground(
                selected ? glass(28) : null
            );
        }

        View page = pages[index];

        page.animate().cancel();

        page.setAlpha(0.4f);

        page.setTranslationY(dp(12));

        page.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(220)
            .start();

        if (index == 2) {
            updateShizuku();
        }
    }

    @SuppressWarnings("deprecation")
    private void scanApplications() {
        if (scanning) {
            return;
        }

        scanning = true;

        worker.execute(() -> {
            List<Game> found = new ArrayList<>();

            Set<String> seen = new HashSet<>();

            boolean success = true;

            try {
                PackageManager pm = getPackageManager();

                Intent intent = new Intent(
                    Intent.ACTION_MAIN
                );

                intent.addCategory(
                    Intent.CATEGORY_LAUNCHER
                );

                List<ResolveInfo> results =
                    pm.queryIntentActivities(intent, 0);

                for (ResolveInfo entry : results) {
                    if (
                        Thread.currentThread().isInterrupted()
                    ) {
                        return;
                    }

                    if (
                        entry.activityInfo == null ||
                        entry.activityInfo.applicationInfo == null
                    ) {
                        continue;
                    }

                    String id =
                        entry.activityInfo.packageName;

                    if (
                        id == null ||
                        id.equals(getPackageName()) ||
                        !seen.add(id)
                    ) {
                        continue;
                    }

                    ApplicationInfo app =
                        entry.activityInfo.applicationInfo;

                    if (!app.enabled) {
                        continue;
                    }

                    String name = String.valueOf(
                        entry.loadLabel(pm)
                    );

                    boolean game =
                        app.category ==
                            ApplicationInfo.CATEGORY_GAME ||
                        STANDOFF.equals(id);

                    found.add(
                        new Game(name, id, game)
                    );
                }

                found.sort(
                    (a, b) ->
                        a.name.compareToIgnoreCase(b.name)
                );

            } catch (SecurityException error) {
                success = false;
            }

            final boolean completed = success;

            handler.post(() -> {
                if (isDestroyed() || isFinishing()) {
                    return;
                }

                scanning = false;

                if (!completed) {
                    gameCount.setText(
                        "Поиск приложений недоступен"
                    );

                    return;
                }

                applications.clear();

                applications.addAll(found);

                scanComplete = true;

                renderGames();
            });
        });
    }

    private void renderGames() {
        homeGames.removeAllViews();

        library.removeAllViews();

        int total = 0;

        int saved = 0;

        for (Game game : applications) {
            boolean favorite = favorites.contains(
                game.packageName
            );

            if (favorite) {
                addGame(homeGames, game);

                saved++;
            }

            if (favorite || game.game) {
                addGame(library, game);

                total++;
            }
        }

        gameCount.setText(
            "Игр: " + total +
            "  •  Избранных: " + saved
        );

        if (saved == 0) {
            homeGames.addView(
                text(
                    "Нажми ＋, чтобы добавить игру.",
                    14,
                    MUTED,
                    false
                )
            );
        }

        if (total == 0) {
            library.addView(
                text(
                    "Добавь игры вручную.",
                    14,
                    MUTED,
                    false
                )
            );
        }
    }

    private void addGame(
        LinearLayout parent,
        Game game
    ) {
        LinearLayout panel = row();

        panel.setBackground(glass(28));

        panel.setPadding(
            dp(13),
            dp(13),
            dp(13),
            dp(13)
        );

        ImageView icon = new ImageView(this);

        try {
            icon.setImageDrawable(
                getPackageManager()
                    .getApplicationIcon(game.packageName)
            );

        } catch (
            PackageManager.NameNotFoundException |
            SecurityException error
        ) {
            icon.setImageResource(
                android.R.drawable.sym_def_app_icon
            );
        }

        panel.addView(
            icon,
            size(dp(46), dp(46))
        );

        space(panel, 12);

        TextView name = text(
            game.name,
            15,
            WHITE,
            true
        );

        name.setMaxLines(2);

        name.setEllipsize(
            android.text.TextUtils.TruncateAt.END
        );

        panel.addView(name, weight());

        space(panel, 7);

        TextView play = button(
            "Играть",
            () -> launch(game.packageName)
        );

        play.setTextSize(13);

        play.setPadding(
            dp(14),
            dp(12),
            dp(14),
            dp(12)
        );

        panel.addView(play);

        panel.setOnLongClickListener(view -> {
            if (favorites.contains(game.packageName)) {
                favorites.remove(game.packageName);

                toast("Убрано из избранного");

            } else {
                favorites.add(game.packageName);

                toast("Добавлено в избранное");
            }

            saveFavorites();

            renderGames();

            return true;
        });

        parent.addView(panel, full());

        gap(parent, 11);
    }

    private void chooseGames() {
        if (!scanComplete) {
            toast("Дождись поиска приложений");

            return;
        }

        if (applications.isEmpty()) {
            toast("Приложения не найдены");

            return;
        }

        List<Game> snapshot =
            new ArrayList<>(applications);

        String[] labels =
            new String[snapshot.size()];

        boolean[] checked =
            new boolean[snapshot.size()];

        for (int i = 0; i < snapshot.size(); i++) {
            Game game = snapshot.get(i);

            labels[i] = game.name;

            checked[i] = favorites.contains(
                game.packageName
            );
        }

        new AlertDialog.Builder(this)
            .setTitle("Выбери игры")
            .setMultiChoiceItems(
                labels,
                checked,
                (dialog, index, value) ->
                    checked[index] = value
            )
            .setNegativeButton("Отмена", null)
            .setPositiveButton(
                "Сохранить",
                (dialog, which) -> {
                    for (
                        int i = 0;
                        i < snapshot.size();
                        i++
                    ) {
                        String id =
                            snapshot.get(i).packageName;

                        if (checked[i]) {
                            favorites.add(id);
                        } else {
                            favorites.remove(id);
                        }
                    }

                    saveFavorites();

                    renderGames();
                }
            )
            .show();
    }

    private void saveFavorites() {
        prefs.edit()
            .putStringSet(
                "favorites",
                new HashSet<>(favorites)
            )
            .apply();
    }

    private void launch(String packageName) {
        if (
            power != null &&
            power.getCurrentThermalStatus() >=
                PowerManager.THERMAL_STATUS_SEVERE
        ) {
            new AlertDialog.Builder(this)
                .setTitle("Сильный нагрев")
                .setMessage(
                    "Android сообщает о сильном " +
                    "нагреве. Дай телефону остыть."
                )
                .setPositiveButton("Понятно", null)
                .show();

            return;
        }

        try {
            Intent intent = getPackageManager()
                .getLaunchIntentForPackage(packageName);

            if (intent == null) {
                toast("Приложение не найдено");

                return;
            }

            startActivity(intent);

        } catch (
            ActivityNotFoundException |
            SecurityException error
        ) {
            toast("Не удалось запустить приложение");
        }
    }

    private void optimize() {
        StringBuilder report = new StringBuilder();

        boolean saver = false;

        boolean hot = false;

        if (power != null) {
            saver = power.isPowerSaveMode();

            hot = power.getCurrentThermalStatus() >=
                PowerManager.THERMAL_STATUS_MODERATE;

            report.append(
                hot
                    ? "● Повышенный нагрев\n"
                    : "● Нет умеренного или сильного нагрева\n"
            );

            report.append(
                saver
                    ? "● Энергосбережение включено\n"
                    : "● Энергосбережение выключено\n"
            );
        }

        if (memory != null) {
            ActivityManager.MemoryInfo info =
                new ActivityManager.MemoryInfo();

            memory.getMemoryInfo(info);

            report.append(
                String.format(
                    Locale.getDefault(),
                    "● Доступно RAM: %.2f ГиБ\n",
                    info.availMem / 1073741824.0
                )
            );

            if (info.lowMemory) {
                report.append(
                    "● Android сообщает о нехватке памяти\n"
                );
            }
        }

        long storage = getFilesDir().getUsableSpace();

        if (storage > 0) {
            report.append(
                String.format(
                    Locale.getDefault(),
                    "● Свободное место: %.1f ГиБ\n",
                    storage / 1073741824.0
                )
            );
        }

        if (hot) {
            report.append(
                "\nРекомендуется охладить устройство.\n"
            );
        }

        if (saver) {
            report.append(
                "\nПроверь режим энергосбережения.\n"
            );
        }

        report.append(
            "\nПроверка завершена. " +
            "Системные параметры не изменялись."
        );

        AlertDialog.Builder dialog =
            new AlertDialog.Builder(this);

        dialog.setTitle("FrostBoost • Оптимизация");

        dialog.setMessage(report.toString());

        dialog.setNegativeButton("Закрыть", null);

        if (saver) {
            dialog.setPositiveButton(
                "Питание",
                (d, w) -> openSettings(
                    Settings.ACTION_BATTERY_SAVER_SETTINGS
                )
            );
        } else {
            dialog.setPositiveButton(
                "Игры",
                (d, w) -> showPage(1)
            );
        }

        dialog.show();
    }

    private void connectShizuku() {
        try {
            if (!Shizuku.pingBinder()) {
                Intent intent = getPackageManager()
                    .getLaunchIntentForPackage(SHIZUKU_APP);

                if (intent != null) {
                    startActivity(intent);

                } else {
                    toast("Сначала установи Shizuku");
                }

                return;
            }

            if (Shizuku.isPreV11()) {
                toast("Обнови Shizuku");

                return;
            }

            if (
                Shizuku.checkSelfPermission() ==
                PackageManager.PERMISSION_GRANTED
            ) {
                updateShizuku();

                toast("Shizuku уже подключён");

                return;
            }

            if (
                Shizuku.shouldShowRequestPermissionRationale()
            ) {
                toast(
                    "Разреши FrostBoost доступ " +
                    "в настройках Shizuku"
                );

                return;
            }

            Shizuku.requestPermission(SHIZUKU_REQUEST);

        } catch (RuntimeException error) {
            toast("Сервис Shizuku недоступен");

            updateShizuku();
        }
    }

    private void updateShizuku() {
        if (shizukuStatus == null) {
            return;
        }

        try {
            if (!Shizuku.pingBinder()) {
                shizukuStatus.setText(
                    "● Сервис не запущен"
                );

                shizukuStatus.setTextColor(ORANGE);

                return;
            }

            if (Shizuku.isPreV11()) {
                shizukuStatus.setText(
                    "● Требуется обновление"
                );

                shizukuStatus.setTextColor(ORANGE);

                return;
            }

            boolean allowed =
                Shizuku.checkSelfPermission() ==
                PackageManager.PERMISSION_GRANTED;

            shizukuStatus.setText(
                allowed
                    ? "● Подключено"
                    : "● Требуется разрешение"
            );

            shizukuStatus.setTextColor(
                allowed ? GREEN : ORANGE
            );

        } catch (RuntimeException error) {
            shizukuStatus.setText(
                "● Соединение недоступно"
            );

            shizukuStatus.setTextColor(RED);
        }
    }

    private void selectProfile(int scale) {
        if (
            scale != 100 &&
            scale != 85 &&
            scale != 70 &&
            scale != 50
        ) {
            return;
        }

        prefs.edit()
            .putInt("graphics_target", scale)
            .apply();

        refreshProfile();

        toast(
            "Целевой профиль сохранён. " +
            "Графика игры не изменена."
        );
    }

    private void refreshProfile() {
        int scale = prefs.getInt(
            "graphics_target",
            100
        );

        String name;

        switch (scale) {
            case 85:
                name = "Balanced";
                break;

            case 70:
                name = "Potato";
                break;

            case 50:
                name = "Ultra Potato";
                break;

            default:
                name = "Original";
                scale = 100;
        }

        android.util.DisplayMetrics metrics =
            getResources().getDisplayMetrics();

        int width = Math.max(
            metrics.widthPixels,
            metrics.heightPixels
        );

        int height = Math.min(
            metrics.widthPixels,
            metrics.heightPixels
        );

        int targetWidth =
            Math.round(width * scale / 100f);

        int targetHeight =
            Math.round(height * scale / 100f);

        selectedProfile.setText(
            name + " • " + scale + "%\n" +
            "Расчётная область: " +
            targetWidth + " × " + targetHeight
        );
    }

    private void showSensitivityTips() {
        new AlertDialog.Builder(this)
            .setTitle("Sens Fix")
            .setMessage(
                "Для более предсказуемого управления:\n\n" +

                "• Выбери стабильный лимит FPS.\n\n" +

                "• Отключи ускорение камеры в игре, " +
                "если настройка доступна.\n\n" +

                "• Не меняй системный DPI для " +
                "регулировки чувствительности.\n\n" +

                "• Сравни плавность управления до " +
                "и после нагрева.\n\n" +

                "• Проверь интервалы касаний " +
                "через Sens Test.\n\n" +

                "FrostBoost не изменяет чувствительность " +
                "камеры внутри игры."
            )
            .setPositiveButton(
                "Sens Test",
                (d, w) -> startActivity(
                    new Intent(
                        this,
                        TouchTestActivity.class
                    )
                )
            )
            .setNegativeButton("Закрыть", null)
            .show();
    }

    private void showPotatoTips() {
        new AlertDialog.Builder(this)
            .setTitle("Potato • Standoff 2")
            .setMessage(
                "Рекомендуемые параметры внутри игры, " +
                "если они доступны:\n\n" +

                "• Низкая детализация окружения.\n" +
                "• Минимальное качество эффектов.\n" +
                "• Сглаживание выключено.\n" +
                "• Тени выключены.\n" +
                "• Минимальная детализация шейдеров.\n" +
                "• Ограничение 60 FPS.\n\n" +

                "Снижение разрешения не гарантирует " +
                "отдельную пикселизацию освещения."
            )
            .setPositiveButton(
                "Запустить",
                (d, w) -> launch(STANDOFF)
            )
            .setNegativeButton("Закрыть", null)
            .show();
    }

    private void buildMini(FrameLayout root) {
        mini = column();

        mini.setGravity(Gravity.CENTER);

        mini.setBackground(glass(20));

        miniTemperature = text(
            "—",
            23,
            WHITE,
            true
        );

        miniStatus = text(
            "—",
            12,
            GREEN,
            true
        );

        miniStatus.setGravity(Gravity.CENTER);

        mini.addView(miniTemperature);

        gap(mini, 5);

        mini.addView(miniStatus);

        mini.setVisibility(View.GONE);

        root.addView(
            mini,
            new FrameLayout.LayoutParams(-1, -1)
        );
    }

    private void openMini() {
        if (
            !getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_PICTURE_IN_PICTURE
            )
        ) {
            toast("Мини-окно не поддерживается");

            return;
        }

        try {
            PictureInPictureParams params =
                new PictureInPictureParams.Builder()
                    .setAspectRatio(new Rational(16, 9))
                    .build();

            if (!enterPictureInPictureMode(params)) {
                toast(
                    "Разреши режим «Картинка в картинке»"
                );
            }

        } catch (RuntimeException error) {
            toast("Не удалось открыть мини-монитор");
        }
    }

    private void showMini(boolean enabled) {
        main.setVisibility(
            enabled ? View.GONE : View.VISIBLE
        );

        mini.setVisibility(
            enabled ? View.VISIBLE : View.GONE
        );
    }

    @Override
    public void onPictureInPictureModeChanged(
        boolean enabled,
        Configuration configuration
    ) {
        super.onPictureInPictureModeChanged(
            enabled,
            configuration
        );

        showMini(enabled);
    }

    @SuppressWarnings("deprecation")
    private void updateStats() {
        Intent data = registerReceiver(
            null,
            new IntentFilter(
                Intent.ACTION_BATTERY_CHANGED
            )
        );

        if (data != null) {
            int raw = data.getIntExtra(
                BatteryManager.EXTRA_TEMPERATURE,
                Integer.MIN_VALUE
            );

            if (raw >= -400 && raw <= 900) {
                float degrees = raw / 10f;

                ring.setValue(degrees);

                graph.add(degrees);

                miniTemperature.setText(
                    String.format(
                        Locale.getDefault(),
                        "%.1f°C",
                        degrees
                    )
                );

            } else {
                ring.setValue(Float.NaN);

                miniTemperature.setText("—");
            }

            int level = data.getIntExtra(
                BatteryManager.EXTRA_LEVEL,
                -1
            );

            int scale = data.getIntExtra(
                BatteryManager.EXTRA_SCALE,
                -1
            );

            if (
                level >= 0 &&
                scale > 0 &&
                level <= scale
            ) {
                int percent = Math.round(
                    100f * level / scale
                );

                battery.setText(percent + "%");

                battery.setTextColor(
                    percent <= 15 ? RED : GREEN
                );

            } else {
                battery.setText("—");
            }

        } else {
            ring.setValue(Float.NaN);

            miniTemperature.setText("—");

            battery.setText("—");
        }

        if (memory != null) {
            ActivityManager.MemoryInfo info =
                new ActivityManager.MemoryInfo();

            memory.getMemoryInfo(info);

            if (
                info.availMem >= 0 &&
                info.totalMem > 0 &&
                info.availMem <= info.totalMem
            ) {
                ram.setText(
                    String.format(
                        Locale.getDefault(),
                        "%.1f ГиБ",
                        info.availMem / 1073741824.0
                    )
                );

                ram.setTextColor(
                    info.lowMemory ? ORANGE : CYAN
                );

            } else {
                ram.setText("—");
            }
        }

        android.view.Display display =
            getWindowManager().getDefaultDisplay();

        if (display != null) {
            float rate = display.getRefreshRate();

            hz.setText(
                Float.isFinite(rate) &&
                rate > 0 &&
                rate < 1000
                    ? Math.round(rate) + " Гц"
                    : "—"
            );
        }

        if (power != null) {
            int status = power.getCurrentThermalStatus();

            switch (status) {
                case PowerManager.THERMAL_STATUS_NONE:
                    thermalLabel("Нагрев в норме", GREEN);
                    break;

                case PowerManager.THERMAL_STATUS_LIGHT:
                    thermalLabel("Лёгкий нагрев", CYAN);
                    break;

                case PowerManager.THERMAL_STATUS_MODERATE:
                    thermalLabel("Умеренный нагрев", ORANGE);
                    break;

                case PowerManager.THERMAL_STATUS_SEVERE:
                    thermalLabel("Сильный нагрев", RED);
                    break;

                case PowerManager.THERMAL_STATUS_CRITICAL:
                    thermalLabel("Критический нагрев", RED);
                    break;

                case PowerManager.THERMAL_STATUS_EMERGENCY:
                    thermalLabel("Перегрев", RED);
                    break;

                case PowerManager.THERMAL_STATUS_SHUTDOWN:
                    thermalLabel("Угроза выключения", RED);
                    break;

                default:
                    thermalLabel("Нет данных", MUTED);
            }
        } else {
            thermalLabel("Нет данных", MUTED);
        }

        if (currentPage == 2) {
            updateShizuku();
        }
    }

    private void thermalLabel(
        String message,
        int color
    ) {
        thermal.setText("●  " + message);

        thermal.setTextColor(color);

        miniStatus.setText(message);

        miniStatus.setTextColor(color);

        ring.setAccent(color);
    }

    private void openSettings(String action) {
        try {
            startActivity(new Intent(action));

        } catch (
            ActivityNotFoundException |
            SecurityException error
        ) {
            try {
                startActivity(
                    new Intent(Settings.ACTION_SETTINGS)
                );

            } catch (
                ActivityNotFoundException |
                SecurityException fallback
            ) {
                toast("Настройки недоступны");
            }
        }
    }

    private void toast(String value) {
        Toast.makeText(
            this,
            value,
            Toast.LENGTH_SHORT
        ).show();
    }

    private static final class TemperatureRing
        extends View {

        private final Paint paint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

        private final RectF bounds = new RectF();

        private final float density;

        private float temperature = Float.NaN;

        private int accent = CYAN;

        TemperatureRing(Context context) {
            super(context);

            density = getResources()
                .getDisplayMetrics().density;

            paint.setStrokeCap(Paint.Cap.ROUND);

            paint.setTextAlign(Paint.Align.CENTER);
        }

        void setValue(float value) {
            temperature = value;

            setContentDescription(
                Float.isFinite(value)
                    ? String.format(
                        Locale.getDefault(),
                        "Температура батареи %.1f градуса",
                        value
                    )
                    : "Температура недоступна"
            );

            invalidate();
        }

        void setAccent(int color) {
            accent = color;

            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);

            float cx = getWidth() / 2f;

            float cy = getHeight() / 2f;

            float radius =
                Math.min(cx, cy) - 14f * density;

            if (radius <= 0) {
                return;
            }

            bounds.set(
                cx - radius,
                cy - radius,
                cx + radius,
                cy + radius
            );

            paint.setStyle(Paint.Style.STROKE);

            paint.setStrokeWidth(9f * density);

            paint.setColor(0xFF1C3454);

            canvas.drawArc(
                bounds,
                135f,
                270f,
                false,
                paint
            );

            if (Float.isFinite(temperature)) {
                float progress = Math.max(
                    0f,
                    Math.min(1f, temperature / 60f)
                );

                paint.setColor(
                    (accent & 0x00FFFFFF) | 0x33000000
                );

                paint.setStrokeWidth(17f * density);

                canvas.drawArc(
                    bounds,
                    135f,
                    270f * progress,
                    false,
                    paint
                );

                paint.setColor(accent);

                paint.setStrokeWidth(8f * density);

                canvas.drawArc(
                    bounds,
                    135f,
                    270f * progress,
                    false,
                    paint
                );
            }

            paint.setStyle(Paint.Style.FILL);

            paint.setTypeface(Typeface.DEFAULT_BOLD);

            paint.setTextSize(31f * density);

            paint.setColor(WHITE);

            String value = Float.isFinite(temperature)
                ? String.format(
                    Locale.getDefault(),
                    "%.1f°",
                    temperature
                )
                : "—";

            canvas.drawText(
                value,
                cx,
                cy + 5f * density,
                paint
            );

            paint.setColor(MUTED);

            paint.setTextSize(10f * density);

            canvas.drawText(
                "БАТАРЕЯ  °C",
                cx,
                cy + 25f * density,
                paint
            );
        }
    }

    private static final class TemperatureGraph
        extends View {

        private final ArrayDeque<Float> samples =
            new ArrayDeque<>();

        private final Paint paint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

        private final Path line = new Path();

        private final Path area = new Path();

        private final float density;

        TemperatureGraph(Context context) {
            super(context);

            density = getResources()
                .getDisplayMetrics().density;

            paint.setStrokeJoin(Paint.Join.ROUND);

            paint.setStrokeCap(Paint.Cap.ROUND);
        }

        void add(float value) {
            if (!Float.isFinite(value)) {
                return;
            }

            if (samples.size() >= 60) {
                samples.removeFirst();
            }

            samples.addLast(value);

            invalidate();
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);

            float width = getWidth();

            float height = getHeight();

            if (width <= 0 || height <= 0) {
                return;
            }

            paint.setStyle(Paint.Style.STROKE);

            paint.setColor(0x253F88BD);

            paint.setStrokeWidth(density);

            for (int i = 1; i <= 3; i++) {
                float y = height * i / 4f;

                canvas.drawLine(0, y, width, y, paint);
            }

            if (samples.size() < 2) {
                return;
            }

            float min = Float.MAX_VALUE;

            float max = -Float.MAX_VALUE;

            for (float sample : samples) {
                min = Math.min(min, sample);

                max = Math.max(max, sample);
            }

            float range = Math.max(5f, max - min);

            float bottom =
                (min + max) / 2f - range / 2f;

            float step =
                width / (samples.size() - 1f);

            float padding = density * 4f;

            line.reset();

            int index = 0;

            for (float sample : samples) {
                float x = index * step;

                float normalized =
                    (sample - bottom) / range;

                float y = height - padding -
                    normalized *
                    Math.max(1f, height - 2f * padding);

                if (index == 0) {
                    line.moveTo(x, y);
                } else {
                    line.lineTo(x, y);
                }

                index++;
            }

            area.set(line);

            area.lineTo(width, height);

            area.lineTo(0, height);

            area.close();

            paint.setStyle(Paint.Style.FILL);

            paint.setColor(0x2867CAFF);

            canvas.drawPath(area, paint);

            paint.setStyle(Paint.Style.STROKE);

            paint.setStrokeWidth(2.3f * density);

            paint.setColor(CYAN);

            canvas.drawPath(line, paint);
        }
    }
}