// Checks the WebAssembly core against the golden values the Rust core
// produces (tests/golden/core-golden.json). The Android app's instrumented
// tests check its JNI build against the same file, so the web app and the
// APK compute identical colours, timings and limits.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const bytes = readFileSync(new URL('../../web/core/vlp_core.wasm', import.meta.url));
const { instance } = await WebAssembly.instantiate(bytes, {});
const x = instance.exports;
const golden = JSON.parse(readFileSync(new URL('../golden/core-golden.json', import.meta.url), 'utf8'));

const NAMES = {
  modeColor: 'vlp_mode_color', modeDefault: 'vlp_mode_default', modeMin: 'vlp_mode_min', modeMax: 'vlp_mode_max',
  modeClamp: 'vlp_mode_clamp', modeExperimental: 'vlp_mode_experimental', cctToRgb: 'vlp_cct_to_rgb',
  sunriseColor: 'vlp_sunrise_color', sunriseIntensity: 'vlp_sunrise_intensity', sunriseCct: 'vlp_sunrise_cct',
  measureColor: 'vlp_measure_color', mix: 'vlp_mix', scale: 'vlp_scale', relativeLuminance: 'vlp_relative_luminance',
  energyDensity: 'vlp_energy_density', thermalAction: 'vlp_thermal_action', clampHwBrightness: 'vlp_clamp_hw_brightness',
  defaultIntensity: 'vlp_default_intensity', durationMinMs: 'vlp_duration_min_ms', durationMaxMs: 'vlp_duration_max_ms',
  version: 'vlp_version',
};
const PACKED = new Set(['modeColor', 'cctToRgb', 'sunriseColor', 'measureColor', 'mix', 'scale', 'version']);

test(`WASM core matches all ${golden.cases.length} golden values`, () => {
  assert.ok(golden.cases.length > 200);
  for (const c of golden.cases) {
    const fn = x[NAMES[c.f]];
    assert.equal(typeof fn, 'function', c.f);
    let r = fn(...c.a);
    if (PACKED.has(c.f)) assert.equal(r >>> 0, c.r, `${c.f}(${c.a})`);
    else assert.ok(Math.abs(r - c.r) <= 1e-12 * Math.max(1, Math.abs(c.r)), `${c.f}(${c.a}) = ${r}, want ${c.r}`);
  }
});
