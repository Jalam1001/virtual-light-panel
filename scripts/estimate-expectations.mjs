// Writes tests/fixtures/estimate-expected.json from web/js/estimate.js and the
// WASM core. The Android unit test EstimateTest checks data/Estimate.kt against
// it (with the DER triples given, since JVM unit tests have no native core),
// and the instrumented golden test checks the JNI core's DER values.
//   bash scripts/build-web.sh && node scripts/estimate-expectations.mjs
import { readFileSync, writeFileSync } from 'node:fs';
import { wrap } from '../web/js/core.js';
import * as E from '../web/js/estimate.js';

const root = new URL('../', import.meta.url);
const { instance } = await WebAssembly.instantiate(readFileSync(new URL('web/core/vlp_core.wasm', root)), {});
const core = wrap(instance.exports);
const cases = [];
for (const s of E.SOURCES) {
  const rgb = s.key === 'custom' ? [255, 180, 120] : s.rgb;
  const der = E.sourceDer(core, s.key, rgb);
  for (const lux of [null, 0, 0.5, 5, 30, 120, 400, 2000]) cases.push({ source: s.key, rgb, der, lux, result: E.estimate(der, lux) });
}
cases.push({ source: 'black', rgb: [0, 0, 0], der: E.sourceDer(core, 'custom', [0, 0, 0]).map((x) => (Number.isFinite(x) ? x : null)), lux: 100, result: E.estimate(E.sourceDer(core, 'custom', [0, 0, 0]), 100) });
writeFileSync(new URL('tests/fixtures/estimate-expected.json', root), JSON.stringify({ about: 'Written by scripts/estimate-expectations.mjs. Do not edit.', levels: E.LEVELS, cases }, null, 1) + '\n');
console.log('wrote tests/fixtures/estimate-expected.json', cases.length);
