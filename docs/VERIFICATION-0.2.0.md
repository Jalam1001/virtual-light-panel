# Verification report: Virtual Light Panel v0.2.0

Commit tested: `f904cc9` (branch `android`, merged to `main` for the release). Date: 2026-12-22.

**Emulator results, plus the owner's hardware checks.** The automated results here come from emulators. On hardware, the owner installed the released APK on the Samsung Galaxy Tab A9+, confirmed the first launch, and then ran his own spot checks on the Tab A9+ and the OnePlus 8 Pro. The individual steps of the written tablet procedure ([TABLET-TESTING.md](TABLET-TESTING.md#android-app-v020)) beyond step 2 were not run one by one. The Samsung Galaxy S26 is NOT TESTED.

## Physical device

| Device | Step | Expected | Actual | Result |
|---|---|---|---|---|
| Samsung Galaxy Tab A9+ (SM-X210), Android 16 | 1. Download the released APK from the website link in Chrome and install it | installs | owner reported 2026-12-22 21:11 UTC: "it worked" | PASS (hardware) |
| Samsung Galaxy Tab A9+ | 2. First launch in landscape | opens on Light Panel, six sections in a rail on the left, header "v0.2.0 · works offline" | as expected; his screenshot of Calibration also showed live ambient light 10.0 lux (uncalibrated) and battery 88 % | PASS (hardware) |
| Samsung Galaxy Tab A9+ and OnePlus 8 Pro (Android 13) | Owner's own spot checks | app works | owner reported 2026-12-22 23:44 UTC: "I did few check-in, they all worked" | PASS (hardware, owner's checks; which features he checked was not itemised) |
| Samsung Galaxy Tab A9+ | 3 to 13 of the written procedure, one by one | see TABLET-TESTING.md | not run as individual steps | NOT TESTED individually |
| Samsung Galaxy S26, Android 16 | all | | | NOT TESTED |

The released files were also checked after publishing (2026-12-22 21:03 UTC): 7 assets, every SHA-256 in SHA256SUMS.txt matches, the APK is 19,066,968 bytes and signed with certificate SHA-256 `497ce280…8a3e`, the website's `releases/latest/download/virtual-light-panel.apk` link returns that APK, and the release WASM core is byte-identical to the live site's.

## Environment

| Item | Value |
|---|---|
| Build | GitHub Actions, ubuntu-24.04, JDK 17 (Temurin), Rust stable with `aarch64-linux-android` and `x86_64-linux-android`, cargo-ndk, the runner's latest Android NDK, AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01, compileSdk and targetSdk 35, minSdk 33 |
| Emulator 1 | Android 13 (API 33), Google APIs x86_64, `pixel_6` profile, 1080 × 2400, 420 dpi, portrait phone |
| Emulator 2 | Android 16 (API 36), Google APIs x86_64, `pixel_tablet` profile, 2560 × 1600, 320 dpi, landscape tablet |
| Emulator 3 | Android 16 (API 36), Google APIs x86_64, `pixel_7` profile, 1080 × 2400, 420 dpi, portrait phone |
| Release APK | `io.github.jalam1001.vlp`, versionName 0.2.0, versionCode 200, ABIs arm64-v8a and x86_64 (`libvlp_core.so` 347 KB and 376 KB), APK Signature Scheme v2 verified, certificate SHA-256 `497ce280a74ca5f4df2e23f01d81059b52f5afcb3bb3ec114ed0f768a68a8a3e` (the committed `android/debug.keystore`) |

Evidence (logs, raw instrumentation output, screenshots, logcat, release-launch screenshot, checksums) is on the branches `evidence/android-api33-phone`, `evidence/android-api36-tablet`, `evidence/android-api36-phone`; web test evidence is on `ci-evidence`.

## Results

| Area | Test | Expected | Actual | Result |
|---|---|---|---|---|
| Core | Rust unit tests with the JNI entry points compiled (`--features jni-host`) | all pass | 46 passed, 0 failed | PASS |
| Core | Golden file is current (`core/tests/golden.rs`) | committed file equals generated | equal | PASS |
| Consistency | WASM build returns the 246 golden values (`tests/wasm/golden.test.mjs`) | exact for colours, 1e-12 for numbers | all 246 match | PASS |
| Consistency | Android JNI build returns the same 246 values (`CoreGoldenTest`) on each emulator | same | all 246 match on all 3 | PASS (emulator) |
| Web | WASM interface and shared-data tests | all pass | 16 passed | PASS |
| Web | Browser tests (headless Chromium, tablet, phone and desktop sizes), incl. the new APK link in Settings | all pass | 48 passed | PASS |
| Android | JVM unit tests: JSON and CSV export, CSV quoting and formula guard, configuration round trips | all pass | 5 passed | PASS |
| Install and launch | Release APK installs, `am start` cold launch, process still running after 6 s, no FATAL in logcat | runs | running on all 3 (launch 1.8 s on API 33) | PASS (emulator) |
| Offline | APK requests no INTERNET permission (t01) | no permission | none requested | PASS (emulator) |
| Six modes | Each mode selectable; preview colour equals the core's; experimental notice only on L.05 and L.06 (t01) | as stated | as stated | PASS (emulator) |
| Six modes | Each mode lights the screen with the core's colour after the 3 s fade (sunrise within 3 pixel levels of the core at that moment) (t10) | 6 lit sessions, 6 records | 6 and 6 | PASS (emulator) |
| Native brightness | Session window `screenBrightness` = 0.40 as set; Screen + gives 0.50 without changing software intensity; Light + gives 0.35 without changing brightness (t02) | independent controls | as expected | PASS (emulator) |
| Full screen | System bars hidden during the session (window insets report them not visible) (t02) | hidden | hidden | PASS (emulator) |
| Screen awake | `FLAG_KEEP_SCREEN_ON` set during the session (t02) | set | set | PASS (emulator) |
| Restoration | After STOP: window brightness back to the original (system brightness), keep-awake cleared, bars shown; the main window's brightness was never changed (t02); same after Back, Home, screen lock and thermal stop (t03, t05, t06, t07) | restored | restored in every case | PASS (emulator) |
| Pause and resume | Pause: light goes to 0 and remaining time freezes for 2 s (within 50 ms); Resume: time runs again (t03) | as stated | as stated | PASS (emulator) |
| Immediate termination | STOP button (real touch) (t02), Back key (t03), double tap (real touches) (t04) | ends at once, recorded | ends, reasons "stopped", "stopped (Back)", "stopped (double tap)" | PASS (emulator) |
| Safe interruption | Home ends the session (t05); screen off and lock ends it (t06) | recorded as interrupted, settings restored | as stated | PASS (emulator) |
| Thermal | Moderate shows a warning and continues; Severe ends the session (t07) | warn, then stop | warning shown, ended "stopped: device too warm (thermal status Severe)" | PASS (emulator; the thermal status was injected, the emulator never gets warm) |
| Exposure timing | 10 s measurement ends by itself: record exposure 10.0 s ± 0.05, wall time 9.5 to 13 s (t08) | completes on time | 10.0 s recorded, completed | PASS (emulator) |
| Measurement mode | Targets selectable; settings shown in a dialog before start; full-screen colour equals the core's for red at 50 % intensity; window brightness 0.60 as set (t08) | as stated | as stated | PASS (emulator) |
| Records | Record holds device, times, mode, RGB 255,0,0, brightness 0.6, intensity 0.5; instrument, reading 123.4 lux, distance 30 and notes saved from the editor (t08) | saved | saved | PASS (emulator) |
| Export | JSON (schema `vlp-records/1`) and CSV written; share intent is ACTION_SEND through the FileProvider and the content URI returns the same bytes; tapping Share JSON opens the Android share sheet (t08) | as stated | as stated | PASS (emulator) |
| Safety limit | Settings limit 50 % caps panel intensity, measurement intensity and in-session + (t09) | capped at 50 % | 50 % | PASS (emulator) |
| Unsupported capabilities | Calibration lists every capability as Available / Not supported; live ambient light, battery, thermal and headroom rows present (t11) | labelled | labelled (screenshots) | PASS (emulator) |
| Six sections | Knowledge Base, Protocols, Light Panel, Calibration, Experiments, Settings all open (t11) | open | open | PASS (emulator) |

All 12 instrumented test classes and methods (11 app flows plus the golden test) passed on each emulator: `OK (12 tests)` three times.

## Defects found and fixed during verification

- The light was driven by a Compose frame loop that did not run reliably; moved to Choreographer vsync callbacks, so timing and completion no longer depend on UI recomposition.
- Long values squeezed their labels into a column of letters (record editor, "Device"); values now wrap.
- HUD Screen + button was cut off on phones; controls now sit in two rows with the value between − and +.
- Phone mode tiles truncated names ("Blue-enrich"); phones now show two tiles per row.
- Status bar icons were dark on the dark background on light-theme devices; system bars now use light icons.
- Back did not reach the session while Android's one-time "viewing full screen" notice had window focus. Back now ends a session through the system back callback, the key event and key down. On a real device that notice appears once; while it is showing, the first Back closes the notice (see limitations).

## Known limitations

- Physical-device testing so far is the Tab A9+ install and first launch plus the owner's own spot checks on the Tab A9+ and OnePlus 8 Pro; the written procedure's steps 3 to 13 were not run one by one, and the Galaxy S26 is untested. Emulator results do not show real brightness levels, real sensor readings, real thermal behaviour or real display timing.
- Hardware brightness is the window brightness setting (0 to 1). How it maps to light output is device-specific and unmeasured; adaptive brightness is overridden only for the session window.
- The ambient light sensor is uncalibrated and sits next to the screen, so it reads the screen's own light too. The emulator sensor reads 0 lux.
- Thermal headroom is a device forecast that many devices do not provide; then it is reported as Not supported and only the thermal status is used.
- The first time any app hides the system bars, Android shows a one-time "viewing full screen" notice; while it is showing, the first Back press closes that notice rather than the session. STOP and double tap still work.
- Records are kept in app-private storage; uninstalling the app deletes them. Export first.
- Measurement records are preliminary infrastructure, not optical calibration (v0.3.0). RGB values are not wavelengths; brightness settings are not irradiance.
- The signing key is public (owner's choice, as in his earlier projects): anyone could sign an APK with it. Install only from this repository's releases or website.
- The web app gained version 0.2.0 and the APK link; the measurement mode and record export are Android-only in this release.

## Recommendations for v0.3.0

- Record itemised hardware results where it matters for v0.3.0 (brightness restoration, thermal stop, measurement timing on the Tab A9+), and test the Galaxy S26.
- Optical characterisation: measure each test device with a reference instrument (luminance meter or spectroradiometer) across the measurement targets and hardware brightness steps, and store the values with provenance in `calibration/devices/` against `calibration/schema.json`.
- Use those calibration values in the core's planned `spectral` module (blue fraction, melanopic EDI, irradiance) and only then enable exposure calculations in the app.
- Bring the measurement mode and JSON/CSV record export to the web app, sharing the record schema.
- Optional BLE sensor (ESP32 with AS7341) feeding raw channel counts into measurement records, labelled relative until calibrated.
