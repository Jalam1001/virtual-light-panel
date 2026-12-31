# Changelog

## v0.6.0 (in preparation, not released): Lux Meter in both apps, front page

- Lux Meter section (APK and web app), from Pocket Lux Meter: Measure (live lux, graph, minimum, maximum, time-weighted average, lux-hours, run time, readings), Source (APK: the phone's light sensor and its details; web: the browser's light sensor behind the Chrome setting Generic Sensor Extra Classes, or a camera estimate with fixed exposure), Recordings (CSV in Pocket Lux Meter's format plus a source column; share, save to Download/VirtualLightPanel/LuxMeter, delete with a confirm) and Settings (interval 0.25 to 60 s, save each session, keep the screen on, calibration factor 0.01 to 100, camera calibration on the web).
- Core: `core/src/lux.rs` (statistics of a reading that holds until the next one, factor, camera estimate E = C·Y/(t·ISO), calibration), exported to WebAssembly and JNI; golden values and a golden session sequence checked by both builds.
- Links: "Use average in Estimate" (Calibration, Estimate without an instrument, estimated melanopic EDI) and "Save as a measurement" (the existing reading form, filled in, uncalibrated); Estimate gets "Open the lux meter". Its own light sensor button stays.
- Front page at `home/` (hand-built HTML, CSS and JavaScript); the web app stays at the site root so existing links and embeds keep working. The service worker keeps the app's stored page separate from the front page.
- Tests: Rust unit tests, golden values, browser tests with test-only sensor and camera stand-ins, Android unit and emulator tests with readings pushed by the test, and the upgrade test from v0.5.2.
- Verification: [docs/VERIFICATION-0.6.0.md](docs/VERIFICATION-0.6.0.md).

## v0.5.2 (in preparation, not released): scientific knowledge base expansion (Veto 2020 and its references)

- Dataset `light-biology` 1.2.0: Peter Veto, "Daylighting: why infra-red should be explored" (Lighting Res Technol 2020;52(3):443-447) and all 53 of its references audited. 41 publications added, 2 already in the dataset and enriched, 10 excluded with a reason (7 with no light-exposure content, 1 retracted in 2020, 1 ecological correlation only, 1 unverifiable from allowed sources). Now 136 publications, 135 effects, 101 protocols, 40 targets, 28 mechanisms, 44 conditions, 32 researchers, 31 hardware records.
- Wavelength-specific mitochondrial modulation (Sanderson et al. 2018): 750 nm, 810 nm and 950 nm are separate records with their own direction and evidence class, with the additive 750 + 950 nm result and the rat outcome as their own records. Laboratory and animal work stays labelled as such.
- Spectral interactions as their own relationships: `complementary_with` (670 nm light against bright-white-light retinal damage in rats), `antagonistic_to` (750/950 nm versus 810 nm on cytochrome c oxidase; red versus flickering blue on eye growth in tree shrews) and `additive_with` (750 + 950 nm), each with its sources, evidence class and experimental context.
- Competing mechanism views: cytochrome c oxidase as the primary photoacceptor is marked `contested`, with Quirk and Whelan (2020) as the contesting source and nitric oxide photorelease and wavelength-specific modulation as alternatives. Mechanism records carry `status`, `alternatives`, `contested_by` and `evidence_note`.
- Device applicability on every effect and protocol (`exposure_sources`): what an electronic display, a dedicated red device, a dedicated near-infrared device, natural daylight and specialised equipment can deliver, each with a reason, and a note that no bundled display profile is calibrated. No infrared study became a screen protocol: a screen is marked as unable to emit the band.
- Radiant exposure H = E × t is recorded as a mechanism with its reciprocity caveat (Chung 2012, Rojas and Gonzalez-Lima 2011): equal J/cm² at a different irradiance need not give the same effect.
- Reference check in CI (`scripts/check-references.mjs`, `.github/workflows/refcheck.yml`): every DOI resolved at doi.org and compared with Crossref, every PubMed id checked at NCBI, every source page requested. 138 of 138 DOIs registered; 19 PubMed ids confirmed by DOI lookup and added.
- Reports: [docs/science/REFERENCE-AUDIT.md](docs/science/REFERENCE-AUDIT.md) (one row per reference) and [docs/science/INTERACTIONS.md](docs/science/INTERACTIONS.md).
- No new application features, no interface redesign, no new dependencies; web/PWA and Android show the new fields identically and the service worker updates the cached dataset.
- Verification: [docs/VERIFICATION-0.5.2.md](docs/VERIFICATION-0.5.2.md) (submitted for review; not released).

## v0.5.1 (2026-12-24): scientific database improvement

Release: https://github.com/Jalam1001/virtual-light-panel/releases/tag/v0.5.1 · APK: https://github.com/Jalam1001/virtual-light-panel/releases/latest/download/virtual-light-panel.apk

- Format (all new keys optional; v0.5.0 datasets validate unchanged): why a value is missing (`reason`: not reported, source inaccessible, not applicable, conflicting) with `reason_note`, the source's own notation (`original`), `measurement_location`, structured `uncertainty`, provenance `source_url` and `derivation`; spectral irradiance, optical power and total energy as their own quantities; discrete spectral `channels`; study `arms`; `split_from`; source dimensions, pulsing, weighted UV dose and thermal condition; `parameter_profile` and `exposure_basis`; study details on effects; a study-specific `hardware_assessment` on applications. See docs/KNOWLEDGE-DATA.md.
- Completeness by kind of study (broadband circadian, narrowband visible, tissue photobiomodulation, ultraviolet, thermal infrared, observational or review), kept apart from device reproducibility, evidence and safety. Reviews and observational studies are study-level summaries, not protocols.
- Feasibility judges each spectral channel; melanopic EDI and study-level summaries are never shown as achievable; clinical and high-risk records are marked read-only.
- Record details in both apps show each parameter's state, notation, measurement place, uncertainty, reason and source link, a completeness panel, channels and arms, and the study-specific hardware assessment (a display counts as physically compatible only with validated measurements). Phone layout without sideways scrolling.
- Tests: SYNTHETIC feature fixtures, PRD acceptance tests (web, Android unit), web/Android parity on the new rules.
- Dataset `light-biology` 1.1.0: every one of the 82 protocols re-checked against its sources, 17 parameters each, with a reason for each gap; discrete channels (Papageorgiou 2000, Naeser 2014, Liebert 2021 and others), study arms, effect details, the Zadik 2019 fluence discrepancy and other conflicts flagged, study-specific hardware assessment for the 12 applications. v0.5.0 dataset kept in research/light-biology/baseline/. Reports: docs/science/AUDIT-MATRIX.md, CONFLICTS.md.
- Verification: [docs/VERIFICATION-0.5.1.md](docs/VERIFICATION-0.5.1.md).

## v0.5.0 (2026-12-23): light and human biology scientific dataset

Release: https://github.com/Jalam1001/virtual-light-panel/releases/tag/v0.5.0 · APK: https://github.com/Jalam1001/virtual-light-panel/releases/latest/download/virtual-light-panel.apk

- Bundled dataset `light-biology` 1.0.0 in both apps: 92 publications (each fetched from PubMed, PubMed Central, Europe PMC, the publisher, a guideline body or an institutional repository), 27 researchers (original researchers and communicators marked), 29 targets, 21 mechanisms, 35 conditions, 87 effects, 82 published exposure protocols, 20 proposed recommendations (12 real applications by hardware), 7 contraindications and 29 hardware records, across all nine spectral regions and broadband daylight.
- Calibration > Estimate without an instrument (web and Android): estimated melanopic EDI = modelled melanopic DER of the colour shown (core/src/estimate.rs, CIE S 026 tables) × typed lux or, on Android, the phone's light sensor; shown as a range with verdicts against Brown 2022 levels, labelled not calibrated, never saved or used by feasibility. Plain-language explanation and the equipment that would calibrate it in both apps and docs/CALIBRATION-EQUIPMENT.md. Core: vlp_est_display_der (WASM, JNI, golden values).
- Real applications section in both apps (Protocols > Recommendations) and docs/science/APPLICATIONS.md: twelve applications with evidence, unchanged published parameters, hardware and limits; not approved as guidance.
- Second research round: full texts where open, PMIDs and citation fixes checked on Europe PMC, dawn simulation, skin and acne, wound healing, far infrared, ultraviolet and vitamin D doses, far-UVC eye safety.
- Every protocol parameter is reported (number in the quoted source text), derived (how is stated) or unavailable; values in units the format does not take are kept as text. Source material, builder and conversion log in `research/light-biology/` and `scripts/build-light-biology.py`.
- Reports: coverage, evidence classification and validation, missing measurements and unresolved questions, practical implementation by hardware class (`docs/science/`).
- Records are source verified, not scientifically reviewed: no recommendation shows as guidance and the Knowledge Base says so. Eye-targeted and ultraviolet records are high risk and never run.
- Format: optional `melanopic_edi` quantity (lx, CIE S 026) on protocols and recommendations, kept apart from photopic illuminance.
- The dataset is cached for offline use on the web; the release also carries the dataset file and a zip with its reports and source files.
- Tests: the bundled dataset validates with no errors or warnings, every value has provenance, nothing is synthetic, and web and Android give identical search, graph, category, feasibility and export results on it (`bundled-expected.json`, BundledKnowledgeTest).
- Verification: [docs/VERIFICATION-0.5.0.md](docs/VERIFICATION-0.5.0.md).

## v0.4.0 (2026-12-23): scientific knowledge and exposure-protocol database

Release: https://github.com/Jalam1001/virtual-light-panel/releases/tag/v0.4.0 · APK: https://github.com/Jalam1001/virtual-light-panel/releases/latest/download/virtual-light-panel.apk

- Dataset format `vlp-knowledge/1` with eleven linked record types (researchers, publications, targets, mechanisms, effects, objectives, conditions, protocols, recommendations, contraindications, hardware), one specification (`data/schemas/knowledge/spec.json`) generating the JSON Schemas, 13 templates and the field reference. Unknown values are explicitly unavailable, never zero; every reported value has a unit and provenance.
- Evidence: seven classes, separate from study design, certainty (GRADE-style) and five verification statuses. Protocols and practical recommendations are separate records; only recommendations approved for guidance after review show as reviewed.
- Validation on import in both apps: schema, units, duplicates (ids, DOIs, PubMed ids, titles), references across datasets, SYNTHETIC labelling, versions and updates (patches), with a report; nothing is stored until confirmed. Backup and restore; removal is refused while other datasets depend on a dataset. The same files work on web and Android.
- Knowledge Base in both apps: search and filters, record details, related records, publication links, BibTeX/RIS/CSL-JSON export, Markdown summaries, deep links, a spectrum navigator (nine regions) and an interactive knowledge graph.
- Protocols in both apps: published protocols, established clinical protocols, reviewed recommendations and unverified records kept apart; side-by-side comparison with sorting; device feasibility against v0.3.0 calibration data (achievable based on validated measurements, partial, not achievable, insufficient data), computed in the Rust core (`feasibility.rs`). Feasibility is not efficacy.
- The six modes link to their knowledge records; nothing starts a protocol, and eye-targeted or ultraviolet protocols are never run.
- Melanopic EDI and DER switched on with the CIE S 026 tables (CIE, CC BY-SA 4.0), checksums verified at build time.
- Embedding and monograph support: stable ids, `#kb/ID` deep links, `?embed=knowledge|protocols`, optional `monograph` cross-reference metadata.
- No scientific dataset is included; SYNTHETIC test fixtures only.
- Verification: [docs/VERIFICATION-0.4.0.md](docs/VERIFICATION-0.4.0.md).

## v0.3.0 (2026-12-23): optical calibration and measurement infrastructure

Release: https://github.com/Jalam1001/virtual-light-panel/releases/tag/v0.3.0 · APK: https://github.com/Jalam1001/virtual-light-panel/releases/latest/download/virtual-light-panel.apk

- Device profiles (schema `vlp-device-profile/2`) for the Galaxy Tab A9+ SM-X210, Galaxy S26, OnePlus 8 Pro, a generic monitor and user-added devices; every value classed as measured, manufacturer-specified, estimated or unavailable, with its source. All bundled values are unavailable and calibration is pending.
- Measurement mode in both apps, the same workflow on web and Android: seven lights, hardware brightness (Android), software intensity, duration, full-screen uniform output, then a reading form with repeats, instrument and calibration status, distance, orientation, environment, spectrum file and notes. The browser's limits (no hardware brightness) are stated.
- Distance and brightness runs (5, 10, 20, 30, 50 cm or your own); response curves with no inverse-square assumption.
- Calibration dashboard: brightness and distance curves, spectral channels, repeatability, missing parameters, provenance and instruments; device comparison under matching conditions only.
- Rust core: band integration, spectral fractions, 440 to 495 nm blue irradiance, melanopic irradiance, DER and EDI (CIE S 026), repeatability statistics, comparison with uncertainty, AS7341 processing and a calculation gate with shared reasons. Calculations run only from measured, calibrated inputs; melanopic EDI and DER stay unavailable because the CIE tables are not bundled. Golden file: 473 cases and 8 sequences.
- Measurement export and import (`vlp-measurements/1` JSON and CSV), identical in both apps; labelled SYNTHETIC test fixtures.
- Optional ESP32 + AS7341 firmware with wiring docs (USB serial and BLE, `vlp-sensor/1` packets), compiled in CI; not tested on hardware. Web Serial and Web Bluetooth on the web, BLE on Android, log-file import everywhere.
- Docs: measurement procedure, data schemas, firmware README; v0.2.0 features kept, session records still in Experiments.
- Verification: [docs/VERIFICATION-0.3.0.md](docs/VERIFICATION-0.3.0.md).

## v0.2.0 (2026-12-22): native Android app

Release: https://github.com/Jalam1001/virtual-light-panel/releases/tag/v0.2.0 · APK: https://github.com/Jalam1001/virtual-light-panel/releases/latest/download/virtual-light-panel.apk

- Android app (Kotlin, Jetpack Compose) on the same Rust core, called through JNI; Android 13 and later, arm64-v8a and x86_64.
- All six modes with RGB, software intensity, duration, sunrise settings, presets and history; offline, no internet permission, no account.
- Hardware (window) brightness separate from software intensity, immersive full screen, screen-awake control; every display setting restored when a session ends.
- Leaving the app, screen off or lock ends a session; Back, Escape, double tap and STOP end it at once; thermal warning at Moderate, stop at Severe.
- Device, display, battery, thermal and ambient light sensor information, with unsupported items labelled.
- Measurement mode (red, green, blue, white, cyan, amber, custom RGB) and local session and measurement records with instrument readings, distance and notes; JSON and CSV export.
- Core: `measure`, `safety` and `jni` modules; 246 golden values shared by the WASM and Android builds.
- Web app: v0.2.0, APK download link in Settings.
- APKs signed with a fixed key kept in the repository, so later versions install over this one.
- Verification: [docs/VERIFICATION-0.2.0.md](docs/VERIFICATION-0.2.0.md).

## v0.1.0 (2026-12-22): web light generator

Release: https://github.com/Jalam1001/virtual-light-panel/releases/tag/v0.1.0

- Shared Rust core compiled to WebAssembly; six modes, full-screen light, timer with pause, resume and immediate stop, presets and history, offline PWA.
- Six-section layout; knowledge, protocol and calibration schemas with no scientific content.
- Verification: [docs/VERIFICATION-0.1.0.md](docs/VERIFICATION-0.1.0.md).
