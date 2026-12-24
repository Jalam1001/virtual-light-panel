// Prints, for each protocol of a dataset file, the v0.5.0 completeness rule,
// the v0.5.1 completeness for its kind of study, its category and the state of
// every field, using the apps' own code (web/js/knowledge.js).
// Used by scripts/science-report.py. Run: node scripts/protocol-status.mjs <dataset.json>
import fs from 'node:fs';
import * as K from '../web/js/knowledge.js';

const d = JSON.parse(fs.readFileSync(process.argv[2], 'utf8'));
const FIELDS = ['wavelength', 'bandwidth', 'spd', 'irradiance', 'illuminance', 'luminance', 'melanopic_edi', 'duration', 'energy_density', 'area', 'distance', 'orientation', 'anatomical_location', 'time_of_day', 'frequency', 'period', 'population'];
const out = {};
for (const p of d.protocols || []) {
  const c = K.recordCompleteness(p);
  out[p.id] = {
    legacy_complete: K.legacyComplete(p), category: K.protocolCategory(p), profile: c.profile, kind: c.kind, read_only: K.readOnly(p), high_risk: K.highRisk(p),
    missing: c.missing.map((m) => ({ label: m.label, states: m.states.map((s) => `${s.field}: ${K.FIELD_STATE_LABEL[s.state]}`) })),
    not_applicable_groups: c.groups.filter((g) => g.not_applicable).map((g) => g.label),
    states: Object.fromEntries(FIELDS.map((f) => [f, K.fieldState(p[f])])),
  };
}
process.stdout.write(JSON.stringify(out));
