# Changelog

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
