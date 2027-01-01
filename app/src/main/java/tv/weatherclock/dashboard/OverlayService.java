package tv.weatherclock.dashboard;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.Service;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.pm.ServiceInfo;
import android.graphics.PixelFormat;
import android.os.Build;
import android.os.IBinder;
import android.os.PowerManager;
import android.provider.Settings;
import android.util.Log;
import android.view.LayoutInflater;
import android.view.View;
import android.view.WindowManager;

/**
 * Overlay mode: the screensaver's scene, full screen on top of whatever is playing, switched by {@link OverlayReceiver}.
 * A real screensaver never starts during playback; this window covers the video app without taking the foreground
 * from it, so the sound goes on. It takes no keys: the remote still controls the app underneath. It does take
 * touches (a pointer's clicks), because Android makes an untouchable overlay see-through (80%).
 *
 * Needs, once per TV: adb shell appops set tv.weatherclock.dashboard SYSTEM_ALERT_WINDOW allow
 *
 * Runs only while the overlay shows. It goes away by itself on Home, when the screen turns off and when the
 * screensaver starts, so there is never a second doorbell connection.
 */
public final class OverlayService extends Service {

    private static final String TAG = "WeatherClockOverlay";
    private static final String CHANNEL = "overlay";
    private static final long FADE_IN_MS = 600L;
    private static final long FADE_OUT_MS = 400L;
    private static final int PEEK = 3;

    /** The overlay on screen, if any. Main thread only, like everything here. */
    private static OverlayService shown;

    private WindowManager windows;
    private View root;
    private WeatherScene scene;
    private boolean leaving;

    /** Home, or the screen turning off: the overlay must not sit over a launcher nobody can see. */
    private final BroadcastReceiver exits = new BroadcastReceiver() {
        @Override
        public void onReceive(Context c, Intent in) {
            if (Intent.ACTION_SCREEN_OFF.equals(in.getAction())) close();
            else if ("homekey".equals(in.getStringExtra("reason"))) fadeOut();
        }
    };

    static boolean isShown() {
        return shown != null && !shown.leaving;
    }

    static void show(Context c) {
        if (shown != null) {
            shown.fadeIn();   // pressed again during the fade out
            shown.scene.relight();
            return;
        }
        if (!Settings.canDrawOverlays(c)) {
            Log.w(TAG, "not allowed: adb shell appops set tv.weatherclock.dashboard SYSTEM_ALERT_WINDOW allow");
            return;
        }
        if (WeatherDream.dreaming || !c.getSystemService(PowerManager.class).isInteractive()) return;
        Intent i = new Intent(c, OverlayService.class);
        c.startForegroundService(i);
    }

    static void hide() {
        if (shown != null) shown.fadeOut();
    }

    /** At once, without the fade: the screensaver is about to run its own scene and doorbell. */
    static void hideNow() {
        if (shown != null) shown.close();
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        goForeground();
        if (root == null) open();
        return START_NOT_STICKY;
    }

    private void goForeground() {
        getSystemService(NotificationManager.class).createNotificationChannel(
                new NotificationChannel(CHANNEL, getString(R.string.overlay), NotificationManager.IMPORTANCE_MIN));
        Notification n = new Notification.Builder(this, CHANNEL)
                .setSmallIcon(R.drawable.ic_sunrise)
                .setContentTitle(getString(R.string.overlay))
                .build();
        if (Build.VERSION.SDK_INT >= 34) startForeground(1, n, ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE);
        else startForeground(1, n);
    }

    private void open() {
        windows = getSystemService(WindowManager.class);
        root = LayoutInflater.from(this).inflate(R.layout.dream_weather, null);
        root.setBackgroundColor(Math.round(255 * (100 - peek()) / 100f) << 24);   // only the black thins: text stays solid
        root.setAlpha(0f);
        WindowManager.LayoutParams p = new WindowManager.LayoutParams(
                WindowManager.LayoutParams.MATCH_PARENT, WindowManager.LayoutParams.MATCH_PARENT,
                WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE
                        | WindowManager.LayoutParams.FLAG_LAYOUT_IN_SCREEN
                        | WindowManager.LayoutParams.FLAG_LAYOUT_NO_LIMITS
                        | WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON
                        | WindowManager.LayoutParams.FLAG_HARDWARE_ACCELERATED,   // the doorbell's video needs it
                PixelFormat.TRANSLUCENT);
        p.setTitle("WeatherClockOverlay");
        try {
            windows.addView(root, p);
        } catch (RuntimeException e) {   // permission taken away in between
            Log.w(TAG, "could not show", e);
            root = null;
            stopSelf();
            return;
        }
        shown = this;
        scene = new WeatherScene(this, root);
        scene.start();
        IntentFilter f = new IntentFilter(Intent.ACTION_SCREEN_OFF);
        f.addAction(Intent.ACTION_CLOSE_SYSTEM_DIALOGS);
        if (Build.VERSION.SDK_INT >= 33) registerReceiver(exits, f, Context.RECEIVER_NOT_EXPORTED);
        else registerReceiver(exits, f);
        fadeIn();
        Log.i(TAG, "shown");
    }

    /** How much of the video shows through the background, in percent (HomeConfigReceiver's peek). */
    private int peek() {
        try {
            return Math.max(0, Math.min(80, Integer.parseInt(Home.prefs(this).getString("peek", ""))));
        } catch (NumberFormatException e) {
            return PEEK;
        }
    }

    private void fadeIn() {
        leaving = false;
        root.animate().cancel();
        root.animate().alpha(1f).setDuration(FADE_IN_MS).withEndAction(null).start();
    }

    private void fadeOut() {
        if (root == null || leaving) return;
        leaving = true;
        root.animate().cancel();
        root.animate().alpha(0f).setDuration(FADE_OUT_MS).withEndAction(this::close).start();
    }

    /** Takes the window down and ends the scene, its doorbell connection and this service. */
    private void close() {
        if (root == null) return;
        View gone = root;
        root = null;
        shown = null;
        gone.animate().cancel();
        unregisterReceiver(exits);
        scene.destroy();
        windows.removeViewImmediate(gone);
        stopForeground(STOP_FOREGROUND_REMOVE);
        stopSelf();
        Log.i(TAG, "hidden");
    }

    @Override
    public void onDestroy() {
        close();
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
