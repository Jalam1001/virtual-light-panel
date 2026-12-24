# Verification report: Virtual Light Panel v0.5.0

Commit tested: `2e56334` on branch `v0.5.0`, fast-forwarded to `main` for the release (see "Final run"). The first build of this release was tested at `a79157f`; `9aeb998` added a second research round and the real applications section, and `2e56334` adds the estimate without an instrument. Every test below was rerun on `2e56334`. Date: 2026-12-23.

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
| Core | Rust unit tests, golden file current (version entry 0x000500) | all pass | 87 + 1 passed (3 new for the estimate model) | PASS |
| Data | Bundled dataset validates in the web model: no errors, no warnings; not synthetic; every record type present | as stated | 0 errors, 0 warnings, 429 records | PASS |
| Data | Every reported or derived value names a bundled publication; derived values say how; unknown values are null, never zero | as stated | as stated | PASS |
| Data | No protocol shown as an established clinical protocol and no recommendation as reviewed guidance before scientific review | as stated | 36 published conditions, 46 incomplete, 20 recommendations not approved | PASS |
| Data | Eye-targeted and ultraviolet records are high risk | all such records | 26 records, all high risk | PASS |
| Data | Feasibility on the four uncalibrated device profiles is never "achievable"; records wholly outside 400 to 750 nm are "not achievable" | as stated | as stated | PASS |
| Data | The committed dataset equals the builder's output from the extraction files | equal | equal | PASS |
| Data | Real applications: 12 records tagged `application`; each copies its parameters unchanged from the published protocol it names (or leaves them all unavailable), is not eye-targeted, lists hardware and at least two limits; every number in its evidence summary appears in the records it cites | as stated | as stated | PASS |
| Estimate | Calibration > Estimate without an instrument: modelled DER range for screen colours (nominal inside the range; blue above red; black unavailable), daylight DER 1, EDI = DER × lux, verdicts against Brown 2022 levels never stronger than the range allows, labelled not calibrated, nothing saved, feasibility unchanged; web and Android identical through `tests/fixtures/estimate-expected.json`; DER values in the golden file for JNI | as stated | as stated | PASS |
| Web model | WASM, data, model, knowledge and estimate tests | all pass | 64 passed, 0 failed | PASS |
| Android model | JVM tests: `BundledKnowledgeTest` (new: validation, search, relations, graph, regions, modes, categories, feasibility on 4 device profiles and reference export identical to the web model through `bundled-expected.json`), `KnowledgeTest`, `MeasurementsTest`, `RecordExportTest`, `EstimateTest` (new) | all pass | passed in the Android build job (testDebugUnitTest) | PASS |
| Web | Browser tests, 33 per size × 4 sizes (6 new tests on the bundled dataset, one of them for the real applications list, a record's detail and feasibility; 1 new test for the estimate screen; the 7 SYNTHETIC tests run with the bundled library switched off so they still test the tools) | all pass | 132 passed | PASS |
| Android | Instrumented tests: `AppFlowTest` t01 to t13 (t13 now opens the bundled dataset first, checks the Real applications list, then the SYNTHETIC tools), new t14 (estimate screen: typed lux gives the expected range and verdicts; the light sensor button reads or reports) and `CoreGoldenTest` | all pass | 16 of 16 on each emulator | PASS (emulator) |
| Android | Release APK installs over the published v0.4.0 APK without uninstalling, launches and keeps running | versionName 0.5.0, data kept, no crash | as expected on all 3 (certificate SHA-256 `497ce280…8a3e`, unchanged) | PASS (emulator) |
| Android | Light sensor on the estimate screen | a reading, or a clear message | the emulators' light sensors sent no value in 2 s, so the app showed "No reading came from the light sensor in 2 s. Type a lux value instead." (screenshot 49b) | PASS (emulator); real sensor NOT TESTED |
| Hardware | Any physical phone or tablet | | | NOT TESTED |

## Results: data

| Check | How | Result |
|---|---|---|
| Each publication exists with the stated title, authors, journal, year and DOI | Fetched by the research pass from PubMed, PMC, the publisher, a guideline body or a repository; URLs listed in each record's verification note | 92 of 92 fetched (Oh 2015 from the project's 2026-12-22 reference check; the 2026-12-23 fetch failed) |
| PMIDs | Copied only when shown on a fetched page | 82 of 92 have a PMID; PubMed often showed a bot check, so the second round checked them on Europe PMC; the rest are left empty rather than guessed. The same check corrected the citation details of three records (Burkhart 2009, MacLean 2010, MacLean 2014) |
| Every protocol value is in its source | The builder marks a value `reported` only when the number appears in the quoted text; otherwise `derived` with the quote kept | 46 wavelengths, 20 irradiances, 55 durations, 19 energy densities reported; 17 values derived in protocols (each with its source text) |
| Independent spot checks (re-fetched by the integrator, not the research pass) | Powner 2024 (670 nm, 10 nm half-power band, 40 mW/cm², 15 min, 800 cm², 400 mm, 15 + 15 people, 27.7 %); Schöllhorn 2023 (72 men, 60 cm, 3.5 h from 4 h before bed, about 5 to 150 lx mEDI); Eells 2003 (670 nm, 25 to 30 nm band, 28 mW/cm², 4 J/cm², 2 min 24 s, 1 inch, 5/25/50 h); Martin 2021 (525 ± 10 nm, 4 to 100 lx at 1 to 2 m, 1 to 2 h a day, 29 patients) | all match the dataset |
| Researchers and roles | Institution pages fetched; roles stated with the basis | 27 records; Seheult communicator; Hamblin, Holick and Moore-Ede researcher and communicator; Zimmerman hypothesis author |
| Secondary sources | The Light Doctor and a Harvard news page listed as secondary; no numbers taken from them | as stated |
| Unverifiable items | Listed, not filled in | docs/science/MISSING-DATA.md part 2 |

## Acceptance against the PRD deliverables

| Deliverable | Status |
|---|---|
| Populated and validated scientific JSON database | Done: `data/knowledge/datasets/light-biology.json`, 0 errors, 0 warnings |
| Updated and deployed web application | Done after merge (Final run) |
| Updated installable Android APK | Built and emulator-tested; published with the release |
| Knowledge graph populated with scientific records | Done (web and Android; tested centres RES-JEFFERY, PUB-BROWN2022, REG-red, MEC-CCO-PHOTOACCEPTOR) |
| Quantitative exposure protocol database | 82 protocols; parameter completeness in docs/science/MISSING-DATA.md |
| Complete references with direct source URLs | Every publication has a DOI or URL; BibTeX, RIS and CSL-JSON export |
| Scientific coverage report | docs/science/COVERAGE.md |
| Evidence classification and validation report | docs/science/EVIDENCE.md and this report |
| Missing measurements and unresolved questions | docs/science/MISSING-DATA.md |
| Downloadable scientific dataset | Release assets `light-biology-dataset-0.5.0.json` and `light-biology-science-0.5.0.zip` |
| Practical implementation by hardware class | docs/science/PRACTICAL.md and docs/science/APPLICATIONS.md; in both apps under Protocols > Recommendations > Real applications (12 applications, not approved as guidance) |
| Monograph compatibility | Stable ids, `#kb/ID` deep links, `?embed=knowledge`; monograph not changed |
| No fabricated measurements, no unvalidated therapeutic recommendations, no ocular PBM or UV self-treatment functionality | As stated: recommendations are proposed only, eye-targeted and UV records are never run, no new light functions |

## Defects found and fixed during verification

- Browser test: the UVA study (320 to 410 nm) reaches into violet, so feasibility is "insufficient" rather than "not achievable"; the test now uses the 222 nm far-UVC protocol for the "not achievable" case. The app was right.
- Emulator golden test still expected core version 0.4.0; updated.
- Builder: a spectral irradiance with an unconfirmed unit (AAP 2022 phototherapy, "30 mW/cm2 per nm" in a text extraction, likely µW/cm²/nm in print) was first stored as an irradiance; it is now kept as text only.
- Application summaries: the integrator's first drafts had five figures that did not match the cited records (an odds ratio for Golden 2005 that is an effect size, dawn light levels, a 20 to 25 cm distance that is 25 cm, rounded fibromyalgia scores, and two wording points). All were corrected, and a test now checks every number in every summary against the cited records.
- Builder: ambient light at the eye (rooms, light boxes, screens) was first marked eye-targeted, which flagged circadian records as high risk; only devices aimed at or worn over the eyes are eye-targeted now, and the route is noted on the others.

## Open defects and limits

- Not scientifically reviewed; certainty not assessed. A reviewer's decisions go into the builder's input and a new dataset version.
- Coverage is still thin for longer-wave infrared (heat and far-infrared emitter studies), UV dosing (NB-UVB is dosed individually from a test, and sunlight doses for vitamin D are in standard erythema doses, kept as text) and 222 nm eye safety (4 to 37 people per study).
- 10 of 92 publications have no PMID (guidelines, a report, or not indexed); DOIs or source URLs are present for all. Minh 2024 has neither DOI nor PMID; its PubMed Central page is the source.
- Some second-round values came through a summarising page fetch rather than the article table (Wunsch 2014 device values, Gabel 2013 details); each record says so in its limitations.
- The format has no "broadband daylight" region: daylight records use the visible regions plus the tag `broadband`.
- The estimate without an instrument is a model: no screen spectrum has been measured, the band grid is an assumption documented in docs/CALIBRATION-EQUIPMENT.md, and phone light-sensor error is not in the range. It is never used by feasibility.
- Melanopic EDI is stored (new optional field) but not compared by feasibility yet. No device profile has a measured spectrum, and limits such as "at most 10 lux" need an upper-or-lower direction that the format does not carry; both belong with device calibration.
- Bundled datasets cannot be corrected by import in the app (an import with the same id is refused); corrections come with a release.
- Author lists over 15 names end with "et al." (for example Brown 2022 has 18 authors).
- No physical device test of v0.5.0.

## Final run

| Step | Result |
|---|---|
| `9aeb998` on `v0.5.0`: CI (core, WASM, browser 128) | PASS |
| `9aeb998` on `v0.5.0`: Android build, unit tests, 3 emulators (15 of 15 each), upgrade over v0.4.0 on all 3, certificate `497ce280…8a3e` | PASS (emulator) |
| `a3ef6e6` on `v0.5.0`: Android unit test `EstimateTest` failed (the test read a missing colour for daylight; test bug, app unchanged); fixed in `2e56334` | FAIL, fixed |
| `2e56334` on `v0.5.0`: CI (core 87 + 1, WASM 64, browser 132) | PASS |
| `2e56334` on `v0.5.0`: Android build, unit tests, 3 emulators (16 of 16 each), upgrade over v0.4.0 on all 3, certificate `497ce280…8a3e` | PASS (emulator) |
| Earlier Android run on `e9310f8`: the tablet job's tests passed, but its "Publish evidence" step failed (pushing the evidence branch); the rerun on `9aeb998` published all three | Not a test failure |
| `main` at `9aeb998`: deploy to GitHub Pages; live-site check (browser tests against https://jalam1001.github.io/virtual-light-panel/, version.json 0.5.0) | PASS, 128 of 128 |
| `main` at `2e56334` and the report commit `68ead8a`: deploy and live-site check (version.json 0.5.0) | PASS, 132 of 132 |
| Release v0.5.0 published by Javed (2026-12-24 01:15 UTC), tag at `68ead8a`; release workflow attached 9 assets | PASS |
| All 8 files match SHA256SUMS.txt; the dataset asset is identical to `data/knowledge/datasets/light-biology.json`; the science zip holds the dataset and the five reports including APPLICATIONS.md; the web zip reports 0.5.0 and holds the estimate screen | PASS |
| APK signed with the same certificate (SHA-256 `497ce280…8a3e`, CN=Virtual Light Panel test key); both APK names identical | PASS |
| `releases/latest` is v0.5.0, so the site's APK link (`releases/latest/download/virtual-light-panel.apk`) serves this APK; the release wasm equals the web zip's wasm (`46d81bbe…`) | PASS |
| Live site's wasm byte-compared with the release | NOT TESTED (github.io is blocked from this environment; the site was deployed from the same commit `68ead8a` and passed its live check) |
