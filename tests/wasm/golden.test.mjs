// Checks the WebAssembly core against the golden values the Rust core
// produces (tests/golden/core-golden.json). The Android app's instrumented
// tests check its JNI build against the same file, so the web app and the
// APK compute identical colours, timings, limits and (v0.3.0) spectral,
// statistical and calculation-rule results. A null result means NaN
// (the calculation is unavailable for that input).
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';

const bytes = readFileSync(new URL('../../web/core/vlp_core.wasm', import.meta.url));
const { instance } = await WebAssembly.instantiate(bytes, {});
const x = instance.exports;
const golden = JSON.parse(readFileSync(new URL('../golden/core-golden.json', import.meta.url), 'utf8'));

// Golden name -> exported C function. Kept identical to the Kotlin names in
// android/.../core/VlpCore.kt.
const NAMES = {
  modeColor: 'vlp_mode_color', modeDefault: 'vlp_mode_default', modeMin: 'vlp_mode_min', modeMax: 'vlp_mode_max',
  modeClamp: 'vlp_mode_clamp', modeExperimental: 'vlp_mode_experimental', cctToRgb: 'vlp_cct_to_rgb',
  sunriseColor: 'vlp_sunrise_color', sunriseIntensity: 'vlp_sunrise_intensity', sunriseCct: 'vlp_sunrise_cct',
  measureColor: 'vlp_measure_color', mix: 'vlp_mix', scale: 'vlp_scale', relativeLuminance: 'vlp_relative_luminance',
  energyDensity: 'vlp_energy_density', thermalAction: 'vlp_thermal_action', clampHwBrightness: 'vlp_clamp_hw_brightness',
  defaultIntensity: 'vlp_default_intensity', durationMinMs: 'vlp_duration_min_ms', durationMaxMs: 'vlp_duration_max_ms',
  version: 'vlp_version',
  secondsForEnergyDensity: 'vlp_seconds_for_energy_density', tQuantile: 'vlp_t_quantile', compare: 'vlp_compare',
  calcStatus: 'vlp_calc_status', asGain: 'vlp_as_gain', asIntegrationMs: 'vlp_as_integration_ms',
  asFullScale: 'vlp_as_full_scale', asSaturated: 'vlp_as_saturated', asDarkCorrected: 'vlp_as_dark_corrected',
  asBasicCounts: 'vlp_as_basic_counts', melEdiFromDer: 'vlp_mel_edi_from_der', estDisplayDer: 'vlp_est_display_der', wM2ToMwCm2: 'vlp_w_m2_to_mw_cm2',
  cieTables: 'vlp_cie_tables', spdValidate: 'vlp_spd_validate', spdMaxStep: 'vlp_spd_max_step',
  spdCoversCie: 'vlp_spd_covers_cie', spdBand: 'vlp_spd_band', spdFraction: 'vlp_spd_fraction', spdBlue: 'vlp_spd_blue',
  spdInterp: 'vlp_spd_interp', spdMelanopicIrradiance: 'vlp_spd_melanopic_irradiance', spdIlluminance: 'vlp_spd_illuminance',
  spdMelDer: 'vlp_spd_mel_der', spdMelEdi: 'vlp_spd_mel_edi', stats: 'vlp_stats', logLogFit: 'vlp_loglog_fit',
  feasWavelength: 'vlp_feas_wavelength', feasParam: 'vlp_feas_param', feasEnergy: 'vlp_feas_energy', feasOverall: 'vlp_feas_overall',
  feasEmitted: 'vlp_feas_emitted', feasRole: 'vlp_feas_role',
  // v0.6.0 Lux Meter.
  luxStart: 'vlp_lux_start', luxReading: 'vlp_lux_reading', luxStop: 'vlp_lux_stop', luxReset: 'vlp_lux_reset', luxClear: 'vlp_lux_clear',
  luxGet: 'vlp_lux_get', luxFactorValid: 'vlp_lux_factor_valid', luxApplyFactor: 'vlp_lux_apply_factor', luxIntervalMs: 'vlp_lux_interval_ms',
  luxCamera: 'vlp_lux_camera', luxCameraDefault: 'vlp_lux_camera_default', luxCalibrate: 'vlp_lux_calibrate',
};
const PACKED = new Set(['modeColor', 'cctToRgb', 'sunriseColor', 'measureColor', 'mix', 'scale', 'version']);

function check(c) {
  const fn = x[NAMES[c.f]];
  assert.equal(typeof fn, 'function', c.f);
  const r = fn(...c.a);
  if (c.r === null) assert.ok(Number.isNaN(r), `${c.f}(${c.a}) = ${r}, want NaN`);
  else if (PACKED.has(c.f)) assert.equal(r >>> 0, c.r, `${c.f}(${c.a})`);
  else assert.ok(Math.abs(r - c.r) <= 1e-12 * Math.max(1, Math.abs(c.r)), `${c.f}(${c.a}) = ${r}, want ${c.r}`);
}

test(`WASM core matches all ${golden.cases.length} golden values`, () => {
  assert.ok(golden.cases.length > 400);
  for (const c of golden.cases) check(c);
});

test(`WASM core matches all ${golden.sequences.length} golden buffer sequences`, () => {
  assert.ok(golden.sequences.length >= 8);
  for (const s of golden.sequences) {
    for (let id = 0; id < 4; id++) x.vlp_buf_clear(id);
    for (const [id, vals] of Object.entries(s.bufs)) for (const v of vals) assert.ok(x.vlp_buf_push(Number(id), v) > 0, s.name);
    for (const c of s.calls) check(c);
  }
});
