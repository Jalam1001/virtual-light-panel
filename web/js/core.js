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
    energyDensity: (irr, s) => x.vlp_energy_density(irr, s),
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
