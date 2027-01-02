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

## AURA Bluetooth observations

**Tested on three Japanese Ploom AURA units showing firmware `M1.0014` in My Ploom 1.1.11 on Android 17.** To check each unit, select it in My Ploom, then open **… → Ploomデバイス詳細 → ファームウェアバージョン**. This is the version displayed when checked after capture, not the version that necessarily produced every stored record. These are observations from one live heating cycle and one history stream, not a vendor specification.

On service `53654010-a391-4a65-83fa-bc58084aca28`, the characteristic starting with `53654012` delivered indications. All 13,001 captured frames followed `[remaining byte count][type][payload]`. Types below are hex. Lengths include the two header bytes. The observations are reproducible from the capture. Meanings in the last column are hypotheses unless independently confirmed.

| Type | Bytes | Observed | Interpretation |
|---|---:|---|---|
| `31` | 5 | Payload `01 → 02 → 04 → 00`, each followed by two zero bytes | State. The last three transitions matched preheat, ready and end. The precise trigger for `01` is unknown. |
| `34` | 7 | On another unit, a 16-bit value rose by one roughly every 68–71 s across 21 frames. The next byte varied from 49 to 52. | Periodic report, purpose unknown. No evidence of a stick count. |
| `35` | 6 | One frame about 0.2 s after the end, payload `6d 06 64 00` | Unknown. Timing alone does not establish an end marker. |
| `36` | 20 | First frame in each of 762 five-frame groups of types `36 37 38 39 3A` | Likely session header with relative time, duration and sequence number. |
| `37` | 20 | Nine 16-bit slots | Possible event offsets 1–9. |
| `38` | 20 | Nine more slots | Possible offsets 10–18. |
| `39` | 16 | Seven more slots | Possible offsets 19–25. The slot count does not establish a puff limit. |
| `3A` | 20 | Last frame of each group, 762 distinct payloads | Additional per-record data. Units unknown. |
| `3C` | 4 | `5e 00` before heating, `5a 00` after. My Ploom later showed 90% on one unit. | Likely battery percentage (94 → 90). Needs a simultaneous comparison. |
| `F0` | 3 | Single byte advanced from 0 to 8 at irregular intervals, starting **during preheat** | Live event counter. Not verified as puffs. |
| `F2` | 12–20 | 9,154 frames, 12 group/part pairs but only 16 distinct payloads | Repeated multipart data. Meaning unknown. |

**Counting caveat.** Relative to `31 02`, the first two `F0` increments arrived at +5.5 s and +23.5 s. Ready arrived at +23.5 s and end at +323.6 s. One increment preceded ready and seven followed it, the first just 41 ms later. Neither eight nor seven is a verified puff count. The app uses these events as supporting evidence only. [Byte offsets, exceptions and capture procedure](docs/bluetooth.md#record-layout)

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
