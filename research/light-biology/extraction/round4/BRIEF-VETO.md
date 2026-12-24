# Round 4 brief: references of Veto (2019/2020) "Daylighting: Why infra-red should be explored"

You are a research worker. Read /home/user/research/veto/BRIEF-BASE.md first: ALL its hard rules, classifications, region codes, units and the output format apply, with the changes below. Accuracy matters far more than coverage. Do NOT call any mcp__hearthbot__ tool, do not use solve_captcha, do not use any browser tool, do not install packages, do not touch any git repository, do not write outside /home/user/research/veto/. Use only WebFetch and WebSearch. The shell cannot reach doi.org, PubMed or Crossref; WebFetch can. If a page shows a bot check or paywall, do not try to get around it: record it under "unresolved" and use another legitimate source (PubMed abstract, PMC, publisher abstract page, Europe PMC page, author's institutional repository).

## Changes to the base brief
1. Output file: /home/user/research/veto/<your-name>.json. Keep "worker", "publications", "researchers", "unresolved" as in the base brief, plus "audit" (below).
2. Each publication gets "veto_ref": the reference number in Veto's letter (or null for an extra source you were asked to add).
3. DOI check: for every DOI, (a) confirm it on the PubMed/PMC/publisher page you fetched and (b) WebFetch https://doi.org/<DOI> and record where it redirects in "doi_check": {"doi": "...", "resolves_to": "redirect URL or page", "status": "resolves" | "does_not_resolve" | "not_checked", "note": "..."}. If the letter's citation differs from the real record (year, pages, title, authors), say so in "citation_discrepancy".
4. For each publication also give:
   - "wavelength_specific": list of {"wavelength_nm": value, "effect": "short, own words", "where": "...", "quote": "..."} when the paper reports wavelength-specific results.
   - "interactions": list of {"kind": "complementary" | "antagonistic" | "additive" | "protective_preconditioning", "between": "e.g. 670 nm pre-treatment vs white-light damage", "finding": "own words", "where": "...", "quote": "...", "context": "model, species, conditions"} only where the paper reports it.
   - "dose_notes": anything stated on irradiance, duration, radiant exposure (J/cm2), dose rate or biphasic response, with where/quote. Never compute values the paper does not state, except H = E x t when both E and t are stated (mark derived).
   - "safety": stated adverse effects, thermal effects, contraindications (where/quote).
   - "mechanism_view": the mechanism the authors propose, and whether they present it as established or as a hypothesis.
   - "source_kind_used": light source in the study (laser, LED, lamp, sunlight, filtered lamp, monochromator...) and geometry (transcranial, ocular, skin, in vitro well plate...).
5. "audit" object: {"refs": [ {"veto_ref": n, "found": true|false, "verified_url": "...", "include_recommendation": "include" | "exclude", "reason": "one line"} ] } for every reference number assigned to you. Recommend "exclude" for items with no biological light-exposure content (e.g. building surveys, glare comfort, human-nature psychology) or that you could not verify; still verify their bibliographic existence if you can.
6. Animal, cellular and laboratory work: say so plainly; never describe it as a human outcome. Preclinical neuroprotection results are preclinical.
7. "read": "abstract" | "full text" | "guideline page". Prefer PMC full text when it exists, to get Methods parameters.

Keep your final message to the caller under 250 words: counts, file path, anything unresolved.
