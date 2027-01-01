package tv.weatherclock.dashboard;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.graphics.Color;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;
import android.view.View;
import android.view.ViewGroup;
import android.webkit.JavascriptInterface;
import android.webkit.WebSettings;
import android.webkit.WebView;

import org.json.JSONException;
import org.json.JSONObject;

import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/**
 * The doorbell pop-up in the top-left corner while the screensaver runs: a small WebView (res/raw/doorbell.html)
 * that listens to Home Assistant for the doorbell's chime and then plays the camera's live WebRTC stream for
 * {@link #SECONDS} seconds. Only runs when Home Assistant, a chime and a camera are set up; nothing runs once the
 * scene stops.
 *
 * Test without ringing: adb shell am broadcast -a tv.weatherclock.dashboard.TEST_DOORBELL  (shell only: guarded by DUMP).
 */
final class Doorbell {

    private static final String TAG = "WeatherClockDoorbell";
    /** How long the feed stays up, counted from the first frame on screen (not from the ring). */
    static final int SECONDS = 20;
    private static final String TEST_ACTION = "tv.weatherclock.dashboard.TEST_DOORBELL";

    private final Context context;
    private final View panel;
    private final ViewGroup slot;
    /** What shares the corner: hidden while the picture is up. */
    private final View behind;
    private final Handler handler = new Handler(Looper.getMainLooper());
    private WebView web;
    private BroadcastReceiver test;

    Doorbell(Context context, View panel, ViewGroup slot, View behind) {
        this.context = context;
        this.panel = panel;
        this.slot = slot;
        this.behind = behind;
    }

    @SuppressLint({"SetJavaScriptEnabled", "AddJavascriptInterface"})
    void start() {
        SharedPreferences set = Home.prefs(context);
        if (web != null || !Home.configured(context) || set.getString("chime", null) == null
                || set.getString("camera", null) == null) return;
        String html;
        try (InputStream in = context.getResources().openRawResource(R.raw.doorbell)) {
            ByteArrayOutputStream out = new ByteArrayOutputStream();
            byte[] buf = new byte[8192];
            for (int n; (n = in.read(buf)) > 0; ) out.write(buf, 0, n);
            html = out.toString(StandardCharsets.UTF_8.name());
        } catch (IOException e) {
            return;
        }
        web = new WebView(context);
        web.setBackgroundColor(Color.TRANSPARENT);
        web.setFocusable(false);
        WebSettings s = web.getSettings();
        s.setJavaScriptEnabled(true);
        s.setMediaPlaybackRequiresUserGesture(false);
        s.setAllowFileAccess(false);
        s.setAllowContentAccess(false);
        web.addJavascriptInterface(new Bridge(), "Android");
        slot.addView(web, new ViewGroup.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT));
        String base = set.getString("url", "");
        web.loadDataWithBaseURL(base + "/", html, "text/html", "utf-8", null);

        test = new BroadcastReceiver() {
            @Override
            public void onReceive(Context c, Intent i) {
                if (web != null) web.evaluateJavascript("window.ring && window.ring()", null);
            }
        };
        IntentFilter f = new IntentFilter(TEST_ACTION);
        if (Build.VERSION.SDK_INT >= 33) {
            context.registerReceiver(test, f, "android.permission.DUMP", null, Context.RECEIVER_EXPORTED);
        } else {
            context.registerReceiver(test, f, "android.permission.DUMP", null);
        }
    }

    void stop() {
        if (test != null) {
            try {
                context.unregisterReceiver(test);
            } catch (IllegalArgumentException ignored) {
            }
            test = null;
        }
        if (web != null) {
            slot.removeView(web);
            web.loadUrl("about:blank");   // closes the WebSocket and any stream
            web.destroy();
            web = null;
        }
        panel.animate().cancel();
        panel.setAlpha(0f);
        panel.setVisibility(View.INVISIBLE);
        behind.setVisibility(View.VISIBLE);
    }

    private final class Bridge {
        @JavascriptInterface
        public String config() {
            SharedPreferences p = Home.prefs(context);
            String url = p.getString("url", "");
            JSONObject o = new JSONObject();
            try {
                o.put("ws", url.replaceFirst("^http", "ws") + "/api/websocket");
                o.put("token", p.getString("token", ""));
                o.put("chime", p.getString("chime", ""));
                o.put("camera", p.getString("camera", ""));
                o.put("seconds", SECONDS);
            } catch (JSONException ignored) {
            }
            return o.toString();
        }

        @JavascriptInterface
        public void show() {
            handler.post(() -> {
                behind.setVisibility(View.INVISIBLE);
                panel.setVisibility(View.VISIBLE);
                panel.animate().alpha(1f).setDuration(500).start();
            });
        }

        @JavascriptInterface
        public void hide() {
            handler.post(() -> panel.animate().alpha(0f).setDuration(600)
                    .withEndAction(() -> {
                        panel.setVisibility(View.INVISIBLE);
                        behind.setVisibility(View.VISIBLE);
                    }).start());
        }

        @JavascriptInterface
        public void log(String msg) {
            Log.i(TAG, msg);
        }
    }
}
