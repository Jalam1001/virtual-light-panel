// Scientific knowledge and protocol model (v0.4.0; v0.5.1 adds field states,
// spectral channels, study arms, completeness by kind of study and the
// study-specific hardware assessment): validation, library, search,
// relationships, graph, protocol categories, feasibility and exports.
//
// Everything is driven by data/schemas/knowledge/spec.json, the same file the
// Android app reads. android/.../data/Knowledge.kt implements the same rules;
// tests/fixtures/knowledge/expected.json (written from this file by
// scripts/knowledge-expectations.mjs) is checked by both, so the two apps
// accept, reject, find and relate exactly the same records.
//
// No scientific content lives here. Records come from datasets supplied
// separately; the only bundled records are the three principal health
// objectives the PRD defines, and labelled SYNTHETIC test fixtures.

export const DATASET_SCHEMA = 'vlp-knowledge/1';
export const BACKUP_SCHEMA = 'vlp-knowledge-backup/1';
export const LIBRARY_SCHEMA = 'vlp-knowledge-library/1';
export const BUILTIN_DATASET = 'builtin';

const isObj = (v) => v !== null && typeof v === 'object' && !Array.isArray(v);
const isNum = (v) => typeof v === 'number' && Number.isFinite(v);
const isStr = (v) => typeof v === 'string';
const nonEmpty = (v) => isStr(v) && v.trim().length > 0;
const SEMVER = /^(0|[1-9]\d*)\.(0|[1-9]\d*)\.(0|[1-9]\d*)$/;
const DOI = /^10\.\d{4,9}\/\S+$/;
const PMID = /^[1-9]\d{0,8}$/;
const URL_RE = /^https?:\/\/[^\s]+$/;
const DATASET_ID = /^[a-z0-9][a-z0-9-]{0,79}$/;
const DEVICE_ID = /^[a-z0-9][a-z0-9-]*$/;

/** Compares semantic versions; null if either is not one. */
export function compareVersions(a, b) {
  const x = SEMVER.exec(String(a)); const y = SEMVER.exec(String(b));
  if (!x || !y) return null;
  for (let i = 1; i <= 3; i++) {
    const d = Number(x[i]) - Number(y[i]);
    if (d) return d < 0 ? -1 : 1;
  }
  return 0;
}

/** Stable JSON (sorted keys) for content comparison. */
export function canonical(v) {
  if (Array.isArray(v)) return `[${v.map(canonical).join(',')}]`;
  if (isObj(v)) return `{${Object.keys(v).sort().map((k) => `${JSON.stringify(k)}:${canonical(v[k])}`).join(',')}}`;
  return JSON.stringify(v === undefined ? null : v);
}

// ---------- spec helpers ----------

export function prepareSpec(spec) {
  const byPrefix = {};
  for (const [t, d] of Object.entries(spec.types)) byPrefix[d.prefix] = t;
  const regions = Object.fromEntries(spec.regions.map((r) => [r.code, r]));
  return { ...spec, byPrefix, regionByCode: regions };
}

/** The type a record id belongs to, from its prefix. */
export function typeOfId(spec, id) {
  if (!isStr(id)) return null;
  const m = /^([A-Z]+)-/.exec(id);
  return m ? spec.byPrefix[m[1]] || null : null;
}

const idPattern = (prefix) => new RegExp(`^${prefix}-[A-Z0-9]+(-[A-Z0-9]+)*$`);
const fieldsOf = (spec, type) => [...spec.common_fields, ...spec.types[type].fields];

// ---------- validation ----------

function issue(list, code, path, id, detail) {
  list.push(detail === undefined ? { code, path, id: id || null } : { code, path, id: id || null, detail: String(detail) });
}

function checkQuantity(spec, q, f, path, id, errors, refs) {
  if (!isObj(q)) { issue(errors, 'E_FIELD_TYPE', path, id, 'quantity object'); return; }
  const st = q.status;
  if (!['reported', 'derived', 'unavailable'].includes(st)) { issue(errors, 'E_Q_STATUS', `${path}.status`, id); return; }
  const unitClass = spec.units[f.unit];
  if (st === 'unavailable') {
    if (q.value !== undefined && q.value !== null) issue(errors, 'E_Q_UNKNOWN_VALUE', `${path}.value`, id, q.value === 0 ? 'zero' : 'value');
    if (q.unit !== undefined && q.unit !== null && !(q.unit in unitClass.units)) issue(errors, 'E_Q_UNIT', `${path}.unit`, id, q.unit);
    checkQExtras(spec, q, st, path, id, errors, refs);
    return;
  }
  const v = q.value;
  const isPair = Array.isArray(v) && v.length === 2 && isNum(v[0]) && isNum(v[1]);
  if (!(isNum(v) || isPair)) issue(errors, 'E_Q_VALUE', `${path}.value`, id);
  else {
    const lo = isPair ? v[0] : v; const hi = isPair ? v[1] : v;
    if (lo < 0 || hi < 0 || lo > hi) issue(errors, 'E_Q_RANGE', `${path}.value`, id);
    else if (f.unit === 'count' && (!Number.isInteger(lo) || !Number.isInteger(hi))) issue(errors, 'E_Q_VALUE', `${path}.value`, id, 'integer');
  }
  if (!isStr(q.unit) || !(q.unit in unitClass.units)) issue(errors, 'E_Q_UNIT', `${path}.unit`, id, q.unit === undefined ? 'missing' : q.unit);
  checkQProvenance(q, st, path, id, errors, refs);
  checkQExtras(spec, q, st, path, id, errors, refs);
}

const UNAVAILABLE_ONLY = ['not_reported', 'source_inaccessible', 'not_applicable'];
/**
 * v0.5.1 optional keys of a quantity, text quantity or spectrum: why it is
 * missing (reason), the source's own notation, where it was measured,
 * structured uncertainty, and a source address and derivation in provenance.
 */
function checkQExtras(spec, q, st, path, id, errors, refs) {
  const has = (k) => q[k] !== undefined && q[k] !== null;
  if (has('reason')) {
    if (!spec.enums.field_reason.includes(q.reason)) issue(errors, 'E_ENUM', `${path}.reason`, id, q.reason);
    else if (UNAVAILABLE_ONLY.includes(q.reason) && st !== 'unavailable') issue(errors, 'E_Q_REASON', `${path}.reason`, id, q.reason);
  }
  for (const k of ['reason_note', 'original', 'measurement_location']) if (has(k) && !isStr(q[k])) issue(errors, 'E_FIELD_TYPE', `${path}.${k}`, id, 'text');
  if (has('uncertainty')) {
    const u = q.uncertainty;
    const val = isObj(u) ? u.value : undefined;
    const okVal = val === undefined || val === null || (isNum(val) && val >= 0) || (Array.isArray(val) && val.length === 2 && isNum(val[0]) && isNum(val[1]) && val[0] <= val[1]);
    if (!isObj(u) || !spec.enums.uncertainty_kind.includes(u.kind) || !okVal || (u.note !== undefined && u.note !== null && !isStr(u.note))) issue(errors, 'E_Q_UNCERTAINTY', `${path}.uncertainty`, id);
  }
  const p = q.provenance;
  if (isObj(p)) {
    if (p.source_url !== undefined && p.source_url !== null && !(isStr(p.source_url) && URL_RE.test(p.source_url))) issue(errors, 'E_URL', `${path}.provenance.source_url`, id);
    for (const k of ['derivation', 'checked_at']) if (p[k] !== undefined && p[k] !== null && !isStr(p[k])) issue(errors, 'E_FIELD_TYPE', `${path}.provenance.${k}`, id, 'text');
    if (st === 'unavailable' && p.publication !== undefined && p.publication !== null) {
      if (!isStr(p.publication)) issue(errors, 'E_FIELD_TYPE', `${path}.provenance.publication`, id, 'id');
      else refs.push({ path: `${path}.provenance.publication`, to: 'publications', target: p.publication });
    }
  }
}

function checkQProvenance(q, st, path, id, errors, refs) {
  const p = q.provenance;
  const ok = isObj(p) && (nonEmpty(p.publication) || nonEmpty(p.location) || nonEmpty(p.note));
  if (!ok || (st === 'derived' && !(isObj(p) && nonEmpty(p.note)))) { issue(errors, 'E_Q_PROVENANCE', `${path}.provenance`, id); return; }
  if (p.publication !== undefined && p.publication !== null) {
    if (!isStr(p.publication)) issue(errors, 'E_FIELD_TYPE', `${path}.provenance.publication`, id, 'id');
    else refs.push({ path: `${path}.provenance.publication`, to: 'publications', target: p.publication });
  }
}

function checkTQuantity(spec, q, path, id, errors, refs) {
  if (!isObj(q)) { issue(errors, 'E_FIELD_TYPE', path, id, 'text quantity object'); return; }
  if (!['reported', 'unavailable'].includes(q.status)) { issue(errors, 'E_Q_STATUS', `${path}.status`, id); return; }
  if (q.status === 'unavailable') {
    if (q.value !== undefined && q.value !== null) issue(errors, 'E_Q_UNKNOWN_VALUE', `${path}.value`, id, q.value === 0 ? 'zero' : 'value');
    checkQExtras(spec, q, 'unavailable', path, id, errors, refs);
    return;
  }
  if (!nonEmpty(q.value)) issue(errors, 'E_Q_VALUE', `${path}.value`, id);
  checkQProvenance(q, 'reported', path, id, errors, refs);
  checkQExtras(spec, q, 'reported', path, id, errors, refs);
}

function checkSpd(spec, q, path, id, errors, refs) {
  if (!isObj(q)) { issue(errors, 'E_FIELD_TYPE', path, id, 'spectrum object'); return; }
  if (!['reported', 'unavailable'].includes(q.status)) { issue(errors, 'E_Q_STATUS', `${path}.status`, id); return; }
  if (q.status === 'unavailable') {
    if (q.value !== undefined && q.value !== null) issue(errors, 'E_Q_UNKNOWN_VALUE', `${path}.value`, id, 'value');
    checkQExtras(spec, q, 'unavailable', path, id, errors, refs);
    return;
  }
  const v = q.value;
  if (v !== undefined && v !== null) {
    const ok = Array.isArray(v) && v.length >= 2 && v.every((p) => Array.isArray(p) && p.length === 2 && isNum(p[0]) && isNum(p[1]) && p[1] >= 0)
      && v.every((p, i) => i === 0 || p[0] > v[i - 1][0]);
    if (!ok) issue(errors, 'E_Q_VALUE', `${path}.value`, id, 'pairs');
    if (!nonEmpty(q.unit)) issue(errors, 'E_Q_UNIT', `${path}.unit`, id, 'missing');
  } else if (!nonEmpty(q.description)) issue(errors, 'E_Q_VALUE', `${path}.value`, id, 'value or description');
  checkQProvenance(q, 'reported', path, id, errors, refs);
  checkQExtras(spec, q, 'reported', path, id, errors, refs);
}

function checkField(spec, f, v, path, id, errors, warnings, refs, devices) {
  const missing = v === undefined || v === null;
  if (missing) {
    if (f.required) issue(errors, 'E_REQUIRED', path, id);
    return;
  }
  const enumOf = (name) => spec.enums[name];
  switch (f.type) {
    case 'id':
      break;
    case 'string': case 'text':
      if (!isStr(v)) issue(errors, 'E_FIELD_TYPE', path, id, 'text');
      else if (!v.trim()) { if (f.required) issue(errors, 'E_EMPTY', path, id); }
      else if (f.max && v.length > f.max) issue(errors, 'E_TOO_LONG', path, id, f.max);
      break;
    case 'strings':
      if (!Array.isArray(v) || !v.every(nonEmpty)) issue(errors, 'E_FIELD_TYPE', path, id, 'list of text');
      else if (f.min && v.length < f.min) issue(errors, f.required ? 'E_EMPTY' : 'E_FIELD_TYPE', path, id);
      break;
    case 'int':
      if (!Number.isInteger(v)) issue(errors, 'E_FIELD_TYPE', path, id, 'whole number');
      else if ((f.min !== undefined && v < f.min) || (f.max !== undefined && v > f.max)) issue(errors, 'E_RANGE', path, id);
      break;
    case 'bool':
      if (typeof v !== 'boolean') issue(errors, 'E_FIELD_TYPE', path, id, 'true or false');
      break;
    case 'enum':
      if (!enumOf(f.enum).includes(v)) issue(errors, 'E_ENUM', path, id, v);
      break;
    case 'enums':
      if (!Array.isArray(v)) issue(errors, 'E_FIELD_TYPE', path, id, 'list');
      else {
        v.forEach((x, i) => { if (!enumOf(f.enum).includes(x)) issue(errors, 'E_ENUM', `${path}[${i}]`, id, x); });
        if (new Set(v).size !== v.length) issue(errors, 'E_REPEATED', path, id);
        if (f.min && v.length < f.min) issue(errors, 'E_EMPTY', path, id);
      }
      break;
    case 'ref':
      if (!isStr(v)) issue(errors, 'E_FIELD_TYPE', path, id, 'id');
      else refs.push({ path, to: f.to, target: v });
      break;
    case 'refs':
      if (!Array.isArray(v) || !v.every(isStr)) issue(errors, 'E_FIELD_TYPE', path, id, 'list of ids');
      else {
        v.forEach((x, i) => refs.push({ path: `${path}[${i}]`, to: f.to, target: x }));
        if (new Set(v).size !== v.length) issue(errors, 'E_REPEATED', path, id);
        if (f.min && v.length < f.min) issue(errors, 'E_EMPTY', path, id);
      }
      break;
    case 'url':
      if (!isStr(v) || !URL_RE.test(v)) issue(errors, 'E_URL', path, id);
      break;
    case 'doi':
      if (!isStr(v) || !DOI.test(v)) issue(errors, 'E_DOI', path, id);
      break;
    case 'pmid':
      if (!isStr(v) || !PMID.test(v)) issue(errors, 'E_PMID', path, id);
      break;
    case 'quantity':
      checkQuantity(spec, v, f, path, id, errors, refs);
      break;
    case 'tquantity':
      checkTQuantity(spec, v, path, id, errors, refs);
      break;
    case 'spd':
      checkSpd(spec, v, path, id, errors, refs);
      break;
    case 'objects': {
      // v0.5.1: a list of structured items (spec.structs), each checked field by field.
      const st = spec.structs[f.struct];
      if (!Array.isArray(v)) { issue(errors, 'E_FIELD_TYPE', path, id, 'list of objects'); break; }
      if (f.min && v.length < f.min) issue(errors, 'E_EMPTY', path, id);
      const names = new Set(st.fields.map((x) => x.name));
      v.forEach((it, i) => {
        const ip = `${path}[${i}]`;
        if (!isObj(it)) { issue(errors, 'E_FIELD_TYPE', ip, id, 'object'); return; }
        for (const sf of st.fields) checkField(spec, sf, it[sf.name], `${ip}.${sf.name}`, id, errors, warnings, refs, devices);
        for (const k of Object.keys(it).sort()) if (!names.has(k)) issue(warnings, 'W_UNKNOWN_FIELD', `${ip}.${k}`, id);
        if (f.struct === 'hardware_item' && it.class === 'physically_compatible' && !nonEmpty(it.measurement)) issue(errors, 'E_HW_CLAIM', `${ip}.measurement`, id);
      });
      break;
    }
    case 'verification':
      if (!isObj(v)) issue(errors, 'E_FIELD_TYPE', path, id, 'object');
      else if (!spec.enums.verification.includes(v.status)) issue(errors, 'E_ENUM', `${path}.status`, id, v.status);
      break;
    case 'provenance':
      if (!isObj(v)) issue(errors, 'E_FIELD_TYPE', path, id, 'object');
      break;
    case 'monograph':
      if (!Array.isArray(v) || !v.every((m) => isObj(m) && nonEmpty(m.module))) issue(errors, 'E_FIELD_TYPE', path, id, 'list of { module, section, anchor, url }');
      else v.forEach((m, i) => { if (m.url !== undefined && m.url !== null && !(isStr(m.url) && URL_RE.test(m.url))) issue(errors, 'E_URL', `${path}[${i}].url`, id); });
      break;
    case 'device':
      if (!isStr(v) || !DEVICE_ID.test(v)) issue(errors, 'E_FIELD_TYPE', path, id, 'device profile id');
      else if (devices && !devices.includes(v)) issue(warnings, 'W_DEVICE_UNKNOWN', path, id, v);
      break;
    default:
      issue(errors, 'E_SPEC', path, id, f.type);
  }
}

const URL_FIELDS = ['url', 'profile_url'];

function checkSynthetic(spec, type, rec, path, synthetic, errors) {
  const id = rec.id;
  const titleField = spec.types[type].title_field;
  const title = isStr(rec[titleField]) ? rec[titleField] : '';
  const prefix = spec.types[type].prefix;
  const marked = isStr(id) && id.startsWith(`${prefix}-${spec.synthetic_marker}-`);
  const titled = title.startsWith(spec.synthetic_title_prefix);
  if (synthetic) {
    if (rec.synthetic !== true) issue(errors, 'E_SYN_DATASET', `${path}.synthetic`, id);
    if (!marked) issue(errors, 'E_SYN_MARK', `${path}.id`, id);
    if (!titled) issue(errors, 'E_SYN_MARK', `${path}.${titleField}`, id);
    for (const k of ['doi', 'pmid']) if (rec[k] !== undefined && rec[k] !== null) issue(errors, 'E_SYN_IDENT', `${path}.${k}`, id);
    for (const k of URL_FIELDS) if (isStr(rec[k]) && !rec[k].startsWith(spec.synthetic_url_prefix)) issue(errors, 'E_SYN_IDENT', `${path}.${k}`, id);
  } else {
    if (rec.synthetic === true) issue(errors, 'E_SYN_DATASET', `${path}.synthetic`, id);
    if (marked) issue(errors, 'E_GENUINE_MARK', `${path}.id`, id);
    if (titled) issue(errors, 'E_GENUINE_MARK', `${path}.${titleField}`, id);
  }
}

function checkHeader(d, errors) {
  if (!isObj(d)) { issue(errors, 'E_DATASET', 'dataset', null); return null; }
  if (!isStr(d.id) || !DATASET_ID.test(d.id) || d.id === BUILTIN_DATASET) issue(errors, 'E_DATASET', 'dataset.id', null);
  if (!nonEmpty(d.title)) issue(errors, 'E_DATASET', 'dataset.title', null);
  if (!isStr(d.version) || !SEMVER.test(d.version)) issue(errors, 'E_VERSION', 'dataset.version', null);
  const kind = d.kind === undefined ? 'full' : d.kind;
  if (!['full', 'patch'].includes(kind)) issue(errors, 'E_DATASET', 'dataset.kind', null);
  if (kind === 'patch' && (!isStr(d.base_version) || !SEMVER.test(d.base_version))) issue(errors, 'E_VERSION', 'dataset.base_version', null);
  if (typeof d.synthetic !== 'boolean') issue(errors, 'E_DATASET', 'dataset.synthetic', null);
  if (!nonEmpty(d.created_at)) issue(errors, 'E_DATASET', 'dataset.created_at', null);
  if (!isObj(d.provenance) || !nonEmpty(d.provenance.prepared_by)) issue(errors, 'E_DATASET', 'dataset.provenance.prepared_by', null);
  return kind;
}

/** Normalised title for duplicate detection. */
export function normTitle(s) {
  return String(s || '').normalize('NFKD').replace(/[\u0300-\u036f]/g, '').toLowerCase().replace(/[^a-z0-9]+/g, ' ').trim();
}

/**
 * Checks one dataset file's structure and records, on its own (no library).
 * Returns { errors, warnings, refs, kind }; refs are checked by validateIn().
 */
function checkStructure(spec, obj, devices) {
  const errors = []; const warnings = []; const refs = [];
  if (!isObj(obj)) { issue(errors, 'E_NOT_OBJECT', '', null); return { errors, warnings, refs, kind: null }; }
  if (obj.schema !== DATASET_SCHEMA) { issue(errors, 'E_SCHEMA', 'schema', null, obj.schema); return { errors, warnings, refs, kind: null }; }
  const kind = checkHeader(obj.dataset, errors);
  const synthetic = isObj(obj.dataset) && obj.dataset.synthetic === true;
  const allowed = new Set(['schema', 'dataset', 'delete', ...spec.order]);
  for (const k of Object.keys(obj).sort()) if (!allowed.has(k)) issue(warnings, 'W_UNKNOWN_FIELD', k, null);
  if (obj.delete !== undefined) {
    if (kind !== 'patch') issue(errors, 'E_PATCH', 'delete', null);
    else if (!Array.isArray(obj.delete) || !obj.delete.every(isStr)) issue(errors, 'E_FIELD_TYPE', 'delete', null, 'list of ids');
  }
  const seen = new Map();
  for (const type of spec.order) {
    const arr = obj[type];
    if (arr === undefined) continue;
    if (!Array.isArray(arr)) { issue(errors, 'E_FIELD_TYPE', type, null, 'list'); continue; }
    const fields = fieldsOf(spec, type);
    const names = new Set(fields.map((f) => f.name));
    const pat = idPattern(spec.types[type].prefix);
    arr.forEach((rec, i) => {
      const path = `${type}[${i}]`;
      if (!isObj(rec)) { issue(errors, 'E_NOT_OBJECT', path, null); return; }
      const id = isStr(rec.id) ? rec.id : null;
      if (!id) issue(errors, 'E_REQUIRED', `${path}.id`, null);
      else if (!pat.test(id)) issue(errors, 'E_ID_PATTERN', `${path}.id`, id, spec.types[type].prefix);
      else if (seen.has(id)) issue(errors, 'E_DUP_ID', `${path}.id`, id, seen.get(id));
      else seen.set(id, path);
      for (const f of fields) checkField(spec, f, rec[f.name], `${path}.${f.name}`, id, errors, warnings, refs, devices);
      for (const k of Object.keys(rec).sort()) {
        if (names.has(k)) continue;
        if (type === 'protocols' && k === 'recommended') issue(errors, 'E_PROTOCOL_RECOMMENDED', `${path}.recommended`, id);
        else issue(warnings, 'W_UNKNOWN_FIELD', `${path}.${k}`, id);
      }
      checkSynthetic(spec, type, rec, path, synthetic, errors);
      if (type === 'recommendations' && rec.status === 'approved' && !(isObj(rec.verification) && rec.verification.status === 'approved_for_guidance')) {
        issue(errors, 'E_REC_APPROVAL', `${path}.status`, id);
      }
    });
  }
  return { errors, warnings, refs, kind, synthetic };
}

// ---------- library ----------

/** The built-in records (the three principal health objectives). */
export function builtinDataset(spec) {
  return {
    schema: DATASET_SCHEMA,
    dataset: { id: BUILTIN_DATASET, title: 'Built in: principal health objectives', version: '1.0.0', kind: 'full', synthetic: false, created_at: '2026-12-23', provenance: { prepared_by: 'Virtual Light Panel', source: 'v0.4.0 PRD section 2' } },
    objectives: spec.builtin.objectives.map((o) => ({ id: o.id, name: o.name, kind: o.kind, verification: { status: 'source_verified', note: 'Defined in the v0.4.0 PRD.' } })),
  };
}

/** Applies a patch dataset to its base (a copy); returns the merged full dataset. */
export function applyPatch(spec, base, patch) {
  const out = JSON.parse(JSON.stringify(base));
  const del = new Set(Array.isArray(patch.delete) ? patch.delete : []);
  for (const type of spec.order) {
    const cur = (out[type] || []).filter((r) => !del.has(r.id));
    for (const r of patch[type] || []) {
      const i = cur.findIndex((x) => x.id === r.id);
      if (i >= 0) cur[i] = r; else cur.push(r);
    }
    if (cur.length || out[type]) out[type] = cur;
  }
  out.dataset = { ...base.dataset, version: patch.dataset.version, created_at: patch.dataset.created_at, kind: 'full' };
  delete out.dataset.base_version;
  out.dataset.history = [...(Array.isArray(base.dataset.history) ? base.dataset.history : []), { version: patch.dataset.version, from: base.dataset.version, created_at: patch.dataset.created_at, provenance: patch.dataset.provenance }];
  delete out.delete;
  return out;
}

function recordsOf(spec, ds) {
  const out = [];
  for (const type of spec.order) for (const r of ds[type] || []) if (isObj(r) && isStr(r.id)) out.push({ type, rec: r });
  return out;
}

/**
 * Validates a dataset against a library (an array of full datasets, without
 * the built-in one). Reports structure, duplicates and referential integrity.
 * Returns { ok, action, errors, warnings, result } where result is the full
 * dataset that would be stored (after a patch is applied).
 */
export function validateIn(spec, obj, library, devices = null) {
  const s = checkStructure(spec, obj, devices);
  const errors = s.errors; const warnings = s.warnings;
  if (!s.kind) return { ok: false, action: 'rejected', errors, warnings, result: null };
  const d = obj.dataset;
  const others = library.filter((x) => x.dataset.id !== d.id);
  const existing = library.find((x) => x.dataset.id === d.id) || null;
  let result = obj; let action = 'added';
  if (s.kind === 'patch') {
    if (!existing) { issue(errors, 'E_PATCH_BASE', 'dataset.id', null, d.id); }
    else if (compareVersions(existing.dataset.version, d.base_version) !== 0) issue(errors, 'E_PATCH_BASE', 'dataset.base_version', null, existing.dataset.version);
    else if (compareVersions(d.version, existing.dataset.version) !== 1) issue(errors, 'E_VERSION_ORDER', 'dataset.version', null, existing.dataset.version);
    else if (existing.dataset.synthetic !== d.synthetic) issue(errors, 'E_PATCH', 'dataset.synthetic', null);
    else {
      const have = new Set(recordsOf(spec, existing).map((r) => r.rec.id));
      (Array.isArray(obj.delete) ? obj.delete : []).forEach((id, i) => { if (isStr(id) && !have.has(id)) issue(errors, 'E_PATCH_DELETE', `delete[${i}]`, id); });
      result = applyPatch(spec, existing, obj);
      action = 'patched';
    }
  } else if (existing) {
    const c = compareVersions(d.version, existing.dataset.version);
    if (c === 1) action = 'updated';
    else if (c === 0) action = canonical(existing) === canonical(obj) ? 'unchanged' : 'conflict';
    else action = 'older';
    if (action === 'conflict') issue(errors, 'E_VERSION_CONFLICT', 'dataset.version', null, existing.dataset.version);
    if (action === 'older') issue(errors, 'E_VERSION_ORDER', 'dataset.version', null, existing.dataset.version);
  }
  if (s.kind === 'patch' && action !== 'patched') return { ok: false, action: 'rejected', errors, warnings, result: null };

  // Duplicates and references against the whole library with the result in
  // place (also when the records already have errors, so a report lists
  // everything at once).
  const all = [builtinDataset(spec), ...others, result];
  const byId = new Map();
  for (const ds of all) for (const r of recordsOf(spec, ds)) if (!byId.has(r.rec.id)) byId.set(r.rec.id, { ...r, dataset: ds.dataset });
  const mine = recordsOf(spec, result);
  const mineIds = new Set(mine.map((r) => r.rec.id));
  for (const ds of [builtinDataset(spec), ...others]) {
    for (const r of recordsOf(spec, ds)) if (mineIds.has(r.rec.id)) issue(errors, 'E_DUP_ID_LIBRARY', 'id', r.rec.id, ds.dataset.id);
  }
  // Publication duplicates by DOI, PubMed id and title + year.
  const pubs = [];
  for (const ds of all) for (const p of ds.publications || []) if (isObj(p)) pubs.push({ p, ds: ds.dataset.id });
  const minePubs = new Set((result.publications || []).map((p) => p.id));
  const dupBy = (key, code, isError) => {
    const m = new Map();
    for (const { p } of pubs) {
      const k = key(p);
      if (!k) continue;
      if (m.has(k)) {
        const first = m.get(k);
        if (minePubs.has(p.id) || minePubs.has(first)) issue(isError ? errors : warnings, code, 'publications', p.id, first);
      } else m.set(k, p.id);
    }
  };
  dupBy((p) => (isStr(p.doi) ? p.doi.toLowerCase() : null), 'E_DUP_DOI', true);
  dupBy((p) => (isStr(p.pmid) ? p.pmid : null), 'E_DUP_PMID', true);
  dupBy((p) => (nonEmpty(p.title) && Number.isInteger(p.year) ? `${normTitle(p.title)}|${p.year}` : null), 'W_DUP_TITLE', false);
  // Referential integrity of the stored result (a patch's references are
  // checked on the merged dataset, so references to base records resolve).
  const resultRefs = s.kind === 'patch' ? checkStructure(spec, result, devices).refs : s.refs;
  for (const ref of resultRefs) {
    const hit = byId.get(ref.target);
    if (!hit) issue(errors, 'E_REF_MISSING', ref.path, null, ref.target);
    else if (hit.type !== ref.to) issue(errors, 'E_REF_TYPE', ref.path, null, ref.target);
    else if (!result.dataset.synthetic && hit.rec.synthetic === true) issue(errors, 'E_SYN_REF', ref.path, null, ref.target);
  }
  if (s.kind === 'patch') {
    // A deletion must not leave references elsewhere in the library dangling.
    for (const ds of others) {
      for (const r of recordsOf(spec, ds)) {
        for (const ref of checkStructure(spec, { schema: DATASET_SCHEMA, dataset: ds.dataset, [r.type]: [r.rec] }, devices).refs) {
          if (!byId.has(ref.target)) issue(errors, 'E_REF_MISSING', `${ds.dataset.id}:${ref.path.replace(/^\w+\[0\]/, r.rec.id)}`, null, ref.target);
        }
      }
    }
  }
  const ok = errors.length === 0;
  return { ok, action: ok ? action : 'rejected', errors, warnings, result: ok ? result : null };
}

/** Parses and validates file text. */
export function validateText(spec, text, library, devices = null) {
  let obj;
  try { obj = JSON.parse(text); } catch { return { ok: false, action: 'rejected', errors: [{ code: 'E_JSON', path: '', id: null }], warnings: [], result: null }; }
  return validateIn(spec, obj, library, devices);
}

/** Library after storing a validated result (replacing its dataset id). */
export function storeResult(library, result) {
  return [...library.filter((d) => d.dataset.id !== result.dataset.id), result].sort((a, b) => (a.dataset.id < b.dataset.id ? -1 : a.dataset.id > b.dataset.id ? 1 : 0));
}

/** Removes a dataset; refuses (returns errors) when other datasets refer to its records. */
export function removeDataset(spec, library, datasetId) {
  const target = library.find((d) => d.dataset.id === datasetId);
  if (!target) return { ok: false, errors: [{ code: 'E_PATCH_BASE', path: 'dataset.id', id: null, detail: datasetId }], library };
  const rest = library.filter((d) => d.dataset.id !== datasetId);
  const gone = new Set(recordsOf(spec, target).map((r) => r.rec.id));
  const errors = [];
  for (const ds of rest) {
    for (const r of recordsOf(spec, ds)) {
      for (const ref of checkStructure(spec, { schema: DATASET_SCHEMA, dataset: ds.dataset, [r.type]: [r.rec] }).refs) {
        if (gone.has(ref.target)) issue(errors, 'E_REF_MISSING', `${ds.dataset.id}:${r.rec.id}`, null, ref.target);
      }
    }
  }
  return errors.length ? { ok: false, errors, library } : { ok: true, errors: [], library: rest };
}

export function backup(library, appVersion, platform) {
  return { schema: BACKUP_SCHEMA, created_at: new Date().toISOString(), app: { platform, version: appVersion }, datasets: library };
}

/**
 * Restores a backup: every dataset is validated in order against the
 * datasets restored before it. Returns { ok, library, reports }.
 */
export function restore(spec, text, devices = null) {
  let obj;
  try { obj = JSON.parse(text); } catch { return { ok: false, library: null, reports: [{ dataset: null, errors: [{ code: 'E_JSON', path: '', id: null }] }] }; }
  if (!isObj(obj) || obj.schema !== BACKUP_SCHEMA || !Array.isArray(obj.datasets)) return { ok: false, library: null, reports: [{ dataset: null, errors: [{ code: 'E_SCHEMA', path: 'schema', id: null }] }] };
  let lib = [];
  const reports = [];
  for (const ds of obj.datasets) {
    const v = validateIn(spec, ds, lib, devices);
    reports.push({ dataset: isObj(ds) && isObj(ds.dataset) ? ds.dataset.id : null, errors: v.errors, warnings: v.warnings });
    if (!v.ok) return { ok: false, library: null, reports };
    lib = storeResult(lib, v.result);
  }
  return { ok: true, library: lib, reports };
}

// ---------- index, search and relationships ----------

const fold = (s) => String(s).normalize('NFKD').replace(/[\u0300-\u036f]/g, '').toLowerCase();
export const tokens = (s) => fold(s).split(/[^a-z0-9]+/).filter(Boolean);

function textOf(spec, type, rec) {
  const parts = [rec.id];
  for (const f of fieldsOf(spec, type)) {
    const v = rec[f.name];
    if (v === undefined || v === null) continue;
    if (['string', 'text', 'doi', 'pmid'].includes(f.type) && isStr(v)) parts.push(v);
    else if (f.type === 'strings' && Array.isArray(v)) parts.push(...v.filter(isStr));
    else if (f.type === 'int' && Number.isInteger(v)) parts.push(String(v));
    else if (f.type === 'tquantity' && isObj(v) && isStr(v.value)) parts.push(v.value);
    else if (f.type === 'objects' && Array.isArray(v)) {
      for (const it of v) if (isObj(it)) for (const sf of spec.structs[f.struct].fields) if (['string', 'text'].includes(sf.type) && isStr(it[sf.name])) parts.push(it[sf.name]);
    }
  }
  return parts.join(' ');
}

/** Builds the searchable, related index over the built-in records and a library. */
export function buildIndex(spec, library) {
  const records = new Map();
  const order = [];
  for (const ds of [builtinDataset(spec), ...library]) {
    for (const { type, rec } of recordsOf(spec, ds)) {
      if (records.has(rec.id)) continue;
      records.set(rec.id, { id: rec.id, type, rec, dataset: ds.dataset.id, synthetic: rec.synthetic === true, title: String(rec[spec.types[type].title_field] || rec.id), tokens: [...new Set(tokens(textOf(spec, type, rec)))] });
      order.push(rec.id);
    }
  }
  const edges = [];
  const addEdge = (from, rel, to) => edges.push({ from, rel, to });
  for (const id of order) {
    const { type, rec } = records.get(id);
    for (const f of fieldsOf(spec, type)) {
      const v = rec[f.name];
      if (f.type === 'ref' && isStr(v) && records.has(v)) addEdge(id, f.name, v);
      else if (f.type === 'refs' && Array.isArray(v)) v.forEach((x) => { if (records.has(x)) addEdge(id, f.name, x); });
      else if (f.type === 'enums' && f.enum === 'region' && Array.isArray(v)) v.forEach((x) => { if (spec.regionByCode[x]) addEdge(id, 'regions', `REG-${x}`); });
      else if (f.type === 'quantity' && f.unit === 'wavelength' && isObj(v) && v.status !== 'unavailable') {
        const n = wavelengthNode(v);
        if (n) addEdge(id, 'wavelength', n);
      } else if (f.type === 'device' && isStr(v)) addEdge(id, 'device_profile', `DEV-${v}`);
      else if (f.type === 'objects' && Array.isArray(v)) {
        // v0.5.1: links inside channels, arms and the hardware assessment; a
        // channel's wavelength becomes a wavelength node (once per record).
        for (const it of v) {
          if (!isObj(it)) continue;
          for (const sf of spec.structs[f.struct].fields) {
            const x = it[sf.name];
            const rel = `${f.name}_${sf.name}`;
            const once = (to) => { if (!edges.some((e) => e.from === id && e.rel === rel && e.to === to)) addEdge(id, rel, to); };
            if (sf.type === 'ref' && isStr(x) && records.has(x)) once(x);
            else if (sf.type === 'refs' && Array.isArray(x)) x.forEach((y) => { if (isStr(y) && records.has(y)) once(y); });
            else if (sf.type === 'quantity' && sf.unit === 'wavelength' && isObj(x) && x.status !== 'unavailable') {
              const n = wavelengthNode(x);
              if (n && !edges.some((e) => e.from === id && e.rel === 'wavelength' && e.to === n)) addEdge(id, 'wavelength', n);
            }
          }
        }
      }
    }
  }
  return { spec, records, order, edges };
}

function fmtNum(x) {
  return Number.isInteger(x) ? String(x) : String(Math.round(x * 1000) / 1000);
}

/** Node id for a reported wavelength ("WL-630" or "WL-620-640"); null if not numeric. */
export function wavelengthNode(q) {
  const v = q.value;
  if (isNum(v)) return `WL-${fmtNum(v)}`;
  if (Array.isArray(v) && v.length === 2 && isNum(v[0]) && isNum(v[1])) return v[0] === v[1] ? `WL-${fmtNum(v[0])}` : `WL-${fmtNum(v[0])}-${fmtNum(v[1])}`;
  return null;
}

const NODE_KIND = { REG: 'region', WL: 'wavelength', DEV: 'device' };

/** Every node in the graph: records plus regions, wavelengths and device profiles. */
export function nodeInfo(index, id) {
  const r = index.records.get(id);
  if (r) return { id, kind: r.type, title: r.title, synthetic: r.synthetic };
  const pre = id.split('-')[0];
  const kind = NODE_KIND[pre];
  if (!kind) return null;
  const rest = id.slice(pre.length + 1);
  if (kind === 'region') { const reg = index.spec.regionByCode[rest]; return reg ? { id, kind, title: `${reg.name} (${reg.min_nm}–${reg.max_nm === 1000000 ? '1 mm' : `${reg.max_nm} nm`})`, synthetic: false } : null; }
  if (kind === 'wavelength') return { id, kind, title: `${rest.replace('-', '–')} nm`, synthetic: false };
  return { id, kind, title: `Device profile ${rest}`, synthetic: false };
}

/** Wavelength nodes link to the regions they fall in. */
function wavelengthRegions(index, wl) {
  const parts = wl.slice(3).split('-').map(Number);
  const lo = parts[0]; const hi = parts.length > 1 ? parts[1] : parts[0];
  return index.spec.regions.filter((r) => hi >= r.min_nm && lo < r.max_nm).map((r) => `REG-${r.code}`);
}

function allEdges(index) {
  if (index.allEdges) return index.allEdges;
  const out = [...index.edges];
  const wls = new Set(index.edges.filter((e) => e.rel === 'wavelength').map((e) => e.to));
  for (const wl of [...wls].sort()) for (const reg of wavelengthRegions(index, wl)) out.push({ from: wl, rel: 'in_region', to: reg });
  index.allEdges = out;
  return out;
}

/** Records related to a node, both directions, sorted by relation then id. */
export function related(index, id) {
  const out = [];
  for (const e of allEdges(index)) {
    if (e.from === id) out.push({ rel: e.rel, dir: 'out', id: e.to });
    else if (e.to === id) out.push({ rel: e.rel, dir: 'in', id: e.from });
  }
  const key = (x) => `${x.dir === 'out' ? 0 : 1}|${x.rel}|${x.id}`;
  return out.sort((a, b) => (key(a) < key(b) ? -1 : key(a) > key(b) ? 1 : 0));
}

const typeRank = (spec, t) => { const i = spec.order.indexOf(t); return i < 0 ? 99 : i; };
const cmp = (a, b) => (a < b ? -1 : a > b ? 1 : 0);

/**
 * Full-text search. Every query word must start a word of the record.
 * filters: { types, region, evidence, verification, objective, mode, synthetic }.
 */
export function search(index, query, filters = {}) {
  const q = tokens(query || '');
  const out = [];
  for (const id of index.order) {
    const r = index.records.get(id);
    if (filters.types && filters.types.length && !filters.types.includes(r.type)) continue;
    if (filters.synthetic === false && r.synthetic) continue;
    if (filters.synthetic === true && !r.synthetic) continue;
    const rec = r.rec;
    if (filters.region && !(Array.isArray(rec.regions) && rec.regions.includes(filters.region))) continue;
    if (filters.evidence && rec.evidence !== filters.evidence) continue;
    if (filters.verification && !(isObj(rec.verification) && rec.verification.status === filters.verification)) continue;
    if (filters.mode && !(Array.isArray(rec.related_modes) && rec.related_modes.includes(filters.mode))) continue;
    if (filters.objective) {
      const objs = [rec.objective, ...(Array.isArray(rec.objectives) ? rec.objectives : [])];
      if (!objs.includes(filters.objective) && id !== filters.objective) continue;
    }
    if (filters.system && !(r.type === 'targets' ? rec.system === filters.system : isStr(rec.target) && index.records.get(rec.target)?.rec.system === filters.system)) continue;
    if (q.length && !q.every((w) => r.tokens.some((t) => t.startsWith(w)))) continue;
    out.push(r);
  }
  return out.sort((a, b) => typeRank(index.spec, a.type) - typeRank(index.spec, b.type) || cmp(a.title.toLowerCase(), b.title.toLowerCase()) || cmp(a.id, b.id)).map((r) => r.id);
}

/** Counts of records per spectral region, per kind of record. */
export function regionSummary(index, code) {
  const ids = related(index, `REG-${code}`).filter((x) => x.dir === 'in' && index.records.has(x.id)).map((x) => x.id);
  const wl = related(index, `REG-${code}`).filter((x) => x.dir === 'in' && x.id.startsWith('WL-')).map((x) => x.id);
  for (const w of wl) for (const x of related(index, w)) if (x.dir === 'in' && index.records.has(x.id)) ids.push(x.id);
  const uniq = [...new Set(ids)];
  const by = {};
  for (const t of index.spec.order) by[t] = uniq.filter((id) => index.records.get(id).type === t).sort();
  return by;
}

// Graph node groups for filtering (PRD section 7).
export const GRAPH_GROUPS = [
  ['light', ['region', 'wavelength']], ['targets', ['targets']], ['mechanisms', ['mechanisms']],
  ['outcomes', ['effects', 'objectives', 'conditions']], ['researchers', ['researchers']], ['publications', ['publications']],
  ['protocols', ['protocols', 'recommendations', 'contraindications']], ['hardware', ['hardware', 'device']],
];
export const groupOf = (kind) => (GRAPH_GROUPS.find(([, ks]) => ks.includes(kind)) || ['other'])[0];
export const GRAPH_MAX_NODES = 60;

/**
 * Ego graph around a node: breadth first up to `depth` steps, keeping only
 * the groups in `groups` (the centre always stays). Returns nodes with their
 * distance and edges between kept nodes, capped at GRAPH_MAX_NODES.
 */
export function graph(index, center, depth = 1, groups = null) {
  const keep = (id) => { const n = nodeInfo(index, id); return n && (!groups || groups.includes(groupOf(n.kind))); };
  const dist = new Map([[center, 0]]);
  let frontier = [center];
  for (let d = 1; d <= depth; d++) {
    const next = [];
    for (const id of frontier) {
      for (const r of related(index, id)) {
        if (dist.has(r.id) || !keep(r.id)) continue;
        dist.set(r.id, d);
        next.push(r.id);
      }
    }
    frontier = next.sort();
  }
  const ranked = [...dist.entries()].map(([id, d]) => ({ id, d, n: nodeInfo(index, id) }))
    .sort((a, b) => a.d - b.d || cmp(groupOf(a.n.kind), groupOf(b.n.kind)) || cmp(a.id, b.id));
  const kept = ranked.slice(0, GRAPH_MAX_NODES);
  const ids = new Set(kept.map((x) => x.id));
  const edges = allEdges(index).filter((e) => ids.has(e.from) && ids.has(e.to));
  return { center, nodes: kept.map((x) => ({ ...x.n, distance: x.d })), edges, truncated: ranked.length - kept.length };
}

// ---------- categories ----------

const verif = (rec) => (isObj(rec.verification) ? rec.verification.status : 'unreviewed');
const AMOUNT = ['irradiance', 'illuminance', 'energy_density'];
const reported = (q) => isObj(q) && (q.status === 'reported' || q.status === 'derived');

/**
 * Which of the four kinds of protocol entry (PRD section 8) a record is:
 * established clinical protocol, published experimental conditions, or
 * unverified or incomplete. Reviewed practical recommendations are the
 * separate recommendation records.
 */
export function protocolCategory(rec) {
  const v = verif(rec);
  if (v === 'unreviewed' || v === 'superseded_or_withdrawn') return 'unverified';
  const c = recordCompleteness(rec);
  if (c.kind === 'summary') return 'summary';
  if (!c.complete) return 'unverified';
  if (rec.protocol_type === 'clinical' && rec.evidence === 'established_clinical_or_guideline' && (v === 'scientifically_reviewed' || v === 'approved_for_guidance')) return 'clinical';
  return 'experimental';
}

/** The v0.5.0 rule (kept for before/after reports): a wavelength or region, an amount and a duration. */
export function legacyComplete(rec) {
  const complete = reported(rec.wavelength) || (Array.isArray(rec.regions) && rec.regions.length > 0);
  return !!complete && AMOUNT.some((k) => reported(rec[k])) && reported(rec.duration);
}

// ---------- field states and completeness (v0.5.1) ----------

export const FIELD_STATES = ['reported', 'derived', 'conflicting', 'not_applicable', 'not_reported', 'source_inaccessible', 'unclassified', 'absent'];
export const FIELD_STATE_LABEL = {
  reported: 'Reported', derived: 'Derived', conflicting: 'Conflicting or unresolved', not_applicable: 'Not applicable', not_reported: 'Not reported',
  source_inaccessible: 'Source inaccessible', unclassified: 'Not reported (unclassified)', absent: 'Not recorded',
};

/** What is known about one parameter: reported, derived, conflicting, not applicable, not reported, source inaccessible, unclassified (no reason given) or absent. */
export function fieldState(q) {
  if (!isObj(q) || !isStr(q.status)) return 'absent';
  if (q.reason === 'conflicting') return 'conflicting';
  if (q.status === 'reported' || q.status === 'derived') return q.status;
  if (q.status === 'unavailable') return UNAVAILABLE_ONLY.includes(q.reason) ? q.reason : 'unclassified';
  return 'absent';
}
const hasValue = (q) => isObj(q) && (q.status === 'reported' || q.status === 'derived');
function channelsState(rec) {
  return Array.isArray(rec.channels) && rec.channels.some((c) => isObj(c) && hasValue(c.wavelength)) ? 'reported' : 'absent';
}

export const PROFILE_LABEL = {
  broadband_circadian: 'Broadband white light or daylight (circadian)', narrowband_visible: 'Narrowband visible light', tissue_pbm: 'Red or near-infrared on tissue (photobiomodulation)',
  uv: 'Ultraviolet', thermal_ir: 'Far infrared or heat', observational_or_review: 'Observational study or review (study-level summary)',
};
/** Requirement groups per kind of study: any one field of a group satisfies it. */
export const REQUIREMENTS = {
  broadband_circadian: [['spectrum', 'Spectrum or spectral metric', ['spd', 'melanopic_edi']], ['amount', 'Light at the eye (illuminance or melanopic EDI)', ['illuminance', 'melanopic_edi']], ['timing', 'Timing relative to sleep or wake', ['time_of_day']], ['duration', 'Exposure duration', ['duration']], ['schedule', 'Frequency or study period', ['frequency', 'period']]],
  narrowband_visible: [['wavelength', 'Peak wavelength or channels', ['wavelength', 'channels']], ['amount', 'Measured optical amount', ['irradiance', 'illuminance', 'energy_density', 'spectral_irradiance']], ['geometry', 'Geometry (distance, area or measurement plane)', ['distance', 'area', 'measurement_location']], ['duration', 'Exposure duration', ['duration']], ['timing', 'Timing (time of day or frequency)', ['time_of_day', 'frequency']]],
  tissue_pbm: [['wavelength', 'Optical bands', ['wavelength', 'channels']], ['dose', 'Irradiance or fluence', ['irradiance', 'energy_density']], ['duration', 'Exposure duration', ['duration']], ['geometry', 'Area, spot or distance', ['area', 'distance', 'source_dimensions']], ['site', 'Anatomical site', ['anatomical_location']], ['schedule', 'Frequency or treatment period', ['frequency', 'period']]],
  uv: [['spectrum', 'Waveband or spectrum', ['wavelength', 'spd', 'channels']], ['dose', 'Stated exposure quantity', ['energy_density', 'irradiance', 'weighted_dose', 'spectral_irradiance']], ['duration', 'Exposure duration or dose schedule', ['duration', 'weighted_dose']], ['site', 'Exposed site', ['anatomical_location']], ['schedule', 'Frequency or treatment period', ['frequency', 'period']]],
  thermal_ir: [['thermal', 'Thermal condition', ['thermal_condition']], ['duration', 'Exposure duration', ['duration']], ['schedule', 'Frequency or treatment period', ['frequency', 'period']]],
};
const satisfies = (st) => ['reported', 'derived', 'not_applicable'].includes(st);

/**
 * Scientific completeness of a protocol for its kind of study (separate from
 * device reproducibility, evidence quality and safety). kind: complete,
 * insufficient, summary (observational study or review: not a reproducible
 * protocol) or legacy (no profile: the v0.5.0 rule).
 */
export function recordCompleteness(rec) {
  const profile = isStr(rec.parameter_profile) && (REQUIREMENTS[rec.parameter_profile] || rec.parameter_profile === 'observational_or_review') ? rec.parameter_profile : null;
  if (!profile) return { profile: null, kind: 'legacy', complete: legacyComplete(rec), groups: [], missing: [] };
  if (profile === 'observational_or_review') return { profile, kind: 'summary', complete: false, groups: [], missing: [] };
  const groups = REQUIREMENTS[profile].map(([key, label, fields]) => {
    const states = fields.map((f) => {
      const st = f === 'channels' ? channelsState(rec) : fieldState(rec[f]);
      return { field: f, state: st, value: f !== 'channels' && st === 'conflicting' ? hasValue(rec[f]) : satisfies(st) && st !== 'not_applicable' };
    });
    // A value satisfies the group; not applicable satisfies it only when every field of the group is not applicable.
    const ok = states.some((x) => x.value) || states.every((x) => x.state === 'not_applicable');
    return { key, label, fields, states, satisfied: ok, not_applicable: ok && !states.some((x) => x.value) };
  });
  const missing = groups.filter((g) => !g.satisfied).map((g) => ({ key: g.key, label: g.label, states: g.states }));
  return { profile, kind: missing.length ? 'insufficient' : 'complete', complete: !missing.length, groups, missing };
}

/** Records the app treats as read-only science: high risk, or clinical. */
export function readOnly(rec) {
  return highRisk(rec) || rec.protocol_type === 'clinical';
}

const SUMMARY_BASIS = ['evidence_synthesis', 'observational_association', 'exposure_limit'];
/** A study-level summary (observational, review, guideline limit): nothing to reproduce on a device. */
export function isStudySummary(rec) {
  return rec.parameter_profile === 'observational_or_review' || SUMMARY_BASIS.includes(rec.exposure_basis);
}

/** A recommendation counts as reviewed guidance only when approved on both counts. */
export function recommendationCategory(rec) {
  return rec.status === 'approved' && verif(rec) === 'approved_for_guidance' ? 'reviewed' : 'not_approved';
}

/** High-risk records: never offered for automated execution (PRD section 10). */
export function highRisk(rec) {
  const uv = Array.isArray(rec.regions) && rec.regions.some((r) => ['UVC', 'UVB', 'UVA'].includes(r));
  return rec.ocular === true || uv;
}

/** Records connected to a lighting mode, and the reviewed recommendations among them. */
export function modeLinks(index, mode) {
  const ids = search(index, '', { mode });
  const rec = ids.filter((id) => index.records.get(id).type === 'recommendations' && recommendationCategory(index.records.get(id).rec) === 'reviewed');
  return { all: ids, reviewedRecommendations: rec };
}

// ---------- quantities ----------

/** A quantity in its canonical unit: { lo, hi } or null when unavailable. */
export function canonicalRange(spec, q, unitClass) {
  if (!reported(q)) return null;
  const f = spec.units[unitClass].units[q.unit];
  if (f === undefined) return null;
  const v = q.value;
  if (isNum(v)) return { lo: v * f, hi: v * f };
  if (Array.isArray(v) && v.length === 2 && isNum(v[0]) && isNum(v[1])) return { lo: v[0] * f, hi: v[1] * f };
  return null;
}

/** A quantity with its state, original notation, measurement place, uncertainty and reason (record details and summaries). */
export function describeQuantity(q) {
  const st = fieldState(q);
  if (st === 'absent') return 'Not recorded';
  const bits = [];
  const base = hasValue(q) ? formatQuantity(q) : FIELD_STATE_LABEL[st];
  if (st === 'conflicting' && hasValue(q)) bits.push('conflicting or unresolved');
  if (isStr(q.original) && q.original.trim()) bits.push(`as printed: ${q.original}`);
  if (isStr(q.measurement_location) && q.measurement_location.trim()) bits.push(`measured at ${q.measurement_location}`);
  if (isObj(q.uncertainty) && isStr(q.uncertainty.kind)) {
    const u = q.uncertainty; const v = u.value;
    const uv = isNum(v) ? fmtNum(v) : Array.isArray(v) && v.length === 2 ? `${fmtNum(v[0])}–${fmtNum(v[1])}` : '';
    bits.push(`${u.kind}${uv ? ` ${uv}` : ''}${isStr(u.note) && u.note ? ` (${u.note})` : ''}`);
  }
  if (isStr(q.reason_note) && q.reason_note.trim()) bits.push(q.reason_note);
  return bits.length ? `${base} (${bits.join('; ')})` : base;
}

export function formatQuantity(q) {
  if (!isObj(q) || q.status === 'unavailable' || q.status === undefined) return 'Unavailable';
  const v = q.value;
  const pair = Array.isArray(v) && v.length === 2 && isNum(v[0]) && isNum(v[1]);
  const val = isNum(v) ? fmtNum(v) : pair ? `${fmtNum(v[0])}–${fmtNum(v[1])}` : isStr(v) ? v : Array.isArray(v) ? `${v.length} points` : (q.description || 'Reported');
  const unit = (isNum(v) || pair) && isStr(q.unit) ? ` ${q.unit}` : '';
  return `${val}${unit}${q.status === 'derived' ? ' (derived)' : ''}`;
}

// ---------- feasibility (PRD section 9) ----------

export const FEAS_KIND = { wavelength: 1, bandwidth: 2, spd: 3, irradiance: 4, illuminance: 5, luminance: 6, duration: 7, energy_density: 8, area: 9, distance: 10 };
export const OUTCOME = { met: 0, notMet: 1, notPhysical: 2, deviceUnavailable: 3, deviceNotValidated: 4, notRequired: 5, protocolIncomplete: 6, needsReview: 7 };
export const OVERALL = { 1: 'achievable', 2: 'partial', 3: 'not_achievable', 4: 'insufficient' };
export const DEV = { unavailable: 0, validated: 1, notValidated: 2, unmeasured: 3 };
/** Comparison tolerance for a single reported peak wavelength with no bandwidth (a setting, not a published value). */
export const WAVELENGTH_TOL_NM = 10;

const calibratedInst = (inst) => !!inst && (inst.calibration_status === 'traceable' || inst.calibration_status === 'factory');
const mean = (xs) => xs.reduce((a, b) => a + b, 0) / xs.length;
function toMwCm2(v, unit) {
  const u = String(unit || '').replace(/²/g, '2').replace(/µ/g, 'u').replace(/\s+/g, '').toLowerCase();
  if (u === 'mw/cm2') return v;
  if (u === 'w/m2') return v * 0.1;
  if (u === 'uw/cm2') return v / 1000;
  return null;
}

/**
 * What a device is known to deliver, from its profile and measurements (the
 * v0.3.0 shapes). Synthetic measurements count only for a synthetic device
 * profile (id starting "synthetic-"), and the result is then marked synthetic.
 */
export function deviceCapabilities(profile, measurements = []) {
  const synthDevice = String(profile.id).startsWith('synthetic-');
  const mine = measurements.filter((m) => m.profile_id === profile.id && (synthDevice ? true : !m.synthetic));
  const validated = profile.calibration && profile.calibration.status === 'validated';
  const measuredStatus = validated ? DEV.validated : DEV.notValidated;
  const fromProfile = (v) => {
    if (!v || v.provenance === 'unavailable' || v.value === null || v.value === undefined) return { status: DEV.unavailable, value: null };
    if (v.provenance === 'measured') return { status: measuredStatus, value: v.value };
    return { status: DEV.unmeasured, value: v.value };
  };
  const best = (quantity, conv) => {
    let top = null; const distances = [];
    for (const m of mine) {
      if (!calibratedInst(m.instrument)) continue;
      for (const r of m.readings || []) {
        if (r.quantity !== quantity || !Array.isArray(r.values) || !r.values.length) continue;
        if (!synthDevice && r.provenance !== 'measured') continue;
        const x = conv(mean(r.values), r.unit);
        if (x === null || !isNum(x)) continue;
        if (top === null || x > top) top = x;
        if (m.geometry && isNum(m.geometry.distance_cm)) distances.push(m.geometry.distance_cm);
      }
    }
    return { top, distances };
  };
  const cap = {};
  const peaks = fromProfile(profile.optical && profile.optical.peak_wavelengths);
  const pv = Array.isArray(peaks.value) ? peaks.value.filter(isNum) : isNum(peaks.value) ? [peaks.value] : [];
  cap.wavelength = { status: pv.length ? peaks.status : DEV.unavailable, peaks: pv };
  const irr = best('irradiance', toMwCm2);
  cap.irradiance = irr.top !== null ? { status: measuredStatus, max: irr.top } : (() => { const p = fromProfile(profile.optical && profile.optical.irradiance); return isNum(p.value) ? { status: p.status, max: p.value } : { status: DEV.unavailable, max: null }; })();
  const lux = best('illuminance', (v, u) => (/^(lx|lux)$/i.test(String(u).trim()) ? v : null));
  cap.illuminance = lux.top !== null ? { status: measuredStatus, max: lux.top } : (() => { const p = fromProfile(profile.optical && profile.optical.max_illuminance); return isNum(p.value) ? { status: p.status, max: p.value } : { status: DEV.unavailable, max: null }; })();
  const lum = best('luminance', (v, u) => (/^cd\/m2$|^cd\/m²$|^nits?$/i.test(String(u).trim()) ? v : null));
  cap.luminance = lum.top !== null ? { status: measuredStatus, max: lum.top } : (() => { const p = fromProfile(profile.optical && profile.optical.max_luminance); return isNum(p.value) ? { status: p.status, max: p.value } : { status: DEV.unavailable, max: null }; })();
  const w = fromProfile(profile.display && profile.display.active_area_width);
  const h = fromProfile(profile.display && profile.display.active_area_height);
  cap.area = isNum(w.value) && isNum(h.value) ? { status: Math.max(w.status, h.status) === DEV.validated ? DEV.validated : (w.status === DEV.unmeasured || h.status === DEV.unmeasured ? DEV.unmeasured : DEV.notValidated), max: (w.value * h.value) / 100 } : { status: DEV.unavailable, max: null };
  const ds = [...new Set([...irr.distances, ...lux.distances])].sort((a, b) => a - b);
  cap.distance = { status: ds.length ? measuredStatus : DEV.unavailable, distances: ds };
  const spd = mine.some((m) => m.spectrum && m.spectrum.spectrometer_calibrated && m.spectrum.kind === 'absolute' && Array.isArray(m.spectrum.values) && m.spectrum.values.length);
  cap.spd = { status: spd ? measuredStatus : DEV.unavailable };
  cap.bandwidth = { status: DEV.unavailable, min: null };
  cap.synthetic = synthDevice;
  cap.validated = !!validated;
  return cap;
}

const KIND_LABEL = { wavelength: 'Wavelength', bandwidth: 'Bandwidth', spd: 'Spectral power distribution', irradiance: 'Irradiance', illuminance: 'Illuminance', luminance: 'Luminance', duration: 'Exposure duration', energy_density: 'Energy density', area: 'Illuminated area', distance: 'Exposure distance' };
export const FEAS_ORDER = ['wavelength', 'bandwidth', 'spd', 'irradiance', 'illuminance', 'luminance', 'duration', 'energy_density', 'area', 'distance'];

/**
 * Compares a protocol (or recommendation) with a device's capabilities
 * through the core. Returns { overall, rows, missing, hardware, synthetic }.
 * `core` is the wrapped core (feasWavelength, feasParam, feasEnergy,
 * feasOverall, feasEmitted, fill).
 */
export function feasibility(core, spec, rec, cap, index = null) {
  const rows = [];
  const push = (kind, req, lo, hi, outcome, device, extra = {}) => rows.push({ kind, label: KIND_LABEL[kind], required: req, lo, hi, outcome, device, ...extra });
  // Wavelength: every listed region must be one a display emits; then the reported range against measured peaks.
  const regions = Array.isArray(rec.regions) ? rec.regions.filter((r) => spec.regionByCode[r]) : [];
  const dark = regions.filter((r) => !core.feasEmitted(spec.regionByCode[r].min_nm, Math.min(spec.regionByCode[r].max_nm, 1e6)));
  const wl = canonicalRange(spec, rec.wavelength, 'wavelength');
  const bw = canonicalRange(spec, rec.bandwidth, 'bandwidth');
  let wlo = null; let whi = null; let wreq = 0;
  if (wl) {
    wreq = 1;
    if (wl.lo === wl.hi) { const half = bw ? bw.hi / 2 : WAVELENGTH_TOL_NM; wlo = wl.lo - half; whi = wl.hi + half; } else { wlo = wl.lo; whi = wl.hi; }
  }
  core.fill(2, cap.wavelength.peaks);
  const devPeaks = cap.wavelength.peaks.length ? `${cap.wavelength.peaks.join(', ')} nm` : 'Unavailable';
  // v0.5.1: discrete channels (for example blue 415 nm + red 660 nm) are judged one by one, so every channel must be met.
  const chans = Array.isArray(rec.channels) ? rec.channels.filter((c) => isObj(c) && canonicalRange(spec, c.wavelength, 'wavelength')) : [];
  if (chans.length) {
    let anyDark = false;
    for (const c of chans) {
      const cw = canonicalRange(spec, c.wavelength, 'wavelength');
      const cb = canonicalRange(spec, c.bandwidth, 'bandwidth');
      let lo = cw.lo; let hi = cw.hi;
      if (cw.lo === cw.hi) { const half = cb ? cb.hi / 2 : WAVELENGTH_TOL_NM; lo = cw.lo - half; hi = cw.hi + half; }
      const cDark = !core.feasEmitted(lo, hi);
      if (cDark) anyDark = true;
      const o = cDark ? OUTCOME.notPhysical : core.feasWavelength(1, lo, hi, cap.wavelength.status);
      push('wavelength', formatQuantity(c.wavelength), lo, hi, o, devPeaks, { channel: String(c.label), label: `${KIND_LABEL.wavelength} (${c.label})`, dark: [], tolerance: cw.lo === cw.hi && !cb ? WAVELENGTH_TOL_NM : null });
    }
    if (dark.length && !anyDark) push('wavelength', regions.map((r) => spec.regionByCode[r].name).join(', '), null, null, OUTCOME.notPhysical, devPeaks, { dark, tolerance: null });
  } else {
    let wOut;
    if (dark.length) wOut = OUTCOME.notPhysical;
    else if (wreq) wOut = core.feasWavelength(1, wlo, whi, cap.wavelength.status);
    else wOut = regions.length ? OUTCOME.notRequired : OUTCOME.protocolIncomplete;
    push('wavelength', wl ? formatQuantity(rec.wavelength) : (regions.length ? regions.map((r) => spec.regionByCode[r].name).join(', ') : 'Unavailable'), wlo, whi, wOut,
      devPeaks, { dark, tolerance: wl && wl.lo === wl.hi && !bw ? WAVELENGTH_TOL_NM : null });
  }
  // Bandwidth (upper bound) and spectral power distribution.
  if (rec.bandwidth !== undefined) push('bandwidth', formatQuantity(rec.bandwidth), bw ? 0 : null, bw ? bw.hi : null, core.feasParam(2, bw ? 1 : 0, bw ? 0 : 0, bw ? bw.hi : 0, cap.bandwidth.status, cap.bandwidth.min ?? 0, cap.bandwidth.min ?? 0), 'Unavailable');
  if (rec.spd !== undefined) { const r = isObj(rec.spd) && rec.spd.status === 'reported' ? 1 : 0; push('spd', r ? (rec.spd.description || 'Reported') : 'Unavailable', null, null, core.feasParam(3, r, 0, 0, cap.spd.status, 0, 0), cap.spd.status ? 'Measured spectrum' : 'Unavailable'); }
  // Amounts.
  const amount = (kind, k, devCap) => {
    if (rec[k] === undefined) return null;
    const r = canonicalRange(spec, rec[k], k);
    const o = core.feasParam(FEAS_KIND[k], r ? 1 : 0, r ? r.lo : 0, r ? r.hi : 0, devCap.status, 0, devCap.max ?? 0);
    const diff = r && devCap.max !== null && isNum(devCap.max) && r.lo > 0 ? { difference: devCap.max - r.lo, ratio: devCap.max / r.lo } : {};
    push(kind, formatQuantity(rec[k]), r ? r.lo : null, r ? r.hi : null, o, devCap.max !== null && isNum(devCap.max) ? `${fmtNum(devCap.max)} ${spec.units[k].canonical} (most measured)` : 'Unavailable', diff);
    return o;
  };
  // Irradiance: reported, or derived from energy density and duration (single values only).
  let irrOut;
  const ed = canonicalRange(spec, rec.energy_density, 'energy_density');
  const dur = canonicalRange(spec, rec.duration, 'duration');
  if (rec.irradiance !== undefined && !reported(rec.irradiance) && ed && dur && ed.lo === ed.hi && dur.lo === dur.hi && dur.lo > 0) {
    const need = (ed.lo * 1000) / dur.lo;
    irrOut = core.feasParam(4, 2, need, need, cap.irradiance.status, 0, cap.irradiance.max ?? 0);
    push('irradiance', `${fmtNum(need)} mW/cm2 (derived from energy density and duration)`, need, need, irrOut, cap.irradiance.max !== null ? `${fmtNum(cap.irradiance.max)} mW/cm2 (most measured)` : 'Unavailable', cap.irradiance.max !== null ? { difference: cap.irradiance.max - need, ratio: cap.irradiance.max / need, derived: true } : { derived: true });
  } else irrOut = amount('irradiance', 'irradiance', cap.irradiance);
  amount('illuminance', 'illuminance', cap.illuminance);
  amount('luminance', 'luminance', cap.luminance);
  let durOut = null;
  if (rec.duration !== undefined) {
    durOut = core.feasParam(7, dur ? 1 : 0, dur ? dur.lo : 0, dur ? dur.hi : 0, DEV.validated, 0, 0);
    push('duration', formatQuantity(rec.duration), dur ? dur.lo : null, dur ? dur.hi : null, durOut, 'App sessions: 10 s to 180 min');
  }
  if (rec.energy_density !== undefined) {
    const o = core.feasEnergy(ed ? 1 : 0, irrOut ?? OUTCOME.notRequired, durOut ?? OUTCOME.notRequired);
    push('energy_density', formatQuantity(rec.energy_density), ed ? ed.lo : null, ed ? ed.hi : null, o, 'Follows irradiance and duration');
  }
  amount('area', 'area', cap.area);
  if (rec.distance !== undefined) {
    const r = canonicalRange(spec, rec.distance, 'distance');
    let near = null;
    if (r && cap.distance.distances.length) near = cap.distance.distances.reduce((a, b) => (Math.abs(b - r.lo) < Math.abs(a - r.lo) ? b : a));
    const o = core.feasParam(10, r ? 1 : 0, r ? r.lo : 0, r ? r.hi : 0, near === null ? DEV.unavailable : cap.distance.status, near ?? 0, near ?? 0);
    push('distance', formatQuantity(rec.distance), r ? r.lo : null, r ? r.hi : null, o, cap.distance.distances.length ? `Measured at ${cap.distance.distances.join(', ')} cm` : 'Unavailable');
  }
  core.fill(2, rows.map((x) => FEAS_KIND[x.kind]));
  core.fill(3, rows.map((x) => x.outcome));
  let overall = OVERALL[core.feasOverall()];
  const notes = [];
  if (isStudySummary(rec)) { if (!rows.some((x) => x.outcome === OUTCOME.notPhysical)) overall = 'insufficient'; notes.push('Study-level summary, not a reproducible protocol: nothing to reproduce on a device.'); }
  if (hasValue(rec.melanopic_edi)) {
    notes.push('Melanopic EDI is reported; no device profile holds a measured melanopic EDI, so this cannot be judged. Photopic illuminance alone does not establish melanopic equivalence.');
    if (overall === 'achievable') overall = 'insufficient';
  }
  if (readOnly(rec)) notes.push('Read-only: clinical or high-risk record. The app never runs it, whatever the device can do.');
  const missing = rows.filter((x) => x.outcome === OUTCOME.deviceUnavailable || x.outcome === OUTCOME.deviceNotValidated).map((x) => x.kind);
  const hardware = [];
  for (const r of dark) hardware.push(`A dedicated ${spec.regionByCode[r].name} source: consumer displays emit visible light (400 to 750 nm) only.`);
  if (index && Array.isArray(rec.equipment)) {
    for (const h of rec.equipment) { const n = index.records.get(h); if (n && n.rec.kind !== 'consumer_display') hardware.push(`${n.title} (${String(n.rec.kind).replace(/_/g, ' ')}), named by the protocol.`); }
  }
  return { overall, rows, missing, hardware, notes, synthetic: cap.synthetic || rec.synthetic === true };
}

// ---------- study-specific hardware assessment (v0.5.1) ----------

export const HW_CLASS_ORDER = ['used_in_study', 'candidate_unverified', 'physically_compatible', 'partial_or_incompatible', 'clinical_only'];
export const HW_CLASS_LABEL = {
  used_in_study: 'Hardware used in the cited study', candidate_unverified: 'Candidate hardware, unverified', physically_compatible: 'Physical compatibility established by measurement',
  partial_or_incompatible: 'Partial or incompatible', clinical_only: 'Clinical-only or high-risk',
};
export const HW_HEADING = 'Study-specific hardware assessment';

// ---------- spectral interactions, exposure sources and mechanism status (v0.5.2) ----------

/** The three kinds of relationship between two effects, as the records carry them. */
export const INTERACTION_FIELDS = [
  ['complementary_with', 'Complementary with'],
  ['antagonistic_to', 'Antagonistic to'],
  ['additive_with', 'Additive with'],
];
export const EXPOSURE_SOURCE_LABEL = {
  electronic_display: 'Electronic display (phone, tablet, monitor)', dedicated_red_device: 'Dedicated red-light device', dedicated_nir_device: 'Dedicated near-infrared device',
  natural_daylight: 'Natural daylight', specialized_equipment: 'Other specialised optical equipment',
};
export const SOURCE_APPLICABILITY_LABEL = {
  used_in_study: 'Used in the cited study', emits_the_band: 'Emits this spectral region (output not verified)', partial: 'Covers part of this exposure only',
  cannot_emit_the_band: 'Cannot emit this spectral region', not_assessed: 'Not assessed',
};
export const MECHANISM_STATUS_LABEL = {
  established: 'Established', proposed: 'Proposed', contested: 'Contested: competing interpretations', hypothesis: 'Hypothesis, untested',
};
/** Interactions of one effect: [{ field, label, items }], empty groups dropped. */
export function interactionGroups(rec) {
  return INTERACTION_FIELDS.map(([field, label]) => ({ field, label, items: Array.isArray(rec[field]) ? rec[field].filter(isObj) : [] })).filter((g) => g.items.length);
}
/** Exposure-source rows of a record, in the spec's order. */
export function exposureSources(spec, rec) {
  const order = spec.enums.exposure_source;
  const items = Array.isArray(rec.exposure_sources) ? rec.exposure_sources.filter(isObj) : [];
  return [...items].sort((a, b) => order.indexOf(a.source) - order.indexOf(b.source));
}
/** True when no listed source other than the study's own can give this exposure. */
export function displayCannotReproduce(rec) {
  const d = (Array.isArray(rec.exposure_sources) ? rec.exposure_sources : []).find((x) => isObj(x) && x.source === 'electronic_display');
  return !!d && d.applicability === 'cannot_emit_the_band';
}

/**
 * The hardware assessment of a recommendation, grouped by class. A consumer
 * display with a device profile is shown as physically compatible only when
 * the stored class says so AND judge(profileId, protocolRecord) returns
 * "achievable" for every linked protocol (validated measurements); otherwise
 * it is shown as a candidate with measurement pending. Returns [] when the
 * record has no assessment.
 */
export function hardwareAssessment(index, rec, judge = null) {
  if (!Array.isArray(rec.hardware_assessment)) return [];
  const items = rec.hardware_assessment.filter(isObj).map((it) => {
    const h = index.records.get(it.hardware);
    const hw = h ? h.rec : null;
    const protos = (Array.isArray(it.protocols) ? it.protocols : []).filter((x) => index.records.has(x));
    let shown = HW_CLASS_ORDER.includes(it.class) ? it.class : 'candidate_unverified';
    let note = null;
    if (shown === 'physically_compatible' && hw && hw.kind === 'consumer_display') {
      const ok = !!(hw.device_profile && judge && protos.length && protos.every((p) => judge(hw.device_profile, index.records.get(p).rec) === 'achievable'));
      if (!ok) { shown = 'candidate_unverified'; note = 'Measurement pending: the device\'s validated calibration does not show the published requirements met.'; }
    }
    return { hardware: it.hardware, name: h ? h.title : String(it.hardware), kind: hw ? hw.kind : null, stored_class: it.class, shown_class: shown, protocols: protos.map((p) => ({ id: p, title: index.records.get(p).title })), reason: isStr(it.reason) ? it.reason : '', measurement: isStr(it.measurement) ? it.measurement : null, note };
  });
  return HW_CLASS_ORDER.map((c) => ({ class: c, label: HW_CLASS_LABEL[c], items: items.filter((x) => x.shown_class === c) })).filter((g) => g.items.length);
}

// ---------- exports ----------

const esc = (s) => String(s).replace(/[{}\\]/g, '');
/** References as BibTeX, RIS, CSL-JSON or plain text. Synthetic records say so. */
export function exportReferences(index, ids, format) {
  const pubs = ids.map((id) => index.records.get(id)).filter((r) => r && r.type === 'publications');
  if (format === 'csl') {
    return JSON.stringify(pubs.map((r) => {
      const p = r.rec;
      const o = { id: p.id, type: 'article-journal', title: p.title, author: (p.authors || []).map((a) => ({ literal: a })) };
      if (Number.isInteger(p.year)) o.issued = { 'date-parts': [[p.year]] };
      if (p.journal) o['container-title'] = p.journal;
      if (p.doi) o.DOI = p.doi;
      if (p.pmid) o.PMID = p.pmid;
      if (p.url) o.URL = p.url;
      if (r.synthetic) o.note = 'SYNTHETIC test record, not a real publication';
      return o;
    }), null, 2);
  }
  if (format === 'bibtex') {
    return pubs.map((r) => {
      const p = r.rec;
      const f = [['title', p.title], ['author', (p.authors || []).join(' and ')], ['journal', p.journal], ['year', Number.isInteger(p.year) ? String(p.year) : null], ['doi', p.doi], ['pmid', p.pmid], ['url', p.url], ['note', r.synthetic ? 'SYNTHETIC test record, not a real publication' : null]]
        .filter(([, v]) => v).map(([k, v]) => `  ${k} = {${esc(v)}}`);
      return `@article{${p.id},\n${f.join(',\n')}\n}`;
    }).join('\n\n');
  }
  if (format === 'ris') {
    return pubs.map((r) => {
      const p = r.rec;
      const l = ['TY  - JOUR', `ID  - ${p.id}`, `TI  - ${p.title}`, ...(p.authors || []).map((a) => `AU  - ${a}`)];
      if (p.journal) l.push(`JO  - ${p.journal}`);
      if (Number.isInteger(p.year)) l.push(`PY  - ${p.year}`);
      if (p.doi) l.push(`DO  - ${p.doi}`);
      if (p.url) l.push(`UR  - ${p.url}`);
      if (r.synthetic) l.push('N1  - SYNTHETIC test record, not a real publication');
      l.push('ER  - ');
      return l.join('\n');
    }).join('\n');
  }
  return pubs.map((r) => citation(r.rec) + (r.synthetic ? ' [SYNTHETIC test record]' : '')).join('\n');
}

export function citation(p) {
  const a = (p.authors || []);
  const who = a.length > 3 ? `${a.slice(0, 3).join(', ')}, et al.` : a.join(', ');
  return `${who}. ${p.title}. ${p.journal ? `${p.journal}. ` : ''}${Number.isInteger(p.year) ? `${p.year}.` : ''}${p.doi ? ` doi:${p.doi}` : ''}`.replace(/\s+/g, ' ').trim();
}

/** Links to the original publication: DOI, PubMed and source URL. */
export function publicationLinks(p) {
  const out = [];
  if (isStr(p.doi)) out.push({ label: `doi:${p.doi}`, url: `https://doi.org/${p.doi}` });
  if (isStr(p.pmid)) out.push({ label: `PubMed ${p.pmid}`, url: `https://pubmed.ncbi.nlm.nih.gov/${p.pmid}/` });
  if (isStr(p.url)) out.push({ label: 'Source', url: p.url });
  return out;
}

export const SITE = 'https://jalam1001.github.io/virtual-light-panel/';
/** Permanent deep link to a record (stable id). */
export const deepLink = (id) => `${SITE}#kb/${encodeURIComponent(id)}`;

/** A Markdown summary of a record and its relations, for reuse (for example in the monograph). */
export function summaryMarkdown(index, id) {
  const r = index.records.get(id);
  if (!r) return '';
  const spec = index.spec;
  const lines = [`## ${r.title}`, '', `Record ${id} (${spec.types[r.type].label}) · dataset ${r.dataset} · ${deepLink(id)}`];
  if (r.synthetic) lines.push('', '**SYNTHETIC test record. Not scientific evidence.**');
  lines.push('');
  for (const f of spec.types[r.type].fields) {
    const v = r.rec[f.name];
    if (v === undefined || v === null || f.name === spec.types[r.type].title_field) continue;
    let s;
    if (['quantity', 'tquantity', 'spd'].includes(f.type)) s = isObj(v) && (v.reason || v.original || v.measurement_location || v.uncertainty || v.reason_note) ? describeQuantity(v) : formatQuantity(v);
    else if (f.type === 'objects') s = Array.isArray(v) && v.length ? v.filter(isObj).map((it) => structText(index, f.struct, it)).join('; ') : null;
    else if (Array.isArray(v)) s = v.length ? v.join('; ') : null;
    else if (isObj(v)) s = null;
    else s = String(v);
    if (s) lines.push(`- ${f.name.replace(/_/g, ' ')}: ${s}`);
  }
  lines.push(`- verification: ${verif(r.rec)}`);
  if (r.type === 'protocols') {
    const c = recordCompleteness(r.rec);
    if (c.kind === 'summary') lines.push(`- completeness: ${PROFILE_LABEL[c.profile]}: study-level summary, not a reproducible protocol`);
    else if (c.kind !== 'legacy') lines.push(`- completeness: ${PROFILE_LABEL[c.profile]}: ${c.complete ? 'complete for this kind of study' : `missing ${c.missing.map((m) => `${m.label} (${m.states.map((x) => `${x.field.replace(/_/g, ' ')}: ${FIELD_STATE_LABEL[x.state]}`).join(', ')})`).join('; ')}`}`);
  }
  const rel = related(index, id).filter((x) => index.records.has(x.id));
  if (rel.length) {
    lines.push('', 'Related records:');
    for (const x of rel) lines.push(`- ${x.dir === 'out' ? x.rel : `${x.rel} of`}: ${index.records.get(x.id).title} (${x.id})`);
  }
  const pubs = rel.filter((x) => index.records.get(x.id).type === 'publications').map((x) => x.id);
  if (r.type === 'publications') pubs.unshift(id);
  if (pubs.length) lines.push('', 'References:', ...exportReferences(index, [...new Set(pubs)], 'text').split('\n').map((l) => `- ${l}`));
  return lines.join('\n');
}

/** One channel, arm or hardware item as one line of text. */
export function structText(index, struct, it) {
  const t = (x) => (index.records.has(x) ? index.records.get(x).title : String(x));
  if (struct === 'channel') {
    const extra = ['bandwidth', 'irradiance', 'spectral_irradiance', 'energy_density', 'optical_power'].filter((k) => isObj(it[k])).map((k) => `${k.replace(/_/g, ' ')} ${describeQuantity(it[k])}`);
    return `${it.label}: ${describeQuantity(it.wavelength)}${extra.length ? `, ${extra.join(', ')}` : ''}`;
  }
  if (struct === 'arm') return `${it.label} (${String(it.role || '').replace(/_/g, ' ')}${Number.isInteger(it.n) ? `, n = ${it.n}` : ''})${isStr(it.description) && it.description ? `: ${it.description}` : ''}${isStr(it.protocol) ? ` [${it.protocol}]` : ''}`;
  if (struct === 'interaction') return `${t(it.effect)} (${String(it.evidence || '').replace(/_/g, ' ')})${isStr(it.finding) && it.finding ? `: ${it.finding}` : ''}${isStr(it.context) && it.context ? ` [${it.context}]` : ''}`;
  if (struct === 'source_item') return `${EXPOSURE_SOURCE_LABEL[it.source] || it.source}: ${SOURCE_APPLICABILITY_LABEL[it.applicability] || it.applicability}${isStr(it.reason) && it.reason ? ` (${it.reason})` : ''}${isStr(it.calibration) && it.calibration ? ` Calibration: ${it.calibration}` : ''}`;
  if (struct === 'hardware_item') return `${t(it.hardware)}: ${HW_CLASS_LABEL[it.class] || it.class}${isStr(it.reason) && it.reason ? ` (${it.reason})` : ''}`;
  return '';
}

/** Error and warning text for a code (data/schemas/knowledge/messages.json). */
export function describe(messages, e) {
  const t = messages[e.code] || e.code;
  return `${e.path ? `${e.path}: ` : ''}${t}${e.detail ? ` (${e.detail})` : ''}`;
}
