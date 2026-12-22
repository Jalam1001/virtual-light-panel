//! Optical exposure arithmetic (PRD section 8).
//!
//! Only irradiance that was actually measured (or specified, with its source
//! recorded) may be fed in here. This module never derives irradiance from
//! RGB pixel values or from lux: that needs a spectral model and calibration,
//! which the project does not have yet (v0.3.0).
//!
//! Equal energy density delivered at different irradiances does not
//! necessarily produce equal biological effects (reciprocity can fail), so a
//! J/cm² figure on its own is not a "dose" in the biological sense.

/// Energy density D in J/cm² from irradiance I in mW/cm² and exposure time t
/// in seconds: D = I x t / 1000. Returns NaN for negative or non-finite input.
pub fn energy_density_j_per_cm2(irradiance_mw_per_cm2: f64, seconds: f64) -> f64 {
    if !irradiance_mw_per_cm2.is_finite()
        || !seconds.is_finite()
        || irradiance_mw_per_cm2 < 0.0
        || seconds < 0.0
    {
        return f64::NAN;
    }
    irradiance_mw_per_cm2 * seconds / 1000.0
}

/// Exposure time in seconds needed to reach energy density D (J/cm²) at
/// irradiance I (mW/cm²): t = 1000 x D / I. NaN when I is zero or input is invalid.
pub fn seconds_for_energy_density(irradiance_mw_per_cm2: f64, j_per_cm2: f64) -> f64 {
    if !irradiance_mw_per_cm2.is_finite()
        || !j_per_cm2.is_finite()
        || irradiance_mw_per_cm2 <= 0.0
        || j_per_cm2 < 0.0
    {
        return f64::NAN;
    }
    1000.0 * j_per_cm2 / irradiance_mw_per_cm2
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn prd_formula() {
        // 10 mW/cm2 for 60 s = 0.6 J/cm2.
        assert!((energy_density_j_per_cm2(10.0, 60.0) - 0.6).abs() < 1e-12);
        assert_eq!(energy_density_j_per_cm2(0.0, 600.0), 0.0);
        assert!((seconds_for_energy_density(10.0, 0.6) - 60.0).abs() < 1e-9);
    }

    #[test]
    fn rejects_bad_input() {
        assert!(energy_density_j_per_cm2(-1.0, 1.0).is_nan());
        assert!(energy_density_j_per_cm2(1.0, -1.0).is_nan());
        assert!(energy_density_j_per_cm2(f64::NAN, 1.0).is_nan());
        assert!(energy_density_j_per_cm2(f64::INFINITY, 1.0).is_nan());
        assert!(seconds_for_energy_density(0.0, 1.0).is_nan());
    }
}
