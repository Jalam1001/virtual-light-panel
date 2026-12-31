// The Lux Meter's view of the shared Rust core (core/src/lux.rs, WebAssembly).
// The Android app calls the same functions through JNI, so both apps give the
// same minimum, maximum, average and lux-hours for the same readings.
let x = null;

export function bindCore(vlpCore) { x = vlpCore.raw; }

export const core = {
  start: () => x.vlp_lux_start(),
  reading: (t, v) => x.vlp_lux_reading(t, v),
  stop: (t) => x.vlp_lux_stop(t),
  reset: (t) => x.vlp_lux_reset(t),
  clear: () => x.vlp_lux_clear(),
  running: () => x.vlp_lux_get(0, 0) === 1,
  hasValue: () => x.vlp_lux_get(1, 0) === 1,
  last: () => x.vlp_lux_get(2, 0),
  min: () => x.vlp_lux_get(3, 0),
  max: () => x.vlp_lux_get(4, 0),
  count: () => x.vlp_lux_get(5, 0),
  covered: (t) => x.vlp_lux_get(6, t),
  average: (t) => x.vlp_lux_get(7, t),
  valueHours: (t) => x.vlp_lux_get(8, t),
  factorValid: (f) => x.vlp_lux_factor_valid(f) === 1,
  intervals: () => { const out = []; for (let i = 0; ; i++) { const v = x.vlp_lux_interval_ms(i); if (Number.isNaN(v)) return out; out.push(v); } },
  /** Mean linear luminance and clipped share of an RGBA byte array (up to 160 × 120 pixels). */
  frameLuminance(rgba) {
    const len = Math.min(rgba.length, x.vlp_lux_frame_max());
    new Uint8Array(x.memory.buffer, x.vlp_lux_frame_ptr(), len).set(rgba.subarray(0, len));
    return { y: x.vlp_lux_frame(len, 0), clipped: x.vlp_lux_frame(len, 1) };
  },
  camLux: (y, t, iso, c) => x.vlp_lux_camera(y, t, iso, c),
  camCalibrate: (c, est, ref) => x.vlp_lux_calibrate(c, est, ref),
  camDefault: () => x.vlp_lux_camera_default(),
};
