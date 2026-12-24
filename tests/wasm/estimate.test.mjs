// v0.5.0: estimated (not calibrated) melanopic EDI. The model lives in the
// Rust core (core/src/estimate.rs); web/js/estimate.js and Android's
// data/Estimate.kt turn its DER range into an EDI range and level verdicts.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { wrap } from '../../web/js/core.js';
import * as E from '../../web/js/estimate.js';

const root = new URL('../../', import.meta.url);
const { instance } = await WebAssembly.instantiate(readFileSync(new URL('web/core/vlp_core.wasm', root)), {});
const core = wrap(instance.exports);
const fx = JSON.parse(readFileSync(new URL('tests/fixtures/estimate-expected.json', root), 'utf8'));

test('estimate fixture is current (Android checks Estimate.kt against it)', () => {
  for (const c of fx.cases) {
    if (c.source === 'black') continue;
    const der = E.sourceDer(core, c.source, c.rgb);
    assert.deepEqual(der, c.der, c.source);
    assert.deepEqual(JSON.parse(JSON.stringify(E.estimate(der, c.lux))), c.result, `${c.source} ${c.lux}`);
  }
  assert.deepEqual(fx.levels, E.LEVELS);
});

test('daylight uses the D65 reference; screen colours give a range around the nominal value', () => {
  assert.deepEqual(E.sourceDer(core, 'daylight', null), [1, 1, 1]);
  for (const s of E.SOURCES.filter((x) => x.rgb)) {
    const [n, lo, hi] = E.sourceDer(core, s.key, s.rgb);
    assert.ok(lo <= n && n <= hi && lo > 0, s.key);
  }
  const blue = E.sourceDer(core, 'blue', [0, 0, 255]);
  const red = E.sourceDer(core, 'red', [255, 0, 0]);
  assert.ok(blue[1] > red[2], 'blue is always more melanopic per lux than red');
  assert.equal(E.estimate(E.sourceDer(core, 'custom', [0, 0, 0]), 100).edi, null, 'black has no estimate');
});

test('verdicts never claim more than the range allows; no lux means no estimate', () => {
  const r = E.estimate([1, 0.5, 2], 200); // EDI 100 to 400
  assert.deepEqual(r.levels.map((l) => l.verdict), ['unclear', 'not_met', 'not_met']);
  assert.deepEqual(E.estimate([1, 0.5, 2], 600).levels[0].verdict, 'met');
  assert.deepEqual(E.estimate([1, 0.5, 2], 4).levels.map((l) => l.verdict), ['not_met', 'met', 'not_met']);
  assert.deepEqual(E.estimate([1, 0.5, 2], 1.5).levels.map((l) => l.verdict), ['not_met', 'met', 'unclear']);
  assert.equal(E.estimate([1, 1, 1], null).edi, null);
  assert.equal(E.estimate([1, 1, 1], -3).edi, null);
  assert.ok(E.estimate([1, 1, 1], null).levels.every((l) => l.verdict === 'unknown'));
});
