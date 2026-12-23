// Measurement and device-profile model (v0.3.0), shared rules for the web app.
//
// The Android app implements the same rules in data/Measurements.kt; both are
// checked against the same fixtures (tests/fixtures/) and the same core.
// Everything numeric goes through the Rust core (core.js); this file only
// holds structure, validation, provenance rules and file formats.
//
// Data levels: raw, processed, calibrated, derived, synthetic. Synthetic
// records are software test fixtures; they never count towards a device's
// calibration and are labelled wherever they appear.

export const MEASUREMENTS_SCHEMA = 'vlp-measurements/1';
export const PROFILE_SCHEMA = 'vlp-device-profile/2';
export const SENSOR_SCHEMA = 'vlp-sensor/1';

export const TARGETS = [
  { id: 1, key: 'red', name: 'Red', rgb: [255, 0, 0] },
  { id: 2, key: 'green', name: 'Green', rgb: [0, 255, 0] },
  { id: 3, key: 'blue', name: 'Blue', rgb: [0, 0, 255] },
  { id: 4, key: 'white', name: 'White', rgb: [255, 255, 255] },
  { id: 5, key: 'cyan', name: 'Cyan', rgb: [0, 255, 255] },
  { id: 6, key: 'amber', name: 'Amber', rgb: [255, 110, 0] },
  { id: 7, key: 'custom', name: 'Custom RGB', rgb: null },
];
export const targetByKey = (k) => TARGETS.find((t) => t.key === k);

export const QUANTITIES = {
  illuminance: { name: 'Illuminance', unit: 'lx', units: ['lx'] },
  irradiance: { name: 'Irradiance', unit: 'mW/cm2', units: ['mW/cm2', 'W/m2', 'uW/cm2'] },
  luminance: { name: 'Luminance', unit: 'cd/m2', units: ['cd/m2'] },
  radiant_power: { name: 'Radiant power', unit: 'mW', units: ['mW', 'W'] },
  other: { name: 'Other', unit: '', units: [] },
};
export const PROVENANCE = ['measured', 'manufacturer', 'estimated', 'unavailable'];
export const DATA_LEVELS = ['raw', 'processed', 'calibrated', 'derived', 'synthetic'];
export const INSTRUMENT_TYPES = ['lux-meter', 'radiometer', 'luminance-meter', 'spectroradiometer', 'as7341', 'android-light-sensor', 'other'];
export const CALIBRATION_STATUS = ['traceable', 'factory', 'uncalibrated', 'unknown'];
export const DEFAULT_DISTANCES = [5, 10, 20, 30, 50];
export const AS7341_CHANNELS = ['F1', 'F2', 'F3', 'F4', 'F5', 'F6', 'F7', 'F8', 'Clear', 'NIR'];
export const AS7341_CENTRE_NM = [415, 445, 480, 515, 555, 590, 630, 680, null, null];

// Calculation codes and flag bits, identical to core/src/calc.rs.
export const CALC = { energyDensity: 1, bandIrradiance: 2, spectralFraction: 3, blueIrradiance: 4, melanopicEdi: 5, melanopicDer: 6, repeatability: 7, comparison: 8 };
export const FLAG = {
  SPD_PRESENT: 1 << 0, SPD_ABSOLUTE: 1 << 1, SPD_CALIBRATED: 1 << 2, SPD_CIE_RANGE: 1 << 3, BAND_IN_RANGE: 1 << 4,
  IRR_MEASURED: 1 << 5, IRR_CALIBRATED: 1 << 6, LUX_MEASURED: 1 << 7, LUX_CALIBRATED: 1 << 8, CIE_TABLES: 1 << 9,
  DURATION_OK: 1 << 10, REPEATS_OK: 1 << 11, CONDITIONS_MATCH: 1 << 12, BOTH_MEASURED: 1 << 13,
};

const isNum = (v) => typeof v === 'number' && Number.isFinite(v);
const numOrNull = (v) => (v === null || v === undefined || v === '' ? null : (Number.isFinite(Number(v)) ? Number(v) : null));
const str = (v, max = 500) => (v === null || v === undefined ? '' : String(v)).slice(0, max);
const strOrNull = (v, max = 500) => { const s = str(v, max).trim(); return s ? s : null; };
const clamp = (v, lo, hi) => Math.min(hi, Math.max(lo, v));
const oneOf = (v, list, dflt) => (list.includes(v) ? v : dflt);

export function uid(prefix = 'm') {
  const r = (globalThis.crypto && crypto.getRandomValues) ? Array.from(crypto.getRandomValues(new Uint8Array(6)), (b) => b.toString(16).padStart(2, '0')).join('') : Math.random().toString(16).slice(2, 14);
  return `${prefix}-${Date.now().toString(36)}-${r}`;
}

export const isCalibratedInstrument = (inst) => !!inst && (inst.calibration_status === 'traceable' || inst.calibration_status === 'factory');

/** Converts an irradiance value to mW/cm²; null for an unknown unit. */
export function irradianceMwCm2(value, unit) {
  if (!isNum(value)) return null;
  const u = String(unit || '').replace(/²/g, '2').replace(/µ/g, 'u').replace(/\s+/g, '').toLowerCase();
  if (u === 'mw/cm2') return value;
  if (u === 'w/m2') return value * 0.1;
  if (u === 'uw/cm2') return value / 1000;
  return null;
}

// ---------- device profiles ----------

const UNAVAILABLE = (unit) => ({ value: null, unit, provenance: 'unavailable' });
export const PROFILE_DISPLAY_FIELDS = [
  ['technology', 'Display technology', 'text'], ['diagonal', 'Diagonal', 'in'], ['active_area_width', 'Active area width', 'mm'],
  ['active_area_height', 'Active area height', 'mm'], ['resolution', 'Resolution', 'px'], ['refresh_rate', 'Refresh rate', 'Hz'],
];
export const PROFILE_OPTICAL_FIELDS = [
  ['max_luminance', 'Maximum luminance', 'cd/m2'], ['max_illuminance', 'Maximum illuminance at a stated distance', 'lx'],
  ['irradiance', 'Irradiance at a stated distance', 'mW/cm2'], ['spectral_power_distribution', 'Spectral power distribution', 'W/(m2 nm), relative'],
  ['peak_wavelengths', 'Peak wavelengths', 'nm'], ['illuminance_vs_distance', 'Illuminance against distance', 'lux at cm'], ['melanopic_edi', 'Melanopic EDI', 'lux'],
];

function normValue(v, unit) {
  if (!v || typeof v !== 'object') return UNAVAILABLE(unit);
  const provenance = oneOf(v.provenance, PROVENANCE, 'unavailable');
  const out = { value: provenance === 'unavailable' ? null : (v.value ?? null), unit: str(v.unit || unit, 40), provenance };
  for (const k of ['uncertainty']) if (isNum(v[k])) out[k] = v[k];
  for (const k of ['source', 'date', 'conditions']) if (strOrNull(v[k])) out[k] = strOrNull(v[k]);
  if (provenance !== 'unavailable' && !out.source) { out.provenance = 'unavailable'; out.value = null; out.note = 'Dropped: a value needs its source.'; }
  return out;
}

/** A profile from a calibration/devices file (v1 or v2) or a user entry. */
export function normalizeProfile(p) {
  const id = str(p.id || slug(`${p.manufacturer || ''} ${p.model || ''}`) || uid('dev'), 80);
  const display = {};
  for (const [k, , unit] of PROFILE_DISPLAY_FIELDS) display[k] = normValue(p.display && p.display[k], unit);
  const optical = {};
  for (const [k, , unit] of PROFILE_OPTICAL_FIELDS) optical[k] = normValue(p.optical && p.optical[k], unit);
  const cal = p.calibration || {};
  return {
    schema: PROFILE_SCHEMA, id, manufacturer: str(p.manufacturer, 80), model: str(p.model, 80), model_number: strOrNull(p.model_number, 40),
    kind: oneOf(p.kind, ['phone', 'tablet', 'monitor', 'lighting', 'other'], 'other'), role: str(p.role, 120),
    display, brightness_control: normValue(p.brightness_control, 'text'), optical,
    calibration: { status: oneOf(cal.status, ['pending', 'collected', 'validated'], 'pending'), validated_by: strOrNull(cal.validated_by, 80), validated_at: strOrNull(cal.validated_at, 40), method: strOrNull(cal.method, 300), note: strOrNull(cal.note, 300) },
    notes: str(p.notes, 2000), builtin: !!p.builtin,
  };
}

export function slug(s) {
  return String(s).toLowerCase().normalize('NFKD').replace(/[^a-z0-9]+/g, '-').replace(/^-+|-+$/g, '').slice(0, 60);
}

/**
 * Calibration status of a device from its genuine (non-synthetic)
 * measurements. "validated" is only ever what the person recorded; this
 * function can lower it (no genuine data means pending) but never raise it.
 */
export function profileStatus(profile, measurements) {
  const mine = measurements.filter((m) => m.profile_id === profile.id);
  const genuine = mine.filter((m) => !m.synthetic && m.readings.some((r) => r.provenance === 'measured'));
  const synthetic = mine.filter((m) => m.synthetic).length;
  let status = 'pending';
  if (genuine.length) status = profile.calibration.status === 'validated' ? 'validated' : 'collected';
  return { status, genuine: genuine.length, synthetic, total: mine.length };
}

/** What is still missing for this device, in plain words. */
export function missingParameters(profile, measurements) {
  const genuine = measurements.filter((m) => m.profile_id === profile.id && !m.synthetic);
  const missing = [];
  for (const [k, label] of PROFILE_DISPLAY_FIELDS) if (profile.display[k].provenance === 'unavailable') missing.push(label);
  if (profile.brightness_control.provenance === 'unavailable') missing.push('Brightness control');
  const has = (q, cal) => genuine.some((m) => m.readings.some((r) => r.quantity === q && r.provenance === 'measured') && (!cal || isCalibratedInstrument(m.instrument)));
  if (!has('illuminance')) missing.push('Measured illuminance');
  else if (!has('illuminance', true)) missing.push('Illuminance from a calibrated lux meter');
  if (!has('irradiance', true)) missing.push('Irradiance from a calibrated radiometer');
  if (!has('luminance')) missing.push('Measured luminance');
  if (!genuine.some((m) => m.spectrum && m.spectrum.spectrometer_calibrated)) missing.push('Spectrum from a calibrated spectrometer');
  const distances = new Set(genuine.filter((m) => m.readings.length).map((m) => m.geometry.distance_cm));
  if (distances.size < 3) missing.push('Readings at three or more distances');
  if (!genuine.some((m) => m.readings.some((r) => r.values.length >= 2))) missing.push('Repeated readings');
  if (profile.calibration.status !== 'validated') missing.push('Validation against a reference');
  return missing;
}

// ---------- measurements ----------

export function newMeasurement(o = {}) {
  return normalizeMeasurement({ id: uid('m'), created_at: new Date().toISOString(), synthetic: false, readings: [], ...o }).m;
}

function normReading(r, synthetic) {
  const quantity = oneOf(r.quantity, Object.keys(QUANTITIES), 'other');
  const values = (Array.isArray(r.values) ? r.values : [r.value]).map(Number).filter(Number.isFinite).slice(0, 1000);
  if (!values.length) return null;
  return {
    quantity, label: str(r.label, 60), unit: str(r.unit || QUANTITIES[quantity].unit, 20), values,
    provenance: oneOf(r.provenance, PROVENANCE, 'measured'),
    data_level: synthetic ? 'synthetic' : oneOf(r.data_level, DATA_LEVELS.filter((d) => d !== 'synthetic'), 'raw'),
    uncertainty: numOrNull(r.uncertainty), uncertainty_basis: strOrNull(r.uncertainty_basis, 120),
  };
}

/**
 * Cleans a measurement from any source (form, import, fixture). Returns the
 * measurement and a list of problems found. Never invents a value: anything
 * missing stays null.
 */
export function normalizeMeasurement(x) {
  const errors = [];
  if (!x || typeof x !== 'object') return { m: null, errors: ['not an object'] };
  const synthetic = x.synthetic === true || x.entry === 'fixture';
  const st = x.stimulus || {};
  const t = targetByKey(st.target) || targetByKey('white');
  if (!targetByKey(st.target)) errors.push('unknown target, set to white');
  const rgb = t.rgb || (Array.isArray(st.rgb) ? st.rgb.slice(0, 3).map((v) => clamp(Math.round(Number(v) || 0), 0, 255)) : [255, 255, 255]);
  while (rgb.length < 3) rgb.push(0);
  const g = x.geometry || {};
  const inst = x.instrument || {};
  const env = x.environment || {};
  const readings = (Array.isArray(x.readings) ? x.readings : []).map((r) => normReading(r || {}, synthetic)).filter(Boolean);
  let spectrum = null;
  if (x.spectrum && Array.isArray(x.spectrum.wavelength_nm) && Array.isArray(x.spectrum.values)) {
    const wl = x.spectrum.wavelength_nm.map(Number), vs = x.spectrum.values.map(Number);
    if (wl.length === vs.length && wl.length >= 2 && wl.every(Number.isFinite) && vs.every(Number.isFinite)) {
      spectrum = {
        kind: oneOf(x.spectrum.kind, ['absolute', 'relative'], 'relative'), unit: str(x.spectrum.unit || (x.spectrum.kind === 'absolute' ? 'W/(m2 nm)' : 'relative'), 30),
        wavelength_nm: wl, values: vs, provenance: oneOf(x.spectrum.provenance, PROVENANCE, 'measured'),
        data_level: synthetic ? 'synthetic' : oneOf(x.spectrum.data_level, DATA_LEVELS.filter((d) => d !== 'synthetic'), 'raw'),
        spectrometer_calibrated: x.spectrum.spectrometer_calibrated === true,
      };
    } else errors.push('spectrum ignored: wavelengths and values must be numbers of equal length');
  }
  let as7341 = null;
  if (x.as7341 && typeof x.as7341 === 'object' && x.as7341.counts) {
    const counts = {}, dark = {};
    for (const ch of AS7341_CHANNELS) {
      const c = x.as7341.counts[ch];
      counts[ch] = (Array.isArray(c) ? c : [c]).map(Number).filter((v) => Number.isFinite(v) && v >= 0);
      const d = x.as7341.dark && x.as7341.dark[ch];
      if (Number.isFinite(Number(d)) && d !== null) dark[ch] = Number(d);
    }
    as7341 = {
      again: clamp(Math.round(Number(x.as7341.again) || 0), 0, 10), atime: clamp(Math.round(Number(x.as7341.atime) || 0), 0, 255),
      astep: clamp(Math.round(Number(x.as7341.astep) || 0), 0, 65534), counts, dark: Object.keys(dark).length === AS7341_CHANNELS.length ? dark : null,
    };
  }
  const m = {
    id: str(x.id || uid('m'), 80), profile_id: str(x.profile_id, 80), created_at: str(x.created_at || new Date().toISOString(), 40), synthetic,
    app: { platform: oneOf(x.app && x.app.platform, ['web', 'android', 'import'], 'import'), version: str(x.app && x.app.version, 20) },
    stimulus: {
      target: t.key, rgb, software_intensity: clamp(Number(st.software_intensity ?? 1) || 0, 0, 1),
      hardware_brightness: st.hardware_brightness === null || st.hardware_brightness === undefined || st.hardware_brightness === '' ? null : clamp(Number(st.hardware_brightness) || 0, 0, 1),
      hardware_brightness_source: oneOf(st.hardware_brightness_source, ['android-window', 'user-entered', 'unknown'], 'unknown'),
      duration_s: numOrNull(st.duration_s), full_screen: st.full_screen !== false,
    },
    geometry: { distance_cm: numOrNull(g.distance_cm), orientation: strOrNull(g.orientation, 200), angle_deg: numOrNull(g.angle_deg), position: strOrNull(g.position, 200) },
    instrument: {
      type: oneOf(inst.type, INSTRUMENT_TYPES, 'other'), make: strOrNull(inst.make, 80), model: strOrNull(inst.model, 80), serial: strOrNull(inst.serial, 80),
      calibration_status: oneOf(inst.calibration_status, CALIBRATION_STATUS, 'unknown'), calibration_date: strOrNull(inst.calibration_date, 40), calibration_reference: strOrNull(inst.calibration_reference, 200),
    },
    environment: { measured_at: str(env.measured_at || x.created_at || '', 40), room: strOrNull(env.room, 200), ambient_lux: numOrNull(env.ambient_lux), temperature_c: numOrNull(env.temperature_c), humidity_pct: numOrNull(env.humidity_pct) },
    readings, spectrum, as7341, notes: str(x.notes, 4000),
    entry: oneOf(x.entry, ['manual', 'file-import', 'sensor-usb', 'sensor-ble', 'fixture'], synthetic ? 'fixture' : 'manual'), source_file: strOrNull(x.source_file, 200),
  };
  // Instruments that are never calibrated, whatever the file says.
  if (m.instrument.type === 'as7341' || m.instrument.type === 'android-light-sensor') m.instrument.calibration_status = 'uncalibrated';
  if (!m.profile_id) errors.push('no device profile');
  if (!m.readings.length && !m.spectrum && !m.as7341) errors.push('no readings');
  return { m, errors };
}

/** The conditions two measurements must share to be compared. */
export function conditionsKey(m) {
  const s = m.stimulus, g = m.geometry;
  const r = (v, k = 1000) => (v === null || v === undefined ? 'na' : String(Math.round(v * k) / k));
  return [s.target, s.rgb.join('.'), r(s.software_intensity), r(s.hardware_brightness), r(g.distance_cm, 10), (g.orientation || '').trim().toLowerCase(), r(g.angle_deg, 10)].join('|');
}
export const conditionsMatch = (a, b) => conditionsKey(a) === conditionsKey(b);

export function conditionsText(m) {
  const s = m.stimulus, g = m.geometry;
  const t = targetByKey(s.target);
  const hw = s.hardware_brightness === null ? 'brightness not recorded' : `brightness ${Math.round(s.hardware_brightness * 100)} %`;
  return `${t.key === 'custom' ? `RGB ${s.rgb.join(', ')}` : t.name} · intensity ${Math.round(s.software_intensity * 100)} % · ${hw} · ${g.distance_cm === null ? 'distance not recorded' : `${g.distance_cm} cm`}${g.orientation ? ` · ${g.orientation}` : ''}`;
}

// ---------- calculations (numbers always come from the core) ----------

function loadSpd(core, spectrum) {
  core.buf.fill(0, spectrum.wavelength_nm);
  core.buf.fill(1, spectrum.values);
}

/** Calculation flags for one measurement. */
export function flagsFor(core, m) {
  let f = 0;
  if (core.cieTables()) f |= FLAG.CIE_TABLES;
  const cal = isCalibratedInstrument(m.instrument);
  const irr = m.readings.find((r) => r.quantity === 'irradiance' && r.provenance === 'measured' && irradianceMwCm2(r.values[0], r.unit) !== null);
  if (irr) { f |= FLAG.IRR_MEASURED; if (cal && m.instrument.type === 'radiometer') f |= FLAG.IRR_CALIBRATED; }
  const lux = m.readings.find((r) => r.quantity === 'illuminance' && r.provenance === 'measured');
  if (lux) { f |= FLAG.LUX_MEASURED; if (cal && (m.instrument.type === 'lux-meter' || m.instrument.type === 'spectroradiometer')) f |= FLAG.LUX_CALIBRATED; }
  if (isNum(m.stimulus.duration_s) && m.stimulus.duration_s > 0) f |= FLAG.DURATION_OK;
  if (m.readings.some((r) => r.values.length >= 2)) f |= FLAG.REPEATS_OK;
  const sp = m.spectrum;
  if (sp && sp.provenance === 'measured') {
    loadSpd(core, sp);
    if (core.spd.validate() === 0) {
      f |= FLAG.SPD_PRESENT;
      if (sp.kind === 'absolute') f |= FLAG.SPD_ABSOLUTE;
      if (sp.spectrometer_calibrated) f |= FLAG.SPD_CALIBRATED;
      if (core.spd.coversCie()) f |= FLAG.SPD_CIE_RANGE;
      const wl = sp.wavelength_nm;
      if (wl[0] <= 440 && wl[wl.length - 1] >= 495) f |= FLAG.BAND_IN_RANGE;
    }
  }
  return f;
}

const fmtUnit = { 1: 'J/cm²', 2: 'mW/cm²', 3: '%', 4: 'mW/cm²', 5: 'lx', 6: '' };

/**
 * Every calculation for one measurement: its availability status from the
 * core and, when available, the value. Values carry data level "derived"
 * (and "synthetic input" when the measurement is a fixture).
 */
export function calculations(core, m, band = { lo: 440, hi: 495 }) {
  const flags = flagsFor(core, m);
  const out = [];
  const add = (calc, status, value, detail) => out.push({ calc, status, value: status === 0 ? value : null, unit: fmtUnit[calc] ?? '', detail: status === 0 ? detail : '', data_level: 'derived', synthetic_input: m.synthetic });
  // Energy density: from a calibrated radiometer reading, else an absolute calibrated SPD.
  {
    const st = core.calcStatus(CALC.energyDensity, flags);
    let v = null, detail = '';
    if (st === 0) {
      const irrR = m.readings.find((r) => r.quantity === 'irradiance' && r.provenance === 'measured');
      let irr = null;
      if (irrR && (flags & FLAG.IRR_CALIBRATED)) { irr = irradianceMwCm2(core.stats(irrR.values).mean, irrR.unit); detail = `mean of ${irrR.values.length} irradiance reading(s) × ${m.stimulus.duration_s} s ÷ 1000`; }
      else { loadSpd(core, m.spectrum); irr = core.wM2ToMwCm2(core.spd.band(m.spectrum.wavelength_nm[0], m.spectrum.wavelength_nm[m.spectrum.wavelength_nm.length - 1])); detail = 'irradiance integrated over the measured spectrum × duration ÷ 1000'; }
      v = core.energyDensity(irr, m.stimulus.duration_s);
    }
    add(CALC.energyDensity, st, v, detail);
  }
  const bandFlags = (lo, hi) => {
    let f = flags & ~FLAG.BAND_IN_RANGE;
    const wl = m.spectrum && m.spectrum.wavelength_nm;
    if (wl && wl[0] <= lo && wl[wl.length - 1] >= hi) f |= FLAG.BAND_IN_RANGE;
    return f;
  };
  {
    const f = bandFlags(band.lo, band.hi);
    const st = core.calcStatus(CALC.bandIrradiance, f);
    let v = null;
    if (st === 0) { loadSpd(core, m.spectrum); v = core.wM2ToMwCm2(core.spd.band(band.lo, band.hi)); }
    add(CALC.bandIrradiance, st, v, `${band.lo} to ${band.hi} nm`);
  }
  {
    const f = bandFlags(band.lo, band.hi);
    const st = core.calcStatus(CALC.spectralFraction, f);
    let v = null;
    if (st === 0) { loadSpd(core, m.spectrum); const wl = m.spectrum.wavelength_nm; v = 100 * core.spd.fraction(band.lo, band.hi, wl[0], wl[wl.length - 1]); }
    add(CALC.spectralFraction, st, v, `${band.lo} to ${band.hi} nm of the measured range`);
  }
  {
    const st = core.calcStatus(CALC.blueIrradiance, bandFlags(440, 495));
    let v = null;
    if (st === 0) { loadSpd(core, m.spectrum); v = core.wM2ToMwCm2(core.spd.blue()); }
    add(CALC.blueIrradiance, st, v, '440 to 495 nm');
  }
  {
    const st = core.calcStatus(CALC.melanopicDer, flags);
    let der = null;
    if (st === 0) { loadSpd(core, m.spectrum); der = core.spd.melDer(); }
    add(CALC.melanopicDer, st, der, 'CIE S 026');
    const st2 = core.calcStatus(CALC.melanopicEdi, flags);
    let v = null, detail = 'CIE S 026';
    if (st2 === 0) {
      loadSpd(core, m.spectrum);
      if (m.spectrum.kind === 'absolute') v = core.spd.melEdi();
      else { const lux = m.readings.find((r) => r.quantity === 'illuminance' && r.provenance === 'measured'); v = core.melEdiFromDer(core.spd.melDer(), core.stats(lux.values).mean); detail = 'mel DER × measured illuminance (CIE S 026)'; }
    }
    add(CALC.melanopicEdi, st2, v, detail);
  }
  return out;
}

/** Repeatability statistics of each reading (core: mean, sd, cv, sem, 95 % CI). */
export function repeatability(core, m) {
  return m.readings.map((r) => {
    const st = core.calcStatus(CALC.repeatability, r.values.length >= 2 ? FLAG.REPEATS_OK : 0);
    return { quantity: r.quantity, unit: r.unit, status: st, ...core.stats(r.values) };
  });
}

/** Mean of the first reading of a quantity, with its unit, or null. */
export function meanReading(core, m, quantity) {
  const r = m.readings.find((x) => x.quantity === quantity);
  if (!r) return null;
  const s = core.stats(r.values);
  let mean = s.mean, sd = s.sd, unit = r.unit;
  if (quantity === 'irradiance') {
    const k = irradianceMwCm2(1, r.unit);
    if (k === null) return null;
    mean *= k; sd *= k; unit = 'mW/cm2';
  }
  return { mean, sd, n: s.n, unit, provenance: r.provenance, uncertainty: r.uncertainty };
}

/**
 * Compares the same quantity on two measurements. Allowed only when both are
 * measured and the conditions match; the numbers come from the core.
 */
export function compareMeasurements(core, a, b, quantity) {
  const ra = meanReading(core, a, quantity), rb = meanReading(core, b, quantity);
  let f = 0;
  if (ra && rb && ra.provenance === 'measured' && rb.provenance === 'measured') f |= FLAG.BOTH_MEASURED;
  if (conditionsMatch(a, b)) f |= FLAG.CONDITIONS_MATCH;
  const status = core.calcStatus(CALC.comparison, f);
  if (status !== 0) return { status };
  // Uncertainty of each mean: the stated per-reading uncertainty if given,
  // else the standard error from the repeats; unknown stays unknown.
  const u = (r) => (isNum(r.uncertainty) ? r.uncertainty / Math.sqrt(r.n) : (r.n >= 2 ? r.sd / Math.sqrt(r.n) : NaN));
  return { status, unit: ra.unit, a: ra.mean, b: rb.mean, ...core.compare(ra.mean, u(ra), rb.mean, u(rb)) };
}

/** AS7341 counts processed by the core: dark-corrected and basic counts, relative units. */
export function as7341Processed(core, m) {
  const a = m.as7341;
  if (!a) return null;
  const tint = core.as.integrationMs(a.atime, a.astep);
  return AS7341_CHANNELS.map((ch, i) => {
    const raws = a.counts[ch] || [];
    const s = core.stats(raws);
    const saturated = raws.some((v) => core.as.saturated(v, a.atime, a.astep));
    const dark = a.dark ? a.dark[ch] : null;
    const corrected = dark === null ? null : core.as.darkCorrected(s.mean, dark);
    const basic = corrected === null ? null : core.as.basicCounts(corrected, a.again, a.atime, a.astep);
    return { channel: ch, centre_nm: AS7341_CENTRE_NM[i], raw_mean: s.mean, raw_sd: s.sd, n: s.n, dark, corrected, basic, saturated, integration_ms: tint, gain: core.as.gain(a.again) };
  });
}

// ---------- distance and brightness series ----------

/**
 * Points for a response curve: mean (± sd) of `quantity` against distance
 * or brightness, one series per target, from the measurements given. Only
 * measured points are returned; nothing is interpolated or fitted here.
 */
export function responseSeries(core, measurements, { quantity, x, fixed = {} }) {
  const groups = new Map();
  for (const m of measurements) {
    const r = meanReading(core, m, quantity);
    if (!r || !isNum(r.mean)) continue;
    const xv = x === 'distance' ? m.geometry.distance_cm : (m.stimulus.hardware_brightness ?? null);
    if (!isNum(xv)) continue;
    if (fixed.distance_cm !== undefined && m.geometry.distance_cm !== fixed.distance_cm) continue;
    if (fixed.hardware_brightness !== undefined && m.stimulus.hardware_brightness !== fixed.hardware_brightness) continue;
    // One series per light and instrument: readings from different
    // instruments are never joined into one curve.
    const light = m.stimulus.target === 'custom' ? `RGB ${m.stimulus.rgb.join(',')}` : targetByKey(m.stimulus.target).name;
    const key = `${light} · ${instrumentName(m.instrument)}`;
    if (!groups.has(key)) groups.set(key, { name: key, target: m.stimulus.target, synthetic: false, points: [] });
    const gp = groups.get(key);
    gp.synthetic = gp.synthetic || m.synthetic;
    gp.points.push({ x: x === 'distance' ? xv : xv * 100, y: r.mean, err: r.n >= 2 ? r.sd : null, n: r.n, unit: r.unit, id: m.id, synthetic: m.synthetic });
  }
  const series = [...groups.values()];
  for (const s of series) s.points.sort((p, q) => p.x - q.x);
  return series;
}

export function instrumentName(i) {
  const n = [i.make, i.model].filter(Boolean).join(' ') || i.type;
  return i.serial ? `${n} (${i.serial})` : n;
}

/** Descriptive power-law exponent of a distance series (core fit), labelled as fitted, never assumed. */
export function distanceExponent(core, points) {
  const r = core.logLogFit(points.map((p) => p.x), points.map((p) => p.y));
  return r.n >= 3 ? r : null;
}

// ---------- files ----------

export function exportJson(measurements, profiles, appVersion, platform = 'web') {
  return JSON.stringify({
    schema: MEASUREMENTS_SCHEMA, exported_at: new Date().toISOString(), app: { platform, version: appVersion },
    note: 'Readings carry provenance and data level. Records with synthetic: true are software test fixtures, not device measurements. Device calibration stays pending until real measurements are collected and validated.',
    profiles: profiles.filter((p) => !p.builtin || measurements.some((m) => m.profile_id === p.id)).map(({ builtin, ...p }) => p),
    measurements,
  }, null, 2);
}

export const CSV_COLUMNS = [
  'measurement_id', 'profile_id', 'synthetic', 'created_at', 'target', 'rgb_r', 'rgb_g', 'rgb_b', 'software_intensity',
  'hardware_brightness', 'hardware_brightness_source', 'duration_s', 'distance_cm', 'orientation', 'angle_deg', 'position',
  'instrument_type', 'instrument_make', 'instrument_model', 'instrument_serial', 'calibration_status', 'calibration_date', 'calibration_reference',
  'measured_at', 'room', 'ambient_lux', 'temperature_c', 'humidity_pct', 'quantity', 'label', 'unit', 'repeat', 'value', 'provenance', 'data_level',
  'uncertainty', 'uncertainty_basis', 'entry', 'notes',
];

/** RFC 4180 field; a leading = + - @ is prefixed with ' so spreadsheets don't run it. */
export function csvField(v) {
  let s = v === null || v === undefined ? '' : String(v);
  if (s && '=+@'.includes(s[0])) s = `'${s}`;
  return /[",\r\n]/.test(s) || s.startsWith("'") ? `"${s.replace(/"/g, '""')}"` : s;
}

/** Long format: one row per reading value. Spectra and AS7341 counts are in the JSON export only. */
export function exportCsv(measurements) {
  const rows = [CSV_COLUMNS.join(',')];
  for (const m of measurements) {
    const s = m.stimulus, g = m.geometry, i = m.instrument, e = m.environment;
    const base = [m.id, m.profile_id, m.synthetic, m.created_at, s.target, ...s.rgb, s.software_intensity, s.hardware_brightness ?? '', s.hardware_brightness_source, s.duration_s ?? '',
      g.distance_cm ?? '', g.orientation ?? '', g.angle_deg ?? '', g.position ?? '', i.type, i.make ?? '', i.model ?? '', i.serial ?? '', i.calibration_status, i.calibration_date ?? '', i.calibration_reference ?? '',
      e.measured_at ?? '', e.room ?? '', e.ambient_lux ?? '', e.temperature_c ?? '', e.humidity_pct ?? ''];
    for (const r of m.readings) {
      r.values.forEach((v, k) => rows.push([...base, r.quantity, r.label, r.unit, k + 1, v, r.provenance, r.data_level, r.uncertainty ?? '', r.uncertainty_basis ?? '', m.entry, m.notes].map(csvField).join(',')));
    }
  }
  return rows.join('\r\n') + '\r\n';
}

export function parseCsv(text) {
  const rows = [];
  let row = [], field = '', q = false;
  for (let i = 0; i < text.length; i++) {
    const c = text[i];
    if (q) {
      if (c === '"') { if (text[i + 1] === '"') { field += '"'; i++; } else q = false; } else field += c;
    } else if (c === '"') q = true;
    else if (c === ',') { row.push(field); field = ''; }
    else if (c === '\n' || c === '\r') { if (c === '\r' && text[i + 1] === '\n') i++; row.push(field); rows.push(row); row = []; field = ''; }
    else field += c;
  }
  if (field || row.length) { row.push(field); rows.push(row); }
  return rows.filter((r) => r.length > 1 || r[0] !== '');
}

const unquoteFormula = (s) => (s.startsWith("'") && '=+@'.includes(s[1] || '') ? s.slice(1) : s);

function measurementsFromCsv(rows, fileName) {
  const head = rows[0].map((h) => h.trim());
  const ix = Object.fromEntries(head.map((h, i) => [h, i]));
  if (ix.measurement_id === undefined || ix.value === undefined) return null;
  const by = new Map();
  for (const r of rows.slice(1)) {
    const g = (k) => (ix[k] === undefined ? '' : unquoteFormula(r[ix[k]] ?? ''));
    const id = g('measurement_id');
    if (!by.has(id)) {
      by.set(id, {
        id, profile_id: g('profile_id'), synthetic: g('synthetic') === 'true', created_at: g('created_at'),
        stimulus: { target: g('target'), rgb: [g('rgb_r'), g('rgb_g'), g('rgb_b')].map(Number), software_intensity: Number(g('software_intensity')), hardware_brightness: g('hardware_brightness') === '' ? null : Number(g('hardware_brightness')), hardware_brightness_source: g('hardware_brightness_source'), duration_s: numOrNull(g('duration_s')) },
        geometry: { distance_cm: numOrNull(g('distance_cm')), orientation: g('orientation'), angle_deg: numOrNull(g('angle_deg')), position: g('position') },
        instrument: { type: g('instrument_type'), make: g('instrument_make'), model: g('instrument_model'), serial: g('instrument_serial'), calibration_status: g('calibration_status'), calibration_date: g('calibration_date'), calibration_reference: g('calibration_reference') },
        environment: { measured_at: g('measured_at'), room: g('room'), ambient_lux: numOrNull(g('ambient_lux')), temperature_c: numOrNull(g('temperature_c')), humidity_pct: numOrNull(g('humidity_pct')) },
        readings: [], entry: 'file-import', source_file: fileName, notes: g('notes'), _r: new Map(),
      });
    }
    const m = by.get(id);
    const rk = `${g('quantity')}|${g('label')}|${g('unit')}|${g('provenance')}|${g('data_level')}`;
    if (!m._r.has(rk)) { const rd = { quantity: g('quantity'), label: g('label'), unit: g('unit'), values: [], provenance: g('provenance'), data_level: g('data_level'), uncertainty: numOrNull(g('uncertainty')), uncertainty_basis: g('uncertainty_basis') }; m._r.set(rk, rd); m.readings.push(rd); }
    m._r.get(rk).values.push(Number(g('value')));
  }
  return [...by.values()].map(({ _r, ...m }) => m);
}

/** Parses a two-column wavelength,value spectrum CSV; null if it isn't one. */
export function parseSpectrumCsv(text) {
  const rows = parseCsv(text).filter((r) => r.length >= 2);
  const num = rows.filter((r) => Number.isFinite(parseFloat(r[0])) && Number.isFinite(parseFloat(r[1])));
  if (num.length < 2 || rows.length - num.length > 2) return null;
  return { wavelength_nm: num.map((r) => parseFloat(r[0])), values: num.map((r) => parseFloat(r[1])) };
}

/** Parses AS7341 sensor packets (vlp-sensor/1): JSON lines or a JSON array. */
export function parseSensorPackets(text) {
  const items = [];
  const t = text.trim();
  const tryAdd = (o) => { if (o && o.schema === SENSOR_SCHEMA && o.counts) items.push(o); };
  if (t.startsWith('[')) { try { JSON.parse(t).forEach(tryAdd); } catch { /* not an array */ } }
  else for (const line of t.split(/\r?\n/)) { try { tryAdd(JSON.parse(line)); } catch { /* skip non-JSON lines (boot messages) */ } }
  const bad = items.filter((p) => !AS7341_CHANNELS.every((c) => Number.isInteger(p.counts[c]) && p.counts[c] >= 0 && p.counts[c] <= 65535));
  return { packets: items.filter((p) => !bad.includes(p)), rejected: bad.length };
}

/**
 * Turns sensor packets into the as7341 block of a measurement: light
 * packets become repeats; the newest dark packet with the same settings is
 * the dark reference.
 */
export function as7341FromPackets(packets) {
  const light = packets.filter((p) => !p.dark);
  if (!light.length) return null;
  const { again, atime, astep } = light[0];
  const same = (p) => p.again === again && p.atime === atime && p.astep === astep;
  const counts = Object.fromEntries(AS7341_CHANNELS.map((c) => [c, light.filter(same).map((p) => p.counts[c])]));
  const darkP = packets.filter((p) => p.dark && same(p)).pop();
  return { again, atime, astep, counts, dark: darkP ? Object.fromEntries(AS7341_CHANNELS.map((c) => [c, darkP.counts[c]])) : null, packets: light.filter(same).length, skipped: light.filter((p) => !same(p)).length };
}

/**
 * Reads any supported file: a measurements JSON export, a measurements CSV,
 * a sensor packet log (.jsonl) or a spectrum CSV. Returns what was found.
 */
export function importFile(text, fileName = '') {
  const t = text.replace(/^\uFEFF/, '');
  const trimmed = t.trim();
  if (trimmed.includes(SENSOR_SCHEMA) && !trimmed.includes(MEASUREMENTS_SCHEMA)) {
    const s = parseSensorPackets(trimmed);
    if (s.packets.length) return { kind: 'sensor', packets: s.packets, rejected: s.rejected, measurements: [], profiles: [], problems: s.rejected ? [`${s.rejected} packet(s) rejected`] : [] };
  }
  if (trimmed.startsWith('{') || trimmed.startsWith('[')) {
    try {
      const o = JSON.parse(trimmed);
      if (o && o.schema === MEASUREMENTS_SCHEMA && Array.isArray(o.measurements)) {
        const res = o.measurements.map(normalizeMeasurement);
        const ms = res.map((r) => r.m).filter(Boolean).map((m) => ({ ...m, source_file: m.source_file || fileName }));
        return { kind: 'measurements', measurements: ms, profiles: (o.profiles || []).map(normalizeProfile), problems: res.flatMap((r, i) => r.errors.map((e) => `measurement ${i + 1}: ${e}`)) };
      }
      if (o && o.schema === PROFILE_SCHEMA) return { kind: 'profile', profiles: [normalizeProfile(o)], measurements: [], problems: [] };
    } catch { /* maybe JSON lines */ }
    const s = parseSensorPackets(trimmed);
    if (s.packets.length) return { kind: 'sensor', packets: s.packets, rejected: s.rejected, measurements: [], profiles: [], problems: s.rejected ? [`${s.rejected} packet(s) rejected`] : [] };
    return { kind: 'unknown', measurements: [], profiles: [], problems: ['Not a Virtual Light Panel file.'] };
  }
  const rows = parseCsv(t);
  if (rows.length > 1) {
    const ms = measurementsFromCsv(rows, fileName);
    if (ms) {
      const res = ms.map(normalizeMeasurement);
      return { kind: 'measurements', measurements: res.map((r) => r.m).filter(Boolean), profiles: [], problems: res.flatMap((r, i) => r.errors.map((e) => `measurement ${i + 1}: ${e}`)) };
    }
    const sp = parseSpectrumCsv(t);
    if (sp) return { kind: 'spectrum', spectrum: sp, measurements: [], profiles: [], problems: [] };
  }
  return { kind: 'unknown', measurements: [], profiles: [], problems: ['Not a Virtual Light Panel file.'] };
}

// ---------- characterisation plans (distance and brightness workflow) ----------

/** Steps of a plan: every target × level × distance, in measuring order. */
export function planSteps(plan) {
  const steps = [];
  for (const target of plan.targets) for (const level of plan.levels) for (const d of plan.distances) steps.push({ target, level, distance_cm: d });
  return steps;
}

export function normalizePlan(p) {
  const distances = [...new Set((p.distances || DEFAULT_DISTANCES).map(Number).filter((d) => Number.isFinite(d) && d > 0 && d <= 1000))].sort((a, b) => a - b);
  const levels = [...new Set((p.levels || [1]).map(Number).filter((v) => Number.isFinite(v) && v >= 0 && v <= 1))].sort((a, b) => a - b);
  const targets = (p.targets || ['white']).filter((t) => targetByKey(t) && t !== 'custom');
  return {
    id: str(p.id || uid('plan'), 80), profile_id: str(p.profile_id, 80), targets: targets.length ? targets : ['white'], levels: levels.length ? levels : [1],
    level_kind: oneOf(p.level_kind, ['hardware', 'software'], 'software'), distances: distances.length ? distances : [...DEFAULT_DISTANCES],
    repeats: clamp(Math.round(Number(p.repeats) || 3), 1, 20), duration_s: clamp(Math.round(Number(p.duration_s) || 30), 5, 3600),
    quantity: oneOf(p.quantity, Object.keys(QUANTITIES), 'illuminance'), unit: str(p.unit || 'lx', 20), orientation: str(p.orientation || 'detector facing screen centre, normal incidence', 200),
    instrument: p.instrument || { type: 'lux-meter', calibration_status: 'unknown' }, done: (p.done && typeof p.done === 'object') ? p.done : {}, created_at: str(p.created_at || new Date().toISOString(), 40),
  };
}
export const stepKey = (s) => `${s.target}|${s.level}|${s.distance_cm}`;
