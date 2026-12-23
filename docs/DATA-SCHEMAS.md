# Data schemas (v0.4.0)

All files are JSON (or CSV for flat exports). The web app and the Android app
read and write the same formats; the tests check that both give the same
results for the same file.

| Schema | File | What |
|---|---|---|
| `vlp-measurements/1` | [data/schemas/measurement.schema.json](../data/schemas/measurement.schema.json) | An export of measurements, with the device profiles they refer to |
| `vlp-device-profile/2` | [calibration/schema.json](../calibration/schema.json) | One device's optical profile |
| `vlp-sensor/1` | [data/schemas/sensor-packet.schema.json](../data/schemas/sensor-packet.schema.json) | One AS7341 reading from the optional sensor |
| calculation status | [data/schemas/calc-status.json](../data/schemas/calc-status.json) | Names of the derived calculations and the reasons one may be unavailable |
| `vlp-knowledge/1` | [data/schemas/knowledge/dataset.schema.json](../data/schemas/knowledge/dataset.schema.json) | A knowledge and protocol dataset (v0.4.0): see [KNOWLEDGE-DATA.md](KNOWLEDGE-DATA.md) and [KNOWLEDGE-FIELDS.md](KNOWLEDGE-FIELDS.md) |
| `vlp-knowledge-backup/1` | [data/schemas/knowledge/backup.schema.json](../data/schemas/knowledge/backup.schema.json) | A backup of every imported knowledge dataset |
| `vlp-records/1` | [data/schemas/record.schema.json](../data/schemas/record.schema.json) | v0.2.0 session records (kept unchanged) |

## Measurement

One measurement is one light setting at one geometry, with any number of
readings:

- `id`, `profile_id`, `created_at`, `synthetic` (true only for test fixtures),
  `app` (`platform`, `version`), `entry` (`manual`, `file-import`, `sensor-usb`, `sensor-ble`, `fixture`), `source_file`.
- `stimulus`: `target` (red, green, blue, white, cyan, amber, custom), `rgb`
  (requested pixel values, not wavelengths), `software_intensity` (0–1),
  `hardware_brightness` (0–1 or null when not known),
  `hardware_brightness_source` (`android-window`, `user-entered`, `unknown`),
  `duration_s`, `full_screen`.
- `geometry`: `distance_cm` (from the screen surface), `orientation`, `angle_deg`, `position`.
- `instrument`: `type` (lux-meter, radiometer, luminance-meter,
  spectroradiometer, as7341, android-light-sensor, other), `make`, `model`,
  `serial`, `calibration_status` (traceable, factory, uncalibrated, unknown),
  `calibration_date`, `calibration_reference`. AS7341 and Android light
  sensors are always uncalibrated.
- `environment`: `measured_at`, `room`, `ambient_lux` (display off),
  `temperature_c`, `humidity_pct`.
- `readings[]`: `quantity` (illuminance, irradiance, luminance,
  radiant_power, other), `unit`, `values[]` (repeats), `provenance`,
  `data_level` (raw, calibrated), `uncertainty` (± one reading), `uncertainty_basis`.
- `spectrum`: `kind` (absolute or relative), `unit`, `wavelength_nm[]`,
  `values[]`, `provenance`, `data_level`, `spectrometer_calibrated`.
- `as7341`: `again`, `atime`, `astep`, `counts` (F1–F8, Clear, NIR, each a list
  of raw counts), `dark` (one dark count per channel, or null).
- `notes`.

Data levels: raw readings are stored; processed (means, dark-corrected counts)
and derived values (energy density and so on) are recomputed when shown and
never stored as measurements. Synthetic data is marked `synthetic: true` and
`data_level: synthetic`.

## CSV export

One row per reading (or per spectrum or AS7341 block), long format, with the
measurement's settings repeated on each row. Columns are listed in
`CSV_COLUMNS` in `web/js/model.js` and `Measurements.kt`. Values that start
with `=`, `+` or `@` are prefixed with `'` so spreadsheets don't run them
as formulas. A CSV export imports back into either app.

## Device profile

Every value is an object `{ value, unit, provenance, source }`, where
provenance is `measured`, `manufacturer`, `estimated` or `unavailable`. A value
other than unavailable needs a source; an unavailable value is null.

- `display`: technology, diagonal, active area width and height, resolution, refresh rate.
- `brightness_control`.
- `optical`: maximum luminance, maximum illuminance at a stated distance,
  irradiance at a stated distance, spectral power distribution, peak
  wavelengths, illuminance against distance, melanopic EDI.
- `calibration`: `status` (`pending`, `collected`, `validated`),
  `validated_by`, `validated_at`, `method`, `note`.

The status shown in the app is computed: pending without genuine
measurements, "measured, not validated" with them, and validated only when the
profile records who validated it, when and how. The four bundled device files
(`calibration/devices/`) have every optical value unavailable and calibration
pending; no values were invented.

## Calculation status codes

Shared by the Rust core (`core/src/calc.rs`) and both apps:

| Code | Meaning |
|---|---|
| 0 | Available |
| 1 | Needs a measured irradiance |
| 2 | Instrument not calibrated |
| 3 | Needs a duration |
| 4 | Needs a spectrum |
| 5 | Spectrum not from a calibrated spectrometer |
| 6 | Spectrum not absolute |
| 7 | Band outside the spectrum's range |
| 8 | Spectrum range or sampling not sufficient |
| 9 | CIE tables not available |
| 10 | Needs a calibrated illuminance |
| 11 | Needs repeated readings |
| 12 | Conditions differ |
| 13 | Needs measured values |
| 14 | Unknown |
