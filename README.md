<p align="center"><img src="docs/widgets.png" width="360" alt="App icon and both widgets showing six sticks against a limit of fifteen"></p>
<h1 align="center">Ploom Counter</h1>
<p align="center">
  <strong>Track sticks across multiple devices from your Android home screen.</strong><br>
  One daily total, battery levels for each device and a seven-day chart.
</p>
<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue.svg" alt="MIT"></a>
  <img src="https://img.shields.io/badge/Android-12%2B-3DDC84" alt="Android 12+">
</p>

**Android 12+ · experimental auto-recording.** Each device needs an initial bond in My Ploom. After that, Ploom Counter tries to reconnect directly. A disconnected session can be missed. The count represents saved entries.

<p align="center">
  <img src="docs/counter.png" width="280" alt="Daily total, optional limit and recent entries">
  <img src="docs/dark.png" width="280" alt="The same screen in dark mode">
</p>

## Getting started

1. Tap デバイスを登録 or open 設定 → デバイス. Use 近くのPloomを検索 to register your paired devices. For manual logging, add a nickname or leave the device unspecified.
2. Turn on 自動記録. The home screen shows up to three devices per row. A green dot indicates a connection. 前回 marks an older battery reading. Tap a device for battery health, firmware, nickname and the stick count for the selected day.
3. Tap **＋** at the bottom to add an entry. Tap a saved entry to see its duration and puff timing, correct the time, exclude a false start, restore it or delete it.
4. Tap a bar or the date to browse earlier days. Tap 今日 to return. On large displays the summary and history appear side by side.
5. Tap the count or flag to set an optional daily limit. The color changes at 80% and 100%. The app does not lock the device.
6. Choose 正方形 for a rounded square or 横長 to include the last seven days. The rightmost bar represents today. Android may delay refreshes at midnight.

<p align="center">
  <img src="docs/devices.png" width="265" alt="Device details and charge levels">
  <img src="docs/session.png" width="265" alt="Puff timings within one session">
</p>

The app counts nonzero puff timestamps from complete device records. Each tick represents one puff reported by the device. The count can differ from a manual tally. **吸引 未取得** means the timing data is missing. Heating progress is never used to estimate a puff count.

Entries follow the phone's time zone. CSV and JSON exports in 設定 include UTC timestamps, nicknames, state, duration in seconds, puff count and comma-separated offsets in seconds. Missing values are blank. No Bluetooth addresses are exported. Network sync is optional and off by default. Uninstalling removes local records.

## Live recording (beta)

The foreground service subscribes to indications from registered, bonded devices. It tries to resume after restart or app update when enabled. The status reports local subscriptions. It cannot guarantee delivery. 未接続 means no device is ready to report sessions.

The current rule counts a complete preheat and ready cycle lasting about five minutes with multiple heating progress updates. Short cycles and possible duplicates go to 要確認. A complete cycle does not prove inhalation. A reversed stick may still produce a full cycle. Other modes may be undercounted.

**Offline limits.** The app requests status and can request the oldest outstanding session. It never advances the device queue by erasing logs. Further records can arrive during My Ploom sync. Complete records with a usable device clock from the last 24 hours and after enabling recording are compared with saved entries. Unmatched sessions are marked 要確認, excluded from totals until approved. A disconnected session may never be delivered.

## AURA Bluetooth observations

Three Japanese Ploom AURA devices reported `M1.0014_G4` over Bluetooth (`2A28`). My Ploom 1.1.11 on Android 17 displayed `M1.0014`. Select a device and open **… → Ploomデバイス詳細 → ファームウェアバージョン**. Older stored sessions may come from other firmware.

This is an independent interpretation of two captures. Frame bytes are `[remaining length][type][payload]`. The table gives hex types and observed total lengths. The [ploom-rs protocol notes](https://github.com/buttovvskiii/ploom-rs/blob/main/docs/PROTOCOL.md) and [My Ploom Lite](https://github.com/Va1kyrie666/myploom-lite/blob/main/h5/aura.mjs) informed the interpretation. Neither is a vendor specification.

| Type | Bytes | Meaning and evidence |
|---|---:|---|
| `30` | 17 | Status. The first four payload bytes look like a device clock in seconds. |
| `31` | 5 | State changes. Opening the cover coincided with `01`, preheat with `02`, ready with `04`, charging with `08`. Standby `00` can precede closing the cover. |
| `33` | 3 | Battery health per both community implementations. Distinct from charge level. |
| `34` | 7 | Charging report. During charging the first payload byte rose from 84 to 85, matching the next level report. |
| `35` | 6 | Outstanding session and charge counts. One report of 5 and 2 was followed by exactly five session and two charge records. |
| `36` | 20 | Session header with start counter, duration and flags. |
| `37`, `38`, `39` | 20, 20, 16 | Up to 25 puff offsets in seconds. In one comparison 17 manually timed draws produced 15 nonzero slots. |
| `3A` | 20 | Session measurements. Energy and voltage fields are proposed by ploom-rs. |
| `3B`, `40` | 20, 16 | Charge interval, levels and metadata. A live 27-second interval matched a stored 27-second interval. |
| `3C` | 4 | Battery percentage. The observed value 85 matched My Ploom. |
| `9F` | 13 | Part of the status response. Payload not independently decoded. |
| `F0` | 3 | Heating progress. Values 1–8 repeated within 28 ms of their respective offsets in two cycles despite different draws. Do not count these as puffs. |
| `F2` | 12–20 | Multipart diagnostics. Field meanings vary by subtype. |

[Field offsets, clock assumptions, exceptions and verification](docs/bluetooth.md#record-layout)

## Optional Logbook sync

Deploy [Logbook](https://github.com/tachibanayu24/google-health-sidecar) with the smoking migration and a dedicated 32-byte random secret encoded as hex in SMOKING_WRITE_TOKEN. In 設定 → Logbook, enter the HTTPS origin and that write-only token. Only connect to your own trusted server. The app stores the token in app-private storage excluded from backup.

Linking uploads existing records. The app sends a hashed event ID, revision and UTC timestamp in seconds to POST /api/smoking/sync. A null timestamp retracts a record. Puff counts, offsets, duration, battery readings, raw Bluetooth frames, addresses and nicknames stay on the phone. WorkManager queues changes immediately and periodically retries outstanding deliveries when online. Disconnecting stops future sync, leaving existing server data intact. Logbook groups days in Japan time while the widget follows the phone time zone.

## Build

Use JDK 17, Android SDK 35 and the included Gradle wrapper. The default build uses an illustration in each device’s color. To use the product photos shown in the screenshots, run `./scripts/fetch-aura-images.sh` before building. This optional script downloads five WebP files from the [official CLUB JT store](https://shop.clubjt.jp/online/ProductDetail.aspx?pcd=P651L12) and verifies each SHA-256 digest. The app makes no image requests at runtime.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

Run `./gradlew :app:connectedDebugAndroidTest` with an emulator to check Room transactions in both arrival orders.

The separate [BLE probe](docs/bluetooth.md) is for development. The public tests use synthetic data.

## License

[MIT](LICENSE). The product photographs belong to their respective owners and are excluded from the MIT license. Ploom and My Ploom are trademarks of their respective owners. This app is unaffiliated with Japan Tobacco.
