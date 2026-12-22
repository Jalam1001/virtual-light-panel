# Architecture

## Platform components (Supplemental PRD No. 1)

| Component | What it is | Where it lives | v0.1.0 status |
|---|---|---|---|
| A. Light Biology Knowledge Base | Entries by wavelength, target, response, objective; beneficial and harmful effects, mechanisms, clinical and emerging evidence, open questions | `data/knowledge/` against `data/schemas/knowledge-entry.schema.json` | Schema and empty index |
| B. Light Exposure Protocol Database | Published protocols as reported, every unknown parameter marked unknown, never auto-recommended | `data/protocols/` against `data/schemas/protocol.schema.json` | Schema and empty index |
| C. Optical Characterization and Calibration | Per-device measurements with provenance and uncertainty | `calibration/` and `core/src/calibration.rs` | Schema, data model, four device files with every value Unavailable |
| D. Virtual Light Panel | The six modes and sessions | `core/`, `web/` | Implemented (web) |
| E. External Light Hardware Integration | Red and NIR panels, circadian fixtures, instruments, BLE/USB controllers | Planned `core` device-driver interface | Not started; needs separate approval. UV and high-power equipment are out of scope. |

Navigation has six sections: Knowledge Base, Protocols, Light Panel, Calibration, Experiments, Settings. Light Panel is complete; the rest are labelled placeholders that already read the shared data files (Knowledge Base and Protocols show "Loaded 0 ...").

### Shared scientific data

Knowledge and protocol records are JSON files outside the application code (`data/`). `scripts/build-web.sh` copies them into the web app; the Android build will package the same directory as assets. The core holds only the shared vocabulary (`core/src/evidence.rs`: the five evidence classes and the nine organisational spectral bands), and a test checks that the schema codes and the core agree. Adding datasets later is a data change, not a code rewrite: drop files in `data/knowledge/` or `data/protocols/`, list them in the index, and both apps load them.

Rules carried by the schemas: unknown stays `{"status": "unknown", "value": null}`; `recommended` defaults to false; `ocular: true` protocols are never offered as self-treatment; an RGB selection is never recorded as a verified wavelength.

### Scientific computation engine (planned, v0.3.0)

Wavelength-band integration, spectral weighting, blue fraction (including integrated 440 to 495 nm irradiance), melanopic EDI, irradiance and energy density, and device-versus-protocol comparison will be added to `core/` as a `spectral` module. They take only measured spectral data; without it they return unavailable, not an estimate. Energy density (D = I × t / 1000) is already in `core/src/dose.rs`.

## Core and targets

Two deployment targets share one computational core.

```
             core/ (Rust, no dependencies)
     color · modes · sunrise · session · dose · calibration
                  |                         |
          wasm32 C ABI (ffi.rs)      JNI wrapper (v0.2.0)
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
| `ffi` | `extern "C"` functions for WebAssembly | Colours packed 0xRRGGBB; unknown mode returns black. |

The core has no third-party dependencies, so the WASM build needs only `cargo` and the `wasm32-unknown-unknown` target (no wasm-bindgen). The web wrapper is `web/js/core.js`.

### Why intensity is linear

Software intensity multiplies linear light, then re-encodes. 50 % intensity asks the display for half its nominal light output, not half the pixel value (which would give about 21 %). A real panel's transfer curve differs from sRGB, so this is only a nominal relationship until it is measured (v0.3.0).

## Web app (`web/`)

- `index.html`, `css/app.css`: six sections (Knowledge Base, Protocols, Light Panel, Calibration, Experiments, Settings). Light Panel is complete; the others are labelled placeholders.
- `js/app.js`: UI, the illumination surface (`#light`) and its animation loop. Each frame asks the core for the colour and the fade envelope and paints only when the colour changes.
- `js/store.js`: presets, history, settings and the last configuration in `localStorage`. Nothing leaves the device.
- `sw.js`: offline support. All files are stored on install. The page and `version.json` are fetched network-first when online so updates appear; everything else is served from the stored copy. On start the app compares `version.json` with its own version and refreshes the stored copy once if they differ.
- Browser APIs used: Fullscreen API, Screen Wake Lock API (where supported), Page Visibility (pauses the session when hidden). WebAssembly runs in the browser sandbox and has no hardware access beyond browser permissions.

## Later releases (architecture only; not implemented)

### v0.2.0 Android
- `android/` Gradle project, Kotlin, `minSdk` to be chosen against the test devices.
- The core gains a `jni` feature exposing the same functions as `Java_..._VlpCore_*`; built with `cargo-ndk` for `arm64-v8a` (and `armeabi-v7a`, `x86_64` for emulators).
- Window brightness via `WindowManager.LayoutParams.screenBrightness` (per app, restored on exit, no system permission), immersive mode via `WindowInsetsController`, `FLAG_KEEP_SCREEN_ON`, `Build` and `Display` for identification and refresh rate, `BatteryManager`, `PowerManager.getThermalHeadroom` / thermal status where available, `Sensor.TYPE_LIGHT`.
- Hardware brightness and software RGB intensity stay separate controls and separate log fields.

### v0.3.0 Calibration and experiments
- `calibration/devices/*.json` against `calibration/schema.json`; every value carries provenance, uncertainty, source, date and conditions.
- Measurement records: device, mode, pixel value, hardware brightness, distance, instrument, reading, unit, timestamp; export CSV and JSON.
- Exposure calculator using only usable calibration values (`CalValue::is_usable`).
- External sensor interface: a BLE GATT service on an ESP32 with an AS7341 (or similar) streaming raw channel counts, gain and integration time. Counts are recorded as *relative* until a calibration transfer to a reference instrument exists. Web Bluetooth on the web, Android BLE in the app.

### v0.4.0 Knowledge and protocol database
- Datasets supplied after literature review are loaded from `data/` in both apps; the Knowledge Base links entries to modes (`related_modes`) and protocols, and the Protocols section shows each record's consumer-display feasibility.
- Each topic records: evidence for the mechanism, evidence for clinical effectiveness, required optical characteristics, what consumer displays can do, open questions; each claim linked to a verified reference with an evidence grade.

### Component E, external hardware (later, separate approval)
- A `LightSource` trait in the core (identify, capabilities with provenance, set output, stop) so a red/NIR panel or a circadian fixture plugs in beside the display, and a `Sensor` trait for instruments. Transports (BLE, USB serial) live in each app. Natural daylight is modelled as an exposure option with its own record type.
