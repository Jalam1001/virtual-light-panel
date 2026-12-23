// Copies calibration/devices/*.json into web/data/devices.json for the
// Calibration tab (full profiles plus a one-line summary). Fails if any value
// breaks the provenance rules.
import { readdirSync, readFileSync, writeFileSync } from 'node:fs';
import { join } from 'node:path';

const [dir, out] = process.argv.slice(2);
const PROV = new Set(['measured', 'manufacturer', 'estimated', 'unavailable']);
const list = [];
for (const f of readdirSync(dir).filter((f) => f.endsWith('.json')).sort()) {
  const d = JSON.parse(readFileSync(join(dir, f), 'utf8'));
  const values = [...Object.values(d.display), ...Object.values(d.optical), ...(d.brightness_control ? [d.brightness_control] : [])];
  for (const v of values) {
    if (!PROV.has(v.provenance)) throw new Error(`${f}: bad provenance ${v.provenance}`);
    if (v.provenance === 'unavailable' && v.value !== null) throw new Error(`${f}: unavailable value must be null`);
    if (v.provenance !== 'unavailable' && !v.source) throw new Error(`${f}: ${v.provenance} value needs a source`);
  }
  if (d.calibration && !['pending', 'collected', 'validated'].includes(d.calibration.status)) throw new Error(`${f}: bad calibration status`);
  if ((d.measurements || []).some((m) => m.synthetic)) throw new Error(`${f}: synthetic measurements may not be stored in a device file`);
  const known = Object.values(d.optical).filter((v) => v.provenance !== 'unavailable').length;
  list.push({ file: f, manufacturer: d.manufacturer, model: d.model + (d.model_number ? ` (${d.model_number})` : ''), role: d.role, summary: known ? `${known} recorded` : 'all unavailable', profile: d });
}
list.sort((a, b) => (b.role.startsWith('Primary') - a.role.startsWith('Primary')));
writeFileSync(out, JSON.stringify(list, null, 2) + '\n');
console.log(`devices.json: ${list.length} devices`);
