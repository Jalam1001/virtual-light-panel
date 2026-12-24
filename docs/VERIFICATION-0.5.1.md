# Verification report: Virtual Light Panel v0.5.1

Branch `v0.5.1`, commit tested: see "Runs" below. Date: 2026-12-24. Baseline: release v0.5.0 (tag at `68ead8a`), dataset `light-biology` 1.0.0.

This is the completion report that the database improvement PRD (section 7.5) asks for **before** any public release. Javed approved it on 2026-12-24 and published release v0.5.1 (see "Release" at the end). The paragraph below describes the state at review time. At review time nothing was deployed: the live site and release v0.5.0 are unchanged, `main` is unchanged, and no release or tag v0.5.1 exists. The v0.5.0 dataset is kept unchanged at `research/light-biology/baseline/light-biology-1.0.0.json` (and as the v0.5.0 release asset).

- **Software verification**: the revised dataset and the new format load, validate and behave the same in both apps; every earlier function still works.
- **Data verification**: how each parameter was re-checked against its source, and what could not be. Source verified means checked against the source, not scientifically approved. No record is marked scientifically reviewed, certainty stays not assessed, and no recommendation is approved as guidance.

Every Android result is from **emulators**; every web result is from headless Chromium (CI, and locally). No physical device was tested, and no device has been calibrated.

## Environment

| Item | Value |
|---|---|
| Core and web | GitHub Actions, ubuntu-24.04, Rust stable (`wasm32-unknown-unknown`), Node 22, Playwright headless Chromium at four sizes (tablet landscape 1280 × 800, tablet portrait 800 × 1280, phone Pixel 7, desktop 1600 × 1000) |
| Android build | GitHub Actions, ubuntu-24.04, JDK 17, Rust stable with cargo-ndk, compileSdk and targetSdk 35, minSdk 33 |
| Emulators | Android 13 (API 33) `pixel_6` phone; Android 16 (API 36) `pixel_tablet` tablet; Android 16 (API 36) `pixel_7` phone; all Google APIs x86_64 |
| APK | `io.github.jalam1001.vlp`, versionName 0.5.1, signed with the committed key (certificate SHA-256 `497ce280…8a3e`, unchanged since v0.2.0) |
| Literature checks | Eight parallel source audits (WebFetch, WebSearch, a cloud browser) of PubMed, PubMed Central, Europe PMC, publishers, guideline bodies, trial registries and institutional repositories. Bot checks and paywalls were never worked around. The development shell cannot reach these sites. |
| Local checks | Rust tests, Node tests with a locally built WASM, Playwright with a locally installed Chromium, the Android model's JVM tests in a standalone Kotlin harness (the Android SDK is not reachable locally, so Compose screens compile only in CI) |

Evidence: branch `ci-evidence` (core, WASM and browser logs, screenshots) and `evidence/android-api33-phone`, `evidence/android-api36-tablet`, `evidence/android-api36-phone` (unit test XML, instrumentation output, screenshots, upgrade log, signature report).

## What changed

| Part | Change |
|---|---|
| Dataset | `light-biology` 1.0.0 → 1.1.0, same 429 records and ids (no record added or removed, no id changed, no arm split into a new record). |
| Source audit | All 82 protocols, 17 parameters each (1519 audit rows with the new optional quantities): 120 values corrected, 214 added, 793 reclassified (an old unexplained "unavailable" now says not reported, source inaccessible, not applicable or conflicting, with the reason), 392 unchanged. Files: `research/light-biology/extraction/round3/`. |
| Format | Optional keys only (v0.5.0 data validates unchanged): `reason` and `reason_note`, `original` notation, `measurement_location`, structured `uncertainty`, provenance `source_url` and `derivation`; `channels` (discrete peaks); `arms`; `spectral_irradiance`, `optical_power`, `total_energy`; `source_dimensions`, `pulsing`, `weighted_dose`, `thermal_condition`; `parameter_profile`, `exposure_basis`; effect study details; application `hardware_assessment`. |
| Completeness | Judged by kind of study (broadband circadian, narrowband visible, tissue photobiomodulation, ultraviolet, thermal infrared); observational studies and reviews are study-level summaries. Separate from feasibility, evidence and safety. |
| Feasibility | Each spectral channel judged separately; summaries and reported melanopic EDI never "achievable"; clinical and high-risk records read-only. |
| Hardware | "Hardware that can deliver it" replaced by a study-specific assessment: used in the cited study, candidate unverified, physical compatibility established (none), partial or incompatible, clinical-only or high-risk. |
| Effects | All 87 carry population, sample size, control, endpoint, result, uncertainty, limitations and adverse findings; null and adverse results recorded beside favourable ones; a review's own certainty rating kept as attributed. |
| Reports | `docs/science/` regenerated; new `AUDIT-MATRIX.md` and `.csv` (protocol by field, before and after, source, reason, whether corrected) and `CONFLICTS.md` (68 conflicts: 29 substantive, 12 arithmetic, 11 sample count, 10 rounding, 6 units; and the 187 corrections). |

## Completeness, before and after

| Measure | v0.5.0 data | v0.5.1 data |
|---|---|---|
| Incomplete by the v0.5.0 rule (wavelength or region, amount, duration) | 46 | 30 |
| Complete by the v0.5.0 rule | 36 | 52 |
| Revised rule: complete for its kind of study | | 38 |
| Revised rule: insufficient for its kind of study | | 36 |
| Revised rule: study-level summary (not a protocol) | | 8 |

Every still-missing applicable parameter has a reason (docs/science/MISSING-DATA.md part 1). Nothing was filled by guessing.

## Results: software

Runs on commit `31379f9` (CI and Android workflows on branch `v0.5.1`; the first push, `4ab5bea`, gave the same results except that it lacked the new Android screen check). Local runs on `4ab5bea` matched CI.

| Area | Test | Expected | Actual | Result |
|---|---|---|---|---|
| Core | Rust unit tests (jni-host), golden file current (version 0x000501) | all pass | 87 + 1 passed | PASS |
| Data | Bundled dataset validates in the web model, no errors or warnings; committed file equals the builder's output | as stated | 0 errors, 0 warnings, 429 records; equal | PASS |
| Web model | WASM, data, model, knowledge, estimate, field-state (new, synthetic fixtures) and PRD acceptance (new, bundled data) tests | all pass | 87 passed, 0 failed | PASS |
| Android model | JVM unit tests: BundledKnowledgeTest (parity with the web model on the bundled data, now including field states and completeness), FieldStatesTest (new), KnowledgeTest, MeasurementsTest, RecordExportTest, EstimateTest | all pass | 31 passed, 0 failed | PASS |
| Web | Browser tests, 38 per size × 4 sizes, including 5 new v0.5.1 tests (field states and completeness panel, channels and arms, hardware assessment, per-channel feasibility, 390 px phone width without sideways scrolling on the new-feature records) | all pass | 152 passed | PASS |
| Android | Instrumented tests AppFlowTest t01 to t14 and CoreGoldenTest; t13 now also opens bundled PRO-PAPAGEORGIOU2000-1 (insufficient, wavelength not applicable, 415 and 660 nm channels, irradiance source inaccessible), PRO-LAM2016-1 (complete, arms), PRO-ZADIK2019-1 (fluence conflicting) and REC-APP-RED-BODY (study-specific assessment, NIR LED incompatible with the 670 nm study, nothing physically compatible); screenshots 50 and 51 | all pass | 16 of 16 on each of the 3 emulators | PASS (emulator) |
| Android | Release APK installs over the published v0.5.0 APK without uninstalling, launches, keeps data | versionName 0.5.1, same first install time | as expected on all 3; certificate SHA-256 `497ce280…8a3e` unchanged; release APK SHA-256 `e4712241…f501` (CI build of 31379f9) | PASS (emulator) |
| Deployment | v0.5.0 site and release untouched | no deploy from v0.5.1 | Pages deploy and live check run only on `main`; neither ran | PASS |
| Hardware | Any physical phone or tablet | | | NOT TESTED |

## Results: the PRD acceptance tests (section 8)

`tests/wasm/acceptance-051.test.mjs` runs these on the bundled dataset in CI; the Android model gives identical completeness, field states, categories and feasibility (`BundledKnowledgeTest` parity through `bundled-expected.json`).

| Test | Expected | Actual | Result |
|---|---|---|---|
| Complete audit | 82 protocols, 17 parameters each, every gap with a reason, before/after counts on the old and new definitions | as stated (tables above) | PASS |
| Provenance | every new or changed reported value has its source and place; every derived value its method | as stated | PASS |
| Schöllhorn 2023 | condition-level values, not one average | 8 condition arms with their luminance and melanopic values from the follow-up Table 1, after checking it is the same experiment | PASS |
| Wood 2013 | goggles stimulus only on the goggles arm | 470 nm only on PRO-WOOD2013-2; removed from the tablet-only effect; arms separate; PMID 22850476 confirmed | PASS |
| Lam 2016 | four arms, 122 people, primary and secondary endpoints apart | 32 / 31 / 29 / 30; MADRS change and response/remission separate; wavelength not applicable | PASS (also re-read by me on PubMed) |
| Kemper 2022, micro versus milli | unit corrected only from the official AAP source; spectral irradiance separate | spectral irradiance is its own quantity, broadband irradiance not reported, record clinical and read-only. **The unit itself is not confirmed**: the AAP site showed a bot check and the guideline is not in PMC, so the value stays "source inaccessible" with the old third-party transcription kept only as notation | PARTIAL (unit NOT VERIFIED) |
| Zadik 2019 | inconsistency preserved and flagged | 31.25 mW/cm² × 40 s = 1.25 J/cm² against a printed 1.0 J/cm²: kept as printed, marked conflicting, listed; the other four protocols are consistent or rounding | PASS (table re-read by me) |
| Papageorgiou 2000 | two discrete peaks; a red-only source cannot match | 415 nm and 660 nm channels; no 415 to 660 nm range; red-only test device not achievable; red LED marked incompatible for the mixed arm. Doses are in the full text, which showed a bot check: source inaccessible | PASS |
| Powner 2024 / Jeffery 2025 | hardware per study condition; 850 nm cannot match 670 nm | red LED used in Powner only, NIR LED used in Jeffery only and incompatible with Powner; displays candidates for the 670 nm condition only | PASS |
| Completeness criteria | broadband without a wavelength can be complete; narrowband without a dose cannot; a review is not one protocol | as stated (Lam complete; Golden, Huang, Jagdeo, Wan, Vatansever summaries) | PASS |
| Hardware | no uncalibrated display shown as verified; clinical and high-risk read-only | no item physically compatible; four device profiles never "achievable"; all UV, eye-targeted and clinical records read-only | PASS |
| Integrity | no broken links, duplicates or fabricated values; no synthetic data; no automatic review or approval | as stated | PASS |
| Import/export, backup/restore, deep links, offline | keep working | existing tests pass (web and Android) | PASS (emulator for Android) |
| Phone width | sources and field states readable without sideways scrolling | browser test at 390 px wide on records with channels, arms and an assessment: no horizontal overflow; Android phone screenshots 50 and 51 wrap text | PASS (web, emulator) |

## Results: data

| Check | How | Result |
|---|---|---|
| Independent spot checks (re-read by the integrator, not the auditors) | Lam 2016 abstract on PubMed; Zadik 2019 Table 1 (open repository PDF) | both match the dataset |
| Identifiers | PMIDs and DOIs set only when shown on a page that was read | 84 of 92 publications have a PMID (82 before); Minh 2024 and Sugihara 2024 added |
| Values not representable | kept as source notation with a reason (melanopic lux of the older convention, SED, percent of skin, "in contact") | listed in MISSING-DATA.md part 3 |
| Access limits | recorded per audit group | MISSING-DATA.md part 2 |

## Open items for review

1. Kemper 2022 spectral irradiance unit (µW versus mW per cm² per nm): needs a read of the official AAP guideline (Cloudflare check blocked the audit).
2. Papageorgiou 2000, Avery 2001, Wood 2013 Table 1, MacLean 2010, Rhodes 2010 and other paywalled full texts: their missing doses are "source inaccessible", not "not reported".
3. Terman 2005 full text was read from cet.org, the authors' own institute; accepted as an author repository.
4. No device is calibrated; no physical test; no scientific review.

## Release

Released by the earlier process: `main` fast-forwarded to `3add2c7`, CI and live check, then Javed's Publish tap, same signing key.

| Check | Result |
|---|---|
| `main` at `3add2c7`: CI tests, deploy to GitHub Pages, live-site check (browser tests against https://jalam1001.github.io/virtual-light-panel/, version.json 0.5.1) | PASS, 152 of 152 |
| Release v0.5.1 published by Javed (2026-12-24 13:54 UTC), tag at `3add2c7`; release workflow attached 9 assets (same set as v0.5.0) | PASS |
| All 8 files match SHA256SUMS.txt; the dataset asset is identical to `data/knowledge/datasets/light-biology.json` (light-biology 1.1.0); the science zip holds the dataset, the round 3 audit files and the reports including AUDIT-MATRIX and CONFLICTS; the web zip reports 0.5.1 | PASS |
| APK signed with the same certificate (SHA-256 `497ce280…8a3e`, CN=Virtual Light Panel test key), read from the APK's v2 signing block; both APK names identical (SHA-256 `5ac62aad…18b4`, release build of `3add2c7`) | PASS |
| `releases/latest` is v0.5.1, and the site's APK link (`releases/latest/download/virtual-light-panel.apk`) redirects to v0.5.1 and downloads this exact APK; the release wasm equals the web zip's wasm (`1efac945…`), the hash the live check recorded for the deployed site | PASS |
| Physical phone or tablet | NOT TESTED |
