// Loader and thin wrapper for the Rust core (core/ compiled to WebAssembly).
// The core exports a plain C ABI; colours come back packed as 0xRRGGBB.

export const MODES = [
  { id: 1, code: 'L.01', key: 'daylight', name: 'Daylight' },
  { id: 2, code: 'L.02', key: 'blue', name: 'Blue-enriched' },
  { id: 3, code: 'L.03', key: 'sunrise', name: 'Sunrise' },
  { id: 4, code: 'L.04', key: 'amber', name: 'Evening amber' },
  { id: 5, code: 'L.05', key: 'green', name: 'Green' },
  { id: 6, code: 'L.06', key: 'red', name: 'Red' },
];

export const STATE = ['idle', 'running', 'paused', 'completed', 'stopped'];
export const PROFILES = ['Linear', 'Smooth', 'Gentle'];

export function hex(packed) {
  return '#' + (packed >>> 0).toString(16).padStart(6, '0');
}

export function unpack(packed) {
  return [(packed >> 16) & 255, (packed >> 8) & 255, packed & 255];
}

export async function loadCore(url) {
  let instance;
  if (typeof WebAssembly.instantiateStreaming === 'function' && typeof fetch === 'function' && !url.startsWith('file:')) {
    try {
      ({ instance } = await WebAssembly.instantiateStreaming(fetch(url), {}));
    } catch (e) {
      instance = null; // fall back below (e.g. wrong MIME type from a server)
    }
  }
  if (!instance) {
    const bytes = await (await fetch(url)).arrayBuffer();
    ({ instance } = await WebAssembly.instantiate(bytes, {}));
  }
  return wrap(instance.exports);
}

export function wrap(x) {
  const v = x.vlp_version();
  const nan = (r) => (Number.isNaN(r) ? null : r);
  const fill = (id, values) => {
    x.vlp_buf_clear(id);
    for (const val of values) if (!x.vlp_buf_push(id, Number(val))) throw new Error('core buffer full');
  };
  return {
    raw: x,
    version: `${(v >> 16) & 255}.${(v >> 8) & 255}.${v & 255}`,
    defaultIntensity: x.vlp_default_intensity(),
    durationMinMs: x.vlp_duration_min_ms(),
    durationMaxMs: x.vlp_duration_max_ms(),
    modeColor: (mode, p, intensity) => x.vlp_mode_color(mode, p[0], p[1], p[2], intensity) >>> 0,
    modeDefault: (mode, i) => x.vlp_mode_default(mode, i),
    modeMin: (mode, i) => x.vlp_mode_min(mode, i),
    modeMax: (mode, i) => x.vlp_mode_max(mode, i),
    modeClamp: (mode, i, v) => x.vlp_mode_clamp(mode, i, v),
    isExperimental: (mode) => x.vlp_mode_experimental(mode) === 1,
    cct: (k, intensity) => x.vlp_cct_to_rgb(k, intensity) >>> 0,
    rgb: (r, g, b, intensity) => x.vlp_rgb(r, g, b, intensity) >>> 0,
    sunrise: (p, s) => x.vlp_sunrise_color(p, s.startI, s.endI, s.endCct, s.profile) >>> 0,
    sunriseIntensity: (p, s) => x.vlp_sunrise_intensity(p, s.startI, s.endI, s.profile),
    sunriseCct: (p, endCct) => x.vlp_sunrise_cct(p, endCct),
    mix: (a, b, t) => x.vlp_mix(a, b, t) >>> 0,
    scale: (c, k) => x.vlp_scale(c, k) >>> 0,
    luminance: (c) => x.vlp_relative_luminance(c),
    measureColor: (target, rgb, intensity) => x.vlp_measure_color(target, rgb[0], rgb[1], rgb[2], intensity) >>> 0,
    energyDensity: (irr, s) => nan(x.vlp_energy_density(irr, s)),
    secondsForEnergyDensity: (irr, d) => nan(x.vlp_seconds_for_energy_density(irr, d)),
    // v0.3.0: arrays go through the core's numbered buffers (see core/src/ffi.rs).
    buf: { fill, clear: (id) => x.vlp_buf_clear(id), len: (id) => x.vlp_buf_len(id) },
    cieTables: () => x.vlp_cie_tables() === 1,
    calcStatus: (calc, flags) => x.vlp_calc_status(calc, flags >>> 0),
    spd: {
      validate: () => x.vlp_spd_validate(),
      maxStep: () => nan(x.vlp_spd_max_step()),
      coversCie: () => x.vlp_spd_covers_cie() === 1,
      interp: (nm) => nan(x.vlp_spd_interp(nm)),
      band: (lo, hi) => nan(x.vlp_spd_band(lo, hi)),
      fraction: (lo, hi, tlo, thi) => nan(x.vlp_spd_fraction(lo, hi, tlo, thi)),
      blue: () => nan(x.vlp_spd_blue()),
      melanopicIrradiance: () => nan(x.vlp_spd_melanopic_irradiance()),
      illuminance: () => nan(x.vlp_spd_illuminance()),
      melDer: () => nan(x.vlp_spd_mel_der()),
      melEdi: () => nan(x.vlp_spd_mel_edi()),
    },
    melEdiFromDer: (der, lux) => nan(x.vlp_mel_edi_from_der(der, lux)),
    estDisplayDer: (r, g, b, which) => nan(x.vlp_est_display_der(r, g, b, which)),
    wM2ToMwCm2: (w) => nan(x.vlp_w_m2_to_mw_cm2(w)),
    stats: (values) => {
      fill(2, values);
      const g = (i) => nan(x.vlp_stats(i));
      return { n: x.vlp_stats(0), mean: g(1), sd: g(2), cv: g(3), sem: g(4), min: g(5), max: g(6), ci95: g(7) };
    },
    tQuantile: (p, nu) => nan(x.vlp_t_quantile(p, nu)),
    logLogFit: (xs, ys) => {
      fill(2, xs);
      fill(3, ys);
      return { slope: nan(x.vlp_loglog_fit(0)), r2: nan(x.vlp_loglog_fit(1)), n: x.vlp_loglog_fit(2) };
    },
    compare: (a, ua, b, ub) => ({
      difference: nan(x.vlp_compare(0, a, ua, b, ub)), uDifference: nan(x.vlp_compare(1, a, ua, b, ub)),
      ratio: nan(x.vlp_compare(2, a, ua, b, ub)), uRatio: nan(x.vlp_compare(3, a, ua, b, ub)), percent: nan(x.vlp_compare(4, a, ua, b, ub)),
    }),
    as: {
      gain: (g) => nan(x.vlp_as_gain(g)),
      integrationMs: (at, st) => nan(x.vlp_as_integration_ms(at, st)),
      fullScale: (at, st) => nan(x.vlp_as_full_scale(at, st)),
      saturated: (raw, at, st) => x.vlp_as_saturated(raw, at, st) === 1,
      darkCorrected: (raw, dark) => nan(x.vlp_as_dark_corrected(raw, dark)),
      basicCounts: (c, g, at, st) => nan(x.vlp_as_basic_counts(c, g, at, st)),
    },
    // v0.4.0: protocol feasibility (core/src/feasibility.rs). Passed as is to
    // feasibility() in knowledge.js; the Kotlin side has the same names.
    feas: {
      fill,
      feasWavelength: (req, lo, hi, dev) => x.vlp_feas_wavelength(req, lo, hi, dev),
      feasParam: (kind, req, lo, hi, dev, dlo, dhi) => x.vlp_feas_param(kind, req, lo, hi, dev, dlo, dhi),
      feasEnergy: (req, irr, dur) => x.vlp_feas_energy(req, irr, dur),
      feasOverall: () => x.vlp_feas_overall(),
      feasEmitted: (lo, hi) => x.vlp_feas_emitted(lo, hi),
      feasRole: (kind) => x.vlp_feas_role(kind),
    },
    session: {
      start: (ms, now) => x.vlp_session_start(ms, now),
      pause: (now) => x.vlp_session_pause(now) === 1,
      resume: (now) => x.vlp_session_resume(now) === 1,
      stop: (now) => x.vlp_session_stop(now) === 1,
      state: (now) => STATE[x.vlp_session_state(now)],
      elapsed: (now) => x.vlp_session_elapsed(now),
      remaining: (now) => x.vlp_session_remaining(now),
      progress: (now) => x.vlp_session_progress(now),
      envelope: (now) => x.vlp_session_envelope(now),
      duration: () => x.vlp_session_duration(),
    },
  };
}
