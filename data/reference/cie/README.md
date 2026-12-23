# CIE reference data

Downloaded by the workflow `fetch-cie.yml` (branch `reference-data/cie`) on 2026-12-23T04:14:40Z, run 51245069859, from https://files.cie.co.at/Publications-datasets/, at the project owner's request. Checksums re-verified for v0.4.0 (SHA256SUMS.txt) and checked again by `scripts/build-cie-tables.mjs` on every build.

| File | Data set | DOI |
|---|---|---|
| CIE_a-opic_action_spectra.csv | CIE 2018, CIE alpha-opic action spectra (CIE S 026:2018) | 10.25039/CIE.DS.vqqhzp5a |
| CIE_sle_photopic.csv | CIE spectral luminous efficiency for photopic vision, V(λ) (CIE 018:2019) | 10.25039/CIE.DS.dktna2s3 |
| CIE_std_illum_D65.csv | CIE standard illuminant D65 (ISO/CIE 11664-2:2022) | 10.25039/CIE.DS.hjfjmt59 |

Licence: Creative Commons Attribution-ShareAlike 4.0 International (CC BY-SA 4.0), © International Commission on Illumination (CIE). Full citation and metadata: each file's metadata JSON.

Use in v0.4.0: the melanopic action spectrum and V(λ) (380 to 780 nm) are copied unchanged into `core/src/cie_tables.rs` by `scripts/build-cie-tables.mjs`, so both apps compute melanopic DER and melanopic EDI (CIE S 026) from a measured spectrum. D65 is used only by the core's reference tests (K_mel,v^D65 = 1.3262 mW/lm, D65 melanopic DER = 1). The tables in the core are an adaptation (a subset, reformatted) of the CIE data and are shared under the same licence.
