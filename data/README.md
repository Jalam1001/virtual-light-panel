# Scientific data (Components A and B)

Knowledge and protocol data live here, apart from application code, so the web app and the Android app read the same files.

```
data/
  schemas/knowledge/spec.json            source of truth: record types, fields, units, enums, regions, synthetic rules
  schemas/knowledge/messages.json        texts for validation codes (both apps)
  schemas/knowledge/*.schema.json        JSON Schemas generated from spec.json (dataset, backup, common, one per type)
  templates/*.template.json              blank templates: full dataset, update (patch), one per record type
  knowledge/library.json                 bundled datasets (light-biology.json since v0.5.0)
  knowledge/datasets/                    bundled dataset files
  reference/cie/                         CIE S 026 and V(λ) tables (CC BY-SA 4.0) with checksums
  schemas/measurement.schema.json        measurement export (v0.3.0); calc-status.json, sensor-packet, record: see docs/DATA-SCHEMAS.md
```

Generated files (`schemas/knowledge/*.schema.json`, `templates/`, `docs/KNOWLEDGE-FIELDS.md`) come from `scripts/make-kb-schemas.mjs`; run it after changing `spec.json`. A test fails if they are out of date.

Rules the format enforces:

- An unknown parameter is `{"status": "unavailable", "value": null}`, never zero; a reported value carries its unit and provenance.
- Evidence uses seven classes, separate from study design, certainty and verification status.
- A protocol record is not a recommendation; recommendations are separate records, and only those approved for guidance after scientific review show as reviewed.
- Eye-targeted and ultraviolet protocols are marked high risk and are never run from the app.
- SYNTHETIC test data is labelled in every record and cannot be referred to by genuine records.
- Spectral regions are organisational categories, not biological boundaries.

How to prepare and import a dataset: [docs/KNOWLEDGE-DATA.md](../docs/KNOWLEDGE-DATA.md). The bundled dataset `light-biology` (v0.5.0) is built from `research/light-biology/extraction/` by `scripts/build-light-biology.py`; its reports are in [docs/science/](../docs/science/README.md). It is source verified, not yet scientifically reviewed.
