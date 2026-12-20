package com.frostboost;

import java.io.BufferedReader;
import java.io.InputStreamReader;

import java.nio.charset.StandardCharsets;

import java.util.Locale;

import java.util.concurrent.FutureTask;
import java.util.concurrent.TimeUnit;

public final class FrostEngineService
        extends IFrostEngine.Stub {

    private static final String[] KEYS = {
        "window_animation_scale",
        "transition_animation_scale",
        "animator_duration_scale"
    };

    public FrostEngineService() {
    }

    private static final class Result {

        final boolean success;

        final String output;

        Result(boolean success, String output) {
            this.success = success;
            this.output = output;
        }
    }

    private Result execute(String... arguments) {
        Process process = null;

        try {
            ProcessBuilder builder =
                new ProcessBuilder(arguments);

            builder.redirectErrorStream(true);

            process = builder.start();

            final Process running = process;

            FutureTask<String> reader =
                new FutureTask<>(() -> {

                    StringBuilder result =
                        new StringBuilder();

                    try (
                        BufferedReader input =
                            new BufferedReader(
                                new InputStreamReader(
                                    running.getInputStream(),
                                    StandardCharsets.UTF_8
                                )
                            )
                    ) {
                        char[] buffer = new char[512];

                        int count;

                        while (
                            (count = input.read(buffer)) != -1
                        ) {
                            if (result.length() < 8192) {
                                int remaining =
                                    8192 - result.length();

                                result.append(
                                    buffer,
                                    0,
                                    Math.min(count, remaining)
                                );
                            }
                        }
                    }

                    return result.toString().trim();
                });

            Thread thread = new Thread(
                reader,
                "FrostOutput"
            );

            thread.setDaemon(true);

            thread.start();

            if (!process.waitFor(5, TimeUnit.SECONDS)) {
                process.destroyForcibly();

                return new Result(
                    false,
                    "Превышено время ожидания"
                );
            }

            String output = reader.get(
                2,
                TimeUnit.SECONDS
            );

            return new Result(
                process.exitValue() == 0,
                output
            );

        } catch (Exception error) {
            return new Result(
                false,
                error.getClass().getSimpleName()
            );

        } finally {
            if (process != null) {
                process.destroy();
            }
        }
    }

    private boolean validScale(String value) {
        if (value == null || value.length() > 16) {
            return false;
        }

        try {
            float scale = Float.parseFloat(value);

            return Float.isFinite(scale)
                && scale >= 0f
                && scale <= 10f;

        } catch (NumberFormatException error) {
            return false;
        }
    }

    private String readSetting(String key) {
        Result result = execute(
            "/system/bin/settings",
            "get",
            "global",
            key
        );

        if (!result.success) {
            return null;
        }

        if (!validScale(result.output)) {
            return null;
        }

        return result.output;
    }

    private boolean writeSetting(
        String key,
        String value
    ) {
        if (!validScale(value)) {
            return false;
        }

        Result result = execute(
            "/system/bin/settings",
            "put",
            "global",
            key,
            value
        );

        if (!result.success) {
            return false;
        }

        String actual = readSetting(key);

        if (!validScale(actual)) {
            return false;
        }

        return Math.abs(
            Float.parseFloat(actual) -
            Float.parseFloat(value)
        ) < 0.001f;
    }

    @Override
    public synchronized String readAnimations() {
        String[] values = new String[3];

        for (int i = 0; i < KEYS.length; i++) {
            values[i] = readSetting(KEYS[i]);

            if (values[i] == null) {
                return "ERROR:Не удалось прочитать "
                    + KEYS[i];
            }
        }

        return String.join(",", values);
    }

    @Override
    public synchronized String applyAnimations(
        String window,
        String transition,
        String animator
    ) {
        String[] requested = {
            window,
            transition,
            animator
        };

        String[] previous = new String[3];

        for (int i = 0; i < KEYS.length; i++) {
            if (!validScale(requested[i])) {
                return "ERROR:Некорректное значение";
            }

            previous[i] = readSetting(KEYS[i]);

            if (previous[i] == null) {
                return "ERROR:Не удалось сохранить "
                    + "исходные значения";
            }
        }

        for (int i = 0; i < KEYS.length; i++) {
            if (!writeSetting(KEYS[i], requested[i])) {
                boolean restored = true;

                for (int j = i; j >= 0; j--) {
                    if (!writeSetting(
                        KEYS[j],
                        previous[j]
                    )) {
                        restored = false;
                    }
                }

                return restored
                    ? "ERROR:Изменение отклонено. "
                        + "Параметры восстановлены."
                    : "ERROR:Не удалось полностью "
                        + "восстановить параметры.";
            }
        }

        return "OK:" + String.join(",", requested);
    }

    @Override
    public synchronized String requestGameMode(
        String packageName,
        int mode
    ) {
        if (
            packageName == null ||
            packageName.length() > 200 ||
            !packageName.matches(
                "[a-zA-Z][a-zA-Z0-9_]*"
                + "(\\.[a-zA-Z0-9_]+)+"
            )
        ) {
            return "ERROR:Некорректный пакет";
        }

        String selected;

        switch (mode) {
            case 1:
                selected = "standard";
                break;

            case 2:
                selected = "performance";
                break;

            case 3:
                selected = "battery";
                break;

            default:
                return "ERROR:Неизвестный режим";
        }

        Result installed = execute(
            "/system/bin/pm",
            "path",
            packageName
        );

        if (
            !installed.success ||
            !installed.output.startsWith("package:")
        ) {
            return "ERROR:Игра не установлена";
        }

        Result result = execute(
            "/system/bin/cmd",
            "game",
            "mode",
            selected,
            packageName
        );

        String output = result.output;

        String lower = output.toLowerCase(
            Locale.ROOT
        );

        if (
            !result.success ||
            lower.contains("error") ||
            lower.contains("unsupported") ||
            lower.contains("not supported") ||
            lower.contains("not available") ||
            lower.contains("unknown command") ||
            lower.contains("permission denial") ||
            lower.contains("not a game") ||
            lower.contains("invalid")
        ) {
            return "ERROR:" +
                (output.isEmpty()
                    ? "Режим недоступен на этой прошивке"
                    : output);
        }

        return "REQUEST:" +
            (output.isEmpty()
                ? "Запрос отправлен Android. "
                    + "Применение режима не подтверждено."
                : output);
    }

    @Override
    public void destroy() {
        System.exit(0);
    }
}