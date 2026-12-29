package com.thedynamiclinker.yhwh.tenistime;

import android.app.AlertDialog;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.text.InputFilter;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.widget.ArrayAdapter;
import android.widget.Button;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.Spinner;
import android.widget.TextView;

import java.text.NumberFormat;
import java.util.List;
import java.util.Locale;

final class TimeTools {
    private static final int INK = 0xff101322, CARD = 0xff1b2035, BORDER = 0xff30364f;
    private static final int CREAM = 0xfffaf6f1, MUTED = 0xffb3b6d1;
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final int MATCH = LinearLayout.LayoutParams.MATCH_PARENT;
    private static final int WRAP = LinearLayout.LayoutParams.WRAP_CONTENT;
    private static final long[] MULTIPLIERS = { 1000, 60_000, 3_600_000, 10 };

    private final MainActivity context;
    private final TimerAlarm timer;
    private final StopwatchClock stopwatch;
    private final Runnable exactSettings;
    private final Runnable notificationSettings;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final Runnable ticker = this::tick;
    private Runnable render;
    private Runnable refreshAccess;
    private AlertDialog durationDialog;
    private boolean visible;
    private long interval;
    private long countdownSpan;

    TimeTools(MainActivity context, Runnable exactSettings, Runnable notificationSettings) {
        this.context = context;
        this.exactSettings = exactSettings;
        this.notificationSettings = notificationSettings;
        timer = new TimerAlarm(context);
        stopwatch = new StopwatchClock(context);
    }

    void clearPage() {
        handler.removeCallbacks(ticker);
        render = null;
        refreshAccess = null;
        if (durationDialog != null) durationDialog.dismiss();
    }

    void pauseUpdates() {
        visible = false;
        handler.removeCallbacks(ticker);
    }

    void resumeUpdates() {
        visible = true;
        timer.reconcile();
        if (refreshAccess != null) refreshAccess.run();
        refresh();
    }

    private void refresh() {
        handler.removeCallbacks(ticker);
        tick();
    }

    private void tick() {
        if (render == null) return;
        render.run();
        if (visible && interval > 0) handler.postDelayed(ticker, interval);
    }

    void showTimer(LinearLayout content) {
        Readout readout = new Readout(content, R.string.timer_name, R.string.timer_remaining);
        Button choose = button(R.string.timer_change, false, null);
        Button main = button(R.string.time_start, true, () -> {
            if (timer.snapshot().stage() == TimerAlarm.Stage.RUNNING) timer.pause();
            else timer.start();
            refresh();
        });
        Button add = button(R.string.timer_add_ten, false, () -> {
            long remaining = timer.snapshot().remaining();
            timer.addTen();
            countdownSpan += Math.min(10_000L, TimerAlarm.MAX_MILLIS - remaining);
            refresh();
        });
        Button reset = button(R.string.time_reset, false, () -> {
            timer.reset();
            refresh();
        });
        choose.setOnClickListener(view -> chooseDuration(() -> refresh()));
        content.addView(main, top(14));
        LinearLayout controls = controls(choose, add, reset);
        content.addView(controls, top(8));

        Button exact = button(R.string.timer_exact_access, false, exactSettings);
        Button notify = button(R.string.timer_notifications, false, notificationSettings);
        content.addView(exact, top(10));
        content.addView(notify, top(8));
        refreshAccess = () -> {
            exact.setVisibility(timer.canScheduleExactly() ? View.GONE : View.VISIBLE);
            notify.setVisibility(timer.canAlert() ? View.GONE : View.VISIBLE);
        };
        refreshAccess.run();

        render = () -> {
            TimerAlarm.Snapshot state = timer.snapshot();
            boolean running = state.stage() == TimerAlarm.Stage.RUNNING;
            boolean paused = state.stage() == TimerAlarm.Stage.PAUSED;
            interval = running ? 125 : 0;
            readout.caption.setText(switch (state.stage()) {
                case READY -> R.string.timer_duration;
                case RUNNING -> R.string.timer_remaining;
                case PAUSED -> R.string.timer_paused;
                case FINISHED -> R.string.timer_finished;
            });
            if (!running && !paused || countdownSpan == 0) {
                countdownSpan = Math.max(state.duration(), state.remaining());
            }
            readout.setTime(state.remaining(), false);
            main.setText(running ? R.string.time_pause : paused ? R.string.time_resume : R.string.time_start);
            choose.setVisibility(running || paused ? View.GONE : View.VISIBLE);
            add.setVisibility(running || paused ? View.VISIBLE : View.GONE);
            add.setEnabled(state.remaining() < TimerAlarm.MAX_MILLIS);
            reset.setVisibility(state.stage() == TimerAlarm.Stage.READY ? View.GONE : View.VISIBLE);
        };
        refresh();
    }

    void showStopwatch(LinearLayout content) {
        Readout readout = new Readout(content, R.string.stopwatch_name, R.string.stopwatch_elapsed);
        LinearLayout laps = new LinearLayout(context);
        laps.setOrientation(LinearLayout.VERTICAL);

        Button main = button(R.string.time_start, true, () -> {
            if (stopwatch.running()) stopwatch.pause();
            else stopwatch.start();
            refresh();
        });
        Button lap = button(R.string.stopwatch_lap, false, () -> {
            stopwatch.lap();
            showLaps(laps);
            refresh();
        });
        Button reset = button(R.string.time_reset, false, () -> {
            stopwatch.reset();
            showLaps(laps);
            refresh();
        });
        content.addView(main, top(14));
        content.addView(controls(lap, reset), top(8));
        content.addView(laps, top(20));
        showLaps(laps);

        render = () -> {
            long elapsed = stopwatch.elapsed();
            boolean running = stopwatch.running();
            interval = running ? 50 : 0;
            readout.setTime(elapsed, true);
            main.setText(running ? R.string.time_pause : elapsed > 0 ? R.string.time_resume : R.string.time_start);
            lap.setEnabled(running);
            reset.setEnabled(!running && elapsed > 0);
        };
        refresh();
    }

    private void showLaps(LinearLayout rows) {
        rows.removeAllViews();
        List<Long> recorded = stopwatch.laps();
        if (recorded.isEmpty()) return;
        rows.addView(label(context.getString(R.string.stopwatch_laps), 20, CREAM, MEDIUM), top(0));
        int count = recorded.size();
        NumberFormat lapNumber = NumberFormat.getIntegerInstance(locale());
        for (int i = count - 1; i >= 0; i--) {
            long end = recorded.get(i);
            long split = end - (i == 0 ? 0 : recorded.get(i - 1));
            String splitTime = TimeDisplay.clock(split, true, locale());
            String totalTime = TimeDisplay.clock(end, true, locale());
            LinearLayout lap = new LinearLayout(context);
            lap.setGravity(Gravity.CENTER_VERTICAL);
            lap.setPadding(dp(16), dp(14), dp(16), dp(14));
            lap.setBackground(shape(CARD, BORDER, 22));
            lap.setContentDescription(context.getString(R.string.stopwatch_lap_accessible, i + 1, splitTime, totalTime));
            TextView number = label(lapNumber.format(i + 1), 16, context.accentColor(), MEDIUM);
            number.setMinWidth(dp(34));
            number.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            lap.addView(number);
            TextView splitLabel = label(splitTime, 16, CREAM, MEDIUM);
            TextView totalLabel = label(totalTime, 16, MUTED, Typeface.DEFAULT);
            totalLabel.setGravity(Gravity.END | Gravity.CENTER_VERTICAL);
            splitLabel.setGravity(Gravity.START | Gravity.CENTER_VERTICAL);
            for (TextView time : new TextView[]{splitLabel, totalLabel}) {
                time.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
                time.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
                time.setMaxLines(1);
                time.setAutoSizeTextTypeUniformWithConfiguration(11, 16, 1, TypedValue.COMPLEX_UNIT_SP);
                lap.addView(time, new LinearLayout.LayoutParams(0, dp(32), 1));
            }
            rows.addView(lap, top(8));
        }
    }

    private void chooseDuration(Runnable changed) {
        long duration = timer.snapshot().duration();
        int unit = switch (TimeDisplay.countdownBase(duration).unit()) {
            case SECONDS -> 0;
            case MINUTES -> 1;
            case HOURS -> 2;
            case CENTISECONDS -> 3;
        };
        LinearLayout form = new LinearLayout(context);
        form.setOrientation(LinearLayout.VERTICAL);
        form.setPadding(dp(22), dp(12), dp(22), 0);
        form.addView(label(context.getString(R.string.timer_base_prompt), 18, CREAM, MEDIUM), top(0));
        EditText input = new EditText(context);
        input.setTextColor(CREAM);
        input.setTextSize(28);
        input.setTypeface(MEDIUM);
        input.setFontFeatureSettings("tnum");
        input.setMinHeight(dp(56));
        input.setBackgroundTintList(ColorStateList.valueOf(context.accentColor()));
        input.setSingleLine(true);
        input.setInputType(InputType.TYPE_CLASS_NUMBER);
        input.setFilters(new InputFilter[] { new InputFilter.LengthFilter(8) });
        input.setHint(R.string.timer_base);
        input.setContentDescription(context.getString(R.string.timer_base));
        input.setText(Long.toString(duration / MULTIPLIERS[unit]));
        input.selectAll();
        form.addView(input, top(8));
        Spinner units = new Spinner(context);
        units.setMinimumHeight(dp(48));
        units.setPopupBackgroundDrawable(shape(CARD, BORDER, 22));
        units.setContentDescription(context.getString(R.string.timer_unit));
        ArrayAdapter<CharSequence> options = ArrayAdapter.createFromResource(context,
                R.array.timer_units, android.R.layout.simple_spinner_item);
        options.setDropDownViewResource(android.R.layout.simple_spinner_dropdown_item);
        units.setAdapter(options);
        units.setSelection(unit);
        form.addView(units, top(6));
        AlertDialog dialog = new AlertDialog.Builder(context).setTitle(R.string.timer_change)
                .setView(form).setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.timer_save, null).create();
        durationDialog = dialog;
        dialog.setOnDismissListener(dismissed -> {
            if (durationDialog == dismissed) durationDialog = null;
        });
        dialog.show();
        dialog.getWindow().setBackgroundDrawable(shape(CARD, BORDER, 22));
        dialog.getButton(AlertDialog.BUTTON_NEGATIVE).setTextColor(MUTED);
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setTextColor(context.accentColor());
        dialog.getButton(AlertDialog.BUTTON_POSITIVE).setOnClickListener(view -> {
            long base;
            try { base = Long.parseLong(input.getText().toString()); }
            catch (NumberFormatException invalid) { base = 0; }
            long value = base * MULTIPLIERS[units.getSelectedItemPosition()];
            if (base < 2 || value < 1000 || value > TimerAlarm.MAX_MILLIS || value % 1000 != 0) {
                input.setError(context.getString(R.string.timer_invalid_base));
                return;
            }
            timer.choose(value);
            dialog.dismiss();
            changed.run();
        });
    }

    /** A lap around the dial is one stopwatch minute or one complete countdown. */
    private final class Dial extends TextView {
        private final Paint pen = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final int accent;
        private float sweep;

        Dial(MainActivity activity) {
            super(activity);
            accent = activity.accentColor();
            pen.setStrokeCap(Paint.Cap.ROUND);
            setTextColor(CREAM);
            setGravity(Gravity.CENTER);
            setTypeface(MEDIUM);
            setFontFeatureSettings("tnum");
            setIncludeFontPadding(false);
            setMaxLines(1);
            setPadding(dp(22), 0, dp(22), 0);
            setAutoSizeTextTypeUniformWithConfiguration(22, 64, 1, TypedValue.COMPLEX_UNIT_SP);
        }

        void show(long value, float progress) {
            String digits = value >= 2 ? "10" : Long.toString(value);
            if (!digits.contentEquals(getText())) setText(digits);
            sweep = 360f * progress;
            invalidate();
        }

        @Override protected void onDraw(Canvas canvas) {
            float x = getWidth() * .5f, y = getHeight() * .5f;
            float r = Math.min(x, y) - dp(5);
            pen.setStyle(Paint.Style.STROKE);
            pen.setStrokeWidth(dp(5));
            pen.setColor(BORDER);
            canvas.drawCircle(x, y, r, pen);
            pen.setColor(accent);
            canvas.drawArc(x - r, y - r, x + r, y + r, -90, sweep, false, pen);
            canvas.save();
            pen.setStrokeWidth(dp(2));
            pen.setColor(MUTED);
            for (int i = 0; i < 12; i++) {
                canvas.drawLine(x, y - r + dp(10), x, y - r + dp(14), pen);
                canvas.rotate(30, x, y);
            }
            canvas.restore();
            super.onDraw(canvas);
        }
    }

    private final class Readout {
        final TextView caption;
        final Dial numeral;
        final TextView base;
        final TextView conventional;
        final NumberFormat baseFormat = NumberFormat.getIntegerInstance(locale());

        Readout(LinearLayout parent, int title, int initialCaption) {
            TextView heading = label(context.getString(title), 32, CREAM, MEDIUM);
            if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
            parent.addView(heading, top(12));
            LinearLayout card = new LinearLayout(context);
            card.setOrientation(LinearLayout.VERTICAL);
            card.setGravity(Gravity.CENTER_HORIZONTAL);
            card.setPadding(dp(16), dp(18), dp(16), dp(18));
            card.setBackground(shape(CARD, BORDER, 22));
            caption = label(context.getString(initialCaption), 15, MUTED, MEDIUM);
            caption.setGravity(Gravity.CENTER);
            numeral = new Dial(context);
            base = label("", 15, MUTED, Typeface.DEFAULT);
            base.setGravity(Gravity.CENTER);
            conventional = label("", 38, context.accentColor(), MEDIUM);
            conventional.setGravity(Gravity.CENTER);
            conventional.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
            conventional.setMaxLines(1);
            conventional.setAutoSizeTextTypeUniformWithConfiguration(14, 38, 1, TypedValue.COMPLEX_UNIT_SP);
            card.addView(caption, top(0));
            LinearLayout.LayoutParams dial = new LinearLayout.LayoutParams(dp(148), dp(148));
            dial.topMargin = dp(12);
            card.addView(numeral, dial);
            card.addView(base, top(10));
            card.addView(conventional, new LinearLayout.LayoutParams(MATCH, dp(56)));
            parent.addView(card, top(16));
        }

        void setTime(long milliseconds, boolean stopwatch) {
            TimeDisplay.Base mark = stopwatch ? TimeDisplay.stopwatchBase(milliseconds)
                    : TimeDisplay.countdownBase(milliseconds);
            numeral.show(mark.value(), stopwatch ? (milliseconds % 60_000L) / 60_000f
                    : milliseconds / (float) countdownSpan);
            if (mark.value() < 2) base.setText(R.string.time_literal);
            else base.setText(context.getString(R.string.time_base_line,
                    baseFormat.format(mark.value()), context.getString(switch (mark.unit()) {
                        case SECONDS -> R.string.time_seconds;
                        case MINUTES -> R.string.time_minutes;
                        case HOURS -> R.string.time_hours;
                        case CENTISECONDS -> R.string.time_centiseconds;
                    })));
            conventional.setText(TimeDisplay.clock(milliseconds, stopwatch, locale()));
        }
    }

    private Button button(int caption, boolean primary, Runnable action) {
        Button button = new Button(context);
        button.setAllCaps(false);
        button.setText(caption);
        button.setTypeface(MEDIUM);
        button.setTextSize(primary ? 18 : 16);
        button.setTextColor(new ColorStateList(new int[][] { {-android.R.attr.state_enabled}, {} },
                new int[] { 0xff858ba8, primary ? INK : CREAM }));
        button.setMinHeight(dp(primary ? 56 : 52));
        button.setMinimumHeight(dp(primary ? 56 : 52));
        button.setPadding(dp(10), dp(8), dp(10), dp(8));
        button.setStateListAnimator(null);
        int accent = context.accentColor();
        button.setBackground(new RippleDrawable(ColorStateList.valueOf(primary ? 0x22101322 : 0x22ffffff),
                shape(primary ? accent : CARD, primary ? accent : BORDER, 22), null));
        if (action != null) button.setOnClickListener(view -> action.run());
        return button;
    }

    private LinearLayout controls(Button... buttons) {
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER);
        for (Button button : buttons) {
            LinearLayout.LayoutParams slot = new LinearLayout.LayoutParams(0, WRAP, 1);
            if (button == buttons[buttons.length - 1]) slot.setMarginStart(dp(8));
            row.addView(button, slot);
        }
        return row;
    }

    private GradientDrawable shape(int color, int stroke, int radius) {
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(color);
        shape.setCornerRadius(dp(radius));
        shape.setStroke(dp(1), stroke);
        return shape;
    }

    private TextView label(String text, int size, int color, Typeface face) {
        TextView view = new TextView(context);
        view.setText(text);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setTypeface(face);
        view.setFontFeatureSettings("tnum");
        return view;
    }

    private LinearLayout.LayoutParams top(int margin) {
        LinearLayout.LayoutParams params = new LinearLayout.LayoutParams(MATCH, WRAP);
        params.topMargin = dp(margin);
        return params;
    }

    private Locale locale() { return context.getResources().getConfiguration().getLocales().get(0); }

    private int dp(int value) { return Math.round(value * context.getResources().getDisplayMetrics().density); }
}
