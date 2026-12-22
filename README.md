# Virtual Light Panel (VLP)

A software-defined optical instrument: it turns an ordinary phone, tablet, laptop or monitor into a programmable visible-light panel for health-related lighting research, wellness and scientific experiments.

**Live app:** https://jalam1001.github.io/virtual-light-panel/
**Android app:** [Download the APK](https://github.com/Jalam1001/virtual-light-panel/releases/latest/download/virtual-light-panel.apk) (Android 13 and later)
**Status:** v0.2.0: web light generator (works offline once loaded, installable as a Progressive Web App) and a native Android app on the same core.

> Research instrument, not a medical device. It makes no therapeutic claim and does not replace prescribed treatment. Ordinary displays cannot produce meaningful therapeutic ultraviolet (UVB), near-infrared or far-infrared output.

The research question: *how much of the functionality of commercial health-related lighting equipment can ordinary consumer displays reproduce?* The project keeps three things apart: a perceived colour, a required optical spectrum, and a biologically effective dose.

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

## Android app (v0.2.0)

The native app runs the same Rust core through JNI and adds what a browser cannot do:

- Hardware screen brightness for the session window, separate from software intensity, restored automatically when the session ends (the system setting is never changed)
- Immersive full screen and screen-awake control
- Device, display, battery, thermal and ambient light sensor readings, with anything the device lacks labelled Unavailable or Not supported
- Safe interruption: leaving the app, screen off or lock ends a session at once; a severe thermal status ends it too
- Measurement mode (red, green, blue, white, cyan, amber, custom RGB at a set hardware brightness, software intensity and duration) for future optical characterisation
- Local records of every session and measurement, with external instrument readings, distance and notes, exported as JSON or CSV through Android's share sheet

Build instructions and details: [android/README.md](android/README.md).

## What it does not do yet

- The web app cannot read or set the device's hardware brightness. Set brightness yourself, or use the Android app.
- No calibration data. All optical values for the test devices are recorded as *Unavailable* (see `calibration/`). Pixel values and "nominal relative luminance" assume an sRGB display and are not measurements.
- Knowledge Base and Protocols are labelled placeholders (planned for v0.4.0); the knowledge and protocol datasets will be supplied after a separate literature review, and v0.2.0 ships only their schemas. Calibration and Experiments hold device information, the measurement mode and records in the Android app; optical calibration and exposure calculations come in v0.3.0.
- Hardware testing so far: install and first launch on the Galaxy Tab A9+, plus the owner's own spot checks on the Tab A9+ and OnePlus 8 Pro; the Galaxy S26 is untested. See the [verification report](docs/VERIFICATION-0.2.0.md).

## Repository layout

```
core/         Shared Rust core: colour, modes, sunrise, timer, dose, calibration model, C ABI
web/          Web app (HTML, CSS, JS), service worker, manifest; core compiled to web/core/
android/      Native Android app (Kotlin, Compose, JNI to the core)
calibration/  Device calibration database: schema and one file per device
data/         Shared scientific data: knowledge and protocol JSON schemas, empty indexes
experiments/  Measurement protocols and data (v0.3.0)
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
node --test tests/wasm/*.test.mjs            # WASM interface, golden values, shared data
npm install && npx playwright install chromium
npx playwright test                          # browser tests at tablet, phone and desktop sizes
python3 -m http.server 8080 --directory web  # serve locally
```

GitHub Actions runs all of this on every push to `main` and deploys `web/` to GitHub Pages; web test evidence goes to the `ci-evidence` branch. The Android workflow builds the core and the APKs, runs the unit tests and every instrumented test on three emulators (Android 13 phone, Android 16 phone and tablet), and pushes evidence to `evidence/android-*` branches. Publishing a release attaches the signed APK (versioned and as `virtual-light-panel.apk`), its signature report, the packaged web app, the WASM core, the verification report and checksums.

## Documents

- [Changelog](CHANGELOG.md)
- [Architecture and roadmap](docs/ARCHITECTURE.md)
- [Testing on the Samsung Galaxy Tab A9+ (web and Android)](docs/TABLET-TESTING.md)
- [Verification report for v0.2.0](docs/VERIFICATION-0.2.0.md) and [v0.1.0](docs/VERIFICATION-0.1.0.md)
- [Android app](android/README.md)
- [References](research/REFERENCES.md)

## Platform scope

Supplemental PRD No. 1 widens the long-term goal to a Light and Human Biology Platform with five components: (A) Light Biology Knowledge Base, (B) Light Exposure Protocol Database, (C) Optical Characterization and Calibration, (D) Virtual Light Panel, (E) External Light Hardware Integration. v0.1.0 implemented D for the web; v0.2.0 adds D as a native Android app plus the first pieces of C (device information, a measurement mode and measurement records). The rest is laid out structurally. See [Architecture](docs/ARCHITECTURE.md).

## Roadmap

v0.2.0 native Android instrument (released). v0.3.0 experimental calibration (database, measurement recording, distance characterisation, exposure calculations, export, optional ESP32 sensor). v0.4.0 scientific knowledge and protocol database. v1.0.0 integrated Light and Human Biology Platform. External hardware integration is a later phase with separate approval. Each phase starts only after approval.

## License

MIT. See [LICENSE](LICENSE).
