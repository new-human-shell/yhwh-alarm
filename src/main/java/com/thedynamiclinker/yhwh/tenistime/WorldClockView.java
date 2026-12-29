package com.thedynamiclinker.yhwh.tenistime;

import android.content.Context;
import android.content.SharedPreferences;
import android.content.res.ColorStateList;
import android.graphics.Canvas;
import android.graphics.LinearGradient;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.graphics.Shader;
import android.graphics.Typeface;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.RippleDrawable;
import android.graphics.drawable.StateListDrawable;
import android.os.Build;
import android.util.Log;
import android.util.StateSet;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewConfiguration;
import android.widget.LinearLayout;
import android.widget.TextView;

import org.json.JSONArray;
import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

final class WorldClockView extends LinearLayout {
    private static final int CREAM = 0xfffaf6f1;
    private static final int MUTED = 0xffb3b6d1;
    private static final int CARD = 0xff1b2035;
    private static final int BORDER = 0xff30364f;
    private static final Typeface MEDIUM = Typeface.create("sans-serif-medium", Typeface.NORMAL);
    private static final City LOCAL = new City("Your time", "", 0, 0);
    private static final List<City> CITIES = Arrays.asList(
            new City("Honolulu", "Pacific/Honolulu", -157.86f, 21.31f),
            new City("Anchorage", "America/Anchorage", -149.90f, 61.22f),
            new City("Los Angeles", "America/Los_Angeles", -118.24f, 34.05f),
            new City("Denver", "America/Denver", -104.99f, 39.74f),
            new City("Mexico City", "America/Mexico_City", -99.13f, 19.43f),
            new City("Chicago", "America/Chicago", -87.63f, 41.88f),
            new City("Lima", "America/Lima", -77.04f, -12.05f),
            new City("New York", "America/New_York", -74.01f, 40.71f),
            new City("St. John’s", "America/St_Johns", -52.71f, 47.56f),
            new City("São Paulo", "America/Sao_Paulo", -46.63f, -23.55f),
            new City("Reykjavík", "Atlantic/Reykjavik", -21.94f, 64.15f),
            new City("London", "Europe/London", -0.13f, 51.51f),
            new City("Lagos", "Africa/Lagos", 3.38f, 6.52f),
            new City("Berlin", "Europe/Berlin", 13.41f, 52.52f),
            new City("Cape Town", "Africa/Johannesburg", 18.42f, -33.92f),
            new City("Cairo", "Africa/Cairo", 31.24f, 30.04f),
            new City("Nairobi", "Africa/Nairobi", 36.82f, -1.29f),
            new City("Moscow", "Europe/Moscow", 37.62f, 55.76f),
            new City("Dubai", "Asia/Dubai", 55.27f, 25.20f),
            new City("New Delhi", "Asia/Kolkata", 77.21f, 28.61f),
            new City("Kathmandu", "Asia/Kathmandu", 85.32f, 27.72f),
            new City("Singapore", "Asia/Singapore", 103.82f, 1.35f),
            new City("Perth", "Australia/Perth", 115.86f, -31.95f),
            new City("Shanghai", "Asia/Shanghai", 121.47f, 31.23f),
            new City("Adelaide", "Australia/Adelaide", 138.60f, -34.93f),
            new City("Tokyo", "Asia/Tokyo", 139.69f, 35.68f),
            new City("Sydney", "Australia/Sydney", 151.21f, -33.87f),
            new City("Auckland", "Pacific/Auckland", 174.76f, -36.85f));

    private final DateTimeFormatter date = DateTimeFormatter.ofPattern("EEE, MMM d", Locale.getDefault());
    private final int accent;
    private final SharedPreferences preferences;
    private final ArrayList<CityRow> rows = new ArrayList<>();
    private final TextView heading;
    private final TextView notation;
    private final TextView detail;
    private final MapView map;
    private final Runnable tick = this::updateClock;
    private City selected;

    WorldClockView(MainActivity context) {
        super(context);
        accent = context.accentColor();
        setOrientation(VERTICAL);
        setLayoutDirection(LAYOUT_DIRECTION_LTR);
        preferences = context.getSharedPreferences("world_clock", Context.MODE_PRIVATE);
        String zone = preferences.getString("selected_zone", ZoneId.systemDefault().getId());
        selected = CITIES.stream().filter(city -> city.zone().equals(zone)).findFirst().orElse(LOCAL);

        TextView title = text(context.getString(R.string.world_tab), 32, CREAM, MEDIUM);
        if (Build.VERSION.SDK_INT >= 28) title.setAccessibilityHeading(true);
        add(title, 0);

        map = new MapView(context);
        add(map, 16);
        TextView mapHint = text(context.getString(R.string.world_map_hint), 13, MUTED, null);
        mapHint.setPadding(dp(4), 0, dp(4), 0);
        add(mapHint, 8);

        LinearLayout selectedCard = column();
        selectedCard.setPadding(dp(20), dp(16), dp(20), dp(18));
        selectedCard.setBackground(shape(CARD, BORDER, 22));
        heading = text("", 18, CREAM, MEDIUM);
        if (Build.VERSION.SDK_INT >= 28) heading.setAccessibilityHeading(true);
        selectedCard.addView(heading);
        notation = text("", 40, accent, MEDIUM);
        notation.setGravity(Gravity.CENTER_VERTICAL);
        notation.setMaxLines(1);
        notation.setAutoSizeTextTypeUniformWithConfiguration(16, 40, 1, TypedValue.COMPLEX_UNIT_SP);
        selectedCard.addView(notation, new LayoutParams(LayoutParams.MATCH_PARENT, dp(60)));
        detail = text("", 15, MUTED, null);
        selectedCard.addView(detail);
        add(selectedCard, 16);

        TextView legend = text(context.getString(R.string.world_base_hint), 13, MUTED, null);
        legend.setPadding(dp(4), 0, dp(4), 0);
        add(legend, 8);

        TextView citiesHeading = text(context.getString(R.string.world_cities), 20, CREAM, MEDIUM);
        if (Build.VERSION.SDK_INT >= 28) citiesHeading.setAccessibilityHeading(true);
        add(citiesHeading, 20);
        addCity(LOCAL);
        for (City city : CITIES) addCity(city);
        select(selected);
    }

    @Override protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        updateClock();
    }

    @Override protected void onWindowVisibilityChanged(int visibility) {
        super.onWindowVisibilityChanged(visibility);
        if (visibility == VISIBLE && isAttachedToWindow()) updateClock();
        else removeCallbacks(tick);
    }

    @Override protected void onDetachedFromWindow() {
        removeCallbacks(tick);
        super.onDetachedFromWindow();
    }

    private void select(City city) {
        selected = city;
        preferences.edit().putString("selected_zone", city.zone()).apply();
        heading.setText(cityName(city));
        for (CityRow row : rows) {
            row.view().setSelected(row.city().equals(city));
        }
        map.invalidate();
        updateClock();
    }

    private void updateClock() {
        removeCallbacks(tick);
        Instant now = Instant.now();
        ZoneId localZone = ZoneId.systemDefault();
        ZonedDateTime time = selected.at(now, localZone);
        String clock = WorldClockTime.decimal(time);
        notation.setText(WorldClockTime.notation(time));
        notation.setContentDescription(getContext().getString(R.string.world_notation_description,
                spokenField(time.getHour()), spokenField(time.getMinute())));
        detail.setText(getContext().getString(R.string.world_time_detail,
                clock, date.format(time), WorldClockTime.offset(time)));

        for (CityRow row : rows) {
            ZonedDateTime rowTime = row.city().at(now, localZone);
            String decimal = WorldClockTime.decimal(rowTime);
            row.clock().setText(decimal);
            row.notation().setText(WorldClockTime.notation(rowTime));
            row.offset().setText(WorldClockTime.offset(rowTime));
            row.view().setContentDescription(getContext().getString(R.string.world_city_description,
                    cityName(row.city()), decimal, date.format(rowTime)));
        }

        if (isAttachedToWindow() && getWindowVisibility() == VISIBLE) {
            postDelayed(tick, 60_000L - Math.floorMod(now.toEpochMilli(), 60_000L) + 20);
        }
    }

    private String spokenField(int value) {
        return value < 2 ? Integer.toString(value) : getContext().getString(R.string.world_base_field, value);
    }

    private String cityName(City city) {
        return city.equals(LOCAL) ? getContext().getString(R.string.world_your_time) : city.name();
    }

    private void addCity(City city) {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPadding(dp(18), dp(12), dp(18), dp(12));
        row.setMinimumHeight(dp(76));
        row.setFocusable(true);
        row.setOnClickListener(view -> select(city));
        StateListDrawable background = new StateListDrawable();
        int tint = (accent & 0x00ffffff) | 0x18000000;
        background.addState(new int[] { android.R.attr.state_selected }, shape(tint, accent, 22));
        background.addState(StateSet.WILD_CARD, shape(CARD, BORDER, 22));
        row.setBackground(new RippleDrawable(ColorStateList.valueOf(tint), background, null));

        LinearLayout place = column();
        TextView name = text(cityName(city), 17, CREAM, MEDIUM);
        TextView offset = text("", 13, MUTED, null);
        place.addView(name);
        place.addView(offset);
        row.addView(place, new LayoutParams(0, LayoutParams.WRAP_CONTENT, 1f));

        LinearLayout clocks = column();
        clocks.setGravity(Gravity.END);
        clocks.setPadding(dp(6), 0, 0, 0);
        TextView clock = text("", 21, CREAM, MEDIUM);
        TextView baseTime = text("", 14, accent, null);
        clocks.addView(clock);
        clocks.addView(baseTime);
        row.addView(clocks);
        place.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        clocks.setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
        rows.add(new CityRow(city, row, clock, baseTime, offset));
        add(row, 8);
    }

    private void add(View view, int topMargin) {
        LayoutParams params = new LayoutParams(LayoutParams.MATCH_PARENT, LayoutParams.WRAP_CONTENT);
        params.topMargin = dp(topMargin);
        addView(view, params);
    }

    private LinearLayout column() {
        LinearLayout column = new LinearLayout(getContext());
        column.setOrientation(VERTICAL);
        return column;
    }

    private TextView text(String value, int size, int color, Typeface typeface) {
        TextView view = new TextView(getContext());
        view.setText(value);
        view.setTextSize(size);
        view.setTextColor(color);
        view.setFontFeatureSettings("tnum");
        if (typeface != null) view.setTypeface(typeface);
        return view;
    }

    private GradientDrawable shape(int fill, int stroke, int radius) {
        GradientDrawable drawable = new GradientDrawable();
        drawable.setColor(fill);
        drawable.setStroke(dp(1), stroke);
        drawable.setCornerRadius(dp(radius));
        return drawable;
    }

    private int dp(float value) {
        return Math.round(value * getResources().getDisplayMetrics().density);
    }

    private record City(String name, String zone, float longitude, float latitude) {
        ZonedDateTime at(Instant instant, ZoneId localZone) {
            return instant.atZone(zone.isEmpty() ? localZone : ZoneId.of(zone));
        }
    }

    private record CityRow(City city, View view, TextView clock, TextView notation, TextView offset) {}

    private final class MapView extends View {
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final RectF projection = new RectF();
        private final RectF frame = new RectF();
        private final Path land = new Path();
        private final List<float[]> coastlines;
        private final int touchSlop;
        private LinearGradient ocean;
        private City pressed;
        private float downX;
        private float downY;

        MapView(Context context) {
            super(context);
            coastlines = readCoastlines(context);
            touchSlop = ViewConfiguration.get(context).getScaledTouchSlop();
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO);
        }

        @Override protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int width = MeasureSpec.getSize(widthMeasureSpec);
            int height = Math.max(dp(132), Math.round(width * 0.51f));
            setMeasuredDimension(width, resolveSize(height, heightMeasureSpec));
        }

        @Override protected void onSizeChanged(int width, int height, int oldWidth, int oldHeight) {
            int edge = dp(10);
            ocean = new LinearGradient(0, 0, width, height, 0xff232b49, 0xff151a30, Shader.TileMode.CLAMP);
            frame.set(dp(1), dp(1), width - dp(1), height - dp(1));
            projection.set(edge, edge, width - edge, height - edge);
            land.reset();
            land.setFillType(Path.FillType.EVEN_ODD);
            for (float[] outline : coastlines) {
                land.moveTo(x(outline[0]), y(outline[1]));
                for (int i = 2; i < outline.length; i += 2) {
                    land.lineTo(x(outline[i]), y(outline[i + 1]));
                }
                land.close();
            }
        }

        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            paint.setStyle(Paint.Style.FILL);
            paint.setShader(ocean);
            canvas.drawRoundRect(frame, dp(22), dp(22), paint);
            paint.setShader(null);

            canvas.save();
            canvas.clipRect(projection);
            paint.setStrokeWidth(dp(1));
            paint.setColor(0x18b3b6d1);
            for (int lon = -150; lon <= 150; lon += 30) {
                canvas.drawLine(x(lon), projection.top, x(lon), projection.bottom, paint);
            }
            for (int lat = -60; lat <= 60; lat += 30) {
                canvas.drawLine(projection.left, y(lat), projection.right, y(lat), paint);
            }
            paint.setColor(0xff424e77);
            canvas.drawPath(land, paint);
            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(0xff65739e);
            paint.setStrokeWidth(dp(1) * 0.6f);
            canvas.drawPath(land, paint);

            canvas.restore();
            for (City city : CITIES) if (!city.equals(selected)) dot(canvas, city, false);
            if (!selected.equals(LOCAL)) dot(canvas, selected, true);

            paint.setStyle(Paint.Style.STROKE);
            paint.setColor(BORDER);
            paint.setStrokeWidth(dp(1));
            canvas.drawRoundRect(frame, dp(22), dp(22), paint);
        }

        private void dot(Canvas canvas, City city, boolean active) {
            float x = x(city.longitude());
            float y = y(city.latitude());
            paint.setStyle(Paint.Style.FILL);
            if (active) {
                paint.setColor(accent);
                paint.setAlpha(70);
                canvas.drawCircle(x, y, dp(12), paint);
            }
            paint.setColor(0xff101322);
            canvas.drawCircle(x, y, dp(active ? 7 : 3.5f), paint);
            paint.setColor(active ? CREAM : accent);
            canvas.drawCircle(x, y, dp(active ? 4.5f : 2.25f), paint);
            if (active) {
                paint.setStyle(Paint.Style.STROKE);
                paint.setColor(accent);
                paint.setStrokeWidth(dp(2));
                canvas.drawCircle(x, y, dp(8), paint);
            }
        }

        private float x(float longitude) {
            return projection.left + (longitude + 180) * projection.width() / 360;
        }

        private float y(float latitude) {
            return projection.top + (84 - latitude) * projection.height() / 174;
        }

        private City nearest(float x, float y) {
            City nearest = null;
            double distance = dp(24);
            for (City city : CITIES) {
                double candidate = Math.hypot(x - x(city.longitude()), y - y(city.latitude()));
                if (candidate < distance) {
                    nearest = city;
                    distance = candidate;
                }
            }
            return nearest;
        }

        @Override public boolean onTouchEvent(MotionEvent event) {
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getX();
                    downY = event.getY();
                    pressed = nearest(downX, downY);
                    return pressed != null;
                case MotionEvent.ACTION_MOVE:
                    if (Math.hypot(event.getX() - downX, event.getY() - downY) > touchSlop) pressed = null;
                    return true;
                case MotionEvent.ACTION_UP:
                    performClick();
                    pressed = null;
                    return true;
                case MotionEvent.ACTION_CANCEL:
                    pressed = null;
                    return true;
                default:
                    return super.onTouchEvent(event);
            }
        }

        @Override public boolean performClick() {
            super.performClick();
            if (pressed == null) return false;
            select(pressed);
            return true;
        }
    }

    private static List<float[]> readCoastlines(Context context) {
        ArrayList<float[]> coastlines = new ArrayList<>();
        try (InputStream input = context.getResources().openRawResource(R.raw.world_land);
                ByteArrayOutputStream bytes = new ByteArrayOutputStream()) {
            byte[] buffer = new byte[4096];
            int size;
            while ((size = input.read(buffer)) != -1) bytes.write(buffer, 0, size);
            JSONObject data = new JSONObject(new String(bytes.toByteArray(), StandardCharsets.UTF_8));
            JSONArray rings = data.getJSONArray("rings");
            for (int index = 0; index < rings.length(); index++) {
                JSONArray ring = rings.getJSONArray(index);
                float[] coordinates = new float[ring.length() * 2];
                for (int point = 0; point < ring.length(); point++) {
                    JSONArray pair = ring.getJSONArray(point);
                    coordinates[point * 2] = (float) pair.getDouble(0);
                    coordinates[point * 2 + 1] = (float) pair.getDouble(1);
                }
                coastlines.add(coordinates);
            }
        } catch (IOException | JSONException error) {
            Log.e("WorldClock", "Could not read the packaged coastline map", error);
        }
        return coastlines;
    }
}
