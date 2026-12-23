# Calibration database

One JSON file per device in `devices/`, following `schema.json`
(`vlp-device-profile/2`). The schema is described in
[docs/DATA-SCHEMAS.md](../docs/DATA-SCHEMAS.md).

Every value is an object with a `provenance` that is one of:

- `measured`: experimentally measured. Needs a `source` (instrument and method). The measurements themselves are kept as measurement records.
- `manufacturer`: manufacturer-specified. Needs a `source` (document or page and the date read).
- `estimated`: theoretically estimated. Needs a `source` describing the model used.
- `unavailable`: not known. `value` must be `null`.

No value may be entered without its provenance, and no value may be invented.
In v0.3.0 every optical value of the bundled devices (Galaxy Tab A9+ SM-X210,
Galaxy S26, OnePlus 8 Pro and the generic monitor) is still `unavailable` and
calibration is `pending`: no instrument has been used yet. Profiles are edited
and measurements recorded in the app (Calibration, Device profiles and
Measure); `scripts/build-devices.mjs` rejects device files that contain
synthetic data.
