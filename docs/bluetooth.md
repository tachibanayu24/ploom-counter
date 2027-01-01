# Ploom AURA observations

After pairing in My Ploom, a second Android client connected to three Japanese AURA units in sequence. All three were already connected to the phone. Each exposed five services and returned 17 successful reads, including empty values. Earlier attempts before pairing ended with Bluetooth reason 0x13. The same unit was reachable after pairing. A standalone reconnect with the official client inactive is untested.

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

A local listener on the characteristic starting with 53654012 received five-byte notifications. In one observed cycle the third byte of type 0x31 progressed through 1, 2, 4 and 0. The last interval lasted about 300 seconds. A separate 0xF0 value incremented during the session. Its meaning is unconfirmed. The detector uses increments as supporting evidence and never treats each increment as a stick.

When My Ploom resumed in the foreground, a series of historical records arrived. The sequence-like field and time offsets have no verified UTC conversion. The app ignores historical frames rather than assigning them to the day of receipt.

## Open questions

- Test a bonded reconnect after closing the official client and compare across devices.
- Check whether documented usage exports include per-device timestamps and persistent event IDs. Never attribute a multi-day cumulative delta to the day of reconnect.
- Compare normal use, cap movements and interrupted sessions. A completed heating cycle alone cannot prove that the stick was inserted correctly. Keep human corrections when importing overlapping batches.
