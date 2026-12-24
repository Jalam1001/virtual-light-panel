# Light and human biology: scientific dataset

The dataset bundled with both apps: `data/knowledge/datasets/light-biology.json` (format `vlp-knowledge/1`, dataset id `light-biology`, version 1.2.0; 1.0.0 in v0.5.0, audited for 1.1.0 in v0.5.1, expanded for 1.2.0 in v0.5.2).

- [Coverage report](COVERAGE.md): records by type, spectral region and health objective; researchers; every publication with its link.
- [Evidence classification and validation report](EVIDENCE.md): evidence classes, study designs, kinds of source, verification statuses, how the apps show records, validation rules.
- [Missing measurements and unresolved questions](MISSING-DATA.md): parameter completeness, protocols missing core values, what could not be verified and why, open questions.
- [Real applications by hardware](APPLICATIONS.md): twelve applications (bright light, dawn simulation, green light for pain, red light on the body, skin, clinical photobiomodulation, transcranial light, disinfection, vitamin D, medical phototherapy, far infrared, outdoor time for myopia), each with its evidence, published parameters, hardware and limits.
- [Reference audit: Veto 2020, "Daylighting: why infra-red should be explored"](REFERENCE-AUDIT.md): all 53 references of the letter, one row each, with what became of them and why, and the DOI, PubMed and link check.
- [Spectral interactions and device applicability](INTERACTIONS.md): which recorded effects are complementary, antagonistic or additive; how settled each mechanism is; what a screen, a dedicated device, daylight or laboratory equipment can deliver.
- [Practical implementation](PRACTICAL.md): requirements and limits of sunlight, phones and tablets, monitors, visible-light equipment, red-light panels, near-infrared and ultraviolet equipment.

How it was made:

1. Six research passes, then a second round (full texts, identifier checks, dawn simulation and skin studies, and thinner areas such as acne, wounds, far infrared, ultraviolet doses and far-UVC eye safety), (circadian and evening light; bright light therapy and daylight; red and near-infrared vision and metabolism; photobiomodulation; green light and infrared heat; ultraviolet) fetched each source from PubMed, PubMed Central, publishers, guideline bodies or institutional repositories, and copied values only where the source states them, with the place and a short quote. The brief they followed and their raw output are in `research/light-biology/extraction/`.
2. `scripts/build-light-biology.py` turns that output into the dataset, using curation tables for targets, mechanisms, conditions, hardware, recommendations and contraindications. A value is `reported` only if its number appears in the quoted text; otherwise it is `derived` and the quote is kept. Values in units the format does not take are kept as text. Every decision is in `research/light-biology/conversion-log.md`.
3. Both apps validate the file on every start, and the tests check it on every build (no errors, no warnings, provenance on every value, nothing synthetic, no recommendation shown as guidance, the same results on web and Android).
4. Round 4 (v0.5.2) read Peter Veto's letter "Daylighting: why infra-red should be explored" (Lighting Res Technol 2020;52(3):443-447) and audited all 53 of its references: 41 were added, 2 were already in the dataset and were enriched, 10 are excluded with a reason. Its extraction files and brief are in `research/light-biology/extraction/round4/`, and `scripts/light_biology_round4.py` integrates them.
5. `scripts/check-references.mjs` resolves every DOI at doi.org, compares Crossref metadata, checks every PubMed id at NCBI and every source page, and runs in GitHub Actions (`.github/workflows/refcheck.yml`); its report is `research/light-biology/reference-check.json`.
6. `scripts/science-report.py` writes the generated reports from the dataset.

Status: source verified, not scientifically reviewed. Certainty is not assessed. The twenty recommendations (eight on light levels and exposure limits, twelve real applications) are `proposed` and show as "Not approved as guidance". After a scientist's review, records can be raised to `scientifically_reviewed` or `approved_for_guidance` in the builder's input and released as a new dataset version; only then do protocols show as established clinical protocols and recommendations as reviewed guidance.

The Light Doctor (Moore-Ede 2024) is listed only as a secondary source; nothing in the dataset is taken from it.

Monograph: record ids are stable, so the Human Vitality and Healthspan monograph can deep link to `https://jalam1001.github.io/virtual-light-panel/#kb/ID` or embed `?embed=knowledge`. The monograph was not changed.
