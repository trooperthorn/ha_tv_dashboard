package tv.weatherclock.dashboard;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.SharedPreferences;

/**
 * Settings from a computer, so nobody types a token with the remote:
 *
 *   adb shell am broadcast -n tv.weatherclock.dashboard/.HomeConfigReceiver -a tv.weatherclock.dashboard.SET_HOME \
 *       --es url http://homeassistant.local:8123 --es calendar calendar.family
 *
 * The keys are listed in docs/HOME-ASSISTANT.md. The value "none" forgets one key; --ez clear true forgets them all.
 * Sent without extras it only reports what is set. The token is never reported.
 * Only the ADB shell may send it: the manifest guards it with DUMP, which apps cannot hold.
 */
public final class HomeConfigReceiver extends BroadcastReceiver {

    private static final String[] KEYS = {"url", "token", "room1", "name1", "humidity1", "room2", "name2", "humidity2",
            "calendar", "chime", "camera", "units", "peek", "status", "oled"};

    @Override
    public void onReceive(Context c, Intent in) {
        SharedPreferences p = Home.prefs(c);
        SharedPreferences.Editor e = p.edit();
        if (in.getBooleanExtra("clear", false)) {
            e.clear().apply();
            Weather.forget(c);
            setResultData("cleared");
            return;
        }
        boolean changed = false;
        for (String key : KEYS) {
            String v = in.getStringExtra(key);
            if (v == null) continue;
            v = v.trim();
            if (key.equals("url")) {
                while (v.endsWith("/")) v = v.substring(0, v.length() - 1);
                if (!v.equals("none") && !Home.urlAllowed(v)) {
                    setResultData("refused, nothing changed: url must be https, or http with a home network address");
                    return;
                }
            }
            if (v.isEmpty() || v.equals("none")) e.remove(key);
            else e.putString(key, v);
            changed = true;
        }
        if (changed) e.remove("indoor").apply();
        if (in.hasExtra("units")) Weather.forget(c);   // the cached forecast is in the old unit
        StringBuilder b = new StringBuilder(changed ? "saved" : "nothing changed");
        for (String key : KEYS) {
            String v = p.getString(key, null);
            b.append("; ").append(key).append('=')
                    .append(key.equals("token") ? (v == null ? "not set" : "set") : (v == null ? "not set" : v));
        }
        setResultData(b.toString());
    }
}
