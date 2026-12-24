// v0.5.1 acceptance tests on the bundled dataset (light-biology 1.1.0), from
// section 8 of the database improvement PRD: complete audit, provenance, the
// seven concrete corrections of section 3.2, completeness criteria, hardware
// claims and integrity. The synthetic red-only and 850 nm device profiles
// (tests/fixtures/knowledge/devices-features.synthetic.json) stand in for
// sources with a single measured band; they are test devices, not real ones.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { wrap } from '../../web/js/core.js';
import * as K from '../../web/js/knowledge.js';
import * as M from '../../web/js/model.js';

const root = new URL('../../', import.meta.url);
const read = (p) => readFileSync(new URL(p, root), 'utf8');
const j = (p) => JSON.parse(read(p));
const { instance } = await WebAssembly.instantiate(readFileSync(new URL('web/core/vlp_core.wasm', root)), {});
const core = wrap(instance.exports);
const spec = K.prepareSpec(j('data/schemas/knowledge/spec.json'));
const ds = j('data/knowledge/datasets/light-biology.json');
const base = j('research/light-biology/baseline/light-biology-1.0.0.json');
const audit = j('research/light-biology/round3-audit.json');
const v = K.validateText(spec, read('data/knowledge/datasets/light-biology.json'), []);
const index = K.buildIndex(spec, K.storeResult([], v.result));
const rec = (id) => index.records.get(id).rec;
const dev = M.importFile(read('tests/fixtures/knowledge/devices-features.synthetic.json'), 'syn');
const cap = (id) => K.deviceCapabilities(dev.profiles.find((p) => p.id === id), dev.measurements);
const FIELDS = ['wavelength', 'bandwidth', 'spd', 'irradiance', 'illuminance', 'luminance', 'melanopic_edi', 'duration', 'energy_density', 'area', 'distance', 'orientation', 'anatomical_location', 'time_of_day', 'frequency', 'period', 'population'];
const QTY = [...FIELDS, 'spectral_irradiance', 'optical_power', 'total_energy', 'source_dimensions', 'measurement_location', 'pulsing', 'weighted_dose', 'thermal_condition'];

test('the dataset is valid, a higher version of the same dataset, and keeps every v0.5.0 record id', () => {
  assert.equal(v.ok, true, JSON.stringify(v.errors.slice(0, 5)));
  assert.deepEqual(v.warnings, []);
  assert.equal(ds.dataset.id, base.dataset.id);
  assert.equal(K.compareVersions(ds.dataset.version, base.dataset.version), 1);
  for (const t of spec.order) {
    const now = new Set((ds[t] || []).map((r) => r.id));
    for (const r of base[t] || []) assert.ok(now.has(r.id), `${r.id} kept`);
  }
  assert.equal(ds.dataset.synthetic, false);
  for (const t of spec.order) for (const r of ds[t] || []) assert.ok(!r.synthetic && !r.id.includes('-SYN-'), r.id);
});

test('complete audit: all 82 original protocols, all 17 parameters each', () => {
  const ids = new Set(base.protocols.map((p) => p.id));
  assert.equal(ids.size, 82);
  for (const id of ids) {
    const fields = new Set(audit.rows.filter((r) => r.protocol === id).map((r) => r.field));
    for (const f of FIELDS) assert.ok(fields.has(f), `${id} ${f} audited`);
  }
});

test('every missing parameter says why; unknown is never zero', () => {
  for (const p of ds.protocols) {
    for (const f of QTY) {
      const q = p[f];
      if (!q) continue;
      const st = K.fieldState(q);
      assert.notEqual(st, 'unclassified', `${p.id} ${f} has a reason`);
      if (q.status === 'unavailable') { assert.equal(q.value, null, `${p.id} ${f}`); assert.ok(q.reason_note && q.reason_note.length > 3, `${p.id} ${f} explains its reason`); }
      if (typeof q.value === 'number') assert.ok(q.value > 0, `${p.id} ${f} not zero`);
    }
  }
});

test('provenance: every reported or derived value has its source and place; derived values say how', () => {
  for (const p of ds.protocols) {
    const qs = QTY.map((f) => [f, p[f]]).concat((p.channels || []).flatMap((c) => Object.entries(c).filter(([k]) => k !== 'label' && k !== 'note').map(([k, q]) => [`channel ${c.label} ${k}`, q])));
    for (const [f, q] of qs) {
      if (!q || (q.status !== 'reported' && q.status !== 'derived')) continue;
      const pr = q.provenance || {};
      assert.ok(pr.publication && (pr.location || pr.source_url || pr.note), `${p.id} ${f} provenance`);
      if (q.status === 'derived') assert.ok(pr.note || pr.derivation, `${p.id} ${f} derivation`);
    }
  }
});

test('3.2 Schöllhorn 2023: condition-level arms, not one averaged value', () => {
  const p = rec('PRO-SCHOLLHORN2023-1');
  assert.ok(p.arms.length >= 8, 'eight melanopic conditions');
  assert.ok(p.arms.every((a) => /melanopic|EDI|cd\/m2/i.test(a.description || '')), 'each arm carries its own measurements');
  assert.equal(K.fieldState(p.wavelength), 'not_applicable', 'broadband display: no single wavelength');
});

test('3.2 Wood 2013: the goggles stimulus belongs to the goggles arm only', () => {
  const tab = rec('PRO-WOOD2013-1');
  assert.ok(!K.canonicalRange(spec, tab.wavelength, 'wavelength'), 'tablet-only arm has no 470 nm wavelength');
  assert.equal(rec('EFF-WOOD2013-1').wavelength, undefined, 'tablet-only effect has no goggles wavelength');
  const gog = rec('PRO-WOOD2013-2');
  assert.deepEqual(K.canonicalRange(spec, gog.wavelength, 'wavelength'), { lo: 470, hi: 470 });
  assert.ok(tab.arms.some((a) => a.protocol === 'PRO-WOOD2013-2') && tab.arms.some((a) => a.role === 'control'), 'arms modelled separately');
  assert.equal(rec('PUB-WOOD2013').pmid, '22850476');
});

test('3.2 Lam 2016: four arms, 122 participants, primary and secondary endpoints kept apart', () => {
  const p = rec('PRO-LAM2016-1');
  assert.equal(p.arms.length, 4);
  assert.equal(p.arms.reduce((s, a) => s + (a.n || 0), 0), 122);
  assert.ok(p.arms.some((a) => a.role === 'placebo') && p.arms.some((a) => /fluoxetine/i.test(a.label)));
  assert.equal(K.fieldState(p.wavelength), 'not_applicable', 'broad white light is not a missing wavelength');
  const e = rec('EFF-LAM2016-1');
  assert.ok(/MADRS/.test(e.result) && /[Rr]esponse/.test(e.result) && /[Rr]emission/.test(e.result));
  assert.equal(rec('PUB-LAM2016').pmid, '26580307');
  assert.equal(K.recordCompleteness(p).complete, true);
});

test('3.2 Kemper 2022: spectral irradiance kept apart from broadband irradiance, clinical and read-only', () => {
  const p = rec('PRO-KEMPER2022-1');
  assert.ok(p.spectral_irradiance, 'spectral irradiance is its own quantity');
  assert.notEqual(p.irradiance.status, 'reported', 'no per-nm value stored as broadband irradiance');
  if (p.spectral_irradiance.status !== 'unavailable') assert.match(p.spectral_irradiance.unit, /\/nm$/);
  else assert.ok(/mW/.test(p.spectral_irradiance.original || ''), 'the unverified transcription is kept as the source notation, not as a value');
  assert.ok(K.readOnly(p));
});

test('3.2 Zadik 2019: the source inconsistency is kept and flagged, not corrected', () => {
  const p = rec('PRO-ZADIK2019-1');
  assert.deepEqual(K.canonicalRange(spec, p.irradiance, 'irradiance'), { lo: 31.25, hi: 31.25 });
  assert.deepEqual(K.canonicalRange(spec, p.duration, 'duration'), { lo: 40, hi: 40 });
  assert.equal(p.energy_density.value, 1, 'printed fluence kept');
  assert.equal(K.fieldState(p.energy_density), 'conflicting', '31.25 mW/cm2 x 40 s = 1.25 J/cm2, flagged');
  assert.ok(audit.conflicts.some((c) => c.protocol === 'PRO-ZADIK2019-1' && c.kind === 'arithmetic'));
  assert.ok(K.readOnly(p), 'clinical guideline protocol stays read-only');
});

test('3.2 Papageorgiou 2000: two discrete peaks, and a red-only source cannot match the blue-plus-red arm', () => {
  const p = rec('PRO-PAPAGEORGIOU2000-1');
  assert.deepEqual(p.channels.map((c) => c.wavelength.value).sort(), [415, 660]);
  assert.equal(K.canonicalRange(spec, p.wavelength, 'wavelength'), null, 'not stored as a 415 to 660 nm range');
  const f = K.feasibility(core.feas, spec, p, cap('synthetic-red-only-panel'), index);
  assert.notEqual(f.overall, 'achievable');
  assert.ok(f.rows.some((r) => r.kind === 'wavelength' && r.outcome !== K.OUTCOME.met), 'the blue channel is not met');
  const skin = rec('REC-APP-SKIN').hardware_assessment;
  assert.ok(skin.some((x) => x.hardware === 'HW-RED-LED' && x.class === 'partial_or_incompatible' && x.protocols.includes('PRO-PAPAGEORGIOU2000-1')));
});

test('3.2 Powner 2024 and Jeffery 2025: hardware linked to each study condition; 850 nm does not match 670 nm', () => {
  const ha = rec('REC-APP-RED-BODY').hardware_assessment;
  assert.ok(ha.some((x) => x.hardware === 'HW-RED-LED' && x.class === 'used_in_study' && x.protocols.join() === 'PRO-POWNER2024-1'));
  assert.ok(ha.some((x) => x.hardware === 'HW-NIR-LED' && x.class === 'used_in_study' && x.protocols.join() === 'PRO-JEFFERY2025-1'));
  assert.ok(ha.some((x) => x.hardware === 'HW-NIR-LED' && x.class === 'partial_or_incompatible' && x.protocols.includes('PRO-POWNER2024-1')));
  const f = K.feasibility(core.feas, spec, rec('PRO-POWNER2024-1'), cap('synthetic-850-panel'), index);
  assert.notEqual(f.overall, 'achievable');
  assert.ok(f.rows.some((r) => r.kind === 'wavelength' && r.outcome !== K.OUTCOME.met));
  assert.ok(!/diabetes treatment/i.test(rec('REC-APP-RED-BODY').evidence_summary));
});

test('completeness criteria: broadband without a wavelength can be complete, reviews are summaries, narrowband without a dose is not', () => {
  const bb = ds.protocols.filter((p) => p.parameter_profile === 'broadband_circadian' && K.fieldState(p.wavelength) === 'not_applicable');
  assert.ok(bb.some((p) => K.recordCompleteness(p).complete), 'a broadband record with no single wavelength is complete when its applicable fields are');
  for (const id of ['PRO-GOLDEN2005-1', 'PRO-GOLDEN2005-2', 'PRO-HUANG2021DFU-1', 'PRO-JAGDEO2018-1', 'PRO-WAN2017-1']) {
    assert.equal(K.recordCompleteness(rec(id)).kind, 'summary', id);
    assert.equal(K.protocolCategory(rec(id)), 'summary', id);
  }
  for (const p of ds.protocols.filter((x) => ['narrowband_visible', 'tissue_pbm'].includes(x.parameter_profile))) {
    const dose = ['irradiance', 'illuminance', 'energy_density', 'spectral_irradiance'].some((f) => ['reported', 'derived'].includes(K.fieldState(p[f])) || (K.fieldState(p[f]) === 'conflicting' && p[f].status !== 'unavailable'))
      || (p.channels || []).some((c) => ['irradiance', 'energy_density'].some((f) => c[f] && ['reported', 'derived'].includes(c[f].status)));
    if (!dose) assert.equal(K.recordCompleteness(p).complete, false, `${p.id}: no dose, not complete`);
  }
});

test('hardware: nothing is physically compatible, no uncalibrated display gives a conclusion, clinical and high-risk stay read-only', () => {
  for (const r of ds.recommendations) for (const x of r.hardware_assessment || []) assert.notEqual(x.class, 'physically_compatible', r.id);
  const apps = ds.recommendations.filter((r) => r.id.startsWith('REC-APP-'));
  assert.equal(apps.length, 12);
  for (const r of apps) assert.ok((r.hardware_assessment || []).length > 0, `${r.id} has a study-specific assessment`);
  for (const d of ['samsung-galaxy-tab-a9-plus', 'oneplus-8-pro', 'samsung-galaxy-s26', 'generic-monitor']) {
    const c = K.deviceCapabilities(M.normalizeProfile(j(`calibration/devices/${d}.json`)), []);
    for (const p of [...ds.protocols, ...ds.recommendations]) assert.notEqual(K.feasibility(core.feas, spec, p, c, index).overall, 'achievable', `${d} ${p.id}`);
  }
  for (const p of ds.protocols) {
    if (p.regions.some((x) => ['UVC', 'UVB', 'UVA'].includes(x)) || p.ocular) assert.ok(K.highRisk(p) && K.readOnly(p), p.id);
    if (p.protocol_type === 'clinical') assert.ok(K.readOnly(p), p.id);
  }
});

test('integrity: references resolve, no duplicate ids, DOIs or PubMed ids, no recommendation approved', () => {
  const ids = new Set(); const dois = new Set(); const pmids = new Set();
  for (const t of spec.order) for (const r of ds[t] || []) { assert.ok(!ids.has(r.id), r.id); ids.add(r.id); }
  for (const p of ds.publications) {
    if (p.doi) { assert.ok(!dois.has(p.doi), p.doi); dois.add(p.doi); }
    if (p.pmid) { assert.ok(!pmids.has(p.pmid), p.pmid); pmids.add(p.pmid); }
  }
  for (const p of ds.protocols) for (const a of p.arms || []) if (a.protocol) assert.ok(ids.has(a.protocol), `${p.id} arm link`);
  for (const r of ds.recommendations) { assert.equal(K.recommendationCategory(r), 'not_approved'); assert.notEqual(r.verification.status, 'approved_for_guidance'); }
  for (const t of spec.order) for (const r of ds[t] || []) assert.ok(!['scientifically_reviewed', 'approved_for_guidance'].includes(r.verification.status), r.id);
});
