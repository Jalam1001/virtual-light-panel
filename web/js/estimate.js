// v0.5.0: estimated (not calibrated) melanopic EDI, for use without an
// instrument. The melanopic DER of a display colour comes from a model in the
// Rust core (core/src/estimate.rs: three modelled primaries, CIE S 026
// tables); daylight uses the D65 reference (DER 1 by definition). Melanopic
// EDI = DER x illuminance (CIE S 026). The illuminance is typed in or read
// from a phone's light sensor, neither of which is calibrated.
// The Android app mirrors this in data/Estimate.kt; both are checked against
// tests/fixtures/estimate-expected.json.

export const SOURCES = [
  { key: 'white', name: 'White on a screen', rgb: [255, 255, 255] },
  { key: 'blue', name: 'Blue on a screen', rgb: [0, 0, 255] },
  { key: 'cyan', name: 'Cyan on a screen', rgb: [0, 255, 255] },
  { key: 'green', name: 'Green on a screen', rgb: [0, 255, 0] },
  { key: 'amber', name: 'Amber on a screen', rgb: [255, 110, 0] },
  { key: 'red', name: 'Red on a screen', rgb: [255, 0, 0] },
  { key: 'custom', name: 'Custom colour on a screen', rgb: null },
  { key: 'daylight', name: 'Daylight (D65 reference)', rgb: null },
];

// Brown et al. 2022 (PUB-BROWN2022; REC-MEL-DAYTIME, REC-MEL-EVENING, REC-MEL-SLEEP).
export const LEVELS = [
  { key: 'day', name: 'Daytime: at least 250 lx', limit: 250, dir: 'min' },
  { key: 'evening', name: 'Evening, 3 h before bed: at most 10 lx', limit: 10, dir: 'max' },
  { key: 'sleep', name: 'Sleep: at most 1 lx', limit: 1, dir: 'max' },
];

/** Range of the estimated DER: {n, lo, hi} or null when unavailable. */
export function derRange(der) {
  const [n, lo, hi] = der;
  return [n, lo, hi].every((x) => Number.isFinite(x)) ? { n, lo, hi } : null;
}

/** der: [nominal, low, high] (daylight: [1, 1, 1]); lux: number or null. */
export function estimate(der, lux) {
  const d = derRange(der);
  const okLux = typeof lux === 'number' && Number.isFinite(lux) && lux >= 0;
  const edi = d && okLux ? { n: d.n * lux, lo: d.lo * lux, hi: d.hi * lux } : null;
  const levels = LEVELS.map((l) => {
    let verdict = 'unknown';
    if (edi) {
      if (l.dir === 'min') verdict = edi.lo >= l.limit ? 'met' : edi.hi < l.limit ? 'not_met' : 'unclear';
      else verdict = edi.hi <= l.limit ? 'met' : edi.lo > l.limit ? 'not_met' : 'unclear';
    }
    return { key: l.key, verdict };
  });
  return { der: d, lux: okLux ? lux : null, edi, levels };
}

export const VERDICT_TEXT = { met: 'Meets it (estimate)', not_met: 'Does not meet it (estimate)', unclear: 'Cannot tell: the estimated range spans the limit', unknown: 'Enter the illuminance first' };

/** DER triple for a source, from the core. */
export function sourceDer(core, key, rgb) {
  if (key === 'daylight') return [1, 1, 1];
  const c = (rgb || [0, 0, 0]).map((v) => Math.max(0, Math.min(255, Number(v) || 0)) / 255);
  return [0, 1, 2].map((w) => core.estDisplayDer(c[0], c[1], c[2], w));
}

/** Rounds for display: 3 significant figures, at most 2 decimals. */
export function fmt(x) {
  if (!Number.isFinite(x)) return 'unavailable';
  if (x === 0) return '0';
  const p = Math.max(0, Math.min(2, 2 - Math.floor(Math.log10(Math.abs(x)))));
  return x.toFixed(p);
}
