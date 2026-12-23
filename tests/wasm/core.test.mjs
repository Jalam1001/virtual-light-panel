// Checks the compiled WebAssembly core through the same wrapper the web app
// uses (web/js/core.js). Run: node --test tests/wasm
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { wrap, MODES, unpack } from '../../web/js/core.js';

const bytes = readFileSync(new URL('../../web/core/vlp_core.wasm', import.meta.url));
const { instance } = await WebAssembly.instantiate(bytes, {});
const core = wrap(instance.exports);
const app = JSON.parse(readFileSync(new URL('../../web/version.json', import.meta.url)));

test('versions agree: core, version.json, sw.js, app.js, Cargo.toml, Android', () => {
  const sw = readFileSync(new URL('../../web/sw.js', import.meta.url), 'utf8');
  const js = readFileSync(new URL('../../web/js/app.js', import.meta.url), 'utf8');
  const cargo = readFileSync(new URL('../../core/Cargo.toml', import.meta.url), 'utf8');
  assert.equal(core.version, app.version);
  assert.match(sw, new RegExp(`VERSION = '${app.version}'`));
  assert.match(js, new RegExp(`APP_VERSION = '${app.version}'`));
  assert.match(cargo, new RegExp(`version = "${app.version}"`));
  const gradle = readFileSync(new URL('../../android/app/build.gradle.kts', import.meta.url), 'utf8');
  assert.match(gradle, new RegExp(`vlpVersion = "${app.version}"`));
});

test('six modes, all produce light with defaults', () => {
  assert.equal(MODES.length, 6);
  for (const m of MODES) {
    const p = [0, 1, 2].map((i) => core.modeDefault(m.id, i));
    assert.ok(core.modeColor(m.id, p, 1) > 0, m.name);
  }
});

test('unknown mode is black', () => {
  assert.equal(core.modeColor(0, [255, 255, 255], 1), 0);
  assert.equal(core.modeColor(7, [255, 255, 255], 1), 0);
});

test('mode channel limits hold through the ABI', () => {
  assert.equal(unpack(core.modeColor(4, [255, 255, 255], 1))[2], 0, 'amber blue');
  assert.ok(unpack(core.modeColor(4, [255, 255, 255], 1))[1] <= 160, 'amber green cap');
  const g = unpack(core.modeColor(5, [255, 255, 255], 1));
  assert.deepEqual([g[0], g[2]], [0, 0]);
  const r = unpack(core.modeColor(6, [255, 255, 255], 1));
  assert.deepEqual([r[1], r[2]], [0, 0]);
});

test('intensity is linear-light and clamped', () => {
  assert.equal(core.rgb(255, 255, 255, 1), 0xffffff);
  assert.equal(core.rgb(255, 255, 255, 0), 0);
  assert.equal(core.rgb(255, 255, 255, NaN), 0);
  // 50 % linear light encodes to sRGB 188 (0.7354 * 255).
  assert.equal(unpack(core.rgb(255, 255, 255, 0.5))[0], 188);
  assert.equal(core.defaultIntensity, 0.3);
});

test('colour temperature runs warm to neutral', () => {
  const warm = unpack(core.cct(2700, 1));
  const cool = unpack(core.cct(6500, 1));
  assert.equal(warm[0], 255);
  assert.ok(warm[2] < cool[2]);
  assert.ok(cool.every((c) => c > 235), cool.join());
});

test('sunrise goes from black to the final colour', () => {
  const s = { startI: 0, endI: 0.5, endCct: 5000, profile: 1 };
  assert.equal(core.sunrise(0, s), 0);
  assert.equal(core.sunrise(1, s), core.cct(5000, 0.5));
  assert.ok(Math.abs(core.sunriseCct(0, 5000) - 1700) < 1e-6);
});

test('timer start, pause, resume, stop', () => {
  const t = core.session;
  assert.equal(t.start(60000, 0), 60000);
  assert.equal(t.state(1), 'running');
  assert.equal(t.pause(10000), true);
  assert.equal(t.state(50000), 'paused');
  assert.equal(t.elapsed(50000), 10000);
  assert.equal(t.resume(50000), true);
  assert.equal(t.remaining(60000), 40000);
  assert.equal(t.stop(61000), true);
  assert.equal(t.state(61000), 'stopped');
  assert.equal(t.envelope(61000), 0);
  t.start(10000, 0);
  assert.equal(t.state(10000), 'completed');
});

test('energy density follows D = I x t / 1000', () => {
  assert.ok(Math.abs(core.energyDensity(10, 60) - 0.6) < 1e-12);
  assert.equal(core.energyDensity(-1, 60), null, "invalid input is unavailable (NaN in the core)");
});
