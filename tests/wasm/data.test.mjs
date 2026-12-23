// Checks the shared data layout: schemas parse, indexes are valid and empty
// until datasets are supplied, and the vocabularies match the core's.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const j = (p) => JSON.parse(readFileSync(new URL(`../../${p}`, import.meta.url), 'utf8'));

test('schemas parse and declare draft 2020-12', () => {
  for (const s of ['record', 'measurement', 'sensor-packet']) assert.equal(j(`data/schemas/${s}.schema.json`).$schema, 'https://json-schema.org/draft/2020-12/schema');
  for (const s of ['common', 'dataset', 'backup', 'researchers', 'publications', 'effects', 'protocols', 'recommendations', 'targets', 'mechanisms', 'objectives', 'conditions', 'contraindications', 'hardware']) {
    assert.equal(j(`data/schemas/knowledge/${s}.schema.json`).$schema, 'https://json-schema.org/draft/2020-12/schema', s);
  }
});

test('unknown quantities must carry null, never zero', () => {
  const c = j('data/schemas/knowledge/common.schema.json').$defs;
  for (const [k, d] of Object.entries(c).filter(([k]) => k.startsWith('q_'))) assert.equal(d.allOf[0].then.properties.value.const, null, k);
});

test('protocols cannot be recommendations; approved recommendations need review', () => {
  assert.deepEqual(j('data/schemas/knowledge/protocols.schema.json').not, { required: ['recommended'] });
  const r = j('data/schemas/knowledge/recommendations.schema.json');
  assert.equal(r.allOf[0].then.properties.verification.properties.status.const, 'approved_for_guidance');
});

test('the bundled library lists only files that exist in data/knowledge/datasets', () => {
  const l = j('data/knowledge/library.json');
  assert.ok(l.datasets.length >= 1);
  for (const f of l.datasets) assert.equal(j(`data/knowledge/datasets/${f}`).schema, 'vlp-knowledge/1', f);
});

test('record schema matches the fields the Android app writes', () => {
  const s = j('data/schemas/record.schema.json');
  const kt = readFileSync(new URL('../../android/app/src/main/java/io/github/jalam1001/vlp/data/Records.kt', import.meta.url), 'utf8');
  assert.match(kt, new RegExp(`SCHEMA = "${s.properties.schema.const}"`));
  for (const k of s.$defs.record.required) assert.match(kt, new RegExp(`"${k}"`), k);
});

test('v0.3.0 schemas parse; calculation codes and texts match the core', () => {
  for (const s of ['measurement', 'sensor-packet']) assert.equal(j(`data/schemas/${s}.schema.json`).$schema, 'https://json-schema.org/draft/2020-12/schema');
  const cs = j('data/schemas/calc-status.json');
  const rs = readFileSync(new URL('../../core/src/calc.rs', import.meta.url), 'utf8');
  const statuses = [...rs.matchAll(/^\s+(\w+) = (\d+),$/gm)].map((m) => Number(m[2]));
  for (let i = 0; i <= 14; i++) assert.ok(cs.status[String(i)], `status ${i} text`);
  assert.deepEqual(Object.keys(cs.calculations).map(Number), [1, 2, 3, 4, 5, 6, 7, 8]);
  assert.ok(statuses.includes(14));
  const levels = j('data/schemas/measurement.schema.json').$defs.data_level.enum;
  assert.deepEqual(levels, ['raw', 'processed', 'calibrated', 'derived', 'synthetic']);
});

test('device profile schema v2; the four test devices stay pending with nothing invented', () => {
  const s = j('calibration/schema.json');
  assert.deepEqual(s.properties.calibration.properties.status.enum, ['pending', 'collected', 'validated']);
  for (const f of ['samsung-galaxy-tab-a9-plus', 'samsung-galaxy-s26', 'oneplus-8-pro', 'generic-monitor']) {
    const d = j(`calibration/devices/${f}.json`);
    assert.equal(d.schema, 'vlp-device-profile/2');
    assert.equal(d.id, f);
    assert.equal(d.calibration.status, 'pending');
    assert.deepEqual(d.measurements, []);
    for (const v of [...Object.values(d.display), ...Object.values(d.optical), d.brightness_control]) assert.equal(v.provenance, 'unavailable', f);
  }
});

test('CIE tables in the core are current and the data files match their checksums', async () => {
  const { execFileSync } = await import('node:child_process');
  execFileSync(process.execPath, [new URL('../../scripts/build-cie-tables.mjs', import.meta.url).pathname, '--check']);
  for (const f of ['CIE_a-opic_action_spectra.csv', 'CIE_sle_photopic.csv', 'CIE_std_illum_D65.csv']) {
    const m = j(`data/reference/cie/${f.replace('D65.csv', 'D65.csv_metadata_v2').replace(/\.csv$/, '.csv_metadata')}.json`);
    assert.equal(m.rightsList[0].rightsIdentifier, 'CC BY-SA 4.0', f);
  }
});
