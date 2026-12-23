// Checks the shared data layout: schemas parse, indexes are valid and empty
// until datasets are supplied, and the vocabularies match the core's.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const j = (p) => JSON.parse(readFileSync(new URL(`../../${p}`, import.meta.url), 'utf8'));

test('schemas parse and declare draft 2020-12', () => {
  for (const s of ['common', 'knowledge-entry', 'protocol', 'record']) {
    assert.equal(j(`data/schemas/${s}.schema.json`).$schema, 'https://json-schema.org/draft/2020-12/schema');
  }
});

test('evidence classes and bands match the Rust core', () => {
  const c = j('data/schemas/common.schema.json').$defs;
  assert.deepEqual(c.evidence.enum, ['established_clinical', 'controlled_human', 'preliminary_human', 'animal_or_cellular', 'hypothesis']);
  const rs = readFileSync(new URL('../../core/src/evidence.rs', import.meta.url), 'utf8');
  for (const code of c.evidence.enum) assert.match(rs, new RegExp(`"${code}"`));
  for (const b of c.band.enum.filter((b) => !['broadband', 'natural_daylight'].includes(b))) assert.match(rs, new RegExp(`code: "${b}"`));
});

test('unknown quantities must carry null', () => {
  const k = j('data/schemas/common.schema.json').$defs.known;
  assert.equal(k.allOf[0].then.properties.value.const, null);
});

test('protocols are not recommendations by default', () => {
  assert.equal(j('data/schemas/protocol.schema.json').properties.recommended.default, false);
});

test('no scientific records ship yet', () => {
  assert.deepEqual(j('data/knowledge/index.json').entries, []);
  assert.deepEqual(j('data/protocols/index.json').entries, []);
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
