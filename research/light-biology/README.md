# Light and biology dataset: source material

- `extraction/BRIEF.md`: the rules each research pass followed (sources allowed, values only where stated, quote and location for every value, nothing estimated).
- `extraction/*.json`: what each pass found, with the pages it fetched (`verified_via`), the quoted text for each value and what it could not verify (`unresolved`). These are working files; the dataset is built from them.
- `conversion-log.md`: every decision `scripts/build-light-biology.py` made (values kept as text, values marked derived, records merged or not stored as protocols).

Build the dataset: `python3 scripts/build-light-biology.py`, then the reports: `python3 scripts/science-report.py`.
