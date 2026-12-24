// Knowledge Base and Protocols sections (v0.4.0): browser, spectrum navigator,
// graph, dataset management, protocol explorer, comparison and device
// feasibility. The rules live in knowledge.js; this file only draws them.
// Nothing here starts a light session: records are for reading.
import * as K from './knowledge.js';
import * as M from './model.js';
import { __test as cal } from './calibration.js';

const $ = (s) => document.querySelector(s);
const el = (tag, props = {}, ...kids) => {
  const n = Object.assign(document.createElement(tag), props);
  kids.forEach((k) => n.append(k));
  return n;
};
const opt = (value, text) => el('option', { value, textContent: text });
const human = (s) => String(s || '').replace(/_/g, ' ');
const SVGNS = 'http://www.w3.org/2000/svg';

let spec = null; let messages = {}; let core = null; let store = null; let appVersion = ''; let onChange = () => {};
let bundled = []; let imported = []; let index = null;
let selected = null; let graphCenter = null; let regionSel = null;
let typeFilter = null; let compareIds = []; let extraDevices = { profiles: [], measurements: [] };
let pending = null;

const label = (id) => { const n = K.nodeInfo(index, id); return n ? n.title : id; };
const syntheticLoaded = () => imported.some((d) => d.dataset.synthetic);

const VER_LABEL = { unreviewed: 'Unreviewed', source_verified: 'Source verified', scientifically_reviewed: 'Scientifically reviewed', approved_for_guidance: 'Approved for practical guidance', superseded_or_withdrawn: 'Superseded or withdrawn' };
const EVI_LABEL = {
  established_clinical_or_guideline: 'Established clinical application or authoritative guideline', systematic_review_human: 'Systematic review or meta-analysis of human studies',
  controlled_human: 'Controlled human study', preliminary_or_observational_human: 'Preliminary or observational human study', animal: 'Animal study',
  cellular_or_laboratory: 'Cellular or laboratory study', hypothesis_or_theoretical: 'Hypothesis or theoretical proposal',
};
const CAT_LABEL = { clinical: 'Established clinical protocol', experimental: 'Published experimental conditions', unverified: 'Unverified or incomplete', summary: 'Study-level summary (not a protocol)', reviewed: 'Reviewed practical recommendation', not_approved: 'Not approved as guidance' };
const OVERALL_LABEL = { achievable: 'Physically achievable based on validated measurements', partial: 'Partially achievable', not_achievable: 'Not achievable with the selected device', insufficient: 'Insufficient measurement data' };
const OUTCOME_LABEL = ['Met', 'Not met', 'Not possible with a display', 'No device measurement', 'Measured but not validated', 'Not reported by the protocol', 'Protocol incomplete', 'Needs expert spectral comparison'];

export async function initKnowledge(ctx) {
  ({ core, store, appVersion } = ctx);
  onChange = ctx.onChange || onChange;
  spec = K.prepareSpec(await (await fetch('data/sci/schemas/knowledge/spec.json')).json());
  try { messages = await (await fetch('data/sci/schemas/knowledge/messages.json')).json(); } catch { messages = {}; }
  bundled = [];
  try {
    const libFile = await (await fetch('data/sci/knowledge/library.json')).json();
    for (const f of libFile.datasets || []) {
      const ds = await (await fetch(`data/sci/knowledge/datasets/${f}`)).json();
      const v = K.validateIn(spec, ds, bundled);
      if (v.ok) bundled = K.storeResult(bundled, v.result);
    }
  } catch { /* no bundled datasets */ }
  // Imported datasets are revalidated on start, in order; any that fail are kept aside, not used.
  imported = [];
  for (const ds of store.knowledge()) {
    const v = K.validateIn(spec, ds, [...bundled, ...imported]);
    if (v.ok) imported = K.storeResult(imported, v.result);
  }
  rebuild();
  wire();
  renderTemplates();
  openFromHash();
  window.addEventListener('hashchange', openFromHash);
  window.addEventListener('vlp:profiles', () => { renderFeasibility(); refreshDetail(); });
}

function rebuild() {
  index = K.buildIndex(spec, [...bundled, ...imported]);
  renderAllKb();
  onChange();
}

function save() {
  if (!store.saveKnowledge(imported)) $('#kb-report').replaceChildren(el('div', { className: 'warn small', textContent: 'Could not save: this browser\'s storage is full.' }));
}

/** For the Light Panel: what the knowledge base links to a mode. */
export function modeKnowledge(mode) {
  if (!index) return null;
  const m = K.modeLinks(index, mode);
  return {
    all: m.all, reviewed: m.reviewedRecommendations.length, synthetic: m.all.some((id) => index.records.get(id).synthetic),
    open: () => { setFilters({ mode }); showTab('knowledge', 'browse'); },
  };
}

function showTab(tab, sub) {
  const t = document.querySelector(`.tabs button[data-tab="${tab}"]`);
  if (t) t.click();
  const b = document.querySelector(`#tab-${tab} .subtabs button[data-sub="${sub}"]`);
  if (b) b.click();
}

function openFromHash() {
  const m = /^#kb\/(.+)$/.exec(location.hash);
  if (!m) return;
  const id = decodeURIComponent(m[1]);
  if (index.records.has(id)) { showTab('knowledge', 'browse'); openRecord(id); }
  else { showTab('knowledge', 'browse'); $('#kb-detail').hidden = false; $('#kb-detail').replaceChildren(el('h2', { textContent: id }), el('p', { textContent: 'This record is not in the datasets on this device. Import the dataset that holds it (Knowledge Base, Data).' })); }
}

// ---------- wiring ----------

function wire() {
  const sel = (id, first, items) => { const n = $(id); n.replaceChildren(opt('', first), ...items.map(([v, t]) => opt(v, t))); n.addEventListener('change', () => { renderBrowse(); renderProtocols(); }); };
  sel('#kb-region', 'All spectral regions', spec.regions.map((r) => [r.code, r.name]));
  sel('#kb-system', 'All biological systems', spec.enums.system.map((s) => [s, human(s)]));
  sel('#kb-objective', 'All health objectives', []);
  sel('#kb-evidence', 'All evidence classes', spec.enums.evidence.map((e) => [e, EVI_LABEL[e]]));
  sel('#kb-verification', 'All verification statuses', spec.enums.verification.map((v) => [v, VER_LABEL[v]]));
  sel('#kb-mode', 'All lighting modes', spec.enums.mode.map((m) => [m, m]));
  sel('#p-region', 'All spectral regions', spec.regions.map((r) => [r.code, r.name]));
  sel('#p-objective', 'All health objectives', []);
  sel('#p-evidence', 'All evidence classes', spec.enums.evidence.map((e) => [e, EVI_LABEL[e]]));
  $('#p-category').addEventListener('change', renderProtocols);
  $('#kb-q').addEventListener('input', renderBrowse);
  const by = [['', 'Everything'], ['effects', 'Physiological effects'], ['publications', 'Publications'], ['researchers', 'Researchers'], ['targets', 'Biological targets'], ['objectives', 'Health objectives'], ['mechanisms', 'Mechanisms'], ['conditions', 'Conditions'], ['hardware', 'Hardware'], ['contraindications', 'Contraindications']];
  $('#kb-by').replaceChildren(...by.map(([t, name]) => {
    const b = el('button', { textContent: name, type: 'button' });
    b.dataset.type = t;
    b.setAttribute('aria-pressed', String((typeFilter || '') === t));
    b.addEventListener('click', () => { typeFilter = t || null; renderBrowse(); });
    return b;
  }));
  $('#g-center').addEventListener('change', () => { graphCenter = $('#g-center').value; renderGraph(); });
  $('#g-depth').addEventListener('change', renderGraph);
  $('#g-groups').replaceChildren(...K.GRAPH_GROUPS.map(([g]) => {
    const b = el('button', { textContent: human(g), type: 'button' });
    b.dataset.group = g;
    b.setAttribute('aria-pressed', 'true');
    b.addEventListener('click', () => { b.setAttribute('aria-pressed', String(b.getAttribute('aria-pressed') !== 'true')); renderGraph(); });
    return b;
  }));
  $('#kb-file').addEventListener('change', async (e) => { const f = e.target.files[0]; if (f) checkImport(await f.text(), f.name); e.target.value = ''; });
  $('#kb-restore-btn').addEventListener('click', () => $('#kb-restore').click());
  $('#kb-restore').addEventListener('change', async (e) => { const f = e.target.files[0]; if (f) restoreBackup(await f.text()); e.target.value = ''; });
  $('#kb-backup').addEventListener('click', () => download(`vlp-knowledge-backup-${stamp()}.json`, JSON.stringify(K.backup(imported, appVersion, 'web'), null, 2)));
  $('#kb-load-demo').addEventListener('click', loadDemo);
  $('#kb-remove-demo').addEventListener('click', removeDemo);
  $('#f-device').addEventListener('change', renderFeasibility);
  $('#f-protocol').addEventListener('change', renderFeasibility);
  $('#f-load-devices').addEventListener('click', loadSyntheticDevices);
  document.querySelectorAll('#tab-knowledge .subtabs button, #tab-protocols .subtabs button').forEach((b) => b.addEventListener('click', () => setTimeout(renderAllKb, 0)));
}

function setFilters(f) {
  $('#kb-q').value = f.q || '';
  for (const [id, k] of [['#kb-region', 'region'], ['#kb-system', 'system'], ['#kb-objective', 'objective'], ['#kb-evidence', 'evidence'], ['#kb-verification', 'verification'], ['#kb-mode', 'mode']]) $(id).value = f[k] || '';
  typeFilter = f.type || null;
  renderBrowse();
}

const NOT_REVIEWED = 'Records are checked against their sources but have not had a scientific review yet, so no recommendation is shown as guidance.';
/** Genuine records that a scientist has reviewed (verification scientifically_reviewed or approved_for_guidance). */
function reviewedCount() {
  return index.order.filter((id) => { const r = index.records.get(id); return !r.synthetic && r.dataset !== K.BUILTIN_DATASET && ['scientifically_reviewed', 'approved_for_guidance'].includes(r.rec.verification && r.rec.verification.status); }).length;
}

function renderAllKb() {
  const n = index.order.length - spec.builtin.objectives.length;
  const real = index.order.filter((id) => !index.records.get(id).synthetic && index.records.get(id).dataset !== K.BUILTIN_DATASET).length;
  const genuineSets = [...bundled, ...imported].filter((d) => !d.dataset.synthetic).length;
  const none = 'No scientific datasets are installed yet. The reviewed datasets will be supplied separately; until then the browser holds only the three principal health objectives. You can import a dataset, or load SYNTHETIC test data to try the tools (Data).';
  $('#kb-banner').textContent = genuineSets === 0
    ? (n === 0 ? none : `No scientific datasets are installed yet. ${n} SYNTHETIC test records are loaded for trying the tools.`)
    : `${real} scientific record${real === 1 ? '' : 's'} from ${genuineSets} dataset${genuineSets === 1 ? '' : 's'}${syntheticLoaded() ? `, plus ${n - real} SYNTHETIC test records` : ''}. Search, filters and links work offline.${reviewedCount() ? '' : ' ' + NOT_REVIEWED}`;
  $('#kb-synthetic').hidden = !syntheticLoaded();
  const objs = K.search(index, '', { types: ['objectives'] }).map((id) => [id, label(id)]);
  for (const id of ['#kb-objective', '#p-objective']) {
    const n2 = $(id); const keep = n2.value;
    n2.replaceChildren(opt('', 'All health objectives'), ...objs.map(([v, t]) => opt(v, t)));
    n2.value = objs.some(([v]) => v === keep) ? keep : '';
  }
  renderBrowse();
  renderSpectrum();
  renderGraphCenters();
  renderGraph();
  renderDatasets();
  renderProtocols();
  renderRecommendations();
  renderCompare();
  renderFeasibilitySelects();
  renderFeasibility();
}

// ---------- badges ----------

function badges(r) {
  const out = [el('span', { className: 'badge', textContent: spec.types[r.type].label })];
  if (r.synthetic) out.push(el('span', { className: 'badge synthetic', textContent: 'SYNTHETIC' }));
  const rec = r.rec;
  if (rec.evidence) out.push(el('span', { className: 'badge', textContent: EVI_LABEL[rec.evidence] || rec.evidence, title: 'Evidence classification: the kind of study. It does not by itself mean a treatment works.' }));
  if (r.dataset !== K.BUILTIN_DATASET) {
    const v = rec.verification && rec.verification.status;
    out.push(el('span', { className: `badge ver-${v}`, textContent: VER_LABEL[v] || v }));
  }
  if (r.type === 'protocols') out.push(el('span', { className: `badge cat-${K.protocolCategory(rec)}`, textContent: CAT_LABEL[K.protocolCategory(rec)] }));
  if (r.type === 'recommendations') out.push(el('span', { className: `badge cat-${K.recommendationCategory(rec)}`, textContent: CAT_LABEL[K.recommendationCategory(rec)] }));
  if ((r.type === 'protocols' || r.type === 'recommendations') && K.highRisk(rec)) out.push(el('span', { className: 'badge pending', textContent: 'High risk: never run from the app' }));
  return out;
}

function item(id, extra) {
  const r = index.records.get(id);
  const b = el('button', { textContent: 'Open', type: 'button' });
  b.addEventListener('click', () => openRecord(id));
  const li = el('li', {}, el('div', { className: 'grow' }, el('div', { className: 't', textContent: r.title }), el('div', { className: 'm' }, `${id} · `, ...badges(r).flatMap((x) => [x, ' ']))), ...(extra ? [extra] : []), b);
  li.dataset.record = id;
  return li;
}

// ---------- browse ----------

function filters() {
  return {
    types: typeFilter ? [typeFilter] : [], region: $('#kb-region').value || null, system: $('#kb-system').value || null, objective: $('#kb-objective').value || null,
    evidence: $('#kb-evidence').value || null, verification: $('#kb-verification').value || null, mode: $('#kb-mode').value || null,
  };
}

function renderBrowse() {
  document.querySelectorAll('#kb-by button').forEach((b) => b.setAttribute('aria-pressed', String((typeFilter || '') === b.dataset.type)));
  const ids = K.search(index, $('#kb-q').value, filters());
  $('#kb-count').textContent = `${ids.length} record${ids.length === 1 ? '' : 's'}${ids.length > 200 ? ' (first 200 shown; narrow the search)' : ''}.`;
  $('#kb-items').replaceChildren(...ids.slice(0, 200).map((id) => item(id)));
}

/** Where a value comes from, as text (publication, place, note, derivation). */
function provText(v) {
  const p = v && v.provenance;
  if (!p || typeof p !== 'object') return '';
  return [p.publication ? label(p.publication) : null, p.location, p.derivation ? `derived: ${p.derivation}` : null, p.note].filter(Boolean).join(', ');
}

/** v0.5.1: a quantity cell with its state (Reported, Derived, Not reported, Source inaccessible, Not applicable, Conflicting), value, notation, reason and source. */
function quantityCell(v) {
  const st = K.fieldState(v);
  const td = el('td');
  td.dataset.state = st;
  td.append(el('span', { className: `badge state state-${st}`, textContent: K.FIELD_STATE_LABEL[st] }), ' ');
  const text = K.describeQuantity(v);
  const shown = text.startsWith(K.FIELD_STATE_LABEL[st]) ? text.slice(K.FIELD_STATE_LABEL[st].length).replace(/^ \((.*)\)$/, '$1') : text;
  if (shown) td.append(el('span', { className: 'qv', textContent: shown }));
  const pt = provText(v);
  if (pt) td.append(el('div', { className: 'm prov', textContent: pt }));
  const url = v && v.provenance && v.provenance.source_url;
  if (url) td.append(el('div', { className: 'm' }, el('a', { href: url, rel: 'noopener', target: '_blank', textContent: 'Source page' })));
  return td;
}

/** A short state-aware text for tables (comparison). */
function cellText(q) {
  const st = K.fieldState(q);
  if (st === 'reported' || st === 'derived') return K.formatQuantity(q);
  if (st === 'conflicting' && q && (q.status === 'reported' || q.status === 'derived')) return `${K.formatQuantity(q)} · ${K.FIELD_STATE_LABEL.conflicting}`;
  return K.FIELD_STATE_LABEL[st];
}

function structList(f, items) {
  const st = spec.structs[f.struct];
  return el('ul', { className: 'struct' }, ...items.filter((x) => x && typeof x === 'object').map((it) => {
    const li = el('li', {});
    li.append(el('div', { className: 't', textContent: K.structText(index, f.struct, it) }));
    for (const sf of st.fields) {
      if (sf.type === 'quantity' && it[sf.name] && typeof it[sf.name] === 'object') {
        const pt = provText(it[sf.name]);
        if (pt) li.append(el('div', { className: 'm prov', textContent: `${human(sf.name)}: ${pt}` }));
      } else if (sf.type === 'ref' && typeof it[sf.name] === 'string' && index.records.has(it[sf.name])) {
        li.append(el('div', { className: 'm' }, `${human(sf.name)}: `, el('a', { href: `#kb/${encodeURIComponent(it[sf.name])}`, textContent: label(it[sf.name]) })));
      }
    }
    return li;
  }));
}

/** v0.5.1: completeness of a protocol for its kind of study, with the missing fields and why. */
function completenessPanel(rec) {
  const c = K.recordCompleteness(rec);
  const box = el('div', { className: 'completeness' });
  box.dataset.kind = c.kind;
  box.append(el('h3', { textContent: 'Completeness for this kind of study' }));
  if (c.kind === 'legacy') { box.append(el('p', { className: 'hint', textContent: `No study profile recorded; judged by the earlier rule (wavelength or region, an amount and a duration): ${c.complete ? 'complete' : 'incomplete'}.` })); return box; }
  box.append(el('p', {}, el('strong', { textContent: K.PROFILE_LABEL[c.profile] }), ': ', c.kind === 'summary' ? 'study-level summary, not a reproducible protocol.' : c.complete ? 'complete for this kind of study.' : `${c.missing.length} requirement${c.missing.length === 1 ? '' : 's'} missing.`));
  if (c.kind === 'summary') return box;
  box.append(el('ul', { className: 'struct' }, ...c.groups.map((g) => {
    const li = el('li', {}, el('div', { className: 't' }, el('span', { className: `badge ${g.satisfied ? (g.not_applicable ? 'state-not_applicable' : 'validated') : 'unavailable'}`, textContent: g.satisfied ? (g.not_applicable ? 'Not applicable' : 'Present') : 'Missing' }), ` ${g.label}`),
      el('div', { className: 'm', textContent: g.states.map((x) => `${human(x.field)}: ${K.FIELD_STATE_LABEL[x.state]}${rec[x.field] && rec[x.field].reason_note ? ` (${rec[x.field].reason_note})` : ''}`).join(' · ') }));
    li.dataset.group = g.key; li.dataset.satisfied = String(g.satisfied);
    return li;
  })));
  return box;
}

/** v0.5.1: the study-specific hardware assessment of a recommendation (application). */
function hardwarePanel(rec) {
  const devs = devicesForFeasibility();
  const meas = [...(cal.measurements || []), ...extraDevices.measurements];
  const judge = (pid, r) => { const p = devs.find((x) => x.id === pid); return p ? K.feasibility(core.feas, spec, r, K.deviceCapabilities(p, meas), index).overall : null; };
  const groups = K.hardwareAssessment(index, rec, judge);
  if (!groups.length) return null;
  const box = el('div', { className: 'hw-assessment' }, el('h3', { textContent: K.HW_HEADING }),
    el('p', { className: 'hint', textContent: 'Compatibility here is about optics only. It is not efficacy, safety or clinical equivalence. A display counts as physically compatible only when validated measurements meet the published requirements.' }));
  for (const g of groups) {
    const sec = el('div', { className: 'hw-group' }, el('h4', { textContent: g.label }));
    sec.dataset.class = g.class;
    sec.append(el('ul', { className: 'struct' }, ...g.items.map((it) => {
      const li = el('li', {}, el('div', { className: 't' }, el('a', { href: `#kb/${encodeURIComponent(it.hardware)}`, textContent: it.name })),
        ...(it.protocols.length ? [el('div', { className: 'm' }, 'Study conditions: ', ...it.protocols.flatMap((p, i) => [...(i ? ['; '] : []), el('a', { href: `#kb/${encodeURIComponent(p.id)}`, textContent: p.title })]))] : []),
        el('div', { className: 'm', textContent: it.reason }),
        ...(it.measurement ? [el('div', { className: 'm', textContent: `Measurement: ${it.measurement}` })] : []),
        ...(it.note ? [el('div', { className: 'warn small', textContent: it.note })] : []));
      li.dataset.hardware = it.hardware;
      return li;
    })));
    box.append(sec);
  }
  return box;
}

function fieldValue(f, v) {
  if (v === undefined || v === null) return null;
  if (['quantity', 'tquantity', 'spd'].includes(f.type)) return K.describeQuantity(v);
  if (f.type === 'ref') return v;
  if (f.type === 'enum') return f.enum === 'evidence' ? EVI_LABEL[v] : human(v);
  if (f.type === 'objects') return null;
  if (Array.isArray(v)) return v.length ? v.map((x) => (f.enum === 'region' ? (spec.regionByCode[x] || {}).name || x : x)).join('; ') : null;
  if (typeof v === 'object') return null;
  return String(v);
}

export function openRecord(id) {
  const r = index.records.get(id);
  if (!r) return;
  selected = id;
  const d = $('#kb-detail');
  d.hidden = false;
  const t = spec.types[r.type];
  const rows = [];
  const structs = [];
  for (const f of t.fields) {
    if (f.name === t.title_field) continue;
    const raw = r.rec[f.name];
    if (f.type === 'objects') {
      if (Array.isArray(raw) && raw.length && !(r.type === 'recommendations' && f.name === 'hardware_assessment')) { const sec = el('div', { className: 'struct-field' }, el('h3', { textContent: human(f.name) }), structList(f, raw)); sec.dataset.field = f.name; structs.push(sec); }
      continue;
    }
    let val = fieldValue(f, raw);
    if (val === null) continue;
    let td = el('td');
    if (f.type === 'ref' || f.type === 'refs') {
      const ids = Array.isArray(raw) ? raw : [raw];
      ids.forEach((x, i) => { const a = el('a', { href: `#kb/${encodeURIComponent(x)}`, textContent: label(x) }); td.append(...(i ? ['; ', a] : [a])); });
    } else if (['quantity', 'tquantity', 'spd'].includes(f.type)) td = quantityCell(raw);
    else td.textContent = val;
    const tr = el('tr', {}, el('th', { textContent: human(f.name) }), td);
    tr.dataset.field = f.name;
    rows.push(tr);
  }
  const v = r.rec.verification || {};
  rows.push(el('tr', {}, el('th', { textContent: 'verification' }), el('td', { textContent: `${VER_LABEL[v.status] || v.status}${v.reviewed_by ? ` by ${v.reviewed_by}` : ''}${v.reviewed_at ? `, ${v.reviewed_at}` : ''}${v.note ? `. ${v.note}` : ''}` })));
  const p = r.rec.provenance;
  if (p) rows.push(el('tr', {}, el('th', { textContent: 'provenance' }), el('td', { textContent: [p.prepared_by, p.source, p.prepared_at, p.note].filter(Boolean).join(' · ') })));
  if (Array.isArray(r.rec.monograph) && r.rec.monograph.length) rows.push(el('tr', {}, el('th', { textContent: 'monograph' }), el('td', { textContent: r.rec.monograph.map((m) => [m.module, m.section, m.anchor].filter(Boolean).join(' › ')).join('; ') })));
  const links = r.type === 'publications' ? K.publicationLinks(r.rec) : [];
  const rel = K.related(index, id);
  const relList = el('ul', { className: 'list small' }, ...rel.map((x) => {
    const n = K.nodeInfo(index, x.id);
    const li = el('li', {}, el('div', { className: 'grow' }, el('div', { className: 't', textContent: n ? n.title : x.id }), el('div', { className: 'm', textContent: `${x.dir === 'out' ? human(x.rel) : `${human(x.rel)} of`} · ${x.id}` })));
    if (index.records.has(x.id)) { const b = el('button', { textContent: 'Open', type: 'button' }); b.addEventListener('click', () => openRecord(x.id)); li.append(b); }
    return li;
  }));
  const act = (text, fn) => { const b = el('button', { textContent: text, type: 'button' }); b.addEventListener('click', fn); return b; };
  const actions = el('div', { className: 'actions' },
    act('Show in graph', () => { graphCenter = id; showTab('knowledge', 'graph'); renderGraphCenters(); renderGraph(); }),
    act('Copy link', () => { const u = K.deepLink(id); (navigator.clipboard ? navigator.clipboard.writeText(u) : Promise.reject()).then(() => { msg.textContent = `Copied ${u}`; }, () => { msg.textContent = u; }); window.__vlp_lastCopy = u; }),
    act('Export summary', () => download(`${id}.md`, K.summaryMarkdown(index, id), 'text/markdown')),
  );
  const pubIds = [...new Set([...(r.type === 'publications' ? [id] : []), ...rel.filter((x) => index.records.get(x.id)?.type === 'publications').map((x) => x.id)])];
  if (pubIds.length) {
    for (const [fmt, ext, name] of [['bibtex', 'bib', 'BibTeX'], ['ris', 'ris', 'RIS'], ['csl', 'json', 'CSL-JSON']]) actions.append(act(`References (${name})`, () => download(`${id}-references.${ext}`, K.exportReferences(index, pubIds, fmt), 'text/plain')));
  }
  const msg = el('p', { className: 'hint' });
  d.replaceChildren(
    ...(r.synthetic ? [el('div', { className: 'warn small', textContent: 'SYNTHETIC test record: invented for software testing. Not a publication, measurement, result or recommendation.' })] : []),
    el('h2', { textContent: r.title }), el('p', { className: 'm' }, `${id} · dataset ${r.dataset} · `, ...badges(r).flatMap((x) => [x, ' '])),
    ...(links.length ? [el('p', {}, ...links.flatMap((l, i) => [...(i ? [' · '] : []), el('a', { href: l.url, rel: 'noopener', target: '_blank', textContent: l.label })]))] : []),
    ...(r.type === 'protocols' ? [el('p', { className: 'hint', textContent: 'A record of published conditions, not a recommendation. It is not started from here.' })] : []),
    ...(r.type === 'protocols' ? [completenessPanel(r.rec)] : []),
    el('div', { className: 'table-wrap' }, el('table', { className: 'kv' }, el('tbody', {}, ...rows))),
    ...structs,
    ...(r.type === 'recommendations' ? [hardwarePanel(r.rec)].filter(Boolean) : []),
    actions, msg,
    el('h3', { textContent: `Related records (${rel.length})` }), relList,
  );
  d.dataset.record = id;
  if (d.scrollIntoView) d.scrollIntoView({ block: 'nearest' });
}

// ---------- spectrum ----------

const REGION_COLOR = { UVC: '#4b2a7a', UVB: '#5d34a0', UVA: '#7646c4', violet_blue: 'linear-gradient(90deg,#7a3cff,#3d5cff,#1fa6ff)', green: 'linear-gradient(90deg,#22d3a6,#4ce04c,#b6e83a)', yellow_amber: 'linear-gradient(90deg,#e8e83a,#ffc233,#ff9a1f)', red: 'linear-gradient(90deg,#ff5a1f,#e0221a,#7a0d0d)', NIR_IRA: '#4a1212', longwave_IR: '#2a0d0d' };

function renderSpectrum() {
  const strip = $('#kb-spectrum');
  strip.replaceChildren(...spec.regions.map((r) => {
    const sum = K.regionSummary(index, r.code);
    const count = Object.values(sum).reduce((a, x) => a + x.length, 0);
    const b = el('button', { type: 'button', className: 'region' }, el('span', { className: 'rn', textContent: r.name }), el('span', { className: 'rr', textContent: `${r.min_nm}–${r.max_nm === 1000000 ? '1 mm' : `${r.max_nm} nm`}` }), el('span', { className: 'rc', textContent: `${count} record${count === 1 ? '' : 's'}` }));
    b.style.background = REGION_COLOR[r.code];
    b.dataset.region = r.code;
    b.setAttribute('aria-pressed', String(regionSel === r.code));
    b.addEventListener('click', () => { regionSel = r.code; renderSpectrum(); });
    return b;
  }));
  const det = $('#kb-region-detail');
  if (!regionSel) { det.replaceChildren(el('p', { className: 'hint', textContent: 'Select a region.' })); return; }
  const r = spec.regionByCode[regionSel];
  const sum = K.regionSummary(index, regionSel);
  const parts = [el('h3', { textContent: `${r.name}, ${r.min_nm} to ${r.max_nm === 1000000 ? '1 mm' : `${r.max_nm} nm`}` }),
    el('p', { textContent: r.display_emits ? 'Consumer displays emit light in this region; whether they deliver a given dose needs measurement.' : 'Consumer displays emit nothing in this region. Protocols here need dedicated hardware.' })];
  let any = false;
  for (const t of ['effects', 'protocols', 'recommendations', 'publications', 'researchers', 'targets', 'contraindications', 'hardware']) {
    if (!sum[t].length) continue;
    any = true;
    parts.push(el('h4', { textContent: `${spec.types[t].label}s (${sum[t].length})` }), el('ul', { className: 'list small' }, ...sum[t].map((id) => item(id))));
  }
  if (!any) parts.push(el('p', { className: 'hint', textContent: 'No records for this region in the installed datasets.' }));
  det.replaceChildren(...parts);
  det.dataset.region = regionSel;
}

// ---------- graph ----------

function renderGraphCenters() {
  const n = $('#g-center');
  const regions = spec.regions.map((r) => [`REG-${r.code}`, `Region: ${r.name}`]);
  const recs = index.order.map((id) => [id, `${spec.types[index.records.get(id).type].label}: ${index.records.get(id).title}`]);
  const wls = [...new Set(index.edges.filter((e) => e.rel === 'wavelength').map((e) => e.to))].sort().map((id) => [id, `Wavelength: ${label(id)}`]);
  const all = [...regions, ...wls, ...recs];
  if (!graphCenter || !all.some(([v]) => v === graphCenter)) graphCenter = all.find(([v]) => K.related(index, v).length)?.[0] || 'REG-red';
  n.replaceChildren(...all.map(([v, t]) => opt(v, t)));
  n.value = graphCenter;
}

const GROUP_COLOR = { light: '#ffb547', targets: '#7fd18b', mechanisms: '#9ad0ff', outcomes: '#ff8a65', researchers: '#d7b8ff', publications: '#e9edf2', protocols: '#ffd08a', hardware: '#8fd3d3', other: '#9aa5b1' };

function renderGraph() {
  if (!index) return;
  const groups = [...document.querySelectorAll('#g-groups button')].filter((b) => b.getAttribute('aria-pressed') === 'true').map((b) => b.dataset.group);
  const g = K.graph(index, graphCenter, Number($('#g-depth').value), groups);
  const W = 720; const H = 520; const cx = W / 2; const cy = H / 2;
  const pos = new Map([[g.center, [cx, cy]]]);
  const ring1 = g.nodes.filter((n) => n.distance === 1);
  ring1.forEach((n, i) => { const a = (2 * Math.PI * i) / Math.max(1, ring1.length) - Math.PI / 2; pos.set(n.id, [cx + 150 * Math.cos(a), cy + 150 * Math.sin(a)]); });
  const ring2 = g.nodes.filter((n) => n.distance >= 2);
  ring2.forEach((n, i) => {
    const parent = g.edges.find((e) => (e.from === n.id && ring1.some((x) => x.id === e.to)) || (e.to === n.id && ring1.some((x) => x.id === e.from)));
    const pid = parent ? (parent.from === n.id ? parent.to : parent.from) : null;
    const base = pid && pos.has(pid) ? Math.atan2(pos.get(pid)[1] - cy, pos.get(pid)[0] - cx) : (2 * Math.PI * i) / Math.max(1, ring2.length);
    const a = base + ((i % 5) - 2) * 0.09;
    pos.set(n.id, [cx + 235 * Math.cos(a), cy + 235 * Math.sin(a)]);
  });
  const svg = document.createElementNS(SVGNS, 'svg');
  svg.setAttribute('viewBox', `0 0 ${W} ${H}`);
  svg.setAttribute('role', 'img');
  svg.setAttribute('aria-label', `Graph around ${label(g.center)}: ${g.nodes.length} nodes, ${g.edges.length} links`);
  for (const e of g.edges) {
    const [x1, y1] = pos.get(e.from); const [x2, y2] = pos.get(e.to);
    const line = document.createElementNS(SVGNS, 'line');
    Object.entries({ x1, y1, x2, y2, class: 'g-edge' }).forEach(([k, v]) => line.setAttribute(k, v));
    const tt = document.createElementNS(SVGNS, 'title'); tt.textContent = human(e.rel); line.append(tt);
    svg.append(line);
  }
  for (const n of g.nodes) {
    const [x, y] = pos.get(n.id);
    const grp = document.createElementNS(SVGNS, 'g');
    grp.setAttribute('class', `g-node${n.id === g.center ? ' center' : ''}`);
    grp.setAttribute('tabindex', '0');
    grp.dataset.node = n.id;
    const c = document.createElementNS(SVGNS, 'circle');
    Object.entries({ cx: x, cy: y, r: n.id === g.center ? 16 : 11, fill: GROUP_COLOR[K.groupOf(n.kind)] }).forEach(([k, v]) => c.setAttribute(k, v));
    if (n.synthetic) c.setAttribute('stroke-dasharray', '3 2');
    const t = document.createElementNS(SVGNS, 'text');
    Object.entries({ x, y: y + (n.id === g.center ? 32 : 24), 'text-anchor': 'middle' }).forEach(([k, v]) => t.setAttribute(k, v));
    t.textContent = (n.title.length > 26 ? `${n.title.slice(0, 25)}…` : n.title);
    const tt = document.createElementNS(SVGNS, 'title'); tt.textContent = `${n.title} (${human(n.kind)})${n.synthetic ? ' SYNTHETIC' : ''}`;
    grp.append(c, t, tt);
    const go = () => { graphCenter = n.id; renderGraphCenters(); renderGraph(); };
    grp.addEventListener('click', go);
    grp.addEventListener('keydown', (ev) => { if (ev.key === 'Enter' || ev.key === ' ') { ev.preventDefault(); go(); } });
    svg.append(grp);
  }
  $('#g-view').replaceChildren(svg);
  $('#g-info').textContent = `${g.nodes.length} nodes, ${g.edges.length} links${g.truncated ? `; ${g.truncated} more not shown (narrow with the filters)` : ''}. Colours: ${K.GRAPH_GROUPS.map(([k]) => human(k)).join(', ')}. Dashed nodes are SYNTHETIC.`;
  $('#g-list').replaceChildren(...g.nodes.map((n) => {
    const li = el('li', {}, el('span', { className: 'sw', style: `background:${GROUP_COLOR[K.groupOf(n.kind)]}` }), el('div', { className: 'grow' }, el('div', { className: 't', textContent: n.title }), el('div', { className: 'm', textContent: `${human(n.kind)} · ${n.distance === 0 ? 'centre' : `${n.distance} step${n.distance === 1 ? '' : 's'}`}${n.synthetic ? ' · SYNTHETIC' : ''}` })));
    if (index.records.has(n.id)) { const b = el('button', { textContent: 'Open', type: 'button' }); b.addEventListener('click', () => { showTab('knowledge', 'browse'); openRecord(n.id); }); li.append(b); }
    li.dataset.node = n.id;
    return li;
  }));
}

// ---------- data management ----------

function renderDatasets() {
  const rows = [...bundled.map((d) => [d, true]), ...imported.map((d) => [d, false])];
  if (!rows.length) { $('#kb-datasets').replaceChildren(el('li', {}, el('div', { className: 'grow', textContent: 'No datasets installed.' }))); return; }
  $('#kb-datasets').replaceChildren(...rows.map(([d, isBundled]) => {
    const n = spec.order.reduce((a, t) => a + (d[t] || []).length, 0);
    const exp = el('button', { textContent: 'Export', type: 'button' });
    exp.addEventListener('click', () => download(`${d.dataset.id}-${d.dataset.version}.json`, JSON.stringify(d, null, 2)));
    const li = el('li', {}, el('div', { className: 'grow' }, el('div', { className: 't', textContent: d.dataset.title }),
      el('div', { className: 'm' }, `${d.dataset.id} · version ${d.dataset.version} · ${n} records · ${isBundled ? 'bundled' : 'imported'} · prepared by ${d.dataset.provenance.prepared_by}${(d.dataset.history || []).length ? ` · ${d.dataset.history.length} update(s) applied` : ''} `, ...(d.dataset.synthetic ? [el('span', { className: 'badge synthetic', textContent: 'SYNTHETIC' })] : []))), exp);
    if (!isBundled) {
      const rm = el('button', { textContent: 'Remove', type: 'button', className: 'danger' });
      rm.addEventListener('click', () => {
        const r = K.removeDataset(spec, imported, d.dataset.id);
        if (!r.ok) { report({ ok: false, action: 'rejected', errors: r.errors, warnings: [] }, `Cannot remove ${d.dataset.id}: other datasets refer to its records.`); return; }
        if (!confirm(`Remove dataset ${d.dataset.id} from this device?`)) return;
        imported = r.library; save(); rebuild();
      });
      li.append(rm);
    }
    li.dataset.dataset = d.dataset.id;
    return li;
  }));
}

function report(v, head) {
  const lines = [...v.errors.map((e) => ['error', e]), ...v.warnings.map((e) => ['warning', e])];
  const box = el('div', { className: v.ok ? 'note' : 'warn small' }, el('strong', { textContent: head }));
  if (lines.length) {
    box.append(el('ul', { className: 'issues' }, ...lines.slice(0, 100).map(([k, e]) => { const li = el('li', { textContent: `${k === 'error' ? 'Error' : 'Warning'}: ${e.id ? `${e.id} · ` : ''}${K.describe(messages, e)}` }); li.dataset.code = e.code; return li; })));
    if (lines.length > 100) box.append(el('p', { textContent: `${lines.length - 100} more in the downloadable report.` }));
    const dl = el('button', { textContent: 'Download validation report', type: 'button' });
    dl.addEventListener('click', () => download(`validation-report-${stamp()}.json`, JSON.stringify({ ok: v.ok, action: v.action, errors: v.errors.map((e) => ({ ...e, text: K.describe(messages, e) })), warnings: v.warnings.map((e) => ({ ...e, text: K.describe(messages, e) })) }, null, 2)));
    box.append(dl);
  }
  $('#kb-report').replaceChildren(box);
  $('#kb-report').dataset.ok = String(v.ok);
}

const ACTION_TEXT = { added: 'New dataset', updated: 'Newer version: replaces the installed one', patched: 'Update applied to the installed dataset', unchanged: 'Already installed, identical' };

function checkImport(text, name) {
  const devices = (cal.profiles || []).map((p) => p.id);
  const v = K.validateText(spec, text, [...bundled, ...imported], devices);
  if (!v.ok) { pending = null; report(v, `${name}: not imported. ${v.errors.length} error(s).`); return; }
  if (bundled.some((d) => d.dataset.id === v.result.dataset.id)) { report({ ...v, ok: false }, `${name}: a bundled dataset has this id; use a different dataset id.`); return; }
  pending = v.result;
  report(v, `${name}: valid. ${ACTION_TEXT[v.action]}. ${spec.order.reduce((a, t) => a + (v.result[t] || []).length, 0)} records${v.result.dataset.synthetic ? ', all SYNTHETIC' : ''}.`);
  if (v.action === 'unchanged') return;
  const b = el('button', { className: 'primary', textContent: 'Import', type: 'button' });
  b.dataset.testid = 'kb-confirm';
  b.addEventListener('click', () => { imported = K.storeResult(imported, pending); pending = null; save(); rebuild(); $('#kb-report').append(el('p', { className: 'hint', textContent: 'Imported.' })); b.remove(); });
  $('#kb-report').firstChild.append(b);
}

function restoreBackup(text) {
  const r = K.restore(spec, text, null);
  if (!r.ok) { const last = r.reports[r.reports.length - 1]; report({ ok: false, action: 'rejected', errors: last.errors, warnings: last.warnings || [] }, `Backup not restored${last.dataset ? `: dataset ${last.dataset} failed` : ''}.`); return; }
  if (!confirm(`Replace the imported datasets on this device with the ${r.library.length} in this backup?`)) return;
  imported = r.library; save(); rebuild();
  report({ ok: true, action: 'restored', errors: [], warnings: r.reports.flatMap((x) => x.warnings || []) }, `Restored ${r.library.length} dataset(s).`);
}

async function loadDemo() {
  const text = await (await fetch('data/fixtures/knowledge.synthetic.json')).text();
  const v = K.validateText(spec, text, [...bundled, ...imported]);
  if (!v.ok) { report(v, 'SYNTHETIC test data could not be loaded.'); return; }
  imported = K.storeResult(imported, v.result); save(); rebuild();
  $('#kb-demo-msg').textContent = `Loaded ${spec.order.reduce((a, t) => a + (v.result[t] || []).length, 0)} SYNTHETIC test records.`;
}

function removeDemo() {
  const syn = imported.filter((d) => d.dataset.synthetic).map((d) => d.dataset.id);
  let lib = imported;
  for (const id of syn.reverse()) { const r = K.removeDataset(spec, lib, id); if (r.ok) lib = r.library; }
  lib = lib.filter((d) => !d.dataset.synthetic);
  imported = lib; save(); rebuild();
  extraDevices = { profiles: [], measurements: [] };
  renderFeasibilitySelects(); renderFeasibility();
  $('#kb-demo-msg').textContent = 'SYNTHETIC test data removed.';
}

function renderTemplates() {
  const names = ['dataset', 'patch', ...spec.order];
  $('#kb-templates').replaceChildren(...names.flatMap((n, i) => [...(i ? [', '] : []), el('a', { href: `data/sci/templates/${n}.template.json`, download: `${n}.template.json`, textContent: n })]));
}

// ---------- protocols ----------

function renderProtocols() {
  if (!index) return;
  const cat = $('#p-category').value;
  let ids = K.search(index, '', { types: ['protocols'], region: $('#p-region').value || null, objective: $('#p-objective').value || null, evidence: $('#p-evidence').value || null });
  if (cat) ids = ids.filter((id) => K.protocolCategory(index.records.get(id).rec) === cat);
  $('#p-count').textContent = ids.length ? `${ids.length} protocol record${ids.length === 1 ? '' : 's'}.` : 'No protocol records in the installed datasets.';
  $('#p-items').replaceChildren(...ids.map((id) => {
    const r = index.records.get(id).rec;
    const box = el('label', { className: 'check' }, el('input', { type: 'checkbox', checked: compareIds.includes(id), 'aria-label': 'Compare' }), ' Compare');
    box.querySelector('input').addEventListener('change', (e) => { compareIds = e.target.checked ? [...new Set([...compareIds, id])] : compareIds.filter((x) => x !== id); renderCompare(); });
    const li = item(id, box);
    const wl = Array.isArray(r.channels) && r.channels.length ? r.channels.map((c) => `${c.label} ${K.formatQuantity(c.wavelength)}`).join(' + ') : cellText(r.wavelength);
    li.querySelector('.grow').append(el('div', { className: 'm', textContent: `${wl} · ${cellText(r.irradiance)} · ${cellText(r.duration)} · ${cellText(r.energy_density)}` }));
    return li;
  }));
}

function renderRecommendations() {
  const ids = K.search(index, '', { types: ['recommendations'] });
  $('#r-count').textContent = ids.length ? `${ids.length} recommendation record${ids.length === 1 ? '' : 's'}; ${ids.filter((id) => K.recommendationCategory(index.records.get(id).rec) === 'reviewed').length} reviewed as guidance.` : 'No practical recommendations in the installed datasets.';
  const apps = ids.filter((id) => (index.records.get(id).rec.tags || []).includes('application'));
  $('#ra-items').replaceChildren(...(apps.length ? apps.map((id) => item(id)) : [el('li', { className: 'hint', textContent: 'No application records in the installed datasets.' })]));
  $('#r-items').replaceChildren(...ids.filter((id) => !apps.includes(id)).map((id) => item(id)));
}

const COMPARE_COLS = [
  ['wavelength', 'Wavelength', (r) => K.canonicalRange(spec, r.wavelength, 'wavelength')], ['irradiance', 'Irradiance', (r) => K.canonicalRange(spec, r.irradiance, 'irradiance')],
  ['duration', 'Duration', (r) => K.canonicalRange(spec, r.duration, 'duration')], ['energy_density', 'Energy density', (r) => K.canonicalRange(spec, r.energy_density, 'energy_density')],
  ['target', 'Biological target', null], ['objective', 'Health objective', null], ['evidence', 'Evidence', null], ['equipment', 'Equipment', null], ['category', 'Kind', null],
];
let compareSort = null;

function renderCompare() {
  const ids = compareIds.filter((id) => index.records.has(id));
  if (ids.length < 1) { $('#pc-table').replaceChildren(el('p', { className: 'hint', textContent: 'No protocols selected.' })); return; }
  const val = (id, key) => {
    const r = index.records.get(id).rec;
    if (key === 'target' || key === 'objective') return label(r[key]);
    if (key === 'evidence') return EVI_LABEL[r.evidence] || '';
    if (key === 'equipment') return (r.equipment || []).map(label).join('; ');
    if (key === 'category') return CAT_LABEL[K.protocolCategory(r)];
    if (key === 'wavelength' && Array.isArray(r.channels) && r.channels.length) return r.channels.map((c) => `${c.label} ${K.formatQuantity(c.wavelength)}`).join(' + ');
    return cellText(r[key]);
  };
  const num = (id, key) => { const c = COMPARE_COLS.find((x) => x[0] === key); const g = c && c[2] ? c[2](index.records.get(id).rec) : null; return g ? g.lo : null; };
  const rows = [...ids];
  if (compareSort) {
    rows.sort((a, b) => {
      const x = num(a, compareSort); const y = num(b, compareSort);
      if (x !== null || y !== null) return (x === null) - (y === null) || (x ?? 0) - (y ?? 0);
      return val(a, compareSort) < val(b, compareSort) ? -1 : 1;
    });
  }
  const head = el('tr', {}, el('th', { textContent: 'Protocol' }), ...COMPARE_COLS.map(([k, name]) => { const th = el('th', {}, el('button', { type: 'button', className: 'linklike', textContent: `${name}${compareSort === k ? ' ▲' : ''}` })); th.querySelector('button').addEventListener('click', () => { compareSort = k; renderCompare(); }); return th; }));
  const body = rows.map((id) => el('tr', {}, el('td', {}, el('a', { href: `#kb/${encodeURIComponent(id)}`, textContent: index.records.get(id).title }), ...(index.records.get(id).synthetic ? [' ', el('span', { className: 'badge synthetic', textContent: 'SYNTHETIC' })] : [])), ...COMPARE_COLS.map(([k]) => el('td', { textContent: val(id, k) }))));
  $('#pc-table').replaceChildren(el('table', { className: 'data' }, el('thead', {}, head), el('tbody', {}, ...body)), el('p', { className: 'hint', textContent: 'Values as reported, with units. A missing value shows why: not reported, source inaccessible, not applicable, or conflicting. Sorting uses each value converted to one unit.' }));
}

// ---------- feasibility ----------

function devicesForFeasibility() {
  return [...(cal.profiles || []), ...extraDevices.profiles.filter((p) => !(cal.profiles || []).some((q) => q.id === p.id))];
}

function renderFeasibilitySelects() {
  const dn = $('#f-device'); const keepD = dn.value;
  const devs = devicesForFeasibility();
  dn.replaceChildren(...devs.map((p) => opt(p.id, `${p.manufacturer} ${p.model}${String(p.id).startsWith('synthetic-') ? ' · SYNTHETIC' : ''}`)));
  if (devs.some((p) => p.id === keepD)) dn.value = keepD;
  const pn = $('#f-protocol'); const keepP = pn.value;
  const ids = K.search(index, '', { types: ['protocols', 'recommendations'] });
  pn.replaceChildren(...(ids.length ? ids.map((id) => opt(id, `${index.records.get(id).title}`)) : [opt('', 'No protocols installed')]));
  if (ids.includes(keepP)) pn.value = keepP;
}

function renderFeasibility() {
  const out = $('#f-result');
  if (!out || !index) return;
  const pid = $('#f-protocol').value; const did = $('#f-device').value;
  const devs = devicesForFeasibility();
  const prof = devs.find((p) => p.id === did);
  if (!pid || !prof) { out.replaceChildren(el('p', { className: 'hint', textContent: pid ? 'Choose a device.' : 'Install a dataset with protocols, or load SYNTHETIC test data, to compare protocols with a device.' })); return; }
  const rec = index.records.get(pid).rec;
  const cap = K.deviceCapabilities(prof, [...(cal.measurements || []), ...extraDevices.measurements]);
  const f = K.feasibility(core.feas, spec, rec, cap, index);
  const tone = { achievable: 'validated', partial: 'collected', not_achievable: 'unavailable', insufficient: 'pending' }[f.overall];
  const fmt = (x) => (x === null || x === undefined ? '' : String(Math.round(x * 1000) / 1000));
  const HEAD = ['Parameter', 'Protocol requires', 'Device measured', 'Result', 'Difference'];
  const cell = (i, text) => { const td = el('td', { textContent: text }); td.dataset.label = HEAD[i]; return td; };
  const rows = f.rows.map((r) => {
    const tr = el('tr', {}, cell(0, r.label), cell(1, r.required + (r.tolerance ? ` (compared at ±${r.tolerance} nm: a comparison setting, not a published value)` : '')), cell(2, r.device),
      cell(3, OUTCOME_LABEL[r.outcome]), cell(4, r.difference !== undefined && r.difference !== null ? `${r.difference >= 0 ? '+' : ''}${fmt(r.difference)} (×${fmt(r.ratio)})` : ''));
    if (r.channel) tr.dataset.channel = r.channel;
    tr.dataset.kind = r.kind; tr.dataset.outcome = r.outcome;
    tr.className = r.outcome === 0 ? 'ok' : r.outcome === 5 ? '' : 'na';
    return tr;
  });
  const missingText = { wavelength: 'Peak wavelengths from a calibrated spectroradiometer', irradiance: 'Irradiance from a calibrated radiometer', illuminance: 'Illuminance from a calibrated lux meter', luminance: 'Luminance from a calibrated luminance meter', area: 'Measured active area', distance: 'Measurements at the protocol\'s distance', spd: 'Spectrum from a calibrated spectroradiometer', bandwidth: 'Bandwidth of the display primaries', energy_density: 'Irradiance (energy density follows from it)' };
  out.replaceChildren(
    ...(f.synthetic ? [el('div', { className: 'warn small', textContent: 'SYNTHETIC: this comparison uses invented test data (protocol or device). It says nothing about any real device or study.' })] : []),
    el('p', {}, el('span', { className: `badge ${tone}`, textContent: OVERALL_LABEL[f.overall] })),
    el('div', { className: 'table-wrap' }, el('table', { className: 'data stack' }, el('thead', {}, el('tr', {}, ...HEAD.map((t) => el('th', { textContent: t })))), el('tbody', {}, ...rows))),
    ...(f.notes.length ? [el('ul', { className: 'feas-notes' }, ...f.notes.map((n) => el('li', { className: 'hint', textContent: n })))] : []),
    ...(f.missing.length ? [el('h4', { textContent: 'Missing calibration data' }), el('ul', {}, ...[...new Set(f.missing)].map((k) => el('li', { textContent: missingText[k] || k })))] : []),
    ...(f.hardware.length ? [el('h4', { textContent: 'Additional hardware' }), el('ul', {}, ...f.hardware.map((h) => el('li', { textContent: h })))] : []),
    ...(K.highRisk(rec) ? [el('div', { className: 'warn small', textContent: 'High-risk protocol (eye-targeted or ultraviolet). It is never run from this app, whatever the device can do.' })] : []),
  );
  out.dataset.overall = f.overall;
}

async function loadSyntheticDevices() {
  const text = await (await fetch('data/fixtures/devices.synthetic.json')).text();
  const r = M.importFile(text, 'devices.synthetic.json');
  extraDevices = { profiles: r.profiles, measurements: r.measurements };
  renderFeasibilitySelects();
  renderFeasibility();
  refreshDetail();
}

/** Redraws the open record (its hardware assessment depends on the device measurements). */
function refreshDetail() {
  if (selected && index && index.records.has(selected) && !$('#kb-detail').hidden) openRecord(selected);
}

// ---------- helpers ----------

const stamp = () => new Date().toISOString().slice(0, 19).replace(/[-:T]/g, '');
function download(name, text, type = 'application/json') {
  const a = el('a', { href: URL.createObjectURL(new Blob([text], { type })), download: name });
  document.body.append(a); a.click(); a.remove();
  setTimeout(() => URL.revokeObjectURL(a.href), 5000);
  window.__vlp_lastDownload = { name, text };
}

export const __test = { get index() { return index; }, get imported() { return imported; }, get spec() { return spec; }, openRecord, checkImport, restoreBackup, get compareIds() { return compareIds; }, set compareIds(v) { compareIds = v; renderCompare(); } };
