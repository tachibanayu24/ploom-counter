# Ploom AURA observations

After pairing in My Ploom, a second Android client connected to three Japanese AURA units in sequence. All three were already connected to the phone. Each exposed five services and returned 17 successful reads, including empty values. Earlier attempts before pairing ended with Bluetooth reason 0x13. The same unit was reachable after pairing. A separate direct GATT connection to one bonded unit succeeded from a disconnected state and exposed the indication characteristic. That test did not establish independent indication delivery or automatic reconnection.

The standard Generic Access, Generic Attribute and Device Information services exposed no explicit stick counter. Service 53654010-a391-4a65-83fa-bc58084aca28 exposed a write characteristic (53654011) and an indication characteristic (53654012) with the same suffix. Neither has the read property. Another service, FEF5, exposed ten characteristics. No control or firmware commands were sent.

[JTI Italy's Data Act notice](https://www.ploom.it/it/informativa-data-act) describes three days of on-device usage metrics when sharing is disabled. It does not establish a Japanese history API, timestamp format or retention period.

## Reproduce

Build the separate debug client with `./gradlew :probe:assembleDebug`. Install the APK from probe/build/outputs/apk/debug. Grant Nearby Devices access. Select your own device, then tap 状態を読み取る. Only use the probe with a device you own. The debug client logs characteristic metadata to Android logcat. Do not publish raw logs.

To inspect an already connected Ploom without switching away from My Ploom, replace XX:YY with the final two octets of its Bluetooth address.

```sh
adb shell am instrument -w -e address XX:YY dev.tachibanayu24.probe/.ConnectedProbe
adb logcat -d -s PloomCheck:I
```

Add `-e listen true` before the instrumentation component to listen for up to 100 seconds on the phone. This only registers an Android callback. It depends on indications already being enabled by the connected client. The probe logs lengths and comparison hashes, not raw payloads.

## Live indications

The state report `31` is contextual. In the first observed session it progressed through 1, 2, 4 and 0. Ready to standby lasted approximately 300 seconds. Opening the slide without heating produced 1, then 0 about ten seconds later while the slide was still open. A charger produced 8, then 0 when disconnected. Neither a single state nor a battery report is enough to establish a session.

In two observed cycles the eight `F0` steps occurred about −18, 0, 20, 34, 41, 45, 155 and 285 seconds relative to ready. The largest difference between corresponding offsets was 28 ms. They appear to track heating stages. We do not interpret those values as individual draws or use them to prove correct insertion.

The foreground service subscribes to indications on bonded, registered devices. After subscribing, after each session and every ten minutes it sends `02 e3 00` to an idle device and resends it until the count report `35` arrives. When the session count is nonzero it sends `02 c1 00`, waits for the complete `36`–`3A` group and sends `02 c4 00` only after the record was saved or rejected for a stated reason. The debug probe above and the foreground service are separate clients.

### Queue behaviour

These points were observed on three units with firmware `M1.0014_G4` and differ from the community notes.

- `02 e3 00` answers with `30`, `33`, `9F`, `3C` and `35`, and the whole burst arrives twice. `02 c1 00` answers with `36`–`3A` only.
- `35` also arrives on its own right after a session ends.
- `02 c1 00` always returns the oldest outstanding record. With a count of zero it still returns a record, in one case the one erased a minute earlier, so the app does not send it then.
- `02 c4 00` erases every outstanding session record, not only the one that was read. One unit went from 1875 to 0 and another from 2 to 0 after a single command. The charge count stayed at 100. Records beyond the oldest are therefore unreadable, and the app erases after every session to keep the queue at one. Earlier versions never erased, so a unit whose queue My Ploom had not cleared kept returning the same old record and new sessions showed no puff data.

### Device information

After subscribing and requesting status, the service reads hardware revision (`2A27`) and software revision (`2A28`) one at a time. The hardware string contains an identifier. Only the recognized finish is retained. The local device cache stores that finish, the software version, the last charge reading and time, and the battery health reported in `33`. A disconnected device cannot provide a current level.

The three-character finish starts at offset 8 in the observed Japanese hardware strings. The [CLUB JT product catalog](https://shop.clubjt.jp/online/ProductDetail.aspx?pcd=P651L12) associates L12, L13, L14, L15 and L46 with Jet Black, Rose Gold, Navy Blue, Lunar Silver and Glacier White. L12 and L14 were checked on physical devices. Other regional codes follow the [ploom-rs mapping](https://github.com/buttovvskiii/ploom-rs/blob/main/crates/ploom-protocol/src/color.rs). Unknown codes use a neutral illustration.

### Time and duplicates

For each connection the app pairs a received `30` clock value with the phone timestamp. It estimates a session time by subtracting the difference between the device counters. This assumes both counters use the same seconds and can drift. A zero clock, incomplete group, impossible duration or record older than 24 hours is ignored. The device counter falls behind while the device is not connected: a session used away from the phone was stamped more than two minutes late after reconnecting. An estimate that ends in the future is therefore moved back so that it ends at the time it was read, and the start of such a session can still be later than the real one. Candidates pre-dating the current opt-in are also ignored. The stored timestamp is an estimate. Reading the first four payload bytes of `30` as an unsigned little-endian seconds counter put the two known ready events within 16 seconds of their stored starts. The value is relative to each device.

An independent check used charge intervals. Three stored intervals lasted 27, 13 and 15 seconds. The matching live charger events were about 28, 13 and 14 seconds apart. Using the first interval as a clock reference placed the two known ready events within 16 seconds of the corresponding session timestamps. Across a longer time span that tolerance is unverified.

Live records match by device and start time. A manual timestamp can fall anywhere during a session, and its chosen device may be wrong. Duplicate suppression allows a 30-second margin around a manual session. Attaching puff times is stricter. The app requires a single match on the same device within 30 seconds of the start. It keeps the existing timestamp, state and sync revision when it adds measurements. If the device record arrives first, the live result can confirm that same row without creating another entry. These operations use Room transactions. Repeated history is keyed by device, start counter and sequence candidate. An unmatched record counts as one stick unless it overlaps another counted entry. Only the oldest outstanding record is readable, so this cannot guarantee recovery after time away from the phone.

## Open questions

- Check independent recovery from a long loss of range with My Ploom inactive.
- Verify device clock drift, resets and sequence reuse across firmware changes.
- Compare interrupted and empty heating cycles with normal ones. Short or uncertain sessions require human confirmation.

## Record layout

See the [firmware and frame inventory](../README.md#aura-bluetooth-observations) for scope. Offsets start at zero and include length and type. Read candidate integers as unsigned little-endian. The numerical ranges below refer to the initial capture. The field boundaries incorporate the community sources below.

| Frame | Bytes (inclusive) | Evidence |
|---|---|---|
| `36` | 2–5 | Possible start time in seconds. Of 762 values, two were zero. For all 759 adjacent pairs after omitting those two, start + duration did not exceed the next start. The epoch is unknown. |
| | 6–7 | Duration in seconds, range 6–301. Exactly 300 in 596 records. Bytes 8 and 9 were both zero, but ploom-rs describes them as separate fields. |
| | 10–13 | Only `00 01 00 00` and `00 01 01 00` occurred. The varying flag may indicate the lock setting. |
| | 14–17 | 762 distinct sequence candidates spanning 764 values. Although ploom-rs labels this as a profile field, a later sequence of 524 consecutive values supports a record number on the tested units. |
| | 18–19 | Unknown. All values were multiples of five. |
| `37–39` | 2 onward | Concatenate 9 + 9 + 7 unsigned 16-bit values. In every group, nonzero values increased strictly and never exceeded the candidate duration. Two groups were all zero. Two others began with zero followed by positive offsets. Do not stop at the first zero or assume zero always means padding. |
| `3A` | 2–11 | Five candidate 16-bit fields ranged over 250–383, 0–829, 200–620, 3394–4120 and 2909–3731 respectively. No units established. |
| | 12–19 | Bytes 12–18 were zero. Byte 19 varied. |

For `F2`, bytes 2 and 3 look like a group and a one-based part number. Observed pairs were `06/01–04`, `0B/01–03`, `0C/01`, `0D/01–03` and `0E/01`. Only `06/01`, `06/02`, `0B/01` and `0C/01` changed payload in this capture. Do not treat each repetition as a new record.

In a second capture, 14 consecutive nonzero offsets were within two seconds of independently noted draws 3 through 16. The full group had 15 nonzero slots for 17 reported draws. Detection and hand timing can both be imperfect. The app does not multiply sticks by detected draws.

For `35`, read bytes 2–3 and 4–5 separately as session and charge counts. For `3B`, bytes 2–5 and 6–9 held the start and end counters. Bytes 18 and 19 on this firmware matched the charge levels at both endpoints. In `40`, bytes 2–3 increased by one for each charge record.

## Community references

- [ploom-rs protocol, sections 5 and 8](https://github.com/buttovvskiii/ploom-rs/blob/main/docs/PROTOCOL.md#8-logs) documents status, queue semantics, puff offsets and charging. The proposed 16-bit status clock does not explain the observed high bytes on our devices.
- [My Ploom Lite transport](https://github.com/Va1kyrie666/myploom-lite/blob/main/h5/aura.mjs) treats `F0` as a heating indicator and parses two pending counts in `35`.
- [Ploom BLE protocol notes in Japanese](https://github.com/dora-ryukyu/ploom_mod/blob/main/docs/Ploom_BLE_Protocol.md) also identify the log and battery report families.

These are independent projects. Keep personal captures, identifiers, and records private.
