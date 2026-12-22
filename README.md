# Virtual Light Panel (VLP)

A software-defined optical instrument: it turns an ordinary phone, tablet, laptop or monitor into a programmable visible-light panel for health-related lighting research, wellness and scientific experiments.

**Live app:** https://jalam1001.github.io/virtual-light-panel/
**Status:** v0.1.0, web light generator. Works offline once loaded. Installable as a Progressive Web App.

> Research instrument, not a medical device. It makes no therapeutic claim and does not replace prescribed treatment. Ordinary displays cannot produce meaningful therapeutic ultraviolet (UVB), near-infrared or far-infrared output.

The research question: *how much of the functionality of commercial health-related lighting equipment can ordinary consumer displays reproduce?* The project keeps three things apart: a perceived colour, a required optical spectrum, and a biologically effective dose.

## What v0.1.0 does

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

## What it does not do yet

- It cannot read or set the device's hardware brightness from a browser. Set brightness yourself; the Android app (v0.2.0) will manage it.
- No calibration data. All optical values for the test devices are recorded as *Unavailable* (see `calibration/`). Pixel values and "nominal relative luminance" assume an sRGB display and are not measurements.
- Knowledge Base, Protocols, Calibration and Experiments are labelled placeholders (planned for v0.3.0 and v0.4.0). The knowledge and protocol datasets will be supplied after a separate literature review; v0.1.0 ships only their schemas.

## Repository layout

```
core/         Shared Rust core: colour, modes, sunrise, timer, dose, calibration model, C ABI
web/          Web app (HTML, CSS, JS), service worker, manifest; core compiled to web/core/
android/      Native Android app (v0.2.0, not started)
calibration/  Device calibration database: schema and one file per device
data/         Shared scientific data: knowledge and protocol JSON schemas, empty indexes
experiments/  Measurement protocols and data (v0.3.0)
research/     Verified references and evidence notes
docs/         Architecture, testing and verification reports
tests/        WASM interface tests and browser (Playwright) tests
scripts/      Build helpers
```

## Build and test

Requirements: Rust with the `wasm32-unknown-unknown` target, Node 22, Python 3 (for a static server).

```sh
cargo test --manifest-path core/Cargo.toml   # 36 core unit tests
bash scripts/build-web.sh                    # builds core to WASM, assembles web/
node --test tests/wasm/core.test.mjs         # WASM interface tests
npm install && npx playwright install chromium
npx playwright test                          # browser tests at tablet, phone and desktop sizes
python3 -m http.server 8080 --directory web  # serve locally
```

GitHub Actions runs all of this on every push to `main` and deploys `web/` to GitHub Pages. Test evidence (logs, screenshots, results) is pushed to the `ci-evidence` branch. Publishing a release attaches the packaged web app, the WASM core, the verification report and checksums.

## Documents

- [Architecture and roadmap](docs/ARCHITECTURE.md)
- [Testing on the Samsung Galaxy Tab A9+](docs/TABLET-TESTING.md)
- [Verification report for v0.1.0](docs/VERIFICATION-0.1.0.md)
- [References](research/REFERENCES.md)

## Platform scope

Supplemental PRD No. 1 widens the long-term goal to a Light and Human Biology Platform with five components: (A) Light Biology Knowledge Base, (B) Light Exposure Protocol Database, (C) Optical Characterization and Calibration, (D) Virtual Light Panel, (E) External Light Hardware Integration. v0.1.0 implements D for the web and lays out the structure for the rest. See [Architecture](docs/ARCHITECTURE.md).

## Roadmap

v0.2.0 native Android instrument (Kotlin, JNI to the same core, hardware brightness, immersive mode, device, battery and thermal monitoring). v0.3.0 experimental calibration (database, measurement recording, distance characterisation, exposure calculations, export, optional ESP32 sensor). v0.4.0 scientific knowledge and protocol database. v1.0.0 integrated Light and Human Biology Platform. External hardware integration is a later phase with separate approval. Each phase starts only after approval.

## License

MIT. See [LICENSE](LICENSE).
