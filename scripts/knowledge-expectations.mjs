// Writes tests/fixtures/knowledge/expected.json from the web model
// (web/js/knowledge.js) and the WASM core, on the SYNTHETIC knowledge
// fixtures. The Android unit tests check Knowledge.kt against this file, so
// both apps validate, find, relate and compare records identically.
//   bash scripts/build-web.sh && node scripts/knowledge-expectations.mjs
import { readFileSync, writeFileSync } from 'node:fs';
import { wrap } from '../web/js/core.js';
import * as K from '../web/js/knowledge.js';
import * as M from '../web/js/model.js';

const root = new URL('../', import.meta.url);
const read = (p) => readFileSync(new URL(p, root), 'utf8');
const { instance } = await WebAssembly.instantiate(readFileSync(new URL('web/core/vlp_core.wasm', root)), {});
const core = wrap(instance.exports);
const spec = K.prepareSpec(JSON.parse(read('data/schemas/knowledge/spec.json')));
const FX = 'tests/fixtures/knowledge/';
const brief = (v) => ({ ok: v.ok, action: v.action, errors: v.errors, warnings: v.warnings });

const out = { about: 'Written by scripts/knowledge-expectations.mjs from web/js/knowledge.js and the WASM core. Do not edit.' };
const demo = K.validateText(spec, read(`${FX}knowledge.synthetic.json`), []);
let lib = K.storeResult([], demo.result);
const patch = K.validateText(spec, read(`${FX}patch.synthetic.json`), lib);
const second = K.validateText(spec, read(`${FX}second.synthetic.json`), lib);
const again = K.validateText(spec, read(`${FX}knowledge.synthetic.json`), lib);
const patchTwice = K.validateText(spec, read(`${FX}patch.synthetic.json`), K.storeResult(lib, patch.result));
out.validation = {
  demo: brief(demo), patch: brief(patch), second: brief(second), reimport: brief(again), patch_twice: brief(patchTwice),
  patched_counts: Object.fromEntries(spec.order.map((t) => [t, (patch.result[t] || []).length])),
  patched_version: patch.result.dataset.version,
  templates: Object.fromEntries(['dataset', 'patch', ...spec.order].map((t) => [t, [...new Set(K.validateText(spec, read(`data/templates/${t}.template.json`), []).errors.map((e) => e.code))]])),
  invalid: JSON.parse(read(`${FX}invalid-cases.json`)).cases.map((c) => ({ name: c.name, ...brief(K.validateIn(spec, c.dataset, lib)) })),
  not_json: brief(K.validateText(spec, '{ not json', lib)),
};
// Removing the first dataset is refused while the second refers to it.
const libTwo = K.storeResult(lib, second.result);
out.validation.remove_refused = K.removeDataset(spec, libTwo, 'synthetic-demo').errors;
out.validation.remove_ok = K.removeDataset(spec, libTwo, 'synthetic-second').ok;
// Backup and restore round trip.
const restored = K.restore(spec, JSON.stringify(K.backup(libTwo, '0.4.0', 'test')));
out.validation.restore = { ok: restored.ok, datasets: restored.library.map((d) => `${d.dataset.id}@${d.dataset.version}`), same: K.canonical(restored.library) === K.canonical(libTwo) };

const index = K.buildIndex(spec, libTwo);
out.index = { order: index.order, edges: index.edges.length };
const queries = [
  ['', {}], ['red', {}], ['synthetic res', {}], ['SYNTHÉTIC   protocol amber', {}], ['nothing-matches-this', {}],
  ['', { types: ['protocols'] }], ['', { region: 'red' }], ['', { evidence: 'animal' }], ['', { verification: 'source_verified' }],
  ['', { objective: 'OBJ-OPTIMIZATION' }], ['', { mode: 'L.04' }], ['', { system: 'skin' }], ['', { synthetic: false }], ['2001', { types: ['publications'] }],
];
out.search = queries.map(([q, f]) => ({ q, f, ids: K.search(index, q, f) }));
const relIds = ['PUB-SYN-A', 'EFF-SYN-RED', 'REG-red', 'WL-630', 'OBJ-THERAPEUTIC', 'HW-SYN-DISPLAY', 'DEV-synthetic-validated-panel', 'WL-460-490'];
out.related = Object.fromEntries(relIds.map((id) => [id, K.related(index, id)]));
out.nodes = Object.fromEntries(relIds.map((id) => [id, K.nodeInfo(index, id)]));
const graphs = [['EFF-SYN-RED', 1, null], ['EFF-SYN-RED', 2, null], ['REG-red', 2, ['light', 'protocols']], ['PUB-SYN-C', 2, ['publications', 'researchers']], ['REG-UVB', 1, null]];
out.graph = graphs.map(([c, d, g]) => { const r = K.graph(index, c, d, g); return { center: c, depth: d, groups: g, nodes: r.nodes.map((n) => [n.id, n.distance]), edges: r.edges.map((e) => [e.from, e.rel, e.to]), truncated: r.truncated }; });
out.regions = Object.fromEntries(spec.regions.map((r) => [r.code, K.regionSummary(index, r.code)]));
out.modes = Object.fromEntries(spec.enums.mode.map((m) => [m, K.modeLinks(index, m)]));
out.categories = Object.fromEntries(index.order.filter((id) => ['protocols', 'recommendations'].includes(index.records.get(id).type)).map((id) => {
  const r = index.records.get(id);
  return [id, { category: r.type === 'protocols' ? K.protocolCategory(r.rec) : K.recommendationCategory(r.rec), high_risk: K.highRisk(r.rec) }];
}));

const devs = M.importFile(read(`${FX}devices.synthetic.json`), 'devices.synthetic.json');
const real = ['oneplus-8-pro', 'samsung-galaxy-tab-a9-plus'].map((f) => M.normalizeProfile(JSON.parse(read(`calibration/devices/${f}.json`))));
out.feasibility = {};
for (const p of [...devs.profiles, ...real]) {
  const cap = K.deviceCapabilities(p, devs.measurements);
  const res = {};
  for (const id of K.search(index, '', { types: ['protocols', 'recommendations'] })) {
    const f = K.feasibility(core.feas, spec, index.records.get(id).rec, cap, index);
    res[id] = { overall: f.overall, rows: f.rows.map((x) => ({ kind: x.kind, outcome: x.outcome, lo: x.lo, hi: x.hi })), missing: f.missing, hardware: f.hardware.length, synthetic: f.synthetic };
  }
  out.feasibility[p.id] = { capabilities: cap, results: res };
}
const pubs = K.search(index, '', { types: ['publications'] });
out.exports = { bibtex: K.exportReferences(index, pubs, 'bibtex'), ris: K.exportReferences(index, pubs, 'ris'), text: K.exportReferences(index, pubs, 'text'), csl: JSON.parse(K.exportReferences(index, pubs, 'csl')) };
out.summaries = Object.fromEntries(['EFF-SYN-RED', 'PUB-SYN-A', 'PRO-SYN-RED'].map((id) => [id, K.summaryMarkdown(index, id)]));
out.links = { deep: K.deepLink('PUB-SYN-A') };
writeFileSync(new URL(`${FX}expected.json`, root), `${JSON.stringify(out, null, 1)}\n`);
console.log(`wrote ${FX}expected.json`);

// v0.5.0: the bundled scientific library (data/knowledge/library.json), so that
// the Android model is checked against the web model on the real records too.
{
  const libFile = JSON.parse(read('data/knowledge/library.json'));
  const devIds = ['generic-monitor', 'oneplus-8-pro', 'samsung-galaxy-s26', 'samsung-galaxy-tab-a9-plus'];
  let bl = [];
  const b = { about: 'Written by scripts/knowledge-expectations.mjs from web/js/knowledge.js and the WASM core on the bundled library. Do not edit.', datasets: [] };
  for (const f of libFile.datasets) {
    const v = K.validateText(spec, read(`data/knowledge/datasets/${f}`), bl, devIds);
    b.datasets.push({ file: f, ...brief(v) });
    if (v.ok) bl = K.storeResult(bl, v.result);
  }
  const bi = K.buildIndex(spec, bl);
  b.index = { order: bi.order, edges: bi.edges.length };
  const bq = [['', {}], ['melatonin', {}], ['670 nm', {}], ['migraine green', {}], ['ultraviolet', {}], ['', { types: ['protocols'] }], ['', { types: ['recommendations'] }],
    ['', { region: 'red' }], ['', { region: 'UVB' }], ['', { evidence: 'established_clinical_or_guideline' }], ['', { verification: 'source_verified' }], ['', { objective: 'OBJ-THERAPEUTIC' }],
    ['', { mode: 'L.05' }], ['', { system: 'skin' }], ['jeffery', { types: ['researchers'] }]];
  b.search = bq.map(([q, f]) => ({ q, f, ids: K.search(bi, q, f) }));
  const brel = ['PUB-BROWN2022', 'PUB-SHINHMAR2021', 'EFF-MARTIN2021CEPH-1', 'REG-green', 'RES-JEFFERY', 'HW-DISPLAY-TAB-A9-PLUS', 'DEV-oneplus-8-pro', 'REC-MEL-EVENING', 'MEC-CCO-PHOTOACCEPTOR'];
  b.related = Object.fromEntries(brel.map((id) => [id, K.related(bi, id)]));
  b.nodes = Object.fromEntries(brel.map((id) => [id, K.nodeInfo(bi, id)]));
  const bg = [['PUB-BROWN2022', 1, null], ['REG-red', 2, null], ['RES-JEFFERY', 2, ['publications', 'researchers']], ['MEC-CCO-PHOTOACCEPTOR', 2, null], ['REG-UVC', 1, null]];
  b.graph = bg.map(([c, d, g]) => { const r = K.graph(bi, c, d, g); return { center: c, depth: d, groups: g, nodes: r.nodes.map((n) => [n.id, n.distance]), edges: r.edges.map((e) => [e.from, e.rel, e.to]), truncated: r.truncated }; });
  b.regions = Object.fromEntries(spec.regions.map((r) => [r.code, K.regionSummary(bi, r.code)]));
  b.modes = Object.fromEntries(spec.enums.mode.map((m) => [m, K.modeLinks(bi, m)]));
  b.categories = Object.fromEntries(bi.order.filter((id) => ['protocols', 'recommendations'].includes(bi.records.get(id).type)).map((id) => {
    const r = bi.records.get(id);
    return [id, { category: r.type === 'protocols' ? K.protocolCategory(r.rec) : K.recommendationCategory(r.rec), high_risk: K.highRisk(r.rec) }];
  }));
  b.feasibility = {};
  for (const d of devIds) {
    const p = M.normalizeProfile(JSON.parse(read(`calibration/devices/${d}.json`)));
    const cap = K.deviceCapabilities(p, []);
    const res = {};
    for (const id of K.search(bi, '', { types: ['protocols', 'recommendations'] })) {
      const f = K.feasibility(core.feas, spec, bi.records.get(id).rec, cap, bi);
      res[id] = { overall: f.overall, rows: f.rows.map((x) => ({ kind: x.kind, outcome: x.outcome, lo: x.lo, hi: x.hi })), missing: f.missing, hardware: f.hardware.length, synthetic: f.synthetic };
    }
    b.feasibility[p.id] = { results: res };
  }
  const bp = K.search(bi, '', { types: ['publications'] });
  b.exports = { bibtex: K.exportReferences(bi, bp, 'bibtex'), ris: K.exportReferences(bi, bp, 'ris'), text: K.exportReferences(bi, bp, 'text'), csl: JSON.parse(K.exportReferences(bi, bp, 'csl')) };
  b.summaries = Object.fromEntries(['PUB-BROWN2022', 'EFF-POWNER2024-1', 'PRO-ZADIK2019-1', 'REC-MEL-EVENING', 'RES-HAMBLIN'].map((id) => [id, K.summaryMarkdown(bi, id)]));
  writeFileSync(new URL(`${FX}bundled-expected.json`, root), `${JSON.stringify(b, null, 1)}\n`);
  console.log(`wrote ${FX}bundled-expected.json`);
}
