# Research brief for a scientific light-and-biology dataset (shared by all research workers)

You are a research worker. Your output feeds a scientific database that a person will rely on. Accuracy matters far more than coverage. Do NOT call any mcp__hearthbot__ tool. Do not install packages, do not touch any git repository, do not write outside /home/user/research/.

## Hard rules
1. Use only WebSearch and WebFetch (and, if available, the remote browser tools) to reach sources: PubMed (pubmed.ncbi.nlm.nih.gov), PubMed Central (pmc.ncbi.nlm.nih.gov / www.ncbi.nlm.nih.gov/pmc), publisher pages (nature.com, journals.plos.org, onlinelibrary.wiley.com, sciencedirect.com, academic.oup.com, jamanetwork.com, etc.), official guideline/standard bodies (WHO, ICNIRP, CIE, AAP, AAD, MASCC), university profile pages. No sci-hub, no shadow libraries, no paywall circumvention.
2. Every publication you report must have been fetched by you (PubMed record or publisher/PMC page). Record the exact URL(s) you fetched in "verified_via". Copy title, authors, journal, year, volume, pages, DOI and PMID exactly as the source page shows. If the page did not show a field, set it to null. If your fetch tool summarises, ask it to quote fields verbatim; re-fetch with a narrower prompt if a field looks doubtful. If a DOI or PMID cannot be confirmed on a fetched page, set it null.
3. Never invent, estimate, convert or "typical-value" a number. A parameter is reported only if the fetched text states it. For each reported value give "where" (Abstract, Methods, Table 1, etc., as on the page you read) and "quote" (the exact phrase, max 25 words). If you only read the abstract, say "Abstract". If a value is not stated in what you read, it is null. A derived value (e.g. dose computed from irradiance x time) is allowed only if you state the formula and both inputs are reported, and mark it "derived".
4. Findings: in your own words, short, with numbers exactly as the source states (effect sizes, p values, sample sizes). Do not overstate. Note limitations the authors or the design imply (small n, no control, animal only, etc.).
5. Classify each publication:
   study_design one of: clinical_guideline, systematic_review, meta_analysis, randomized_controlled_trial, non_randomized_controlled_trial, crossover_trial, cohort, case_control, cross_sectional, case_series, case_report, laboratory_human, animal_in_vivo, in_vitro, computational_or_theoretical, narrative_review, standard_or_technical_report, other
   evidence one of: established_clinical_or_guideline, systematic_review_human, controlled_human, preliminary_or_observational_human, animal, cellular_or_laboratory, hypothesis_or_theoretical
   (preliminary_or_observational_human = small/pilot/uncontrolled/open-label/observational/cohort human studies; controlled_human = randomized or properly controlled human trials and controlled lab exposure studies in humans; narrative reviews take the evidence class of what they mainly summarise, or hypothesis_or_theoretical when they propose ideas.)
6. Regions (use these codes): UVC 100-280 nm, UVB 280-315, UVA 315-400, violet_blue 400-495, green 495-570, yellow_amber 570-620, red 620-750, NIR_IRA 750-1400, longwave_IR 1400 nm-1 mm. For broadband daylight or white light list the visible codes the source's light covers and add tag "broadband".
7. Prefer original research papers and authoritative guidelines. A secondary/popular source (news article, book, podcast) may be listed only as type "secondary" and never as the source of a number.
8. If you cannot verify something, leave it out and list it under "unresolved" with why.

## Output
Write one JSON file /home/user/research/<your-name>.json with:
{
 "worker": "<your-name>",
 "publications": [ {
   "key": "SHORT-UPPER-ID e.g. WOOD2013",
   "title": "...", "authors": ["Surname AB", ...] (all authors as listed; if more than 15, first 15 then "et al."),
   "year": 2013, "journal": "...", "volume": "...", "issue": "...", "pages": "...", "doi": "10..." or null, "pmid": "123" or null,
   "url": "best stable page URL you fetched", "verified_via": ["url", ...], "read": "abstract" | "full text" | "guideline page",
   "kind": "original" | "review" | "guideline" | "standard" | "secondary",
   "study_design": "...", "evidence": "...",
   "population": "..." or null, "sample_size": {"value": 29, "where": "Abstract", "quote": "..."} or null,
   "findings": ["..."], "limitations": ["..."], "regions": ["..."],
   "priority_researchers": ["names from the priority list below who are authors"],
   "protocols": [ {
      "title": "short description",
      "protocol_type": "experimental" | "clinical",
      "objective": "prevention" | "optimization" | "therapeutic",
      "condition": "e.g. chronic migraine" or null,
      "target": "biological target (e.g. retina/ipRGC melanopsin, skin, cornea-free retina, brain cortex, oral mucosa)",
      "ocular": true|false  (true if light is aimed into the eyes as the intended route),
      "regions": [...],
      "params": {  each of these either null or {"value": number or [low, high] or string, "unit": "...", "where": "...", "quote": "...", "status": "reported"|"derived", "formula": "only if derived"}
        "wavelength_nm", "bandwidth_nm", "spd_description", "irradiance", "illuminance_lx", "luminance_cd_m2", "duration", "energy_density", "area", "distance", "orientation", "anatomical_location", "time_of_day", "frequency", "study_period", "population"
      },
      "control": "..." or null, "outcomes": ["..."], "effect_size": "..." or null, "adverse_effects": ["..." or "none reported"], "contraindications": ["as stated"], "hardware": "device as described" or null
   } ],
   "effects": [ { "title": "...", "regions": [...], "wavelength_nm": null or {"value":..,"where":..,"quote":..}, "target": "...", "mechanism": "...", "response": "...", "direction": "beneficial"|"harmful"|"context_dependent", "evidence": "...", "uncertainties": ["..."] } ]
 } ],
 "researchers": [ { "name": "...", "affiliation": "as shown on a page you fetched", "profile_url": "url fetched" or null, "role": "original researcher" | "clinical or scientific communicator" | "both", "role_basis": "one line why", "specialization": ["..."], "regions": [...], "key_publications": ["KEY", ...] } ],
 "unresolved": ["..."]
}
Units allowed: irradiance mW/cm2, W/m2, uW/cm2; energy_density J/cm2, mJ/cm2, J/m2; duration s, min, h; distance cm, mm, m; area cm2, mm2, m2; illuminance lx; luminance cd/m2. If a paper uses another unit (e.g. mW, W/cm2, kJ/m2, SED, MED, uW/cm2/nm), put the value with its original unit in "quote" and set "unit" to the original; the integrator will decide.

Priority researchers (for "priority_researchers"): Martin Moore-Ede, Glen Jeffery, Michael Powner, Scott Zimmerman, Robert Fosbury, Roger Seheult, Michael Hamblin, Tiina Karu, Russel Reiter, Janis Eells, Juanita Anders, Praveen Arany, Francisco Gonzalez-Lima, Margaret Naeser, John Mitrofanis, Rami Burstein, Mohab Ibrahim, George Brainard, Mariana Figueiro, Timothy Brown, Michael Terman, Michael Holick.

Aim for quality: about 8 to 12 well-verified publications for your scope, each with protocols where the paper is an exposure study. Return to the caller a short summary (counts, file path, anything unresolved). Keep your final message under 300 words.
