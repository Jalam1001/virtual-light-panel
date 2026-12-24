// Knowledge and protocol model (web/js/knowledge.js) with the real WASM core,
// on the SYNTHETIC fixtures in tests/fixtures/knowledge/. The rules below are
// stated independently of the code (from the v0.4.0 PRD); the last test also
// checks the model against expected.json, which the Android tests use too.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { wrap } from '../../web/js/core.js';
import * as K from '../../web/js/knowledge.js';
import * as M from '../../web/js/model.js';

const root = new URL('../../', import.meta.url);
const read = (p) => readFileSync(new URL(p, root), 'utf8');
const j = (p) => JSON.parse(read(p));
const { instance } = await WebAssembly.instantiate(readFileSync(new URL('web/core/vlp_core.wasm', root)), {});
const core = wrap(instance.exports);
const spec = K.prepareSpec(j('data/schemas/knowledge/spec.json'));
const FX = 'tests/fixtures/knowledge/';
const demo = K.validateText(spec, read(`${FX}knowledge.synthetic.json`), []);
const lib = K.storeResult([], demo.result);
const index = K.buildIndex(spec, lib);
const devs = M.importFile(read(`${FX}devices.synthetic.json`), 'devices.synthetic.json');
const dev = (id) => devs.profiles.find((p) => p.id === id) || M.normalizeProfile(j(`calibration/devices/${id}.json`));
const feas = (pid, rid) => K.feasibility(core.feas, spec, index.records.get(rid).rec, K.deviceCapabilities(dev(pid), devs.measurements), index);
const codes = (v) => [...new Set(v.errors.map((e) => e.code))].sort();

test('generated schemas, templates and field reference are current', () => {
  execFileSync(process.execPath, [new URL('scripts/make-kb-schemas.mjs', root).pathname, '--check']);
});

test('spec vocabularies match the Rust core: 7 evidence classes, 5 verification statuses, 9 regions', () => {
  const rs = read('core/src/evidence.rs');
  assert.equal(spec.enums.evidence.length, 7);
  assert.equal(spec.enums.verification.length, 5);
  for (const c of [...spec.enums.evidence, ...spec.enums.verification]) assert.match(rs, new RegExp(`"${c}"`), c);
  assert.equal(spec.regions.length, 9);
  for (const r of spec.regions) {
    assert.match(rs, new RegExp(`code: "${r.code}",\\s+name: "${r.name.replace(/[()]/g, '\\$&')}",\\s+min_nm: ${r.min_nm}(\\.0|_000\\.0)?,\\s+max_nm: [\\d_.]+,\\s+display_emits: ${r.display_emits}`), r.code);
  }
  assert.deepEqual(spec.builtin.objectives.map((o) => o.kind), ['prevention', 'optimization', 'therapeutic']);
  for (const code of Object.keys(j('data/schemas/knowledge/messages.json')).filter((k) => k !== 'about')) assert.match(read('web/js/knowledge.js'), new RegExp(`'${code}'`), code);
});

// v0.5.0: the bundled scientific library. These rules come from the PRDs
// (never fabricate, unknown stays unknown, protocols apart from guidance), not
// from the dataset builder.
const bundledLib = j('data/knowledge/library.json');
const devIds = ['generic-monitor', 'oneplus-8-pro', 'samsung-galaxy-s26', 'samsung-galaxy-tab-a9-plus'];
let bundled = [];
for (const f of bundledLib.datasets) {
  const v = K.validateText(spec, read(`data/knowledge/datasets/${f}`), bundled, devIds);
  assert.equal(v.ok, true, `${f}: ${JSON.stringify(v.errors.slice(0, 5))}`);
  bundled = K.storeResult(bundled, v.result);
}
const bIndex = K.buildIndex(spec, bundled);
const bRecords = () => bundled.flatMap((d) => spec.order.flatMap((t) => (d[t] || []).map((r) => ({ t, r }))));

test('the bundled library lists the light and biology dataset, which validates with no errors or warnings', () => {
  assert.equal(bundledLib.schema, K.LIBRARY_SCHEMA);
  assert.deepEqual(bundledLib.datasets, ['light-biology.json']);
  const v = K.validateText(spec, read('data/knowledge/datasets/light-biology.json'), [], devIds);
  assert.deepEqual([v.ok, v.errors, v.warnings], [true, [], []]);
  assert.equal(v.result.dataset.synthetic, false);
  const n = Object.fromEntries(spec.order.map((t) => [t, (v.result[t] || []).length]));
  for (const t of ['publications', 'researchers', 'effects', 'protocols', 'recommendations', 'targets', 'mechanisms', 'hardware']) assert.ok(n[t] > 0, t);
});

test('bundled records are genuine: no synthetic labels, and every publication can be traced to its source', () => {
  for (const { t, r } of bRecords()) {
    assert.notEqual(r.synthetic, true, r.id);
    assert.doesNotMatch(r.id, /-SYN-/);
    assert.ok(['source_verified', 'unreviewed'].includes(r.verification.status), `${r.id}: no record claims a scientific review that has not happened`);
    if (t === 'publications') {
      assert.ok(r.doi || r.url, `${r.id} has a DOI or a URL`);
      assert.match(r.verification.note, /Checked by fetching/, r.id);
    }
  }
});

test('bundled quantities: every value has a unit and provenance in a cited publication; unknown is null, never zero', () => {
  const pubIds = new Set(bundled.flatMap((d) => d.publications.map((p) => p.id)));
  let checked = 0;
  for (const { r } of bRecords()) {
    for (const [k, q] of Object.entries(r)) {
      if (!q || typeof q !== 'object' || Array.isArray(q) || !('status' in q) || k === 'verification') continue;
      if (q.status === 'unavailable') { assert.equal(q.value, null, `${r.id}.${k}`); continue; }
      checked++;
      assert.ok(q.provenance && pubIds.has(q.provenance.publication), `${r.id}.${k} provenance names a bundled publication`);
      if (q.status === 'derived') assert.ok(q.provenance.note, `${r.id}.${k} says how it was derived`);
      if (typeof q.value === 'number') assert.notEqual(q.value, 0, `${r.id}.${k}`);
    }
  }
  assert.ok(checked > 100, `${checked} quantities checked`);
});

test('bundled protocols are never guidance; no recommendation is shown as reviewed before a scientist approves it', () => {
  for (const id of K.search(bIndex, '', { types: ['protocols'] })) {
    const r = bIndex.records.get(id).rec;
    assert.equal('recommended' in r, false);
    assert.ok(['experimental', 'unverified', 'summary'].includes(K.protocolCategory(r)), `${id}: not shown as an established clinical protocol before review`);
  }
  for (const id of K.search(bIndex, '', { types: ['recommendations'] })) {
    const r = bIndex.records.get(id).rec;
    assert.equal(K.recommendationCategory(r), 'not_approved', id);
    assert.notEqual(r.status, 'approved', id);
    assert.ok(r.precautions.length > 0, id);
  }
  assert.deepEqual(K.modeLinks(bIndex, 'L.04').reviewedRecommendations, []);
});

test('bundled eye-targeted and ultraviolet records are high risk and never runnable', () => {
  const ids = K.search(bIndex, '', { types: ['protocols', 'recommendations'] });
  for (const id of ids) {
    const r = bIndex.records.get(id).rec;
    const uv = r.regions.some((x) => ['UVC', 'UVB', 'UVA'].includes(x));
    if (uv || r.ocular) assert.equal(K.highRisk(r), true, id);
  }
  for (const id of ['PRO-SHINHMAR2021-1', 'PRO-JIANG2022-1', 'PRO-LIU2014-1', 'REC-ICNIRP-UV', 'REC-RLRL-CAUTION']) assert.equal(K.highRisk(bIndex.records.get(id).rec), true, id);
});

test('bundled feasibility: uncalibrated devices never give a conclusion; UV and infrared are not achievable on any display', () => {
  for (const d of devIds) {
    const cap = K.deviceCapabilities(M.normalizeProfile(j(`calibration/devices/${d}.json`)), []);
    for (const id of K.search(bIndex, '', { types: ['protocols', 'recommendations'] })) {
      const r = bIndex.records.get(id).rec;
      const f = K.feasibility(core.feas, spec, r, cap, bIndex);
      assert.notEqual(f.overall, 'achievable', `${d} ${id}`);
      if (r.regions.every((x) => !['violet_blue', 'green', 'yellow_amber', 'red'].includes(x))) assert.equal(f.overall, 'not_achievable', `${d} ${id}`);
    }
  }
});

test('bundled real applications copy their parameters from one published protocol and every summary number is in the cited records', () => {
  const recs = K.search(bIndex, '', { types: ['recommendations'] }).map((id) => bIndex.records.get(id).rec).filter((r) => (r.tags || []).includes('application'));
  assert.equal(recs.length, 12);
  for (const r of recs) {
    assert.equal(r.status, 'proposed', r.id);
    assert.equal(r.ocular, false, r.id);
    assert.ok(r.hardware.length > 0 && r.precautions.length >= 2 && r.supporting_publications.length > 0, r.id);
    const m = /Parameters copied unchanged from (PRO-[A-Z0-9-]+)/.exec(r.notes || '');
    if (m) {
      const src = bIndex.records.get(m[1]).rec;
      for (const f of ['wavelength', 'irradiance', 'illuminance', 'duration', 'energy_density', 'distance']) {
        if (src[f] && src[f].status !== 'unavailable') assert.deepEqual(r[f], src[f], `${r.id} ${f}`);
        else assert.equal(r[f].status, 'unavailable', `${r.id} ${f}`);
      }
    } else {
      for (const f of ['wavelength', 'irradiance', 'illuminance', 'duration', 'energy_density', 'distance']) assert.equal(r[f].status, 'unavailable', `${r.id} ${f}`);
    }
    const cited = [...r.supporting_publications, ...r.supporting_protocols, ...r.supporting_effects].map((id) => JSON.stringify(bIndex.records.get(id).rec)).join(' ');
    for (const n of r.evidence_summary.match(/\d+(?:\.\d+)?/g) || []) assert.ok(cited.includes(n), `${r.id}: ${n} is not in the cited records`);
  }
});

test('the dataset file is what the builder makes from the extraction files', () => {
  const before = read('data/knowledge/datasets/light-biology.json');
  try { execFileSync('python3', ['-I', new URL('scripts/build-light-biology.py', root).pathname], { stdio: 'pipe' }); }
  catch (e) { if (e.code === 'ENOENT') return; throw e; }
  assert.equal(read('data/knowledge/datasets/light-biology.json'), before, 'light-biology.json changed: commit the rebuilt file');
});

test('the synthetic dataset imports, and every record is labelled synthetic', () => {
  assert.equal(demo.ok, true, JSON.stringify(demo.errors));
  assert.equal(demo.action, 'added');
  for (const id of index.order) {
    const r = index.records.get(id);
    if (r.dataset === 'builtin') { assert.equal(r.synthetic, false); continue; }
    assert.equal(r.synthetic, true, id);
    assert.match(id, /^[A-Z]+-SYN-/);
    assert.match(r.title, /^SYNTHETIC/);
    assert.equal(r.rec.doi ?? null, null);
    assert.equal(r.rec.pmid ?? null, null);
  }
});

test('unknown values stay unknown: a zero for an unavailable quantity is rejected', () => {
  const c = j(`${FX}invalid-cases.json`).cases.find((x) => x.name === 'zero stored for an unknown value');
  const v = K.validateIn(spec, c.dataset, lib);
  assert.equal(v.ok, false);
  assert.deepEqual(codes(v), ['E_Q_UNKNOWN_VALUE']);
  assert.equal(v.errors[0].detail, 'zero');
  assert.equal(K.canonicalRange(spec, { status: 'unavailable', value: null, unit: 'mW/cm2' }, 'irradiance'), null);
});

test('every invalid case is rejected with its own error', () => {
  const want = {
    'reported value without a unit': ['E_Q_UNIT'], 'reported value without provenance': ['E_Q_PROVENANCE'], 'unsupported unit': ['E_Q_UNIT'],
    'range low above high': ['E_Q_RANGE'], 'identifier used twice': ['E_DUP_ID'], 'identifier already used by another dataset': ['E_DUP_ID_LIBRARY'],
    'reference to a missing record': ['E_REF_MISSING'], 'reference to a record of the wrong kind': ['E_REF_TYPE'], 'value not in the allowed list': ['E_ENUM'],
    'synthetic record without labels': ['E_SYN_MARK'], 'synthetic record with a real identifier': ['E_SYN_IDENT'],
    'duplicate publication by DOI': ['E_DUP_DOI', 'E_SYN_IDENT'], 'genuine dataset holding a synthetic record': ['E_GENUINE_MARK', 'E_SYN_DATASET'],
    'protocol marked as a recommendation': ['E_PROTOCOL_RECOMMENDED'], 'approved recommendation without review': ['E_REC_APPROVAL'], 'not a dataset': ['E_SCHEMA'],
    // v0.5.1
    'not applicable given for a reported value': ['E_Q_REASON'], 'unknown reason': ['E_ENUM'], 'malformed uncertainty': ['E_Q_UNCERTAINTY'], 'bad source address': ['E_URL'],
    'physically compatible without a measurement': ['E_HW_CLAIM'], 'channel without a wavelength': ['E_REQUIRED'], 'empty channel list': ['E_EMPTY'], 'arm with an unknown role': ['E_ENUM', 'E_RANGE'],
    'spectral irradiance in an unsupported unit': ['E_Q_UNIT'], 'reference to a missing arm protocol': ['E_REF_MISSING'],
  };
  for (const c of j(`${FX}invalid-cases.json`).cases) {
    const v = K.validateIn(spec, c.dataset, lib);
    assert.equal(v.ok, false, c.name);
    assert.equal(v.result, null, c.name);
    if (want[c.name]) assert.deepEqual(codes(v), want[c.name], c.name);
  }
});

test('datasets are versioned: re-import is unchanged, an older or same-version change is refused, a patch applies once', () => {
  assert.equal(K.validateText(spec, read(`${FX}knowledge.synthetic.json`), lib).action, 'unchanged');
  const changed = j(`${FX}knowledge.synthetic.json`);
  changed.targets[0].description = 'SYNTHETIC changed';
  assert.deepEqual(codes(K.validateIn(spec, changed, lib)), ['E_VERSION_CONFLICT']);
  changed.dataset.version = '0.9.0';
  assert.deepEqual(codes(K.validateIn(spec, changed, lib)), ['E_VERSION_ORDER']);
  changed.dataset.version = '2.0.0';
  assert.equal(K.validateIn(spec, changed, lib).action, 'updated');
  const p = K.validateText(spec, read(`${FX}patch.synthetic.json`), lib);
  assert.equal(p.action, 'patched');
  assert.equal(p.result.dataset.version, '1.1.0');
  assert.equal(p.result.dataset.kind, 'full');
  assert.ok(!p.result.protocols.some((r) => r.id === 'PRO-SYN-NOAMOUNT'));
  assert.ok(p.result.publications.some((r) => r.id === 'PUB-SYN-E'));
  assert.equal(p.result.dataset.history.length, 1);
  assert.equal(K.validateText(spec, read(`${FX}patch.synthetic.json`), K.storeResult(lib, p.result)).ok, false);
  assert.equal(K.validateText(spec, read(`${FX}patch.synthetic.json`), []).errors[0].code, 'E_PATCH_BASE');
});

test('referential integrity across datasets, removal and backup round trip', () => {
  const second = K.validateText(spec, read(`${FX}second.synthetic.json`), lib);
  assert.equal(second.ok, true);
  assert.deepEqual(codes(K.validateText(spec, read(`${FX}second.synthetic.json`), [])), ['E_REF_MISSING']);
  const two = K.storeResult(lib, second.result);
  assert.equal(K.removeDataset(spec, two, 'synthetic-demo').ok, false);
  assert.equal(K.removeDataset(spec, two, 'synthetic-second').ok, true);
  const r = K.restore(spec, JSON.stringify(K.backup(two, '0.4.0', 'test')));
  assert.equal(r.ok, true);
  assert.equal(K.canonical(r.library), K.canonical(two));
  assert.equal(K.restore(spec, '{"schema":"other"}').ok, false);
});

test('a genuine dataset cannot refer to a synthetic record', () => {
  const g = { schema: K.DATASET_SCHEMA, dataset: { id: 'genuine-test', title: 'Test header only', version: '1.0.0', synthetic: false, created_at: '2026-12-23', provenance: { prepared_by: 'test' } },
    conditions: [{ id: 'CON-TESTREF', name: 'Test reference only', objectives: ['OBJ-SYN-SLEEP'], verification: { status: 'unreviewed' } }] };
  const v = K.validateIn(spec, g, lib);
  assert.deepEqual(codes(v), ['E_SYN_REF']);
  g.conditions[0].objectives = ['OBJ-THERAPEUTIC'];
  assert.equal(K.validateIn(spec, g, lib).ok, true);
});

test('search works offline over every text field, with filters, accents folded', () => {
  assert.deepEqual(K.search(index, 'synthetic res', { types: ['researchers'] }), ['RES-SYN-ONE', 'RES-SYN-TWO']);
  assert.deepEqual(K.search(index, 'SYNTHÉTIC amber'), ['PRO-SYN-AMBER']);
  assert.deepEqual(K.search(index, '', { mode: 'L.06' }), ['EFF-SYN-RED', 'PRO-SYN-RED', 'REC-SYN-APPROVED']);
  assert.deepEqual(K.search(index, '', { synthetic: false }), ['OBJ-PREVENTION', 'OBJ-OPTIMIZATION', 'OBJ-THERAPEUTIC'].sort((a, b) => index.records.get(a).title.toLowerCase().localeCompare(index.records.get(b).title.toLowerCase())));
  assert.deepEqual(K.search(index, 'zzz'), []);
});

test('relationships run both ways and the graph links wavelengths to regions', () => {
  const rel = K.related(index, 'PUB-SYN-A');
  assert.ok(rel.some((r) => r.dir === 'out' && r.rel === 'researchers' && r.id === 'RES-SYN-ONE'));
  assert.ok(rel.some((r) => r.dir === 'in' && r.rel === 'publications' && r.id === 'EFF-SYN-RED'));
  assert.ok(K.related(index, 'WL-630').some((r) => r.rel === 'in_region' && r.id === 'REG-red'));
  // Wavelength → target → effect → objective → protocol → hardware → evidence, as in PRD section 3.
  const g = K.graph(index, 'WL-630', 2);
  const ids = g.nodes.map((n) => n.id);
  for (const id of ['REG-red', 'EFF-SYN-RED', 'PRO-SYN-RED', 'PUB-SYN-A', 'TGT-SYN-SKIN', 'OBJ-THERAPEUTIC', 'HW-SYN-DISPLAY']) assert.ok(ids.includes(id), id);
  const only = K.graph(index, 'EFF-SYN-RED', 2, ['publications']);
  assert.ok(only.nodes.every((n) => n.id === 'EFF-SYN-RED' || n.kind === 'publications'));
  assert.ok(K.graph(index, 'REG-red', 3).nodes.length <= K.GRAPH_MAX_NODES);
});

test('protocols stay apart from recommendations; only an approved, reviewed recommendation is guidance', () => {
  assert.equal(K.protocolCategory(index.records.get('PRO-SYN-RED').rec), 'experimental');
  assert.equal(K.protocolCategory(index.records.get('PRO-SYN-HIGH').rec), 'clinical');
  assert.equal(K.protocolCategory(index.records.get('PRO-SYN-AMBER').rec), 'unverified');
  assert.equal(K.protocolCategory(index.records.get('PRO-SYN-NOAMOUNT').rec), 'unverified');
  assert.equal(K.recommendationCategory(index.records.get('REC-SYN-DRAFT').rec), 'not_approved');
  assert.equal(K.recommendationCategory(index.records.get('REC-SYN-APPROVED').rec), 'reviewed');
  assert.equal(K.highRisk(index.records.get('PRO-SYN-OCULAR').rec), true);
  assert.equal(K.highRisk(index.records.get('PRO-SYN-UVB').rec), true);
  assert.deepEqual(K.modeLinks(index, 'L.06').reviewedRecommendations, ['REC-SYN-APPROVED']);
});

test('feasibility on the validated synthetic panel (worked out by hand)', () => {
  // Panel: peaks 450/530/630 nm; 0.08 mW/cm2 most (0.8 W/m2 at 5 cm); 150 × 100 mm = 150 cm2; measured at 5 and 10 cm.
  const red = feas('synthetic-validated-panel', 'PRO-SYN-RED');
  assert.equal(red.overall, 'achievable');
  assert.equal(red.synthetic, true);
  assert.equal(red.rows.find((r) => r.kind === 'distance').lo, 10); // 100 mm
  assert.equal(red.rows.find((r) => r.kind === 'duration').lo, 600); // 10 min
  assert.equal(feas('synthetic-validated-panel', 'PRO-SYN-AREA').overall, 'partial'); // 2000 cm2 > 150 cm2
  // 50 mW/cm2 needed, 0.08 available: a longer duration does not make up for it.
  const high = feas('synthetic-validated-panel', 'PRO-SYN-HIGH');
  assert.equal(high.overall, 'not_achievable');
  assert.equal(high.rows.find((r) => r.kind === 'energy_density').outcome, K.OUTCOME.notMet);
  // 30 mJ/cm2 over 1000 s = 0.03 mW/cm2, under 0.08: achievable.
  const der = feas('synthetic-validated-panel', 'PRO-SYN-DERIVED');
  assert.equal(der.overall, 'achievable');
  assert.ok(Math.abs(der.rows.find((r) => r.kind === 'irradiance').lo - 0.03) < 1e-12);
  assert.equal(feas('synthetic-validated-panel', 'PRO-SYN-AMBER').overall, 'not_achievable'); // no peak in 590–610 nm
  assert.equal(feas('synthetic-validated-panel', 'PRO-SYN-NOAMOUNT').overall, 'insufficient');
  const uv = feas('synthetic-validated-panel', 'PRO-SYN-UVB');
  assert.equal(uv.overall, 'not_achievable');
  assert.ok(uv.hardware.some((h) => /UVB/.test(h)));
});

test('missing or unvalidated measurements never give a feasibility conclusion', () => {
  for (const pid of ['synthetic-unvalidated-panel', 'oneplus-8-pro', 'samsung-galaxy-tab-a9-plus', 'samsung-galaxy-s26', 'generic-monitor']) {
    for (const id of K.search(index, '', { types: ['protocols'] })) {
      const f = feas(pid, id);
      const physical = f.rows.some((r) => r.outcome === K.OUTCOME.notPhysical);
      assert.equal(f.overall, physical ? 'not_achievable' : 'insufficient', `${pid} ${id}`);
      if (!physical) assert.ok(f.missing.length > 0, `${pid} ${id}`);
    }
  }
});

test('references keep their provenance; exports name synthetic records as such', () => {
  const bib = K.exportReferences(index, ['PUB-SYN-A'], 'bibtex');
  assert.match(bib, /@article\{PUB-SYN-A,/);
  assert.match(bib, /note = \{SYNTHETIC test record, not a real publication\}/);
  const csl = JSON.parse(K.exportReferences(index, ['PUB-SYN-A'], 'csl'));
  assert.equal(csl[0].URL, 'https://example.org/synthetic/publication-a');
  assert.match(K.exportReferences(index, ['PUB-SYN-A'], 'ris'), /N1 {2}- SYNTHETIC/);
  assert.deepEqual(K.publicationLinks({ doi: '10.1000/x', pmid: '123', url: 'https://example.org/a' }).map((l) => l.url), ['https://doi.org/10.1000/x', 'https://pubmed.ncbi.nlm.nih.gov/123/', 'https://example.org/a']);
  assert.equal(K.deepLink('PUB-SYN-A'), 'https://jalam1001.github.io/virtual-light-panel/#kb/PUB-SYN-A');
  assert.match(K.summaryMarkdown(index, 'EFF-SYN-RED'), /\*\*SYNTHETIC test record\. Not scientific evidence\.\*\*/);
});

test('the model gives exactly expected.json (the file the Android app is checked against)', () => {
  const before = read(`${FX}expected.json`);
  const beforeBundled = read(`${FX}bundled-expected.json`);
  execFileSync(process.execPath, [new URL('scripts/knowledge-expectations.mjs', root).pathname]);
  assert.equal(read(`${FX}expected.json`), before, 'expected.json changed: commit the regenerated file');
  assert.equal(read(`${FX}bundled-expected.json`), beforeBundled, 'bundled-expected.json changed: commit the regenerated file');
});
