// Writes the synthetic test fixtures in tests/fixtures/synthetic/.
//
// SYNTHETIC: every number here is made up for software testing. None of it is
// a measurement of any real device, and the fixtures use a fictional device
// ("synthetic-test-device"), never one of the project's test devices. Run:
//   node scripts/make-fixtures.mjs
import { writeFileSync, mkdirSync } from 'node:fs';

const DIR = new URL('../tests/fixtures/synthetic/', import.meta.url);
mkdirSync(DIR, { recursive: true });
const T0 = Date.parse('2026-12-23T10:00:00Z');
let n = 0;
const at = () => new Date(T0 + 60000 * n++).toISOString();
const RGB = { white: [255, 255, 255], red: [255, 0, 0], blue: [0, 0, 255], green: [0, 255, 0] };
const profile = {
  schema: 'vlp-device-profile/2', id: 'synthetic-test-device', manufacturer: 'SYNTHETIC', model: 'Synthetic test device (not a real device)',
  model_number: null, kind: 'tablet', role: 'Software test fixture only',
  display: {}, optical: {}, calibration: { status: 'pending', note: 'Fixture profile. Not a device.' }, notes: 'SYNTHETIC TEST FIXTURE. Not a measurement of any device.',
};
const luxMeter = { type: 'lux-meter', make: 'SYNTHETIC', model: 'fixture lux meter', serial: 'FX-1', calibration_status: 'factory', calibration_date: '2026-01-01', calibration_reference: 'fixture' };
const env = (when) => ({ measured_at: when, room: 'synthetic', ambient_lux: 0.4, temperature_c: 21.5, humidity_pct: 40 });
const meas = (id, o) => { const when = at(); return { id, profile_id: profile.id, created_at: when, synthetic: true, entry: 'fixture', app: { platform: 'import', version: '0.3.0' }, environment: env(when), notes: 'SYNTHETIC fixture', ...o }; };
const stim = (target, intensity, hw, dur = 30) => ({ target, rgb: RGB[target], software_intensity: intensity, hardware_brightness: hw, hardware_brightness_source: 'android-window', duration_s: dur, full_screen: true });
const geo = (d) => ({ distance_cm: d, orientation: 'detector facing screen centre, normal incidence', angle_deg: 0, position: 'centre' });
const lux = (vals, u = 2) => ({ quantity: 'illuminance', unit: 'lx', values: vals, provenance: 'measured', data_level: 'synthetic', uncertainty: u, uncertainty_basis: 'fixture' });

const ms = [];
// Distance series: an extended source falls off much more slowly than 1/d² up close.
const white = { 5: [410.2, 409.1, 411.0], 10: [384.9, 386.0, 385.2], 20: [301.7, 300.2, 302.4], 30: [214.8, 216.1, 215.0], 50: [120.3, 119.4, 121.0] };
const red = { 5: [101.1, 100.4, 101.9], 10: [95.3, 95.0, 95.9], 20: [74.2, 74.8, 73.9], 30: [53.0, 53.6, 52.7], 50: [29.8, 30.1, 29.5] };
for (const [d, v] of Object.entries(white)) ms.push(meas(`fx-white-${d}cm`, { stimulus: stim('white', 1, 1), geometry: geo(Number(d)), instrument: luxMeter, readings: [lux(v)] }));
for (const [d, v] of Object.entries(red)) ms.push(meas(`fx-red-${d}cm`, { stimulus: stim('red', 1, 1), geometry: geo(Number(d)), instrument: luxMeter, readings: [lux(v)] }));
// Brightness series at 20 cm.
for (const [hw, v] of [[0.25, [62.1, 61.8, 62.5]], [0.5, [139.6, 140.3, 139.9]], [0.75, [221.0, 220.2, 221.7]]]) ms.push(meas(`fx-white-20cm-hw${hw * 100}`, { stimulus: stim('white', 1, hw), geometry: geo(20), instrument: luxMeter, readings: [lux(v)] }));
// Calibrated radiometer, irradiance in W/m2, 600 s: energy density available.
ms.push(meas('fx-radiometer', { stimulus: stim('blue', 1, 1, 600), geometry: geo(10), instrument: { type: 'radiometer', make: 'SYNTHETIC', model: 'fixture radiometer', serial: 'FX-2', calibration_status: 'traceable', calibration_date: '2026-06-01', calibration_reference: 'fixture certificate' }, readings: [{ quantity: 'irradiance', unit: 'W/m2', values: [0.52, 0.5, 0.51, 0.49], provenance: 'measured', data_level: 'synthetic', uncertainty: 0.02, uncertainty_basis: 'fixture' }] }));
// The same irradiance from an uncalibrated meter: energy density stays unavailable.
ms.push(meas('fx-uncalibrated-irradiance', { stimulus: stim('blue', 1, 1, 600), geometry: geo(10), instrument: { type: 'radiometer', make: 'SYNTHETIC', model: 'fixture meter', calibration_status: 'uncalibrated' }, readings: [{ quantity: 'irradiance', unit: 'mW/cm2', values: [0.05], provenance: 'measured', data_level: 'synthetic' }] }));
// Absolute calibrated spectrum: flat 0.002 W m-2 nm-1, 380 to 780 nm at 5 nm.
const wl = Array.from({ length: 81 }, (_, i) => 380 + 5 * i);
ms.push(meas('fx-absolute-spectrum', { stimulus: stim('white', 1, 1, 300), geometry: geo(20), instrument: { type: 'spectroradiometer', make: 'SYNTHETIC', model: 'fixture spectroradiometer', calibration_status: 'traceable', calibration_reference: 'fixture' }, readings: [], spectrum: { kind: 'absolute', unit: 'W/(m2 nm)', wavelength_nm: wl, values: wl.map(() => 0.002), provenance: 'measured', data_level: 'synthetic', spectrometer_calibrated: true } }));
// Relative spectrum from an uncalibrated spectrometer: nothing spectral is available.
ms.push(meas('fx-relative-uncalibrated-spectrum', { stimulus: stim('white', 1, 1), geometry: geo(20), instrument: { type: 'other', model: 'fixture hobby spectrometer', calibration_status: 'uncalibrated' }, readings: [lux([150.0])], spectrum: { kind: 'relative', unit: 'relative', wavelength_nm: wl, values: wl.map((x) => Math.exp(-((x - 450) ** 2) / 200) + 0.6 * Math.exp(-((x - 560) ** 2) / 3000)), provenance: 'measured', data_level: 'synthetic', spectrometer_calibrated: false } }));
// AS7341 raw counts with a dark reference: relative only.
const ch = ['F1', 'F2', 'F3', 'F4', 'F5', 'F6', 'F7', 'F8', 'Clear', 'NIR'];
const base = [210, 1830, 2410, 1320, 1760, 1650, 1420, 560, 9120, 140];
ms.push(meas('fx-as7341', { stimulus: stim('white', 1, 1, 60), geometry: geo(10), instrument: { type: 'as7341', make: 'ams OSRAM', model: 'AS7341 (fixture data)', calibration_status: 'uncalibrated' }, readings: [],
  as7341: { again: 4, atime: 29, astep: 599, counts: Object.fromEntries(ch.map((c, i) => [c, [base[i], base[i] + 12, base[i] - 9]])), dark: Object.fromEntries(ch.map((c, i) => [c, [12, 13, 11, 12, 10, 11, 12, 10, 40, 8][i]])) } }));

writeFileSync(new URL('measurements.synthetic.json', DIR), JSON.stringify({ schema: 'vlp-measurements/1', exported_at: '2026-12-23T12:00:00Z', app: { platform: 'import', version: '0.3.0' },
  note: 'SYNTHETIC TEST FIXTURES. Made-up numbers for software verification only; not measurements of any device.', profiles: [profile], measurements: ms }, null, 2) + '\n');

// Sensor packets as the ESP32 firmware sends them (one dark, three light, one boot line, one bad packet).
const pk = (seq, dark, counts) => JSON.stringify({ schema: 'vlp-sensor/1', device: 'esp32-as7341', fw: '0.3.0', sensor: 'AS7341', seq, t_ms: 1000 * seq, again: 4, atime: 29, astep: 599, dark, counts: Object.fromEntries(ch.map((c, i) => [c, counts[i]])), saturated: false });
const lines = ['VLP AS7341 sensor firmware 0.3.0 (SYNTHETIC fixture log)', pk(1, true, [12, 13, 11, 12, 10, 11, 12, 10, 40, 8])];
[0, 12, -9].forEach((d, k) => lines.push(pk(2 + k, false, base.map((b) => b + d))));
lines.push(JSON.stringify({ schema: 'vlp-sensor/1', sensor: 'AS7341', seq: 9, again: 4, atime: 29, astep: 599, dark: false, counts: { F1: -5 } }));
writeFileSync(new URL('sensor-packets.synthetic.jsonl', DIR), lines.join('\n') + '\n');

writeFileSync(new URL('spectrum.synthetic.csv', DIR), '# SYNTHETIC test spectrum, not a measurement\nwavelength_nm,value\n' + wl.map((x) => `${x},${(Math.exp(-((x - 450) ** 2) / 200)).toFixed(6)}`).join('\n') + '\n');
console.log(`fixtures: ${ms.length} measurements`);
