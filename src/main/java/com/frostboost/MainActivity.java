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
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.Typeface;

import android.graphics.drawable.GradientDrawable;

import android.os.BatteryManager;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.PowerManager;

import android.provider.Settings;

import android.text.Editable;
import android.text.TextWatcher;

import android.util.Rational;
import android.util.TypedValue;

import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;

import android.widget.ArrayAdapter;
import android.widget.EditText;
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

public class MainActivity extends Activity {

    private static final int BG = 0xFF02050B;
    private static final int CARD = 0xFF0A1426;
    private static final int CARD2 = 0xFF0E1D36;
    private static final int BORDER = 0xFF192E4B;
    private static final int WHITE = 0xFFF5F8FF;
    private static final int MUTED = 0xFF859BBB;
    private static final int BLUE = 0xFF3285FF;
    private static final int CYAN = 0xFF60DAFF;
    private static final int GREEN = 0xFF42E5A1;
    private static final int ORANGE = 0xFFFFB552;
    private static final int RED = 0xFFFF526D;

    private static final String FAVORITES = "favorites";
    private static final long INTERVAL = 2000L;

    private final Handler handler =
        new Handler(Looper.getMainLooper());

    private final ExecutorService scanner =
        Executors.newSingleThreadExecutor();

    private final List<Game> apps =
        new ArrayList<>();

    private final Set<String> favorites =
        new HashSet<>();

    private SharedPreferences preferences;

    private PowerManager power;
    private ActivityManager memory;

    private LinearLayout dashboard;
    private LinearLayout mini;
    private LinearLayout homeGames;
    private LinearLayout gamesList;

    private final View[] pages = new View[3];

    private final TextView[] navigation =
        new TextView[3];

    private TextView temperature;
    private TextView thermal;
    private TextView ram;
    private TextView battery;
    private TextView refresh;
    private TextView powerMode;
    private TextView miniTemp;
    private TextView miniStatus;
    private TextView gameCount;
    private TextView warning;

    private TemperatureGraph graph;

    private boolean active;
    private boolean scanning;
    private boolean warned;
    private boolean scanFinished;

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

        @Override
        public String toString() {
            return name;
        }
    }

    private final Runnable monitor = new Runnable() {

        @Override
        public void run() {
            if (!active) {
                return;
            }

            updateStats();

            handler.postDelayed(this, INTERVAL);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        preferences = getSharedPreferences(
            "frostboost",
            MODE_PRIVATE
        );

        favorites.addAll(
            preferences.getStringSet(
                FAVORITES,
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

        int initialPage = state == null
            ? 0
            : state.getInt("page", 0);

        showPage(
            Math.max(0, Math.min(2, initialPage))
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
        scanner.shutdownNow();

        handler.removeCallbacksAndMessages(null);

        super.onDestroy();
    }

    private int dp(float value) {
        return Math.round(
            value * getResources()
                .getDisplayMetrics().density
        );
    }

    private LinearLayout vertical() {
        LinearLayout view = new LinearLayout(this);

        view.setOrientation(LinearLayout.VERTICAL);

        return view;
    }

    private LinearLayout horizontal() {
        LinearLayout view = new LinearLayout(this);

        view.setOrientation(LinearLayout.HORIZONTAL);

        view.setGravity(Gravity.CENTER_VERTICAL);

        return view;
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
        return size(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        );
    }

    private LinearLayout.LayoutParams weight() {
        return new LinearLayout.LayoutParams(
            0,
            ViewGroup.LayoutParams.WRAP_CONTENT,
            1f
        );
    }

    private TextView text(
        String value,
        int fontSize,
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

    private GradientDrawable rounded(
        int color,
        int radius
    ) {
        GradientDrawable background =
            new GradientDrawable();

        background.setColor(color);

        background.setCornerRadius(dp(radius));

        background.setStroke(dp(1), BORDER);

        return background;
    }

    private GradientDrawable gradient(
        int start,
        int end,
        int radius
    ) {
        GradientDrawable background =
            new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{start, end}
            );

        background.setCornerRadius(dp(radius));

        return background;
    }

    private void gap(
        LinearLayout parent,
        int amount
    ) {
        parent.addView(
            new View(this),
            size(1, dp(amount))
        );
    }

    private void space(
        LinearLayout parent,
        int amount
    ) {
        parent.addView(
            new View(this),
            size(dp(amount), 1)
        );
    }

    private TextView button(
        String title,
        Runnable action
    ) {
        TextView view = text(
            title,
            15,
            WHITE,
            true
        );

        view.setGravity(Gravity.CENTER);

        view.setPadding(
            dp(15),
            dp(15),
            dp(15),
            dp(15)
        );

        view.setBackground(
            gradient(
                0xFF3285FF,
                0xFF1551BF,
                18
            )
        );

        view.setOnClickListener(v -> {
            animateButton(v);
            action.run();
        });

        return view;
    }

    private void animateButton(View view) {
        view.animate().cancel();

        view.animate()
            .scaleX(0.95f)
            .scaleY(0.95f)
            .setDuration(80)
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

        LinearLayout content = vertical();

        content.setPadding(
            dp(19),
            dp(20),
            dp(19),
            dp(25)
        );

        scroll.addView(
            content,
            new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        );

        pages[index] = scroll;

        return content;
    }

    private void createInterface() {
        FrameLayout root = new FrameLayout(this);

        root.setBackgroundColor(BG);

        dashboard = vertical();

        root.addView(
            dashboard,
            new FrameLayout.LayoutParams(-1, -1)
        );

        FrameLayout container =
            new FrameLayout(this);

        dashboard.addView(
            container,
            new LinearLayout.LayoutParams(
                -1,
                0,
                1f
            )
        );

        createHome(page(0));
        createGames(page(1));
        createSystem(page(2));

        for (View view : pages) {
            container.addView(
                view,
                new FrameLayout.LayoutParams(-1, -1)
            );
        }

        createNavigation();
        createMiniMonitor(root);

        setContentView(root);
    }

    private void createHome(LinearLayout parent) {
        TextView title = text(
            "FrostBoost",
            34,
            WHITE,
            true
        );

        parent.addView(title);

        gap(parent, 5);

        TextView subtitle = text(
            "GAME PERFORMANCE CENTER",
            11,
            BLUE,
            true
        );

        subtitle.setLetterSpacing(0.12f);

        parent.addView(subtitle);

        gap(parent, 23);

        LinearLayout panel = vertical();

        panel.setGravity(Gravity.CENTER);

        panel.setPadding(
            dp(16),
            dp(20),
            dp(16),
            dp(15)
        );

        panel.setBackground(
            gradient(
                0xFF123465,
                0xFF071120,
                30
            )
        );

        panel.addView(
            text(
                "ТЕМПЕРАТУРА БАТАРЕИ",
                11,
                MUTED,
                true
            )
        );

        gap(panel, 8);

        panel.addView(
            text("❄", 43, CYAN, false)
        );

        gap(panel, 6);

        temperature = text(
            "—",
            47,
            WHITE,
            true
        );

        panel.addView(temperature);

        gap(panel, 10);

        thermal = text(
            "Получение данных…",
            14,
            GREEN,
            true
        );

        panel.addView(thermal);

        gap(panel, 12);

        graph = new TemperatureGraph(this);

        panel.addView(
            graph,
            size(-1, dp(55))
        );

        gap(panel, 5);

        panel.addView(
            text(
                "Последние 60 измерений",
                11,
                MUTED,
                false
            )
        );

        parent.addView(panel, full());

        warning = text(
            "Сильный нагрев. Рекомендуется " +
            "приостановить игру.",
            14,
            RED,
            true
        );

        warning.setPadding(
            dp(10),
            dp(15),
            dp(10),
            dp(5)
        );

        warning.setVisibility(View.GONE);

        parent.addView(warning, full());

        gap(parent, 13);

        LinearLayout stats = horizontal();

        ram = stat(stats, "RAM", CYAN);

        space(stats, 8);

        refresh = stat(stats, "Экран", BLUE);

        space(stats, 8);

        battery = stat(stats, "Заряд", GREEN);

        parent.addView(stats, full());

        gap(parent, 17);

        parent.addView(
            button(
                "◫   Монитор поверх игры",
                this::openMini
            ),
            full()
        );

        gap(parent, 25);

        LinearLayout heading = horizontal();

        heading.addView(
            text("Мои игры", 22, WHITE, true),
            weight()
        );

        TextView add = text(
            "＋",
            27,
            CYAN,
            true
        );

        add.setGravity(Gravity.CENTER);

        add.setBackground(
            rounded(CARD2, 15)
        );

        add.setOnClickListener(v ->
            openGamePicker()
        );

        heading.addView(
            add,
            size(dp(44), dp(44))
        );

        parent.addView(heading, full());

        gap(parent, 13);

        homeGames = vertical();

        parent.addView(homeGames, full());

        homeGames.addView(
            text(
                "Поиск игр…",
                14,
                MUTED,
                false
            )
        );
    }

    private TextView stat(
        LinearLayout parent,
        String title,
        int color
    ) {
        LinearLayout card = vertical();

        card.setGravity(Gravity.CENTER);

        card.setPadding(
            dp(5),
            dp(15),
            dp(5),
            dp(15)
        );

        card.setBackground(
            rounded(CARD, 20)
        );

        card.addView(
            text(title, 12, MUTED, false)
        );

        gap(card, 8);

        TextView value = text(
            "—",
            16,
            color,
            true
        );

        value.setGravity(Gravity.CENTER);

        card.addView(value);

        parent.addView(card, weight());

        return value;
    }

    private void createGames(
        LinearLayout parent
    ) {
        parent.addView(
            text("Библиотека", 31, WHITE, true)
        );

        gap(parent, 8);

        gameCount = text(
            "Поиск приложений…",
            14,
            MUTED,
            false
        );

        parent.addView(gameCount);

        gap(parent, 20);

        parent.addView(
            button(
                "＋   Выбрать игры",
                this::openGamePicker
            ),
            full()
        );

        gap(parent, 14);

        parent.addView(
            text(
                "Игры определяются Android. " +
                "Через кнопку выше можно добавить " +
                "любое доступное приложение вручную.",
                13,
                MUTED,
                false
            ),
            full()
        );

        gap(parent, 20);

        gamesList = vertical();

        parent.addView(gamesList, full());
    }

    private void createSystem(
        LinearLayout parent
    ) {
        parent.addView(
            text("Система", 31, WHITE, true)
        );

        gap(parent, 23);

        addInfo(
            parent,
            "Устройство",
            android.os.Build.MANUFACTURER
                + " "
                + android.os.Build.MODEL
        );

        addInfo(
            parent,
            "Android",
            android.os.Build.VERSION.RELEASE
        );

        addInfo(
            parent,
            "Android API",
            String.valueOf(
                android.os.Build.VERSION.SDK_INT
            )
        );

        powerMode = addInfo(
            parent,
            "Энергосбережение",
            "—"
        );

        gap(parent, 12);

        parent.addView(
            button(
                "Настройки питания",
                () -> openSettings(
                    Settings.ACTION_BATTERY_SAVER_SETTINGS
                )
            ),
            full()
        );

        gap(parent, 12);

        parent.addView(
            button(
                "Настройки дисплея",
                () -> openSettings(
                    Settings.ACTION_DISPLAY_SETTINGS
                )
            ),
            full()
        );

        gap(parent, 12);

        parent.addView(
            button(
                "Настройки приложений",
                () -> openSettings(
                    Settings.ACTION_MANAGE_APPLICATIONS_SETTINGS
                )
            ),
            full()
        );

        gap(parent, 25);

        parent.addView(
            text(
                "О приложении",
                20,
                WHITE,
                true
            )
        );

        gap(parent, 12);

        TextView about = text(
            "FrostBoost 2.0.0\n\n" +
            "Игровой лаунчер и мониторинг устройства.\n\n" +
            "Температура относится к батарее, " +
            "а не непосредственно к процессору.\n\n" +
            "Герцы экрана не являются FPS игры.\n\n" +
            "Приложение не изменяет яркость " +
            "и аппаратную температурную защиту.",
            14,
            MUTED,
            false
        );

        about.setLineSpacing(dp(3), 1f);

        parent.addView(about, full());
    }

    private TextView addInfo(
        LinearLayout parent,
        String label,
        String value
    ) {
        LinearLayout card = vertical();

        card.setBackground(
            rounded(CARD, 20)
        );

        card.setPadding(
            dp(17),
            dp(16),
            dp(17),
            dp(16)
        );

        card.addView(
            text(label, 13, MUTED, false)
        );

        gap(card, 7);

        TextView result = text(
            value,
            17,
            WHITE,
            true
        );

        card.addView(result);

        parent.addView(card, full());

        gap(parent, 10);

        return result;
    }

    private void createNavigation() {
        LinearLayout bar = horizontal();

        bar.setPadding(
            dp(5),
            dp(7),
            dp(5),
            dp(7)
        );

        bar.setBackground(
            rounded(CARD, 28)
        );

        String[] labels = {
            "⌂\nГлавная",
            "◫\nИгры",
            "⚙\nСистема"
        };

        for (int i = 0; i < labels.length; i++) {
            final int index = i;

            TextView item = text(
                labels[i],
                14,
                MUTED,
                true
            );

            item.setGravity(Gravity.CENTER);

            item.setLineSpacing(dp(4), 1f);

            item.setPadding(
                dp(4),
                dp(10),
                dp(4),
                dp(10)
            );

            item.setOnClickListener(v ->
                showPage(index)
            );

            navigation[i] = item;

            bar.addView(item, weight());
        }

        LinearLayout.LayoutParams layout = full();

        layout.setMargins(
            dp(14),
            dp(5),
            dp(14),
            dp(12)
        );

        dashboard.addView(bar, layout);
    }

    private void showPage(int index) {
        currentPage = index;

        for (int i = 0; i < pages.length; i++) {
            boolean selected = i == index;

            pages[i].setVisibility(
                selected ? View.VISIBLE : View.GONE
            );

            navigation[i].setTextColor(
                selected ? CYAN : MUTED
            );

            navigation[i].setBackground(
                selected
                    ? rounded(CARD2, 20)
                    : null
            );
        }

        View page = pages[index];

        page.animate().cancel();

        page.setAlpha(0.5f);

        page.setTranslationY(dp(8));

        page.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(200)
            .start();
    }

    @SuppressWarnings("deprecation")
    private void scanApplications() {
        if (scanning) {
            return;
        }

        scanning = true;

        scanner.execute(() -> {
            List<Game> found = new ArrayList<>();

            Set<String> seen = new HashSet<>();

            boolean success = true;

            try {
                PackageManager pm =
                    getPackageManager();

                Intent intent = new Intent(
                    Intent.ACTION_MAIN
                );

                intent.addCategory(
                    Intent.CATEGORY_LAUNCHER
                );

                List<ResolveInfo> results =
                    pm.queryIntentActivities(
                        intent,
                        0
                    );

                for (ResolveInfo info : results) {
                    if (
                        Thread.currentThread()
                            .isInterrupted()
                    ) {
                        return;
                    }

                    if (
                        info.activityInfo == null ||
                        info.activityInfo.applicationInfo
                            == null
                    ) {
                        continue;
                    }

                    String id =
                        info.activityInfo.packageName;

                    if (
                        id == null ||
                        id.equals(getPackageName()) ||
                        !seen.add(id)
                    ) {
                        continue;
                    }

                    ApplicationInfo app =
                        info.activityInfo.applicationInfo;

                    if (!app.enabled) {
                        continue;
                    }

                    String name = String.valueOf(
                        info.loadLabel(pm)
                    );

                    boolean game =
                        app.category ==
                            ApplicationInfo.CATEGORY_GAME;

                    found.add(
                        new Game(name, id, game)
                    );
                }

                found.sort(
                    (a, b) ->
                        a.name.compareToIgnoreCase(
                            b.name
                        )
                );

            } catch (SecurityException error) {
                success = false;
            }

            final boolean completed = success;

            handler.post(() -> {
                if (
                    isDestroyed() ||
                    isFinishing()
                ) {
                    return;
                }

                scanning = false;

                if (!completed) {
                    gameCount.setText(
                        "Поиск приложений недоступен"
                    );

                    toast(
                        "Android ограничил доступ " +
                        "к списку приложений."
                    );

                    return;
                }

                scanFinished = true;

                apps.clear();
                apps.addAll(found);

                renderGames();
            });
        });
    }

    private void renderGames() {
        homeGames.removeAllViews();
        gamesList.removeAllViews();

        int count = 0;
        int selected = 0;

        for (Game game : apps) {
            boolean favorite =
                favorites.contains(
                    game.packageName
                );

            if (favorite) {
                addGameRow(homeGames, game);
                selected++;
            }

            if (game.game || favorite) {
                addGameRow(gamesList, game);
                count++;
            }
        }

        gameCount.setText(
            "В библиотеке: " + count +
            "  •  Избрано: " + selected
        );

        if (selected == 0) {
            homeGames.addView(
                text(
                    "Нажми ＋ и добавь любимые игры.",
                    14,
                    MUTED,
                    false
                )
            );
        }

        if (count == 0) {
            gamesList.addView(
                text(
                    "Выбери игры вручную.",
                    14,
                    MUTED,
                    false
                )
            );
        }
    }

    private void addGameRow(
        LinearLayout parent,
        Game game
    ) {
        LinearLayout row = horizontal();

        row.setBackground(
            rounded(CARD, 22)
        );

        row.setPadding(
            dp(12),
            dp(13),
            dp(12),
            dp(13)
        );

        ImageView icon = new ImageView(this);

        icon.setScaleType(
            ImageView.ScaleType.FIT_CENTER
        );

        try {
            icon.setImageDrawable(
                getPackageManager()
                    .getApplicationIcon(
                        game.packageName
                    )
            );

        } catch (
            PackageManager.NameNotFoundException |
            SecurityException error
        ) {
            icon.setImageResource(
                android.R.drawable.sym_def_app_icon
            );
        }

        row.addView(
            icon,
            size(dp(45), dp(45))
        );

        space(row, 11);

        TextView title = text(
            game.name,
            15,
            WHITE,
            true
        );

        title.setMaxLines(2);

        title.setEllipsize(
            android.text.TextUtils.TruncateAt.END
        );

        row.addView(title, weight());

        space(row, 8);

        TextView launch = button(
            "Играть",
            () -> launchGame(game)
        );

        launch.setTextSize(
            TypedValue.COMPLEX_UNIT_SP,
            13
        );

        launch.setPadding(
            dp(13),
            dp(12),
            dp(13),
            dp(12)
        );

        row.addView(launch);

        row.setOnLongClickListener(v -> {
            toggleFavorite(game);

            return true;
        });

        parent.addView(row, full());

        gap(parent, 11);
    }

    private void toggleFavorite(Game game) {
        if (
            favorites.contains(game.packageName)
        ) {
            favorites.remove(game.packageName);

            toast("Удалено из избранного");

        } else {
            favorites.add(game.packageName);

            toast("Добавлено в избранное");
        }

        saveFavorites();

        renderGames();
    }

    private void saveFavorites() {
        preferences.edit()
            .putStringSet(
                FAVORITES,
                new HashSet<>(favorites)
            )
            .apply();
    }

    private void openGamePicker() {
        if (!scanFinished) {
            toast(
                scanning
                    ? "Идёт поиск приложений…"
                    : "Список приложений недоступен."
            );

            return;
        }

        if (apps.isEmpty()) {
            toast("Приложения не найдены.");

            return;
        }

        List<Game> snapshot =
            new ArrayList<>(apps);

        Set<String> pending =
            new HashSet<>(favorites);

        LinearLayout content = vertical();

        content.setPadding(
            dp(16),
            dp(6),
            dp(16),
            0
        );

        EditText search = new EditText(this);

        search.setHint("Поиск игры");

        search.setHintTextColor(MUTED);

        search.setTextColor(WHITE);

        search.setSingleLine(true);

        content.addView(search, full());

        android.widget.ListView list =
            new android.widget.ListView(this);

        ArrayAdapter<Game> adapter =
            new ArrayAdapter<>(
                this,
                android.R.layout.simple_list_item_multiple_choice,
                new ArrayList<>(snapshot)
            );

        list.setChoiceMode(
            android.widget.ListView.CHOICE_MODE_MULTIPLE
        );

        list.setAdapter(adapter);

        Runnable refreshChecks = () -> {
            list.clearChoices();

            for (
                int i = 0;
                i < adapter.getCount();
                i++
            ) {
                Game game = adapter.getItem(i);

                if (game != null) {
                    list.setItemChecked(
                        i,
                        pending.contains(
                            game.packageName
                        )
                    );
                }
            }
        };

        refreshChecks.run();

        list.setOnItemClickListener(
            (parent, view, position, id) -> {
                Game game = adapter.getItem(position);

                if (game == null) {
                    return;
                }

                if (list.isItemChecked(position)) {
                    pending.add(game.packageName);
                } else {
                    pending.remove(game.packageName);
                }
            }
        );

        search.addTextChangedListener(
            new TextWatcher() {

                @Override
                public void beforeTextChanged(
                    CharSequence s,
                    int start,
                    int count,
                    int after
                ) {
                }

                @Override
                public void onTextChanged(
                    CharSequence s,
                    int start,
                    int before,
                    int count
                ) {
                    String query = s.toString()
                        .trim()
                        .toLowerCase(Locale.ROOT);

                    adapter.setNotifyOnChange(false);

                    adapter.clear();

                    for (Game game : snapshot) {
                        if (
                            game.name
                                .toLowerCase(Locale.ROOT)
                                .contains(query) ||
                            game.packageName
                                .toLowerCase(Locale.ROOT)
                                .contains(query)
                        ) {
                            adapter.add(game);
                        }
                    }

                    adapter.notifyDataSetChanged();

                    refreshChecks.run();
                }

                @Override
                public void afterTextChanged(
                    Editable s
                ) {
                }
            }
        );

        int screenHeight =
            getResources()
                .getDisplayMetrics()
                .heightPixels;

        content.addView(
            list,
            size(
                -1,
                Math.min(
                    dp(360),
                    screenHeight / 2
                )
            )
        );

        new AlertDialog.Builder(this)
            .setTitle("Мои игры")
            .setView(content)
            .setNegativeButton(
                "Отмена",
                null
            )
            .setPositiveButton(
                "Сохранить",
                (dialog, which) -> {
                    favorites.clear();

                    favorites.addAll(pending);

                    saveFavorites();

                    renderGames();
                }
            )
            .show();
    }

    private void launchGame(Game game) {
        int status = power == null
            ? -1
            : power.getCurrentThermalStatus();

        if (
            status >=
            PowerManager.THERMAL_STATUS_SEVERE
        ) {
            new AlertDialog.Builder(this)
                .setTitle("Сильный нагрев")
                .setMessage(
                    "Android сообщает о сильном " +
                    "нагреве устройства. Рекомендуется " +
                    "дать телефону остыть перед игрой."
                )
                .setPositiveButton(
                    "Понятно",
                    null
                )
                .show();

            return;
        }

        try {
            Intent launch = getPackageManager()
                .getLaunchIntentForPackage(
                    game.packageName
                );

            if (launch == null) {
                toast(
                    "Не удалось найти экран запуска."
                );

                scanApplications();

                return;
            }

            launch.addFlags(
                Intent.FLAG_ACTIVITY_NEW_TASK
                | Intent.FLAG_ACTIVITY_RESET_TASK_IF_NEEDED
            );

            startActivity(launch);

        } catch (
            ActivityNotFoundException |
            SecurityException error
        ) {
            toast(
                "Android не разрешил запуск приложения."
            );

            scanApplications();
        }
    }

    private void createMiniMonitor(
        FrameLayout root
    ) {
        mini = vertical();

        mini.setGravity(Gravity.CENTER);

        mini.setPadding(
            dp(5),
            dp(5),
            dp(5),
            dp(5)
        );

        mini.setBackground(
            gradient(
                0xFF103262,
                BG,
                0
            )
        );

        miniTemp = text(
            "—",
            22,
            WHITE,
            true
        );

        miniStatus = text(
            "—",
            11,
            GREEN,
            true
        );

        miniStatus.setGravity(Gravity.CENTER);

        mini.addView(miniTemp);

        gap(mini, 5);

        mini.addView(miniStatus);

        mini.setVisibility(View.GONE);

        root.addView(
            mini,
            new FrameLayout.LayoutParams(
                -1,
                -1
            )
        );
    }

    private void openMini() {
        if (
            !getPackageManager().hasSystemFeature(
                PackageManager.FEATURE_PICTURE_IN_PICTURE
            )
        ) {
            toast(
                "Мини-окно не поддерживается."
            );

            return;
        }

        try {
            PictureInPictureParams params =
                new PictureInPictureParams.Builder()
                    .setAspectRatio(
                        new Rational(16, 9)
                    )
                    .build();

            if (!enterPictureInPictureMode(params)) {
                toast(
                    "Разреши режим " +
                    "«Картинка в картинке»."
                );
            }

        } catch (
            IllegalStateException |
            IllegalArgumentException |
            SecurityException error
        ) {
            toast(
                "Не удалось открыть мини-монитор."
            );
        }
    }

    private void showMini(boolean enabled) {
        dashboard.setVisibility(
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

    private void updateStats() {
        updateBattery();
        updateMemory();
        updateThermalStatus();
        updateDisplay();
    }

    private void updateBattery() {
        Intent data = registerReceiver(
            null,
            new IntentFilter(
                Intent.ACTION_BATTERY_CHANGED
            )
        );

        if (data == null) {
            temperature.setText("—");
            miniTemp.setText("—");
            battery.setText("—");

            return;
        }

        int raw = data.getIntExtra(
            BatteryManager.EXTRA_TEMPERATURE,
            Integer.MIN_VALUE
        );

        if (raw >= -400 && raw <= 900) {
            float degrees = raw / 10f;

            String label = String.format(
                Locale.getDefault(),
                "%.1f°C",
                degrees
            );

            temperature.setText(label);
            miniTemp.setText(label);

            graph.add(degrees);

        } else {
            temperature.setText("—");
            miniTemp.setText("—");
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
            int value = Math.round(
                level * 100f / scale
            );

            battery.setText(value + "%");

            battery.setTextColor(
                value <= 15 ? RED : GREEN
            );

        } else {
            battery.setText("—");
        }
    }

    private void updateMemory() {
        if (memory == null) {
            ram.setText("—");

            return;
        }

        ActivityManager.MemoryInfo info =
            new ActivityManager.MemoryInfo();

        memory.getMemoryInfo(info);

        if (
            info.availMem < 0 ||
            info.totalMem <= 0 ||
            info.availMem > info.totalMem
        ) {
            ram.setText("—");

            return;
        }

        double free =
            info.availMem / 1073741824.0;

        ram.setText(
            String.format(
                Locale.getDefault(),
                "%.1f ГиБ",
                free
            )
        );

        ram.setTextColor(
            info.lowMemory ? ORANGE : CYAN
        );
    }

    private void updateThermalStatus() {
        if (power == null) {
            setThermal(
                "Нет данных",
                MUTED
            );

            return;
        }

        powerMode.setText(
            power.isPowerSaveMode()
                ? "Включено"
                : "Выключено"
        );

        int status =
            power.getCurrentThermalStatus();

        switch (status) {

            case PowerManager.THERMAL_STATUS_NONE:
                setThermal(
                    "Нагрев в норме",
                    GREEN
                );
                break;

            case PowerManager.THERMAL_STATUS_LIGHT:
                setThermal(
                    "Лёгкий нагрев",
                    CYAN
                );
                break;

            case PowerManager.THERMAL_STATUS_MODERATE:
                setThermal(
                    "Умеренный нагрев",
                    ORANGE
                );
                break;

            case PowerManager.THERMAL_STATUS_SEVERE:
                setThermal(
                    "Сильный нагрев",
                    RED
                );
                break;

            case PowerManager.THERMAL_STATUS_CRITICAL:
                setThermal(
                    "Критический нагрев",
                    RED
                );
                break;

            case PowerManager.THERMAL_STATUS_EMERGENCY:
                setThermal(
                    "Перегрев!",
                    RED
                );
                break;

            case PowerManager.THERMAL_STATUS_SHUTDOWN:
                setThermal(
                    "Угроза выключения",
                    RED
                );
                break;

            default:
                setThermal(
                    "Нет данных",
                    MUTED
                );
        }

        boolean hot =
            status >=
            PowerManager.THERMAL_STATUS_SEVERE;

        warning.setVisibility(
            hot ? View.VISIBLE : View.GONE
        );

        if (hot && !warned) {
            toast(
                "FrostBoost: сильный нагрев устройства."
            );
        }

        warned = hot;
    }

    private void setThermal(
        String message,
        int color
    ) {
        thermal.setText("●  " + message);
        thermal.setTextColor(color);

        miniStatus.setText(message);
        miniStatus.setTextColor(color);
    }

    @SuppressWarnings("deprecation")
    private void updateDisplay() {
        android.view.Display display =
            getWindowManager().getDefaultDisplay();

        if (display == null) {
            refresh.setText("—");

            return;
        }

        float hz = display.getRefreshRate();

        if (
            Float.isFinite(hz) &&
            hz > 0 &&
            hz < 1000
        ) {
            refresh.setText(
                Math.round(hz) + " Гц"
            );
        } else {
            refresh.setText("—");
        }
    }

    private void openSettings(String action) {
        try {
            startActivity(
                new Intent(action)
            );

        } catch (
            ActivityNotFoundException |
            SecurityException error
        ) {
            try {
                startActivity(
                    new Intent(
                        Settings.ACTION_SETTINGS
                    )
                );

            } catch (
                ActivityNotFoundException |
                SecurityException fallback
            ) {
                toast(
                    "Настройки недоступны."
                );
            }
        }
    }

    private void toast(String message) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_SHORT
        ).show();
    }

    private static final class TemperatureGraph
        extends View {

        private static final int MAX_POINTS = 60;

        private final ArrayDeque<Float> samples =
            new ArrayDeque<>();

        private final Paint line =
            new Paint(Paint.ANTI_ALIAS_FLAG);

        private final Paint fill =
            new Paint(Paint.ANTI_ALIAS_FLAG);

        private final Paint grid =
            new Paint(Paint.ANTI_ALIAS_FLAG);

        private final Path path = new Path();
        private final Path area = new Path();

        private final float density;

        TemperatureGraph(Context context) {
            super(context);

            density = getResources()
                .getDisplayMetrics().density;

            line.setColor(CYAN);

            line.setStyle(Paint.Style.STROKE);

            line.setStrokeWidth(2.3f * density);

            line.setStrokeCap(Paint.Cap.ROUND);

            line.setStrokeJoin(Paint.Join.ROUND);

            fill.setColor(0x2560DAFF);

            fill.setStyle(Paint.Style.FILL);

            grid.setColor(0x303A78AB);

            grid.setStrokeWidth(density);

            setContentDescription(
                "График температуры батареи"
            );
        }

        void add(float value) {
            if (!Float.isFinite(value)) {
                return;
            }

            if (samples.size() >= MAX_POINTS) {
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

            if (
                width <= 0 ||
                height <= 0
            ) {
                return;
            }

            for (int i = 1; i <= 3; i++) {
                float y = height * i / 4f;

                canvas.drawLine(
                    0,
                    y,
                    width,
                    y,
                    grid
                );
            }

            if (samples.size() < 2) {
                return;
            }

            float min = Float.MAX_VALUE;

            float max = -Float.MAX_VALUE;

            for (float value : samples) {
                min = Math.min(min, value);
                max = Math.max(max, value);
            }

            float range = Math.max(
                max - min,
                5f
            );

            float center = (min + max) / 2f;

            float bottom = center - range / 2f;

            float padding = 4f * density;

            float usableHeight =
                Math.max(
                    1f,
                    height - padding * 2f
                );

            float step =
                width / (samples.size() - 1f);

            path.reset();

            int index = 0;

            for (float value : samples) {
                float x = index * step;

                float normalized =
                    (value - bottom) / range;

                float y =
                    height - padding -
                    normalized * usableHeight;

                if (index == 0) {
                    path.moveTo(x, y);
                } else {
                    path.lineTo(x, y);
                }

                index++;
            }

            area.set(path);

            area.lineTo(width, height);

            area.lineTo(0, height);

            area.close();

            canvas.drawPath(area, fill);

            canvas.drawPath(path, line);
        }
    }
}