# Install guide

For people who have never done this. Set aside about 20 minutes. Everything here can be undone:
see [Remove it](TROUBLESHOOTING.md#remove-it).

**You need**

- A TV or streaming box with **Android TV or Google TV**, version 8 or newer.
- A **computer** (Windows, Mac or Linux) on the **same home network** as the TV.

**A few words you will meet**

| Word | Meaning |
|---|---|
| APK | An Android app in a single file |
| ADB | A free tool from Google that lets a computer send commands to an Android device |
| Terminal | The window where you type commands: *PowerShell* on Windows, *Terminal* on Mac |

## 1. Get ADB on your computer

1. Download **SDK Platform-Tools** from Google: <https://developer.android.com/tools/releases/platform-tools>
2. Unzip it. You get a folder called `platform-tools`.
3. Open a terminal **in that folder**:
   - **Windows:** open the folder, click the address bar at the top, type `powershell`, press Enter.
   - **Mac:** open Terminal, type `cd ` with a space after it, drag the folder into the window, press Enter.
4. Check it works:

   ```sh
   ./adb version
   ```

   You should see `Android Debug Bridge version …`.

This guide writes `./adb` because you are inside that folder. Keep this window open for the rest of the guide.

## 2. Turn on debugging on the TV

Names differ a little between brands.

1. On the TV, open **Settings → System → About**.
2. Go down to **Android TV OS build** (or **Build**) and press **OK seven times**. It says *You are now a developer*.
3. Go back to **Settings → System → Developer options**.
4. Turn on **Wireless debugging** if it is there. If it isn't, turn on **USB debugging** (or **Network debugging**).

> **Stay safe.** Debugging lets a computer you approve control the TV. Only approve your own computer, only do this on
> your home network, and turn debugging off again when you are finished.

## 3. Connect the computer to the TV

**If your TV has Wireless debugging**

1. Open **Wireless debugging** and choose **Pair device with pairing code**. The TV shows a 6-digit code and an address
   like `192.168.1.50:37123`.
2. On the computer, type the address **from that pairing screen**, then the code when it asks:

   ```sh
   ./adb pair 192.168.1.50:37123
   ```

3. Go back one screen on the TV. The Wireless debugging page shows **another** address with a **different number at the
   end**. Connect to that one:

   ```sh
   ./adb connect 192.168.1.50:41234
   ```

**If your TV only has USB or Network debugging**

1. Find the TV's address in **Settings → Network & Internet →** your network. It looks like `192.168.1.50`.
2. Connect, and choose **Allow** on the TV when it asks:

   ```sh
   ./adb connect 192.168.1.50:5555
   ```

**Check it**

```sh
./adb devices
```

You should see **one** line ending in `device`. If it says `unauthorized`, look at the TV and choose Allow. If there is
more than one line, disconnect the others with `./adb disconnect <address>`.

## 4. Install the app

1. Download **weatherclock-dashboard.apk** from the
   [latest release](https://github.com/thespenceryan/weatherclock-dashboard/releases/latest) and put it in the
   `platform-tools` folder.
2. Install it:

   ```sh
   ./adb install -r weatherclock-dashboard.apk
   ```

   You should see `Success`. The first time, the TV may ask you to confirm: look at the screen.

## 5. Pick your city

1. On the TV, open the **Weather Clock Dashboard** app.
2. It tries to find your city by itself. If it is wrong, type your city, choose **Search**, and pick it from the list.
3. Choose **Preview** to see the dashboard. Press **Back** to leave.

![The app's page on the TV, with a box to type a city](images/settings.png)

Temperatures follow the TV's country. To choose yourself, use `fahrenheit` or `celsius` here:

```sh
./adb shell am broadcast -n tv.weatherclock.dashboard/.HomeConfigReceiver -a tv.weatherclock.dashboard.SET_HOME --es units fahrenheit
```

## 6. Show it over a video

1. Allow the app to appear on top of other apps. You do this once:

   ```sh
   ./adb shell appops set tv.weatherclock.dashboard SYSTEM_ALERT_WINDOW allow
   ```

2. Play something on YouTube on the TV.
3. Show the dashboard:

   ```sh
   ./adb shell am broadcast -n tv.weatherclock.dashboard/.OverlayReceiver -a tv.weatherclock.dashboard.TOGGLE_OVERLAY
   ```

   It should cover the video while the sound keeps going. Run the same line again to hide it.

**How much of the video shows through:** a number from 0 (none) to 80. It starts at 3. Hide and show the dashboard to
see the change.

```sh
./adb shell am broadcast -n tv.weatherclock.dashboard/.HomeConfigReceiver -a tv.weatherclock.dashboard.SET_HOME --es peek 5
```

Now give it a button on your remote: [Remote button guide](REMOTE-BUTTON.md).

## 7. Make it your screensaver (optional)

1. See what you have now, and **write it down** in case you want it back:

   ```sh
   ./adb shell settings get secure screensaver_components
   ./adb shell settings get system screen_off_timeout
   ```

2. Switch to this one:

   ```sh
   ./adb shell settings put secure screensaver_enabled 1
   ./adb shell settings put secure screensaver_components tv.weatherclock.dashboard/.WeatherDream
   ```

3. To change how long the TV waits, set the time in milliseconds. 600000 is 10 minutes:

   ```sh
   ./adb shell settings put system screen_off_timeout 600000
   ```

Then leave the TV alone with nothing playing and it should come on after that time.

### OLED TVs

A still picture can leave a mark on an OLED screen. If yours is one, turn this on, then hide and show the dashboard:

```sh
./adb shell am broadcast -n tv.weatherclock.dashboard/.HomeConfigReceiver -a tv.weatherclock.dashboard.SET_HOME --es oled yes
```

- The whole scene moves slowly, 1 dp a minute.
- Text and icons are dimmed to 70%, which is a little under half the light.
- After 4 hours everything but the doorbell turns black, status lines included. The sound goes on. Hide and show the
  dashboard to get it back.

This lowers the risk, it doesn't remove it. Leave the TV's own protection, such as pixel shift, on. Over a video, the
dashboard keeps the TV on, also when it is black, so switch the TV off when nobody is watching. Only `yes` turns it on. `--es oled none` turns it off.

## 8. Finish up

- Want rooms, a calendar or a doorbell on it? Do the [Home Assistant guide](HOME-ASSISTANT.md) now, while you are connected.
- When you are done, turn **Wireless debugging** (or USB debugging) **off** on the TV. The app keeps working without it.

## Updating later

Download the new APK, connect again (step 3), and repeat step 4. Your settings stay.
