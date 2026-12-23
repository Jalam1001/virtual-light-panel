//! AS7341 multispectral sensor data handling (PRD v0.3.0 section 7).
//!
//! The AS7341 (ams OSRAM) is a low-cost 11-channel sensor: eight visible
//! filter channels F1 to F8, Clear, NIR and a flicker channel. It is not a
//! calibrated spectrometer. Its outputs here stay *relative*: raw ADC counts,
//! dark-corrected counts and "basic counts" normalised by gain and
//! integration time. No function turns them into spectral irradiance, an SPD
//! or melanopic EDI; that needs a calibration transfer against a reference
//! instrument, which the project does not have.
//!
//! Register relationships are from the AS7341 datasheet: integration time
//! t_int = (ATIME + 1) × (ASTEP + 1) × 2.78 µs; full-scale ADC count
//! = min(65535, (ATIME + 1) × (ASTEP + 1)); AGAIN 0..=10 selects 0.5× to 512×.

/// Channel order used in packets and records.
pub const CHANNELS: [&str; 10] = ["F1", "F2", "F3", "F4", "F5", "F6", "F7", "F8", "Clear", "NIR"];

/// Nominal filter centre wavelengths (nm) from the datasheet. Clear and NIR
/// are broadband (NaN here; NIR is nominally about 910 nm). These label the
/// plot axis only; the filters are tens of nm wide and the values are not
/// spectral samples.
pub const NOMINAL_CENTRE_NM: [f64; 10] = [415.0, 445.0, 480.0, 515.0, 555.0, 590.0, 630.0, 680.0, f64::NAN, f64::NAN];

/// Integration time step, µs.
pub const ASTEP_US: f64 = 2.78;

/// Gain factor for AGAIN register value 0..=10 (0.5× … 512×); NaN otherwise.
pub fn gain_factor(again: u32) -> f64 {
    match again {
        0 => 0.5,
        1..=10 => (1u32 << (again - 1)) as f64,
        _ => f64::NAN,
    }
}

/// Integration time in ms for ATIME 0..=255 and ASTEP 0..=65534; NaN otherwise.
pub fn integration_ms(atime: u32, astep: u32) -> f64 {
    if atime > 255 || astep > 65534 {
        return f64::NAN;
    }
    (atime as f64 + 1.0) * (astep as f64 + 1.0) * ASTEP_US / 1000.0
}

/// Full-scale (saturation) ADC count for the integration settings.
pub fn full_scale(atime: u32, astep: u32) -> f64 {
    if atime > 255 || astep > 65534 {
        return f64::NAN;
    }
    ((atime as f64 + 1.0) * (astep as f64 + 1.0)).min(65535.0)
}

/// Whether a raw count is at full scale (saturated: unusable for that setting).
pub fn is_saturated(raw: f64, atime: u32, astep: u32) -> bool {
    let fs = full_scale(atime, astep);
    fs.is_finite() && raw >= fs
}

/// Dark-corrected count: raw − dark, both taken with the same gain and
/// integration settings. Can be slightly negative from noise; it is kept as
/// it is so averaging stays unbiased. NaN for non-finite or negative input.
pub fn dark_corrected(raw: f64, dark: f64) -> f64 {
    if !raw.is_finite() || !dark.is_finite() || raw < 0.0 || dark < 0.0 {
        return f64::NAN;
    }
    raw - dark
}

/// Basic counts (ams application note convention): corrected count divided by
/// gain factor and integration time in ms. Relative units only.
pub fn basic_counts(corrected: f64, again: u32, atime: u32, astep: u32) -> f64 {
    let g = gain_factor(again);
    let t = integration_ms(atime, astep);
    if !corrected.is_finite() || !g.is_finite() || !t.is_finite() || t <= 0.0 {
        return f64::NAN;
    }
    corrected / (g * t)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn gain_table() {
        assert_eq!(gain_factor(0), 0.5);
        assert_eq!(gain_factor(1), 1.0);
        assert_eq!(gain_factor(4), 8.0);
        assert_eq!(gain_factor(9), 256.0);
        assert_eq!(gain_factor(10), 512.0);
        assert!(gain_factor(11).is_nan());
    }

    #[test]
    fn integration_time_from_datasheet_formula() {
        // ATIME 29, ASTEP 599: 30 × 600 × 2.78 µs = 50.04 ms; full scale 18000.
        assert!((integration_ms(29, 599) - 50.04).abs() < 1e-9);
        assert_eq!(full_scale(29, 599), 18000.0);
        // ATIME 100, ASTEP 999: 101 × 1000 > 65535 → full scale 65535.
        assert_eq!(full_scale(100, 999), 65535.0);
        assert!(integration_ms(256, 0).is_nan());
        assert!(is_saturated(18000.0, 29, 599));
        assert!(!is_saturated(17999.0, 29, 599));
    }

    #[test]
    fn dark_and_basic_counts() {
        assert_eq!(dark_corrected(1250.0, 50.0), 1200.0);
        assert_eq!(dark_corrected(40.0, 50.0), -10.0);
        assert!(dark_corrected(-1.0, 0.0).is_nan());
        // 1200 counts at 8× gain and 50.04 ms: 1200 / (8 × 50.04).
        let b = basic_counts(1200.0, 4, 29, 599);
        assert!((b - 1200.0 / (8.0 * 50.04)).abs() < 1e-12);
        // Same light at double gain and double counts gives the same basic count.
        assert!((basic_counts(2400.0, 5, 29, 599) - b).abs() < 1e-12);
        assert!(basic_counts(1.0, 11, 29, 599).is_nan());
    }
}
