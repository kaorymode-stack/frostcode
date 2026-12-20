package com.frostboost;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.app.ActivityManager;
import android.app.AlertDialog;
import android.app.PictureInPictureParams;

import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.Configuration;

import android.graphics.Color;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;

import android.net.Uri;

import android.os.BatteryManager;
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
import android.view.Window;

import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.Locale;

public class MainActivity extends Activity {

    private static final int BACKGROUND = 0xFF03060D;
    private static final int CARD = 0xFF0C1628;
    private static final int CARD_DARK = 0xFF09101E;
    private static final int BORDER = 0xFF1B2D48;
    private static final int WHITE = 0xFFF5F8FF;
    private static final int SECONDARY = 0xFF91A4C2;
    private static final int BLUE = 0xFF539FFF;
    private static final int CYAN = 0xFF68DEFF;
    private static final int GREEN = 0xFF50E3A4;
    private static final int ORANGE = 0xFFFFB453;
    private static final int RED = 0xFFFF657D;

    private static final long REFRESH_MS = 2000L;

    private static final String PREFS = "frostboost";
    private static final String OLD_BRIGHTNESS = "old_brightness";
    private static final String APPLIED_BRIGHTNESS = "applied_brightness";

    private static final int BRIGHTNESS_CAP = 65;

    private final Handler handler =
        new Handler(Looper.getMainLooper());

    private PowerManager powerManager;
    private ActivityManager activityManager;
    private SharedPreferences preferences;

    private ScrollView dashboard;
    private LinearLayout miniDashboard;

    private TextView temperatureText;
    private TextView thermalText;
    private TextView memoryText;
    private TextView batteryText;
    private TextView refreshText;
    private TextView saverText;
    private TextView chargingText;
    private TextView coolingButton;
    private TextView miniTemperature;
    private TextView miniThermal;

    private boolean started;

    private final Runnable refreshTask = new Runnable() {
        @Override
        public void run() {
            if (!started) {
                return;
            }

            updateStats();
            handler.postDelayed(this, REFRESH_MS);
        }
    };

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        powerManager = (PowerManager)
            getSystemService(Context.POWER_SERVICE);

        activityManager = (ActivityManager)
            getSystemService(Context.ACTIVITY_SERVICE);

        preferences = getSharedPreferences(
            PREFS,
            MODE_PRIVATE
        );

        Window window = getWindow();
        window.setStatusBarColor(BACKGROUND);
        window.setNavigationBarColor(BACKGROUND);

        createInterface();

        showMiniDashboard(isInPictureInPictureMode());
        updateStats();
    }

    @Override
    protected void onStart() {
        super.onStart();

        started = true;

        handler.removeCallbacks(refreshTask);
        handler.post(refreshTask);
    }

    @Override
    protected void onResume() {
        super.onResume();

        if (coolingButton != null) {
            updateCoolingButton();
        }
    }

    @Override
    protected void onStop() {
        started = false;
        handler.removeCallbacks(refreshTask);

        super.onStop();
    }

    @Override
    protected void onDestroy() {
        handler.removeCallbacksAndMessages(null);
        super.onDestroy();
    }

    private int dp(float value) {
        return Math.round(
            value * getResources()
                .getDisplayMetrics()
                .density
        );
    }

    private LinearLayout.LayoutParams params(
        int width,
        int height
    ) {
        return new LinearLayout.LayoutParams(
            width,
            height
        );
    }

    private LinearLayout.LayoutParams fullWidth() {
        return params(
            ViewGroup.LayoutParams.MATCH_PARENT,
            ViewGroup.LayoutParams.WRAP_CONTENT
        );
    }

    private LinearLayout vertical() {
        LinearLayout layout = new LinearLayout(this);

        layout.setOrientation(
            LinearLayout.VERTICAL
        );

        return layout;
    }

    private LinearLayout horizontal() {
        LinearLayout layout = new LinearLayout(this);

        layout.setOrientation(
            LinearLayout.HORIZONTAL
        );

        layout.setGravity(
            Gravity.CENTER_VERTICAL
        );

        return layout;
    }

    private GradientDrawable rounded(
        int background,
        int radius,
        int stroke
    ) {
        GradientDrawable drawable =
            new GradientDrawable();

        drawable.setColor(background);
        drawable.setCornerRadius(dp(radius));

        if (stroke != 0) {
            drawable.setStroke(dp(1), stroke);
        }

        return drawable;
    }

    private GradientDrawable gradient(
        int first,
        int second,
        int radius
    ) {
        GradientDrawable drawable =
            new GradientDrawable(
                GradientDrawable.Orientation.TL_BR,
                new int[]{first, second}
            );

        drawable.setCornerRadius(dp(radius));

        return drawable;
    }

    private TextView text(
        String value,
        float size,
        int color,
        boolean bold
    ) {
        TextView view = new TextView(this);

        view.setText(value);

        view.setTextSize(
            TypedValue.COMPLEX_UNIT_SP,
            size
        );

        view.setTextColor(color);

        view.setTypeface(
            Typeface.create(
                "sans-serif",
                bold ? Typeface.BOLD : Typeface.NORMAL
            )
        );

        view.setIncludeFontPadding(false);

        return view;
    }

    private void gap(
        LinearLayout parent,
        int height
    ) {
        View spacer = new View(this);

        parent.addView(
            spacer,
            params(1, dp(height))
        );
    }

    private void horizontalGap(
        LinearLayout parent,
        int width
    ) {
        View spacer = new View(this);

        parent.addView(
            spacer,
            params(dp(width), 1)
        );
    }

    private void section(
        LinearLayout parent,
        String name
    ) {
        gap(parent, 25);

        TextView title = text(
            name,
            19,
            WHITE,
            true
        );

        parent.addView(title, fullWidth());

        gap(parent, 12);
    }

    private void createInterface() {
        FrameLayout root = new FrameLayout(this);

        root.setBackgroundColor(BACKGROUND);

        dashboard = new ScrollView(this);

        dashboard.setVerticalScrollBarEnabled(false);
        dashboard.setOverScrollMode(
            View.OVER_SCROLL_NEVER
        );

        LinearLayout content = vertical();

        content.setPadding(
            dp(20),
            dp(23),
            dp(20),
            dp(35)
        );

        dashboard.addView(
            content,
            new ScrollView.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT
            )
        );

        root.addView(
            dashboard,
            new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        );

        createHeader(content);
        createTemperatureCard(content);
        createStatistics(content);
        createCoolingControls(content);
        createTools(content);
        createFooter(content);

        createMiniDashboard(root);

        setContentView(root);

        if (ValueAnimator.areAnimatorsEnabled()) {
            dashboard.setAlpha(0f);
            dashboard.setTranslationY(dp(15));

            dashboard.animate()
                .alpha(1f)
                .translationY(0f)
                .setDuration(400)
                .start();
        }
    }

    private void createHeader(
        LinearLayout parent
    ) {
        LinearLayout header = horizontal();

        LinearLayout titles = vertical();

        TextView title = text(
            "FrostBoost",
            33,
            WHITE,
            true
        );

        TextView subtitle = text(
            "PERFORMANCE CENTER",
            11,
            BLUE,
            true
        );

        subtitle.setLetterSpacing(0.13f);

        titles.addView(title);
        gap(titles, 6);
        titles.addView(subtitle);

        header.addView(
            titles,
            new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        );

        TextView settings = text(
            "⚙",
            25,
            WHITE,
            false
        );

        settings.setGravity(Gravity.CENTER);

        settings.setBackground(
            rounded(CARD, 17, BORDER)
        );

        settings.setContentDescription(
            "Настройки приложения"
        );

        settings.setOnClickListener(v ->
            openSettings(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                true
            )
        );

        header.addView(
            settings,
            params(dp(49), dp(49))
        );

        parent.addView(header, fullWidth());

        gap(parent, 24);
    }

    private void createTemperatureCard(
        LinearLayout parent
    ) {
        LinearLayout card = vertical();

        card.setGravity(Gravity.CENTER);

        card.setPadding(
            dp(16),
            dp(24),
            dp(16),
            dp(24)
        );

        GradientDrawable background = gradient(
            0xFF112D57,
            0xFF081221,
            30
        );

        background.setStroke(
            dp(1),
            0xFF214570
        );

        card.setBackground(background);

        TextView label = text(
            "ТЕМПЕРАТУРА БАТАРЕИ",
            11,
            SECONDARY,
            true
        );

        label.setLetterSpacing(0.09f);

        card.addView(label);

        gap(card, 13);

        TextView icon = text(
            "❄",
            48,
            CYAN,
            false
        );

        card.addView(icon);

        gap(card, 6);

        temperatureText = text(
            "—",
            50,
            WHITE,
            true
        );

        temperatureText.setGravity(
            Gravity.CENTER
        );

        card.addView(temperatureText);

        gap(card, 15);

        thermalText = text(
            "Получение данных…",
            14,
            GREEN,
            true
        );

        thermalText.setPadding(
            dp(14),
            dp(9),
            dp(14),
            dp(9)
        );

        thermalText.setGravity(Gravity.CENTER);

        thermalText.setBackground(
            rounded(0x80040D1A, 18, 0)
        );

        card.addView(thermalText);

        gap(card, 14);

        chargingText = text(
            "Питание: —",
            13,
            SECONDARY,
            false
        );

        card.addView(chargingText);

        parent.addView(card, fullWidth());
    }

    private TextView statCard(
        LinearLayout row,
        String title,
        int color
    ) {
        LinearLayout card = vertical();

        card.setPadding(
            dp(16),
            dp(17),
            dp(16),
            dp(17)
        );

        card.setBackground(
            rounded(CARD, 23, BORDER)
        );

        TextView label = text(
            title,
            13,
            SECONDARY,
            false
        );

        TextView value = text(
            "—",
            21,
            color,
            true
        );

        card.addView(label);

        gap(card, 9);

        card.addView(value);

        row.addView(
            card,
            new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        );

        return value;
    }

    private void createStatistics(
        LinearLayout parent
    ) {
        gap(parent, 14);

        LinearLayout row1 = horizontal();

        memoryText = statCard(
            row1,
            "Свободно RAM",
            CYAN
        );

        horizontalGap(row1, 12);

        batteryText = statCard(
            row1,
            "Заряд",
            GREEN
        );

        parent.addView(row1, fullWidth());

        gap(parent, 12);

        LinearLayout row2 = horizontal();

        refreshText = statCard(
            row2,
            "Частота экрана",
            BLUE
        );

        horizontalGap(row2, 12);

        saverText = statCard(
            row2,
            "Экономия",
            WHITE
        );

        parent.addView(row2, fullWidth());
    }

    private void createCoolingControls(
        LinearLayout parent
    ) {
        section(parent, "Контроль нагрева");

        coolingButton = text(
            "❄   Снизить нагрев",
            18,
            WHITE,
            true
        );

        coolingButton.setGravity(Gravity.CENTER);

        coolingButton.setBackground(
            gradient(
                0xFF237CF6,
                0xFF1349BB,
                22
            )
        );

        coolingButton.setElevation(dp(5));

        coolingButton.setOnClickListener(v -> {
            animateClick(v);
            handleCooling();
        });

        parent.addView(
            coolingButton,
            params(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(65)
            )
        );

        gap(parent, 12);

        TextView description = text(
            "Уменьшает яркость дисплея для снижения " +
            "его энергопотребления. Исходную яркость " +
            "можно восстановить повторным нажатием.",
            13,
            SECONDARY,
            false
        );

        description.setLineSpacing(dp(3), 1f);

        parent.addView(
            description,
            fullWidth()
        );

        updateCoolingButton();
    }

    private void createTools(
        LinearLayout parent
    ) {
        section(parent, "Игровые инструменты");

        LinearLayout group = vertical();

        group.setBackground(
            rounded(CARD, 25, BORDER)
        );

        addTool(
            group,
            "◫",
            "Монитор поверх игры",
            "Температура и нагрев системы",
            this::openMiniMonitor
        );

        divider(group);

        addTool(
            group,
            "☀",
            "Настройки экрана",
            "Яркость и частота обновления",
            () -> openSettings(
                Settings.ACTION_DISPLAY_SETTINGS,
                false
            )
        );

        divider(group);

        addTool(
            group,
            "ϟ",
            "Энергосбережение",
            "Системный режим питания",
            () -> openSettings(
                Settings.ACTION_BATTERY_SAVER_SETTINGS,
                false
            )
        );

        divider(group);

        addTool(
            group,
            "i",
            "Стабильный FPS",
            "Рекомендации для игр",
            this::showGamingTips
        );

        divider(group);

        addTool(
            group,
            "⚙",
            "Разрешения",
            "Управление яркостью",
            this::openWriteSettings
        );

        parent.addView(group, fullWidth());
    }

    private void addTool(
        LinearLayout parent,
        String icon,
        String title,
        String subtitle,
        Runnable action
    ) {
        LinearLayout row = horizontal();

        row.setPadding(
            dp(16),
            dp(17),
            dp(14),
            dp(17)
        );

        TextView iconView = text(
            icon,
            22,
            CYAN,
            true
        );

        iconView.setGravity(Gravity.CENTER);

        iconView.setBackground(
            rounded(0xFF112D50, 14, 0)
        );

        row.addView(
            iconView,
            params(dp(41), dp(41))
        );

        horizontalGap(row, 12);

        LinearLayout titles = vertical();

        titles.addView(
            text(title, 15, WHITE, true)
        );

        gap(titles, 5);

        titles.addView(
            text(subtitle, 12, SECONDARY, false)
        );

        row.addView(
            titles,
            new LinearLayout.LayoutParams(
                0,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                1f
            )
        );

        TextView arrow = text(
            "›",
            26,
            SECONDARY,
            false
        );

        row.addView(arrow);

        row.setOnClickListener(v -> {
            animateClick(v);
            action.run();
        });

        parent.addView(row, fullWidth());
    }

    private void divider(
        LinearLayout parent
    ) {
        View line = new View(this);

        line.setBackgroundColor(BORDER);

        LinearLayout.LayoutParams layout =
            params(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(1)
            );

        layout.setMargins(
            dp(66),
            0,
            dp(15),
            0
        );

        parent.addView(line, layout);
    }

    private void createFooter(
        LinearLayout parent
    ) {
        gap(parent, 26);

        TextView footer = text(
            "FrostBoost 1.0.0",
            13,
            SECONDARY,
            true
        );

        footer.setGravity(Gravity.CENTER);

        parent.addView(footer, fullWidth());

        gap(parent, 7);

        TextView note = text(
            "Данные предоставляются системой Android",
            11,
            SECONDARY,
            false
        );

        note.setGravity(Gravity.CENTER);

        parent.addView(note, fullWidth());
    }

    private void animateClick(View view) {
        if (!ValueAnimator.areAnimatorsEnabled()) {
            return;
        }

        view.animate().cancel();

        view.animate()
            .scaleX(0.97f)
            .scaleY(0.97f)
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

    private void createMiniDashboard(
        FrameLayout root
    ) {
        miniDashboard = vertical();

        miniDashboard.setGravity(
            Gravity.CENTER
        );

        miniDashboard.setPadding(
            dp(4),
            dp(4),
            dp(4),
            dp(4)
        );

        miniDashboard.setBackground(
            gradient(
                0xFF10294D,
                BACKGROUND,
                0
            )
        );

        miniTemperature = text(
            "—",
            22,
            WHITE,
            true
        );

        miniThermal = text(
            "—",
            11,
            GREEN,
            true
        );

        miniTemperature.setGravity(
            Gravity.CENTER
        );

        miniThermal.setGravity(
            Gravity.CENTER
        );

        miniDashboard.addView(miniTemperature);

        gap(miniDashboard, 4);

        miniDashboard.addView(miniThermal);

        miniDashboard.setVisibility(View.GONE);

        root.addView(
            miniDashboard,
            new FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT
            )
        );
    }

    private void showMiniDashboard(
        boolean enabled
    ) {
        dashboard.setVisibility(
            enabled ? View.GONE : View.VISIBLE
        );

        miniDashboard.setVisibility(
            enabled ? View.VISIBLE : View.GONE
        );
    }

    private void openMiniMonitor() {
        boolean supported = getPackageManager()
            .hasSystemFeature(
                PackageManager.FEATURE_PICTURE_IN_PICTURE
            );

        if (!supported) {
            toast(
                "Устройство не поддерживает " +
                "режим «Картинка в картинке»."
            );

            return;
        }

        try {
            PictureInPictureParams pip =
                new PictureInPictureParams.Builder()
                    .setAspectRatio(
                        new Rational(16, 9)
                    )
                    .build();

            boolean entered =
                enterPictureInPictureMode(pip);

            if (!entered) {
                toast(
                    "Разреши режим «Картинка в картинке» " +
                    "в настройках приложения."
                );
            }

        } catch (
            IllegalStateException |
            IllegalArgumentException |
            SecurityException error
        ) {
            toast(
                "Не удалось включить мини-монитор."
            );
        }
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

        showMiniDashboard(enabled);
    }

    private void updateStats() {
        updateBattery();
        updateMemory();
        updateThermal();
        updateRefreshRate();

        if (powerManager != null) {
            boolean saver =
                powerManager.isPowerSaveMode();

            saverText.setText(
                saver ? "Вкл." : "Выкл."
            );

            saverText.setTextColor(
                saver ? GREEN : WHITE
            );
        }
    }

    private void updateBattery() {
        Intent battery = registerReceiver(
            null,
            new IntentFilter(
                Intent.ACTION_BATTERY_CHANGED
            )
        );

        if (battery == null) {
            temperatureText.setText("—");
            miniTemperature.setText("—");
            batteryText.setText("—");
            chargingText.setText("Нет данных");

            return;
        }

        int level = battery.getIntExtra(
            BatteryManager.EXTRA_LEVEL,
            -1
        );

        int scale = battery.getIntExtra(
            BatteryManager.EXTRA_SCALE,
            -1
        );

        if (
            level >= 0 &&
            scale > 0 &&
            level <= scale
        ) {
            int percent = Math.round(
                level * 100f / scale
            );

            batteryText.setText(
                percent + "%"
            );

            batteryText.setTextColor(
                percent <= 15 ? RED : GREEN
            );
        } else {
            batteryText.setText("—");
        }

        int rawTemperature = battery.getIntExtra(
            BatteryManager.EXTRA_TEMPERATURE,
            Integer.MIN_VALUE
        );

        if (
            rawTemperature >= -400 &&
            rawTemperature <= 900
        ) {
            float degrees =
                rawTemperature / 10f;

            String value = String.format(
                Locale.getDefault(),
                "%.1f°C",
                degrees
            );

            temperatureText.setText(value);
            miniTemperature.setText(value);

        } else {
            temperatureText.setText("—");
            miniTemperature.setText("—");
        }

        int plugged = battery.getIntExtra(
            BatteryManager.EXTRA_PLUGGED,
            -1
        );

        if (plugged < 0) {
            chargingText.setText(
                "Питание: нет данных"
            );
        } else if (plugged == 0) {
            chargingText.setText(
                "Работа от батареи"
            );
        } else {
            chargingText.setText(
                "Подключено питание"
            );
        }
    }

    private void updateMemory() {
        if (activityManager == null) {
            memoryText.setText("—");
            return;
        }

        ActivityManager.MemoryInfo info =
            new ActivityManager.MemoryInfo();

        activityManager.getMemoryInfo(info);

        if (
            info.availMem < 0 ||
            info.totalMem <= 0 ||
            info.availMem > info.totalMem
        ) {
            memoryText.setText("—");
            return;
        }

        double available =
            info.availMem /
            (1024.0 * 1024.0 * 1024.0);

        memoryText.setText(
            String.format(
                Locale.getDefault(),
                "%.1f ГиБ",
                available
            )
        );

        memoryText.setTextColor(
            info.lowMemory ? ORANGE : CYAN
        );
    }

    private void updateThermal() {
        if (powerManager == null) {
            setThermal(
                "Нет данных",
                SECONDARY
            );

            return;
        }

        int status =
            powerManager.getCurrentThermalStatus();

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
                    SECONDARY
                );
        }
    }

    private void setThermal(
        String label,
        int color
    ) {
        thermalText.setText("● " + label);
        thermalText.setTextColor(color);

        miniThermal.setText(label);
        miniThermal.setTextColor(color);
    }

    @SuppressWarnings("deprecation")
    private void updateRefreshRate() {
        android.view.Display display =
            getWindowManager()
                .getDefaultDisplay();

        if (display == null) {
            refreshText.setText("—");
            return;
        }

        float rate = display.getRefreshRate();

        if (
            Float.isFinite(rate) &&
            rate > 0 &&
            rate <= 1000
        ) {
            refreshText.setText(
                Math.round(rate) + " Гц"
            );
        } else {
            refreshText.setText("—");
        }
    }

    private void updateCoolingButton() {
        boolean active =
            preferences.contains(OLD_BRIGHTNESS);

        coolingButton.setText(
            active
                ? "↺   Восстановить яркость"
                : "❄   Снизить нагрев"
        );

        coolingButton.setBackground(
            active
                ? gradient(
                    0xFF12645A,
                    0xFF0A4946,
                    22
                )
                : gradient(
                    0xFF237CF6,
                    0xFF1349BB,
                    22
                )
        );
    }

    private void handleCooling() {
        if (!Settings.System.canWrite(this)) {
            new AlertDialog.Builder(this)
                .setTitle("Требуется разрешение")
                .setMessage(
                    "Разреши FrostBoost изменять " +
                    "системную яркость. Затем вернись " +
                    "и нажми кнопку ещё раз."
                )
                .setNegativeButton(
                    "Отмена",
                    null
                )
                .setPositiveButton(
                    "Открыть настройки",
                    (dialog, which) ->
                        openWriteSettings()
                )
                .show();

            return;
        }

        if (preferences.contains(OLD_BRIGHTNESS)) {
            restoreBrightness();
            return;
        }

        int mode = Settings.System.getInt(
            getContentResolver(),
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            -1
        );

        if (
            mode !=
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        ) {
            new AlertDialog.Builder(this)
                .setTitle("Автояркость")
                .setMessage(
                    "Для этого режима нужна ручная " +
                    "яркость. Отключи автояркость " +
                    "в настройках экрана."
                )
                .setNegativeButton(
                    "Отмена",
                    null
                )
                .setPositiveButton(
                    "Настройки",
                    (dialog, which) ->
                        openSettings(
                            Settings.ACTION_DISPLAY_SETTINGS,
                            false
                        )
                )
                .show();

            return;
        }

        int current = readBrightness();

        if (current < 0 || current > 255) {
            toast(
                "Устройство использует " +
                "неподдерживаемый диапазон яркости."
            );

            return;
        }

        if (current <= BRIGHTNESS_CAP) {
            toast(
                "Яркость уже достаточно низкая."
            );

            return;
        }

        boolean saved = preferences.edit()
            .putInt(OLD_BRIGHTNESS, current)
            .putInt(
                APPLIED_BRIGHTNESS,
                BRIGHTNESS_CAP
            )
            .commit();

        if (!saved) {
            toast(
                "Не удалось сохранить исходную яркость."
            );

            return;
        }

        if (!writeBrightness(BRIGHTNESS_CAP)) {
            if (readBrightness() == current) {
                clearBrightnessBackup();
            }

            toast(
                "Система не подтвердила " +
                "изменение яркости."
            );

            updateCoolingButton();
            return;
        }

        toast(
            "Яркость уменьшена."
        );

        updateCoolingButton();
    }

    private int readBrightness() {
        return Settings.System.getInt(
            getContentResolver(),
            Settings.System.SCREEN_BRIGHTNESS,
            -1
        );
    }

    private boolean writeBrightness(int value) {
        if (value < 0 || value > 255) {
            return false;
        }

        if (!Settings.System.canWrite(this)) {
            return false;
        }

        try {
            boolean written =
                Settings.System.putInt(
                    getContentResolver(),
                    Settings.System.SCREEN_BRIGHTNESS,
                    value
                );

            return written &&
                readBrightness() == value;

        } catch (
            SecurityException |
            IllegalArgumentException error
        ) {
            return false;
        }
    }

    private void restoreBrightness() {
        int original = preferences.getInt(
            OLD_BRIGHTNESS,
            -1
        );

        int applied = preferences.getInt(
            APPLIED_BRIGHTNESS,
            -1
        );

        if (
            original < 0 ||
            original > 255 ||
            applied < 0 ||
            applied > 255
        ) {
            toast(
                "Некорректная резервная копия."
            );

            return;
        }

        int current = readBrightness();

        int mode = Settings.System.getInt(
            getContentResolver(),
            Settings.System.SCREEN_BRIGHTNESS_MODE,
            -1
        );

        if (current == original) {
            clearBrightnessBackup();
            updateCoolingButton();

            toast(
                "Исходная яркость уже восстановлена."
            );

            return;
        }

        if (
            current != applied ||
            mode !=
            Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
        ) {
            new AlertDialog.Builder(this)
                .setTitle("Яркость изменена")
                .setMessage(
                    "Яркость была изменена вне FrostBoost. " +
                    "Текущие настройки не будут " +
                    "перезаписаны. Удалить сохранённую " +
                    "копию старой яркости?"
                )
                .setNegativeButton(
                    "Отмена",
                    null
                )
                .setPositiveButton(
                    "Удалить копию",
                    (dialog, which) -> {
                        clearBrightnessBackup();
                        updateCoolingButton();
                    }
                )
                .show();

            return;
        }

        if (writeBrightness(original)) {
            clearBrightnessBackup();

            toast(
                "Исходная яркость восстановлена."
            );
        } else {
            toast(
                "Не удалось восстановить яркость. " +
                "Резервная копия сохранена."
            );
        }

        updateCoolingButton();
    }

    private void clearBrightnessBackup() {
        boolean cleared = preferences.edit()
            .remove(OLD_BRIGHTNESS)
            .remove(APPLIED_BRIGHTNESS)
            .commit();

        if (!cleared) {
            toast(
                "Не удалось обновить сохранённые настройки."
            );
        }
    }

    private void openWriteSettings() {
        openSettings(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            true
        );
    }

    private void openSettings(
        String action,
        boolean includePackage
    ) {
        try {
            Intent intent = new Intent(action);

            if (includePackage) {
                intent.setData(
                    Uri.parse(
                        "package:" + getPackageName()
                    )
                );
            }

            startActivity(intent);

        } catch (
            android.content.ActivityNotFoundException |
            SecurityException error
        ) {
            try {
                startActivity(
                    new Intent(
                        Settings.ACTION_SETTINGS
                    )
                );
            } catch (
                android.content.ActivityNotFoundException |
                SecurityException fallbackError
            ) {
                toast(
                    "Системные настройки недоступны."
                );
            }
        }
    }

    private void showGamingTips() {
        new AlertDialog.Builder(this)
            .setTitle("Стабильный FPS")
            .setMessage(
                "1. Выбери в самой игре частоту кадров, " +
                "которую телефон способен поддерживать " +
                "длительное время.\n\n" +

                "2. Если 120 FPS постоянно падают " +
                "до 60–70, попробуй лимит 60 FPS.\n\n" +

                "3. Снизь качество теней, разрешение " +
                "рендера и тяжёлые эффекты.\n\n" +

                "4. При сильном нагреве не играй " +
                "во время быстрой зарядки.\n\n" +

                "5. Используй монитор температуры " +
                "во время игры.\n\n" +

                "6. При критическом нагреве дай " +
                "телефону остыть.\n\n" +

                "Частота дисплея в герцах не равна " +
                "фактическому FPS игры."
            )
            .setPositiveButton(
                "Понятно",
                null
            )
            .show();
    }

    private void toast(String message) {
        Toast.makeText(
            this,
            message,
            Toast.LENGTH_LONG
        ).show();
    }
}