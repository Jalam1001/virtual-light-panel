# Virtual Light Panel (VLP)

A software-defined optical instrument: it turns an ordinary phone, tablet, laptop or monitor into a programmable visible-light panel for health-related lighting research, wellness and scientific experiments.

**Front page:** https://jalam1001.github.io/virtual-light-panel/home/
**Live app:** https://jalam1001.github.io/virtual-light-panel/
**Android app:** [Download the APK](https://github.com/Jalam1001/virtual-light-panel/releases/latest/download/virtual-light-panel.apk) (Android 13 and later)
**Status:** v0.5.0: web light generator and native Android app on the same core, with optical measurement and calibration (v0.3.0), a scientific knowledge and exposure-protocol database (v0.4.0) and now its first scientific dataset: 92 publications checked at their sources, 87 biological effects, 82 published exposure protocols and 20 proposed recommendations, 12 of them real applications by hardware, across UVC to longer-wave infrared. The records are source verified but not yet scientifically reviewed, and no device has been calibrated yet.
**Estimate without an instrument:** Calibration > Estimate without an instrument gives an estimated (not calibrated) melanopic EDI from a modelled screen spectrum and a typed or phone-sensor lux reading; what would calibrate it is in [docs/CALIBRATION-EQUIPMENT.md](docs/CALIBRATION-EQUIPMENT.md).

**Scientific dataset:** [docs/science/](docs/science/README.md) (coverage, evidence, missing data, real applications, practical implementation); download from the release as `light-biology-dataset-0.5.0.json`.

> Research instrument, not a medical device. It makes no therapeutic claim and does not replace prescribed treatment. Ordinary displays cannot produce meaningful therapeutic ultraviolet (UVB), near-infrared or far-infrared output.

The research question: *how much of the functionality of commercial health-related lighting equipment can ordinary consumer displays reproduce?* The project keeps three things apart: a perceived colour, a required optical spectrum, and a biologically effective dose.

## Lux Meter (v0.6.0)

Both apps have a Lux Meter section, built on [Pocket Lux Meter](https://github.com/Jalam1001/pocket-lux-meter): live lux, a graph, minimum, maximum, time-weighted average and lux-hours, with every session saved as a CSV. The APK reads the phone's light sensor; the web app reads the browser's light sensor (Chrome, Edge or Opera after turning on Generic Sensor Extra Classes in chrome://flags; 50 lux steps) or estimates lux from the back camera with a fixed exposure. The statistics run in the shared Rust core (`core/src/lux.rs`). "Use average in Estimate" sends the average to Calibration > Estimate without an instrument; "Save as a measurement" fills in the Calibration reading form. Readings are uncalibrated unless you set a calibration factor from a calibrated meter.

## What the six modes are

| Mode | What it is |
|---|---|
| L.01 Daylight | White light at an adjustable *apparent* colour temperature (2700 to 6500 K). The colour matches; the spectrum is the display's three primaries, not daylight. |
| L.02 Blue-enriched | Blue and cyan light, every RGB channel adjustable, mixed whites allowed. |
| L.03 Sunrise | Darkness through warm colours to white: rise time, start and final intensity, final colour temperature, profile (linear, smooth, gentle) and an optional hold. |
| L.04 Evening amber | Warm, low-blue light. Blue is held at 0 and green capped at 160. |
| L.05 Green | **Experimental.** For investigating published green-light research. Not a validated treatment. |
| L.06 Red | **Experimental.** For investigating whether a display can do anything for superficial photobiomodulation. Not equivalent to red-light therapy devices; not an eye treatment. |

Common to every mode: full-screen uniform light, software intensity (applied in linear light), exposure timer with start, pause, resume and stop, a 3 second fade-in, smooth intensity changes during a session, presets and session history stored on the device, screen-awake where the browser allows, and offline use.

During a session the screen shows only light. Tap for controls; **double-tap, Esc or STOP ends it immediately.** Leaving full screen also stops it, and switching away from the app pauses it.

Safety defaults: sessions start at 30 % software intensity, a user-set intensity limit (default 70 %) caps every control, there are no flashing or strobing modes, and no exposure is recommended, because no calibration data exists yet.

## Android app

The native app runs the same Rust core through JNI and adds what a browser cannot do:

- Hardware screen brightness for the session window, separate from software intensity, restored automatically when the session ends (the system setting is never changed)
- Immersive full screen and screen-awake control
- Device, display, battery, thermal and ambient light sensor readings, with anything the device lacks labelled Unavailable or Not supported
- Safe interruption: leaving the app, screen off or lock ends a session at once; a severe thermal status ends it too
- The v0.3.0 measurement and calibration features above, with native hardware brightness control and the optional sensor over Bluetooth
- Local records of every session, exported as JSON or CSV through Android's share sheet

Build instructions and details: [android/README.md](android/README.md).

## Optical measurement and calibration (v0.3.0)

Both apps can now record what an external instrument measures:

- Device profiles for the Galaxy Tab A9+ (SM-X210), Galaxy S26, OnePlus 8 Pro and any device you add. Every value is Measured, Manufacturer-specified, Estimated or Unavailable, with its source. All bundled values are still Unavailable and calibration is pending.
- Measurement mode: red, green, blue, white, cyan, amber or custom RGB, full screen and uniform, at a set hardware brightness (Android), software intensity and duration, then a form for the readings (any number of repeats), instrument and its calibration, distance and orientation, environment, a spectrum file and notes.
- Distance and brightness runs (default 5, 10, 20, 30 and 50 cm). These are measurement distances, not exposure advice. No inverse-square law is assumed.
- A calibration dashboard: curves against brightness and distance, spectral channels, repeatability statistics, the parameters still missing, provenance, and like-for-like comparison of two devices.
- Calculations in the shared Rust core (energy density, band irradiance, spectral fractions, 440 to 495 nm blue irradiance, melanopic EDI per CIE S 026, repeatability, comparison) that run only from measured, calibrated inputs and otherwise say why they are unavailable. Melanopic EDI uses the bundled CIE tables since v0.4.0.
- JSON and CSV export and import, the same in both apps, and labelled SYNTHETIC test fixtures for trying the workflow.
- Optional ESP32 + AS7341 sensor firmware ([firmware/](firmware/README.md)), over USB serial (web), Bluetooth (web and Android) or a log file. Its counts are relative, not calibrated.

How to measure: [docs/MEASUREMENT-PROCEDURE.md](docs/MEASUREMENT-PROCEDURE.md). File formats: [docs/DATA-SCHEMAS.md](docs/DATA-SCHEMAS.md).

## Knowledge Base and protocols (v0.4.0)

Both apps now hold a local, offline knowledge database for light biology and exposure protocols:

- Eleven linked record types: researchers, publications, biological targets, mechanisms, effects, health objectives (prevention, optimization and therapeutic are built in), conditions, published protocols, practical recommendations, contraindications and lighting hardware.
- Every physical parameter has its unit and source; a parameter the source does not report is stored as unavailable, never as zero. Evidence class (seven classes), study design, certainty and verification status (five statuses) are separate fields, and no classification means that something works.
- Knowledge Base: search and filters (spectral region, biological system, objective, evidence, verification, mode), record details with related records, links to publications, BibTeX, RIS and CSL-JSON export, Markdown summaries, deep links (`#kb/ID`), a spectrum navigator across the nine regions (UVC to longwave IR) and an interactive knowledge graph that works on phones and tablets.
- Protocols: published protocols, established clinical protocols, reviewed practical recommendations and unverified or incomplete records are kept apart; protocols can be compared side by side; a protocol never becomes a recommendation by itself.
- Device feasibility: a protocol's parameters against what a device profile has been measured to do (v0.3.0 calibration data): achievable based on validated measurements, partial, not achievable, or insufficient data. Feasibility is not efficacy, and a longer session never makes up for too little light.
- The six modes link to their knowledge records. Nothing starts a protocol automatically, and eye-targeted or ultraviolet protocols are never run from the app.
- Datasets are JSON files (`vlp-knowledge/1`), validated on import (schema, units, duplicates, references across datasets, versions and updates), with backup and restore; the same files work on web and Android. Templates and clearly labelled SYNTHETIC test data are included.
- Melanopic EDI and DER now run from calibrated absolute spectra, using the CIE S 026 tables (CIE, CC BY-SA 4.0).

How to prepare and import a dataset: [docs/KNOWLEDGE-DATA.md](docs/KNOWLEDGE-DATA.md). Field reference: [docs/KNOWLEDGE-FIELDS.md](docs/KNOWLEDGE-FIELDS.md).

## Scientific dataset (v0.5.0)

The apps bundle the `light-biology` dataset (`data/knowledge/datasets/light-biology.json`): researchers (the 22 priority researchers plus five others, each marked as original researcher or communicator), publications with DOI or source link, biological targets, mechanisms, effects with evidence class and direction, published exposure protocols with every parameter reported, derived or explicitly unavailable, separate recommendations from guidelines and consensus statements, contraindications and hardware classes linked to the device profiles. See [docs/science/](docs/science/README.md) for how it was made and the coverage, evidence and missing-data reports.

## What it does not do yet

- No device has been measured or calibrated: there is no instrument yet. Every optical value for the test devices is *Unavailable* and calibration is pending. Pixel values and "nominal relative luminance" assume an sRGB display and are not measurements.
- The web app cannot read or set the device's hardware brightness. Set brightness yourself and enter it, or use the Android app.
- The scientific records are source verified, not scientifically reviewed: no protocol shows as an established clinical protocol and no recommendation as reviewed guidance until a scientist reviews them. Certainty is not assessed. The SYNTHETIC test data is invented and says nothing about any study or device.
- Feasibility results stay "insufficient measurement data" for every real device until it is measured with calibrated instruments. Display bandwidth is not in the device profile yet, and spectra are flagged for expert comparison rather than matched automatically.
- Hardware testing: see the [verification report](docs/VERIFICATION-0.5.0.md). The AS7341 firmware compiles but has not run on hardware.

## Repository layout

```
core/         Shared Rust core: colour, modes, sunrise, timer, dose, calibration model, C ABI
web/          Web app (HTML, CSS, JS), service worker, manifest; core compiled to web/core/
android/      Native Android app (Kotlin, Compose, JNI to the core)
calibration/  Device calibration database: schema and one file per device
data/         Shared scientific data: knowledge specification and schemas, templates, datasets, CIE reference tables
experiments/  Measurement protocols and data
firmware/     Optional ESP32 + AS7341 sensor firmware
research/     Verified references and evidence notes
docs/         Architecture, testing and verification reports
tests/        Golden core values, WASM interface tests and browser (Playwright) tests
scripts/      Build helpers
```

## Build and test

Web requirements: Rust with the `wasm32-unknown-unknown` target, Node 22, Python 3 (for a static server). Android build: see [android/README.md](android/README.md).

```sh
cargo test --manifest-path core/Cargo.toml --features jni-host   # core unit tests, golden file, JNI wrappers
bash scripts/build-web.sh                    # builds core to WASM, assembles web/
node --test tests/wasm/*.test.mjs            # WASM interface, golden values, shared data, knowledge model
npm install && npx playwright install chromium
npx playwright test                          # browser tests at tablet, phone and desktop sizes
python3 -m http.server 8080 --directory web  # serve locally
```

GitHub Actions runs all of this on every push to `main` (and compiles the sensor firmware) and deploys `web/` to GitHub Pages; web test evidence goes to the `ci-evidence` branch. The Android workflow builds the core and the APKs, runs the unit tests and every instrumented test on three emulators (Android 13 phone, Android 16 phone and tablet), and pushes evidence to `evidence/android-*` branches. Publishing a release attaches the signed APK (versioned and as `virtual-light-panel.apk`), its signature report, the packaged web app, the WASM core, the verification report and checksums.

## Documents

- [Changelog](CHANGELOG.md)
- [Architecture and roadmap](docs/ARCHITECTURE.md)
- [Testing on the Samsung Galaxy Tab A9+ (web and Android)](docs/TABLET-TESTING.md)
- [Measurement procedure](docs/MEASUREMENT-PROCEDURE.md) and [data schemas](docs/DATA-SCHEMAS.md)
- [Preparing and importing knowledge datasets](docs/KNOWLEDGE-DATA.md) and the [field reference](docs/KNOWLEDGE-FIELDS.md)
- [Optional sensor firmware and wiring](firmware/README.md)
- [Scientific dataset and reports](docs/science/README.md)
- [Verification report for v0.5.0](docs/VERIFICATION-0.5.0.md), [v0.4.0](docs/VERIFICATION-0.4.0.md), [v0.3.0](docs/VERIFICATION-0.3.0.md), [v0.2.0](docs/VERIFICATION-0.2.0.md) and [v0.1.0](docs/VERIFICATION-0.1.0.md)
- [Android app](android/README.md)
- [References](research/REFERENCES.md)

## Platform scope

Supplemental PRD No. 1 widens the long-term goal to a Light and Human Biology Platform with five components: (A) Light Biology Knowledge Base, (B) Light Exposure Protocol Database, (C) Optical Characterization and Calibration, (D) Virtual Light Panel, (E) External Light Hardware Integration. v0.1.0 implemented D for the web; v0.2.0 added D as a native Android app; v0.3.0 implemented C (optical characterisation and calibration infrastructure); v0.4.0 implements A and B (the knowledge and protocol database) in both apps; v0.5.0 adds the first scientific dataset. E is laid out structurally. See [Architecture](docs/ARCHITECTURE.md).

## Roadmap

v0.2.0 native Android instrument (released). v0.3.0 optical calibration and measurement infrastructure (released; device calibration itself waits for instruments). v0.4.0 scientific knowledge and protocol database (released). v0.5.0 light and biology scientific dataset (this release). v1.0.0 integrated Light and Human Biology Platform. External hardware integration is a later phase with separate approval. Each phase starts only after approval.

## License

MIT. See [LICENSE](LICENSE).

The CIE S 026 and V(λ) tables in `data/reference/cie/` and `core/src/cie_tables.rs` are © International Commission on Illumination (CIE), licensed CC BY-SA 4.0 (doi:10.25039/CIE.DS.vqqhzp5a, doi:10.25039/CIE.DS.dktna2s3); see [data/reference/cie/README.md](data/reference/cie/README.md).
