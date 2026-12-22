# Calibration database

One JSON file per device in `devices/`, following `schema.json`.

Every optical quantity is an object with a `provenance` that is one of:

- `measured`: experimentally measured. Needs `source` (instrument and method), `date`, `conditions` and, where known, `uncertainty`.
- `manufacturer`: manufacturer-specified. Needs `source` (document or page and date read).
- `estimated`: theoretically estimated. Needs `source` describing the model used.
- `unavailable`: not known. `value` must be `null`.

No value may be entered without its provenance, and no value may be invented. In v0.2.0 every optical value is still `unavailable`; the files only fix the structure and list the test devices. The Android app (v0.2.0) adds a measurement mode and records where external instrument readings are typed in, but those records are not calibration values and are not written here. Calibration entry and the database UI arrive in v0.3.0.
