# Verification report: Virtual Light Panel v0.1.0

Date: 2026-12-22. Code verified: main at commit 6991aab and the run before it (6991aab), whose live deploy was tested. Evidence: the `ci-evidence` branch (logs, Playwright JSON results, 56 screenshots from the local server and 44 from the live site, WASM checksums).

## Environment

| Item | Value |
|---|---|
| Build and test machine | GitHub Actions, ubuntu-24.04 runner |
| Rust | stable toolchain, target wasm32-unknown-unknown |
| Node | 22 |
| Browser | Playwright 1.66.1, **headless Chromium** (not a real device) |
| Emulated screens | tablet landscape 1280×800 (touch), tablet portrait 800×1280 (touch), Pixel 7 phone emulation, desktop 1600×1000 |
| Live site | https://jalam1001.github.io/virtual-light-panel/ (GitHub Pages) |
| Extra live check | one manual pass in a cloud Chromium window (desktop size): load, daylight session start, fade-in, HUD auto-hide, Esc stop, history entry |
| Real hardware | **none**. The Samsung Galaxy Tab A9+ has not been tested yet. |

## Summary

| Suite | Result |
|---|---|
| Rust core unit tests | 39 / 39 PASS |
| WASM interface and data-layout tests (Node) | 14 / 14 PASS |
| Browser tests, local server (11 tests × 4 screen sizes) | 44 / 44 PASS |
| Browser tests, live GitHub Pages site (same 44) | 44 / 44 PASS |
| WASM on live site matches the CI build | PASS (SHA-256 51c2901e…19010 both) |
| Samsung Galaxy Tab A9+ in Chrome | NOT TESTED (owner acceptance) |

## PRD section 15 acceptance criteria

| Criterion | Expected | Actual | Result |
|---|---|---|---|
| Website deployed and accessible | Site loads from GitHub Pages | Loads; v0.1.0 shown; 44 live tests pass; manual cloud-browser pass | PASS |
| WASM core compiled and operational | Core loads, version reported | Core v0.1.0 loads in every run; app colours equal core output exactly | PASS |
| All six modes functional | Each mode lights the screen | Each mode's full-screen colour equals the core's computed colour, 4 sizes | PASS (headless) |
| Full screen on Android and desktop browsers | Fullscreen element is the light surface | `document.fullscreenElement` is the light surface in headless Chromium incl. Pixel 7 emulation | PASS (headless) / NOT TESTED on a real Android browser |
| RGB and intensity controls | Preview matches core; locked channels stay 0; warmer CCT has less blue | All checked | PASS |
| Timer start, pause, resume, terminate | 1 min session: 0:50 left after 10 s, frozen while paused, completes at 60 s of running time | Exactly as expected (fake clock) | PASS |
| Sunrise transitions smooth | Starts black, brightness never falls, warm early, ends at final colour | Checked over a 10 min rise; core test bounds each frame step at 3 levels or less at 60 fps | PASS |
| Immediate termination | Double-tap, Esc, STOP end at once, no fade | Double-tap and Esc tested in CI; STOP button in the timer test; Esc in manual live pass | PASS |
| Presets persist | Saved preset survives reload and loads back | Checked | PASS |
| Offline operation | Loads and runs with the network off after a first visit | Service worker controls the page; offline reload loads, session runs | PASS (headless) / NOT TESTED on the tablet |
| No fabricated data | No measured values; all optical values Unavailable | 4 device files, every optical value `unavailable` with `null`; build fails on any value without provenance | PASS |
| Documentation and versioned release | Docs present; tagged release | Docs present; release waits on the owner's publish | Docs PASS / Release NOT DONE |

## Safety checks (PRD section 11)

| Check | Result |
|---|---|
| No flashing or strobe modes | PASS (none exist) |
| Conservative start: 30 % software intensity, 3 s fade-in | PASS (core and browser tests) |
| Intensity limit (default 70 %) caps sliders, sunrise and in-session + | PASS (browser test at 40 %) |
| Bad input never lights the screen (NaN, unknown mode) | PASS (core and WASM tests) |
| Experimental notice on L.05 and L.06; red mode states it is not an eye treatment | PASS |
| Leaving full screen stops the session; hiding the app pauses it | Implemented; NOT TESTED automatically |

## Supplemental PRD No. 1

Six-section navigation (Knowledge Base, Protocols, Light Panel, Calibration, Experiments, Settings): PASS. Knowledge and protocol JSON schemas in `data/schemas`, empty indexes loaded by the app ("Loaded 0 …"): PASS. Evidence and band codes in the core match the schemas: PASS. No scientific records or protocols added: PASS.

## Known limitations and open defects

1. The web app cannot read or set the device's hardware brightness (browser limitation). Planned for the Android app, v0.2.0.
2. All optical readouts are nominal sRGB values, not measurements.
3. Screen Wake Lock depends on the browser; not verified on the tablet.
4. Headless Chromium only: no Samsung Internet, Firefox or Safari runs.
5. No open functional defects. Two found and fixed during testing: the light surface stayed black until full screen resolved (fixed in bcb6d06), and the page scrollbar showed behind the light (fixed in 6991aab).
