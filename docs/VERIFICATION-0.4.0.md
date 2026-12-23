# Verification report: Virtual Light Panel v0.4.0

Commit tested: `70b0c0a` on branch `v0.4.0` (the code merged to `main` for the release; see "Final run" at the end). Date: 2026-12-23.

This report covers **software verification only**:

- **No scientific dataset** was verified, because none is included. Every knowledge record used in testing is a labelled SYNTHETIC fixture (`tests/fixtures/knowledge/`), invented for testing. No publication, researcher, measurement, result or recommendation was created.
- **Device calibration** is still pending from v0.3.0: every bundled device profile has its optical values Unavailable, so feasibility for real devices reports insufficient measurement data.

Every automated Android result is from **emulators**; every web result is from headless Chromium in CI. No physical device was tested for this report.

## Environment

| Item | Value |
|---|---|
| Core and web | GitHub Actions, ubuntu-24.04, Rust stable (`wasm32-unknown-unknown`), Node 22, Playwright headless Chromium at tablet landscape (1280 × 800), tablet portrait (800 × 1280), phone (Pixel 7) and desktop (1600 × 1000) |
| Android build | GitHub Actions, ubuntu-24.04, JDK 17, Rust stable with cargo-ndk, AGP 8.7.3, Kotlin 2.0.21, Compose BOM 2024.12.01, compileSdk and targetSdk 35, minSdk 33 |
| Emulator 1 | Android 13 (API 33), Google APIs x86_64, `pixel_6`, 1080 × 2400, 420 dpi, phone |
| Emulator 2 | Android 16 (API 36), Google APIs x86_64, `pixel_tablet`, 2560 × 1600, 320 dpi, tablet |
| Emulator 3 | Android 16 (API 36), Google APIs x86_64, `pixel_7`, 1080 × 2400, 420 dpi, phone |
| Release APK (CI build) | `io.github.jalam1001.vlp`, versionName 0.4.0, versionCode 400, APK Signature Scheme v2, certificate SHA-256 `497ce280a74ca5f4df2e23f01d81059b52f5afcb3bb3ec114ed0f768a68a8a3e` (the committed `android/debug.keystore`, unchanged since v0.2.0) |
| Development checks | Local container without a browser or Android SDK: Rust tests, Node tests, a jsdom run of the web screens, and the Kotlin model compiled with kotlinc and run against the host core |

Evidence: branch `ci-evidence` (core, WASM and browser logs, Playwright JSON, screenshots, `wasm.sha256`) and `evidence/android-api33-phone`, `evidence/android-api36-tablet`, `evidence/android-api36-phone` (unit test XML, instrumentation output, screenshots 40 to 48 for v0.4.0, logcat, upgrade log, signature report, checksums).

## Results

| Area | Test | Expected | Actual | Result |
|---|---|---|---|---|
| Core | Rust unit tests with JNI entry points: v0.3.0 modules, feasibility 9, CIE tables 3, evidence vocabulary 4 | all pass | 84 passed, 0 failed | PASS |
| Core | Golden file current (1463 cases, 17 buffer sequences, including the feasibility grid) | committed equals generated | equal | PASS |
| Consistency | WASM core returns every golden value | exact | all match | PASS |
| Consistency | Android JNI core returns every golden value (`CoreGoldenTest`) | exact | all match on all 3 | PASS (emulator) |
| Data | Generated schemas, templates and field reference are current; spec vocabularies match the core; library holds no scientific dataset | as stated | as stated | PASS |
| Data | CIE tables: SHA-256 of the three CIE files match `SHA256SUMS.txt`; `cie_tables.rs` regenerates identically; licence and credit present | match | match | PASS |
| Web model | WASM, data, model and knowledge tests (`tests/wasm/*.test.mjs`, 16 of them for the knowledge model) | all pass | 54 passed, 0 failed | PASS |
| Android model | JVM tests: `KnowledgeTest` (parity with the web model through `tests/fixtures/knowledge/expected.json`), `MeasurementsTest`, `RecordExportTest` | all pass | 5, 11 and 5 passed on each emulator job | PASS |
| Web | Browser tests, 26 per size × 4 sizes (7 new knowledge tests; app test updated) | all pass | 104 passed | PASS |
| Android | Instrumented tests: `AppFlowTest` t01 to t13 (t13 new: Knowledge Base and Protocols) and `CoreGoldenTest` 2 | all pass | 15 of 15 on each emulator | PASS (emulator) |
| Android | Release APK installs over the published v0.3.0 APK without uninstalling, launches and keeps running | versionName 0.4.0, same first install time (data kept), no crash | as expected on all 3 | PASS (emulator) |
| Hardware | Any physical phone or tablet | | | NOT TESTED |

## Acceptance criteria (PRD section 17)

| Criterion | Web | Android |
|---|---|---|
| Knowledge browser: navigate by record type, spectral region, biological system, objective, evidence, verification and mode; full-text search; related records; publication links | PASS | PASS (emulator) |
| Spectrum navigator: the nine regions, records per region, display emission stated | PASS | PASS (emulator) |
| Knowledge graph: centre, depth, groups, tap to recentre, open a record; usable at phone size | PASS | PASS (emulator) |
| Protocol explorer keeps published protocols, established clinical protocols, reviewed recommendations and unverified records apart | PASS | PASS (emulator) |
| Comparison side by side with unit-aware sorting; unreported values sort last | PASS | PASS (emulator) |
| Feasibility: required vs measured, missing data, differences, four result classes; feasibility not presented as efficacy | PASS | PASS (emulator) |
| Unknown never zero: a zero for an unknown value is rejected | PASS | PASS (JVM parity) |
| Import validation: schema, duplicates, references, versions, patches; report before storing; backup and restore | PASS | PASS (emulator and JVM) |
| Same dataset files on web and Android | PASS (both validate the same fixtures to the same results) | |
| SYNTHETIC data labelled everywhere; genuine records cannot refer to it | PASS | PASS |
| Six modes kept, each linked to its records; nothing starts a protocol | PASS (opening links starts no session) | PASS (emulator: no session after following the L.06 link) |
| Melanopic EDI on with CIE tables and existing gating | PASS | PASS |
| Monograph compatibility: stable ids, `#kb/ID` deep links, reference and summary export, embed mode; monograph site unchanged | PASS | Export and share links PASS; deep links web only |
| No fabricated science; no medical prescriptions; no external hardware control | PASS (no dataset bundled) | PASS |

## Calculations against hand-worked examples

All inputs are SYNTHETIC fixtures or hand-made test data. Expected values were worked out by hand, independently of the code.

| Case | Expected | Actual | Result |
|---|---|---|---|
| Flat absolute spectrum 0.002 W/(m² nm), 380 to 780 nm, calibrated | mEDI = 0.002 × Σ s_mel / 1.3262e-3, DER = Σ s_mel / (683.002 × Σ V) / 1.3262e-3, sums taken from the CIE files | 132.22 lx and 0.9058 (status 0) | PASS |
| D65 scaled to 1000 lx | mEDI 1000 lx ± 0.1, DER 1 | as expected | PASS |
| SYNTHETIC red protocol (630 nm, 0.04 mW/cm², 10 min, 10 cm) on the SYNTHETIC validated panel (peaks 450/530/630 nm, 0.08 mW/cm² at most, 150 cm², measured at 5 and 10 cm) | achievable | achievable | PASS |
| Same panel, protocol needing 50 mW/cm² | irradiance and energy density not met; a longer duration does not compensate; not achievable | not achievable, energy density "not met" | PASS |
| Protocol reporting only 30 mJ/cm² over 1000 s | derived irradiance 0.03 mW/cm² < 0.08: achievable | 0.03, achievable | PASS |
| Protocol needing 2000 cm² | partial | partial | PASS |
| Amber peak at 590 to 610 nm, panel has no primary there | not achievable | not achievable | PASS |
| UVB or NIR protocol on any display | not achievable (outside 400 to 750 nm) | not achievable | PASS |
| Protocol with no amount reported | insufficient data | insufficient | PASS |
| Any protocol on the unvalidated panel or on the real profiles (OnePlus 8 Pro, Galaxy Tab A9+) | never conclusive: insufficient (UVB and NIR still not achievable) | as expected | PASS |

## Defects found and fixed during verification

- Web: the protocol comparison table shared an element id with the device comparison table in Experiments, so it drew in the wrong place. Renamed (`pc-table`).
- Web: on phone widths, long evidence badges overflowed list rows and covered buttons. Badges now wrap and buttons keep their width.
- Android: the instrumented-test assets had two files called `expected.json`; the knowledge fixtures are now packed under `kb/`.
- Android: note boxes did not expose their text to tests (and to accessibility services) as one item; they now do.
- CI: the upgrade check compared with the old version number; it now reads the app's own version.

## Open defects and limits

- No scientific dataset is installed; the Knowledge Base holds only the three built-in health objectives until datasets are imported.
- Device bandwidth is not in the v0.3.0 profile schema, so bandwidth is always "no device measurement"; spectra are flagged for expert comparison rather than matched. Device irradiance is the highest calibrated reading with any test colour, not per colour.
- The knowledge graph gets crowded beyond about 30 nodes on a phone; the node list below it stays usable.
- Deep links (`#kb/ID`) open records on the web only; the Android app shares the web link.
- A leftover CI debugging branch, `webdbg-0.4.0`, could not be deleted from this environment (deletion refused); it can be deleted on GitHub.
- No physical device test of v0.4.0.

## Final run

- Commit `1125a05` on `main` (tag `v0.4.0`; code identical to the tested `70b0c0a` plus this report). CI and Pages: core, WASM and 104 browser tests passed, deployed, and the live-site check passed 104 of 104 against https://jalam1001.github.io/virtual-light-panel/.
- Release published by the owner 2026-12-23 14:58 UTC; the release workflow attached the assets at 15:01 UTC. Checked 15:04 UTC: 7 assets (both APK names, APK-SIGNATURE.txt, SHA256SUMS.txt, VERIFICATION-0.4.0.md, the web zip with version 0.4.0, the WASM core); every SHA-256 matches SHA256SUMS.txt; the APK is 20,055,925 bytes and its v2 signing certificate, read from the APK itself, has SHA-256 `497ce280…8a3e` (same key as v0.2.0 and v0.3.0); the website's `releases/latest/download/virtual-light-panel.apk` link returns the same file (SHA-256 `411943cf…425d`); the release WASM core is byte-identical to the one deployed to the live site (`9cf4d3d2…1e72`).
- The released APK was built by the release workflow from the same commit; it is not byte-identical to the emulator-tested CI build.
- This section was added after publishing, so the copy of this report attached to the release ends before it.
