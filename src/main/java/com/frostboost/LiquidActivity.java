package com.frostboost;

import android.app.Activity;
import android.app.AlertDialog;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.ServiceConnection;
import android.content.SharedPreferences;

import android.content.pm.ApplicationInfo;
import android.content.pm.PackageManager;
import android.content.pm.ResolveInfo;

import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.ColorMatrix;
import android.graphics.ColorMatrixColorFilter;
import android.graphics.Paint;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.graphics.Typeface;

import android.graphics.drawable.GradientDrawable;

import android.media.AudioAttributes;
import android.media.AudioFormat;
import android.media.AudioTrack;

import android.os.BatteryManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.PowerManager;

import android.provider.Settings;

import android.util.TypedValue;

import android.view.Gravity;
import android.view.View;

import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.SeekBar;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

import rikka.shizuku.Shizuku;

public final class LiquidActivity extends Activity {

    private static final int BG = 0xFF030609;

    private static final int WHITE = 0xFFE4F5FF;

    private static final int BLUE = 0xFF7DD9FF;

    private static final int MUTED = 0xFF91A2B2;

    private static final int GREEN = 0xFF52E8B0;

    private static final int RED = 0xFFFF647C;

    private static final int ORANGE = 0xFFFFBC68;

    private static final int REQUEST = 401;

    private static final String STANDOFF =
        "com.axlebolt.standoff2";

    private final Handler handler =
        new Handler(Looper.getMainLooper());

    private final ExecutorService worker =
        Executors.newSingleThreadExecutor();

    private final ExecutorService audioWorker =
        Executors.newSingleThreadExecutor();

    private final AtomicBoolean playing =
        new AtomicBoolean(false);

    private final AtomicBoolean busy =
        new AtomicBoolean(false);

    private volatile IFrostEngine engine;

    private SharedPreferences prefs;

    private Shizuku.UserServiceArgs serviceArgs;

    private boolean binding;

    private boolean bound;

    private boolean visible;

    private LinearLayout content;

    private ScrollView scroll;

    private TextView connection;

    private TextView temperature;

    private TextView status;

    private TextView selectedGame;

    private TextView[] navigation;

    private ImageView colorPreview;

    private String gamePackage;

    private String gameName;

    private int currentPage;

    private int saturation;

    private int contrast;

    private int smooth;

    private final ServiceConnection serviceConnection =
        new ServiceConnection() {

            @Override
            public void onServiceConnected(
                ComponentName name,
                IBinder binder
            ) {
                if (isDestroyed()) {
                    return;
                }

                binding = false;

                engine = IFrostEngine.Stub.asInterface(
                    binder
                );

                bound = engine != null;

                updateConnection();
            }

            @Override
            public void onServiceDisconnected(
                ComponentName name
            ) {
                binding = false;

                bound = false;

                engine = null;

                updateConnection();
            }
        };

    private final Shizuku.OnRequestPermissionResultListener
        permissionListener =
            (requestCode, result) -> {
                if (requestCode != REQUEST) {
                    return;
                }

                runOnUiThread(() -> {
                    if (isDestroyed()) {
                        return;
                    }

                    if (
                        result ==
                        PackageManager.PERMISSION_GRANTED
                    ) {
                        connect();
                    } else {
                        toast("Доступ не предоставлен");
                    }
                });
            };

    private final Runnable monitor = new Runnable() {
        @Override
        public void run() {
            if (!visible) {
                return;
            }

            updateTemperature();

            updateConnection();

            handler.postDelayed(this, 2000);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        prefs = getSharedPreferences(
            "frost_liquid",
            MODE_PRIVATE
        );

        gamePackage = prefs.getString(
            "game_package",
            STANDOFF
        );

        gameName = prefs.getString(
            "game_name",
            "Standoff 2"
        );

        saturation = Math.max(
            50,
            Math.min(
                180,
                prefs.getInt("saturation", 120)
            )
        );

        contrast = Math.max(
            75,
            Math.min(
                140,
                prefs.getInt("contrast", 105)
            )
        );

        smooth = Math.max(
            0,
            Math.min(
                100,
                prefs.getInt("smooth", 50)
            )
        );

        getWindow().setStatusBarColor(BG);

        getWindow().setNavigationBarColor(BG);

        serviceArgs = new Shizuku.UserServiceArgs(
            new ComponentName(
                this,
                FrostEngineService.class
            )
        )
            .processNameSuffix("frost_engine")
            .daemon(false)
            .version(4);

        Shizuku.addRequestPermissionResultListener(
            permissionListener
        );

        createInterface();

        showPage(
            state == null
                ? 0
                : Math.max(
                    0,
                    Math.min(
                        3,
                        state.getInt("page", 0)
                    )
                )
        );
    }

    @Override
    protected void onStart() {
        super.onStart();

        visible = true;

        handler.removeCallbacks(monitor);

        handler.post(monitor);

        try {
            if (
                Shizuku.pingBinder() &&
                !Shizuku.isPreV11() &&
                Shizuku.checkSelfPermission() ==
                    PackageManager.PERMISSION_GRANTED
            ) {
                connect();
            }
        } catch (RuntimeException ignored) {
            updateConnection();
        }
    }

    @Override
    protected void onStop() {
        visible = false;

        playing.set(false);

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
        playing.set(false);

        Shizuku.removeRequestPermissionResultListener(
            permissionListener
        );

        if (bound || binding) {
            try {
                Shizuku.unbindUserService(
                    serviceArgs,
                    serviceConnection,
                    false
                );
            } catch (RuntimeException ignored) {
            }
        }

        engine = null;

        worker.shutdown();

        audioWorker.shutdownNow();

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

        layout.setOrientation(
            LinearLayout.VERTICAL
        );

        return layout;
    }

    private LinearLayout row() {
        LinearLayout layout = new LinearLayout(this);

        layout.setOrientation(
            LinearLayout.HORIZONTAL
        );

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

    private void gap(
        LinearLayout parent,
        int value
    ) {
        parent.addView(
            new View(this),
            size(1, dp(value))
        );
    }

    private void space(
        LinearLayout parent,
        int value
    ) {
        parent.addView(
            new View(this),
            size(dp(value), 1)
        );
    }

    private TextView label(
        String title,
        int fontSize,
        int color,
        boolean bold
    ) {
        TextView view = new TextView(this);

        view.setText(title);

        view.setTextColor(color);

        view.setTextSize(
            TypedValue.COMPLEX_UNIT_SP,
            fontSize
        );

        view.setTypeface(
            Typeface.create(
                "sans-serif",
                bold
                    ? Typeface.BOLD
                    : Typeface.NORMAL
            )
        );

        view.setIncludeFontPadding(false);

        return view;
    }

    private GradientDrawable glass(
        int radius,
        boolean highlighted
    ) {
        int[] colors = highlighted
            ? new int[]{
                0xF01B4764,
                0xEF102E49,
                0xF007101B
            }
            : new int[]{
                0xF015202C,
                0xE80B1119,
                0xF0060B11
            };

        GradientDrawable drawable =
            new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                colors
            );

        drawable.setCornerRadius(dp(radius));

        drawable.setStroke(
            dp(1),
            highlighted
                ? 0x705598BD
                : 0x553C5266
        );

        return drawable;
    }

    private LinearLayout panel(boolean highlighted) {
        LinearLayout view = column();

        view.setBackground(
            glass(32, highlighted)
        );

        view.setPadding(
            dp(19),
            dp(20),
            dp(19),
            dp(20)
        );

        return view;
    }

    private TextView button(
        String title,
        Runnable action
    ) {
        TextView view = label(
            title,
            16,
            0xFF082136,
            true
        );

        view.setGravity(Gravity.CENTER);

        view.setPadding(
            dp(17),
            dp(16),
            dp(17),
            dp(16)
        );

        GradientDrawable background =
            new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{
                    0xFF9BE7FF,
                    0xFF79D8FF,
                    0xFF65C5F5
                }
            );

        background.setCornerRadius(dp(45));

        view.setBackground(background);

        view.setOnClickListener(v -> {
            press(v);
            action.run();
        });

        return view;
    }

    private TextView option(
        String title,
        Runnable action
    ) {
        TextView view = button(title, action);

        view.setTextColor(WHITE);

        view.setBackground(glass(30, false));

        return view;
    }

    private void press(View view) {
        view.animate().cancel();

        view.animate()
            .scaleX(0.96f)
            .scaleY(0.96f)
            .setDuration(75)
            .withEndAction(() ->
                view.animate()
                    .scaleX(1f)
                    .scaleY(1f)
                    .setDuration(160)
                    .start()
            )
            .start();
    }

    private void createInterface() {
        LinearLayout root = column();

        root.setBackground(
            new GradientDrawable(
                GradientDrawable.Orientation.TOP_BOTTOM,
                new int[]{
                    0xFF08121C,
                    BG,
                    0xFF04090E
                }
            )
        );

        scroll = new ScrollView(this);

        scroll.setVerticalScrollBarEnabled(false);

        scroll.setOverScrollMode(
            View.OVER_SCROLL_NEVER
        );

        content = column();

        content.setPadding(
            dp(19),
            dp(20),
            dp(19),
            dp(24)
        );

        scroll.addView(
            content,
            new ScrollView.LayoutParams(-1, -2)
        );

        root.addView(
            scroll,
            new LinearLayout.LayoutParams(
                -1,
                0,
                1f
            )
        );

        LinearLayout bar = row();

        bar.setPadding(
            dp(6),
            dp(6),
            dp(6),
            dp(6)
        );

        bar.setBackground(glass(40, false));

        String[] names = {
            "⌂\nHome",
            "◇\nEngine",
            "◉\nColor",
            "♫\nAudio"
        };

        navigation = new TextView[names.length];

        for (int i = 0; i < names.length; i++) {
            final int index = i;

            TextView tab = label(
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

            navigation[i] = tab;

            bar.addView(tab, weight());
        }

        LinearLayout.LayoutParams layout = full();

        layout.setMargins(
            dp(24),
            dp(5),
            dp(24),
            dp(12)
        );

        root.addView(bar, layout);

        setContentView(root);
    }

    private void showPage(int index) {
        currentPage = index;

        playing.set(false);

        content.removeAllViews();

        connection = null;

        temperature = null;

        selectedGame = null;

        colorPreview = null;

        status = null;

        for (int i = 0; i < navigation.length; i++) {
            boolean selected = i == index;

            navigation[i].setTextColor(
                selected ? BLUE : MUTED
            );

            navigation[i].setBackground(
                selected ? glass(32, true) : null
            );
        }

        switch (index) {
            case 0:
                home();
                break;

            case 1:
                performance();
                break;

            case 2:
                colors();
                break;

            case 3:
                audio();
                break;
        }

        scroll.scrollTo(0, 0);

        content.animate().cancel();

        content.setAlpha(0.3f);

        content.setTranslationY(dp(12));

        content.animate()
            .alpha(1f)
            .translationY(0f)
            .setDuration(240)
            .start();

        updateTemperature();

        updateConnection();
    }

    private void header(
        String title,
        String subtitle
    ) {
        content.addView(
            label(title, 33, WHITE, true)
        );

        gap(content, 8);

        TextView sub = label(
            subtitle,
            11,
            BLUE,
            true
        );

        sub.setLetterSpacing(0.17f);

        content.addView(sub);

        gap(content, 25);
    }

    private void home() {
        LinearLayout top = row();

        top.addView(
            label("Home", 34, WHITE, true),
            weight()
        );

        TextView device = label(
            "DEVICE\n" + Build.MODEL,
            12,
            MUTED,
            true
        );

        device.setGravity(Gravity.END);

        top.addView(device);

        content.addView(top, full());

        gap(content, 22);

        LinearLayout branding = row();

        branding.addView(
            new FrostLogo(this),
            size(dp(110), dp(110))
        );

        space(branding, 13);

        LinearLayout titles = column();

        TextView small = label(
            "GAME OPTIMIZER",
            11,
            BLUE,
            false
        );

        small.setLetterSpacing(0.13f);

        titles.addView(small);

        gap(titles, 6);

        TextView name = label(
            "FROST",
            34,
            WHITE,
            true
        );

        name.setLetterSpacing(0.12f);

        titles.addView(name);

        gap(titles, 7);

        titles.addView(
            label("v4.0.0", 14, MUTED, false)
        );

        branding.addView(titles, weight());

        content.addView(branding, full());

        gap(content, 22);

        LinearLayout gameSpace = panel(true);

        LinearLayout upper = row();

        TextView icon = label(
            "◇",
            31,
            WHITE,
            true
        );

        icon.setGravity(Gravity.CENTER);

        icon.setBackground(glass(19, true));

        upper.addView(
            icon,
            size(dp(56), dp(56))
        );

        space(upper, 14);

        LinearLayout title = column();

        title.addView(
            label("Enter", 13, MUTED, false)
        );

        gap(title, 6);

        title.addView(
            label("Game Space", 20, WHITE, true)
        );

        upper.addView(title, weight());

        TextView arrow = button(
            "→",
            this::openLauncher
        );

        arrow.setPadding(0, 0, 0, 0);

        upper.addView(
            arrow,
            size(dp(47), dp(47))
        );

        gameSpace.addView(upper, full());

        gap(gameSpace, 20);

        View divider = new View(this);

        divider.setBackgroundColor(0x354F7899);

        gameSpace.addView(
            divider,
            size(-1, dp(1))
        );

        gap(gameSpace, 16);

        temperature = label(
            "Температура батареи: —",
            15,
            BLUE,
            true
        );

        gameSpace.addView(temperature);

        gap(gameSpace, 10);

        connection = label(
            "Shizuku • Проверка",
            13,
            MUTED,
            false
        );

        gameSpace.addView(connection);

        content.addView(gameSpace, full());

        gap(content, 15);

        content.addView(
            button(
                "⚡  ОПТИМИЗИРОВАТЬ",
                () -> requestMode(2)
            ),
            full()
        );

        gap(content, 23);

        LinearLayout gamesHeader = row();

        gamesHeader.addView(
            label("Game Library", 22, WHITE, true),
            weight()
        );

        TextView select = option(
            "Add ＋",
            this::chooseGame
        );

        select.setPadding(
            dp(16),
            dp(11),
            dp(16),
            dp(11)
        );

        gamesHeader.addView(select);

        content.addView(gamesHeader, full());

        gap(content, 14);

        LinearLayout gameCard = panel(false);

        TextView tag = label(
            "SELECTED GAME",
            11,
            BLUE,
            false
        );

        tag.setLetterSpacing(0.15f);

        gameCard.addView(tag);

        gap(gameCard, 14);

        LinearLayout gameRow = row();

        selectedGame = label(
            gameName,
            23,
            WHITE,
            true
        );

        gameRow.addView(selectedGame, weight());

        ImageView gameIcon = new ImageView(this);

        try {
            gameIcon.setImageDrawable(
                getPackageManager()
                    .getApplicationIcon(gamePackage)
            );

        } catch (
            PackageManager.NameNotFoundException |
            SecurityException error
        ) {
            gameIcon.setImageResource(
                android.R.drawable.sym_def_app_icon
            );
        }

        gameIcon.setRotation(8f);

        gameRow.addView(
            gameIcon,
            size(dp(72), dp(72))
        );

        gameCard.addView(gameRow, full());

        gap(gameCard, 15);

        gameCard.addView(
            button("▷   Play", this::launchGame),
            size(dp(125), dp(49))
        );

        content.addView(gameCard, full());
    }

    private void performance() {
        header(
            "Frost Engine",
            "PERFORMANCE & SMOOTHNESS"
        );

        LinearLayout panel = panel(true);

        panel.addView(
            label("Shizuku", 22, WHITE, true)
        );

        gap(panel, 8);

        connection = label(
            "Проверка соединения",
            14,
            MUTED,
            true
        );

        panel.addView(connection);

        gap(panel, 16);

        panel.addView(
            button(
                "Подключить Shizuku",
                this::connect
            ),
            full()
        );

        content.addView(panel, full());

        gap(content, 19);

        LinearLayout modes = panel(false);

        modes.addView(
            label("Game Mode", 21, WHITE, true)
        );

        gap(modes, 10);

        modes.addView(
            label(gameName, 14, BLUE, true)
        );

        gap(modes, 15);

        modes.addView(
            button(
                "⚡ Performance",
                () -> requestMode(2)
            ),
            full()
        );

        gap(modes, 10);

        modes.addView(
            option(
                "Balanced / Standard",
                () -> requestMode(1)
            ),
            full()
        );

        gap(modes, 10);

        modes.addView(
            option(
                "Battery Mode",
                () -> requestMode(3)
            ),
            full()
        );

        gap(modes, 13);

        modes.addView(
            label(
                "Режим применяется системой Android, " +
                "если он поддерживается игрой и прошивкой.",
                13,
                MUTED,
                false
            )
        );

        content.addView(modes, full());

        gap(content, 18);

        LinearLayout smoothPanel = panel(true);

        smoothPanel.addView(
            label("Smooth Engine", 22, WHITE, true)
        );

        gap(smoothPanel, 12);

        slider(
            smoothPanel,
            "Скорость интерфейса",
            0,
            100,
            smooth,
            "%",
            value -> {
                smooth = value;

                prefs.edit()
                    .putInt("smooth", value)
                    .apply();
            }
        );

        gap(smoothPanel, 6);

        smoothPanel.addView(
            label(
                "Регулирует длительность системных " +
                "анимаций от 1.0× до 0.25×. " +
                "Не изменяет герцовку экрана.",
                13,
                MUTED,
                false
            )
        );

        gap(smoothPanel, 15);

        smoothPanel.addView(
            button(
                "Применить Smooth",
                this::applySmooth
            ),
            full()
        );

        gap(smoothPanel, 10);

        smoothPanel.addView(
            option(
                "Восстановить анимации",
                this::restoreSmooth
            ),
            full()
        );

        content.addView(smoothPanel, full());

        gap(content, 16);

        content.addView(
            option(
                "◎  Touch Lab",
                () -> startActivity(
                    new Intent(
                        this,
                        TouchTestActivity.class
                    )
                )
            ),
            full()
        );

        gap(content, 12);

        content.addView(
            option(
                "Game Space и Potato",
                this::openLauncher
            ),
            full()
        );

        gap(content, 16);

        status = label(
            "Готово к проверке",
            14,
            MUTED,
            false
        );

        content.addView(status, full());
    }

    private interface SliderAction {
        void change(int value);
    }

    private void slider(
        LinearLayout parent,
        String title,
        int minimum,
        int maximum,
        int initial,
        String suffix,
        SliderAction action
    ) {
        TextView valueLabel = label(
            title + "  •  " + initial + suffix,
            15,
            WHITE,
            true
        );

        parent.addView(valueLabel);

        gap(parent, 8);

        SeekBar bar = new SeekBar(this);

        bar.setMax(maximum - minimum);

        bar.setProgress(initial - minimum);

        bar.setProgressTintList(
            android.content.res.ColorStateList
                .valueOf(BLUE)
        );

        bar.setThumbTintList(
            android.content.res.ColorStateList
                .valueOf(BLUE)
        );

        bar.setProgressBackgroundTintList(
            android.content.res.ColorStateList
                .valueOf(0xFF293F50)
        );

        bar.setOnSeekBarChangeListener(
            new SeekBar.OnSeekBarChangeListener() {
                @Override
                public void onProgressChanged(
                    SeekBar seekBar,
                    int progress,
                    boolean fromUser
                ) {
                    int value = minimum + progress;

                    valueLabel.setText(
                        title + "  •  " + value + suffix
                    );

                    action.change(value);
                }

                @Override
                public void onStartTrackingTouch(
                    SeekBar seekBar
                ) {
                }

                @Override
                public void onStopTrackingTouch(
                    SeekBar seekBar
                ) {
                }
            }
        );

        parent.addView(
            bar,
            size(-1, dp(46))
        );
    }

    private void colors() {
        header(
            "AMOLED Color",
            "DISPLAY ENGINE"
        );

        LinearLayout panel = panel(true);

        panel.addView(
            label(
                "Предпросмотр цвета",
                20,
                WHITE,
                true
            )
        );

        gap(panel, 17);

        colorPreview = new ImageView(this);

        GradientDrawable demo =
            new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{
                    0xFFEA627B,
                    0xFFFFB245,
                    0xFF60CFA8,
                    0xFF37A2F4,
                    0xFF8558E8
                }
            );

        demo.setCornerRadius(dp(25));

        colorPreview.setImageDrawable(demo);

        colorPreview.setScaleType(
            ImageView.ScaleType.FIT_XY
        );

        panel.addView(
            colorPreview,
            size(-1, dp(155))
        );

        gap(panel, 24);

        slider(
            panel,
            "Насыщенность",
            50,
            180,
            saturation,
            "%",
            value -> {
                saturation = value;

                prefs.edit()
                    .putInt("saturation", value)
                    .apply();

                updatePreview();
            }
        );

        gap(panel, 16);

        slider(
            panel,
            "Контраст",
            75,
            140,
            contrast,
            "%",
            value -> {
                contrast = value;

                prefs.edit()
                    .putInt("contrast", value)
                    .apply();

                updatePreview();
            }
        );

        gap(panel, 12);

        panel.addView(
            label(
                "Ползунки изменяют только изображение " +
                "предпросмотра. Для всей системы " +
                "используй режим экрана Samsung.",
                13,
                MUTED,
                false
            )
        );

        content.addView(panel, full());

        gap(content, 16);

        content.addView(
            button(
                "Настройки экрана Samsung",
                () -> openSettings(
                    Settings.ACTION_DISPLAY_SETTINGS
                )
            ),
            full()
        );

        gap(content, 11);

        content.addView(
            option(
                "Original",
                () -> preset(100, 100)
            ),
            full()
        );

        gap(content, 11);

        content.addView(
            option(
                "AMOLED Vivid",
                () -> preset(120, 105)
            ),
            full()
        );

        gap(content, 11);

        content.addView(
            option(
                "Ultra Color",
                () -> preset(145, 110)
            ),
            full()
        );

        updatePreview();
    }

    private void preset(int sat, int con) {
        saturation = sat;

        contrast = con;

        prefs.edit()
            .putInt("saturation", sat)
            .putInt("contrast", con)
            .apply();

        showPage(2);
    }

    private void updatePreview() {
        if (colorPreview == null) {
            return;
        }

        ColorMatrix matrix = new ColorMatrix();

        matrix.setSaturation(saturation / 100f);

        float c = contrast / 100f;

        float offset = 128f * (1f - c);

        ColorMatrix contrastMatrix =
            new ColorMatrix(
                new float[]{
                    c, 0, 0, 0, offset,
                    0, c, 0, 0, offset,
                    0, 0, c, 0, offset,
                    0, 0, 0, 1, 0
                }
            );

        matrix.postConcat(contrastMatrix);

        colorPreview.setColorFilter(
            new ColorMatrixColorFilter(matrix)
        );
    }

    private void audio() {
        header(
            "Spatial Audio",
            "HEADPHONE EXPERIENCE"
        );

        LinearLayout panel = panel(true);

        TextView icon = label(
            "♫",
            64,
            BLUE,
            false
        );

        icon.setGravity(Gravity.CENTER);

        panel.addView(icon, full());

        gap(panel, 18);

        TextView title = label(
            "Stereo Motion",
            23,
            WHITE,
            true
        );

        title.setGravity(Gravity.CENTER);

        panel.addView(title, full());

        gap(panel, 13);

        panel.addView(
            label(
                "Надень наушники. Тестовый звук " +
                "будет плавно перемещаться между " +
                "левым и правым каналами.",
                14,
                MUTED,
                false
            )
        );

        gap(panel, 21);

        panel.addView(
            button(
                "▷  Запустить тест",
                this::playAudioTest
            ),
            full()
        );

        gap(panel, 11);

        panel.addView(
            option(
                "Остановить",
                () -> playing.set(false)
            ),
            full()
        );

        content.addView(panel, full());

        gap(content, 18);

        LinearLayout dolby = panel(false);

        dolby.addView(
            label(
                "Dolby Atmos",
                22,
                WHITE,
                true
            )
        );

        gap(dolby, 10);

        dolby.addView(
            label(
                "Объёмный звук в играх настраивается " +
                "через системные эффекты Samsung.",
                14,
                MUTED,
                false
            )
        );

        gap(dolby, 18);

        dolby.addView(
            button(
                "Настройки звука",
                () -> openSettings(
                    Settings.ACTION_SOUND_SETTINGS
                )
            ),
            full()
        );

        content.addView(dolby, full());
    }

    private void playAudioTest() {
        if (!playing.compareAndSet(false, true)) {
            toast("Тест уже воспроизводится");

            return;
        }

        audioWorker.execute(() -> {
            AudioTrack track = null;

            try {
                int rate = 48000;

                int minimum = AudioTrack.getMinBufferSize(
                    rate,
                    AudioFormat.CHANNEL_OUT_STEREO,
                    AudioFormat.ENCODING_PCM_16BIT
                );

                if (minimum <= 0) {
                    throw new IllegalStateException();
                }

                AudioFormat format =
                    new AudioFormat.Builder()
                        .setSampleRate(rate)
                        .setEncoding(
                            AudioFormat.ENCODING_PCM_16BIT
                        )
                        .setChannelMask(
                            AudioFormat.CHANNEL_OUT_STEREO
                        )
                        .build();

                AudioAttributes attributes =
                    new AudioAttributes.Builder()
                        .setUsage(
                            AudioAttributes.USAGE_MEDIA
                        )
                        .setContentType(
                            AudioAttributes.CONTENT_TYPE_MUSIC
                        )
                        .build();

                track = new AudioTrack.Builder()
                    .setAudioAttributes(attributes)
                    .setAudioFormat(format)
                    .setBufferSizeInBytes(
                        Math.max(minimum, 8192)
                    )
                    .setTransferMode(AudioTrack.MODE_STREAM)
                    .build();

                if (
                    track.getState() !=
                    AudioTrack.STATE_INITIALIZED
                ) {
                    throw new IllegalStateException();
                }

                track.play();

                short[] buffer = new short[1024];

                int frames = rate * 8;

                int frame = 0;

                while (
                    playing.get() &&
                    frame < frames &&
                    !Thread.currentThread().isInterrupted()
                ) {
                    int count = Math.min(
                        buffer.length / 2,
                        frames - frame
                    );

                    for (int i = 0; i < count; i++) {
                        double t =
                            (frame + i) / (double) rate;

                        double position =
                            Math.sin(
                                2.0 * Math.PI * t / 4.0
                            );

                        double left = Math.sqrt(
                            (1.0 - position) / 2.0
                        );

                        double right = Math.sqrt(
                            (1.0 + position) / 2.0
                        );

                        double fade = Math.min(
                            1.0,
                            Math.min(
                                t / 0.1,
                                (8.0 - t) / 0.1
                            )
                        );

                        double signal =
                            Math.sin(
                                2.0 * Math.PI * 440.0 * t
                            ) * 2800.0 * fade;

                        buffer[i * 2] =
                            (short) (signal * left);

                        buffer[i * 2 + 1] =
                            (short) (signal * right);
                    }

                    int offset = 0;

                    while (
                        offset < count * 2 &&
                        playing.get()
                    ) {
                        int written = track.write(
                            buffer,
                            offset,
                            count * 2 - offset
                        );

                        if (written <= 0) {
                            throw new IllegalStateException();
                        }

                        offset += written;
                    }

                    frame += count;
                }

            } catch (RuntimeException error) {
                postMessage(
                    "Не удалось воспроизвести звуковой тест"
                );

            } finally {
                if (track != null) {
                    try {
                        track.stop();
                    } catch (RuntimeException ignored) {
                    }

                    track.release();
                }

                playing.set(false);
            }
        });
    }

    private void connect() {
        if (engine != null || binding) {
            return;
        }

        try {
            if (!Shizuku.pingBinder()) {
                Intent intent = getPackageManager()
                    .getLaunchIntentForPackage(
                        "moe.shizuku.privileged.api"
                    );

                if (intent != null) {
                    startActivity(intent);
                } else {
                    toast("Установи и запусти Shizuku");
                }

                return;
            }

            if (Shizuku.isPreV11()) {
                toast("Обнови Shizuku");

                return;
            }

            if (
                Shizuku.checkSelfPermission() !=
                PackageManager.PERMISSION_GRANTED
            ) {
                Shizuku.requestPermission(REQUEST);

                return;
            }

            binding = true;

            Shizuku.bindUserService(
                serviceArgs,
                serviceConnection
            );

            handler.postDelayed(() -> {
                if (
                    engine == null &&
                    binding &&
                    !isDestroyed()
                ) {
                    binding = false;

                    updateConnection();

                    toast("Сервис не ответил");
                }
            }, 10000);

        } catch (RuntimeException error) {
            binding = false;

            toast("Не удалось подключить Shizuku");
        }

        updateConnection();
    }

    private void updateConnection() {
        if (connection == null) {
            return;
        }

        if (engine != null && engine.asBinder().isBinderAlive()) {
            connection.setText("● Shizuku Engine Online");

            connection.setTextColor(GREEN);

        } else if (binding) {
            connection.setText("● Подключение…");

            connection.setTextColor(BLUE);

        } else {
            engine = null;

            connection.setText("● Shizuku не подключён");

            connection.setTextColor(ORANGE);
        }
    }

    private void updateTemperature() {
        if (temperature == null) {
            return;
        }

        Intent data = registerReceiver(
            null,
            new IntentFilter(
                Intent.ACTION_BATTERY_CHANGED
            )
        );

        if (data == null) {
            temperature.setText("Температура: —");

            return;
        }

        int raw = data.getIntExtra(
            BatteryManager.EXTRA_TEMPERATURE,
            Integer.MIN_VALUE
        );

        if (raw < -400 || raw > 900) {
            temperature.setText("Температура: —");

            return;
        }

        temperature.setText(
            String.format(
                Locale.getDefault(),
                "❄  Батарея  %.1f°C",
                raw / 10f
            )
        );

        PowerManager power = (PowerManager)
            getSystemService(POWER_SERVICE);

        boolean hot = power != null &&
            power.getCurrentThermalStatus() >=
                PowerManager.THERMAL_STATUS_SEVERE;

        temperature.setTextColor(hot ? RED : BLUE);
    }

    private boolean ready() {
        IFrostEngine service = engine;

        if (
            service == null ||
            !service.asBinder().isBinderAlive()
        ) {
            engine = null;

            connect();

            toast(
                "Подключи Shizuku и повтори действие"
            );

            return false;
        }

        return true;
    }

    private void requestMode(int mode) {
        if (!ready()) {
            return;
        }

        PowerManager power = (PowerManager)
            getSystemService(POWER_SERVICE);

        if (
            mode == 2 &&
            power != null &&
            power.getCurrentThermalStatus() >=
                PowerManager.THERMAL_STATUS_SEVERE
        ) {
            toast(
                "Сильный нагрев. " +
                "Сначала дай устройству остыть."
            );

            return;
        }

        String name = mode == 2
            ? "Performance"
            : mode == 3
                ? "Battery"
                : "Standard";

        String packageName = gamePackage;

        IFrostEngine service = engine;

        new AlertDialog.Builder(this)
            .setTitle(name)
            .setMessage(
                "Запросить режим " + name +
                " для " + gameName + "?\n\n" +
                "Выбор может сохраняться в Android. " +
                "Для возврата к стандартному режиму " +
                "выбери Standard в разделе Engine. " +
                "Предыдущий игровой режим неизвестен."
            )
            .setNegativeButton("Отмена", null)
            .setPositiveButton(
                "Применить",
                (d, w) -> {
                    if (!busy.compareAndSet(false, true)) {
                        toast("Дождись завершения операции");

                        return;
                    }

                    worker.execute(() -> {
                        try {
                            String result =
                                service.requestGameMode(
                                    packageName,
                                    mode
                                );

                            postMessage(result);

                        } catch (Exception error) {
                            postMessage(
                                "Соединение с Shizuku потеряно"
                            );

                        } finally {
                            busy.set(false);
                        }
                    });
                }
            )
            .show();
    }

    private void applySmooth() {
        if (!ready()) {
            return;
        }

        if (!busy.compareAndSet(false, true)) {
            toast("Дождись завершения операции");

            return;
        }

        IFrostEngine service = engine;

        float scale = 1f - smooth * 0.0075f;

        String value = String.format(
            Locale.ROOT,
            "%.3f",
            scale
        );

        worker.execute(() -> {
            try {
                String before = service.readAnimations();

                if (before.startsWith("ERROR:")) {
                    postMessage(before);

                    return;
                }

                if (!prefs.contains("animation_backup")) {
                    boolean saved = prefs.edit()
                        .putString(
                            "animation_backup",
                            before
                        )
                        .commit();

                    if (!saved) {
                        postMessage(
                            "Не удалось сохранить параметры"
                        );

                        return;
                    }
                }

                String result = service.applyAnimations(
                    value,
                    value,
                    value
                );

                if (result.startsWith("OK:")) {
                    prefs.edit()
                        .putString(
                            "animation_applied",
                            result.substring(3)
                        )
                        .commit();

                    postMessage(
                        "Smooth применён: " + value + "×"
                    );

                } else {
                    postMessage(result);
                }

            } catch (Exception error) {
                postMessage(
                    "Ошибка изменения анимаций"
                );

            } finally {
                busy.set(false);
            }
        });
    }

    private void restoreSmooth() {
        if (!ready()) {
            return;
        }

        String backup = prefs.getString(
            "animation_backup",
            null
        );

        if (backup == null) {
            toast("Нет сохранённых параметров");

            return;
        }

        String[] original = backup.split(",", -1);

        if (original.length != 3) {
            toast("Повреждена резервная копия");

            return;
        }

        if (!busy.compareAndSet(false, true)) {
            toast("Дождись завершения операции");

            return;
        }

        IFrostEngine service = engine;

        worker.execute(() -> {
            try {
                String applied = prefs.getString(
                    "animation_applied",
                    null
                );

                String current = service.readAnimations();

                if (current.startsWith("ERROR:")) {
                    postMessage(current);

                    return;
                }

                if (
                    applied != null &&
                    !sameScales(current, applied) &&
                    !sameScales(current, backup)
                ) {
                    postMessage(
                        "Анимации изменены вне FROST. " +
                        "Текущие значения не перезаписаны."
                    );

                    return;
                }

                String result = service.applyAnimations(
                    original[0],
                    original[1],
                    original[2]
                );

                if (result.startsWith("OK:")) {
                    boolean cleared = prefs.edit()
                        .remove("animation_backup")
                        .remove("animation_applied")
                        .commit();

                    postMessage(
                        cleared
                            ? "Исходные анимации восстановлены"
                            : "Анимации восстановлены, " +
                                "резервная копия сохранена"
                    );

                } else {
                    postMessage(result);
                }

            } catch (Exception error) {
                postMessage(
                    "Не удалось восстановить параметры"
                );

            } finally {
                busy.set(false);
            }
        });
    }

    private boolean sameScales(
        String first,
        String second
    ) {
        String[] a = first.split(",", -1);

        String[] b = second.split(",", -1);

        if (a.length != 3 || b.length != 3) {
            return false;
        }

        try {
            for (int i = 0; i < 3; i++) {
                float x = Float.parseFloat(a[i]);

                float y = Float.parseFloat(b[i]);

                if (
                    !Float.isFinite(x) ||
                    !Float.isFinite(y) ||
                    Math.abs(x - y) >= 0.001f
                ) {
                    return false;
                }
            }

            return true;

        } 
        catch (NumberFormatException error) {
            return false;
        }
    }

    private void postMessage(String message) {
        handler.post(() -> {
            if (isDestroyed() || isFinishing()) {
                return;
            }

            String display = message;

            if (message.startsWith("ERROR:")) {
                display = message.substring(6);

            } else if (message.startsWith("REQUEST:")) {
                display = message.substring(8);
            }

            if (status != null) {
                status.setText(display);

                status.setTextColor(
                    message.startsWith("ERROR:")
                        ? RED
                        : BLUE
                );
            }

            if (visible) {
                new AlertDialog.Builder(this)
                    .setTitle("FROST Engine")
                    .setMessage(display)
                    .setPositiveButton("OK", null)
                    .show();
            }
        });
    }

    @SuppressWarnings("deprecation")
    private void chooseGame() {
        PackageManager pm = getPackageManager();

        Intent intent = new Intent(Intent.ACTION_MAIN);

        intent.addCategory(Intent.CATEGORY_LAUNCHER);

        List<ResolveInfo> results;

        try {
            results = pm.queryIntentActivities(intent, 0);
        } catch (SecurityException error) {
            toast("Поиск приложений недоступен");
            return;
        }

        List<ResolveInfo> games = new ArrayList<>();

        Set<String> seen = new HashSet<>();

        for (ResolveInfo item : results) {
            if (
                item.activityInfo == null ||
                item.activityInfo.applicationInfo == null
            ) {
                continue;
            }

            String id = item.activityInfo.packageName;

            if (
                id == null ||
                id.equals(getPackageName()) ||
                !item.activityInfo.applicationInfo.enabled ||
                !seen.add(id)
            ) {
                continue;
            }

            games.add(item);
        }

        games.sort(
            (a, b) ->
                a.loadLabel(pm).toString()
                    .compareToIgnoreCase(
                        b.loadLabel(pm).toString()
                    )
        );

        if (games.isEmpty()) {
            toast("Приложения не найдены");
            return;
        }

        String[] names = new String[games.size()];

        for (int i = 0; i < games.size(); i++) {
            names[i] = games.get(i)
                .loadLabel(pm)
                .toString();
        }

        new AlertDialog.Builder(this)
            .setTitle("Выбери игру")
            .setItems(
                names,
                (dialog, index) -> {
                    ResolveInfo game = games.get(index);

                    gamePackage =
                        game.activityInfo.packageName;

                    gameName = names[index];

                    prefs.edit()
                        .putString(
                            "game_package",
                            gamePackage
                        )
                        .putString(
                            "game_name",
                            gameName
                        )
                        .apply();

                    showPage(0);
                }
            )
            .show();
    }

    private void launchGame() {
        try {
            Intent launch = getPackageManager()
                .getLaunchIntentForPackage(gamePackage);

            if (launch == null) {
                toast("Игра не найдена");
                return;
            }

            startActivity(launch);

        } catch (RuntimeException error) {
            toast("Не удалось открыть игру");
        }
    }

    private void openLauncher() {
        startActivity(
            new Intent(
                this,
                MainActivity.class
            )
        );
    }

    private void openSettings(String action) {
        try {
            startActivity(new Intent(action));

        } catch (RuntimeException error) {
            try {
                startActivity(
                    new Intent(Settings.ACTION_SETTINGS)
                );

            } catch (RuntimeException fallback) {
                toast("Настройки недоступны");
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

    private static final class FrostLogo
        extends View {

        private final Paint paint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

        FrostLogo(Context context) {
            super(context);

            setContentDescription("FROST");
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);

            float cx = getWidth() / 2f;

            float cy = getHeight() / 2f;

            float radius = Math.min(cx, cy);

            if (radius <= 0) {
                return;
            }

            paint.setStyle(Paint.Style.FILL);

            paint.setShader(
                new RadialGradient(
                    cx,
                    cy,
                    radius,
                    new int[]{
                        0xFF163E59,
                        0xFF0A1D2B,
                        0x0060D7FF
                    },
                    new float[]{
                        0f,
                        0.72f,
                        1f
                    },
                    Shader.TileMode.CLAMP
                )
            );

            canvas.drawCircle(
                cx,
                cy,
                radius,
                paint
            );

            paint.setShader(null);

            paint.setColor(0xFF04101A);

            canvas.drawCircle(
                cx,
                cy,
                radius * 0.79f,
                paint
            );

            paint.setStyle(Paint.Style.STROKE);

            paint.setStrokeWidth(radius * 0.018f);

            paint.setColor(0xAA9CDEFF);

            canvas.drawCircle(
                cx,
                cy,
                radius * 0.79f,
                paint
            );

            paint.setStrokeWidth(radius * 0.055f);

            paint.setStrokeCap(Paint.Cap.ROUND);

            paint.setColor(BLUE);

            for (int i = 0; i < 6; i++) {
                canvas.save();

                canvas.rotate(
                    i * 60f,
                    cx,
                    cy
                );

                canvas.drawLine(
                    cx,
                    cy,
                    cx,
                    cy - radius * 0.49f,
                    paint
                );

                canvas.drawLine(
                    cx,
                    cy - radius * 0.30f,
                    cx - radius * 0.13f,
                    cy - radius * 0.41f,
                    paint
                );

                canvas.drawLine(
                    cx,
                    cy - radius * 0.30f,
                    cx + radius * 0.13f,
                    cy - radius * 0.41f,
                    paint
                );

                canvas.restore();
            }
        }
    }
}