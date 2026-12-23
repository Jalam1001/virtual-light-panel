# Verification report: Virtual Light Panel v0.5.0

Commit tested: `a79157f` on branch `v0.5.0` (merged to `main` for the release; see "Final run"). Date: 2026-12-23.

This release adds the first scientific dataset (`light-biology` 1.0.0). The report covers two things:

- **Software verification**: the dataset loads, validates and behaves the same in both apps; every earlier function still works.
- **Data verification**: how each value was checked against its source, and what could not be. This is not a scientific review: no record is marked scientifically reviewed, certainty is not assessed, and no recommendation is approved as guidance.

Every automated Android result is from **emulators**; every web result is from headless Chromium in CI. No physical device was tested for this report. Device calibration is still pending from v0.3.0.

## Environment

| Item | Value |
|---|---|
| Core and web | GitHub Actions, ubuntu-24.04, Rust stable (`wasm32-unknown-unknown`), Node 22, Playwright headless Chromium at tablet landscape (1280 × 800), tablet portrait (800 × 1280), phone (Pixel 7) and desktop (1600 × 1000) |
| Android build | GitHub Actions, ubuntu-24.04, JDK 17, Rust stable with cargo-ndk, compileSdk and targetSdk 35, minSdk 33 |
| Emulator 1 | Android 13 (API 33), Google APIs x86_64, `pixel_6`, 1080 × 2400, phone |
| Emulator 2 | Android 16 (API 36), Google APIs x86_64, `pixel_tablet`, 2560 × 1600, tablet |
| Emulator 3 | Android 16 (API 36), Google APIs x86_64, `pixel_7`, 1080 × 2400, phone |
| Release APK (CI build) | `io.github.jalam1001.vlp`, versionName 0.5.0, versionCode 500, signed with the committed `android/debug.keystore` (same key since v0.2.0) |
| Literature checks | WebFetch, WebSearch and a cloud browser reading PubMed, PubMed Central, publisher pages, guideline bodies and institutional repositories; the development shell itself cannot reach Crossref, PubMed or doi.org |
| Development checks | Local container: Rust tests, Node tests and the dataset builder (no browser or Android SDK locally) |

Evidence: branch `ci-evidence` (core, WASM and browser logs, Playwright JSON, screenshots) and `evidence/android-api33-phone`, `evidence/android-api36-tablet`, `evidence/android-api36-phone` (unit test XML, instrumentation output, screenshots 40, 40b and 41 to 48, logcat, upgrade log, signature report).

## Results: software

| Area | Test | Expected | Actual | Result |
|---|---|---|---|---|
| Core | Rust unit tests, golden file current (version entry 0x000500) | all pass | 84 + 1 passed | PASS |
| Data | Bundled dataset validates in the web model: no errors, no warnings; not synthetic; every record type present | as stated | 0 errors, 0 warnings, 329 records | PASS |
| Data | Every reported or derived value names a bundled publication; derived values say how; unknown values are null, never zero | as stated | as stated | PASS |
| Data | No protocol shown as an established clinical protocol and no recommendation as reviewed guidance before scientific review | as stated | 26 published conditions, 22 incomplete, 8 recommendations not approved | PASS |
| Data | Eye-targeted and ultraviolet records are high risk | all such records | 15 records, all high risk | PASS |
| Data | Feasibility on the four uncalibrated device profiles is never "achievable"; records wholly outside 400 to 750 nm are "not achievable" | as stated | as stated | PASS |
| Data | The committed dataset equals the builder's output from the extraction files | equal | equal | PASS |
| Web model | WASM, data, model and knowledge tests | all pass | 60 passed, 0 failed | PASS |
| Android model | JVM tests: `BundledKnowledgeTest` (new: validation, search, relations, graph, regions, modes, categories, feasibility on 4 device profiles and reference export identical to the web model through `bundled-expected.json`), `KnowledgeTest`, `MeasurementsTest`, `RecordExportTest` | all pass | 4, 5, 11 and 5 passed on each emulator job | PASS |
| Web | Browser tests, 31 per size × 4 sizes (5 new tests on the bundled dataset; the 7 SYNTHETIC tests run with the bundled library switched off so they still test the tools) | all pass | 124 passed | PASS |
| Android | Instrumented tests: `AppFlowTest` t01 to t13 (t13 now opens the bundled dataset first, then the SYNTHETIC tools) and `CoreGoldenTest` | all pass | 15 of 15 on each emulator | PASS (emulator) |
| Android | Release APK installs over the published v0.4.0 APK without uninstalling, launches and keeps running | versionName 0.5.0, data kept, no crash | as expected on all 3 (certificate SHA-256 `497ce280…8a3e`, unchanged) | PASS (emulator) |
| Hardware | Any physical phone or tablet | | | NOT TESTED |

## Results: data

| Check | How | Result |
|---|---|---|
| Each publication exists with the stated title, authors, journal, year and DOI | Fetched by the research pass from PubMed, PMC, the publisher, a guideline body or a repository; URLs listed in each record's verification note | 73 of 73 fetched (Oh 2015 from the project's 2026-12-22 reference check; the 2026-12-23 fetch failed) |
| PMIDs | Copied only when shown on a fetched page | 44 of 73 have a PMID; PubMed often showed a bot check, so the rest are left empty rather than guessed |
| Every protocol value is in its source | The builder marks a value `reported` only when the number appears in the quoted text; otherwise `derived` with the quote kept | 34 wavelengths, 15 irradiances, 34 durations, 15 energy densities reported; 12 values derived in protocols (each with its source text) |
| Independent spot checks (re-fetched by the integrator, not the research pass) | Powner 2024 (670 nm, 10 nm half-power band, 40 mW/cm², 15 min, 800 cm², 400 mm, 15 + 15 people, 27.7 %); Schöllhorn 2023 (72 men, 60 cm, 3.5 h from 4 h before bed, about 5 to 150 lx mEDI); Eells 2003 (670 nm, 25 to 30 nm band, 28 mW/cm², 4 J/cm², 2 min 24 s, 1 inch, 5/25/50 h); Martin 2021 (525 ± 10 nm, 4 to 100 lx at 1 to 2 m, 1 to 2 h a day, 29 patients) | all match the dataset |
| Researchers and roles | Institution pages fetched; roles stated with the basis | 24 records; Seheult communicator; Hamblin, Holick and Moore-Ede researcher and communicator; Zimmerman hypothesis author |
| Secondary sources | The Light Doctor and a Harvard news page listed as secondary; no numbers taken from them | as stated |
| Unverifiable items | Listed, not filled in | docs/science/MISSING-DATA.md part 2 |

## Acceptance against the PRD deliverables

| Deliverable | Status |
|---|---|
| Populated and validated scientific JSON database | Done: `data/knowledge/datasets/light-biology.json`, 0 errors, 0 warnings |
| Updated and deployed web application | Done after merge (Final run) |
| Updated installable Android APK | Built and emulator-tested; published with the release |
| Knowledge graph populated with scientific records | Done (web and Android; tested centres RES-JEFFERY, PUB-BROWN2022, REG-red, MEC-CCO-PHOTOACCEPTOR) |
| Quantitative exposure protocol database | 48 protocols; parameter completeness in docs/science/MISSING-DATA.md |
| Complete references with direct source URLs | Every publication has a DOI or URL; BibTeX, RIS and CSL-JSON export |
| Scientific coverage report | docs/science/COVERAGE.md |
| Evidence classification and validation report | docs/science/EVIDENCE.md and this report |
| Missing measurements and unresolved questions | docs/science/MISSING-DATA.md |
| Downloadable scientific dataset | Release assets `light-biology-dataset-0.5.0.json` and `light-biology-science-0.5.0.zip` |
| Practical implementation by hardware class | docs/science/PRACTICAL.md |
| Monograph compatibility | Stable ids, `#kb/ID` deep links, `?embed=knowledge`; monograph not changed |
| No fabricated measurements, no unvalidated therapeutic recommendations, no ocular PBM or UV self-treatment functionality | As stated: recommendations are proposed only, eye-targeted and UV records are never run, no new light functions |

## Defects found and fixed during verification

- Browser test: the UVA study (320 to 410 nm) reaches into violet, so feasibility is "insufficient" rather than "not achievable"; the test now uses the 222 nm far-UVC protocol for the "not achievable" case. The app was right.
- Emulator golden test still expected core version 0.4.0; updated.
- Builder: a spectral irradiance with an unconfirmed unit (AAP 2022 phototherapy, "30 mW/cm2 per nm" in a text extraction, likely µW/cm²/nm in print) was first stored as an irradiance; it is now kept as text only.
- Builder: ambient light at the eye (rooms, light boxes, screens) was first marked eye-targeted, which flagged circadian records as high risk; only devices aimed at or worn over the eyes are eye-targeted now, and the route is noted on the others.

## Open defects and limits

- Not scientifically reviewed; certainty not assessed. A reviewer's decisions go into the builder's input and a new dataset version.
- Coverage is thin for longer-wave infrared (heat studies only), UV dosing (no verified NB-UVB dosing, no verified sunlight dose for vitamin D) and 222 nm eye safety.
- 29 of 73 publications have no PMID because PubMed showed a bot check; DOIs or source URLs are present for all.
- The format has no "broadband daylight" region: daylight records use the visible regions plus the tag `broadband`.
- Melanopic EDI is stored (new optional field) but not compared by feasibility yet, because no device profile has a measured melanopic EDI.
- Bundled datasets cannot be corrected by import in the app (an import with the same id is refused); corrections come with a release.
- Author lists over 15 names end with "et al." (for example Brown 2022 has 18 authors).
- No physical device test of v0.5.0.

## Final run

To be completed after the merge to `main` and after the release is published.
