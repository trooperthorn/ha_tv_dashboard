# Troubleshooting

Find your problem in the table. If it isn't there, [open an issue](https://github.com/thespenceryan/weatherclock-dashboard/issues).
**Never post your Home Assistant token, and blur your calendar and address in screenshots.**

| Problem | Try this |
|---|---|
| `adb` is not recognized, or command not found | The terminal isn't open in the `platform-tools` folder. Go there first ([step 1](INSTALL.md#1-get-adb-on-your-computer)). In the old Windows Command Prompt, type `adb` instead of `./adb`. |
| `failed to connect` | Check that the TV is on, debugging is on, and both are on the same network. With Wireless debugging the number after the `:` changes, so read it again on the TV. Guest Wi-Fi usually blocks this. |
| Same network and still no connection | On the TV, open your Wi-Fi network's settings, set **Privacy** to **Use device MAC**, and try again. |
| It worked yesterday and `adb` won't connect today | Many TVs turn Wireless debugging off when they restart. Turn it on again. The app itself doesn't need it. |
| `unauthorized` | Choose **Allow** on the TV. |
| `more than one device/emulator` | Run `./adb devices` and disconnect the extra ones with `./adb disconnect <address>`. |
| Install seems stuck | Look at the TV for a question. If there is none, press Ctrl+C and run `./adb push weatherclock-dashboard.apk /data/local/tmp/w.apk`, then `./adb shell pm install -r /data/local/tmp/w.apk`. In Git Bash, put `MSYS_NO_PATHCONV=1` in front. |
| `INSTALL_FAILED_UPDATE_INCOMPATIBLE` | You have a build signed with another key. Remove it first ([below](#remove-it)). That also clears its settings. |
| Nothing appears over the video | Allow it: `./adb shell appops set tv.weatherclock.dashboard SYSTEM_ALERT_WINDOW allow`. Then test from the computer before you blame the remote button. |
| It works from the computer but not from the remote | Check the Action, Package and Class letter by letter ([guide](REMOTE-BUTTON.md)), and that the button app's accessibility service is still on. |
| The music stops after a few hours | YouTube is probably asking "Are you still watching?" Hide the dashboard and answer it. |
| The screensaver never starts | Something may still be playing: Android won't start it then. Check that `./adb shell settings get secure screensaver_enabled` says 1. On some TCL TVs you also need `./adb shell appops set tv.weatherclock.dashboard AUTO_START allow`. Other TVs answer that with an error, which is fine. |
| Wrong city or weather | Open the app on the TV and search for your city. A VPN on the TV makes Automatic guess wrong. |
| Rooms and calendar are missing | See what the app says: show the dashboard, then run `./adb logcat -d -s WeatherClockHome`. `token refused` means you need a new token. `no readings` means a wrong entity ID. |
| `Status unavailable` in the corner | Run `./adb logcat -d -s WeatherClockHome`. `token refused` means you need a new token. `no status` means a wrong entity ID, or that the sensor has no value in Home Assistant. |
| Rooms and calendar went missing after turning on a VPN or Tailscale | The TV may no longer find names ending in `.local`. Use the server's number address instead: `--es url http://192.168.1.20:8123`, sent as in the [settings table](HOME-ASSISTANT.md#all-settings). |
| The doorbell stays on "Connecting" | The camera must support WebRTC in Home Assistant, and the token must come from an administrator. Details: `./adb logcat -d -s WeatherClockDoorbell`. |

## Remove it

1. If you made it your screensaver, put the old one back with what you wrote down in the install guide:

   ```sh
   ./adb shell settings put secure screensaver_components <the old value>
   ```

2. Remove the app. This also deletes its settings and the token from the TV:

   ```sh
   ./adb uninstall tv.weatherclock.dashboard
   ```

3. Delete the token in Home Assistant, and the button in your button app.
