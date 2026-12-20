package com.frostboost;

import android.app.Activity;

import android.content.Context;

import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;

import android.os.Bundle;

import android.view.MotionEvent;
import android.view.View;

import java.util.Locale;

public final class TouchTestActivity extends Activity {

    @Override
    protected void onCreate(Bundle state) {
        super.onCreate(state);

        getWindow().setStatusBarColor(0xFF02050B);

        getWindow().setNavigationBarColor(0xFF02050B);

        setContentView(new TouchSurface(this));
    }

    private static final class TouchSurface
        extends View {

        private final Paint paint =
            new Paint(Paint.ANTI_ALIAS_FLAG);

        private final Path path = new Path();

        private final float density;

        private long previous = -1;

        private long total;

        private long maximum;

        private int count;

        private int pointCount;

        private int pointerId = -1;

        private float x;

        private float y;

        private double distance;

        private boolean touching;

        TouchSurface(Context context) {
            super(context);

            density = getResources()
                .getDisplayMetrics().density;

            setBackgroundColor(0xFF02050B);

            paint.setStrokeCap(Paint.Cap.ROUND);

            paint.setStrokeJoin(Paint.Join.ROUND);
        }

        private float dp(float value) {
            return value * density;
        }

        private void reset() {
            previous = -1;

            total = 0;

            maximum = 0;

            count = 0;

            pointCount = 0;

            distance = 0;

            path.reset();
        }

        private void sample(
            float newX,
            float newY,
            long time
        ) {
            if (
                !Float.isFinite(newX) ||
                !Float.isFinite(newY)
            ) {
                return;
            }

            if (previous < 0) {
                path.moveTo(newX, newY);

            } else {
                long delta = time - previous;

                if (delta < 0) {
                    return;
                }

                if (delta > 0) {
                    total += delta;

                    maximum = Math.max(
                        maximum,
                        delta
                    );

                    count++;
                }

                distance += Math.hypot(
                    newX - x,
                    newY - y
                );

                if (pointCount >= 2048) {
                    path.reset();

                    path.moveTo(x, y);

                    pointCount = 0;
                }

                path.lineTo(newX, newY);
            }

            x = newX;
            y = newY;

            previous = time;

            pointCount++;
        }

        @Override
        public boolean onTouchEvent(MotionEvent event) {
            int action = event.getActionMasked();

            if (action == MotionEvent.ACTION_DOWN) {
                reset();

                touching = true;

                pointerId = event.getPointerId(0);

                sample(
                    event.getX(0),
                    event.getY(0),
                    event.getEventTime()
                );

                invalidate();

                return true;
            }

            if (action == MotionEvent.ACTION_CANCEL) {
                touching = false;

                pointerId = -1;

                invalidate();

                return true;
            }

            if (
                action == MotionEvent.ACTION_POINTER_UP &&
                event.getPointerId(
                    event.getActionIndex()
                ) == pointerId
            ) {
                touching = false;

                pointerId = -1;

                invalidate();

                return true;
            }

            if (!touching) {
                return true;
            }

            int index =
                event.findPointerIndex(pointerId);

            if (index < 0) {
                return true;
            }

            if (
                action == MotionEvent.ACTION_MOVE ||
                action == MotionEvent.ACTION_UP
            ) {
                for (
                    int i = 0;
                    i < event.getHistorySize();
                    i++
                ) {
                    sample(
                        event.getHistoricalX(index, i),
                        event.getHistoricalY(index, i),
                        event.getHistoricalEventTime(i)
                    );
                }

                sample(
                    event.getX(index),
                    event.getY(index),
                    event.getEventTime()
                );

                if (action == MotionEvent.ACTION_UP) {
                    touching = false;

                    pointerId = -1;
                }

                postInvalidateOnAnimation();
            }

            return true;
        }

        private void label(
            Canvas canvas,
            String value,
            float top,
            int color,
            float size
        ) {
            paint.setStyle(Paint.Style.FILL);

            paint.setTextSize(dp(size));

            paint.setColor(color);

            canvas.drawText(
                value,
                dp(25),
                dp(top),
                paint
            );
        }

        @Override
        protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);

            paint.setStyle(Paint.Style.FILL);

            paint.setColor(0xFF0D1D36);

            canvas.drawRoundRect(
                dp(13),
                dp(15),
                getWidth() - dp(13),
                dp(247),
                dp(32),
                dp(32),
                paint
            );

            paint.setStyle(Paint.Style.STROKE);

            paint.setStrokeWidth(dp(1));

            paint.setColor(0x507BC8FF);

            canvas.drawRoundRect(
                dp(13),
                dp(15),
                getWidth() - dp(13),
                dp(247),
                dp(32),
                dp(32),
                paint
            );

            label(
                canvas,
                "Sens Test",
                55,
                0xFFFFFFFF,
                26
            );

            double average = count > 0
                ? (double) total / count
                : 0;

            double frequency = average > 0
                ? 1000.0 / average
                : 0;

            label(
                canvas,
                count > 0
                    ? String.format(
                        Locale.getDefault(),
                        "События: %.1f Гц",
                        frequency
                    )
                    : "События: —",
                95,
                0xFF70DEFF,
                18
            );

            label(
                canvas,
                count > 0
                    ? String.format(
                        Locale.getDefault(),
                        "Средний интервал: %.2f мс",
                        average
                    )
                    : "Средний интервал: —",
                130,
                0xFFFFFFFF,
                15
            );

            label(
                canvas,
                "Макс. интервал: " +
                    maximum + " мс",
                162,
                0xFFFFFFFF,
                15
            );

            label(
                canvas,
                String.format(
                    Locale.getDefault(),
                    "Движение: %.0f px",
                    distance
                ),
                194,
                0xFF50EDAF,
                15
            );

            label(
                canvas,
                "Интервалов: " + count,
                224,
                0xFF91A7C6,
                14
            );

            label(
                canvas,
                "Проведи пальцем по экрану",
                285,
                0xFF91A7C6,
                15
            );

            label(
                canvas,
                "Новое касание начнёт новый тест",
                312,
                0xFF91A7C6,
                13
            );

            paint.setStyle(Paint.Style.STROKE);

            paint.setStrokeWidth(dp(11));

            paint.setColor(0x3060DAFF);

            canvas.drawPath(path, paint);

            paint.setStrokeWidth(dp(2.5f));

            paint.setColor(0xFF70DEFF);

            canvas.drawPath(path, paint);

            if (touching) {
                paint.setStyle(Paint.Style.FILL);

                paint.setColor(0x4460DAFF);

                canvas.drawCircle(
                    x,
                    y,
                    dp(25),
                    paint
                );

                paint.setColor(0xFFFFFFFF);

                canvas.drawCircle(
                    x,
                    y,
                    dp(7),
                    paint
                );
            }
        }
    }
}