# Amendment brief (round 2, 2026-12-23)

Read research/light-biology/extraction/BRIEF.md first: every hard rule there applies (sources you fetched yourself, values only where stated, location and short quote for every value, nothing estimated, unknown stays null, no shadow libraries, no bot-check workarounds, no mcp__hearthbot__ tools, no installs, no git, write only your own output file).

The existing extraction files are in /home/user/virtual-light-panel/research/light-biology/extraction/*.json (read them to see what is already recorded for each key; do not edit them).

## Output for amendments to existing publications
Write /home/user/research2/<your-name>.json:
{
 "worker": "<your-name>",
 "amendments": [ {
   "key": "EXISTING-KEY",
   "set": { only fields you verified and want to change or fill: "pmid", "doi", "volume", "issue", "pages", "journal", "authors" (full list), "read": "full text", "population", "sample_size": {"value":..,"where":..,"quote":..}, "study_design", "evidence" },
   "add_verified_via": ["url you fetched", ...],
   "findings_add": ["new finding with numbers as stated"],
   "limitations_add": ["..."],
   "protocol_params": [ { "protocol_index": 0, "params": { same param objects as BRIEF.md, only those you verified; give "status": "reported" or "derived" with "formula" } } ],
   "add_protocols": [ full protocol objects as in BRIEF.md, only for exposure conditions the paper states and the existing file lacks ],
   "corrections": ["anything in the existing record that the full text shows is wrong, with the quote"]
 } ],
 "publications": [ new publication objects exactly as in BRIEF.md, for new sources only ],
 "researchers": [ as in BRIEF.md, only new people central to new papers ],
 "unresolved": ["what you could not verify and why"]
}
Use the protocol_index of the protocol inside that publication's existing "protocols" list (0-based). For every new protocol and effect also give "target_hint" (the biological target in a few words) and "condition" if any.
Keep the final message under 250 words: counts, file path, unresolved.
