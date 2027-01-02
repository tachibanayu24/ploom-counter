<p align="center"><img src="docs/widgets.png" width="400" alt="Ploom Counter icon, square widget and wide widget showing 6 sticks out of 15"></p>
<h1 align="center">Ploom Counter</h1>
<p align="center">
  <strong>Track how many sticks you use across multiple Ploom AURA devices.</strong><br>
  See today's total and hourly heatmap on your Android home screen.<br>
  Open the app for a seven-day chart, battery levels and puff times for each session.
</p>
<p align="center">
  <a href="LICENSE"><img src="https://img.shields.io/badge/license-MIT-blue.svg" alt="MIT license"></a>
  <img src="https://img.shields.io/badge/Android-12%2B-3DDC84" alt="Android 12 or later">
</p>

<p align="center">
  <img src="docs/counter.png" width="280" alt="Daily total, seven-day chart, three devices and recent sessions">
  <img src="docs/dark.png" width="280" alt="The home screen in dark mode">
</p>

## Getting started

[Build and install the app](#build) on Android 12 or later. The interface is in Japanese. To log a stick manually, tap **＋**, choose a time and optionally select a device. Manual logging works without Bluetooth.

### Automatic recording (beta)

1. Pair each AURA once in My Ploom.
2. In Ploom Counter, tap **Register a device** (デバイスを登録) or open **Settings → Devices** (設定 → デバイス).
3. Tap **Find nearby Ploom devices** (近くのPloomを検索) and grant Nearby devices access. Select a device or use **Register all** (まとめて登録).
4. Turn on **Automatic recording** (自動記録). A green dot next to a device name indicates a connection.

A foreground service listens for session events and reconnects to each registered device. You can leave the app closed. After a reboot or app update, the service tries to resume automatically. If the app shows **Recording stopped** (自動記録 停止中), open Devices and tap **Resume automatic recording** (自動記録を再開).

**Sessions can be missed while the phone is out of range.** A disconnected device (未接続) cannot send live updates. After reconnecting, the app can recover only the oldest session the device still holds, and it counts that session.

## Home screen widgets

<p align="center"><img src="docs/hourly.png" width="380" alt="Wide widget showing 6 sticks, a limit of 15, the last session at 10:37 and 24 hourly cells"></p>

The **wide widget** shows today's count across all devices. Each cell represents one hour, from midnight on the left to 11 pm on the right. Brighter shades of mint mean 1, 2, 3 or 4+ sticks in that hour. The time on the right (前回) is the most recent counted session today. For live sessions, this is when the device finished preheating. Manual entries and corrections use the time you select. Narrow layouts omit labels as needed.

The **square widget** shows the count inside a rounded tile. Set a daily limit to add a progress arc. [See both widgets without a limit](docs/widgets-no-limit.png).

Both widgets use the phone's local time and omit excluded entries and sessions awaiting review. Android may delay the refresh at midnight.

## In the app

- **History.** Tap a bar in the seven-day chart or select a date to browse earlier entries. Tap **Today** (今日) to return. [Larger screens](docs/fold.png) show the summary and history side by side.
- **Daily limit.** Tap the count or flag to set a limit. The count changes color at 80% and 100%. The limit only affects the display. The app never locks the device.
- **Devices.** Compare battery levels on the home screen. A reading marked 前回 is the last known level. Tap a device for the reading time, battery health, firmware, nickname and stick count for the selected day.
- **Sessions.** Tap an entry to see its duration, puff count and puff times. You can correct the time, include a session (集計に含める), exclude a false start (集計から除外) or delete the entry.

<p align="center">
  <img src="docs/devices.png" width="265" alt="Device details and battery readings">
  <img src="docs/session.png" width="265" alt="Duration and puff timing for one session">
</p>

## How counting works

The app uses the heating cycle to infer when a stick was used. A live session counts as soon as the device reaches the ready state and then returns to standby, even when it ends early, because a heated stick is spent. A session found only in the device record counts too. Opening the cover or plugging in a charger alone never adds a stick.

Only possible duplicates go to review (要確認): an automatic entry that overlaps a manual entry or another counted entry from the same device. A missing end event can leave a session unrecorded. Heating without a stick counts as one.

Puff counts come from the nonzero time offsets in a complete device record. In one comparison, a hand tally of 17 puffs corresponded to 15 recorded offsets. **Puff data unavailable** (吸引 未取得) means the app has no timing data for that entry.

### Recovery after disconnection

The app reads puff data on its own and does not need My Ploom to be running. After each session, on reconnecting and every ten minutes, it asks an idle device how many session records are outstanding. If there are any, it reads the oldest one, saves it and then erases the device's outstanding session records. The device only ever returns the oldest record and its erase command clears all of them, so records beyond the oldest cannot be read. This happens when several sessions take place out of range of the phone. Erased records never reach My Ploom.

The app uses the device clock to estimate start times. It considers complete records from the past 24 hours that started after you enabled automatic recording. It attaches puff times only when it finds one matching entry on the same device within 30 seconds of the start. Ambiguous matches wait for more evidence. [Clock assumptions and duplicate handling](docs/bluetooth.md#time-and-duplicates)

## Data and export

The app stores records locally. Uninstalling removes local records. From [Settings](docs/settings.png), export CSV or JSON with UTC timestamps, device nicknames, count status, duration in seconds, puff count and comma-separated puff offsets in seconds. Missing values are blank. Exports omit Bluetooth addresses.

The app keeps a seven-day activity log on the phone for troubleshooting: connection changes, the type and length of each Bluetooth frame, the content of clock and session-record frames, and why each session was counted or set aside. **Settings → Export activity log** (動作ログを書き出し) saves it as a text file. The log holds the last two octets of each Bluetooth address and no nicknames.

### Optional Logbook sync

Sync is off by default. On your own [Logbook](https://github.com/tachibanayu24/google-health-sidecar) server, apply `0022_smoking.sql` and set the web worker's `SMOKING_WRITE_TOKEN` to a dedicated 32-byte random secret encoded as hex. Under **Settings → Logbook**, enter the HTTPS origin and the same write-only token. The app stores the token in private storage excluded from backup.

Linking includes existing entries. WorkManager queues each change immediately and schedules retries for unsent records when online. The periodic job uses a 15-minute interval. Android controls the exact timing. Tap **Sync now** (今すぐ同期) to request another attempt. Disconnecting stops future sync and leaves existing server data intact.

Each record sent to `POST /api/smoking/sync` contains a hashed event ID, a revision and a UTC timestamp in seconds. A `null` timestamp retracts a record. Puff data, duration, battery readings, raw Bluetooth frames, addresses and nicknames stay on the phone. Logbook groups days in Japan time.

## AURA Bluetooth observations

Three Japanese Ploom AURA devices reported software revision `M1.0014_G4` over Bluetooth (`2A28`). My Ploom 1.1.11 on Android 17 displayed `M1.0014` under **… → Ploomデバイス詳細 → ファームウェアバージョン**. Older stored sessions may come from other firmware.

The devices sent **BLE GATT indications** on characteristic `53654012-a391-4a65-83fa-bc58084aca28`. Each frame starts with a one-byte remaining length and a one-byte type. The byte counts below include those two bytes and exclude Bluetooth transport headers.

**One stored session occupied 96 bytes across five frames** (`36`–`3A`, 20 + 20 + 20 + 16 + 20 bytes). Individual fields are much smaller. The battery percentage occupies one byte. Each puff offset occupies two bytes.

Frames `37`–`39` contain 50 bytes of puff offsets in groups of 9, 9 and 7. Each unsigned little-endian value gives seconds from the start of the session. A zero can appear before a valid offset. In a timed comparison, 14 consecutive offsets matched hand-timed puffs 3 through 16 within two seconds.

The table summarizes two captures and draws on [ploom-rs](https://github.com/buttovvskiii/ploom-rs/blob/main/docs/PROTOCOL.md) and [My Ploom Lite](https://github.com/Va1kyrie666/myploom-lite/blob/main/h5/aura.mjs). These are independent observations. Some fields remain tentative.

| Type (hex) | Bytes | Meaning and evidence |
|---|---:|---|
| `30` | 17 | Status. The first four payload bytes appear to be a device clock in seconds. |
| `31` | 5 | State change. Opening the cover coincided with `01`, preheat with `02`, ready with `04` and charging with `08`. Standby `00` can precede closing the cover. |
| `33` | 3 | Both community implementations interpret this as battery health. |
| `34` | 7 | Charging report. The first payload byte rose from 84 to 85, matching the next battery level report. |
| `35` | 6 | Outstanding session and charge counts. One report of 5 and 2 was followed by exactly five session records and two charge records. |
| `36` | 20 | Session header with a start counter, duration, flags and a possible sequence number. |
| `37`, `38`, `39` | 20, 20, 16 | Up to 25 puff offsets in seconds. |
| `3A` | 20 | Session measurements. ploom-rs suggests energy and voltage fields. Units remain unverified. |
| `3B`, `40` | 20, 16 | Charge interval, levels and metadata. A live 27-second interval matched a stored 27-second interval. |
| `3C` | 4 | Battery percentage. The observed value 85 matched My Ploom. |
| `9F` | 13 | Part of the status response. Payload meaning remains unknown. |
| `F0` | 3 | Likely heating progress. Steps 1–8 occurred within 28 ms of their corresponding times across two cycles with different puff patterns. The app excludes these events from puff counts. |
| `F2` | 12–20 | Likely multipart diagnostics. Field meanings vary by subtype. |

[Field offsets, exceptions and verification](docs/bluetooth.md#record-layout)

## Build

Use JDK 17, Android SDK 35 and the included Gradle wrapper. The default build uses illustrations in the detected device colors. For the product photos shown in the screenshots, run `./scripts/fetch-aura-images.sh` before building. This optional script downloads five WebP files from the [official CLUB JT store](https://shop.clubjt.jp/online/ProductDetail.aspx?pcd=P651L12) and verifies their SHA-256 digests. The files stay outside Git. The app makes no image requests at runtime.

```sh
./gradlew :app:testDebugUnitTest :app:lintDebug :app:assembleDebug
adb install -r app/build/outputs/apk/debug/app-debug.apk
```

For a quick trial, download and unpack the `ploom-counter-debug` artifact from a successful [GitHub Actions run](https://github.com/tachibanayu24/ploom-counter/actions/workflows/android.yml). Signing keys can differ between runs. To keep local history across updates, build with the same signing key each time.

Run `./gradlew :app:connectedDebugAndroidTest` with an emulator to test Room transactions, event ordering, edits and deletions. Tests and screenshots use synthetic data. The separate [BLE probe](docs/bluetooth.md) is for development.

## License

[MIT](LICENSE). Product photos belong to their respective owners and are excluded from the MIT license. Ploom and My Ploom are trademarks of their respective owners. This independent project is unaffiliated with Japan Tobacco.
