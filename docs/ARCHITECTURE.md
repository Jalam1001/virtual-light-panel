# Architecture

## Platform components (Supplemental PRD No. 1)

| Component | What it is | Where it lives | Status in v0.3.0 |
|---|---|---|---|
| A. Light Biology Knowledge Base | Entries by wavelength, target, response, objective; beneficial and harmful effects, mechanisms, clinical and emerging evidence, open questions | `data/knowledge/` against `data/schemas/knowledge-entry.schema.json` | Schema and empty index |
| B. Light Exposure Protocol Database | Published protocols as reported, every unknown parameter marked unknown, never auto-recommended | `data/protocols/` against `data/schemas/protocol.schema.json` | Schema and empty index |
| C. Optical Characterization and Calibration | Per-device measurements with provenance and uncertainty | `calibration/`, `core/src/calibration.rs`, `core/src/measure.rs`, Android Calibration and Experiments sections | Device profiles with provenance, measurement mode, distance and brightness runs, calibration dashboard, import and export in both apps; scientific engine in the core; optional ESP32 + AS7341 sensor. Every device value still Unavailable and calibration pending (no instrument used yet) |
| D. Virtual Light Panel | The six modes and sessions | `core/`, `web/`, `android/` | Implemented (web v0.1.0, Android v0.2.0, both v0.3.0) |
| E. External Light Hardware Integration | Red and NIR panels, circadian fixtures, instruments, BLE/USB controllers | Planned `core` device-driver interface | Not started, apart from the optional AS7341 sensor of component C; needs separate approval. UV and high-power equipment are out of scope. |

Navigation has six sections in both apps: Knowledge Base, Protocols, Light Panel, Calibration, Experiments, Settings. Light Panel, Calibration and Experiments are complete in both. Calibration holds the measurement mode, distance and brightness runs, device profiles and the optional sensor; Experiments holds the dashboard, the measurement list and details, device comparison, import and export (and, on Android, the v0.2.0 session records). Knowledge Base and Protocols are labelled placeholders that already read the shared data files (they show "Loaded 0 ...").

### Shared scientific data

Knowledge and protocol records are JSON files outside the application code (`data/`). `scripts/build-web.sh` copies them into the web app, and the Android build packages the same files as assets. `data/schemas/record.schema.json` describes the Android records export. The core holds only the shared vocabulary (`core/src/evidence.rs`: the five evidence classes and the nine organisational spectral bands), and a test checks that the schema codes and the core agree. Adding datasets later is a data change, not a code rewrite: drop files in `data/knowledge/` or `data/protocols/`, list them in the index, and both apps load them.

Rules carried by the schemas: unknown stays `{"status": "unknown", "value": null}`; `recommended` defaults to false; `ocular: true` protocols are never offered as self-treatment; an RGB selection is never recorded as a verified wavelength.

### Scientific computation engine (v0.3.0)

`core/src/spectral.rs`, `stats.rs`, `compare.rs`, `as7341.rs`, `calc.rs` and `cie.rs`: band integration (trapezoid, no extrapolation), spectral fractions, integrated 440 to 495 nm blue irradiance, melanopic irradiance, illuminance, DER and EDI per CIE S 026, repeatability statistics (mean, sample SD, CV, SEM, Student's t 95 % interval), device comparison with propagated uncertainty, a descriptive log-log falloff fit, and AS7341 count processing. `calc.rs` decides whether each calculation may run from flags that describe the inputs (measured, calibrated, absolute, range, duration, repeats, matching conditions) and returns a status code when it may not; the reasons are in `data/schemas/calc-status.json`. The CIE S 026 weighting tables are not bundled in v0.3.0, so melanopic EDI and DER report status 9 (tables not available) even with a calibrated spectrum. Arrays cross both ABIs through four numbered buffers (`vlp_buf_*`), so the JNI wrappers still take only primitives.

The apps share one model: `web/js/model.js` and `android/.../data/Measurements.kt` normalise records, decide the flags, call the core and read and write files the same way; `tests/fixtures/synthetic/expected.json` is checked by both.

## Core and targets

Two deployment targets share one computational core.

```
             core/ (Rust, no dependencies)
     color · modes · sunrise · session · dose · calibration
     spectral · stats · compare · as7341 · calc · cie
                  |                         |
          wasm32 C ABI (ffi.rs)      JNI wrapper (jni.rs)
                  |                         |
     web/ (HTML, CSS, JS, PWA)     android/ (Kotlin, APK)
```

## Core (`core/`)

| Module | Responsibility | Notes |
|---|---|---|
| `color` | sRGB transfer functions (IEC 61966-2-1), Planckian-locus colour temperature (Kim et al. 2002 cubic approximation, 1667 to 25000 K), XYZ to linear sRGB, intensity scaling and mixing in linear light | All results are *nominal* sRGB. NaN and out-of-range input clamp to safe values (black). |
| `modes` | The six modes, defaults, per-channel ranges, experimental flags | Amber forces blue to 0 and caps green; green and red are single-channel. |
| `sunrise` | Mired-interpolated colour from 1700 K to the final temperature; three intensity profiles | Brightness never decreases; tested for per-frame step size. |
| `session` | Exposure timer state machine (idle, running, paused, completed, stopped), fade envelope | Time is passed in, so it is deterministic. Duration 10 s to 180 min. |
| `dose` | D = I × t / 1000 and its inverse | Takes only measured or sourced irradiance. Never derived from RGB or lux. |
| `calibration` | Value-with-provenance model | Measured, manufacturer, estimated or unavailable; usability rules. |
| `measure` | Measurement targets (red, green, blue, white, cyan, amber, custom) | Pixel values only; never wavelengths. |
| `safety` | Thermal rule (warn at Moderate, stop at Severe or headroom 1.0) and hardware brightness clamp | Shared so every platform stops at the same point. |
| `ffi` | `extern "C"` functions for WebAssembly | Colours packed 0xRRGGBB; unknown mode returns black. |
| `spectral` | Validation, interpolation, band integration and fractions, melanopic and photopic weighting | Inputs are measured spectra only; NaN outside the measured range. |
| `stats` | Repeatability statistics, Student's t, log-log fit | Two-pass mean and SD; t quantile by bisection on the incomplete beta. |
| `compare` | Difference and ratio of two means with uncertainty | Unknown uncertainty stays unknown. |
| `as7341` | Gain, integration time, full scale, saturation, dark correction, basic counts | Relative units only. |
| `calc` | Gating: flags in, status code out | Shared reasons in `data/schemas/calc-status.json`. |
| `cie` | CIE S 026 tables | Not bundled in v0.3.0 (`AVAILABLE = false`). |
| `jni` | `Java_io_github_jalam1001_vlp_core_VlpCore_*` wrappers of `ffi` for Android | Primitive arguments only, so no `jni` crate. Host-tested with `--features jni-host`. |

`tests/golden/core-golden.json` (473 cases and 8 buffer sequences in v0.3.0, generated by `cargo run --example golden`) is the consistency contract: the WASM build and the Android JNI build must return exactly these values; a core test fails if the file is out of date.

The core has no third-party dependencies, so the WASM build needs only `cargo` and the `wasm32-unknown-unknown` target (no wasm-bindgen). The web wrapper is `web/js/core.js`.

### Why intensity is linear

Software intensity multiplies linear light, then re-encodes. 50 % intensity asks the display for half its nominal light output, not half the pixel value (which would give about 21 %). A real panel's transfer curve differs from sRGB, so this is only a nominal relationship until it is measured.

## Web app (`web/`)

- `index.html`, `css/app.css`: six sections (Knowledge Base, Protocols, Light Panel, Calibration, Experiments, Settings). Knowledge Base and Protocols are labelled placeholders.
- `js/model.js`, `js/calibration.js`, `js/charts.js` (v0.3.0): the shared measurement model, the Calibration and Experiments sections, and SVG charts with tooltips and a data table for each chart. Web Serial and Web Bluetooth connect the optional sensor where the browser supports them.
- `js/app.js`: UI, the illumination surface (`#light`) and its animation loop. Each frame asks the core for the colour and the fade envelope and paints only when the colour changes.
- `js/store.js`: presets, history, settings and the last configuration in `localStorage`. Nothing leaves the device.
- `sw.js`: offline support. All files are stored on install. The page and `version.json` are fetched network-first when online so updates appear; everything else is served from the stored copy. On start the app compares `version.json` with its own version and refreshes the stored copy once if they differ.
- Browser APIs used: Fullscreen API, Screen Wake Lock API (where supported), Page Visibility (pauses the session when hidden). WebAssembly runs in the browser sandbox and has no hardware access beyond browser permissions.

## Android app (`android/`)

- Kotlin, Jetpack Compose (Material 3), `minSdk` 33 (Android 13), `targetSdk` 35; ABIs `arm64-v8a` and `x86_64`. Gradle builds the core with `cargo-ndk` and packages `data/` and `calibration/devices/` as assets.
- `SessionActivity` shows the light. Each vsync (Choreographer) asks the core for the session state, envelope and colour, so timing never depends on UI recomposition. `DisplayController` applies window brightness (`screenBrightness`, no permission), immersive mode (`WindowInsetsController`), `FLAG_KEEP_SCREEN_ON`, and restores the window's original values when the session ends.
- Leaving the screen (`onStop`: Home, another app, screen off, lock) ends the session. Back, Escape, double tap and STOP end it at once.
- `PowerManager` thermal status listener plus `getThermalHeadroom` every 10 s where supported, through the core's `safety` rule. Battery from the sticky battery intent; ambient light from `Sensor.TYPE_LIGHT` (uncalibrated lux). `Build` and `Display` for identification, resolution, refresh rates, HDR and gamut.
- Records (`data/Records.kt`, schema `data/schemas/record.schema.json`) are saved in app-private storage after every session and measurement and exported as JSON or CSV through a `FileProvider` share intent or the system file picker.
- v0.3.0: measurements and device profiles in `data/MeasureStore.kt` (app-private), the screens in `ui/CalibrationScreen.kt` and `ui/ExperimentsScreen.kt`, charts in `ui/Charts.kt`, and the optional sensor over Bluetooth Low Energy (`sensor/BleSensor.kt`, Nordic UART Service; Nearby devices permission, no location).
- No internet permission. All APKs are signed with the fixed key `android/debug.keystore` kept in the repository, so updates install over earlier versions.

## Optional sensor (`firmware/`)

An ESP32 with an AS7341 sends `vlp-sensor/1` JSON lines over USB serial and BLE (Nordic UART Service). See [firmware/README.md](../firmware/README.md). Compiled in CI; not yet tested on hardware.

## Later releases (architecture only; not implemented)

### v0.4.0 Knowledge and protocol database
- Datasets supplied after literature review are loaded from `data/` in both apps; the Knowledge Base links entries to modes (`related_modes`) and protocols, and the Protocols section shows each record's consumer-display feasibility.
- Each topic records: evidence for the mechanism, evidence for clinical effectiveness, required optical characteristics, what consumer displays can do, open questions; each claim linked to a verified reference with an evidence grade.

### Component E, external hardware (later, separate approval)
- A `LightSource` trait in the core (identify, capabilities with provenance, set output, stop) so a red/NIR panel or a circadian fixture plugs in beside the display, and a `Sensor` trait for instruments. Transports (BLE, USB serial) live in each app. Natural daylight is modelled as an exposure option with its own record type.
