# Verification report: Virtual Light Panel v0.6.0

Branch `v0.6.0`. Date: 2026-12-31. Baseline: release v0.5.2 (current published release).

This is the self-verification report for the Lux Meter build. It was written before release, while `main` and the live site were still at v0.5.2. After both phone steps passed, Javed said "Yes, go live" on 2027-01-01, and `v0.6.0` was merged into `main` (commit `8f090f6`). That deployed the front page and the new web app; see "Live site" below. The Android app was checked first as a test APK on branch `apk-drop`.

Every Android result below is from **emulators**. Every web result is from headless Chromium in GitHub Actions. The automated tests feed stand-in sensor and camera readings. On 2027-01-01 Javed checked the test APK on his own phone (steps 1 and 2, below). Nothing has been calibrated.

## Environment

| Item | Value |
|---|---|
| Core and web | GitHub Actions, ubuntu-24.04, Rust stable (`wasm32-unknown-unknown`), Node 22, Playwright headless Chromium at four sizes (tablet landscape 1280 × 800, tablet portrait 800 × 1280, phone Pixel 7, desktop 1600 × 1000) |
| Android build | GitHub Actions, ubuntu-24.04, JDK 17, Rust stable with cargo-ndk, compileSdk and targetSdk 35, minSdk 33 |
| Emulators | Android 13 (API 33) `pixel_6` phone; Android 16 (API 36) `pixel_tablet` tablet; Android 16 (API 36) `pixel_7` phone; all Google APIs x86_64 |
| APK | `io.github.jalam1001.vlp`, versionName 0.6.0, versionCode 600, signed with the committed key (certificate SHA-256 `497ce280…8a3e`, unchanged since v0.2.0) |
| Local checks | Rust tests and Node tests with a locally built WASM. Playwright's browser and the Android SDK cannot be installed in the development shell, so browser and Android results are from CI only. |

Evidence: branch `ci-evidence` (core, WASM and browser logs, screenshots), branches `evidence/android-api33-phone`, `evidence/android-api36-tablet`, `evidence/android-api36-phone` (unit test XML, instrumentation output, 53 screenshots each, upgrade log, signature report), branch `apk-drop` (test APK, its SHA-256 and the commit it was built from).

## What changed

| Part | Change |
|---|---|
| Rust core | New `lux` module, shared by both apps: session statistics (a reading holds until the next one; time-weighted average; minimum; maximum; lux-hours; covered time; reset keeps a running session going), calibration factor check (0.01 to 100), recording intervals, sRGB to linear, frame luminance, camera estimate E = C·Y/(t·ISO) with default C = 4500, and camera calibration from one reference reading. Exposed to the web through WASM and to Android through JNI. Same rules as Pocket Lux Meter. |
| Web app | New Lux Meter section between Calibration and Experiments, with Measure, Source, Recordings and Settings. Light sensor through Chrome's AmbientLightSensor (needs the flag "Generic Sensor Extra Classes"; Chrome rounds to 50 lx), or the camera estimate, labelled as an estimate. Live graph, session numbers, recordings kept in the browser, CSV export. |
| Android app | New Lux Meter section (tab on phones, rail on tablets) with the same four parts, reading the device's light sensor directly. Recordings saved as CSV in app storage, shared, or saved to Download/VirtualLightPanel/LuxMeter. |
| Links | "Use average in Estimate" fills the lux in Calibration > Estimate for estimated melanopic EDI. "Save as a measurement" opens the Calibration reading form with the lux filled and the instrument marked as the uncalibrated light sensor (or camera estimate); nothing is saved until you tap Save. Estimate has a new "Open the lux meter" button. |
| Front page | New hand-built page at `home/` (HTML, CSS, a little JavaScript), dark background with amber, text contrast at least 7:1. Buttons to open the web app and download the APK, a browser light-sensor check, the Chrome flag steps, a "which app to use" table and the research disclaimer. The web app stays at the site root so existing links keep working. |
| Version | 0.5.2 → 0.6.0 in every place the version check covers. |

## Results

Runs on commit `b75b657` (CI and Android workflows on branch `v0.6.0`). Two later commits change only Lux Meter styles in `web/css/app.css` (sub-tabs on one line on phones, session numbers in two columns) and add this report; their runs are listed under "Runs".

| Area | Test | Expected | Actual | Result |
|---|---|---|---|---|
| Core | Rust unit tests (jni-host), including 5 new lux tests; golden file current (version 0x000600, new lux cases and a Lux Meter session sequence) | all pass | 92 + 1 passed | PASS |
| Web model | WASM tests: golden values and sequences (lux included), version check across all files, earlier data, model, knowledge and estimate tests | all pass | 99 passed, 0 failed | PASS |
| Web | Browser tests: 41 earlier tests per size (all of v0.5.2) plus 8 new per size | all pass | 196 passed (49 × 4 sizes) | PASS |
| Web, new | Section and sub-tabs; light sensor readings, statistics, recording and CSV; links to Estimate and the reading form; settings (intervals, factor check, locked while measuring); camera estimate and calibration; earlier Estimate sensor button still works | all pass | 6 tests × 4 sizes passed | PASS (stand-in sensor and camera) |
| Front page | Title, both buttons, browser check, every text contrast at least 7:1, no sideways scrolling; visiting it does not replace the web app stored for offline use | all pass | 2 tests × 4 sizes passed | PASS |
| Android model | JVM unit tests, including new LuxCsvTest (5 tests: header, rows, file name, metadata, numbers) | all pass | all passed | PASS |
| Android | Instrumented tests: AppFlowTest t01 to t14 (every earlier feature), new t15 (Lux Meter: readings, statistics, graph, recordings, share and delete, links to Estimate and the reading form) and t16 (settings, factor, interval, source); CoreGoldenTest with the lux cases | all pass | 18 of 18 on each of the 3 emulators | PASS (emulator) |
| Android | Release APK installs over the published v0.5.2 APK without uninstalling, launches, keeps data | versionName 0.6.0, same first install time | as expected on all 3; cold launch 2.1 s | PASS (emulator) |
| Signing | Release APK certificate | same key as every release since v0.2.0 | `497ce280…8a3e` on all 3 | PASS |
| Test APK | Direct link on `apk-drop` serves the APK built and tested by CI | HTTP 200, SHA-256 matches, versionName 0.6.0 | 200; 20.7 MB; SHA-256 `ada72489…d030` matches the published checksum (build of `be1b311`) | PASS |
| Deployment | v0.5.2 site untouched until his yes | no deploy from the `v0.6.0` branch | no deploy ran until the merge into `main` on 2027-01-01 | PASS |
| Hardware, step 1 | Javed's phone: test APK installed over his current version, Lux Meter, Start, cover the top of the phone | a live lux number that changes | his words on 2027-01-01: "Yes, it changes" | PASS (his phone) |
| Hardware, step 2 | Javed's phone: Stop, then Use average in Estimate | Calibration > Estimate opens with the session average filled in and a line naming the Lux Meter | his screenshot on 2027-01-01: header v0.6.0, Calibration > Estimate, illuminance 417.2 lux, green line "From Lux Meter: average of 2 min 15 s" | PASS (his phone) |
| Hardware, other | The camera estimate, the Chrome flag on a real phone, the web app on a real device | | | NOT TESTED |
| Live site | The same 196 browser tests run against https://jalam1001.github.io/virtual-light-panel/ after the deploy of `8f090f6`, front page included | all pass, version v0.6.0 | 196 passed | PASS |

The test APK on `apk-drop` is rebuilt on every push to this branch. Its `commit.txt` and `.sha256` say which build it is.

### Runs

| Workflow | Commit | Result |
|---|---|---|
| CI and Pages | `b75b657` | success, 196 browser tests passed |
| Android | `b75b657` (run 52870903740) | success: build, 3 emulators, test APK |
| CI and Pages | `be1b311` (styles and this report) | success, 196 browser tests passed |
| Android | `be1b311` (run 52872982159) | success: build, 18 of 18 on all 3 emulators, upgrade over v0.5.2 PASS, same key, test APK |

## Open defects

None found by the tests. Two things are known limits rather than defects: Chrome rounds the browser light sensor to 50 lx steps, and the camera reading is an estimate until it is calibrated against a real reading. Both are shown in the app.

## What needs Javed

1. Install the test APK on a phone, open Lux Meter, Start, and see a live lux value from the phone's own sensor.
2. Done 2027-01-01: after his pass and his yes, `v0.6.0` was merged into `main` and the site deployed. Left: he publishes release v0.6.0 from the short publish link. Until then the front page's APK button serves the latest release, v0.5.2.

## Release check (after publishing)

Javed published release v0.6.0 on 2027-01-01 at 14:40 UTC; the tag points at `9ca73c4`, the head of `main`. The release workflow ("Release assets v0.6.0") finished successfully and attached the files.

| Check | Expected | Actual | Result |
|---|---|---|---|
| Files on the release | the same 9 files as v0.5.2 | APK-SIGNATURE.txt, SHA256SUMS.txt, VERIFICATION-0.6.0.md, virtual-light-panel-0.6.0.apk, virtual-light-panel.apk, virtual-light-panel-web-0.6.0.zip, vlp_core-0.6.0.wasm, light-biology-dataset-0.6.0.json, light-biology-science-0.6.0.zip | PASS |
| Checksums | every file matches SHA256SUMS.txt | 8 of 8 OK | PASS |
| Signing key | certificate SHA-256 `497ce280…8a3e`, as since v0.2.0 | `497ce280…8a3e` | PASS |
| Latest release | releases/latest = v0.6.0, so the front page's Download APK button serves v0.6.0 | latest = v0.6.0; the button's link downloads a file identical to virtual-light-panel-0.6.0.apk | PASS |
| Web zip | version 0.6.0, Lux Meter and front page included | version.json 0.6.0; js/luxmeter.js and home/index.html present | PASS |
| Dataset and report files | equal to the files on `main` | equal | PASS |

The release APK was built by the release workflow from the tag, so its checksum differs from the test APK on `apk-drop`; it is signed with the same key and installs over it.
