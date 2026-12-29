package com.thedynamiclinker.yhwh.tenistime;

import android.Manifest;
import android.annotation.SuppressLint;
import android.annotation.TargetApi;
import android.app.Activity;
import android.app.AlertDialog;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.content.res.ColorStateList;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.WindowInsets;
import android.view.WindowManager;
import android.window.OnBackInvokedDispatcher;
import android.widget.Button;
import android.widget.FrameLayout;
import android.widget.ImageButton;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.view.KeyEvent;
import android.widget.TimePicker;
import android.widget.TextClock;
import android.media.AudioManager;
import android.text.format.DateFormat;
import android.widget.SeekBar;
import android.widget.ScrollView;
import android.widget.Switch;
import android.widget.TextView;
import android.widget.Toast;

import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.util.List;
import java.util.Locale;

public final class MainActivity extends Activity {
    private static final int INK = 0xff101322;
    private static final int CARD = 0xff1b2035;
    private static final int BORDER = 0xff30364f;
    private static final int CREAM = 0xfffaf6f1;
    private static final int MUTED = 0xffb3b6d1;
    private static final int EMBER = 0xffffb477;
    private static final int CLOUD = 0xff99d9ff;
    private static final Typeface SERIF = Typeface.create("serif", Typeface.NORMAL);
    private static final Typeface SERIF_ITALIC = Typeface.create("serif", Typeface.ITALIC);
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final String SUBSCRIPTS = "₀₁₂₃₄₅₆₇₈₉";
    private static final String SHI = "shi";
    private static final String ASKED_NOTIFICATIONS = "asked_notifications";
    private static final int[] SNOOZE_DURATIONS = { 0, 5, 10, 15, 20, 30 };
    private static final int ASK_NOTIFICATIONS = 1;
    private static final int ASK_CORRECTION_NOTIFICATION = 2;
    private static final int MATCH = ViewGroup.LayoutParams.MATCH_PARENT;
    private static final int WRAP = ViewGroup.LayoutParams.WRAP_CONTENT;

    private enum Page { ALARMS, WORLD, STOPWATCH, TIMER, SETTINGS, ADVANCED, ABOUT }

    private final BroadcastReceiver ringingChanges = new BroadcastReceiver() {
        @Override public void onReceive(Context context, Intent intent) {
            syncRinging();
            if (ringingAt == 0) renderAlarmList();
        }
    };

    private AlarmClock alarmClock;
    private TimeTools timeTools;
    private SharedPreferences appearance;
    private ScrollView scroll;
    private LinearLayout content;
    private LinearLayout alarmList;
    private Page page = Page.ALARMS;
    private long ringingAt;

    private AlertDialog editor;
    private AlertDialog secondaryDialog;
    private Object backCallback;
    private TimePicker timePicker;
    private LinearLayout nav;
    private boolean ringLaunch;
    private int heldVolumeKey;
    private static final String VOLUME = "ring_volume_action";
    private static final int SNOOZE = 0, STOP = 1, VOLUME_ONLY = 2;
    private final Runnable refreshHome = new Runnable() {
        @Override public void run() {
            refreshNext();
            scroll.postDelayed(this, 60_050L - System.currentTimeMillis() % 60_000);
        }
    };
    private TextView nextTitle, nextClock, nextHint;
    private int editingId;
    private boolean editingEnabled;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        alarmClock = new AlarmClock(this);
        timeTools = new TimeTools(this, this::openExactAlarmSettings, this::offerNotifications);
        appearance = getSharedPreferences("appearance", MODE_PRIVATE);
        if (state != null) page = Page.valueOf(state.getString("page", Page.ALARMS.name()));
        else if (TimerAlarm.ACTION_OPEN_TIMER.equals(getIntent().getAction())) page = Page.TIMER;

        if (Build.VERSION.SDK_INT >= 30) getWindow().setDecorFitsSystemWindows(false);
        else getWindow().getDecorView().setSystemUiVisibility(View.SYSTEM_UI_FLAG_LAYOUT_STABLE
                | View.SYSTEM_UI_FLAG_LAYOUT_FULLSCREEN | View.SYSTEM_UI_FLAG_LAYOUT_HIDE_NAVIGATION);

        ringLaunch = AlarmClock.ACTION_OPEN_RING.equals(getIntent().getAction());
        LinearLayout root = column();
        root.setBackgroundColor(INK);
        scroll = new ScrollView(this);
        root.addView(scroll, new LinearLayout.LayoutParams(MATCH, 0, 1));
        nav = row();
        root.addView(nav, full());
        scroll.setBackgroundColor(INK);
        scroll.setFillViewport(true);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setLayoutDirection(View.LAYOUT_DIRECTION_LTR);
        root.setOnApplyWindowInsetsListener((view, insets) -> {
            if (Build.VERSION.SDK_INT >= 30) {
                android.graphics.Insets bars = insets.getInsets(
                        WindowInsets.Type.systemBars() | WindowInsets.Type.displayCutout());
                view.setPadding(bars.left, bars.top, bars.right, bars.bottom);
            } else {
                view.setPadding(insets.getSystemWindowInsetLeft(), insets.getSystemWindowInsetTop(),
                        insets.getSystemWindowInsetRight(), insets.getSystemWindowInsetBottom());
            }
            return insets;
        });

        FrameLayout viewport = new FrameLayout(this);
        scroll.addView(viewport, new ScrollView.LayoutParams(MATCH, WRAP));
        content = column();
        content.setPadding(dp(20), dp(4), dp(20), dp(28));
        viewport.addView(content, new FrameLayout.LayoutParams(MATCH, WRAP, Gravity.TOP | Gravity.CENTER_HORIZONTAL));
        viewport.addOnLayoutChangeListener((view, left, top, right, bottom, oldLeft, oldTop, oldRight, oldBottom) -> {
            int width = Math.min(dp(540), right - left);
            if (width > 0 && content.getLayoutParams().width != width) {
                ViewGroup.LayoutParams params = content.getLayoutParams();
                params.width = width;
                content.setLayoutParams(params);
            }
        });

        setContentView(root);
        renderPage();
        syncRinging();
        if (ringingAt == 0 && page == Page.ALARMS && state != null && state.containsKey("editor_id")) {
            openEditor(state.getInt("editor_id"), state.getInt("editor_hour"),
                    state.getInt("editor_minute"), state.getBoolean("editor_enabled"));
        }
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        ringLaunch = AlarmClock.ACTION_OPEN_RING.equals(intent.getAction());
        if (TimerAlarm.ACTION_OPEN_TIMER.equals(intent.getAction())) {
            if (editor != null) editor.dismiss();
            if (secondaryDialog != null) secondaryDialog.dismiss();
            openPage(Page.TIMER);
        }
        syncRinging();
    }

    @Override protected void onStart() {
        super.onStart();
        IntentFilter filter = new IntentFilter(AlarmClock.ACTION_RING_CHANGED);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(ringingChanges, filter, RECEIVER_NOT_EXPORTED);
        else registerLegacyRingReceiver(filter);
    }

    @SuppressLint("UnspecifiedRegisterReceiverFlag")
    private void registerLegacyRingReceiver(IntentFilter filter) {
        // Before API 33, the signature permission restricts who can send ring updates.
        registerReceiver(ringingChanges, filter, getPackageName() + ".RING_STATE", null);
    }

    @Override protected void onResume() {
        super.onResume();
        timeTools.resumeUpdates();
        alarmClock.reschedule();
        syncRinging();
        if (ringingAt == 0 && page == Page.SETTINGS) renderPage();
        else renderAlarmList();
        scroll.removeCallbacks(refreshHome);
        refreshHome.run();
        if (ringingAt == 0 && !alarmClock.alarms().isEmpty()) requestInitialNotifications();
    }

    @Override protected void onPause() {
        super.onPause();
        scroll.removeCallbacks(refreshHome);
        heldVolumeKey = 0;
        timeTools.pauseUpdates();
    }

    @Override protected void onStop() {
        unregisterReceiver(ringingChanges);
        super.onStop();
    }

    @Override protected void onDestroy() {
        timeTools.clearPage();
        if (secondaryDialog != null) secondaryDialog.dismiss();
        if (editor != null) editor.dismiss();
        super.onDestroy();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        super.onSaveInstanceState(state);
        state.putString("page", page.name());
        if (editor != null) {
            state.putInt("editor_id", editingId);
            state.putInt("editor_hour", timePicker.getHour());
            state.putInt("editor_minute", timePicker.getMinute());
            state.putBoolean("editor_enabled", editingEnabled);
        }
    }

    @SuppressLint("GestureBackNavigation")
    @SuppressWarnings("deprecation")
    @Override public void onBackPressed() {
        if (page == Page.ALARMS || ringingAt != 0) super.onBackPressed();
        else navigateBack();
    }

    private void navigateBack() {
        openPage(page == Page.ADVANCED || page == Page.ABOUT ? Page.SETTINGS : Page.ALARMS);
    }

    private void openPage(Page nextPage) {
        page = nextPage;
        renderPage();
    }

    private void syncRinging() {
        long occurrence = alarmClock.ringingAt();
        if (ringingAt == occurrence) return;
        ringingAt = occurrence;
        boolean active = ringingAt != 0;
        if (Build.VERSION.SDK_INT >= 27) {
            setShowWhenLocked(active);
            setTurnScreenOn(active);
        } else {
            int flags = WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED
                    | WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON;
            if (active) getWindow().addFlags(flags);
            else getWindow().clearFlags(flags);
        }
        if (active) {
            getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            setVolumeControlStream(AudioManager.STREAM_ALARM);
        } else {
            getWindow().clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
            setVolumeControlStream(AudioManager.USE_DEFAULT_STREAM_TYPE);
            if (ringLaunch) {
                finish();
                return;
            }
        }
        if (active && secondaryDialog != null) secondaryDialog.dismiss();
        if (active && editor != null) editor.dismiss();
        renderPage();
    }

    private void renderPage() {
        timeTools.clearPage();
        alarmList = null;
        content.removeAllViews();
        scroll.scrollTo(0, 0);
        scroll.setBackgroundColor(INK);
        nextTitle = nextClock = nextHint = null;
        renderNavigation();
        if (ringingAt != 0) renderRinging();
        else switch (page) {
            case ALARMS -> renderHome();
            case WORLD, STOPWATCH, TIMER -> renderClockTool();
            case SETTINGS, ADVANCED, ABOUT -> renderSettings();
        }

        if (Build.VERSION.SDK_INT >= 33) updateBackCallback();
    }

    @TargetApi(33)
    private void updateBackCallback() {
        if (backCallback != null) {
            getOnBackInvokedDispatcher().unregisterOnBackInvokedCallback(
                    (android.window.OnBackInvokedCallback) backCallback);
            backCallback = null;
        }
        if (page != Page.ALARMS && ringingAt == 0) {
            android.window.OnBackInvokedCallback callback = this::navigateBack;
            backCallback = callback;
            getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, callback);
        }
    }

    private boolean cloudMode() {
        return appearance.getBoolean(SHI, false);
    }

    int accentColor() {
        return cloudMode() ? CLOUD : EMBER;
    }

    private void renderNavigation() {
        nav.removeAllViews();
        boolean show = ringingAt == 0 && (page == Page.ALARMS || page == Page.WORLD ||
                page == Page.STOPWATCH || page == Page.TIMER);
        nav.setVisibility(show ? View.VISIBLE : View.GONE);
        if (!show) return;
        nav.setPadding(dp(4), dp(6), dp(4), dp(5));
        nav.setBackgroundColor(0xff15192c);
        tab(Page.ALARMS, "Alarms", R.drawable.nav_alarms);
        tab(Page.WORLD, "World", R.drawable.nav_world);
        tab(Page.STOPWATCH, "Stopwatch", R.drawable.nav_stopwatch);
        tab(Page.TIMER, "Timer", R.drawable.nav_timer);
    }

    private void tab(Page target, String name, int icon) {
        boolean active = page == target;
        int color = active ? accentColor() : MUTED;
        LinearLayout tab = column();
        tab.setGravity(Gravity.CENTER);
        tab.setMinimumHeight(dp(62));
        tab.setContentDescription(name);
        tab.setSelected(active);
        tab.setFocusable(true);
        tab.setBackground(pressable(0,0,22,0x22ffffff));
        tab.setOnClickListener(v -> openPage(target));
        ImageView mark = icon(icon);
        mark.setImageTintList(ColorStateList.valueOf(color));
        if (active) mark.setBackground(shape((accentColor() & 0xffffff) | 0x22_00_00_00,0,16));
        tab.addView(mark, new LinearLayout.LayoutParams(dp(56),dp(32)));
        TextView caption = label(name,12,color,MEDIUM);
        caption.setGravity(Gravity.CENTER);
        caption.setMaxLines(1);
        caption.setAutoSizeTextTypeUniformWithConfiguration(9,12,1,TypedValue.COMPLEX_UNIT_SP);
        tab.addView(caption, new LinearLayout.LayoutParams(MATCH,dp(21)));
        nav.addView(tab, new LinearLayout.LayoutParams(0,WRAP,1));
    }

    private void addClockHeader(boolean home) {
        LinearLayout header = row();
        TextView title = label(alarmClock.isElarm() ? R.string.elarm : R.string.brand, 26, CREAM, MEDIUM);
        title.setLetterSpacing(-.035f);
        title.setOnClickListener(v -> openPage(Page.ABOUT));
        title.setMinimumHeight(dp(48));
        title.setGravity(Gravity.CENTER_VERTICAL);
        header.addView(title, new LinearLayout.LayoutParams(0,WRAP,1));
        header.addView(iconButton(R.drawable.ui_gear, R.string.settings, view -> openPage(Page.SETTINGS)),
                new LinearLayout.LayoutParams(dp(48),dp(48)));
        content.addView(header, marginTop(8));
    }

    private void renderClockTool() {
        addClockHeader(false);
        switch (page) {
            case WORLD -> content.addView(new WorldClockView(this), marginTop(12));
            case STOPWATCH -> timeTools.showStopwatch(content);
            case TIMER -> timeTools.showTimer(content);
            default -> { }
        }
    }

    private void renderHome() {
        addClockHeader(true);
        FrameLayout scene = new FrameLayout(this);
        scene.setBackground(shape(CARD,0,28));
        scene.setClipToOutline(true);
        scene.addView(new Horizon(this, cloudMode(), false), new FrameLayout.LayoutParams(MATCH,MATCH));
        LinearLayout info = column();
        info.setGravity(Gravity.CENTER_VERTICAL);
        info.setPadding(dp(21), dp(18), dp(12), dp(18));
        nextTitle = label("", 12, accentColor(), MEDIUM);
        nextTitle.setLetterSpacing(.11f);
        nextClock = label("", 47, CREAM, MEDIUM);
        nextClock.setLetterSpacing(-.045f);
        nextClock.setSingleLine();
        nextClock.setAutoSizeTextTypeUniformWithConfiguration(19,49,1,TypedValue.COMPLEX_UNIT_SP);
        nextClock.setGravity(Gravity.CENTER_VERTICAL);
        nextHint = label("", 15, CREAM, Typeface.DEFAULT);
        info.addView(nextTitle);
        info.addView(nextClock, new LinearLayout.LayoutParams(MATCH,dp(63)));
        info.addView(nextHint);
        info.setMinimumHeight(dp(168));
        scene.addView(info, new FrameLayout.LayoutParams(MATCH,WRAP));
        content.addView(scene, marginTop(14));

        LinearLayout actions = row();
        TextView heading = label(R.string.alarms, 24, CREAM, MEDIUM);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        actions.addView(heading, new LinearLayout.LayoutParams(0, WRAP, 1));
        Button add = button("+  Add alarm", true);
        add.setContentDescription(getString(R.string.add_alarm));
        add.setOnClickListener(view -> openEditor(0, 7, 0, true));
        actions.addView(add, new LinearLayout.LayoutParams(WRAP, WRAP));
        content.addView(actions, marginTop(24));
        alarmList = column();
        content.addView(alarmList, marginTop(12));
        renderAlarmList();
    }

    private void refreshNext() {
        if (nextClock == null) return;
        boolean silent = alarmClock.isElarm();
        long next = alarmClock.nextAlarmAt();
        if (silent || next <= 0) {
            nextTitle.setText(silent ? "ELARM" : "NEXT ALARM");
            nextClock.setText(silent ? "Silent" : "None set");
            nextHint.setText(silent ? "Resume in Settings" : "Enjoy the quiet.");
            return;
        }
        long now = System.currentTimeMillis();
        boolean today = android.text.format.DateUtils.isToday(next);
        nextTitle.setText(next == alarmClock.nextSnoozeAt() ? "SNOOZED UNTIL" : "NEXT ALARM");
        nextClock.setText(DateFormat.getTimeFormat(this).format(new java.util.Date(next)));
        long minutes = Math.max(0, (next-now+59_999L)/60_000L);
        String wait = minutes == 0 ? "less than 1 min" :
                (minutes >= 60 ? minutes/60 + " hr " : "") + (minutes%60 > 0 ? minutes%60 + " min" : "");
        nextHint.setText((today ? "Today" : "Tomorrow") + " · in " + wait.trim());
    }

    private void renderAlarmList() {
        if (alarmList == null) return;
        alarmList.removeAllViews();
        refreshNext();
        List<AlarmClock.Alarm> alarms = alarmClock.alarms();
        boolean enabled = !alarmClock.isElarm() && alarms.stream().anyMatch(alarm -> alarm.enabled);
        if (enabled && !alarmClock.canSchedule()) {
            alarmList.addView(accessCard(R.string.allow_exact_title, R.string.allow_exact_hint,
                    R.string.allow_exact, this::openExactAlarmSettings));
        } else if (enabled && !alarmClock.canHeadsUp()) {
            alarmList.addView(accessCard(R.string.alert_title, R.string.alert_hint,
                    R.string.allow_notifications, this::openAlarmChannel));
        } else if (enabled && Build.VERSION.SDK_INT >= 34 && !alarmClock.canUseFullScreenIntent()) {
            alarmList.addView(accessCard(R.string.lock_screen_setting, R.string.full_screen_help,
                    R.string.review_access, () -> startActivity(systemSettings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT))));
        } else if (enabled && getSystemService(AudioManager.class).getStreamVolume(AudioManager.STREAM_ALARM) == 0) {
            alarmList.addView(accessCard(R.string.quiet_alarm, R.string.quiet_help,
                    R.string.adjust_volume, () -> openPage(Page.SETTINGS)));
        }
        if (alarms.isEmpty()) alarmList.addView(emptyState(), full());
        for (AlarmClock.Alarm alarm : alarms) {
            LinearLayout.LayoutParams params = full();
            if (alarmList.getChildCount() > 0) params.topMargin = dp(8);
            alarmList.addView(alarmCard(alarm), params);
        }
    }

    private View emptyState() {
        LinearLayout note = column();
        note.setGravity(Gravity.CENTER);
        note.setPadding(dp(12), dp(32), dp(12), dp(8));
        if (!alarmClock.isElarm()) {
            TextView question = label(R.string.premise,18,CREAM,SERIF);
            note.addView(question);
            TextView answer = label(R.string.premise_answer,18,accentColor(),SERIF_ITALIC);
            note.addView(answer);
            note.addView(label("10₇ : 00   =   " + decimalTime(7,0),14,MUTED,MEDIUM),new LinearLayout.LayoutParams(WRAP,dp(40)));
        }
        return note;
    }

    private View alarmCard(AlarmClock.Alarm alarm) {
        LinearLayout card = row();
        card.setPadding(dp(5), 0, dp(16), 0);
        card.setBackground(shape(alarm.enabled ? CARD : 0xff161a2d, 0, 22));
        String time = decimalTime(alarm.hour, alarm.minute);
        LinearLayout tap = column();
        tap.setPadding(dp(13), dp(12), dp(6), dp(12));
        tap.setBackground(pressable(0, 0, 18, 0x20ffffff));
        TextView display = label(time, 34, alarm.enabled ? CREAM : 0xff969bb5, MEDIUM);
        display.setLetterSpacing(-.035f);
        tap.addView(display);
        String radix = baseDigits(alarm.hour) + " : " + baseDigits(alarm.minute);
        tap.addView(label(getString(R.string.daily_time, radix), 13, MUTED, Typeface.DEFAULT), marginTop(2));
        String description = getString(R.string.edit_time, time);
        if (alarm.enabled && alarm.snoozedUntil > System.currentTimeMillis()) {
            ZonedDateTime until = Instant.ofEpochMilli(alarm.snoozedUntil).atZone(ZoneId.systemDefault());
            String snooze = getString(R.string.snoozed_until, decimalTime(until.getHour(), until.getMinute()));
            tap.addView(label(snooze, 13, accentColor(), Typeface.DEFAULT), marginTop(2));
            description += ". " + snooze;
        }
        tap.setContentDescription(description);
        tap.setFocusable(true);
        tap.setOnClickListener(view -> openEditor(alarm.id, alarm.hour, alarm.minute, alarm.enabled));
        card.addView(tap, new LinearLayout.LayoutParams(0, WRAP, 1));

        Switch on = toggle(alarm.enabled);
        on.setMinimumHeight(dp(48));
        on.setMinimumWidth(dp(48));
        on.setContentDescription(getString(R.string.alarm_switch, time));
        on.setOnCheckedChangeListener((control, checked) -> {
            alarmClock.save(alarm.id, alarm.hour, alarm.minute, checked);
            renderAlarmList();
            if (checked) requestInitialNotifications();
        });
        card.addView(on, new LinearLayout.LayoutParams(WRAP, WRAP));
        if (alarm.enabled && alarm.snoozedUntil > System.currentTimeMillis()) {
            LinearLayout group = column();
            group.addView(card, full());
            Button cancel = button("Cancel snooze", false);
            cancel.setOnClickListener(v -> {
                alarmClock.cancelSnooze(alarm.id, alarm.snoozedUntil);
                renderAlarmList();
            });
            group.addView(cancel, marginTop(4));
            return group;
        }
        return card;
    }

    private void openEditor(int id, int hour, int minute, boolean enabled) {
        editingId = id;
        editingEnabled = enabled;
        LinearLayout form = column();
        form.setPadding(dp(24), dp(8), dp(24), dp(16));
        timePicker = new TimePicker(this);
        timePicker.setIs24HourView(DateFormat.is24HourFormat(this));
        timePicker.setHour(hour);
        timePicker.setMinute(minute);
        form.setPadding(0,0,0,dp(8));
        form.addView(timePicker, full());
        if (!alarmClock.isElarm()) {
            TextView preview = label(editorPreview(), 17, accentColor(), MEDIUM);
            preview.setGravity(Gravity.CENTER);
            preview.setAccessibilityLiveRegion(View.ACCESSIBILITY_LIVE_REGION_POLITE);
            timePicker.setOnTimeChangedListener((widget,h,m) -> preview.setText(editorPreview()));
            form.addView(preview, marginTop(6));
            LinearLayout bases = row();
            bases.setPadding(dp(12),dp(8),dp(12),0);
            for (boolean hours : new boolean[] {true,false}) {
                Button choose = button(hours ? "Hour base" : "Minute base", false);
                choose.setOnClickListener(v -> chooseBase(hours));
                LinearLayout.LayoutParams part = new LinearLayout.LayoutParams(0,WRAP,1);
                part.setMargins(dp(4),0,dp(4),0);
                bases.addView(choose, part);
            }
            form.addView(bases, full());
        }

        ScrollView body = new ScrollView(this);
        body.addView(form, new ScrollView.LayoutParams(MATCH, WRAP));
        AlertDialog.Builder dialog = new AlertDialog.Builder(this)
                .setTitle(id == 0 ? R.string.add_alarm : R.string.edit_alarm)
                .setView(body)
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.save_alarm, (view, action) -> {
                    timePicker.clearFocus();
                    alarmClock.save(id, timePicker.getHour(), timePicker.getMinute(), enabled);
                    renderAlarmList();
                    if (enabled) requestInitialNotifications();
                });
        if (id != 0) dialog.setNeutralButton(R.string.delete_alarm, (view, action) -> confirmDelete(id, hour, minute));

        editor = dialog.create();
        editor.setOnDismissListener(view -> editor = null);
        editor.show();
    }

    private void chooseBase(boolean hours) {
        String[] choices = new String[hours ? 24 : 60];
        choices[0] = getString(R.string.zero_choice);
        choices[1] = "Literal one · 01";
        for (int base = 2; base < choices.length; base++) {
            choices[base] = getString(R.string.base_choice, base, baseDigits(base));
        }
        showSecondary(new AlertDialog.Builder(this)
                .setTitle(hours ? R.string.hour_base : R.string.minute_base)
                .setSingleChoiceItems(choices, hours ? timePicker.getHour() : timePicker.getMinute(), (dialog, selected) -> {
                    if (hours) timePicker.setHour(selected);
                    else timePicker.setMinute(selected);
                    dialog.dismiss();
                })
                .setNegativeButton(android.R.string.cancel, null));
    }

    private void showSecondary(AlertDialog.Builder builder) {
        secondaryDialog = builder.create();
        secondaryDialog.setOnDismissListener(dialog -> secondaryDialog = null);
        secondaryDialog.show();
    }

    private String editorPreview() {
        int h = timePicker.getHour(), m = timePicker.getMinute();
        return baseDigits(h) + " : " + baseDigits(m) + "   ·   Every day";
    }

    private void confirmDelete(int id, int hour, int minute) {
        showSecondary(new AlertDialog.Builder(this)
                .setMessage(getString(R.string.delete_alarm_prompt, decimalTime(hour, minute)))
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton(R.string.delete_alarm, (view, action) -> {
                    alarmClock.delete(id);
                    renderAlarmList();
                }));
    }

    private void renderSettings() {
        boolean elarm = alarmClock.isElarm();
        if (elarm && page == Page.ADVANCED) page = Page.SETTINGS;
        LinearLayout header = row();
        header.addView(iconButton(R.drawable.ui_back, R.string.back, view -> navigateBack()),
                new LinearLayout.LayoutParams(dp(48), dp(48)));
        int titleLabel = switch (page) {
            case ADVANCED -> R.string.advanced;
            case ABOUT -> R.string.about_ten;
            default -> R.string.settings;
        };
        TextView heading = label(titleLabel, 29, CREAM, SERIF);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        LinearLayout.LayoutParams title = new LinearLayout.LayoutParams(0, WRAP, 1);
        title.setMarginStart(dp(12));
        header.addView(heading, title);
        content.addView(header, full());
        if (page == Page.ABOUT) {
            TextView chineseTitle = label(R.string.title_shi, 26, accentColor(), SERIF);
            chineseTitle.setTextLocale(Locale.TRADITIONAL_CHINESE);
            chineseTitle.setLetterSpacing(.12f);
            content.addView(chineseTitle, marginTop(16));
            content.addView(label(R.string.premise, 21, CREAM, SERIF), marginTop(10));
            content.addView(label(R.string.base_one, 15, MUTED, SERIF_ITALIC), marginTop(4));
            content.addView(label(R.string.premise_answer, 16, accentColor(), SERIF_ITALIC), marginTop(4));
            ImageView hourglass = new ImageView(this);
            hourglass.setImageResource(R.drawable.hourglass);
            hourglass.setContentDescription(getString(R.string.about_hourglass));
            hourglass.setAdjustViewBounds(true);
            hourglass.setBackground(shape(CARD, 0, 16));
            hourglass.setClipToOutline(true);
            content.addView(hourglass, marginTop(16));
            content.addView(label(R.string.sleepy, 16, MUTED, SERIF_ITALIC), marginTop(18));
            if (cloudMode()) content.addView(label(R.string.languages, 16, MUTED, SERIF_ITALIC), marginTop(14));
            return;
        }
        if (page == Page.ADVANCED) {
            content.addView(accessCard(R.string.advanced_hint, R.string.correction_promises,
                    R.string.correction, this::beginCorrection), marginTop(18));
            return;
        }

        Switch mode = toggle(elarm);
        mode.setOnCheckedChangeListener((view, enabled) -> {
            if (enabled) {
                view.setChecked(false);
                showSecondary(new AlertDialog.Builder(this)
                        .setTitle(R.string.elarm)
                        .setMessage(R.string.elarm_warning)
                        .setNegativeButton(android.R.string.cancel, null)
                        .setPositiveButton(R.string.enable_elarm, (dialog, action) -> changeElarm(true)));
            } else {
                changeElarm(false);
            }
        });
        content.addView(volumePanel(), marginTop(16));
        content.addView(settingsRow(R.string.mo_sleep, snoozeDuration(alarmClock.snoozeMinutes()),
                this::chooseSnooze), marginTop(8));
        content.addView(settingsRow(R.string.volume_keys, keyActionName(), this::chooseKeys), marginTop(8));
        content.addView(settingsSwitch(R.string.elarm, R.string.elarm_hint, mode), marginTop(8));
        content.addView(settingsRow(R.string.appearance, getString(cloudMode() ? R.string.cloud_appearance : R.string.ember_appearance),
                this::chooseAppearance), marginTop(8));
        if (!elarm) {
            content.addView(settingsRow(R.string.notification_setting, alarmClock.canHeadsUp() ? getString(R.string.notification_setting_hint) : "Allow pop-up alerts for quick controls",
                    this::openAlarmChannel), marginTop(8));
            content.addView(settingsRow(R.string.yhwh_message_settings, getString(R.string.yhwh_message_settings_hint),
                    this::openMessageSettings), marginTop(8));
            if (Build.VERSION.SDK_INT >= 34) {
                content.addView(settingsRow(R.string.lock_screen_setting, alarmClock.canUseFullScreenIntent() ? "Allowed" : "Allow a full-screen alarm when locked",
                        () -> startActivity(systemSettings(Settings.ACTION_MANAGE_APP_USE_FULL_SCREEN_INTENT))), marginTop(8));
            }
            content.addView(settingsRow(R.string.advanced, getString(R.string.advanced_hint),
                    () -> openPage(Page.ADVANCED)), marginTop(8));
        }
        content.addView(settingsRow(R.string.about_ten, "", () -> openPage(Page.ABOUT)), marginTop(8));
    }

    private View volumePanel() {
        LinearLayout panel = column();
        panel.setBackground(shape(CARD,0,22));
        panel.setPadding(dp(16),dp(15),dp(16),dp(4));
        AudioManager audio = getSystemService(AudioManager.class);
        int stream = AudioManager.STREAM_ALARM;
        TextView readout = label("",17,CREAM,MEDIUM);
        panel.addView(readout);
        SeekBar volume = new SeekBar(this);
        volume.setContentDescription("Alarm volume");
        volume.setMax(audio.getStreamMaxVolume(stream));
        if (Build.VERSION.SDK_INT >= 28) volume.setMin(audio.getStreamMinVolume(stream));
        volume.setProgress(audio.getStreamVolume(stream));
        volume.setEnabled(!audio.isVolumeFixed());
        Runnable update = () -> readout.setText("Alarm volume   ·   " +
                Math.round(100f * volume.getProgress() / Math.max(1, volume.getMax())) + "%");
        update.run();
        volume.setOnSeekBarChangeListener(new SeekBar.OnSeekBarChangeListener() {
            public void onStartTrackingTouch(SeekBar bar) {}
            public void onStopTrackingTouch(SeekBar bar) {}
            public void onProgressChanged(SeekBar bar, int progress, boolean user) {
                if (user) {
                    try { audio.setStreamVolume(stream, progress, 0); }
                    catch (SecurityException denied) {
                        Toast.makeText(MainActivity.this, "Use Android sound settings to change alarm volume.", Toast.LENGTH_SHORT).show();
                    }
                    bar.setProgress(audio.getStreamVolume(stream));
                }
                update.run();
            }
        });
        panel.addView(volume, new LinearLayout.LayoutParams(MATCH, dp(48)));
        return panel;
    }

    private int keyAction() {
        int choice = appearance.getInt(VOLUME,SNOOZE);
        return choice == SNOOZE && alarmClock.snoozeMinutes() == 0 ? VOLUME_ONLY : choice;
    }

    private String keyActionName() {
        return switch (keyAction()) {
            case SNOOZE -> "Snooze";
            case STOP -> "Stop alarm";
            default -> "Change alarm volume";
        };
    }

    private void chooseKeys() {
        boolean canSnooze = alarmClock.snoozeMinutes() != 0;
        String[] choices = canSnooze ? new String[]{"Snooze","Stop alarm","Change alarm volume"}
                : new String[]{"Stop alarm","Change alarm volume"};
        int start = canSnooze ? 0 : 1;
        showSecondary(new AlertDialog.Builder(this)
                .setTitle(R.string.volume_keys)
                .setSingleChoiceItems(choices, keyAction() - start, (dialog, which) -> {
                    appearance.edit().putInt(VOLUME, which + start).apply();
                    dialog.dismiss();
                    renderPage();
                })
                .setNegativeButton(android.R.string.cancel,null));
    }

    private void chooseAppearance() {
        String[] choices = { getString(R.string.ember_appearance), getString(R.string.cloud_appearance) };
        showSecondary(new AlertDialog.Builder(this)
            .setTitle(R.string.appearance)
            .setSingleChoiceItems(choices, cloudMode() ? 1 : 0, (dialog, index) -> {
                appearance.edit().putBoolean(SHI, index == 1).apply();
                dialog.dismiss();
                renderPage();
            })
            .setNegativeButton(android.R.string.cancel, null));
    }

    private void changeElarm(boolean enabled) {
        alarmClock.setElarm(enabled);
        openPage(Page.SETTINGS);
    }

    private String snoozeDuration(int minutes) {
        return minutes == 0 ? getString(R.string.snooze_off)
                : getResources().getQuantityString(R.plurals.snooze_duration, minutes, minutes);
    }

    private void chooseSnooze() {
        int current = alarmClock.snoozeMinutes();
        int selected = -1;
        String[] choices = new String[SNOOZE_DURATIONS.length];
        for (int index = 0; index < choices.length; index++) {
            int duration = SNOOZE_DURATIONS[index];
            choices[index] = snoozeDuration(duration);
            if (current == duration) selected = index;
        }
        showSecondary(new AlertDialog.Builder(this)
                .setTitle(R.string.mo_sleep)
                .setSingleChoiceItems(choices, selected, (dialog, index) -> {
                    alarmClock.setSnoozeMinutes(SNOOZE_DURATIONS[index]);
                    dialog.dismiss();
                    renderPage();
                })
                .setNegativeButton(android.R.string.cancel, null));
    }

    private View settingsSwitch(int title, int hint, Switch control) {
        LinearLayout row = row();
        row.setPadding(dp(16), dp(12), dp(16), dp(12));
        row.setBackground(shape(CARD, BORDER, 18));
        row.addView(settingsCopy(title, getString(hint)), new LinearLayout.LayoutParams(0, WRAP, 1));
        control.setMinHeight(dp(48));
        control.setContentDescription(getString(title));
        row.addView(control, new LinearLayout.LayoutParams(WRAP, WRAP));
        return row;
    }

    private View settingsRow(int title, String hint, Runnable open) {
        LinearLayout row = row();
        row.setPadding(dp(16), dp(14), dp(16), dp(14));
        row.setBackground(pressable(CARD, BORDER, 18, 0x25ffffff));
        row.setFocusable(true);
        row.setOnClickListener(view -> open.run());
        row.addView(settingsCopy(title, hint), new LinearLayout.LayoutParams(0, WRAP, 1));
        TextView arrow = label("›", 27, accentColor(), Typeface.DEFAULT);
        arrow.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        row.addView(arrow);
        return row;
    }

    private LinearLayout settingsCopy(int title, String hint) {
        LinearLayout copy = column();
        copy.addView(label(title, 17, CREAM, MEDIUM));
        if (!hint.isEmpty()) copy.addView(label(hint, 14, MUTED, Typeface.DEFAULT), marginTop(4));
        return copy;
    }

    private View accessCard(int title, int hint, int cta, Runnable action) {
        LinearLayout card = settingsCopy(title, getString(hint));
        card.setPadding(dp(16), dp(14), dp(16), dp(14));
        card.setBackground(shape(CARD, BORDER, 18));
        Button button = button(cta, false);
        button.setOnClickListener(view -> action.run());
        card.addView(button, marginTop(10));
        return card;
    }

    private void renderRinging() {
        final long occurrence = ringingAt;
        int minutes = alarmClock.snoozeMinutes();
        int height = getResources().getConfiguration().screenHeightDp;
        boolean compact = height < 510;
        LinearLayout ring = column();
        ring.setGravity(Gravity.CENTER_HORIZONTAL);
        ring.setPadding(0,compact ? 0 : dp(15),0,0);
        if (!compact) {
            ring.addView(new Horizon(this, cloudMode(), true),
                    new LinearLayout.LayoutParams(MATCH,dp(Math.min(240,height/4))));
        }
        TextView wake = label(R.string.ringing, compact ? 18 : 24, accentColor(), MEDIUM);
        wake.setGravity(Gravity.CENTER);
        if (Build.VERSION.SDK_INT >= 28) wake.setAccessibilityHeading(true);
        ring.addView(wake, marginTop(compact ? 0 : 10));
        TextClock clock = new TextClock(this);
        clock.setFormat12Hour("h:mm a");
        clock.setFormat24Hour("HH:mm");
        clock.setTextColor(CREAM);
        clock.setTypeface(MEDIUM);
        clock.setLetterSpacing(-.055f);
        clock.setGravity(Gravity.CENTER);
        clock.setAutoSizeTextTypeUniformWithConfiguration(28,82,1,TypedValue.COMPLEX_UNIT_SP);
        clock.setSingleLine();
        ring.addView(clock,new LinearLayout.LayoutParams(MATCH,dp(compact ? 62 : 116)));
        if (!compact) {
            TextView date = label(DateFormat.format("EEEE, MMMM d",System.currentTimeMillis()).toString(),
                    18,MUTED,Typeface.DEFAULT);
            date.setGravity(Gravity.CENTER);
            ring.addView(date, full());
        }
        Button stop = ringButton("Stop",true,compact);
        stop.setOnClickListener(v -> respond(occurrence,false));
        ring.addView(stop,marginTop(compact ? 8 : Math.max(22,Math.min(92,height/14))));
        if (minutes > 0) {
            Button snooze = ringButton("Snooze · " + minutes + " min",false,compact);
            snooze.setOnClickListener(v -> respond(occurrence,true));
            ring.addView(snooze,marginTop(compact ? 8 : 16));
        }
        TextView hint = label("Volume keys · " + keyActionName(),14,MUTED,Typeface.DEFAULT);
        hint.setGravity(Gravity.CENTER);
        ring.addView(hint,marginTop(compact ? 8 : 20));
        content.addView(ring,full());
    }

    private Button ringButton(String text, boolean primary, boolean compact) {
        Button button = button(text,primary);
        button.setTextSize(compact ? 19 : 24);
        button.setMinHeight(dp(compact ? 56 : 82));
        button.setMinimumHeight(dp(compact ? 56 : 82));
        button.setBackground(pressable(primary ? accentColor() : 0xff292f4a,0,48,0x35ffffff));
        return button;
    }

    private void respond(long occurrence, boolean snooze) {
        if (occurrence == 0 || alarmClock.ringingAt() != occurrence) return;
        if (snooze) {
            if (alarmClock.snooze(occurrence)) {
                Toast.makeText(this, getString(R.string.snoozed_until,
                        DateFormat.getTimeFormat(this).format(new java.util.Date(alarmClock.nextSnoozeAt()))),
                        Toast.LENGTH_SHORT).show();
            } else if (alarmClock.ringingAt() == occurrence) {
                Toast.makeText(this,R.string.snooze_failed,Toast.LENGTH_SHORT).show();
            }
        } else alarmClock.dismiss(occurrence);
        syncRinging();
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        if (key == KeyEvent.KEYCODE_VOLUME_DOWN || key == KeyEvent.KEYCODE_VOLUME_UP) {
            if (heldVolumeKey == key) {
                if (event.getAction() == KeyEvent.ACTION_UP) heldVolumeKey = 0;
                return true;
            }
            if (ringingAt != 0 && event.getAction() == KeyEvent.ACTION_DOWN &&
                    event.getRepeatCount() == 0 && keyAction() != VOLUME_ONLY) {
                heldVolumeKey = key;
                respond(ringingAt,keyAction() == SNOOZE);
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    private void openAlarmChannel() {
        if (missingRuntimeNotificationPermission() ||
                !getSystemService(android.app.NotificationManager.class).areNotificationsEnabled()) {
            offerNotifications();
        } else {
            startActivity(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
                    .putExtra(Settings.EXTRA_CHANNEL_ID, AlarmClock.RING_CHANNEL));
        }
    }

    private void openExactAlarmSettings() {
        if (Build.VERSION.SDK_INT >= 31) startActivity(systemSettings(Settings.ACTION_REQUEST_SCHEDULE_EXACT_ALARM));
    }

    private Intent systemSettings(String action) {
        return new Intent(action, Uri.fromParts("package", getPackageName(), null));
    }

    private boolean missingRuntimeNotificationPermission() {
        return Build.VERSION.SDK_INT >= 33
                && checkSelfPermission(Manifest.permission.POST_NOTIFICATIONS) != PackageManager.PERMISSION_GRANTED;
    }

    private boolean canPromptNotifications() {
        return Build.VERSION.SDK_INT >= 33 && missingRuntimeNotificationPermission()
                && (!appearance.getBoolean(ASKED_NOTIFICATIONS, false)
                    || shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS));
    }

    private void requestInitialNotifications() {
        if (!alarmClock.isElarm() && missingRuntimeNotificationPermission()
                && !appearance.getBoolean(ASKED_NOTIFICATIONS, false)) {
            requestNotificationPermission(ASK_NOTIFICATIONS);
        }
    }

    private void offerNotifications() {
        if (canPromptNotifications()) {
            requestNotificationPermission(ASK_NOTIFICATIONS);
        } else {
            startActivity(new Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS)
                    .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName()));
        }
    }

    private void openMessageSettings() {
        if (missingRuntimeNotificationPermission()) {
            offerNotifications();
            return;
        }
        startActivity(new Intent(Settings.ACTION_CHANNEL_NOTIFICATION_SETTINGS)
            .putExtra(Settings.EXTRA_APP_PACKAGE, getPackageName())
            .putExtra(Settings.EXTRA_CHANNEL_ID, YhwhMessages.CHANNEL_ID));
    }

    private void requestNotificationPermission(int request) {
        if (Build.VERSION.SDK_INT < 33) return;
        appearance.edit().putBoolean(ASKED_NOTIFICATIONS, true).apply();
        requestPermissions(new String[] { Manifest.permission.POST_NOTIFICATIONS }, request);
    }

    private void beginCorrection() {
        showSecondary(new AlertDialog.Builder(this)
                .setTitle("Turn off every alarm?")
                .setMessage("Correcting YHWH’s math turns off your alarms. You can already choose any time, including 1:01.")
                .setNegativeButton(android.R.string.cancel, null)
                .setPositiveButton("Correct him", (dialog, which) -> {
                    if (canPromptNotifications()) requestNotificationPermission(ASK_CORRECTION_NOTIFICATION);
                    else correctMath();
                }));
    }

    private void correctMath() {
        if (alarmClock.isElarm()) return;
        alarmClock.correctMath();
        openPage(Page.ALARMS);
        if (alarmClock.canNotifyMath()) {
            Toast.makeText(this, R.string.correction_result, Toast.LENGTH_SHORT).show();
        } else {
            showSecondary(new AlertDialog.Builder(this)
                    .setTitle(R.string.correction_result)
                    .setMessage(AlarmClock.MATH_REBUKE)
                    .setPositiveButton(android.R.string.ok, null));
        }
    }

    @Override public void onRequestPermissionsResult(int request, String[] permissions, int[] results) {
        super.onRequestPermissionsResult(request, permissions, results);
        alarmClock.rescheduleMessages();
        if (request == ASK_CORRECTION_NOTIFICATION) correctMath();
        else if (request == ASK_NOTIFICATIONS) renderAlarmList();
    }

    private String decimalTime(int hour, int minute) {
        java.util.Calendar local = java.util.Calendar.getInstance();
        local.set(2000, java.util.Calendar.JANUARY, 15, hour, minute);
        return DateFormat.getTimeFormat(this).format(local.getTime());
    }

    private static String baseDigits(int value) {
        if (value == 0) return "00";
        if (value == 1) return "01";
        StringBuilder result = new StringBuilder("10");
        if (value >= 10) result.append(SUBSCRIPTS.charAt(value / 10));
        return result.append(SUBSCRIPTS.charAt(value % 10)).toString();
    }

    private int dp(float amount) {
        return Math.round(amount * getResources().getDisplayMetrics().density);
    }

    private GradientDrawable shape(int fill, int stroke, int corners) {
        GradientDrawable background = new GradientDrawable();
        background.setColor(fill);
        if (stroke != 0) background.setStroke(dp(1), stroke);
        background.setCornerRadius(dp(corners));
        return background;
    }

    private RippleDrawable pressable(int fill, int stroke, int corners, int ripple) {
        return new RippleDrawable(ColorStateList.valueOf(ripple), shape(fill, stroke, corners),
                shape(0xffffffff, 0, corners));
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

    private LinearLayout.LayoutParams full() {
        return new LinearLayout.LayoutParams(MATCH, WRAP);
    }

    private LinearLayout.LayoutParams marginTop(int margin) {
        LinearLayout.LayoutParams params = full();
        params.topMargin = dp(margin);
        return params;
    }

    private TextView label(int text, float size, int color, Typeface typeface) {
        return label(getString(text), size, color, typeface);
    }

    private TextView label(String text, float size, int color, Typeface typeface) {
        TextView label = new TextView(this);
        label.setText(text);
        label.setTextSize(size);
        label.setTextColor(color);
        label.setTypeface(typeface);
        return label;
    }

    private ImageView icon(int resource) {
        ImageView view = new ImageView(this);
        view.setImageResource(resource);
        view.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        view.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
        return view;
    }

    private ImageButton iconButton(int resource, int description, View.OnClickListener click) {
        ImageButton view = new ImageButton(this);
        view.setImageResource(resource);
        view.setImageTintList(ColorStateList.valueOf(CREAM));
        view.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        view.setBackground(pressable(CARD, BORDER, 24, 0x25ffffff));
        view.setContentDescription(getString(description));
        view.setOnClickListener(click);
        return view;
    }

    private Button button(int text, boolean accent) {
        return button(getString(text), accent);
    }

    private Button button(String text, boolean accent) {
        Button button = new Button(this);
        button.setText(text);
        button.setAllCaps(false);
        button.setTypeface(MEDIUM);
        button.setTextSize(14);
        button.setTextColor(accent ? 0xff24180d : accentColor());
        button.setPadding(dp(15), 0, dp(15), 0);
        button.setMinWidth(0);
        button.setMinHeight(dp(48));
        button.setMinimumHeight(dp(48));
        button.setStateListAnimator(null);
        button.setBackground(pressable(accent ? accentColor() : 0xff262c46, accent ? 0 : BORDER, 24,
                accent ? 0x3024180d : 0x30ffffff));
        return button;
    }

    private Switch toggle(boolean checked) {
        Switch toggle = new Switch(this);
        toggle.setShowText(false);
        toggle.setChecked(checked);
        int[][] states = { { android.R.attr.state_checked }, { } };
        toggle.setThumbTintList(new ColorStateList(states, new int[] { accentColor(), 0xffb3b6d1 }));
        toggle.setTrackTintList(new ColorStateList(states, new int[] { cloudMode() ? 0xff446589 : 0xff896451, 0xff404761 }));
        return toggle;
    }
}
