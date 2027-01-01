<p align="center"><img src="docs/widgets.png" width="360" alt="Small and wide Android widgets showing six sticks against a limit of fifteen"></p>
<h1 align="center">Ploom Counter</h1>
<p align="center">
  <strong>Track sticks across multiple devices from your Android home screen.</strong><br>
  One daily total, an optional limit, and a seven-day chart.
</p>
<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue.svg" alt="MIT"></a>
  <img src="https://img.shields.io/badge/Android-12%2B-3DDC84" alt="Android 12+">
</p>

**Manual entry only.** This experimental app can discover nearby Ploom devices and list paired devices. It cannot retrieve usage history yet. The Japanese UI labels counters as manual in the app. Widgets show recorded totals, which can be incomplete.

<p align="center"><img src="docs/counter.png" width="310" alt="Daily count, seven-day chart and recent entries"></p>

## Getting started

1. Open デバイス. Choose a nearby device or type a nickname and save it. Bluetooth access is optional. For an existing bond, pair in My Ploom first.
2. Tap ＋ 1本 to record a stick. Use the arrows to log an earlier day. Tap any entry to correct the time, exclude a false start, restore it or delete it.
3. Set an optional daily limit under 設定. The indicator changes color at 80% and 100%. It does not lock your device.
4. Choose 正方形 for a rounded square with a progress arc, or 横長 for the count and limit side by side. A dash means no entries for the day. Android may delay refreshes at midnight.

Entries follow the phone's current time zone. Export CSV or JSON from 設定. Exports use UTC timestamps and device nicknames. Bluetooth addresses stay out of exports. No account, analytics or Internet permission. Uninstalling removes local records.

## Build

Use JDK 17, Android SDK 35 and the included Gradle wrapper.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The separate [BLE probe](docs/bluetooth.md) is for development. No automated recording or background sync is enabled. Mock sessions exercise the import logic in unit tests only.

## License

[MIT](LICENSE). Independent project. Ploom and My Ploom are trademarks of their respective owners. This app is unaffiliated with Japan Tobacco.
