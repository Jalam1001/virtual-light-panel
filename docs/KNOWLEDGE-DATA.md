# Preparing and importing knowledge datasets (v0.4.0, updated for v0.5.0, v0.5.1 and v0.5.2)

The Knowledge Base and the protocol explorer read **datasets**: JSON files in
the `vlp-knowledge/1` format. Since v0.5.0 the apps bundle one scientific
dataset, `light-biology` (`data/knowledge/datasets/light-biology.json`,
described in [docs/science/](science/README.md)). Further datasets can be
imported into the app, or added to `data/knowledge/datasets/` for a release.
This guide is for whoever prepares those files.

The software does not create scientific content. Every publication,
researcher, measurement, result and recommendation in a dataset must come from
the cited sources. The only records shipped with the code are the SYNTHETIC
test fixtures in `tests/fixtures/knowledge/`, which are labelled as invented
everywhere. The bundled `light-biology` dataset is built from the extraction
files in `research/light-biology/extraction/` by
`scripts/build-light-biology.py`; edit those files and rebuild rather than
editing the dataset by hand (a test checks that the committed file matches
the build).

Field reference (generated from the specification): [KNOWLEDGE-FIELDS.md](KNOWLEDGE-FIELDS.md).
Specification (source of truth): [data/schemas/knowledge/spec.json](../data/schemas/knowledge/spec.json).
JSON Schemas (for editors and external tools): `data/schemas/knowledge/*.schema.json`.
Templates: `data/templates/*.template.json` (also under Knowledge Base > Data in both apps).

## 1. The file

```json
{
  "schema": "vlp-knowledge/1",
  "dataset": {
    "id": "light-circadian-review",
    "title": "Circadian light: reviewed records",
    "version": "1.0.0",
    "kind": "full",
    "synthetic": false,
    "created_at": "2027-01-15",
    "license": "CC BY 4.0",
    "provenance": { "prepared_by": "...", "source": "...", "method": "...", "note": null }
  },
  "publications": [], "researchers": [], "targets": [], "mechanisms": [],
  "objectives": [], "conditions": [], "effects": [], "protocols": [],
  "recommendations": [], "contraindications": [], "hardware": []
}
```

- `dataset.id`: lower case letters, digits and hyphens. It names the dataset
  for ever; a later version keeps the same id.
- `dataset.version`: MAJOR.MINOR.PATCH. A file with the same id is accepted
  only with a higher version, or the same version and identical content.
- Record lists can be left out when empty.

## 2. Records and identifiers

Eleven record types, each with an id prefix:

| Type | Prefix | Holds |
|---|---|---|
| publications | `PUB-` | A paper, review, guideline or standard |
| researchers | `RES-` | A researcher and their publications |
| targets | `TGT-` | A photoreceptor, cell type, tissue or organ, by biological system |
| mechanisms | `MEC-` | A biological mechanism |
| objectives | `OBJ-` | A health objective (prevention, optimization and therapeutic are built in) |
| conditions | `CON-` | A condition or health state |
| effects | `EFF-` | A biological effect: light, target, mechanism, direction, evidence |
| protocols | `PRO-` | Published exposure conditions, exactly as reported |
| recommendations | `REC-` | Practical guidance, kept apart from protocols |
| contraindications | `CI-` | A contraindication or precaution |
| hardware | `HW-` | Lighting hardware; a display can point to its calibration profile |

Ids are `PREFIX-` followed by capitals, digits and hyphens, for example
`PUB-BROWN2022` or `PRO-0042`. Ids must be unique across every installed
dataset, so a prefix per dataset (`PRO-CIRC-0001`) avoids clashes. Keep ids
stable: deep links (`#kb/PUB-BROWN2022`) and monograph cross references use
them.

Records refer to each other by id (`"publications": ["PUB-..."]`). A
reference may point into another installed dataset or to a built-in objective
(`OBJ-PREVENTION`, `OBJ-OPTIMIZATION`, `OBJ-THERAPEUTIC`). Every reference must
resolve, and must point to the right type.

## 3. Quantities: unknown is never zero

Every physical parameter is a quantity object:

```json
"irradiance": { "status": "reported", "value": 0.04, "unit": "mW/cm2",
                "provenance": { "publication": "PUB-0001", "location": "Table 2" } }
"irradiance": { "status": "reported", "value": [10, 20], "unit": "mW/cm2", "provenance": { ... } }
"irradiance": { "status": "derived", "value": 0.03, "unit": "mW/cm2",
                "provenance": { "publication": "PUB-0001", "note": "energy density / duration" } }
"irradiance": { "status": "unavailable", "value": null }
```

- `reported`: as the source states it, a single value or a `[low, high]` range.
  Provenance needs the publication, or a location or note.
- `derived`: worked out from reported values; the provenance note says how.
- `unavailable`: the source does not report it. `value` must be null. A zero
  for an unknown value is rejected.
- Units are fixed per quantity (see KNOWLEDGE-FIELDS.md). Values are compared
  after conversion, but stored as written.
- `melanopic_edi` (v0.5.0, optional on protocols and recommendations) holds
  melanopic equivalent daylight illuminance (CIE S 026) in lx. It is not
  photopic illuminance: keep the two apart. Feasibility does not compare it
  yet, because no device profile holds a measured melanopic EDI.
- Text quantities (time of day, frequency, period, population) take a string
  value with the same status rules.
- A spectral power distribution (`spd`) is `reported` with `value` as
  `[[nm, value], ...]` pairs and a unit, or with a `description` only.

### v0.5.1: why a value is missing, where it was measured, and more

Every key below is optional, so v0.5.0 datasets stay valid unchanged.

```json
"illuminance": { "status": "unavailable", "value": null, "unit": "lx",
                 "reason": "source_inaccessible", "reason_note": "Table 2 behind a paywall",
                 "provenance": { "publication": "PUB-0001", "source_url": "https://..." } }
"spectral_irradiance": { "status": "reported", "value": 30, "unit": "uW/cm2/nm",
                 "original": "30 µW/cm²/nm", "measurement_location": "infant skin surface",
                 "provenance": { "publication": "PUB-0002", "location": "Table 3", "source_url": "https://..." } }
"energy_density": { "status": "reported", "value": 6, "unit": "J/cm2", "reason": "conflicting",
                 "reason_note": "Table 2: 6 J/cm2; 50 mW/cm2 for 60 s gives 3 J/cm2",
                 "uncertainty": { "kind": "range", "value": [3, 6], "note": "as printed" },
                 "provenance": { "publication": "PUB-0003", "location": "Table 2", "derivation": null } }
```

- `reason`: `not_reported` (the source was read and does not give it),
  `source_inaccessible` (the part that would give it could not be read),
  `not_applicable` (it does not apply to this kind of study, such as a single
  wavelength for broadband white light) and `conflicting` (sources or
  sections disagree, or the numbers do not add up). The first three go only
  with status `unavailable`; `conflicting` goes with any status, and a
  reported value stays visible with the conflict noted. Never use zero.
- `original` keeps the notation as printed; `measurement_location` says where
  it was measured; `uncertainty` is `{ kind: sd | sem | ci95 | range |
  tolerance | other, value, note }`.
- Provenance can also carry `source_url` (a stable address of the source),
  `derivation` (the formula and its inputs) and `checked_at`.
- New quantities: `spectral_irradiance` (uW/cm2/nm, mW/cm2/nm, W/m2/nm), kept
  apart from broadband `irradiance`; `optical_power` (mW, W) and
  `total_energy` (J, mJ, kJ). Text quantities `source_dimensions`,
  `measurement_location`, `pulsing`, `weighted_dose` (for example a UV dose
  in standard erythema doses) and `thermal_condition` (for example a sauna
  temperature, which is not an infrared dose).
- Conversions the apps never make: lux to irradiance without a spectrum,
  spectral irradiance to irradiance without the band, optical power to
  irradiance without the illuminated area.

### v0.5.1: channels, arms and split records

```json
"channels": [
  { "label": "blue", "wavelength": { "status": "reported", "value": 415, "unit": "nm", "provenance": { ... } } },
  { "label": "red",  "wavelength": { "status": "reported", "value": 660, "unit": "nm", "provenance": { ... } } } ],
"arms": [
  { "label": "Light alone", "role": "intervention", "n": 32, "description": "10,000 lux, 30 min" },
  { "label": "Placebo", "role": "placebo", "n": 30, "protocol": "PRO-0043" } ],
"split_from": "PRO-0042"
```

- `channels` are discrete spectral channels. A source with two peaks is two
  channels, never a `[415, 660]` wavelength range (a pair in `wavelength` is
  always a continuous band). Feasibility judges every channel: a device that
  lacks one channel cannot reproduce the protocol.
- `arms` lists the arms of a study with their role (`intervention`,
  `control`, `placebo`, `comparator`), size and, when an arm has a record of
  its own, its protocol id. `split_from` links a record split out of an older
  one; the older id stays valid.
- `parameter_profile` says what kind of study it is, and with it which
  parameters a complete record needs (next section). `exposure_basis` says
  what the record is: `experimental_condition`, `trial_arm`,
  `clinical_guideline_protocol`, `evidence_synthesis`,
  `observational_association` or `exposure_limit`.

### v0.5.1: completeness by kind of study

Scientific completeness is separate from device reproducibility, evidence
quality and safety. A requirement is met by any one of its fields that is
reported, derived or not applicable.

| Profile | Requirements |
|---|---|
| `broadband_circadian` | spectrum or spectral metric (spd or melanopic EDI); light at the eye (illuminance or melanopic EDI); timing (time of day); duration; frequency or study period. A single wavelength can be not applicable |
| `narrowband_visible` | peak wavelength or channels; a measured amount (irradiance, illuminance, energy density or spectral irradiance); geometry (distance, area or measurement location); duration; timing (time of day or frequency) |
| `tissue_pbm` | wavelength or channels; irradiance or fluence; duration; area, distance or source dimensions; anatomical site; frequency or period |
| `uv` | waveband (wavelength, spd or channels); the stated exposure quantity (energy density, irradiance, weighted dose or spectral irradiance); duration or weighted dose; site; frequency or period |
| `thermal_ir` | thermal condition; duration; frequency or period |
| `observational_or_review` | none: a study-level summary, shown as such and never as one reproducible protocol |

A record without a profile keeps the v0.5.0 rule (a wavelength or region, an
amount and a duration). Protocols shown as "Unverified or incomplete" are
unreviewed, superseded, or incomplete for their profile; reviews and
observational studies are "Study-level summary (not a protocol)".
Clinical and high-risk (eye-targeted or ultraviolet) records stay read-only
however complete they are.

### v0.5.1: study-specific hardware assessment

A recommendation (an application) can carry `hardware_assessment`:

```json
"hardware_assessment": [
  { "hardware": "HW-0001", "class": "used_in_study", "protocols": ["PRO-0042"], "reason": "the LED array used in the trial" },
  { "hardware": "HW-0002", "class": "candidate_unverified", "protocols": ["PRO-0042"], "reason": "red primary plausible, output unmeasured" },
  { "hardware": "HW-0003", "class": "partial_or_incompatible", "protocols": ["PRO-0042"], "reason": "850 nm only; the study used 670 nm" },
  { "hardware": "HW-0004", "class": "clinical_only", "protocols": ["PRO-0050"], "reason": "ultraviolet phototherapy" } ]
```

Classes: `used_in_study`, `candidate_unverified`, `physically_compatible`,
`partial_or_incompatible`, `clinical_only`. `physically_compatible` needs a
`measurement` (an error otherwise), and even then a display is shown as
physically compatible only when its validated calibration meets every linked
protocol; otherwise it is shown as a candidate with the measurement pending.
Compatibility is optical only: it is not efficacy, safety or clinical
equivalence.

### v0.5.1: study details on effects

Effects can carry `population`, `sample_size`, `control`, `endpoint`,
`result` (numbers as stated), `result_uncertainty` (CI, SD or p as stated),
`result_type` (`positive`, `null`, `adverse`, `mixed`, `not_applicable`),
`limitations`, `adverse_findings` and `attributed_certainty` (a review's own
certainty rating, attributed to it; the record's own `certainty` stays
`not_assessed` unless a review establishes it).

### v0.5.2: spectral interactions, exposure sources and how settled a mechanism is

An effect can point at another effect, as a relationship of its own:
`complementary_with` (one exposure supports or limits the damage of the
other), `antagonistic_to` (opposite directions) and `additive_with` (together
larger than either alone). Each entry needs `effect`, at least one
`publications` entry, an `evidence` class and a `context` (the model, species
and conditions the relationship was seen in), and may carry a `finding`. An
interaction is never a human outcome: it carries the evidence class of the
work it rests on.

Every effect and protocol should say what each kind of source can deliver, in
`exposure_sources`: one entry per `exposure_source` (`electronic_display`,
`dedicated_red_device`, `dedicated_nir_device`, `natural_daylight`,
`specialized_equipment`) with an `applicability` (`used_in_study`,
`emits_the_band`, `partial`, `cannot_emit_the_band`, `not_assessed`), a
`reason` and, for a display, the `calibration` state. `emits_the_band` is
about the spectrum only: it never says the dose, the safety or the effect is
reproduced. Infrared and ultraviolet records say that a screen cannot emit the
band, so that no such study can be read as a screen protocol.

A mechanism can carry `status` (`established`, `proposed`, `contested`,
`hypothesis`), `alternatives` (other mechanism records that explain the same
observations), `contested_by` (publications that question it) and an
`evidence_note` that says who disagrees and about what. A proposed mechanism
is never presented as settled science.

## 4. Classification

- `evidence` (seven classes) says what kind of study the claim rests on:
  established clinical application or authoritative guideline; systematic
  review or meta-analysis of human studies; controlled human study;
  preliminary or observational human study; animal; cellular or laboratory;
  hypothesis or theoretical. It is not a claim that anything works.
- `study_design` and `certainty` (GRADE-style: high, moderate, low, very low,
  not assessed) are separate fields.
- `verification.status`: `unreviewed`, `source_verified` (checked against the
  source), `scientifically_reviewed`, `approved_for_guidance`,
  `superseded_or_withdrawn`, with `reviewed_by`, `reviewed_at` and `note`.

How the apps show them:

| Shown as | Rule |
|---|---|
| Unverified or incomplete | protocol that is `unreviewed` or `superseded_or_withdrawn`, or that lacks a reported wavelength (or region), an amount (irradiance, illuminance or energy density) or a duration |
| Established clinical protocol | otherwise, `protocol_type: clinical`, evidence `established_clinical_or_guideline` and verification `scientifically_reviewed` or `approved_for_guidance` |
| Published experimental conditions | every other protocol |
| Reviewed practical recommendation | recommendation with `status: approved` and verification `approved_for_guidance` (both required; an approved status without that review is rejected) |
| Not approved as guidance | every other recommendation |

Protocols never become recommendations: a protocol with a `recommended`
field is rejected, and a recommendation is a separate record that cites the
protocols and effects it rests on. Eye-targeted protocols (`ocular: true`) and
ultraviolet protocols are marked high risk and are never run from the app.

## 5. SYNTHETIC test data

A dataset with `"synthetic": true` is test data. Every record in it must have
`"synthetic": true`, an id with `-SYN-` after the prefix (`PRO-SYN-RED`), a
title starting `SYNTHETIC`, no DOI or PubMed id, and addresses only under
`https://example.org/synthetic/`. Genuine records cannot carry these labels
and cannot refer to synthetic records. Synthetic data counts as no evidence
anywhere in the apps.

## 6. Updates

To change an installed dataset, either import a complete new version (same
id, higher version), or an update file:

```json
{ "schema": "vlp-knowledge/1",
  "dataset": { "id": "light-circadian-review", "version": "1.1.0", "kind": "patch",
               "base_version": "1.0.0", "created_at": "...", "synthetic": false, "provenance": { ... } },
  "delete": ["PRO-0007"],
  "protocols": [ { "id": "PRO-0042", ... } ] }
```

Records in an update replace records with the same id or are added; ids in
`delete` are removed. The installed version must equal `base_version`. The
result is validated as a whole (references included) before it replaces the
installed dataset, and the version history is kept in `dataset.history`.

## 7. Checking and importing

In either app: Knowledge Base > Data > Import a dataset. The file is checked
and a report lists errors (nothing imported) and warnings (imported):

- schema and field types, required fields, allowed values, units and ranges
- unknown values written as zero, missing provenance
- duplicate ids (in the file and across installed datasets), duplicate DOIs
  and PubMed ids (errors), same title and year (warning)
- references to missing records or the wrong type, and genuine records
  referring to synthetic ones
- version order, update base and deletions

Nothing is stored until you confirm the import. Removing a dataset is
refused while another dataset refers to its records.

Datasets are stored on the device (browser storage on the web, app storage on
Android). Export backup writes every imported dataset to one
`vlp-knowledge-backup/1` file; Restore validates each dataset in it before
replacing the current ones. The same files work in both apps.

To bundle a dataset with a release, put it in `data/knowledge/datasets/` and
add its file name to `data/knowledge/library.json`, and add it to the offline
file list in `web/sw.js`. The tests then validate it on every build. A
bundled dataset cannot be removed or replaced in the app, and the app refuses
an imported file with a bundled dataset's id, so corrections to a bundled
dataset come with a release (edit the source files, rebuild, raise its
version).

### Checking a file on a computer

```sh
node -e "import('./web/js/knowledge.js').then(async K=>{const fs=await import('node:fs');const spec=K.prepareSpec(JSON.parse(fs.readFileSync('data/schemas/knowledge/spec.json','utf8')));const r=K.validateText(spec,fs.readFileSync(process.argv[1],'utf8'),[]);console.log(r.ok?'valid':'not valid',r.errors,r.warnings)})" my-dataset.json
```

This uses the same validation code as the web app; the Android app's
Kotlin port is checked against it by the tests.

## 8. Feasibility on a display

For a protocol or recommendation, Protocols > Device feasibility compares each
reported parameter with what the selected device profile has been measured to
do (v0.3.0 calibration data):

- Achievable based on validated measurements: every reported core parameter
  (wavelength, irradiance or illuminance or energy density, duration) is met
  by validated measurements.
- Partially achievable, Not achievable with the selected device, or
  Insufficient measurement data otherwise. Regions outside about 400 to 750 nm
  are not achievable on any display.
- Unmeasured or unvalidated devices never give a conclusive result. A longer
  duration never makes up for too little irradiance. A single reported
  wavelength without a bandwidth is compared at ±10 nm (a comparison setting).
- Feasibility is not efficacy.
- v0.5.1: every spectral channel is judged on its own, so a red-only device
  cannot reproduce a blue plus red protocol. A record with reported melanopic
  EDI is never shown as achievable (no device holds a measured melanopic EDI
  yet; photopic illuminance alone does not establish melanopic equivalence).
  Study-level summaries (reviews, observational associations, exposure
  limits) are never reproducible protocols. Clinical and high-risk records
  are marked read-only.

Fill in `consumer_display_feasibility` in a protocol only with what the
source or a reviewer states; the app's own comparison is computed, not stored.

## 9. Human Vitality monograph

- Stable ids give deep links: `https://jalam1001.github.io/virtual-light-panel/#kb/PUB-...`.
- `monograph` on any record: `[{ "module": "...", "section": "...", "anchor": "...", "url": "https://..." }]`
  for cross references to the monograph. The app shows them; it does not
  change the monograph.
- Record > Export summary gives Markdown; References gives BibTeX, RIS or
  CSL-JSON for citation managers.
- Embedding: `?embed=knowledge` or `?embed=protocols` shows that section
  without the app header, for an iframe; `#kb/ID` opens a record.
