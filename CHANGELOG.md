# Changelog

## Unreleased

### Added

- A Home Assistant status corner, top left: the lines of one sensor, such as open doors and windows (`status`).
- An `oled` setting, off by default. It moves the scene by 1 dp a minute, dims text and icons, and turns everything but the
  doorbell black after 4 hours.

## 2.0.0 (2026-12-29)

First public release, based on [weatherclock-tv](https://github.com/matyivagyok/weatherclock-tv) 1.0.

### Added

- Overlay: the dashboard on top of a playing video, switched by a message from a button-mapping app.
- An adjustable hint of the video through the background.
- Sunrise and sunset, moon phase and air quality.
- Optional Home Assistant corners: two rooms, the next three calendar events, and the doorbell camera.
- Settings from a computer over ADB, with scripts that keep the token hidden.
- Fahrenheit or Celsius.

### Changed

- A new app ID, `tv.weatherclock.dashboard`, so it can be installed next to the original.
- The content stays in the center instead of moving a little every minute. On an OLED TV, keep that in mind if you leave it
  on for many hours.
