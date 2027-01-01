# How it works

## In plain words

Android draws the screen in layers. When you play a video, the video app is one layer. This app adds another on top and
draws the dashboard there. The video app doesn't notice: it is still the active app, so it keeps playing. That's why the
sound goes on, and why your remote still controls it.

A normal screensaver is different. Android starts it by itself, and only when the TV is idle and nothing is playing.
This app has both, and they show the same screen.

```mermaid
flowchart LR
    R[Remote button] --> Q[Button-mapping app]
    Q -- "TOGGLE_OVERLAY" --> O[Overlay]
    I[TV sits idle] --> D[Screensaver]
    O --> S[The dashboard]
    D --> S
    W[Open-Meteo weather] --> S
    H[Your Home Assistant<br>optional] --> S
```

## Details

- The overlay is a `TYPE_APPLICATION_OVERLAY` window that never takes keyboard focus, held by a foreground service that
  exists only while the dashboard is showing.
- It closes on Home, when the screen turns off, and when the screensaver starts, so there is never a second copy.
- Weather refreshes every 30 minutes, rooms and the calendar every 5, and the status lines every 30 seconds, only while
  the dashboard is on screen. Nothing runs in the background otherwise.
- The background is thinned, not the whole window, so the text stays solid while a little video shows through.
- The doorbell is a small web page inside the app. It listens on Home Assistant's WebSocket and plays the camera over WebRTC.

| File | What it does |
|---|---|
| `OverlayReceiver.java`, `OverlayService.java` | Show, hide and hold the overlay |
| `WeatherDream.java` | The screensaver |
| `WeatherScene.java`, `res/layout/dream_weather.xml` | The dashboard itself, used by both |
| `Weather.java`, `MoonView.java` | Forecast, location, air quality, moon |
| `Home.java`, `HomeConfigReceiver.java` | Reading Home Assistant, and the settings sent over ADB |
| `Doorbell.java`, `res/raw/doorbell.html` | The doorbell picture |
| `SettingsActivity.java`, `PreviewActivity.java` | The app you open on the TV |

They are in `app/src/main/java/tv/weatherclock/dashboard/`. It is plain Java with no libraries.

## Permissions

| Permission | Why |
|---|---|
| Internet | Weather, and your Home Assistant |
| Display over other apps | The overlay. Off until you allow it |
| Foreground service | Keeps the overlay alive while it shows |

## Build it yourself

You need JDK 17 or newer, Python 3, and an Android SDK with `build-tools;34.0.0` and `platforms;android-34`.

```sh
ANDROID_HOME=/path/to/sdk bash build.sh
```

On Windows, run it in Git Bash. The app lands in `out/weatherclock-dashboard.apk`, signed with your own debug key.
Releases are made with this script. There are also Gradle files (`./gradlew assembleRelease`) from the original project.
We don't use them for releases and haven't tested them with the changes here.

A build you sign yourself can't be installed over the released one. Uninstall that first.
