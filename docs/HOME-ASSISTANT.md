# Home Assistant: rooms, calendar and doorbell

All of this is optional. Without it you still get the clock, weather, sun, moon and air quality.

**You need** a working [Home Assistant](https://www.home-assistant.io/) on the same home network as the TV, and the app
installed on the TV ([install guide](INSTALL.md)), with your computer still connected to the TV.

The app only **reads** from Home Assistant, and only what you list below. Whatever you don't set stays hidden.

## 1. Make a token

A token is like a password made for one app. **Anyone who has it can control your home through Home Assistant, so don't
paste it into a chat, an email, an issue here, or your AI agent.**

1. In Home Assistant, click your **name** at the bottom left, then the **Security** tab.
2. At the bottom, under **Long-lived access tokens**, choose **Create token**. Name it `TV dashboard`.
3. **Copy it.** It is shown only once.

The doorbell needs a token from an **administrator** account. Rooms and the calendar work with any account that can see them.

## 2. Send it to the TV

Download this project (green **Code** button → **Download ZIP**) and unzip it. Open a terminal in that folder. The script
asks for the token, and it stays hidden while you paste. Use your own TV and Home Assistant addresses, and the full path
to `adb` if it isn't installed for the whole computer.

**Windows**

```powershell
powershell -ExecutionPolicy Bypass -File scripts\set-home.ps1 -Tv 192.168.1.50:5555 -Ha http://homeassistant.local:8123 -Adb C:\path\to\platform-tools\adb.exe
```

**Mac or Linux**

```sh
ADB=/path/to/platform-tools/adb bash scripts/set-home.sh 192.168.1.50:5555 http://homeassistant.local:8123
```

You should see `Done: the TV has the address and the token.` Then it lists the names of things in your home you can show.
Those names are called *entity IDs* and look like `climate.living_room`.

> `http://` is only accepted for an address inside your home, because it isn't encrypted. Use `https://` for anything else.

## 3. Choose what to show

Send only the lines you want, with your own names. If a value has spaces, keep the single quotes.

**Up to two rooms.** Use a thermostat (`climate.…`) or a temperature sensor (`sensor.…`):

```sh
./adb shell "am broadcast -n tv.weatherclock.dashboard/.HomeConfigReceiver -a tv.weatherclock.dashboard.SET_HOME --es room1 climate.living_room --es name1 'Living room'"
./adb shell "am broadcast -n tv.weatherclock.dashboard/.HomeConfigReceiver -a tv.weatherclock.dashboard.SET_HOME --es room2 sensor.bedroom_temperature --es name2 Bedroom --es humidity2 sensor.bedroom_humidity"
```

**One calendar:**

```sh
./adb shell "am broadcast -n tv.weatherclock.dashboard/.HomeConfigReceiver -a tv.weatherclock.dashboard.SET_HOME --es calendar calendar.family"
```

Everyone in the room can read it, so pick a calendar you are happy to show.

**A doorbell**, with the thing that changes when someone rings, and the camera:

```sh
./adb shell "am broadcast -n tv.weatherclock.dashboard/.HomeConfigReceiver -a tv.weatherclock.dashboard.SET_HOME --es chime event.front_door_chime --es camera camera.front_door"
```

The camera has to support **WebRTC** in Home Assistant 2024.11 or newer. We tested a Google Nest doorbell. The picture
appears for 20 seconds, without sound, and only while the dashboard or screensaver is on screen.

**A status corner**, top left, with a few short lines such as open doors and windows. It shows the text of one sensor, so
you decide in Home Assistant what it says:

1. In Home Assistant: **Settings → Devices & services → Helpers → Create helper → Template → Sensor**.
2. Name it `TV status` and paste a template. This one names what is open and hides the corner when nothing is:

   ```jinja
   {% set doors = {'binary_sensor.front_door': 'Front door', 'binary_sensor.kitchen_window': 'Kitchen window'} %}
   {% set ns = namespace(lines=[]) %}
   {% for id, name in doors.items() %}
     {% if is_state(id, 'on') %}{% set ns.lines = ns.lines + ['!' ~ name ~ ' open'] %}
     {% elif not has_value(id) %}{% set ns.lines = ns.lines + ['!' ~ name ~ ': no reading'] %}{% endif %}
   {% endfor %}
   {{ ns.lines[:5] | join('|') or 'clear' }}
   ```

3. Send its name to the TV:

   ```sh
   ./adb shell "am broadcast -n tv.weatherclock.dashboard/.HomeConfigReceiver -a tv.weatherclock.dashboard.SET_HOME --es status sensor.tv_status"
   ```

`|` starts a new line, and `!` at the start of a line makes it amber. Keep it to five short lines: Home Assistant allows
255 characters. The text refreshes every 30 seconds. If the first answer fails, or none comes for 2 minutes, the
corner says `Status unavailable` ([what to do](TROUBLESHOOTING.md)). It is a convenience, not an alarm: don't rely on it for smoke, water or security.

Hide and show the dashboard to see the changes. Rooms and the calendar refresh every 5 minutes.

## All settings

| Key | What it is | Example |
|---|---|---|
| `url` | Home Assistant's address | `http://homeassistant.local:8123` |
| `token` | The token (use the script) | |
| `room1`, `room2` | Thermostat or temperature sensor | `climate.living_room` |
| `name1`, `name2` | The name on screen | `'Living room'` |
| `humidity1`, `humidity2` | Humidity sensor, if the thermostat has none | `sensor.bedroom_humidity` |
| `calendar` | The calendar | `calendar.family` |
| `chime` | What changes when someone rings | `event.front_door_chime` |
| `camera` | The doorbell's camera | `camera.front_door` |
| `units` | `fahrenheit` or `celsius`, for the weather | `celsius` |
| `peek` | How much video shows through, 0 to 80 | `3` |
| `status` | The sensor with the status lines | `sensor.tv_status` |
| `oled` | `yes` for an OLED TV ([what it does](INSTALL.md#oled-tvs)) | `yes` |

- **See what is set** (the token itself is never shown): send it with no settings.

  ```sh
  ./adb shell am broadcast -n tv.weatherclock.dashboard/.HomeConfigReceiver -a tv.weatherclock.dashboard.SET_HOME
  ```

- **Remove one:** give it the value `none`, for example `--es calendar none`.
- **Remove everything, including the token:** `--ez clear true`. Then delete the token in Home Assistant too.

Only a computer connected with ADB can change these. Other apps on the TV can't.

## Test it

Show the dashboard, then try the doorbell without anyone at the door:

```sh
./adb shell am broadcast -a tv.weatherclock.dashboard.TEST_DOORBELL
```
