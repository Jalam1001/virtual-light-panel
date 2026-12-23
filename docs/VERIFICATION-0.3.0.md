# Verification report: Virtual Light Panel v0.3.0

Commit tested: see "Final run" at the end (branch `v0.3.0`, merged to `main` for the release). Date: 2026-12-23.

This report covers **software verification only**. Two things are separate and still pending:

- **Physical validation**: no lux meter, radiometer, spectrometer or AS7341 was used. No optical value of any device was measured.
- **Device calibration**: every bundled device profile (Galaxy Tab A9+ SM-X210, Galaxy S26, OnePlus 8 Pro, generic monitor) has every optical value Unavailable and calibration status Pending. No profile values were invented or estimated.

Every automated Android result below is from **emulators**, and every web result is from headless Chromium in CI. On hardware, the owner installed the released APK on his OnePlus 8 Pro and reported that it works (see Physical device).

## Physical device

| Device | Step | Expected | Actual | Result |
|---|---|---|---|---|
| OnePlus 8 Pro | Install the released v0.3.0 APK over v0.2.0 and use it | installs and works | owner reported 2026-12-23 03:45 UTC: "Apk work" | PASS (hardware, owner's check; which features he checked was not itemised) |
| Samsung Galaxy Tab A9+ (SM-X210) | all | | | NOT TESTED |
| Samsung Galaxy S26 | all | | | NOT TESTED |
| Any device | optical measurements with an instrument | | | NOT TESTED (no instrument yet); calibration pending |


## Environment

| Item | Value |
|---|---|
| Core and web | GitHub Actions, ubuntu-24.04, Rust stable (`wasm32-unknown-unknown`), Node 22, Playwright headless Chromium at tablet landscape, tablet portrait, phone and desktop sizes |
| Android build | GitHub Actions, ubuntu-24.04, JDK 17, Rust stable with cargo-ndk, AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01, compileSdk and targetSdk 35, minSdk 33 |
| Emulator 1 | Android 13 (API 33), Google APIs x86_64, `pixel_6`, 1080 × 2400, 420 dpi, phone |
| Emulator 2 | Android 16 (API 36), Google APIs x86_64, `pixel_tablet`, 2560 × 1600, 320 dpi, tablet |
| Emulator 3 | Android 16 (API 36), Google APIs x86_64, `pixel_7`, 1080 × 2400, 420 dpi, phone |
| Release APK | `io.github.jalam1001.vlp`, versionName 0.3.0, versionCode 300, arm64-v8a and x86_64, APK Signature Scheme v2, certificate SHA-256 `497ce280a74ca5f4df2e23f01d81059b52f5afcb3bb3ec114ed0f768a68a8a3e` (the committed `android/debug.keystore`, unchanged since v0.2.0) |
| Firmware | arduino-cli with esp32:esp32 3.1.1 and the Adafruit AS7341 library, board `esp32:esp32:esp32` |

Evidence: `ci-evidence` (core, WASM and browser logs, Playwright JSON, screenshots) and `evidence/android-api33-phone`, `evidence/android-api36-tablet`, `evidence/android-api36-phone` (unit test XML, raw instrumentation output, screenshots, logcat, upgrade log, signature report, checksums). Firmware: the artifact `vlp-as7341-firmware` of the Firmware workflow.

## Results

| Area | Test | Expected | Actual | Result |
|---|---|---|---|---|
| Core | Rust unit tests with the JNI entry points (`--features jni-host`): spectral 7, stats 6, calc 5, as7341 3, compare 2 and the v0.2.0 modules | all pass | 71 passed, 0 failed | PASS |
| Core | Golden file is current | committed file equals generated | equal | PASS |
| Consistency | WASM core returns the 473 golden values and the 8 buffer sequences | exact colours, numbers to 1e-12, null for unavailable | all match | PASS |
| Consistency | Android JNI core returns the same 473 values and 8 sequences (`CoreGoldenTest`) | same | all match on all 3 | PASS (emulator) |
| Web model | WASM, shared data and model tests (`tests/wasm/*.test.mjs`) | all pass | 38 passed | PASS |
| Android model | JVM tests of `Measurements.kt` against the host core, including parity with the web model through `tests/fixtures/synthetic/expected.json` | all pass | MeasurementsTest 11 passed, RecordExportTest 5 passed | PASS |
| Web | Browser tests, 19 per size × 4 sizes (v0.2.0 tests kept, 7 new calibration tests) | all pass | 76 passed | PASS |
| Android | Instrumented tests (`AppFlowTest` t01 to t12, `CoreGoldenTest` 2) | all pass | 14 passed on each emulator | PASS (emulator) |
| Android | Release APK installs over the published v0.2.0 APK (checksum verified) without uninstalling, launches and keeps running | versionName 0.3.0, same first install time (app data kept), no crash | as expected on all 3 | PASS (emulator) |
| Firmware | `vlp-as7341.ino` compiles for ESP32 | compiles | compiled, binary in the artifact | PASS (compile only) |
| Firmware | Runs on an ESP32 with an AS7341; packets read by both apps over USB, BLE and log file | | | NOT TESTED (no hardware) |
| Hardware | Android app on the OnePlus 8 Pro | installs and works | owner's check, see Physical device | PASS (hardware) |
| Hardware | Android app on the Galaxy Tab A9+ and Galaxy S26 | | | NOT TESTED |

## Calculations against reference examples

All inputs are the labelled SYNTHETIC fixtures (a fictional "Synthetic test device") or hand-made test data. The expected values were worked out by hand, independently of the code.

| Case | Expected | Actual (web and Android) | Result |
|---|---|---|---|
| Energy density, calibrated radiometer, readings 0.52, 0.50, 0.51, 0.49 W/m², 600 s | 0.505 W/m² = 0.0505 mW/cm²; 0.0505 × 600 / 1000 = 0.0303 J/cm² | 0.0303 J/cm², labelled "from SYNTHETIC input" | PASS |
| Same readings from an uncalibrated meter | Unavailable, "instrument not calibrated" (code 2) | code 2 | PASS |
| Flat absolute calibrated spectrum, 0.002 W/(m² nm), 380 to 780 nm | blue 440 to 495 nm: 0.002 × 55 = 0.11 W/m² = 0.011 mW/cm²; fraction 55/400 = 13.75 %; energy density over 300 s: 0.08 mW/cm² × 300 / 1000 = 0.024 J/cm² | 0.011 mW/cm², 13.75 %, 0.024 J/cm² | PASS |
| Relative spectrum from an uncalibrated spectrometer, with 150 lx | every spectral calculation unavailable (code 5); no melanopic EDI from lux | code 5; mEDI unavailable | PASS |
| Melanopic EDI and DER with a calibrated absolute spectrum | Unavailable, "CIE tables not available" (code 9), because the CIE S 026 tables are not bundled | code 9 | PASS |
| RGB settings and lux alone | no irradiance, spectrum or melanopic value is produced | none produced | PASS |
| Repeatability, 410.2, 409.1, 411.0 lx | mean 410.1, sample SD √0.91 = 0.954, 95 % CI ± t(0.975, 2) × SD/√3 = 4.303 × 0.551 = 2.37 | mean and SD to 1e-12, CI to 1e-6 | PASS |
| Student's t quantiles | standard table, for example t(0.975, 1) = 12.706205, t(0.975, 10) = 2.228139, t(0.975, 30) = 2.042272 | match the table values in the core test | PASS |
| AS7341 F2, raw 1830, 1842, 1821, dark 13, gain 8×, ATIME 29, ASTEP 599 | mean 1831, corrected 1818; integration 30 × 600 × 2.78 µs = 50.04 ms; basic counts 1818 / (8 × 50.04) = 4.541 | 1818 and 4.541; marked relative | PASS |
| Device comparison | computed only when light, settings, distance and orientation match (otherwise code 12); unknown uncertainty stays unknown | as expected | PASS |
| Distance series | measured points only, one series per light, instrument and brightness; falloff exponent fitted descriptively only with three or more points; no inverse-square value is generated | as expected | PASS |

## Workflow checks

| Workflow | Web | Android |
|---|---|---|
| Device profiles: four bundled devices, all values Unavailable, calibration pending; a value other than Unavailable is refused without a source; Validated is refused without genuine measurements, who, when and method | PASS | PASS (emulator) |
| Measurement mode: the seven lights, hardware brightness (Android only, stated as unavailable in the browser), software intensity, duration, full-screen light from the core, then the reading form with repeats, provenance, instrument, distance, environment and notes | PASS | PASS (emulator: red at 60 % brightness and 50 % intensity for 10 s, readings saved with every setting) |
| Early stop (Esc or double tap) is recorded as stopped early | PASS | PASS (emulator, v0.2.0 tests) |
| Distance and brightness run with the five PRD distances and user distances, step by step | PASS | PASS (emulator: 15-step run, first step recorded) |
| Synthetic fixtures labelled SYNTHETIC in lists, details, charts and exports; never counted as a device's measurements | PASS | PASS (emulator) |
| Dashboard: brightness and distance curves, spectral channels, repeatability, missing parameters, provenance, instruments | PASS | PASS (emulator; screenshots reviewed) |
| JSON and CSV export and import, both directions between the apps | PASS | PASS (JVM test imports the web CSV; emulator round trip) |
| Sensor log import, dark correction, attach to a measurement | PASS | PASS (JVM test; Bluetooth connection NOT TESTED) |
| v0.2.0 features (six modes, sessions, presets, history, records, export) | PASS | PASS (emulator) |

## Open defects and limits

- Melanopic EDI and DER are implemented but switched off: the official CIE S 026 tables are not bundled because the CIE site can't be reached from this build environment. Bundling them needs the owner's decision.
- The firmware is compile-checked only. USB serial (web), Bluetooth (web and Android) and the sensor itself are not tested.
- Browser limits: hardware brightness can't be set or read; Web Serial and Web Bluetooth work only in Chromium-based browsers.
- The upgrade test confirms that the app data directory is kept and the app starts; it did not create v0.2.0 records through the v0.2.0 interface first.
- Hardware: only the owner's install check on the OnePlus 8 Pro. The Galaxy Tab A9+ and Galaxy S26 are not tested.

## Final run

- Commit `30d689a` on `main` (tag `v0.3.0`). CI and Pages: core, WASM and 76 browser tests passed, deployed, and the live-site check passed 76 of 76 against https://jalam1001.github.io/virtual-light-panel/. Android: 14 of 14 instrumented tests and the v0.2.0 upgrade passed on all 3 emulators. Firmware: compiled.
- Release published by the owner 2026-12-23 03:15 UTC. Checked 03:18 UTC: 7 assets (both APK names, APK-SIGNATURE.txt, SHA256SUMS.txt, VERIFICATION-0.3.0.md, the web zip, the WASM core); every SHA-256 matches SHA256SUMS.txt; the APK is 19,651,952 bytes, signed with certificate SHA-256 `497ce280…8a3e`; the website's `releases/latest/download/virtual-light-panel.apk` link returns the same file (SHA-256 `8ee90851…e49f`); the release WASM core is byte-identical to the live site's (`7ad5847d…5739`).
- The released APK was built by the release workflow from the same commit as the emulator-tested build; the two builds are not byte-identical.
- This section was added after publishing, so the copy of this report attached to the release ends before it.
