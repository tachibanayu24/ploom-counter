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

**Experimental live detection on Android 12+.** Pair in My Ploom first. Manual logging works independently. The app listens to connected AURA devices and does not initiate a history download. Disconnected sessions can be missed.

<p align="center"><img src="docs/counter.png" width="310" alt="Daily count, seven-day chart and recent entries"></p>

## Getting started

1. Open デバイス. Choose a nearby device or type a nickname and save it. Bluetooth access is optional. For an existing bond, pair in My Ploom first.
2. Tap ＋ 1本 to record a stick. Use the arrows to log an earlier day. Tap any entry to correct the time, exclude a false start, restore it or delete it.
3. Set an optional daily limit under 設定. The indicator changes color at 80% and 100%. It does not lock your device.
4. Choose 正方形 for a rounded square with a progress arc, or 横長 for the count and limit side by side. A dash means no entries for the day. Android may delay refreshes at midnight.

Entries follow the phone's current time zone. Export CSV or JSON from 設定. Exports use UTC timestamps and device nicknames. Bluetooth addresses stay out of exports. No analytics. Network sync is optional and disabled by default. Uninstalling removes local records.

## Live recording (beta)

Register devices by Bluetooth under デバイス, then choose 設定 → 自動記録を開始（β）. This runs an Android foreground service. Keep the official client connected. The connection count indicates local listeners, not guaranteed delivery. Restart recording after a reboot or if Android stops the service.

The initial heuristic was tested against a single five-minute session. Short cycles and possible duplicates are marked 要確認. Tap a record to include or exclude it. This cannot prove that a stick was used correctly. Other heating modes may be undercounted. [Protocol observations](docs/bluetooth.md)

## Optional Logbook sync

Deploy [Logbook](https://github.com/tachibanayu24/google-health-sidecar) with the smoking migration and a dedicated 32-byte random secret encoded as hex in SMOKING_WRITE_TOKEN. In 設定 → Logbook連携, enter the HTTPS origin and that write-only token. Only connect to your own trusted server. The app stores the token in app-private storage excluded from backup.

Linking uploads existing records. The app sends a hashed event ID, revision and UTC timestamp in seconds to POST /api/smoking/sync. A null timestamp retracts a record. No raw Bluetooth frames, addresses or nicknames are uploaded. WorkManager queues changes immediately and periodically retries outstanding deliveries when online. Disconnecting stops future sync, leaving existing server data intact. Logbook groups days in Japan time while the widget follows the phone time zone.

## Build

Use JDK 17, Android SDK 35 and the included Gradle wrapper.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

The separate [BLE probe](docs/bluetooth.md) is for development. The offline import model is exercised with synthetic sessions only.

## License

[MIT](LICENSE). Independent project. Ploom and My Ploom are trademarks of their respective owners. This app is unaffiliated with Japan Tobacco.
