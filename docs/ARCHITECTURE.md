# Architecture

## Platform components (Supplemental PRD No. 1)

| Component | What it is | Where it lives | Status in v0.4.0 |
|---|---|---|---|
| A. Light Biology Knowledge Base | Researchers, publications, biological targets, mechanisms, effects, health objectives, conditions, contraindications and hardware, linked many-to-many | `data/schemas/knowledge/spec.json` (format `vlp-knowledge/1`), `web/js/knowledge.js`, `android/.../data/Knowledge.kt`, Knowledge Base section in both apps | Schemas, validation, import and export, versioning, backup, browser, spectrum navigator and graph in both apps. No scientific dataset installed yet; SYNTHETIC test data only |
| B. Light Exposure Protocol Database | Published protocols as reported, every unknown parameter explicitly unavailable; practical recommendations as separate records | the same dataset format; Protocols section in both apps | Protocol explorer, recommendations, comparison and device feasibility against calibration data, in both apps |
| C. Optical Characterization and Calibration | Per-device measurements with provenance and uncertainty | `calibration/`, `core/src/calibration.rs`, `core/src/measure.rs`, Android Calibration and Experiments sections | Device profiles with provenance, measurement mode, distance and brightness runs, calibration dashboard, import and export in both apps; scientific engine in the core; optional ESP32 + AS7341 sensor. Every device value still Unavailable and calibration pending (no instrument used yet) |
| D. Virtual Light Panel | The six modes and sessions | `core/`, `web/`, `android/` | Implemented (web v0.1.0, Android v0.2.0); since v0.4.0 each mode links to its knowledge records (reading only; nothing starts a protocol) |
| E. External Light Hardware Integration | Red and NIR panels, circadian fixtures, instruments, BLE/USB controllers | Planned `core` device-driver interface | Not started, apart from the optional AS7341 sensor of component C; needs separate approval. UV and high-power equipment are out of scope. |

Navigation has six sections in both apps: Knowledge Base, Protocols, Light Panel, Calibration, Experiments, Settings, all complete in v0.4.0. Knowledge Base has Browse, Spectrum, Graph and Data; Protocols has Published protocols, Practical recommendations, Compare and Device feasibility.

### Knowledge data (v0.4.0)

One specification, `data/schemas/knowledge/spec.json`, defines the eleven record types, their fields, units, enumerations, spectral regions, built-in objectives and SYNTHETIC labelling rules. `scripts/make-kb-schemas.mjs` generates from it the JSON Schemas (`data/schemas/knowledge/*.schema.json`), the templates (`data/templates/`) and [KNOWLEDGE-FIELDS.md](KNOWLEDGE-FIELDS.md); a test fails if they are out of date. Validation messages are in `data/schemas/knowledge/messages.json`.

The relational model is plain JSON with id references: a record refers to others by id, and the apps build an in-memory index of records and edges (`buildIndex`) when datasets load. Related records, region summaries and the graph come from that index; nothing needs a database or a server. Wavelengths and regions become derived nodes (`WL-630`, `REG-red`) so the graph can be navigated by spectrum.

The same rules run twice, as `web/js/knowledge.js` and `android/.../data/Knowledge.kt`: validation (structure, units, unknown-not-zero, provenance, synthetic labels, duplicates, references across datasets, patch updates, version order), library operations (store, remove with dependency check, backup, restore), search and filters, related records, the graph, protocol and recommendation categories, mode links, reference export (BibTeX, RIS, CSL-JSON, text), Markdown summaries and deep links. `scripts/knowledge-expectations.mjs` writes `tests/fixtures/knowledge/expected.json` from the web code, and the Kotlin unit tests check the Android port against it.

Datasets: bundled ones are listed in `data/knowledge/library.json` (none yet) and copied into both apps; imported ones are stored on the device (`localStorage` key `vlp.knowledge.v1` on the web, `knowledge.json` in app storage on Android) and revalidated on every start. How to prepare one: [KNOWLEDGE-DATA.md](KNOWLEDGE-DATA.md).

### Feasibility (v0.4.0)

`core/src/feasibility.rs` decides, parameter by parameter, whether a selected device can reproduce a protocol: wavelength (display emission 400 to 750 nm, measured peaks, ±10 nm comparison window for a single value), irradiance, illuminance, luminance, duration (session limits 10 s to 180 min), energy density (met only when irradiance and duration are), area, distance, bandwidth and spectrum (always needing expert comparison). Each parameter has a requirement status (unavailable, reported, derived) and a device status (unavailable, validated, measured but not validated, manufacturer or estimate), and only validated measurements can give a "met". The overall result is achievable (every core parameter met), partial, not achievable or insufficient data. The apps derive device capabilities from the v0.3.0 profiles and measurements (`deviceCapabilities`) and call the core through both ABIs. Synthetic measurements count only for SYNTHETIC test devices. Feasibility is never presented as efficacy.

### Shared scientific data

`scripts/build-web.sh` copies `data/` (schemas, knowledge, templates, CIE reference data) into the web app, and the Android build packages the same files as assets. The core holds the shared vocabulary (`core/src/evidence.rs`: seven evidence classes, five verification statuses and the nine organisational spectral regions); a test checks that the specification and the core agree.

### Scientific computation engine (v0.3.0)

`core/src/spectral.rs`, `stats.rs`, `compare.rs`, `as7341.rs`, `calc.rs` and `cie.rs`: band integration (trapezoid, no extrapolation), spectral fractions, integrated 440 to 495 nm blue irradiance, melanopic irradiance, illuminance, DER and EDI per CIE S 026, repeatability statistics (mean, sample SD, CV, SEM, Student's t 95 % interval), device comparison with propagated uncertainty, a descriptive log-log falloff fit, and AS7341 count processing. `calc.rs` decides whether each calculation may run from flags that describe the inputs (measured, calibrated, absolute, range, duration, repeats, matching conditions) and returns a status code when it may not; the reasons are in `data/schemas/calc-status.json`. Since v0.4.0 the CIE S 026 melanopic action spectrum and V(λ) are bundled (`core/src/cie_tables.rs`, generated by `scripts/build-cie-tables.mjs` from `data/reference/cie/` after checking the SHA-256 sums; CIE, CC BY-SA 4.0), so melanopic EDI and DER run from a calibrated absolute spectrum, with the same gating as before. Arrays cross both ABIs through four numbered buffers (`vlp_buf_*`), so the JNI wrappers still take only primitives.

The apps share one model: `web/js/model.js` and `android/.../data/Measurements.kt` normalise records, decide the flags, call the core and read and write files the same way; `tests/fixtures/synthetic/expected.json` is checked by both.

## Core and targets

Two deployment targets share one computational core.

```
             core/ (Rust, no dependencies)
     color · modes · sunrise · session · dose · calibration
     spectral · stats · compare · as7341 · calc · cie · feasibility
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
| `cie` | CIE S 026 melanopic action spectrum and V(λ), 380 to 780 nm at 1 nm | Bundled since v0.4.0, unchanged subset of the CIE data (CC BY-SA 4.0). |
| `feasibility` | Protocol parameters against device capabilities | Codes shared by both ABIs; see Feasibility above. |
| `evidence` | Evidence classes, verification statuses, spectral regions | Checked against the knowledge specification. |
| `jni` | `Java_io_github_jalam1001_vlp_core_VlpCore_*` wrappers of `ffi` for Android | Primitive arguments only, so no `jni` crate. Host-tested with `--features jni-host`. |

`tests/golden/core-golden.json` (1463 cases and 17 buffer sequences in v0.4.0, including the feasibility grid; generated by `cargo run --example golden`) is the consistency contract: the WASM build and the Android JNI build must return exactly these values; a core test fails if the file is out of date.

The core has no third-party dependencies, so the WASM build needs only `cargo` and the `wasm32-unknown-unknown` target (no wasm-bindgen). The web wrapper is `web/js/core.js`.

### Why intensity is linear

Software intensity multiplies linear light, then re-encodes. 50 % intensity asks the display for half its nominal light output, not half the pixel value (which would give about 21 %). A real panel's transfer curve differs from sRGB, so this is only a nominal relationship until it is measured.

## Web app (`web/`)

- `index.html`, `css/app.css`: six sections (Knowledge Base, Protocols, Light Panel, Calibration, Experiments, Settings).
- `js/knowledge.js` (data rules, no DOM) and `js/kbui.js` (v0.4.0): the Knowledge Base and Protocols sections. The graph is SVG; `#kb/ID` opens a record; `?embed=knowledge` or `?embed=protocols` shows one section without the header for embedding.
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
- v0.4.0: `ui/KbState.kt` (datasets, import, backup, restore, screen state) and `ui/KnowledgeScreen.kt` (Knowledge Base and Protocols screens; the graph is drawn on a Canvas with a tappable node list).
- No internet permission. All APKs are signed with the fixed key `android/debug.keystore` kept in the repository, so updates install over earlier versions.

## Optional sensor (`firmware/`)

An ESP32 with an AS7341 sends `vlp-sensor/1` JSON lines over USB serial and BLE (Nordic UART Service). See [firmware/README.md](../firmware/README.md). Compiled in CI; not yet tested on hardware.

## Later releases (architecture only; not implemented)

### v1.0.0 integrated platform (needs approval)
- Reviewed datasets installed; calibrated device profiles feeding the feasibility check; cross-links with the Human Vitality monograph by stable ids.

### Component E, external hardware (later, separate approval)
- A `LightSource` trait in the core (identify, capabilities with provenance, set output, stop) so a red/NIR panel or a circadian fixture plugs in beside the display, and a `Sensor` trait for instruments. Transports (BLE, USB serial) live in each app. Natural daylight is modelled as an exposure option with its own record type.
