# Scientific data (Components A and B)

Knowledge and protocol data live here, apart from application code, so the web app and the Android app read the same files.

```
data/
  schemas/common.schema.json           shared definitions: evidence classes, spectral bands, known/unknown quantity, reference
  schemas/knowledge-entry.schema.json  one knowledge entry (Component A)
  schemas/protocol.schema.json         one published exposure protocol (Component B)
  knowledge/index.json                 list of knowledge entry files (empty so far)
  protocols/index.json                 list of protocol files (empty so far)
```

Rules the schemas enforce or record:

- Unknown parameters stay explicitly unknown: `{"status": "unknown", "value": null}`.
- Evidence uses five classes: `established_clinical`, `controlled_human`, `preliminary_human`, `animal_or_cellular`, `hypothesis`.
- A protocol record is not a recommendation. `recommended` is false unless a separate, approved review sets it.
- Ocular protocols are flagged `ocular: true` and are never offered as a self-treatment mode.
- Spectral bands are organizational categories (Supplemental PRD No. 1, section 3), not biological boundaries.

The datasets themselves will be supplied after literature extraction and evidence verification. v0.2.0 still ships the schemas and empty indexes only. The web build copies `data/` into the web app and the Android build packages it as assets, so both apps load identical files. `schemas/record.schema.json` describes the session and measurement records the Android app exports.
