// v0.5.1 (database improvement PRD): field states, spectral channels, study
// arms, completeness by kind of study, feasibility with channels and the
// study-specific hardware assessment, on the SYNTHETIC fixtures
// tests/fixtures/knowledge/features.synthetic.json and
// devices-features.synthetic.json. The rules are stated from the PRD, not read
// back from the code; expected.json ("features") holds the same results for the
// Android parity test.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { wrap } from '../../web/js/core.js';
import * as K from '../../web/js/knowledge.js';
import * as M from '../../web/js/model.js';

const root = new URL('../../', import.meta.url);
const read = (p) => readFileSync(new URL(p, root), 'utf8');
const { instance } = await WebAssembly.instantiate(readFileSync(new URL('web/core/vlp_core.wasm', root)), {});
const core = wrap(instance.exports);
const spec = K.prepareSpec(JSON.parse(read('data/schemas/knowledge/spec.json')));
const FX = 'tests/fixtures/knowledge/';
const demo = K.validateText(spec, read(`${FX}knowledge.synthetic.json`), []);
const lib = K.storeResult([], demo.result);
const fv = K.validateText(spec, read(`${FX}features.synthetic.json`), lib);
const index = K.buildIndex(spec, K.storeResult(lib, fv.result));
const d1 = M.importFile(read(`${FX}devices.synthetic.json`), 'a');
const d2 = M.importFile(read(`${FX}devices-features.synthetic.json`), 'b');
const profiles = [...d1.profiles, ...d2.profiles];
const caps = Object.fromEntries(profiles.map((p) => [p.id, K.deviceCapabilities(p, [...d1.measurements, ...d2.measurements])]));
const rec = (id) => index.records.get(id).rec;
const feas = (id, dev) => K.feasibility(core.feas, spec, rec(id), caps[dev], index);
const judge = (dev, r) => (caps[dev] ? K.feasibility(core.feas, spec, r, caps[dev], index).overall : null);

test('the feature fixtures import with no errors or warnings, and every record is labelled synthetic', () => {
  assert.equal(fv.ok, true, JSON.stringify(fv.errors));
  assert.deepEqual(fv.warnings, []);
  for (const t of spec.order) for (const r of fv.result[t] || []) assert.ok(r.synthetic === true && r.id.includes('-SYN-'), r.id);
});

test('old datasets stay valid: every new key is optional and v0.5.0 records keep the v0.5.0 rule', () => {
  assert.equal(demo.ok, true);
  for (const p of demo.result.protocols) assert.equal(K.recordCompleteness(p).kind, 'legacy', p.id);
  for (const p of demo.result.protocols) assert.equal(K.recordCompleteness(p).complete, K.legacyComplete(p), p.id);
});

test('six field states are told apart; zero is never used for unknown', () => {
  assert.equal(K.fieldState(rec('PRO-SYN-BLUERED').irradiance), 'reported');
  assert.equal(K.fieldState({ ...rec('PRO-SYN-RED').irradiance, status: 'derived', provenance: { note: 'x' } }), 'derived');
  assert.equal(K.fieldState(rec('PRO-SYN-NARROW').illuminance), 'not_reported');
  assert.equal(K.fieldState(rec('PRO-SYN-NARROW').irradiance), 'source_inaccessible');
  assert.equal(K.fieldState(rec('PRO-SYN-BROADBAND').wavelength), 'not_applicable');
  assert.equal(K.fieldState(rec('PRO-SYN-670').energy_density), 'conflicting');
  assert.equal(K.fieldState(rec('PRO-SYN-RED').bandwidth), 'unclassified');
  assert.equal(K.fieldState(undefined), 'absent');
  const zero = { schema: 'vlp-knowledge/1', dataset: fv.result.dataset, protocols: [{ ...rec('PRO-SYN-NARROW'), irradiance: { status: 'unavailable', value: 0, unit: 'mW/cm2', reason: 'not_reported' } }] };
  assert.ok(K.validateIn(spec, zero, lib).errors.some((e) => e.code === 'E_Q_UNKNOWN_VALUE'));
});

test('a conflicting value keeps its value, its original notation and the reason', () => {
  const s = K.describeQuantity(rec('PRO-SYN-670').energy_density);
  assert.match(s, /0\.024 J\/cm2/); assert.match(s, /conflicting or unresolved/); assert.match(s, /as printed: SYNTHETIC 24 mJ\/cm2/);
});

test('completeness depends on the kind of study', () => {
  assert.equal(K.recordCompleteness(rec('PRO-SYN-BROADBAND')).kind, 'complete', 'broadband light needs no single wavelength');
  assert.deepEqual(K.recordCompleteness(rec('PRO-SYN-NARROW')).missing.map((m) => m.key), ['amount'], 'a narrowband protocol without its amount stays insufficient');
  assert.equal(K.protocolCategory(rec('PRO-SYN-NARROW')), 'unverified');
  assert.equal(K.recordCompleteness(rec('PRO-SYN-BLUERED')).kind, 'complete', 'channels give the wavelength');
  assert.equal(K.recordCompleteness(rec('PRO-SYN-HEAT')).kind, 'complete', 'thermal condition, not an infrared dose');
  assert.equal(K.recordCompleteness(rec('PRO-SYN-UVDOSE')).kind, 'complete', 'weighted UV dose');
  assert.equal(K.protocolCategory(rec('PRO-SYN-REVIEW')), 'summary', 'a review is not one experimental arm');
});

test('channels are discrete: a red-only device cannot match blue plus red; 850 nm cannot match 670 nm', () => {
  assert.equal(feas('PRO-SYN-BLUERED', 'synthetic-validated-panel').overall, 'achievable');
  const f = feas('PRO-SYN-BLUERED', 'synthetic-red-only-panel');
  assert.equal(f.overall, 'not_achievable');
  assert.deepEqual(f.rows.filter((r) => r.kind === 'wavelength').map((r) => [r.label, r.outcome]), [['Wavelength (SYNTHETIC blue)', K.OUTCOME.notMet], ['Wavelength (SYNTHETIC red)', K.OUTCOME.met]]);
  assert.equal(feas('PRO-SYN-670', 'synthetic-850-panel').rows.find((r) => r.kind === 'wavelength').outcome, K.OUTCOME.notMet);
  assert.equal(feas('PRO-SYN-670', 'synthetic-850-panel').overall, 'not_achievable');
});

test('uncalibrated displays never give a conclusion and are never shown as physically compatible', () => {
  for (const id of K.search(index, '', { types: ['protocols', 'recommendations'] })) assert.notEqual(feas(id, 'synthetic-unvalidated-panel').overall, 'achievable', id);
  const g = K.hardwareAssessment(index, rec('REC-SYN-APP'), judge);
  assert.deepEqual(g.find((x) => x.class === 'physically_compatible').items.map((i) => i.hardware), ['HW-SYN-DISPLAY']);
  const cand = g.find((x) => x.class === 'candidate_unverified').items;
  for (const h of ['HW-SYN-UNCAL', 'HW-SYN-RED-ONLY']) assert.ok(cand.some((i) => i.hardware === h && i.stored_class === 'physically_compatible' && /Measurement pending/.test(i.note)), h);
  assert.equal(K.hardwareAssessment(index, rec('REC-SYN-APP')).some((x) => x.class === 'physically_compatible'), false, 'no judge, no measurement: nothing compatible');
  assert.deepEqual(g.map((x) => x.class), K.HW_CLASS_ORDER.filter((c) => g.some((x) => x.class === c)), 'groups in the PRD order');
  assert.equal(K.HW_HEADING, 'Study-specific hardware assessment');
});

test('studies, melanopic EDI and high-risk records', () => {
  for (const p of profiles) {
    assert.equal(feas('PRO-SYN-REVIEW', p.id).overall, 'insufficient', p.id);
    assert.notEqual(feas('PRO-SYN-BROADBAND', p.id).overall, 'achievable', p.id);
  }
  assert.ok(feas('PRO-SYN-BROADBAND', 'synthetic-validated-panel').notes.some((n) => /Melanopic EDI/.test(n)));
  assert.equal(K.recordCompleteness(rec('PRO-SYN-UVDOSE')).complete, true);
  assert.ok(K.readOnly(rec('PRO-SYN-UVDOSE')) && K.highRisk(rec('PRO-SYN-UVDOSE')), 'clinical and UV stay read-only even when complete');
  assert.ok(feas('PRO-SYN-UVDOSE', 'synthetic-validated-panel').notes.some((n) => /Read-only/.test(n)));
  assert.equal(feas('PRO-SYN-UVDOSE', 'synthetic-validated-panel').overall, 'not_achievable', 'displays emit no ultraviolet');
});

test('arms, split records and the assessment link records in the graph; effects carry their study details', () => {
  const rel = K.related(index, 'PRO-SYN-670');
  assert.ok(rel.some((x) => x.rel === 'arms_protocol' && x.id === 'PRO-SYN-BLUERED' && x.dir === 'in'));
  assert.ok(rel.some((x) => x.rel === 'split_from' && x.id === 'PRO-SYN-RED'));
  assert.ok(K.related(index, 'WL-450').some((x) => x.id === 'PRO-SYN-BLUERED'), 'a channel wavelength is a spectrum node');
  assert.ok(K.related(index, 'HW-SYN-NIR').some((x) => x.rel === 'hardware_assessment_hardware' && x.id === 'REC-SYN-APP'));
  const e = rec('EFF-SYN-DETAIL');
  for (const k of ['population', 'control', 'endpoint', 'result', 'result_uncertainty', 'attributed_certainty']) assert.ok(e[k], k);
  assert.match(K.summaryMarkdown(index, 'EFF-SYN-DETAIL'), /adverse findings: SYNTHETIC mild warmth/);
  assert.match(K.summaryMarkdown(index, 'PRO-SYN-BLUERED'), /arms: SYNTHETIC light arm \(intervention, n = 20\)/);
  assert.match(K.summaryMarkdown(index, 'PRO-SYN-NARROW'), /completeness: Narrowband visible light: missing Measured optical amount/);
});
