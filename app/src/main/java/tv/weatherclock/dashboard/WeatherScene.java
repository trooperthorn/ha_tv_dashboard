package tv.weatherclock.dashboard;

import android.animation.ArgbEvaluator;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.os.Handler;
import android.os.Looper;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.util.Random;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * The screensaver's scene (layout dream_weather): the clock, date and weather on black over a slow ambient
 * glow, after the cleanyourtv launcher's ClockScene. Every minute the glow shifts colour and, with the oled
 * setting, the whole scene drifts a little against burn-in. The forecast comes from the cache at once and is refreshed every
 * 30 minutes while the screensaver runs; a forecast older than 6 hours is hidden rather than shown as current.
 */
final class WeatherScene {

    private static final long MOVE_MS = 60_000L;
    /** OLED: how far each way the scene drifts, 1 dp a minute. Inside the corners' margins. */
    private static final int DRIFT_X_DP = 37;
    private static final int DRIFT_Y_DP = 31;
    /** OLED: text and icons at under half the light. */
    private static final float OLED_ALPHA = 0.7f;
    /** OLED: a forgotten dashboard goes black after this long. The doorbell still shows. */
    private static final long OLED_LIMIT_MS = 4 * 60 * 60_000L;
    private static final long REFRESH_MS = 30 * 60_000L;
    private static final long STALE_MS = 20 * 60_000L;
    private static final long TOO_OLD_MS = 6 * 60 * 60_000L;
    /** Indoor readings: refreshed every 5 minutes, hidden once an hour old. */
    private static final long HOME_REFRESH_MS = 5 * 60_000L;
    private static final long HOME_TOO_OLD_MS = 60 * 60_000L;
    /** The status lines: refreshed every 30 seconds, and the last ones kept for 2 minutes without an answer. */
    private static final long STATUS_REFRESH_MS = 30_000L;
    private static final long STATUS_TOO_OLD_MS = 2 * 60_000L;
    private static final int GLOW_STEPS = 16;
    private static final long GLOW_STEP_MS = 500L;
    private static final int[] PALETTE = {0xFF2B5CFF, 0xFF00A39A, 0xFF8A3FFC, 0xFFE0661B, 0xFFD6336C};

    private final Context context;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private final ExecutorService io = Executors.newSingleThreadExecutor();
    /** Its own thread, so a slow forecast never holds up the status. */
    private final ExecutorService statusIo = Executors.newSingleThreadExecutor();
    private final Random random = new Random();
    private final View content, ambient;
    private final View weather;
    private final TextView nowIcon, nowTemp, nowText, nowDetail, place;
    private final LinearLayout days;
    private final GradientDrawable glow;
    private final View indoor, legend, sky, sunRow;
    private final RoomRow room1, room2;
    private final TextView sunrise, sunset, moonName, air;
    private final MoonView moon;
    private final Doorbell doorbell;
    private final View agenda;
    private final LinearLayout agendaRows;
    private final View status, statusBody;
    private final LinearLayout statusRows;
    /** When the status last arrived, on the uptime clock; 0 before the first answer. */
    private long statusAt;
    private boolean oled, black;
    private android.graphics.drawable.Drawable background;
    private int colorIndex;
    private int glowColor;
    private boolean running;

    private final Runnable tick = new Runnable() {
        @Override
        public void run() {
            shiftGlow();
            showMoon();
            drift();
            handler.postDelayed(this, MOVE_MS);
        }
    };

    private final Runnable homeRefresh = new Runnable() {
        @Override
        public void run() {
            fetchHome();
            handler.postDelayed(this, HOME_REFRESH_MS);
        }
    };

    private final Runnable statusRefresh = new Runnable() {
        @Override
        public void run() {
            fetchStatus();
            handler.postDelayed(this, STATUS_REFRESH_MS);
        }
    };

    private final Runnable refresh = new Runnable() {
        @Override
        public void run() {
            fetch();
            handler.postDelayed(this, REFRESH_MS);
        }
    };

    /** root is the inflated dream_weather layout. */
    WeatherScene(Context context, View root) {
        this.context = context;
        content = root.findViewById(R.id.content);
        weather = root.findViewById(R.id.weather);
        nowIcon = root.findViewById(R.id.nowIcon);
        nowTemp = root.findViewById(R.id.nowTemp);
        nowText = root.findViewById(R.id.nowText);
        nowDetail = root.findViewById(R.id.nowDetail);
        place = root.findViewById(R.id.place);
        days = root.findViewById(R.id.days);
        indoor = root.findViewById(R.id.indoor);
        room1 = new RoomRow(root, R.id.room1, R.id.room1Name, R.id.room1Temp, R.id.room1Set, R.id.room1Hum);
        room2 = new RoomRow(root, R.id.room2, R.id.room2Name, R.id.room2Temp, R.id.room2Set, R.id.room2Hum);
        legend = root.findViewById(R.id.legend);
        ((TextView) legend).setText(legend());
        sky = root.findViewById(R.id.sky);
        sunRow = root.findViewById(R.id.sunRow);
        sunrise = root.findViewById(R.id.sunrise);
        sunset = root.findViewById(R.id.sunset);
        moonName = root.findViewById(R.id.moonName);
        air = root.findViewById(R.id.air);
        moon = new MoonView(context);
        ((ViewGroup) root.findViewById(R.id.moonSlot)).addView(moon,
                new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.MATCH_PARENT));
        agenda = root.findViewById(R.id.agenda);
        agendaRows = root.findViewById(R.id.agendaRows);
        status = root.findViewById(R.id.status);
        statusBody = root.findViewById(R.id.statusBody);
        statusRows = root.findViewById(R.id.statusRows);
        doorbell = new Doorbell(context, root.findViewById(R.id.doorbell), root.findViewById(R.id.doorbellVideo), status);
        ambient = root.findViewById(R.id.ambient);
        glow = new GradientDrawable();
        glow.setGradientType(GradientDrawable.RADIAL_GRADIENT);
        ambient.setBackground(glow);
        ambient.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) ->
                glow.setGradientRadius((r - l) * 0.55f));
        // Re-centre whenever the content or the screen changes size (forecast loads, longer text, new day).
        content.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) v.post(this::place);
        });
        ((View) content.getParent()).addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) v.post(this::place);
        });
        colorIndex = random.nextInt(PALETTE.length);
        setGlow(PALETTE[colorIndex]);
    }

    void start() {
        running = true;
        if (black) ((View) content.getParent()).setBackground(background);
        black = false;
        oled = "yes".equals(Home.prefs(context).getString("oled", null));
        float alpha = oled ? OLED_ALPHA : 1f;
        for (View v : new View[]{agenda, indoor, sky, status}) v.setAlpha(alpha);
        ambient.setAlpha(1f);
        drift();
        Weather.Forecast cached = Weather.cached(context);
        show(cached);
        content.setAlpha(0f);
        content.post(() -> {
            place();
            content.animate().alpha(alpha).setDuration(1200).start();
        });
        handler.removeCallbacksAndMessages(null);
        handler.postDelayed(tick, MOVE_MS);
        if (oled) handler.postDelayed(this::goBlack, OLED_LIMIT_MS);
        boolean stale = cached == null || System.currentTimeMillis() - cached.fetchedAt > STALE_MS;
        handler.postDelayed(refresh, stale ? 0 : REFRESH_MS);
        showHome(Home.cached(context));
        if (Home.configured(context)) handler.post(homeRefresh);
        boolean wanted = Home.statusConfigured(context);
        if (!wanted || android.os.SystemClock.elapsedRealtime() - statusAt > STATUS_TOO_OLD_MS) {
            statusBody.setVisibility(View.GONE);
        }
        if (wanted) handler.post(statusRefresh);
        doorbell.start();
    }

    private void fetchHome() {
        io.execute(() -> {
            Home.Indoor i;
            try {
                i = Home.fetch(context);
            } catch (Exception e) {
                android.util.Log.w("WeatherClockHome", "indoor fetch failed", e);
                i = Home.cached(context);   // keep the last readings until they are too old
            }
            Home.Indoor result = i;
            // The one calendar that is set up: its next three events.
            java.util.List<Home.Event> events;
            try {
                events = Home.fetchEvents(context, 3);
            } catch (Exception e) {
                android.util.Log.w("WeatherClockHome", "calendar fetch failed", e);
                events = null;   // keep showing what is there
            }
            java.util.List<Home.Event> ev = events;
            // Counts only, for checking a new setup with logcat: nothing private.
            android.util.Log.i("WeatherClockHome", "home assistant: rooms " + (i == null ? "none"
                    : (Double.isNaN(i.one.temp) ? 0 : 1) + (Double.isNaN(i.two.temp) ? 0 : 1))
                    + ", calendar events " + (ev == null ? "failed" : ev.size()));
            handler.post(() -> {
                if (!running) return;
                showHome(result);
                if (ev != null) showAgenda(ev);
            });
        });
    }

    private void fetchStatus() {
        statusIo.execute(() -> {
            String text;
            try {
                text = Home.fetchStatus(context);
            } catch (Exception e) {
                android.util.Log.w("WeatherClockHome", "status fetch failed", e);
                text = null;
            }
            String result = text;
            handler.post(() -> {
                if (running) showStatus(result);
            });
        });
    }

    /**
     * Top left: the lines of the status sensor, split at "|"; one that starts with "!" is an alert. "clear" hides the corner.
     * Without an answer it says so: an empty corner would look like all is well.
     */
    private void showStatus(String text) {
        long now = android.os.SystemClock.elapsedRealtime();
        if (text != null) {
            statusAt = now;
        } else if (statusAt != 0 && now - statusAt < STATUS_TOO_OLD_MS) {
            return;   // one missed answer: keep the last lines
        } else {
            text = context.getString(R.string.status_unavailable);
        }
        statusRows.removeAllViews();
        for (String line : text.split("\\|")) {
            String s = line.trim();
            boolean alert = s.startsWith("!");
            if (alert) s = s.substring(1).trim();
            if (s.isEmpty() || s.equals("clear")) continue;
            TextView t = label(s, 16, alert ? ALERT : 0xB3FFFFFF, alert ? R.font.outfit_medium : R.font.outfit_regular, 0.02f);
            t.setGravity(Gravity.START);
            t.setMaxWidth(dp(210));   // long lines wrap and stay clear of the clock
            LinearLayout.LayoutParams p = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            p.topMargin = dp(6);
            statusRows.addView(t, p);
        }
        statusBody.setVisibility(statusRows.getChildCount() == 0 ? View.GONE : View.VISIBLE);
    }

    /** The indoor corner: shown only with readings under an hour old. */
    private void showHome(Home.Indoor i) {
        if (i == null || System.currentTimeMillis() - i.fetchedAt > HOME_TOO_OLD_MS
                || (Double.isNaN(i.one.temp) && Double.isNaN(i.two.temp))) {
            indoor.setVisibility(View.GONE);
            return;
        }
        room1.show(i.one, "name1", R.string.room1);
        room2.show(i.two, "name2", R.string.room2);
        // The colours only mean something for a thermostat.
        legend.setVisibility(i.one.mode.isEmpty() && i.two.mode.isEmpty() ? View.GONE : View.VISIBLE);
        indoor.setVisibility(View.VISIBLE);
    }

    /** A status line that needs attention: amber. */
    private static final int ALERT = 0xFFFFB454;
    /** Heating: warm red. Cooling: cool blue. At temperature (idle) or off: white. */
    private static final int HEATING = 0xFFFF6A57, COOLING = 0xFF5AA9FF, AT_TEMP = 0xFFFFFFFF;

    /** Top right: "TODAY · 6:00 PM   Dinner", up to three rows; hidden when there are none. */
    private void showAgenda(java.util.List<Home.Event> events) {
        agendaRows.removeAllViews();
        java.time.ZoneId zone = java.time.ZoneId.systemDefault();
        java.time.LocalDate today = java.time.LocalDate.now(zone);
        java.time.format.DateTimeFormatter time = java.time.format.DateTimeFormatter.ofPattern(
                android.text.format.DateFormat.is24HourFormat(context) ? "HH:mm" : "h:mm a", java.util.Locale.US);
        long now = System.currentTimeMillis();
        for (Home.Event e : events) {
            java.time.LocalDate day = e.allDay ? e.day
                    : java.time.Instant.ofEpochMilli(e.startMs).atZone(zone).toLocalDate();
            String when;
            if (!e.allDay && e.startMs <= now) {
                when = "NOW";
            } else {
                String d;
                if (e.allDay && e.startMs <= now) d = "TODAY";
                else if (day.equals(today)) d = "TODAY";
                else if (day.equals(today.plusDays(1))) d = "TOMORROW";
                else if (day.isBefore(today.plusDays(7))) d = day.getDayOfWeek()
                        .getDisplayName(java.time.format.TextStyle.SHORT, java.util.Locale.US).toUpperCase(java.util.Locale.US);
                else d = day.format(java.time.format.DateTimeFormatter.ofPattern("MMM d", java.util.Locale.US)).toUpperCase(java.util.Locale.US);
                when = d + " · " + (e.allDay ? "ALL DAY"
                        : java.time.Instant.ofEpochMilli(e.startMs).atZone(zone).format(time).toUpperCase(java.util.Locale.US));
            }
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setBaselineAligned(true);
            row.setGravity(Gravity.END);
            TextView w = label(when, 9, 0x80FFFFFF, R.font.outfit_regular, 0.12f);
            TextView t = label(e.title, 13, 0xFFFFFFFF, R.font.outfit_regular, 0.02f);
            t.setSingleLine(true);
            t.setEllipsize(android.text.TextUtils.TruncateAt.END);
            t.setMaxWidth(dp(190));   // long titles end in "…" and stay clear of the clock
            LinearLayout.LayoutParams tp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            tp.setMarginStart(dp(9));
            row.addView(w);
            row.addView(t, tp);
            LinearLayout.LayoutParams rp = new LinearLayout.LayoutParams(ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT);
            rp.topMargin = dp(agendaRows.getChildCount() == 0 ? 6 : 4);
            agendaRows.addView(row, rp);
        }
        agenda.setVisibility(events.isEmpty() ? View.GONE : View.VISIBLE);
    }

    /** "● HEATING   ● COOLING   ● AT TEMP", each dot in its colour. */
    private static CharSequence legend() {
        android.text.SpannableStringBuilder b = new android.text.SpannableStringBuilder();
        String[] names = {"HEATING", "COOLING", "AT TEMP"};
        int[] colors = {HEATING, COOLING, AT_TEMP};
        for (int i = 0; i < names.length; i++) {
            if (i > 0) b.append("     ");
            int at = b.length();
            b.append("●");
            b.setSpan(new android.text.style.ForegroundColorSpan(colors[i]), at, at + 1, 0);
            b.append(" ").append(names[i]);
        }
        return b;
    }

    /** One line of the indoor corner. */
    private final class RoomRow {
        final View row;
        final TextView name, temp, set, hum;

        RoomRow(View root, int row, int name, int temp, int set, int hum) {
            this.row = root.findViewById(row);
            this.name = root.findViewById(name);
            this.temp = root.findViewById(temp);
            this.set = root.findViewById(set);
            this.hum = root.findViewById(hum);
        }

        void show(Home.Room r, String nameKey, int fallbackName) {
            row.setVisibility(r.used ? View.VISIBLE : View.GONE);
            name.setText(Home.prefs(context).getString(nameKey, context.getString(fallbackName)));
            temp.setText(degrees(r.temp));
            temp.setTextColor(r.heating() ? HEATING : r.cooling() ? COOLING : AT_TEMP);
            String s = r.setpoint();
            set.setText(s.isEmpty() ? "" : "SET " + s);
            set.setVisibility(s.isEmpty() ? View.GONE : View.VISIBLE);
            hum.setText(percent(r.hum));
        }
    }

    private static String degrees(double v) {
        return Double.isNaN(v) ? "–" : Math.round(v) + "°";
    }

    private static String percent(double v) {
        return Double.isNaN(v) ? "" : Math.round(v) + "%";
    }

    /** The sky corner: sunrise and sunset and air quality from the forecast, the moon always. */
    private void showSky(Weather.Forecast f) {
        boolean sun = f != null && f.sunrise != null && f.sunset != null;
        sunRow.setVisibility(sun ? View.VISIBLE : View.GONE);
        if (sun) {
            sunrise.setText(f.sunrise);
            sunset.setText(f.sunset);
        }
        if (f != null && f.aqi >= 0) {
            String n = Integer.toString(f.aqi);
            String text = context.getString(R.string.air) + " " + n + " " + Weather.aqiLabel(f.aqi).toUpperCase(java.util.Locale.US);
            android.text.SpannableString s = new android.text.SpannableString(text);
            int at = text.indexOf(n, 3);
            s.setSpan(new android.text.style.ForegroundColorSpan(0xFFFFFFFF), at, at + n.length(), 0);
            air.setText(s);
            air.setVisibility(View.VISIBLE);
        } else {
            air.setVisibility(View.GONE);
        }
        showMoon();
        sky.setVisibility(View.VISIBLE);
    }

    private void showMoon() {
        long now = System.currentTimeMillis();
        moon.update(now);
        moonName.setText(MoonView.name(MoonView.phase(now)));
    }

    void stop() {
        running = false;
        handler.removeCallbacksAndMessages(null);
        content.animate().cancel();
        doorbell.stop();
    }

    void destroy() {
        stop();
        io.shutdownNow();
        statusIo.shutdownNow();
    }

    private void fetch() {
        io.execute(() -> {
            Weather.Forecast f;
            try {
                f = Weather.fetch(context);
            } catch (Exception e) {
                return;   // keep showing the cached forecast until it is too old
            }
            Weather.Forecast result = f;
            handler.post(() -> {
                if (running && result != null) show(result);
            });
        });
    }

    private void show(Weather.Forecast f) {
        if (f == null || System.currentTimeMillis() - f.fetchedAt > TOO_OLD_MS) {
            weather.setVisibility(View.GONE);
            showSky(null);
            return;
        }
        showSky(f);
        nowIcon.setText(Weather.icon(f.code, f.day));
        nowTemp.setText(f.temp + "°");
        nowText.setText(Weather.describe(f.code));
        nowDetail.setText("H " + f.max + "°   L " + f.min + "°   ·   Feels " + f.feels + "°");
        place.setText(f.place);
        days.removeAllViews();
        for (int i = 0; i < f.days.size(); i++) {
            Weather.Day d = f.days.get(i);
            LinearLayout col = new LinearLayout(context);
            col.setOrientation(LinearLayout.VERTICAL);
            col.setGravity(Gravity.CENTER_HORIZONTAL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(dp(92), ViewGroup.LayoutParams.WRAP_CONTENT);
            if (i > 0) lp.setMarginStart(dp(14));
            col.addView(label(d.name.toUpperCase(), 13, 0x8CFFFFFF, R.font.outfit_medium, 0.14f));
            TextView icon = label(Weather.icon(d.code, true), 26, 0xFFFFFFFF, 0, 0f);
            icon.setPadding(0, dp(4), 0, dp(4));
            col.addView(icon);
            col.addView(label(d.max + "°  " + d.min + "°", 16, 0xB3FFFFFF, R.font.outfit_regular, 0.02f));
            days.addView(col, lp);
        }
        weather.setVisibility(View.VISIBLE);
        // The forecast changes the content's size: centre it again once it is laid out.
        content.post(this::place);
    }

    private TextView label(String text, int sp, int color, int font, float spacing) {
        TextView t = new TextView(context);
        t.setText(text);
        t.setTextSize(TypedValue.COMPLEX_UNIT_SP, sp);
        t.setTextColor(color);
        t.setLetterSpacing(spacing);
        t.setGravity(Gravity.CENTER_HORIZONTAL);   // centred in its forecast column, so the row sits on the centre line
        if (font != 0) t.setTypeface(context.getResources().getFont(font));
        return t;
    }

    private int dp(int v) {
        return Math.round(v * context.getResources().getDisplayMetrics().density);
    }

    /** OLED: moves the whole scene with the wall clock. The glow stays, so its edge never shows. */
    private void drift() {
        long minute = System.currentTimeMillis() / 60_000L;
        View parent = (View) content.getParent();
        parent.scrollTo(oled ? dp(swing(minute, DRIFT_X_DP)) : 0, oled ? dp(swing(minute, DRIFT_Y_DP)) : 0);
        ambient.setTranslationX(parent.getScrollX());
        ambient.setTranslationY(parent.getScrollY());
    }

    /** From -range to range and back, one step a minute. */
    static int swing(long minute, int range) {
        int at = (int) Math.floorMod(minute, 4L * range);
        return at <= 2 * range ? at - range : 3 * range - at;
    }

    /** OLED: everything but the doorbell off. The overlay stays, so the sound goes on and no bright video is uncovered. */
    private void goBlack() {
        black = true;
        content.animate().cancel();
        View parent = (View) content.getParent();
        background = parent.getBackground();   // lets some of the video through (peek)
        parent.setBackground(new android.graphics.drawable.ColorDrawable(0xFF000000));   // setBackgroundColor would recolour the saved one
        for (View v : new View[]{content, agenda, indoor, sky, status, ambient}) v.setAlpha(0f);
    }

    /** Lights the scene again, with a fresh limit, if it had gone black. */
    void relight() {
        if (black) start();
    }

    /** Centres the content; the glow sits behind it. */
    private void place() {
        View parent = (View) content.getParent();
        float x = (parent.getWidth() - content.getWidth()) / 2f;
        float y = (parent.getHeight() - content.getHeight()) / 2f;
        x = Math.max(0, Math.min(x, parent.getWidth() - content.getWidth()));
        y = Math.max(0, Math.min(y, parent.getHeight() - content.getHeight()));
        content.setX(x);
        content.setY(y);
        centreGlow(x, y);
    }

    private void centreGlow(float x, float y) {
        View parent = (View) content.getParent();
        if (parent.getWidth() > 0 && parent.getHeight() > 0) {
            glow.setGradientCenter((x + content.getWidth() / 2f) / parent.getWidth(),
                    (y + content.getHeight() / 2f) / parent.getHeight());
        }
    }

    private void shiftGlow() {
        int from = glowColor;
        colorIndex = (colorIndex + 1) % PALETTE.length;
        int to = PALETTE[colorIndex];
        ArgbEvaluator mix = new ArgbEvaluator();
        for (int i = 1; i <= GLOW_STEPS; i++) {
            float f = (float) i / GLOW_STEPS;
            handler.postDelayed(() -> setGlow((int) mix.evaluate(f, from, to)), i * GLOW_STEP_MS);
        }
    }

    private void setGlow(int color) {
        glowColor = color;
        int c = color & 0x00FFFFFF;
        glow.setColors(new int[]{0x40000000 | c, 0x14000000 | c, c});
    }
}
