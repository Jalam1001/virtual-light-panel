// Measurement model (web/js/model.js) with the real WebAssembly core, on the
// SYNTHETIC fixtures in tests/fixtures/synthetic/. Reference values below are
// worked out by hand from the fixture numbers, independently of the code.
import { test } from 'node:test';
import assert from 'node:assert/strict';
import { readFileSync } from 'node:fs';
import { execFileSync } from 'node:child_process';
import { wrap } from '../../web/js/core.js';
import * as M from '../../web/js/model.js';

const root = new URL('../../', import.meta.url);
const { instance } = await WebAssembly.instantiate(readFileSync(new URL('web/core/vlp_core.wasm', root)), {});
const core = wrap(instance.exports);
const read = (p) => readFileSync(new URL(p, root), 'utf8');
const fx = M.importFile(read('tests/fixtures/synthetic/measurements.synthetic.json'), 'measurements.synthetic.json');
const byId = (id) => fx.measurements.find((m) => m.id === id);
const calc = (m, c) => M.calculations(core, m).find((x) => x.calc === c);
const near = (a, b, tol = 1e-9) => assert.ok(Math.abs(a - b) <= tol * Math.max(1, Math.abs(b)), `${a} vs ${b}`);

test('fixtures load, all marked synthetic, on a fictional device only', () => {
  assert.equal(fx.kind, 'measurements');
  assert.equal(fx.measurements.length, 18);
  assert.deepEqual(fx.problems, []);
  for (const m of fx.measurements) {
    assert.equal(m.synthetic, true);
    assert.equal(m.profile_id, 'synthetic-test-device');
    for (const r of m.readings) assert.equal(r.data_level, 'synthetic');
  }
  const real = ['samsung-galaxy-tab-a9-plus', 'samsung-galaxy-s26', 'oneplus-8-pro', 'generic-monitor'];
  assert.ok(!fx.measurements.some((m) => real.includes(m.profile_id)));
});

test('energy density = I × t / 1000 from a calibrated radiometer (reference example)', () => {
  // Mean of 0.52, 0.50, 0.51, 0.49 W/m² = 0.505 W/m² = 0.0505 mW/cm²; × 600 s ÷ 1000 = 0.0303 J/cm².
  const c = calc(byId('fx-radiometer'), M.CALC.energyDensity);
  assert.equal(c.status, 0);
  near(c.value, 0.0303, 1e-12);
  assert.equal(c.synthetic_input, true);
  assert.equal(c.data_level, 'derived');
});

test('uncalibrated irradiance meter: energy density unavailable', () => {
  const c = calc(byId('fx-uncalibrated-irradiance'), M.CALC.energyDensity);
  assert.equal(c.status, 2);
  assert.equal(c.value, null);
});

test('absolute calibrated flat spectrum: band, blue and fraction reference values', () => {
  // 0.002 W m⁻² nm⁻¹ over 380 to 780 nm. 440 to 495 nm: 55 nm × 0.002 = 0.11 W/m² = 0.011 mW/cm².
  // Total 0.8 W/m² = 0.08 mW/cm²; over 300 s: 0.024 J/cm². Blue fraction 55/400 = 13.75 %.
  const m = byId('fx-absolute-spectrum');
  near(calc(m, M.CALC.blueIrradiance).value, 0.011, 1e-12);
  near(calc(m, M.CALC.bandIrradiance).value, 0.011, 1e-12);
  near(calc(m, M.CALC.spectralFraction).value, 13.75, 1e-12);
  near(calc(m, M.CALC.energyDensity).value, 0.024, 1e-12);
  // v0.4.0: CIE S 026 tables bundled. Reference worked out from CIE's own
  // files: mEDI = 0.002 × Σ s_mel(λ)·1 nm / K_mel,v^D65 (1.3262e-3 W/lm), and
  // DER = (Σ s_mel / (683.002 × Σ V)) / K_mel,v^D65, both over 380 to 780 nm.
  assert.equal(core.cieTables(), true);
  const col = (f, c) => read(`data/reference/cie/${f}`).trim().split(/\r?\n/).map((l) => l.split(',')).filter((r) => Number(r[0]) >= 380 && Number(r[0]) <= 780).reduce((a, r) => a + Number(r[c]), 0);
  const sMel = col('CIE_a-opic_action_spectra.csv', 5);
  const sV = col('CIE_sle_photopic.csv', 1);
  const edi = calc(m, M.CALC.melanopicEdi);
  assert.equal(edi.status, 0);
  near(edi.value, (0.002 * sMel) / 1.3262e-3, 1e-9);
  const der = calc(m, M.CALC.melanopicDer);
  assert.equal(der.status, 0);
  near(der.value, (sMel / (683.002 * sV)) / 1.3262e-3, 1e-9);
});

test('relative spectrum from an uncalibrated spectrometer: nothing spectral, no mEDI from lux', () => {
  const m = byId('fx-relative-uncalibrated-spectrum');
  for (const c of [M.CALC.bandIrradiance, M.CALC.spectralFraction, M.CALC.blueIrradiance, M.CALC.melanopicEdi, M.CALC.melanopicDer]) {
    assert.equal(calc(m, c).status, 5, String(c));
    assert.equal(calc(m, c).value, null);
  }
});

test('RGB settings and lux alone never enable irradiance, spectrum or mEDI', () => {
  const m = byId('fx-white-5cm');
  for (const c of M.calculations(core, m)) assert.notEqual(c.status, 0, String(c.calc));
  // Even marked as a calibrated lux meter reading.
  assert.equal(calc(m, M.CALC.melanopicEdi).status, 4);
  assert.equal(calc(m, M.CALC.energyDensity).status, 1);
});

test('repeatability statistics (reference: 410.2, 409.1, 411.0)', () => {
  // mean 410.1; deviations 0.1, −1.0, 0.9; Σd² = 1.82; sd = √0.91 = 0.953939…
  const s = M.repeatability(core, byId('fx-white-5cm'))[0];
  assert.equal(s.n, 3);
  near(s.mean, 410.1, 1e-12);
  near(s.sd, Math.sqrt(0.91), 1e-12);
  near(s.ci95, 4.302653 * Math.sqrt(0.91) / Math.sqrt(3), 1e-6);
  assert.equal(M.repeatability(core, byId('fx-uncalibrated-irradiance'))[0].status, 11);
});

test('AS7341 counts: dark correction and basic counts, relative only', () => {
  const ch = M.as7341Processed(core, byId('fx-as7341'));
  const f2 = ch.find((c) => c.channel === 'F2');
  // Raw 1830, 1842, 1821: mean 1831; dark 13 → 1818; 8× gain, 30 × 600 × 2.78 µs = 50.04 ms → 1818 / 400.32.
  near(f2.raw_mean, 1831, 1e-12);
  assert.equal(f2.corrected, 1818);
  near(f2.basic, 1818 / (8 * 50.04), 1e-12);
  assert.equal(f2.saturated, false);
  assert.equal(byId('fx-as7341').instrument.calibration_status, 'uncalibrated');
});

test('device calibration stays pending with only synthetic data', () => {
  const p = fx.profiles[0];
  const s = M.profileStatus({ ...p, calibration: { ...p.calibration, status: 'validated' } }, fx.measurements);
  assert.equal(s.status, 'pending');
  assert.equal(s.genuine, 0);
  assert.equal(s.synthetic, 18);
});

test('comparison only under equivalent conditions', () => {
  const a = byId('fx-white-20cm');
  const b = { ...a, id: 'copy', profile_id: 'other', readings: [{ ...a.readings[0], values: a.readings[0].values.map((v) => v * 1.1) }] };
  const c = M.compareMeasurements(core, b, a, 'illuminance');
  assert.equal(c.status, 0);
  near(c.ratio, 1.1, 1e-12);
  const d = M.compareMeasurements(core, a, byId('fx-white-20cm-hw50'), 'illuminance');
  assert.equal(d.status, 12);
});

test('distance series are measured points only; no inverse-square assumption', () => {
  const ser = M.responseSeries(core, fx.measurements.filter((m) => m.stimulus.hardware_brightness === 1), { quantity: 'illuminance', x: 'distance' });
  const white = ser.find((s) => s.name.startsWith('White · SYNTHETIC'));
  assert.deepEqual(white.points.map((p) => p.x), [5, 10, 20, 30, 50]);
  const fit = M.distanceExponent(core, white.points);
  assert.ok(fit.slope > -1 && fit.slope < 0, 'an extended source falls off slower than 1/d² here');
  // A one-point series from another instrument is its own series, not joined.
  assert.ok(ser.some((s) => s.name.includes('hobby spectrometer') && s.points.length === 1));
});

test('CSV export and import round-trip every reading', () => {
  const csv = M.exportCsv(fx.measurements);
  assert.equal(csv.trim().split('\r\n').length - 1, fx.measurements.reduce((n, m) => n + m.readings.reduce((k, r) => k + r.values.length, 0), 0));
  const back = M.importFile(csv, 'x.csv');
  assert.equal(back.kind, 'measurements');
  const orig = fx.measurements.filter((m) => m.readings.length);
  assert.equal(back.measurements.length, orig.length);
  for (const m of orig) {
    const b = back.measurements.find((x) => x.id === m.id);
    assert.deepEqual(b.readings.map((r) => [r.quantity, r.unit, r.values]), m.readings.map((r) => [r.quantity, r.unit, r.values]));
    assert.equal(b.synthetic, true);
    assert.equal(M.conditionsKey(b), M.conditionsKey(m));
  }
  assert.equal(M.csvField('=SUM(A1)'), `"'=SUM(A1)"`);
});

test('JSON export round-trips', () => {
  const j = M.exportJson(fx.measurements, fx.profiles, '0.3.0');
  const back = M.importFile(j, 'x.json');
  assert.deepEqual(back.measurements, fx.measurements.map((m) => ({ ...m, source_file: m.source_file || 'x.json' })));
});

test('sensor packet log: dark reference and repeats; bad packets rejected', () => {
  const r = M.importFile(read('tests/fixtures/synthetic/sensor-packets.synthetic.jsonl'), 'log.jsonl');
  assert.equal(r.kind, 'sensor');
  assert.equal(r.packets.length, 4);
  assert.equal(r.rejected, 1);
  const a = M.as7341FromPackets(r.packets);
  assert.equal(a.packets, 3);
  assert.deepEqual(a.counts.F2, [1830, 1842, 1821]);
  assert.equal(a.dark.F2, 13);
});

test('spectrum CSV import', () => {
  const r = M.importFile(read('tests/fixtures/synthetic/spectrum.synthetic.csv'), 's.csv');
  assert.equal(r.kind, 'spectrum');
  assert.equal(r.spectrum.wavelength_nm.length, 81);
});

test('import never invents values and forces uncalibrated sensors', () => {
  const { m, errors } = M.normalizeMeasurement({ id: 'x', profile_id: 'p', stimulus: { target: 'nope' }, instrument: { type: 'android-light-sensor', calibration_status: 'traceable' }, readings: [{ quantity: 'illuminance', values: [12, 'x'] }] });
  assert.ok(errors.length >= 1);
  assert.equal(m.instrument.calibration_status, 'uncalibrated');
  assert.deepEqual(m.readings[0].values, [12]);
  assert.equal(m.geometry.distance_cm, null);
  assert.equal(m.stimulus.hardware_brightness, null);
});

test('plans: 5 default distances, user distances added and sorted', () => {
  const p = M.normalizePlan({ targets: ['white', 'red'], levels: [0.5, 1], distances: [...M.DEFAULT_DISTANCES, 75, 7.5, -1] });
  assert.deepEqual(p.distances, [5, 7.5, 10, 20, 30, 50, 75]);
  assert.equal(M.planSteps(p).length, 2 * 2 * 7);
});

test('expected.json for the Android model is current', () => {
  execFileSync(process.execPath, [new URL('scripts/fixture-expectations.mjs', root).pathname, '--check']);
});

test('device files: provenance rules, every optical value of the test devices unavailable', () => {
  const list = JSON.parse(read('web/data/devices.json'));
  assert.ok(list.length >= 4);
  for (const d of list) {
    const p = M.normalizeProfile(d.profile);
    for (const v of [...Object.values(p.display), ...Object.values(p.optical)]) assert.equal(v.provenance, 'unavailable', `${d.file}`);
    assert.equal(p.calibration.status, 'pending');
  }
});
