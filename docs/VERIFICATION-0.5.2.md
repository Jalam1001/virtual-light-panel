# Verification report: Virtual Light Panel v0.5.2

Branch `v0.5.2`, commit tested: see "Runs" below. Date: 2026-12-24. Baseline: release v0.5.1 (tag at `3add2c7`), dataset `light-biology` 1.1.0.

This is the completion report for the Scientific Knowledge Base Expansion PRD, submitted **before** any public release. Nothing is deployed: the live site and release v0.5.1 are unchanged, `main` is unchanged, and no release or tag v0.5.2 exists. The v0.5.1 dataset is kept unchanged at `research/light-biology/baseline/light-biology-1.1.0.json` (and as the v0.5.1 release asset).

- **Software verification**: the expanded dataset and the three new optional field groups load, validate and behave identically in both apps; every earlier function still works.
- **Data verification**: how each new reference was checked at its source, what could not be, and what is explicitly recorded as unavailable or unverified. Source verified means checked against the source, not scientifically approved. No record is marked scientifically reviewed, certainty stays not assessed, and no recommendation is approved as guidance.

Every Android result is from **emulators**; every web result is from headless Chromium (CI, and locally). No physical device was tested, and no device has been calibrated.

## Environment

| Item | Value |
|---|---|
| Core and web | GitHub Actions, ubuntu-24.04, Rust stable (`wasm32-unknown-unknown`), Node 22, Playwright headless Chromium at four sizes (tablet landscape 1280 × 800, tablet portrait 800 × 1280, phone Pixel 7, desktop 1600 × 1000) |
| Android build | GitHub Actions, ubuntu-24.04, JDK 17, Rust stable with cargo-ndk, compileSdk and targetSdk 35, minSdk 33 |
| Emulators | Android 13 (API 33) `pixel_6` phone; Android 16 (API 36) `pixel_tablet` tablet; Android 16 (API 36) `pixel_7` phone; all Google APIs x86_64 |
| APK | `io.github.jalam1001.vlp`, versionName 0.5.2, signed with the committed key (certificate SHA-256 `497ce280…8a3e`, unchanged since v0.2.0) |
| Literature work | Six parallel source extractions (WebFetch and WebSearch) of PubMed, PubMed Central, publishers, guideline bodies and institutional repositories, plus the letter's own manuscript (Deutsche Nationalbibliothek). Bot checks and paywalls were never worked around; where one blocked a page, the gap is recorded. The development shell cannot reach these sites. |
| Identifier check | `scripts/check-references.mjs` in GitHub Actions (`.github/workflows/refcheck.yml`): doi.org, Crossref and NCBI are unreachable from the development shell, so this runs in CI and publishes its report to `evidence/refcheck`. |
| Local checks | Rust tests, Node tests with a locally built WASM. Playwright's browser could not be installed locally this time, so browser results are from CI only. The Android SDK is not reachable locally, so the Android app compiles only in CI. |

Evidence: branch `ci-evidence` (core, WASM and browser logs, screenshots), `evidence/refcheck` (the identifier and link report) and `evidence/android-api33-phone`, `evidence/android-api36-tablet`, `evidence/android-api36-phone` (unit test XML, instrumentation output, screenshots, upgrade log, signature report).

## What changed

| Part | Change |
|---|---|
| Source | Peter Veto, "Daylighting: why infra-red should be explored", Lighting Research & Technology 2020;52(3):443-447, DOI 10.1177/1477153519887520. Read in full from the author's manuscript at the Deutsche Nationalbibliothek; the citation was confirmed on the publisher's page. |
| Dataset | `light-biology` 1.1.0 → 1.2.0: 44 publications added (41 of the 53 references, the letter itself, Quirk and Whelan 2020 for the competing mechanism view, and Barolet et al. 2016 for solar infrared figures), 48 effects, 19 protocols, 11 targets, 7 mechanisms, 9 conditions, 5 researchers, 2 hardware records. No earlier record was removed and no id changed. |
| Reference audit | All 53 references: 41 added, 2 already in the dataset (Barrett 2013, Vatansever 2012; enriched, not copied), 10 excluded with a reason. One row per reference in `docs/science/REFERENCE-AUDIT.md`. |
| Wavelength-specific effects | Sanderson et al. 2018 is five records: 750 nm (inhibits), 810 nm (activates), 950 nm (inhibits), 750 + 950 nm (additive) and the rat outcome, each with its own direction and evidence class. |
| Interactions | New optional effect fields `complementary_with`, `antagonistic_to`, `additive_with`: 8 relationships, each with its sources, evidence class and experimental context. |
| Device applicability | New optional field `exposure_sources` on every effect and protocol: what an electronic display, a dedicated red device, a dedicated near-infrared device, natural daylight and specialised equipment can deliver, each with a reason, and the calibration state for displays. |
| Mechanisms | New optional fields `status`, `alternatives`, `contested_by`, `evidence_note`. Cytochrome c oxidase as the primary photoacceptor is `contested`; nitric oxide photorelease and wavelength-specific modulation are `hypothesis` and `proposed`. |
| Dose | `MEC-DOSE-RATE`: H = E × t with the reviews' caveat that reciprocity may not hold, so equal J/cm² at a different irradiance need not give the same effect. |
| Reports | New `docs/science/REFERENCE-AUDIT.md` and `INTERACTIONS.md`; the rest of `docs/science/` regenerated. |
| Application | No new features, no interface changes, no new dependencies. Both apps render the new structured fields with their existing record-detail code. |

## Results: software

Runs on commit `0e15e4d` (CI and Android workflows on branch `v0.5.2`). Earlier pushes on this branch gave the same results except where a test was still missing from CI's list or expected the old version string.

| Area | Test | Expected | Actual | Result |
|---|---|---|---|---|
| Core | Rust unit tests (jni-host), golden file current (version 0x000502) | all pass | 87 + 1 passed | PASS |
| Data | Bundled dataset validates in the web model, no errors or warnings; committed file equals the builder's output; every v0.5.1 record id kept | as stated | 0 errors, 0 warnings, 574 records; equal; all kept | PASS |
| Web model | WASM, data, model, knowledge, estimate, field-state, v0.5.1 acceptance and v0.5.2 acceptance (new) tests | all pass | 99 passed, 0 failed | PASS |
| Android model | JVM unit tests, including BundledKnowledgeTest and FieldStatesTest extended with the v0.5.2 parity checks (interaction groups, exposure-source rows, labels, mechanism status) | all pass | all passed (CI "Build and unit-test the app") | PASS |
| Web | Browser tests, 41 per size × 4 sizes, including 3 new v0.5.2 tests (interactions and exposure sources on SYNTHETIC fixtures; the wavelength-specific records and the contested mechanism on the bundled data; the letter searchable and in the graph) | all pass | 164 passed | PASS |
| Android | Instrumented tests AppFlowTest t01 to t14 and CoreGoldenTest; t13 now also opens EFF-SANDERSON2018-1 (interactions, exposure sources, "Cannot emit this spectral region"), EFF-ALBARRACIN2011-1 (complementary) and MEC-CCO-PHOTOACCEPTOR (contested); screenshots 52 and 53 | all pass | 16 of 16 on each of the 3 emulators; 42 screenshots each | PASS (emulator) |
| Android | Release APK installs over the published v0.5.1 APK without uninstalling, launches, keeps data | versionName 0.5.2, same first install time | as expected on all 3; certificate SHA-256 `497ce280…8a3e` unchanged; release APK SHA-256 `c850e526…3707` (CI build of `961f675`); cold launch 1.6 s | PASS (emulator) |
| Deployment | v0.5.1 site and release untouched | no deploy from `v0.5.2` | Pages deploy and live check run only on `main`; neither ran | PASS |
| Hardware | Any physical phone or tablet | | | NOT TESTED |

### Runs

| Workflow | Commit | Result |
|---|---|---|
| CI and Pages (core, data, web model, browser) | `961f675` | success; 164 browser checks, 99 model checks, 88 core checks |
| Android (build, unit tests, 3 emulators) | `961f675` | success; `result=PASS` on api33-phone, api36-phone and api36-tablet |
| Reference check (DOI, PubMed, links) | `1879ccf` | success; report on `evidence/refcheck` |

An earlier run on `0e15e4d` failed one assertion only: `CoreGoldenTest` still expected core version 0.5.1. The dataset, model, interaction and exposure-source checks and the upgrade test passed in that run too.

## Results: the PRD acceptance criteria (section 10)

`tests/wasm/acceptance-052.test.mjs` runs these on the bundled dataset in CI; the Android model gives identical field states, categories, interactions and exposure-source rows (`BundledKnowledgeTest` parity through `bundled-expected.json`).

| Criterion | Expected | Actual | Result |
|---|---|---|---|
| All 53 references audited | one row per reference, each added, already in the dataset, or excluded with a reason | 41 + 2 + 10 = 53, in `veto-reference-audit.json` and the report | PASS |
| Relevant missing publications incorporated | every reference with light-exposure content stored | 41 added; the 10 exclusions are 7 with no biological light exposure (lighting practice, surveys, glare, thermal comfort, environmental psychology), 1 retracted (Shui 2015), 1 ecological correlation only (Reimchen 1987) and 1 that could not be verified from an accessible source (Piazena and Kelleher 2010) | PASS |
| Duplicate references eliminated | no duplicate id, DOI or PubMed id; the two references already present enriched, not copied | as stated; Barrett 2013 and Vatansever 2012 carry the reference tag and a round-4 note | PASS |
| Wavelength-specific mitochondrial effects represented | 750, 810 and 950 nm separately, with their directions | three records with opposite directions, plus the additive combination and the rat outcome; all laboratory or animal | PASS (re-read by me on PMC) |
| Spectral interactions represented | complementary, antagonistic and additive as distinct relationships with their own evidence | 8 relationships: 3 complementary (670 nm against white-light retinal damage), 3 antagonistic (750/950 versus 810 nm; red versus flickering blue on eye growth), 2 additive (750 + 950 nm) | PASS |
| Quantitative exposure parameters incorporated where available | values only where stated; derivations shown; conflicts kept | 19 new protocols, 17 parameters each, every gap with a reason; Sanderson's two irradiance figures and Albarracin's fluence arithmetic flagged, not corrected | PASS |
| Experimental evidence classified appropriately | animal, cellular and hypothesis work never presented as human | of the 44 new publications: 21 animal, 13 preliminary or observational human, 5 hypothesis or theoretical, 4 cellular or laboratory, 1 systematic review | PASS |
| Screen-based and external-device applications distinguished | every record says what each source can deliver | all 135 effects and 101 protocols carry the five source rows; near-infrared and ultraviolet records say a screen cannot emit the band | PASS |
| Scientific claims linked to verified sources | every reported or derived value with its publication, place and quote | as stated; 138 of 138 DOIs registered at doi.org, titles match Crossref, no PubMed id contradicts its DOI | PASS |
| Web/PWA and Android database consistency | identical model results | parity fixtures regenerated and checked in both apps; Android unit and instrumented tests pass | PASS (Android: emulator) |
| Existing functionality passes regression testing | import, export, backup, restore, deep links, offline, feasibility, calibration unchanged | existing web and Android tests pass; the service worker cache version moved to 0.5.2, so the cached dataset updates | PASS (Android: emulator) |
| Updated application deployed and release documented | after approval | not deployed; release notes and changelog written | PENDING (needs Javed's approval) |
| No infrared research turned into a screen protocol | no display reaches any protocol; no new recommendation | four device profiles never "achievable" on any of the 101 protocols and 20 recommendations; the 12 applications are unchanged and still not approved as guidance | PASS |

## Results: data

| Check | How | Result |
|---|---|---|
| Independent spot checks (re-read by me, not the extraction workers) | Sanderson 2018 full text on PMC; Merry 2017 full text on PMC | both match the dataset, including the 86% versus 88% difference between the abstract and the results text, which the record keeps |
| Identifiers | DOI resolved at doi.org and compared with Crossref; PubMed id compared with the NCBI record; where a record had no PubMed id, NCBI was asked by DOI | 138 of 138 DOIs registered; 19 PubMed ids confirmed by DOI lookup and added; 0 contradictions. The two Crossref "title mismatches" (Kousha 2023, Holick 1980) are markup in the Crossref title, not a different article. |
| Source pages | all 200 links requested | 128 answered, 59 refused automated requests (publisher bot rules, not broken links), 8 server errors, 4 no answer, 1 missing (the Melatonin Research page for Zimmerman 2019, a v0.5.0 record) |
| What the letter says versus what its sources say | each claim checked against the reference it cites | the letter's "most efficient at low irradiation levels over long durations" is **not** in Chung et al. 2012 as worded: that review says lower doses are often better than high ones and that reciprocity may not hold. The dataset records the review's own wording, not the letter's. |
| The letter's claim about daylight infrared levels | needs Piazena and Kelleher 2010 | **not verified**: that article could not be read from an accessible source, so no irradiance figure from it was stored and the claim is recorded as unverified |
| Reference 53 attribution | the letter credits "the lab of Maik Hüttemann" | Hüttemann is the last author; Sanderson is the first author. Recorded as it stands in the publication. |
| Values not representable | kept as source notation with a reason | for example the Gentlewaves device's 4 mW and 0.6 mW are stored as optical power per channel, not as irradiance |

## Open items for review

1. Reference 38 (Piazena and Kelleher 2010): not verifiable from an allowed source (PubMed returned an empty page, Wiley failed, Europe PMC was rate-limited). It is excluded, and the letter's claim that therapeutic red and near-infrared levels overlap daylight near-infrared is recorded as unverified.
2. Holick 1980 (reference 3): the author list and PubMed id were taken from the letter and from Crossref, not from a record page that could be read in full.
3. 33 of the 53 references were read as abstracts only; their missing parameters are "source inaccessible", not "not reported". The report lists which.
4. Veto's letter was read from the author's manuscript (Deutsche Nationalbibliothek), which is marked "For Peer Review"; the published citation was confirmed on the publisher's page, but the final published text was not read.
5. No device is calibrated; no physical test; no scientific review. Certainty stays not assessed for every record.

## Release

Javed approved the report on 2026-12-24 at 16:21 UTC ("Yes, prepare it"), `main` was fast-forwarded from `6f9fa81` to `9ac9a04`, and he published the release at 16:31 UTC.

| Check | Result |
|---|---|
| `main` at `9ac9a04`: CI tests, deploy to GitHub Pages, live-site check (browser tests against https://jalam1001.github.io/virtual-light-panel/, including the three new v0.5.2 tests) | PASS, 164 of 164; the live core file (SHA-256 `eaa54b85…9819`) is the tested build |
| Release v0.5.2 published by Javed (2026-12-24 16:31 UTC), tag at `9ac9a04`; the release workflow attached 9 assets (same set as v0.5.1) | PASS |
| All 8 files match SHA256SUMS.txt | PASS |
| The dataset asset is byte-for-byte identical to `data/knowledge/datasets/light-biology.json` (light-biology 1.2.0, 136 publications), and so is the copy bundled inside the APK (`assets/sci/knowledge/datasets/light-biology.json`) | PASS |
| The science zip holds the dataset, the round 4 extraction files and brief, the reference check, the builder and round modules, and the reports including REFERENCE-AUDIT.md and INTERACTIONS.md | PASS |
| The web zip reports version 0.5.2 and its core file equals the deployed and released one (`eaa54b85…9819`) | PASS |
| APK signed with the same certificate (SHA-256 `497ce280…8a3e`, CN=Virtual Light Panel test key), read from the APK's v2 signing block; both APK names identical (SHA-256 `7405c527…1eac`, release build of `9ac9a04`) | PASS |
| `releases/latest` is v0.5.2, and the site's APK link (`releases/latest/download/virtual-light-panel.apk`) redirects to the v0.5.2 asset | PASS |
| Physical phone or tablet | NOT TESTED |
