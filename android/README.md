# Virtual Light Panel for Android (v0.4.0)

A native Kotlin app on the same Rust core as the web app. It adds what a browser cannot do: hardware (window) brightness, immersive full screen, screen-awake control, device, display, battery, thermal and ambient light sensor readings, and, since v0.3.0, the optical measurement and calibration workflow (device profiles, measurement mode with a reading form, distance and brightness runs, the calibration dashboard, measurement import and export, and the optional AS7341 sensor over Bluetooth), plus local session records with JSON and CSV export, and, since v0.4.0, the Knowledge Base and Protocols sections (browser, spectrum navigator, knowledge graph, dataset import, backup and restore, protocol explorer, comparison and device feasibility; see [docs/KNOWLEDGE-DATA.md](../docs/KNOWLEDGE-DATA.md)). It works offline, has no internet permission and needs no account.

- Package: `io.github.jalam1001.vlp` (debug builds: `io.github.jalam1001.vlp.debug`)
- Android 13 (API 33) and later, targets API 35
- ABIs: `arm64-v8a` (phones and tablets) and `x86_64` (emulators)

## Install

Download `virtual-light-panel.apk` from the [latest release](https://github.com/Jalam1001/virtual-light-panel/releases/latest) (or the link in the web app's Settings) and open it. Android asks once to allow installs from your browser or file manager. Later versions install over this one because every release is signed with the same key.

## Layout

```
android/
  app/src/main/java/io/github/jalam1001/vlp/
    core/       VlpCore.kt (JNI to libvlp_core.so), mode and measurement metadata
    data/       Configuration, presets, records (Store.kt, Records.kt); measurements, profiles, files and runs (Measurements.kt, MeasureStore.kt)
    device/     Device, display, battery, thermal and light sensor readings
    sensor/     BleSensor.kt (optional AS7341 sensor, Nordic UART Service)
    session/    SessionActivity (full-screen light), DisplayController (apply and restore)
    ui/         MainActivity and the six sections (Compose, Material 3)
  app/src/test/         JVM unit tests (export; the measurement model against the host-built core)
  app/src/androidTest/  Instrumented tests (core golden values, full app flows, screenshots)
  ci/emulator-tests.sh  What CI runs on each emulator
```

## How it uses the core

`core/src/jni.rs` exports `Java_io_github_jalam1001_vlp_core_VlpCore_*` functions that wrap the same C ABI the web app calls through WebAssembly. They pass only numbers, so no `jni` crate is needed. `tests/golden/core-golden.json` holds 473 reference values and 8 buffer sequences produced by the Rust core; the WASM build (`tests/wasm/golden.test.mjs`) and the Android build (`CoreGoldenTest`) must both return exactly these, so the two apps compute the same colours, limits and timings.

## Native behaviour

- **Hardware brightness.** Set through the session window's `screenBrightness`. No permission, and the system brightness setting is never written: the window's own setting disappears with it, so the screen goes back to the user's brightness when the session ends, the app goes to the background, or the app crashes. Software intensity (linear-light scaling of pixel values) is a separate control and a separate record field.
- **Immersive full screen.** System bars hidden (swipe from an edge shows them briefly); the light fills the display cutout too.
- **Screen awake.** `FLAG_KEEP_SCREEN_ON` while a session runs, if enabled in Settings.
- **Safe interruption.** Going Home, switching apps, the screen turning off or the device locking ends the session at once and records it as interrupted. Back, double tap and STOP end it immediately.
- **Thermal monitoring.** `PowerManager` thermal status: Moderate shows a warning; Severe or higher, or a headroom forecast of 1.0 or more, ends the session (rule in `core/src/safety.rs`). Headroom is checked every 10 s where the device supports it.
- **Device information.** Manufacturer, model, Android version, physical resolution, density, refresh rates, HDR and wide colour gamut, brightness setting and mode, ambient light sensor (uncalibrated lux), battery level, charging and temperature. Anything the device does not provide is shown as Unavailable or Not supported.

## Measurement mode

Calibration → Measure: pick the device, red, green, blue, white, cyan, amber or custom RGB, hardware brightness, software intensity and duration, the instrument and its calibration status, and the distance and orientation. The settings are shown before the full-screen light starts; when it ends, the reading form opens for repeated readings, the environment, an optional spectrum file and notes. RGB values are requested pixel values, never measured wavelengths; brightness and intensity are settings, never measured irradiance. Distance and brightness runs, device profiles and the optional sensor are the other Calibration tabs; Experiments holds the dashboard, the measurement list, device comparison and import and export. The procedure is in [docs/MEASUREMENT-PROCEDURE.md](../docs/MEASUREMENT-PROCEDURE.md).

## Records and export

Every light session is also saved as a v0.2.0-style record (device identification, times, mode, RGB, hardware brightness, software intensity, planned and actual exposure, ambient light sensor reading if available, battery, thermal status, instrument readings, distance, notes). Experiments → Session records → Share JSON / Share CSV uses Android's share sheet; Save JSON / CSV file writes through the system file picker. The JSON format is described by `data/schemas/record.schema.json`.

## Build

Requirements: JDK 17, Android SDK with platform 35, Android NDK (r26 or later), Rust with the Android targets, and `cargo-ndk`.

```sh
rustup target add aarch64-linux-android x86_64-linux-android
cargo install cargo-ndk
export ANDROID_HOME=$HOME/Android/Sdk            # your SDK
export ANDROID_NDK_HOME=$ANDROID_HOME/ndk/<version>
cd android
./gradlew testDebugUnitTest assembleDebug        # unit tests and a debug APK
./gradlew assembleRelease                        # release APK (unsigned without the key, see below)
```

Gradle runs `cargo ndk` itself (task `buildRustCore`) and copies the shared data files from `data/` and `calibration/devices/` into the APK's assets. Pass `-PskipRust` if `app/src/main/jniLibs/` already holds the libraries.

Instrumented tests on a connected device or emulator: `./gradlew connectedDebugAndroidTest`.

### Signing

Every APK, debug and release, is signed with the fixed test key in `android/debug.keystore` (alias `androiddebugkey`, password `android`), the same approach as the project's LaTeX calculator. Because the key never changes, each new version installs over the previous one without an uninstall. It is a public key pair: it shows the APK was built from this project's build files, not who built it, so install VLP only from this repository's releases or its website. Never replace the key, or updates stop installing. Certificate SHA-256: `49:7C:E2:80:A7:4C:A5:F4:DF:2E:23:F0:1D:81:05:9B:52:F5:AF:CB:3B:B3:EC:11:4E:D0:F7:68:A6:8A:8A:3E`.

## Continuous integration

`.github/workflows/android.yml` builds the core for both ABIs, runs the host JNI tests, the JVM unit tests, builds the debug, test and release APKs, then runs every instrumented test on three emulators (Android 13 phone, Android 16 tablet, Android 16 phone). It also installs and launches the release APK on each. Results, screenshots and logs are pushed to the `evidence/android-<emulator>` branches. Emulator results are not hardware results; see `docs/VERIFICATION-0.3.0.md`. The workflow also installs the published v0.2.0 APK first and checks that this build installs over it with the app data kept.
