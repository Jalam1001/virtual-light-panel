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
