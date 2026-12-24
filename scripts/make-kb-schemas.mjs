// Builds the knowledge JSON Schemas, the dataset templates and the field
// reference from data/schemas/knowledge/spec.json (the single source).
//
//   node scripts/make-kb-schemas.mjs          write the files
//   node scripts/make-kb-schemas.mjs --check  fail if any file is out of date
//
// The apps validate with the spec itself (web/js/knowledge.js and
// android/.../data/Knowledge.kt). The JSON Schemas are for authors and
// external tools; they express the structure, while cross-record rules
// (references, duplicates, synthetic labels) are checked by the apps.
import { readFileSync, writeFileSync, mkdirSync, existsSync } from 'node:fs';

const root = new URL('../', import.meta.url);
const spec = JSON.parse(readFileSync(new URL('data/schemas/knowledge/spec.json', root), 'utf8'));
const BASE = 'https://jalam1001.github.io/virtual-light-panel/data/schemas/knowledge/';
const out = new Map();
const put = (path, obj) => out.set(path, typeof obj === 'string' ? obj : `${JSON.stringify(obj, null, 2)}\n`);

// ---------- common definitions ----------
const provRef = { type: 'object', description: 'Where a value comes from: a publication id and the place in it (table, figure, page), or a note. v0.5.1: source_url (a stable address of the source), derivation (formula and inputs) and checked_at.', properties: { publication: { type: ['string', 'null'] }, location: { type: ['string', 'null'] }, note: { type: ['string', 'null'] }, source_url: { type: ['string', 'null'], pattern: '^https?://' }, derivation: { type: ['string', 'null'] }, checked_at: { type: ['string', 'null'] } } };
// v0.5.1 optional keys shared by every quantity, text quantity and spectrum.
const qExtras = {
  reason: { enum: [...spec.enums.field_reason, null], description: 'Why the value is missing or unresolved. not_reported, source_inaccessible and not_applicable only with status unavailable; conflicting with any status.' },
  reason_note: { type: ['string', 'null'] }, original: { type: ['string', 'null'], description: 'The notation as printed in the source.' },
  measurement_location: { type: ['string', 'null'], description: 'Where the value was measured (cornea, eye level vertical plane, skin surface).' },
  uncertainty: { type: ['object', 'null'], required: ['kind'], properties: { kind: { enum: spec.enums.uncertainty_kind }, value: { oneOf: [{ type: 'number', minimum: 0 }, { type: 'array', minItems: 2, maxItems: 2, items: { type: 'number' } }, { type: 'null' }] }, note: { type: ['string', 'null'] } } },
};
const defs = {
  provenance_of_value: provRef,
  verification: { type: 'object', required: ['status'], properties: { status: { $ref: '#/$defs/enum_verification' }, reviewed_by: { type: ['string', 'null'] }, reviewed_at: { type: ['string', 'null'] }, note: { type: ['string', 'null'] } } },
  provenance: { type: 'object', description: 'Who prepared the record, from what.', properties: { source: { type: ['string', 'null'] }, prepared_by: { type: ['string', 'null'] }, prepared_at: { type: ['string', 'null'] }, note: { type: ['string', 'null'] } } },
  monograph: { type: 'array', description: 'Optional cross-references to the Human Vitality and Healthspan monograph.', items: { type: 'object', required: ['module'], properties: { module: { type: 'string' }, section: { type: ['string', 'null'] }, anchor: { type: ['string', 'null'] }, url: { type: ['string', 'null'] } } } },
  tquantity: {
    type: 'object', required: ['status'], description: 'A reported text parameter (for example time of day) or explicitly unavailable.',
    properties: { status: { enum: ['reported', 'unavailable'] }, value: { type: ['string', 'null'] }, provenance: { $ref: '#/$defs/provenance_of_value' }, ...qExtras },
    allOf: [{ if: { properties: { status: { const: 'unavailable' } } }, then: { properties: { value: { const: null } } }, else: { required: ['value', 'provenance'] } }],
  },
  spd: {
    type: 'object', required: ['status'], description: 'A spectral power distribution: [wavelength nm, value] pairs, or a description of where it is given, or unavailable.',
    properties: { status: { enum: ['reported', 'unavailable'] }, value: { type: ['array', 'null'], items: { type: 'array', minItems: 2, maxItems: 2, items: { type: 'number' } }, minItems: 2 }, unit: { type: ['string', 'null'] }, description: { type: ['string', 'null'] }, provenance: { $ref: '#/$defs/provenance_of_value' }, ...qExtras },
    allOf: [{ if: { properties: { status: { const: 'unavailable' } } }, then: { properties: { value: { const: null } } }, else: { required: ['provenance'] } }],
  },
};
for (const [name, values] of Object.entries(spec.enums)) defs[`enum_${name}`] = { enum: values };
for (const [cls, u] of Object.entries(spec.units)) {
  const num = cls === 'count' ? { type: 'integer', minimum: 0 } : { type: 'number', minimum: 0 };
  defs[`q_${cls}`] = {
    type: 'object', required: ['status'],
    description: `A ${cls.replace('_', ' ')} quantity in ${Object.keys(u.units).join(', ')} (canonical ${u.canonical}): a value or [low, high] range with unit and provenance, or explicitly unavailable (value null, never zero).`,
    properties: { status: { enum: ['reported', 'derived', 'unavailable'] }, value: { oneOf: [num, { type: 'array', minItems: 2, maxItems: 2, items: num }, { type: 'null' }] }, unit: { enum: [...Object.keys(u.units), null] }, provenance: { $ref: '#/$defs/provenance_of_value' }, ...qExtras },
    allOf: [{ if: { properties: { status: { const: 'unavailable' } } }, then: { properties: { value: { const: null } } }, else: { required: ['value', 'unit', 'provenance'] } }],
  };
}
// v0.5.1 structured list items (channels, study arms, hardware assessment).
for (const [name, st] of Object.entries(spec.structs || {})) {
  const props = {};
  for (const f of st.fields) props[f.name] = fieldSchema(f, '', true);
  defs[`struct_${name}`] = { type: 'object', description: st.description, required: st.fields.filter((f) => f.required).map((f) => f.name), properties: props };
}
put('data/schemas/knowledge/common.schema.json', { $schema: 'https://json-schema.org/draft/2020-12/schema', $id: `${BASE}common.schema.json`, title: 'VLP knowledge: shared definitions', description: 'Generated from spec.json by scripts/make-kb-schemas.mjs. Do not edit.', $defs: defs });

// ---------- record schemas ----------
function fieldSchema(f, prefix, local = false) {
  const c = (d) => (local ? `#/$defs/${d}` : `common.schema.json#/$defs/${d}`);
  switch (f.type) {
    case 'id': return { type: 'string', pattern: `^${prefix}-[A-Z0-9]+(-[A-Z0-9]+)*$` };
    case 'string': return f.max ? { type: 'string', maxLength: f.max } : { type: 'string' };
    case 'text': return { type: 'string' };
    case 'strings': return { type: 'array', items: { type: 'string', minLength: 1 }, ...(f.min ? { minItems: f.min } : {}) };
    case 'int': return { type: 'integer', ...(f.min !== undefined ? { minimum: f.min } : {}), ...(f.max !== undefined ? { maximum: f.max } : {}) };
    case 'bool': return { type: 'boolean', ...(f.default !== undefined ? { default: f.default } : {}) };
    case 'enum': return { $ref: c(`enum_${f.enum}`), ...(f.default !== undefined ? { default: f.default } : {}) };
    case 'enums': return { type: 'array', uniqueItems: true, items: { $ref: c(`enum_${f.enum}`) }, ...(f.min ? { minItems: f.min } : {}) };
    case 'ref': return { type: 'string', pattern: `^${spec.types[f.to].prefix}-`, description: `Id of a ${spec.types[f.to].label.toLowerCase()} record` };
    case 'refs': return { type: 'array', uniqueItems: true, items: { type: 'string', pattern: `^${spec.types[f.to].prefix}-` }, description: `Ids of ${spec.types[f.to].label.toLowerCase()} records`, ...(f.min ? { minItems: f.min } : {}) };
    case 'url': return { type: 'string', pattern: '^https?://' };
    case 'doi': return { type: 'string', pattern: '^10\\.\\d{4,9}/\\S+$' };
    case 'pmid': return { type: 'string', pattern: '^[1-9]\\d{0,8}$' };
    case 'quantity': return { $ref: c(`q_${f.unit}`) };
    case 'tquantity': return { $ref: c('tquantity') };
    case 'spd': return { $ref: c('spd') };
    case 'verification': return { $ref: c('verification') };
    case 'provenance': return { $ref: c('provenance') };
    case 'monograph': return { $ref: c('monograph') };
    case 'device': return { type: 'string', pattern: '^[a-z0-9][a-z0-9-]*$', description: 'A device calibration profile id (calibration/devices/)' };
    case 'objects': return { type: 'array', items: { $ref: c(`struct_${f.struct}`) }, ...(f.min ? { minItems: f.min } : {}) };
    default: throw new Error(`unknown field type ${f.type}`);
  }
}
for (const [type, t] of Object.entries(spec.types)) {
  const fields = [...spec.common_fields, ...t.fields];
  const props = {};
  for (const f of fields) props[f.name] = f.type === 'id' ? fieldSchema(f, t.prefix) : fieldSchema(f, t.prefix);
  const schema = { $schema: 'https://json-schema.org/draft/2020-12/schema', $id: `${BASE}${type}.schema.json`, title: `VLP knowledge: ${t.label}`, description: `${t.description} Generated from spec.json by scripts/make-kb-schemas.mjs.`, type: 'object', required: fields.filter((f) => f.required).map((f) => f.name), properties: props };
  if (type === 'protocols') schema.not = { required: ['recommended'] };
  if (type === 'recommendations') schema.allOf = [{ if: { properties: { status: { const: 'approved' } }, required: ['status'] }, then: { properties: { verification: { properties: { status: { const: 'approved_for_guidance' } } } } } }];
  put(`data/schemas/knowledge/${type}.schema.json`, schema);
}

// ---------- dataset and backup ----------
const recordArrays = Object.fromEntries(spec.order.map((t) => [t, { type: 'array', items: { $ref: `${t}.schema.json` } }]));
put('data/schemas/knowledge/dataset.schema.json', {
  $schema: 'https://json-schema.org/draft/2020-12/schema', $id: `${BASE}dataset.schema.json`, title: 'VLP knowledge dataset (vlp-knowledge/1)',
  description: 'One dataset file: a header and lists of records. kind "full" replaces a dataset of the same id when its version is newer; kind "patch" adds, replaces (by id) and deletes records of the installed base_version. Generated from spec.json.',
  type: 'object', required: ['schema', 'dataset'],
  properties: {
    schema: { const: spec.dataset_schema },
    dataset: { type: 'object', required: ['id', 'title', 'version', 'synthetic', 'created_at', 'provenance'], properties: {
      id: { type: 'string', pattern: '^[a-z0-9][a-z0-9-]{0,79}$', not: { const: 'builtin' } }, title: { type: 'string', minLength: 1 }, description: { type: ['string', 'null'] },
      version: { type: 'string', pattern: '^(0|[1-9]\\d*)\\.(0|[1-9]\\d*)\\.(0|[1-9]\\d*)$' }, kind: { enum: ['full', 'patch'], default: 'full' },
      base_version: { type: 'string', pattern: '^(0|[1-9]\\d*)\\.(0|[1-9]\\d*)\\.(0|[1-9]\\d*)$' }, synthetic: { type: 'boolean' }, created_at: { type: 'string' },
      license: { type: ['string', 'null'] }, provenance: { type: 'object', required: ['prepared_by'], properties: { prepared_by: { type: 'string' }, source: { type: ['string', 'null'] }, method: { type: ['string', 'null'] }, note: { type: ['string', 'null'] } } },
      history: { type: 'array', description: 'Written by the apps when an update is applied.' },
    } },
    delete: { type: 'array', items: { type: 'string' }, description: 'Patch only: ids of records to remove from the base dataset.' },
    ...recordArrays,
  },
});
put('data/schemas/knowledge/backup.schema.json', {
  $schema: 'https://json-schema.org/draft/2020-12/schema', $id: `${BASE}backup.schema.json`, title: 'VLP knowledge backup (vlp-knowledge-backup/1)',
  description: 'Every imported dataset, as stored by an app. Restoring validates each dataset again.', type: 'object', required: ['schema', 'datasets'],
  properties: { schema: { const: spec.backup_schema }, created_at: { type: 'string' }, app: { type: 'object' }, datasets: { type: 'array', items: { $ref: 'dataset.schema.json' } } },
});

// ---------- templates ----------
function blank(f) {
  switch (f.type) {
    case 'id': return null;
    case 'string': case 'text': case 'url': case 'doi': case 'pmid': case 'ref': case 'device': return f.required ? '' : null;
    case 'strings': case 'enums': case 'refs': case 'monograph': return [];
    case 'int': return null;
    case 'bool': return f.required ? false : (f.default ?? false);
    case 'enum': return f.default ?? (f.required ? spec.enums[f.enum][0] : null);
    case 'objects': return null;
    case 'quantity': return { status: 'unavailable', value: null, unit: spec.units[f.unit].canonical, provenance: { publication: null, location: null, note: null } };
    case 'tquantity': return { status: 'unavailable', value: null, provenance: { publication: null, location: null, note: null } };
    case 'spd': return { status: 'unavailable', value: null, unit: null, description: null, provenance: { publication: null, location: null, note: null } };
    case 'verification': return { status: 'unreviewed', reviewed_by: null, reviewed_at: null, note: null };
    case 'provenance': return { source: null, prepared_by: null, prepared_at: null, note: null };
    default: return null;
  }
}
const header = (title) => ({ id: 'replace-with-dataset-id', title, version: '1.0.0', kind: 'full', synthetic: false, created_at: 'YYYY-MM-DD', license: null, provenance: { prepared_by: 'name of the person or tool that prepared the data', source: null, method: null, note: null } });
const recordTemplate = (type) => {
  const t = spec.types[type];
  const r = {};
  for (const f of [...spec.common_fields, ...t.fields]) r[f.name] = f.type === 'id' ? `${t.prefix}-0001` : blank(f);
  return r;
};
const all = { schema: spec.dataset_schema, dataset: header('Template: one record of every kind') };
for (const type of spec.order) {
  put(`data/templates/${type}.template.json`, { schema: spec.dataset_schema, dataset: header(`Template: ${spec.types[type].label.toLowerCase()} records`), [type]: [recordTemplate(type)] });
  all[type] = [recordTemplate(type)];
}
put('data/templates/dataset.template.json', all);
put('data/templates/patch.template.json', { schema: spec.dataset_schema, dataset: { ...header('Template: update to an installed dataset'), kind: 'patch', version: '1.1.0', base_version: '1.0.0' }, delete: [], publications: [] });

// ---------- field reference ----------
const typeText = (f) => {
  switch (f.type) {
    case 'quantity': return `quantity (${Object.keys(spec.units[f.unit].units).join(', ')})`;
    case 'tquantity': return 'text quantity';
    case 'spd': return 'spectrum';
    case 'enum': return `one of: ${spec.enums[f.enum].join(', ')}`;
    case 'enums': return `list of: ${spec.enums[f.enum].join(', ')}`;
    case 'ref': return `id of ${spec.types[f.to].prefix}-`;
    case 'refs': return `ids of ${spec.types[f.to].prefix}-`;
    case 'device': return 'device profile id';
    case 'objects': return `list of ${f.struct.replace(/_/g, ' ')} items (see below)`;
    default: return f.type;
  }
};
const md = ['# Knowledge data fields (vlp-knowledge/1)', '', 'Generated from `data/schemas/knowledge/spec.json` by `scripts/make-kb-schemas.mjs`. Do not edit by hand. How to prepare and import a dataset: [KNOWLEDGE-DATA.md](KNOWLEDGE-DATA.md).', '', '## Fields every record has', '', '| Field | Required | Kind |', '|---|---|---|'];
for (const f of spec.common_fields) md.push(`| \`${f.name}\` | ${f.required ? 'yes' : ''} | ${f.type === 'id' ? 'PREFIX-XXXX' : typeText(f)} |`);
for (const type of spec.order) {
  const t = spec.types[type];
  md.push('', `## ${t.label} (\`${type}\`, ids \`${t.prefix}-\`)`, '', t.description, '', '| Field | Required | Kind |', '|---|---|---|');
  for (const f of t.fields) md.push(`| \`${f.name}\` | ${f.required ? 'yes' : ''} | ${typeText(f)}${f.default !== undefined ? ` (default ${f.default})` : ''} |`);
}
for (const [name, st] of Object.entries(spec.structs || {})) {
  md.push('', `## ${name.replace(/_/g, ' ')} items`, '', st.description, '', '| Field | Required | Kind |', '|---|---|---|');
  for (const f of st.fields) md.push(`| \`${f.name}\` | ${f.required ? 'yes' : ''} | ${typeText(f)} |`);
}
md.push('', '## Optional keys of every quantity (v0.5.1)', '', '| Key | Meaning |', '|---|---|',
  `| \`reason\` | one of: ${spec.enums.field_reason.join(', ')}. not_reported, source_inaccessible and not_applicable go only with status unavailable; conflicting goes with any status |`,
  '| `reason_note` | why, in words |', '| `original` | the notation as printed in the source |', '| `measurement_location` | where it was measured |',
  `| \`uncertainty\` | { kind (${spec.enums.uncertainty_kind.join(', ')}), value (number or [low, high]), note } |`,
  '| `provenance.source_url`, `provenance.derivation`, `provenance.checked_at` | stable source address, formula with inputs, date checked |');
md.push('', '## Units', '', '| Quantity | Accepted units | Compared in |', '|---|---|---|');
for (const [cls, u] of Object.entries(spec.units)) md.push(`| ${cls.replace('_', ' ')} | ${Object.keys(u.units).join(', ')} | ${u.canonical} |`);
md.push('', '## Spectral regions', '', 'Organisational categories, not biological boundaries.', '', '| Code | Region | Range | Consumer displays emit |', '|---|---|---|---|');
for (const r of spec.regions) md.push(`| \`${r.code}\` | ${r.name} | ${r.min_nm}–${r.max_nm === 1000000 ? '1 mm' : `${r.max_nm} nm`} | ${r.display_emits ? 'yes' : 'no'} |`);
md.push('');
put('docs/KNOWLEDGE-FIELDS.md', md.join('\n'));

// ---------- write or check ----------
const check = process.argv.includes('--check');
let stale = 0;
for (const [p, text] of out) {
  const url = new URL(p, root);
  const now = existsSync(url) ? readFileSync(url, 'utf8') : null;
  if (now === text) continue;
  if (check) { console.error(`out of date: ${p}`); stale++; continue; }
  mkdirSync(new URL('./', url), { recursive: true });
  writeFileSync(url, text);
  console.log(`wrote ${p}`);
}
if (check && stale) process.exit(1);
if (check) console.log(`${out.size} generated files are current`);
