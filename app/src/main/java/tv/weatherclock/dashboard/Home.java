package tv.weatherclock.dashboard;

import android.content.Context;
import android.content.SharedPreferences;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.net.HttpURLConnection;
import java.net.URL;
import java.nio.charset.StandardCharsets;

/**
 * Optional extras from Home Assistant's REST API on the home network, with a long-lived access token: up to two rooms
 * (a thermostat or a temperature sensor each, plus humidity), the next events of one calendar and the text
 * of one status sensor. It only reads.
 * Everything is set up over ADB through {@link HomeConfigReceiver}. No entity is assumed: what is not set stays hidden.
 */
final class Home {

    private static final String PREFS = "home";

    /** One room: a climate entity, or a plain temperature sensor. */
    static final class Room {
        /** False when no entity is set for it: its row stays hidden. */
        boolean used;
        double temp = Double.NaN;
        double hum = Double.NaN;
        /** HA hvac mode: heat, cool, heat_cool, off. */
        String mode = "";
        /** HA hvac action: heating, cooling, idle, off. */
        String action = "";
        double target = Double.NaN, low = Double.NaN, high = Double.NaN;

        boolean heating() {
            return "heating".equals(action);
        }

        boolean cooling() {
            return "cooling".equals(action);
        }

        /** What it is set to: "69–73°" (heat/cool), "70°", or "OFF"; empty when unknown. */
        String setpoint() {
            if ("off".equals(mode)) return "OFF";
            if (!Double.isNaN(low) && !Double.isNaN(high)) return Math.round(low) + "–" + Math.round(high) + "°";
            if (!Double.isNaN(target)) return Math.round(target) + "°";
            return "";
        }

        JSONObject toJson() throws JSONException {
            return new JSONObject().put("used", used).put("temp", num(temp)).put("hum", num(hum)).put("mode", mode)
                    .put("action", action).put("target", num(target)).put("low", num(low)).put("high", num(high));
        }

        static Room fromJson(JSONObject o) {
            Room f = new Room();
            if (o == null) return f;
            f.used = o.optBoolean("used", false);
            f.temp = o.optDouble("temp", Double.NaN);
            f.hum = o.optDouble("hum", Double.NaN);
            f.mode = o.optString("mode", "");
            f.action = o.optString("action", "");
            f.target = o.optDouble("target", Double.NaN);
            f.low = o.optDouble("low", Double.NaN);
            f.high = o.optDouble("high", Double.NaN);
            return f;
        }

        private static Object num(double v) {
            return Double.isNaN(v) ? JSONObject.NULL : v;
        }
    }

    static final class Indoor {
        long fetchedAt;
        Room one = new Room(), two = new Room();
    }

    /** One upcoming calendar event. */
    static final class Event {
        String title;
        long startMs, endMs;
        boolean allDay;
        /** All-day events: the first day (local). */
        java.time.LocalDate day;
    }

    private Home() {
    }

    /** Blocking: the next {@code max} events on the calendar that haven't ended, from Home Assistant. */
    static java.util.List<Event> fetchEvents(Context c, int max) throws IOException {
        SharedPreferences p = prefs(c);
        String url = p.getString("url", null), token = p.getString("token", null);
        java.util.List<Event> out = new java.util.ArrayList<>();
        String cal = p.getString("calendar", null);
        if (url == null || token == null || cal == null) return out;
        java.time.Instant now = java.time.Instant.now();
        String q = "?start=" + now + "&end=" + now.plus(java.time.Duration.ofDays(60));
        String json = get(url + "/api/calendars/" + cal + q, token);
        if (json == null) return out;
        try {
            org.json.JSONArray a = new org.json.JSONArray(json);
            java.time.ZoneId zone = java.time.ZoneId.systemDefault();
            for (int i = 0; i < a.length() && out.size() < max; i++) {
                JSONObject o = a.getJSONObject(i);
                Event e = new Event();
                e.title = o.optString("summary", "").trim();
                JSONObject s = o.getJSONObject("start"), en = o.getJSONObject("end");
                if (s.has("dateTime")) {
                    e.startMs = java.time.OffsetDateTime.parse(s.getString("dateTime")).toInstant().toEpochMilli();
                    e.endMs = java.time.OffsetDateTime.parse(en.getString("dateTime")).toInstant().toEpochMilli();
                } else {
                    e.allDay = true;
                    e.day = java.time.LocalDate.parse(s.getString("date"));
                    e.startMs = e.day.atStartOfDay(zone).toInstant().toEpochMilli();
                    e.endMs = java.time.LocalDate.parse(en.getString("date")).atStartOfDay(zone).toInstant().toEpochMilli();
                }
                if (e.endMs > now.toEpochMilli() && !e.title.isEmpty()) out.add(e);
            }
        } catch (JSONException | java.time.format.DateTimeParseException e) {
            throw new IOException(e);
        }
        return out;
    }

    static boolean statusConfigured(Context c) {
        return configured(c) && prefs(c).getString("status", null) != null;
    }

    /** Blocking: the text of the status sensor. Throws when there is no usable answer. */
    static String fetchStatus(Context c) throws IOException {
        SharedPreferences p = prefs(c);
        JSONObject s = state(p.getString("url", null), p.getString("token", null), p.getString("status", null));
        String text = s == null ? "unavailable" : s.optString("state", "unavailable");
        if (text.equals("unavailable") || text.equals("unknown")) throw new IOException("no status: check the status sensor");
        return text;
    }

    private static String get(String u, String token) throws IOException {
        HttpURLConnection con = (HttpURLConnection) new URL(u).openConnection();
        con.setConnectTimeout(8_000);
        con.setReadTimeout(8_000);
        con.setRequestProperty("Authorization", "Bearer " + token);
        try {
            int code = con.getResponseCode();
            if (code == 401) throw new IOException("token refused");
            if (code != 200) return null;
            try (InputStream in = con.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[8192];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                return out.toString(StandardCharsets.UTF_8.name());
            }
        } finally {
            con.disconnect();
        }
    }

    static SharedPreferences prefs(Context c) {
        return c.getSharedPreferences(PREFS, Context.MODE_PRIVATE);
    }

    static boolean configured(Context c) {
        SharedPreferences p = prefs(c);
        return p.getString("url", null) != null && p.getString("token", null) != null;
    }

    /** Unencrypted http is fine inside the home, never across the internet: the token travels with every request. */
    static boolean urlAllowed(String url) {
        java.net.URI u;
        try {
            u = java.net.URI.create(url);
        } catch (IllegalArgumentException e) {
            return false;
        }
        String host = u.getHost();
        if (host == null) return false;
        if ("https".equalsIgnoreCase(u.getScheme())) return true;
        if (!"http".equalsIgnoreCase(u.getScheme())) return false;
        host = host.toLowerCase(java.util.Locale.ROOT);
        if (host.matches("[0-9.]+")) {
            return host.matches("(127|10)\\.\\d+\\.\\d+\\.\\d+") || host.matches("192\\.168\\.\\d+\\.\\d+")
                    || host.matches("172\\.(1[6-9]|2\\d|3[01])\\.\\d+\\.\\d+");
        }
        return !host.contains(".") && !host.contains(":") || host.endsWith(".local") || host.endsWith(".lan")
                || host.endsWith(".home") || host.endsWith(".internal") || host.endsWith(".home.arpa");
    }

    /** The last readings saved, or null. */
    static Indoor cached(Context c) {
        String json = prefs(c).getString("indoor", null);
        if (json == null) return null;
        try {
            JSONObject o = new JSONObject(json);
            Indoor i = new Indoor();
            i.fetchedAt = o.getLong("at");
            i.one = Room.fromJson(o.optJSONObject("one"));
            i.two = Room.fromJson(o.optJSONObject("two"));
            return i;
        } catch (JSONException e) {
            return null;
        }
    }

    /** Blocking: call off the main thread. Null when Home Assistant or both rooms are not set up. */
    static Indoor fetch(Context c) throws IOException {
        SharedPreferences p = prefs(c);
        String url = p.getString("url", null), token = p.getString("token", null);
        String one = p.getString("room1", null), two = p.getString("room2", null);
        if (url == null || token == null || (one == null && two == null)) return null;
        Indoor i = new Indoor();
        i.one = room(url, token, one, p.getString("humidity1", null));
        i.two = room(url, token, two, p.getString("humidity2", null));
        if (Double.isNaN(i.one.temp) && Double.isNaN(i.two.temp)) throw new IOException("no readings: check room1 and room2");
        i.fetchedAt = System.currentTimeMillis();
        try {
            p.edit().putString("indoor", new JSONObject().put("at", i.fetchedAt)
                    .put("one", i.one.toJson()).put("two", i.two.toJson()).toString()).apply();
        } catch (JSONException ignored) {
        }
        return i;
    }

    private static Room room(String base, String token, String entity, String humidity) throws IOException {
        Room f = new Room();
        if (entity == null) return f;
        f.used = true;
        JSONObject s = state(base, token, entity);
        if (s != null && !entity.startsWith("climate.")) {
            f.temp = number(s);
        } else if (s != null) {
            f.mode = s.optString("state", "");
            JSONObject a = s.optJSONObject("attributes");
            if (a != null) {
                f.temp = a.optDouble("current_temperature", Double.NaN);
                f.action = a.optString("hvac_action", "");
                f.target = a.optDouble("temperature", Double.NaN);
                f.low = a.optDouble("target_temp_low", Double.NaN);
                f.high = a.optDouble("target_temp_high", Double.NaN);
                f.hum = a.optDouble("current_humidity", Double.NaN);
            }
        }
        if (Double.isNaN(f.hum) && humidity != null) {
            JSONObject h = state(base, token, humidity);
            if (h != null) f.hum = number(h);
        }
        return f;
    }

    private static double number(JSONObject sensor) {
        try {
            return Double.parseDouble(sensor.optString("state", ""));
        } catch (NumberFormatException e) {   // "unavailable", "unknown"
            return Double.NaN;
        }
    }

    /** One entity's state object, or null when it is missing. */
    private static JSONObject state(String base, String token, String entity) throws IOException {
        HttpURLConnection con = (HttpURLConnection) new URL(base + "/api/states/" + entity).openConnection();
        con.setConnectTimeout(8_000);
        con.setReadTimeout(8_000);
        con.setRequestProperty("Authorization", "Bearer " + token);
        con.setRequestProperty("Content-Type", "application/json");
        try {
            int code = con.getResponseCode();
            if (code == 401) throw new IOException("token refused");
            if (code != 200) return null;
            try (InputStream in = con.getInputStream()) {
                ByteArrayOutputStream out = new ByteArrayOutputStream();
                byte[] buf = new byte[4096];
                for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
                return new JSONObject(out.toString(StandardCharsets.UTF_8.name()));
            } catch (JSONException e) {
                return null;
            }
        } finally {
            con.disconnect();
        }
    }
}
