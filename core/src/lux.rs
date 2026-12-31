//! v0.6.0: the Lux Meter.
//!
//! [`LuxStats`] are the statistics of Pocket Lux Meter's core (the user's own
//! project, github.com/Jalam1001/pocket-lux-meter): minimum, maximum,
//! time-weighted average, covered time and lux-hours of a light reading that
//! holds until the next one (an Android "on change" sensor, or a browser
//! sensor or camera estimate read at an interval). Times are seconds.
//!
//! The camera estimate (web app only) is E = C · Y / (t · ISO), with Y the
//! mean linear luminance of a frame, t the exposure time and ISO the
//! sensitivity. It is an estimate, not a calibrated reading; a single
//! comparison with a reference reading replaces the default constant C.

/// Statistics of a reading that holds its value until the next reading.
#[derive(Clone, Copy, Debug)]
pub struct LuxStats {
    running: bool,
    has_value: bool,
    last_value: f64,
    last_t: f64,
    integral: f64, // lux × seconds
    covered: f64,  // seconds with a known value
    min: f64,
    max: f64,
    readings: u64,
}

impl Default for LuxStats {
    fn default() -> Self {
        Self::new()
    }
}

impl LuxStats {
    pub const fn new() -> Self {
        LuxStats { running: false, has_value: false, last_value: 0.0, last_t: 0.0, integral: 0.0, covered: 0.0, min: f64::NAN, max: f64::NAN, readings: 0 }
    }

    /// Starts (or resumes) recording. A fresh reading is awaited after every start.
    pub fn start(&mut self) {
        self.running = true;
        self.has_value = false;
    }

    /// A reading `v` (lux) at time `t` (s). Ignored while stopped, and for
    /// values that are not finite or are negative.
    pub fn reading(&mut self, t: f64, v: f64) {
        if !self.running || !v.is_finite() || v < 0.0 || !t.is_finite() {
            return;
        }
        if self.has_value {
            self.accumulate(t);
        }
        self.last_value = v;
        self.last_t = t;
        self.has_value = true;
        if self.min.is_nan() || v < self.min {
            self.min = v;
        }
        if self.max.is_nan() || v > self.max {
            self.max = v;
        }
        self.readings += 1;
    }

    pub fn stop(&mut self, t: f64) {
        if self.running && self.has_value {
            self.accumulate(t);
        }
        self.running = false;
        self.has_value = false;
    }

    /// Clears the statistics. While running, carries on from now with the current value.
    pub fn reset(&mut self, t: f64) {
        self.integral = 0.0;
        self.covered = 0.0;
        self.readings = 0;
        if self.running && self.has_value {
            self.last_t = t;
            self.min = self.last_value;
            self.max = self.last_value;
            self.readings = 1;
        } else {
            self.min = f64::NAN;
            self.max = f64::NAN;
        }
    }

    fn accumulate(&mut self, t: f64) {
        let dt = t - self.last_t;
        if dt > 0.0 {
            self.integral += self.last_value * dt;
            self.covered += dt;
            self.last_t = t;
        }
    }

    fn pending(&self, t: f64) -> f64 {
        if !self.running || !self.has_value {
            return 0.0;
        }
        let dt = t - self.last_t;
        if dt > 0.0 { dt } else { 0.0 }
    }

    pub fn running(&self) -> bool { self.running }
    pub fn has_value(&self) -> bool { self.has_value }
    /// The latest reading (kept after Stop); NaN before the first one.
    pub fn last(&self) -> f64 { if self.readings > 0 { self.last_value } else { f64::NAN } }
    pub fn min(&self) -> f64 { self.min }
    pub fn max(&self) -> f64 { self.max }
    pub fn count(&self) -> u64 { self.readings }

    /// Seconds with a known reading, up to time `t`.
    pub fn covered_seconds(&self, t: f64) -> f64 { self.covered + self.pending(t) }

    /// Time-weighted average up to time `t`; NaN before the first reading.
    pub fn average(&self, t: f64) -> f64 {
        let p = self.pending(t);
        let total = self.covered + p;
        if total <= 0.0 {
            return if self.readings > 0 { self.last_value } else { f64::NAN };
        }
        (self.integral + self.last_value * p) / total
    }

    /// Lux-hours (lx·h) up to time `t`.
    pub fn lux_hours(&self, t: f64) -> f64 {
        (self.integral + self.last_value * self.pending(t)) / 3600.0
    }
}

/// Shown lux = sensor lux × factor. The factor must lie in 0.01 to 100.
pub const FACTOR_MIN: f64 = 0.01;
pub const FACTOR_MAX: f64 = 100.0;

pub fn factor_valid(f: f64) -> bool {
    f.is_finite() && (FACTOR_MIN..=FACTOR_MAX).contains(&f)
}

pub fn apply_factor(lux: f64, f: f64) -> f64 {
    if !lux.is_finite() || !factor_valid(f) { f64::NAN } else { lux * f }
}

/// Recording intervals offered in Settings, in milliseconds.
pub const INTERVALS_MS: [f64; 8] = [250.0, 500.0, 1000.0, 2000.0, 5000.0, 10000.0, 30000.0, 60000.0];

/// sRGB transfer function, 0..1 in and out.
pub fn srgb_to_linear(c: f64) -> f64 {
    if c <= 0.04045 { c / 12.92 } else { ((c + 0.055) / 1.055).powf(2.4) }
}

/// Mean linear luminance (Rec. 709 weights on sRGB-decoded values) of an
/// RGBA frame, 0..1, and the share of pixels with any channel at 250 or more.
pub fn frame_luminance(rgba: &[u8]) -> (f64, f64) {
    let mut lut = [0.0f64; 256];
    for (i, v) in lut.iter_mut().enumerate() {
        *v = srgb_to_linear(i as f64 / 255.0);
    }
    let n = rgba.len() / 4;
    if n == 0 {
        return (f64::NAN, 0.0);
    }
    let mut sum = 0.0;
    let mut clipped = 0usize;
    for p in rgba.chunks_exact(4) {
        let (r, g, b) = (p[0], p[1], p[2]);
        sum += 0.2126 * lut[r as usize] + 0.7152 * lut[g as usize] + 0.0722 * lut[b as usize];
        if r >= 250 || g >= 250 || b >= 250 {
            clipped += 1;
        }
    }
    (sum / n as f64, clipped as f64 / n as f64)
}

/// Default camera constant (as in Pocket Lux Meter): incident-light meter
/// constant 250 for an f/1.8 phone lens (N² = 3.24) with the reading at 18 %
/// grey: 250 × 3.24 / 0.18 = 4500. Not calibrated.
pub const DEFAULT_CAMERA_CONSTANT: f64 = 4500.0;

/// Lux estimate E = C · y / (t · ISO); NaN when an input is unusable.
pub fn camera_lux(y: f64, exposure_s: f64, iso: f64, c: f64) -> f64 {
    if !(y >= 0.0) || !(exposure_s > 0.0) || !(iso > 0.0) || !(c > 0.0) || !y.is_finite() || !exposure_s.is_finite() || !iso.is_finite() || !c.is_finite() {
        return f64::NAN;
    }
    c * y / (exposure_s * iso)
}

/// The constant that makes the current estimate equal a reference reading.
pub fn calibrate_constant(c: f64, estimate: f64, reference: f64) -> f64 {
    if !(estimate > 0.0) || !(reference > 0.0) || !(c > 0.0) || !estimate.is_finite() || !reference.is_finite() || !c.is_finite() {
        return f64::NAN;
    }
    c * reference / estimate
}

#[cfg(test)]
mod tests {
    use super::*;

    fn close(a: f64, b: f64) -> bool { (a - b).abs() <= 1e-9 * b.abs().max(1.0) }

    #[test]
    fn steady_reading_holds_its_value() {
        let mut s = LuxStats::new();
        s.start();
        s.reading(0.0, 100.0);
        assert!(close(s.average(10.0), 100.0));
        assert!(close(s.lux_hours(3600.0), 100.0));
        assert!(close(s.covered_seconds(10.0), 10.0));
        assert_eq!(s.count(), 1);
    }

    #[test]
    fn time_weighted_not_reading_weighted() {
        // 100 lx for 30 s, then 400 lx for 10 s: (3000 + 4000) / 40 = 175.
        let mut s = LuxStats::new();
        s.start();
        s.reading(0.0, 100.0);
        s.reading(30.0, 400.0);
        s.stop(40.0);
        assert!(close(s.average(100.0), 175.0));
        assert!(close(s.lux_hours(100.0), 7000.0 / 3600.0));
        assert!(close(s.min(), 100.0));
        assert!(close(s.max(), 400.0));
        assert!(close(s.covered_seconds(100.0), 40.0));
        assert!(!s.running());
    }

    #[test]
    fn stopped_time_is_not_counted_and_restart_waits_for_a_reading() {
        let mut s = LuxStats::new();
        s.start();
        s.reading(0.0, 200.0);
        s.stop(10.0);
        s.start();
        s.reading(100.0, 0.0);
        s.stop(110.0);
        assert!(close(s.covered_seconds(500.0), 20.0));
        assert!(close(s.average(500.0), 100.0));
    }

    #[test]
    fn bad_values_ignored_and_reset_keeps_running() {
        let mut s = LuxStats::new();
        s.reading(0.0, 5.0); // not running
        assert_eq!(s.count(), 0);
        assert!(s.average(1.0).is_nan());
        s.start();
        s.reading(0.0, f64::NAN);
        s.reading(0.0, -3.0);
        assert_eq!(s.count(), 0);
        s.reading(1.0, 50.0);
        s.reading(2.0, 70.0);
        s.reset(3.0);
        assert_eq!(s.count(), 1);
        assert!(close(s.min(), 70.0));
        assert!(close(s.average(13.0), 70.0));
        assert!(close(s.covered_seconds(13.0), 10.0));
    }

    #[test]
    fn factor_and_camera() {
        assert!(factor_valid(1.0) && factor_valid(0.01) && factor_valid(100.0));
        assert!(!factor_valid(0.0) && !factor_valid(100.5) && !factor_valid(f64::NAN));
        assert!(close(apply_factor(200.0, 1.5), 300.0));
        assert!(apply_factor(200.0, 0.0).is_nan());
        // White, 1/100 s, ISO 100: 4500 × 1 / 1 = 4500 lx.
        assert!(close(camera_lux(1.0, 0.01, 100.0, DEFAULT_CAMERA_CONSTANT), 4500.0));
        assert!(camera_lux(0.5, 0.0, 100.0, 4500.0).is_nan());
        assert!(close(calibrate_constant(4500.0, 300.0, 450.0), 6750.0));
        assert!(calibrate_constant(4500.0, 0.0, 450.0).is_nan());
        let (y, clip) = frame_luminance(&[255, 255, 255, 255, 0, 0, 0, 255]);
        assert!(close(y, 0.5));
        assert!(close(clip, 0.5));
        assert!(frame_luminance(&[]).0.is_nan());
    }
}
