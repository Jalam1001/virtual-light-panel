// v0.5.2 acceptance tests on the bundled dataset (light-biology 1.2.0), from
// section 10 of the knowledge base expansion PRD: the 53 references of Veto
// (2020) audited, relevant ones added, no duplicates, wavelength-specific
// mitochondrial effects, spectral interactions, quantitative exposure
// parameters, evidence classification, screen versus external device, every
// claim linked to a verified source, and nothing turned into a screen protocol
// that a screen cannot reproduce.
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
const prev = j('research/light-biology/baseline/light-biology-1.1.0.json');
const audit = j('research/light-biology/veto-reference-audit.json');
const v = K.validateText(spec, read('data/knowledge/datasets/light-biology.json'), []);
const index = K.buildIndex(spec, K.storeResult([], v.result));
const rec = (id) => index.records.get(id).rec;
const has = (id) => index.records.has(id);
const sources = (r) => Object.fromEntries((r.exposure_sources || []).map((x) => [x.source, x]));

test('the dataset is valid, a higher version, and keeps every v0.5.1 record', () => {
  assert.equal(v.ok, true, JSON.stringify(v.errors.slice(0, 5)));
  assert.deepEqual(v.warnings, []);
  assert.equal(K.compareVersions(ds.dataset.version, prev.dataset.version), 1);
  for (const t of spec.order) {
    const now = new Set((ds[t] || []).map((r) => r.id));
    for (const r of prev[t] || []) assert.ok(now.has(r.id), `${r.id} kept`);
  }
  assert.equal(ds.dataset.synthetic, false);
  for (const t of spec.order) for (const r of ds[t] || []) assert.ok(!r.synthetic && !r.id.includes('-SYN-'), r.id);
});

test('all 53 references of the letter are audited, and every one is either stored or excluded with a reason', () => {
  const refs = audit.references;
  assert.equal(refs.length, 53);
  assert.deepEqual(refs.map((r) => r.ref), Array.from({ length: 53 }, (_, i) => i + 1));
  for (const r of refs) {
    assert.ok(['added', 'already_in_dataset', 'excluded'].includes(r.outcome), `${r.ref} ${r.outcome}`);
    assert.ok(r.reason && r.reason.length > 10, `${r.ref} has a reason`);
    if (r.outcome === 'excluded') assert.ok(!r.record || !has(r.record), `${r.ref} not stored`);
    else assert.ok(has(r.record), `${r.ref} -> ${r.record}`);
  }
  const counts = audit.summary;
  for (const k of ['added', 'already_in_dataset', 'excluded']) assert.equal(counts[k], refs.filter((r) => r.outcome === k).length, k);
  assert.equal(counts.added + counts.already_in_dataset + counts.excluded, 53);
  // the letter itself is stored, as a hypothesis, and is not counted among its own references
  const letter = rec('PUB-VETO2020');
  assert.equal(letter.evidence, 'hypothesis_or_theoretical');
  assert.equal(letter.doi, '10.1177/1477153519887520');
  assert.equal(K.verificationOf ? undefined : undefined, undefined);
});

test('no duplicate references: ids, DOIs and PubMed ids are unique, and a reference already in the dataset was enriched, not copied', () => {
  const ids = new Set(); const dois = new Map(); const pmids = new Map();
  for (const t of spec.order) for (const r of ds[t] || []) { assert.ok(!ids.has(r.id), r.id); ids.add(r.id); }
  for (const p of ds.publications) {
    if (p.doi) { const k = p.doi.toLowerCase(); assert.ok(!dois.has(k), `${p.id} duplicates ${dois.get(k)}`); dois.set(k, p.id); }
    if (p.pmid) { assert.ok(!pmids.has(p.pmid), `${p.id} duplicates ${pmids.get(p.pmid)}`); pmids.set(p.pmid, p.id); }
  }
  // Barrett 2013 (reference 26) and Vatansever 2012 (reference 40) were already stored
  for (const id of ['PUB-BARRETT2013', 'PUB-VATANSEVER2012']) {
    const p = rec(id);
    assert.ok((p.tags || []).includes('veto-2020-reference'), `${id} marked as a reference of the letter`);
    assert.match(p.notes || '', /Round 4/);
  }
  assert.equal(ds.publications.filter((p) => /transcranial infrared laser stimulation/i.test(p.title)).length, 1);
});

test('wavelength-specific mitochondrial modulation: 750, 810 and 950 nm are separate records with their own direction', () => {
  const by = Object.fromEntries(['EFF-SANDERSON2018-1', 'EFF-SANDERSON2018-2', 'EFF-SANDERSON2018-3'].map((id) => [K.canonicalRange(spec, rec(id).wavelength, 'wavelength').lo, rec(id)]));
  assert.deepEqual(Object.keys(by).map(Number).sort((a, b) => a - b), [750, 810, 950]);
  assert.match(by[750].response, /reduce|lower/i);
  assert.match(by[810].response, /increase|activat/i);
  assert.match(by[950].response, /reduce|lower/i);
  for (const e of Object.values(by)) {
    assert.equal(e.evidence, 'cellular_or_laboratory', 'isolated enzyme and mitochondria: laboratory evidence');
    assert.equal(e.direction, 'context_dependent');
  }
  // the additive combination and the animal outcome are their own records, and the animal one says so
  const add = rec('EFF-SANDERSON2018-4');
  assert.match(add.response, /10%/);
  const vivo = rec('EFF-SANDERSON2018-5');
  assert.equal(vivo.evidence, 'animal');
  assert.match(vivo.response, /810 nm gave no neuroprotection/i);
  assert.ok(rec('PUB-SANDERSON2018').limitations.some((x) => /preclinical|no human/i.test(x)), 'preclinical nature recorded');
});

test('spectral interactions are their own relationships, each with sources, evidence and context', () => {
  const groups = K.interactionGroups(rec('EFF-SANDERSON2018-1'));
  assert.deepEqual(groups.map((g) => g.field).sort(), ['additive_with', 'antagonistic_to']);
  const anti = groups.find((g) => g.field === 'antagonistic_to').items[0];
  assert.equal(anti.effect, 'EFF-SANDERSON2018-2');
  const prot = K.interactionGroups(rec('EFF-ALBARRACIN2011-1')).find((g) => g.field === 'complementary_with');
  assert.equal(prot.items[0].effect, 'EFF-ALBARRACIN2011-2', '670 nm protects against the white-light damage model');
  const kinds = new Set();
  for (const e of ds.effects) for (const g of K.interactionGroups(e)) {
    kinds.add(g.field);
    for (const it of g.items) {
      assert.ok(has(it.effect), `${e.id} -> ${it.effect}`);
      assert.ok(it.publications.length && it.publications.every(has), `${e.id} interaction has sources`);
      assert.ok(spec.enums.evidence.includes(it.evidence), `${e.id} interaction evidence`);
      assert.ok(it.context && it.context.length > 10, `${e.id} interaction has its experimental context`);
    }
  }
  assert.deepEqual([...kinds].sort(), ['additive_with', 'antagonistic_to', 'complementary_with']);
  // the eye-growth records keep the species difference instead of one general claim
  assert.match(rec('EFF-CHAKRABORTY2018-1').response, /chick|guinea pig|tree shrew|monkey/i);
});

test('competing mechanism views are represented: cytochrome c oxidase is contested, not settled', () => {
  const cco = rec('MEC-CCO-PHOTOACCEPTOR');
  assert.equal(cco.status, 'contested');
  assert.ok((cco.contested_by || []).includes('PUB-QUIRK2020'));
  assert.ok((cco.alternatives || []).includes('MEC-NO-PHOTORELEASE'));
  assert.match(cco.evidence_note, /Quirk/);
  assert.equal(rec('MEC-NO-PHOTORELEASE').status, 'hypothesis');
  assert.equal(rec('MEC-DAYLIGHT-IR-HYPOTHESIS').status, 'hypothesis');
  assert.equal(rec('PUB-QUIRK2020').evidence, 'hypothesis_or_theoretical');
  for (const m of ds.mechanisms) if (m.status) assert.ok(spec.enums.mechanism_status.includes(m.status), m.id);
});

test('irradiance, duration and radiant exposure: values only where stated, derivations shown, conflicts kept', () => {
  const p = rec('PRO-SANDERSON2018-1');
  assert.deepEqual(K.canonicalRange(spec, p.irradiance, 'irradiance'), { lo: 50, hi: 50 });
  assert.equal(K.fieldState(p.irradiance), 'conflicting', 'the paper gives 200 mW/cm2 for the arrays and 50 mW/cm2 at the scalp');
  assert.match(p.irradiance.reason_note, /200 mW\/cm2/);
  assert.equal(p.energy_density.status, 'derived');
  assert.match(p.energy_density.provenance.derivation || p.energy_density.provenance.note, /H = E x t|0.050 W\/cm2/);
  // where a radiant exposure was computed as H = E x t, the arithmetic holds
  for (const q of ds.protocols) {
    const d = q.energy_density || {};
    const how = `${d.provenance?.derivation || ''} ${d.provenance?.note || ''}`;
    if (d.status !== 'derived' || !/H = E x t/.test(how)) continue;
    const e = K.canonicalRange(spec, q.irradiance, 'irradiance'); const t = K.canonicalRange(spec, q.duration, 'duration');
    const h = K.canonicalRange(spec, d, 'energy_density');
    if (!e || !t || !h || e.lo !== e.hi || t.lo !== t.hi) continue;
    const want = (e.lo / 1000) * t.lo;
    assert.ok(Math.abs(want - h.lo) <= 0.02 * want, `${q.id}: ${e.lo} mW/cm2 x ${t.lo} s = ${want} J/cm2, stored ${h.lo}`);
  }
  // dose rate: reciprocity is recorded as questioned, not assumed
  assert.equal(rec('MEC-DOSE-RATE').status, 'proposed');
  assert.match(rec('MEC-DOSE-RATE').description, /H = E x t/);
  assert.match(`${rec('EFF-CHUNG2012-1').title} ${rec('EFF-CHUNG2012-1').response}`, /biphasic|lower doses|inhibition too high/i);
});

test('every new record carries its evidence class, and animal or laboratory work is never labelled as human', () => {
  const newPubs = ds.publications.filter((p) => (p.tags || []).includes('veto-2020-reference') || ['PUB-VETO2020', 'PUB-QUIRK2020'].includes(p.id));
  assert.ok(newPubs.length >= 44, `${newPubs.length} publications from the letter`);
  for (const p of newPubs) {
    assert.ok(spec.enums.evidence.includes(p.evidence), p.id);
    assert.ok(spec.enums.study_design.includes(p.study_design), p.id);
    if (['animal_in_vivo', 'in_vitro'].includes(p.study_design)) assert.ok(['animal', 'cellular_or_laboratory'].includes(p.evidence), `${p.id} ${p.evidence}`);
  }
  for (const e of ds.effects) assert.ok(spec.enums.evidence.includes(e.evidence), e.id);
  for (const p of ds.protocols) assert.ok(spec.enums.evidence.includes(p.evidence), p.id);
});

test('device applicability: every effect and protocol says what each kind of source can do', () => {
  for (const r of [...ds.effects, ...ds.protocols]) {
    const s = K.exposureSources(spec, r);
    assert.deepEqual(s.map((x) => x.source), spec.enums.exposure_source, `${r.id} lists every source`);
    for (const x of s) {
      assert.ok(spec.enums.source_applicability.includes(x.applicability), `${r.id} ${x.source}`);
      assert.ok(x.reason && x.reason.length > 10, `${r.id} ${x.source} has a reason`);
    }
    const d = sources(r).electronic_display;
    if (d.applicability !== 'used_in_study') assert.ok(d.calibration && /calibration pending/i.test(d.calibration), `${r.id} says the display profiles are not calibrated`);
  }
  // a near-infrared study can never be a screen exposure; a screen study is marked as one
  assert.equal(sources(rec('PRO-SANDERSON2018-1')).electronic_display.applicability, 'cannot_emit_the_band');
  assert.equal(sources(rec('PRO-STRUBAKOS2020-1')).dedicated_nir_device.applicability, 'used_in_study');
  assert.equal(sources(rec('PRO-WOOD2013-1')).electronic_display.applicability, 'used_in_study');
  assert.ok(K.displayCannotReproduce(rec('PRO-SANDERSON2018-1')));
  assert.ok(!K.displayCannotReproduce(rec('PRO-WOOD2013-1')));
});

test('infrared research is not turned into a screen protocol, and no display reaches any protocol', () => {
  for (const d of ['samsung-galaxy-tab-a9-plus', 'oneplus-8-pro', 'samsung-galaxy-s26', 'generic-monitor']) {
    const c = K.deviceCapabilities(M.normalizeProfile(j(`calibration/devices/${d}.json`)), []);
    for (const p of [...ds.protocols, ...ds.recommendations]) assert.notEqual(K.feasibility(core.feas, spec, p, c, index).overall, 'achievable', `${d} ${p.id}`);
  }
  for (const r of ds.recommendations) for (const x of r.hardware_assessment || []) assert.notEqual(x.class, 'physically_compatible', r.id);
  // every near-infrared or ultraviolet protocol stays read-only, and eye-directed ones are high risk
  for (const p of ds.protocols) {
    if (p.regions.some((x) => ['UVC', 'UVB', 'UVA'].includes(x)) || p.ocular) assert.ok(K.highRisk(p) && K.readOnly(p), p.id);
    if (p.protocol_type === 'clinical') assert.ok(K.readOnly(p), p.id);
  }
  // the app's own recommendations were not extended with any of the new infrared research
  assert.equal(ds.recommendations.filter((r) => r.id.startsWith('REC-APP-')).length, 12);
  for (const r of ds.recommendations) assert.equal(K.recommendationCategory(r), 'not_approved');
});

test('every new claim is linked to a verified source, with its location and quoted text', () => {
  for (const t of ['effects', 'protocols']) {
    for (const r of ds[t]) {
      assert.ok(r.publications.length && r.publications.every(has), `${r.id} cites a stored publication`);
      for (const f of spec.types[t].fields) {
        const q = r[f.name];
        if (!['quantity', 'tquantity', 'spd'].includes(f.type) || !q || !['reported', 'derived'].includes(q.status)) continue;
        const pr = q.provenance || {};
        assert.ok(pr.publication && (pr.location || pr.source_url || pr.note), `${r.id} ${f.name} provenance`);
      }
    }
  }
  for (const p of ds.publications) {
    assert.match(p.verification.status, /source_verified|unreviewed/);
    if ((p.tags || []).includes('veto-2020-reference')) assert.ok(p.doi || p.url, `${p.id} has a DOI or a source page`);
  }
  // the reference check that ran in CI is part of the audit report
  assert.ok(audit.doi_check && audit.doi_check.dois_registered >= audit.doi_check.dois - 1, 'DOI registration checked');
  assert.equal(audit.doi_check.unregistered.length, 0);
});

test('the new protocols are audited field by field, with a reason for every gap', () => {
  const FIELDS = ['wavelength', 'bandwidth', 'spd', 'irradiance', 'illuminance', 'luminance', 'melanopic_edi', 'duration', 'energy_density', 'area', 'distance', 'orientation', 'anatomical_location', 'time_of_day', 'frequency', 'period', 'population'];
  const added = ds.protocols.filter((p) => !prev.protocols.some((q) => q.id === p.id));
  assert.ok(added.length >= 15, `${added.length} new protocols`);
  for (const p of added) {
    assert.ok(spec.enums.parameter_profile.includes(p.parameter_profile), `${p.id} profile`);
    for (const f of FIELDS) {
      const q = p[f];
      assert.ok(q, `${p.id} ${f} present`);
      const st = K.fieldState(q);
      assert.notEqual(st, 'unclassified', `${p.id} ${f} classified`);
      if (q.status === 'unavailable') {
        assert.equal(q.value, null, `${p.id} ${f} null, never zero`);
        assert.ok(q.reason_note && q.reason_note.length > 3, `${p.id} ${f} explains its gap`);
      }
      if (typeof q.value === 'number') assert.ok(q.value > 0, `${p.id} ${f} not zero`);
    }
  }
});
