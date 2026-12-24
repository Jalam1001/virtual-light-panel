# Knowledge data fields (vlp-knowledge/1)

Generated from `data/schemas/knowledge/spec.json` by `scripts/make-kb-schemas.mjs`. Do not edit by hand. How to prepare and import a dataset: [KNOWLEDGE-DATA.md](KNOWLEDGE-DATA.md).

## Fields every record has

| Field | Required | Kind |
|---|---|---|
| `id` | yes | PREFIX-XXXX |
| `synthetic` |  | bool |
| `verification` | yes | verification |
| `provenance` |  | provenance |
| `monograph` |  | monograph |
| `notes` |  | text |
| `tags` |  | strings |

## Publication (`publications`, ids `PUB-`)

A scientific publication (PRD 4.2). Study design, evidence classification and certainty are separate fields.

| Field | Required | Kind |
|---|---|---|
| `title` | yes | string |
| `authors` | yes | strings |
| `year` |  | int |
| `journal` |  | string |
| `doi` |  | doi |
| `pmid` |  | pmid |
| `url` |  | url |
| `study_design` | yes | one of: clinical_guideline, systematic_review, meta_analysis, randomized_controlled_trial, non_randomized_controlled_trial, crossover_trial, cohort, case_control, cross_sectional, case_series, case_report, laboratory_human, animal_in_vivo, in_vitro, computational_or_theoretical, narrative_review, standard_or_technical_report, other |
| `population` |  | string |
| `sample_size` |  | quantity (count) |
| `findings` |  | strings |
| `limitations` |  | strings |
| `evidence` | yes | one of: established_clinical_or_guideline, systematic_review_human, controlled_human, preliminary_or_observational_human, animal, cellular_or_laboratory, hypothesis_or_theoretical |
| `certainty` |  | one of: high, moderate, low, very_low, not_assessed (default not_assessed) |
| `researchers` |  | ids of RES- |
| `regions` |  | list of: UVC, UVB, UVA, violet_blue, green, yellow_amber, red, NIR_IRA, longwave_IR |

## Researcher (`researchers`, ids `RES-`)

A researcher (PRD 4.1).

| Field | Required | Kind |
|---|---|---|
| `name` | yes | string |
| `affiliation` |  | string |
| `specialization` |  | strings |
| `profile_url` |  | url |
| `publications` |  | ids of PUB- |
| `mechanisms` |  | ids of MEC- |
| `regions` |  | list of: UVC, UVB, UVA, violet_blue, green, yellow_amber, red, NIR_IRA, longwave_IR |

## Biological target (`targets`, ids `TGT-`)

A biological target, such as a photoreceptor or tissue, grouped by biological system.

| Field | Required | Kind |
|---|---|---|
| `name` | yes | string |
| `system` | yes | one of: visual, circadian_neuroendocrine, skin, musculoskeletal, nervous, immune, metabolic, cardiovascular, cellular, other |
| `description` |  | text |
| `regions` |  | list of: UVC, UVB, UVA, violet_blue, green, yellow_amber, red, NIR_IRA, longwave_IR |

## Mechanism of interaction (`mechanisms`, ids `MEC-`)

A mechanism by which light interacts with a biological target.

| Field | Required | Kind |
|---|---|---|
| `name` | yes | string |
| `description` |  | text |
| `targets` |  | ids of TGT- |
| `publications` |  | ids of PUB- |
| `status` |  | one of: established, proposed, contested, hypothesis |
| `alternatives` |  | ids of MEC- |
| `contested_by` |  | ids of PUB- |
| `evidence_note` |  | text |

## Health objective (`objectives`, ids `OBJ-`)

A health objective. The three principal objectives are built in; datasets can add narrower ones under them.

| Field | Required | Kind |
|---|---|---|
| `name` | yes | string |
| `kind` | yes | one of: prevention, optimization, therapeutic |
| `parent` |  | id of OBJ- |
| `description` |  | text |

## Health condition (`conditions`, ids `CON-`)

A health condition that effects, protocols or recommendations refer to.

| Field | Required | Kind |
|---|---|---|
| `name` | yes | string |
| `description` |  | text |
| `objectives` |  | ids of OBJ- |

## Biological effect (`effects`, ids `EFF-`)

A documented biological effect of light (PRD 4.3).

| Field | Required | Kind |
|---|---|---|
| `title` | yes | string |
| `regions` | yes | list of: UVC, UVB, UVA, violet_blue, green, yellow_amber, red, NIR_IRA, longwave_IR |
| `wavelength` |  | quantity (nm) |
| `target` | yes | id of TGT- |
| `mechanism` |  | id of MEC- |
| `response` | yes | text |
| `direction` | yes | one of: beneficial, harmful, context_dependent |
| `objectives` |  | ids of OBJ- |
| `conditions` |  | ids of CON- |
| `publications` |  | ids of PUB- |
| `evidence` | yes | one of: established_clinical_or_guideline, systematic_review_human, controlled_human, preliminary_or_observational_human, animal, cellular_or_laboratory, hypothesis_or_theoretical |
| `certainty` |  | one of: high, moderate, low, very_low, not_assessed (default not_assessed) |
| `uncertainties` |  | strings |
| `related_modes` |  | list of: L.01, L.02, L.03, L.04, L.05, L.06 |
| `population` |  | text |
| `sample_size` |  | quantity (count) |
| `control` |  | text |
| `endpoint` |  | text |
| `result` |  | text |
| `result_uncertainty` |  | text |
| `result_type` |  | one of: positive, null, adverse, mixed, not_applicable |
| `limitations` |  | strings |
| `adverse_findings` |  | strings |
| `attributed_certainty` |  | text |
| `complementary_with` |  | list of interaction items (see below) |
| `antagonistic_to` |  | list of interaction items (see below) |
| `additive_with` |  | list of interaction items (see below) |
| `exposure_sources` |  | list of source item items (see below) |

## Exposure protocol (`protocols`, ids `PRO-`)

A published experimental or clinical exposure protocol, as reported (PRD 4.4). It is never a recommendation. Every quantitative parameter is present, with its unit and provenance, or explicitly unavailable.

| Field | Required | Kind |
|---|---|---|
| `title` | yes | string |
| `protocol_type` | yes | one of: experimental, clinical |
| `objective` | yes | id of OBJ- |
| `conditions` |  | ids of CON- |
| `target` | yes | id of TGT- |
| `publications` | yes | ids of PUB- |
| `regions` | yes | list of: UVC, UVB, UVA, violet_blue, green, yellow_amber, red, NIR_IRA, longwave_IR |
| `wavelength` | yes | quantity (nm) |
| `bandwidth` | yes | quantity (nm) |
| `spd` | yes | spectrum |
| `irradiance` | yes | quantity (mW/cm2, W/m2, uW/cm2) |
| `illuminance` | yes | quantity (lx) |
| `melanopic_edi` |  | quantity (lx) |
| `luminance` | yes | quantity (cd/m2) |
| `duration` | yes | quantity (s, min, h) |
| `energy_density` | yes | quantity (J/cm2, mJ/cm2, J/m2) |
| `area` | yes | quantity (cm2, mm2, m2) |
| `distance` | yes | quantity (cm, mm, m) |
| `orientation` | yes | text quantity |
| `anatomical_location` | yes | text quantity |
| `time_of_day` | yes | text quantity |
| `frequency` | yes | text quantity |
| `period` | yes | text quantity |
| `population` | yes | text quantity |
| `ocular` | yes | bool |
| `outcomes` |  | strings |
| `adverse_effects` |  | strings |
| `contraindications` |  | ids of CI- |
| `equipment` |  | ids of HW- |
| `equipment_note` |  | text |
| `evidence` | yes | one of: established_clinical_or_guideline, systematic_review_human, controlled_human, preliminary_or_observational_human, animal, cellular_or_laboratory, hypothesis_or_theoretical |
| `certainty` |  | one of: high, moderate, low, very_low, not_assessed (default not_assessed) |
| `consumer_display_feasibility` |  | one of: feasible, uncertain, not_feasible, unknown (default unknown) |
| `related_modes` |  | list of: L.01, L.02, L.03, L.04, L.05, L.06 |
| `parameter_profile` |  | one of: broadband_circadian, narrowband_visible, tissue_pbm, uv, thermal_ir, observational_or_review |
| `exposure_basis` |  | one of: experimental_condition, trial_arm, clinical_guideline_protocol, evidence_synthesis, observational_association, exposure_limit |
| `channels` |  | list of channel items (see below) |
| `spectral_irradiance` |  | quantity (uW/cm2/nm, mW/cm2/nm, W/m2/nm) |
| `optical_power` |  | quantity (mW, W) |
| `total_energy` |  | quantity (J, mJ, kJ) |
| `source_dimensions` |  | text quantity |
| `measurement_location` |  | text quantity |
| `pulsing` |  | text quantity |
| `weighted_dose` |  | text quantity |
| `thermal_condition` |  | text quantity |
| `arms` |  | list of arm items (see below) |
| `split_from` |  | id of PRO- |
| `exposure_sources` |  | list of source item items (see below) |

## Practical recommendation (`recommendations`, ids `REC-`)

A practical recommendation (PRD 4.5), kept apart from published protocols. It is shown as guidance only when its status is approved and its scientific review status is approved for practical guidance.

| Field | Required | Kind |
|---|---|---|
| `title` | yes | string |
| `objective` | yes | id of OBJ- |
| `conditions` |  | ids of CON- |
| `population` | yes | text |
| `supporting_publications` |  | ids of PUB- |
| `supporting_protocols` |  | ids of PRO- |
| `supporting_effects` |  | ids of EFF- |
| `evidence_summary` | yes | text |
| `regions` | yes | list of: UVC, UVB, UVA, violet_blue, green, yellow_amber, red, NIR_IRA, longwave_IR |
| `wavelength` | yes | quantity (nm) |
| `irradiance` | yes | quantity (mW/cm2, W/m2, uW/cm2) |
| `illuminance` | yes | quantity (lx) |
| `melanopic_edi` |  | quantity (lx) |
| `duration` | yes | quantity (s, min, h) |
| `energy_density` | yes | quantity (J/cm2, mJ/cm2, J/m2) |
| `distance` | yes | quantity (cm, mm, m) |
| `time_of_day` | yes | text quantity |
| `frequency` | yes | text quantity |
| `hardware` |  | ids of HW- |
| `precautions` | yes | strings |
| `contraindications` |  | ids of CI- |
| `ocular` | yes | bool |
| `status` | yes | one of: draft, proposed, approved, retired |
| `related_modes` |  | list of: L.01, L.02, L.03, L.04, L.05, L.06 |
| `hardware_assessment` |  | list of hardware item items (see below) |

## Contraindication (`contraindications`, ids `CI-`)

A contraindication or safety precaution.

| Field | Required | Kind |
|---|---|---|
| `title` | yes | string |
| `description` | yes | text |
| `conditions` |  | ids of CON- |
| `regions` |  | list of: UVC, UVB, UVA, violet_blue, green, yellow_amber, red, NIR_IRA, longwave_IR |
| `publications` |  | ids of PUB- |

## Lighting hardware (`hardware`, ids `HW-`)

Lighting hardware a protocol or recommendation uses. A consumer display can point to its device calibration profile.

| Field | Required | Kind |
|---|---|---|
| `name` | yes | string |
| `kind` | yes | one of: consumer_display, led_panel, lamp, laser, ultraviolet_source, infrared_source, daylight, optical_instrument, other |
| `regions` |  | list of: UVC, UVB, UVA, violet_blue, green, yellow_amber, red, NIR_IRA, longwave_IR |
| `description` |  | text |
| `device_profile` |  | device profile id |
| `publications` |  | ids of PUB- |

## channel items

One discrete spectral channel of a source (for example blue 415 nm and red 660 nm as two channels). A wavelength [low, high] pair elsewhere is a continuous band.

| Field | Required | Kind |
|---|---|---|
| `label` | yes | string |
| `wavelength` | yes | quantity (nm) |
| `bandwidth` |  | quantity (nm) |
| `irradiance` |  | quantity (mW/cm2, W/m2, uW/cm2) |
| `spectral_irradiance` |  | quantity (uW/cm2/nm, mW/cm2/nm, W/m2/nm) |
| `energy_density` |  | quantity (J/cm2, mJ/cm2, J/m2) |
| `optical_power` |  | quantity (mW, W) |
| `note` |  | text |

## arm items

One arm of the study (intervention, control, placebo or comparator), with its own light condition.

| Field | Required | Kind |
|---|---|---|
| `label` | yes | string |
| `role` | yes | one of: intervention, control, placebo, comparator |
| `description` |  | text |
| `n` |  | int |
| `protocol` |  | id of PRO- |
| `note` |  | text |

## hardware item items

How one piece of hardware relates to the cited study conditions. physically_compatible needs a measurement; it never means efficacy, safety or clinical equivalence.

| Field | Required | Kind |
|---|---|---|
| `hardware` | yes | id of HW- |
| `class` | yes | one of: used_in_study, candidate_unverified, physically_compatible, partial_or_incompatible, clinical_only |
| `protocols` |  | ids of PRO- |
| `reason` | yes | text |
| `measurement` |  | text |

## interaction items

A relationship between two biological effects (v0.5.2): complementary (one supports or aids recovery from the other), antagonistic (opposite effects) or additive (combined effect larger than either alone). It carries its own sources, evidence class and experimental context and never implies a human outcome.

| Field | Required | Kind |
|---|---|---|
| `effect` | yes | id of EFF- |
| `publications` | yes | ids of PUB- |
| `evidence` | yes | one of: established_clinical_or_guideline, systematic_review_human, controlled_human, preliminary_or_observational_human, animal, cellular_or_laboratory, hypothesis_or_theoretical |
| `context` | yes | text |
| `finding` |  | text |

## source item items

Whether one kind of exposure source can deliver the spectral region of the cited study (v0.5.2). It describes spectral capability only: emits_the_band never means the dose, safety or effect is reproduced.

| Field | Required | Kind |
|---|---|---|
| `source` | yes | one of: electronic_display, dedicated_red_device, dedicated_nir_device, natural_daylight, specialized_equipment |
| `applicability` | yes | one of: used_in_study, emits_the_band, partial, cannot_emit_the_band, not_assessed |
| `reason` | yes | text |
| `calibration` |  | text |

## Optional keys of every quantity (v0.5.1)

| Key | Meaning |
|---|---|
| `reason` | one of: not_reported, source_inaccessible, not_applicable, conflicting. not_reported, source_inaccessible and not_applicable go only with status unavailable; conflicting goes with any status |
| `reason_note` | why, in words |
| `original` | the notation as printed in the source |
| `measurement_location` | where it was measured |
| `uncertainty` | { kind (sd, sem, ci95, range, tolerance, other), value (number or [low, high]), note } |
| `provenance.source_url`, `provenance.derivation`, `provenance.checked_at` | stable source address, formula with inputs, date checked |

## Units

| Quantity | Accepted units | Compared in |
|---|---|---|
| wavelength | nm | nm |
| bandwidth | nm | nm |
| irradiance | mW/cm2, W/m2, uW/cm2 | mW/cm2 |
| illuminance | lx | lx |
| luminance | cd/m2 | cd/m2 |
| duration | s, min, h | s |
| energy density | J/cm2, mJ/cm2, J/m2 | J/cm2 |
| area | cm2, mm2, m2 | cm2 |
| distance | cm, mm, m | cm |
| count | count | count |
| melanopic edi | lx | lx |
| spectral irradiance | uW/cm2/nm, mW/cm2/nm, W/m2/nm | uW/cm2/nm |
| power | mW, W | mW |
| energy | J, mJ, kJ | J |

## Spectral regions

Organisational categories, not biological boundaries.

| Code | Region | Range | Consumer displays emit |
|---|---|---|---|
| `UVC` | UVC | 100–280 nm | no |
| `UVB` | UVB | 280–315 nm | no |
| `UVA` | UVA | 315–400 nm | no |
| `violet_blue` | Violet and blue | 400–495 nm | yes |
| `green` | Green | 495–570 nm | yes |
| `yellow_amber` | Yellow and amber | 570–620 nm | yes |
| `red` | Red | 620–750 nm | yes |
| `NIR_IRA` | Near-infrared (IR-A) | 750–1400 nm | no |
| `longwave_IR` | Longer-wave infrared | 1400–1 mm | no |
