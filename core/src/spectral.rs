//! Spectral computation engine (PRD v0.3.0 section 6).
//!
//! Every function here takes a *measured* spectral power distribution (SPD):
//! wavelengths in nm (strictly increasing) and spectral irradiance values at
//! those wavelengths. Nothing here derives a spectrum from RGB pixel values or
//! from an illuminance reading; there is no such function in the core.
//!
//! Units. An absolute SPD is spectral irradiance in W m⁻² nm⁻¹, so a band
//! integral is irradiance in W m⁻² (divide by 10 for mW cm⁻²). A relative SPD
//! (arbitrary units) gives integrals in the same arbitrary units; only ratios
//! (fractions, melanopic DER) are meaningful for it.
//!
//! Integration. Band integrals use the trapezoidal rule on the piecewise
//! linear interpolant of the samples, cut exactly at the band edges; nothing
//! is extrapolated beyond the measured range (a band outside it is NaN).
//! Weighted integrals (CIE S 026 melanopic, CIE V(λ)) follow the CIE method:
//! the SPD is linearly interpolated onto the weighting function's own 1 nm
//! grid and summed with Δλ = 1 nm.

/// Watts per square metre to milliwatts per square centimetre.
pub const W_M2_TO_MW_CM2: f64 = 0.1;

/// Maximum luminous efficacy of radiation for photopic vision, Km, lm/W
/// (CIE 015:2018).
pub const KM_PHOTOPIC: f64 = 683.002;

/// Melanopic efficacy of luminous radiation of CIE standard illuminant D65,
/// K_mel,v^D65, in W/lm (CIE S 026/E:2018: 1.3262 mW/lm).
pub const K_MEL_D65_W_PER_LM: f64 = 1.3262e-3;

/// The blue band named in the PRD, nm.
pub const BLUE_LO_NM: f64 = 440.0;
pub const BLUE_HI_NM: f64 = 495.0;

/// Range and finest sampling interval CIE S 026 needs for α-opic quantities.
pub const CIE_RANGE_LO_NM: f64 = 380.0;
pub const CIE_RANGE_HI_NM: f64 = 780.0;
pub const CIE_MAX_STEP_NM: f64 = 5.0;

#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum SpdError {
    LengthMismatch,
    TooFewPoints,
    NotIncreasing,
    NotFinite,
}

impl SpdError {
    pub fn code(self) -> u32 {
        match self {
            SpdError::LengthMismatch => 1,
            SpdError::TooFewPoints => 2,
            SpdError::NotIncreasing => 3,
            SpdError::NotFinite => 4,
        }
    }
}

/// Checks that an SPD is structurally usable. Negative values are allowed
/// (instrument noise near zero is real data); they are integrated as given.
pub fn validate(wl: &[f64], v: &[f64]) -> Result<(), SpdError> {
    if wl.len() != v.len() {
        return Err(SpdError::LengthMismatch);
    }
    if wl.len() < 2 {
        return Err(SpdError::TooFewPoints);
    }
    if wl.iter().chain(v.iter()).any(|x| !x.is_finite()) {
        return Err(SpdError::NotFinite);
    }
    if wl.windows(2).any(|w| w[1] <= w[0]) {
        return Err(SpdError::NotIncreasing);
    }
    Ok(())
}

/// Largest gap between neighbouring samples, nm. NaN if fewer than two
/// samples or the wavelengths are not finite and strictly increasing.
pub fn max_step(wl: &[f64]) -> f64 {
    if wl.len() < 2 || wl.iter().any(|x| !x.is_finite()) || wl.windows(2).any(|w| w[1] <= w[0]) {
        return f64::NAN;
    }
    wl.windows(2).map(|w| w[1] - w[0]).fold(0.0, f64::max)
}

/// Linear interpolation of the SPD at wavelength x; NaN outside the samples.
pub fn interp(wl: &[f64], v: &[f64], x: f64) -> f64 {
    if validate(wl, v).is_err() || !x.is_finite() || x < wl[0] || x > wl[wl.len() - 1] {
        return f64::NAN;
    }
    // Binary search for the interval holding x.
    let i = match wl.binary_search_by(|p| p.partial_cmp(&x).unwrap()) {
        Ok(i) => return v[i],
        Err(i) => i,
    };
    let (x0, x1, y0, y1) = (wl[i - 1], wl[i], v[i - 1], v[i]);
    y0 + (y1 - y0) * (x - x0) / (x1 - x0)
}

/// ∫ E(λ) dλ from `lo` to `hi` (nm) over the piecewise linear SPD. NaN if the
/// SPD is invalid, if lo >= hi, or if the band reaches outside the measured
/// range (no extrapolation).
pub fn band_integral(wl: &[f64], v: &[f64], lo: f64, hi: f64) -> f64 {
    if validate(wl, v).is_err() || !lo.is_finite() || !hi.is_finite() || lo >= hi {
        return f64::NAN;
    }
    let (first, last) = (wl[0], wl[wl.len() - 1]);
    // A tolerance of 1e-9 nm lets a band edge equal to a sample point count.
    if lo < first - 1e-9 || hi > last + 1e-9 {
        return f64::NAN;
    }
    let (lo, hi) = (lo.max(first), hi.min(last));
    let mut sum = 0.0;
    for k in 0..wl.len() - 1 {
        let (a, b) = (wl[k], wl[k + 1]);
        let (s, e) = (a.max(lo), b.min(hi));
        if e <= s {
            continue;
        }
        let ys = v[k] + (v[k + 1] - v[k]) * (s - a) / (b - a);
        let ye = v[k] + (v[k + 1] - v[k]) * (e - a) / (b - a);
        sum += 0.5 * (ys + ye) * (e - s);
    }
    sum
}

/// Fraction of the integral over [lo, hi] relative to [tlo, thi]. NaN if
/// either is unavailable or the reference integral is not positive.
pub fn band_fraction(wl: &[f64], v: &[f64], lo: f64, hi: f64, tlo: f64, thi: f64) -> f64 {
    let part = band_integral(wl, v, lo, hi);
    let total = band_integral(wl, v, tlo, thi);
    if !part.is_finite() || !total.is_finite() || total <= 0.0 || lo < tlo || hi > thi {
        return f64::NAN;
    }
    part / total
}

/// Integrated 440 to 495 nm irradiance in the SPD's units × nm (W/m² for an
/// absolute SPD).
pub fn blue_integral(wl: &[f64], v: &[f64]) -> f64 {
    band_integral(wl, v, BLUE_LO_NM, BLUE_HI_NM)
}

/// A weighting function tabulated on a regular grid (CIE tables: 1 nm).
#[derive(Clone, Copy, Debug)]
pub struct Weighting<'a> {
    pub start_nm: f64,
    pub step_nm: f64,
    pub values: &'a [f64],
}

impl Weighting<'_> {
    pub fn end_nm(&self) -> f64 {
        self.start_nm + self.step_nm * (self.values.len().saturating_sub(1)) as f64
    }
}

/// Σ E(λᵢ) w(λᵢ) Δλ over the weighting grid, with E linearly interpolated at
/// each grid wavelength. Grid points outside the measured SPD are an error
/// (NaN) unless their weight is exactly zero.
pub fn weighted_sum(wl: &[f64], v: &[f64], w: &Weighting) -> f64 {
    if validate(wl, v).is_err() || w.values.is_empty() || !(w.step_nm > 0.0) {
        return f64::NAN;
    }
    let mut sum = 0.0;
    for (i, &wi) in w.values.iter().enumerate() {
        if wi == 0.0 {
            continue;
        }
        let x = w.start_nm + w.step_nm * i as f64;
        let e = interp(wl, v, x);
        if !e.is_finite() {
            return f64::NAN;
        }
        sum += e * wi * w.step_nm;
    }
    sum
}

/// Melanopic irradiance E_mel (W/m² for an absolute SPD in W m⁻² nm⁻¹), with
/// the CIE S 026 melanopic action spectrum s_mel(λ).
pub fn melanopic_irradiance(wl: &[f64], v: &[f64], s_mel: &Weighting) -> f64 {
    weighted_sum(wl, v, s_mel)
}

/// Illuminance E_v = Km Σ E(λ) V(λ) Δλ (lx for an absolute SPD).
pub fn illuminance(wl: &[f64], v: &[f64], v_lambda: &Weighting) -> f64 {
    KM_PHOTOPIC * weighted_sum(wl, v, v_lambda)
}

/// Melanopic daylight efficacy ratio (CIE S 026): (E_mel / E_v) / K_mel,v^D65.
/// Dimensionless, so it is valid for a relative SPD too.
pub fn melanopic_der(wl: &[f64], v: &[f64], s_mel: &Weighting, v_lambda: &Weighting) -> f64 {
    let e_mel = melanopic_irradiance(wl, v, s_mel);
    let e_v = illuminance(wl, v, v_lambda);
    if !e_mel.is_finite() || !e_v.is_finite() || e_v <= 0.0 {
        return f64::NAN;
    }
    (e_mel / e_v) / K_MEL_D65_W_PER_LM
}

/// Melanopic EDI (lx) from an absolute SPD: E_mel / K_mel,v^D65.
pub fn melanopic_edi(wl: &[f64], v: &[f64], s_mel: &Weighting) -> f64 {
    let e_mel = melanopic_irradiance(wl, v, s_mel);
    if !e_mel.is_finite() {
        return f64::NAN;
    }
    e_mel / K_MEL_D65_W_PER_LM
}

/// Melanopic EDI (lx) from a relative SPD and an illuminance measured at the
/// same position with a calibrated meter: mel DER × E_v (CIE S 026).
pub fn melanopic_edi_from_der(der: f64, measured_lux: f64) -> f64 {
    if !der.is_finite() || !measured_lux.is_finite() || der < 0.0 || measured_lux < 0.0 {
        return f64::NAN;
    }
    der * measured_lux
}

/// Whether the SPD covers the CIE 380 to 780 nm range at 5 nm or finer.
pub fn covers_cie_range(wl: &[f64]) -> bool {
    wl.len() >= 2
        && wl[0] <= CIE_RANGE_LO_NM + 1e-9
        && wl[wl.len() - 1] >= CIE_RANGE_HI_NM - 1e-9
        && max_step(wl) <= CIE_MAX_STEP_NM + 1e-9
}

#[cfg(test)]
mod tests {
    use super::*;

    fn grid(lo: f64, hi: f64, step: f64) -> Vec<f64> {
        let n = ((hi - lo) / step).round() as usize;
        (0..=n).map(|i| lo + step * i as f64).collect()
    }

    #[test]
    fn validation() {
        assert_eq!(validate(&[400.0], &[1.0]), Err(SpdError::TooFewPoints));
        assert_eq!(validate(&[400.0, 401.0], &[1.0]), Err(SpdError::LengthMismatch));
        assert_eq!(validate(&[401.0, 400.0], &[1.0, 1.0]), Err(SpdError::NotIncreasing));
        assert_eq!(validate(&[400.0, 400.0], &[1.0, 1.0]), Err(SpdError::NotIncreasing));
        assert_eq!(validate(&[400.0, 401.0], &[1.0, f64::NAN]), Err(SpdError::NotFinite));
        assert_eq!(validate(&[400.0, 401.0], &[-0.01, 1.0]), Ok(()));
    }

    #[test]
    fn flat_spectrum_band_is_exact() {
        // Reference example: 1 W m⁻² nm⁻¹ flat from 380 to 780 nm.
        // 440 to 495 nm holds 55 W/m² = 5.5 mW/cm²; fraction 55/400.
        let wl = grid(380.0, 780.0, 5.0);
        let v = vec![1.0; wl.len()];
        assert!((blue_integral(&wl, &v) - 55.0).abs() < 1e-12);
        assert!((blue_integral(&wl, &v) * W_M2_TO_MW_CM2 - 5.5).abs() < 1e-12);
        assert!((band_fraction(&wl, &v, 440.0, 495.0, 380.0, 780.0) - 0.1375).abs() < 1e-12);
        assert!((band_integral(&wl, &v, 380.0, 780.0) - 400.0).abs() < 1e-12);
    }

    #[test]
    fn trapezoid_is_exact_for_linear_spd_and_cuts_inside_intervals() {
        // E(λ) = 2λ sampled every 10 nm; ∫ from 443 to 497 = λ² |443..497.
        let wl = grid(400.0, 600.0, 10.0);
        let v: Vec<f64> = wl.iter().map(|x| 2.0 * x).collect();
        let want = 497.0f64.powi(2) - 443.0f64.powi(2);
        assert!((band_integral(&wl, &v, 443.0, 497.0) - want).abs() < 1e-9);
        assert!((interp(&wl, &v, 455.5) - 911.0).abs() < 1e-12);
    }

    #[test]
    fn gaussian_reference_value() {
        // Gaussian peak 1 W m⁻² nm⁻¹ at 460 nm, σ = 10 nm, sampled at 0.1 nm.
        // Over ±∞: σ√(2π) = 25.0662827463 W/m². 440 to 495 nm is μ−2σ to μ+3.5σ:
        // σ√(2π)·(Φ(3.5) − Φ(−2)) = 25.0662827463 × 0.9770169 = 24.490...
        let wl = grid(380.0, 780.0, 0.1);
        let v: Vec<f64> = wl.iter().map(|x| (-(x - 460.0f64).powi(2) / 200.0).exp()).collect();
        let total = band_integral(&wl, &v, 380.0, 780.0);
        assert!((total - 25.066_282_746_3).abs() < 1e-4, "{total}");
        // Φ(3.5) = 0.999767371, Φ(−2) = 0.022750132 → 0.977017239.
        let want = 25.066_282_746_3 * (0.999_767_371 - 0.022_750_132);
        assert!((blue_integral(&wl, &v) - want).abs() < 1e-4, "{}", blue_integral(&wl, &v));
    }

    #[test]
    fn no_extrapolation() {
        let wl = grid(450.0, 700.0, 5.0);
        let v = vec![1.0; wl.len()];
        assert!(blue_integral(&wl, &v).is_nan(), "440 is outside the measured range");
        assert!(band_integral(&wl, &v, 500.0, 500.0).is_nan());
        assert!(interp(&wl, &v, 449.0).is_nan());
        assert!(band_fraction(&wl, &v, 440.0, 495.0, 380.0, 780.0).is_nan());
    }

    #[test]
    fn weighted_sum_and_der_with_a_test_weighting() {
        // A synthetic weighting (not a CIE table): 1 at 490 nm only.
        let ones = [1.0];
        let w = Weighting { start_nm: 490.0, step_nm: 1.0, values: &ones };
        let wl = grid(380.0, 780.0, 5.0);
        let v = vec![0.002; wl.len()];
        assert!((weighted_sum(&wl, &v, &w) - 0.002).abs() < 1e-15);
        // Zero weights outside the SPD are ignored; non-zero ones are an error.
        let zw = [0.0, 1.0];
        let w2 = Weighting { start_nm: 300.0, step_nm: 200.0, values: &zw };
        assert!((weighted_sum(&wl, &v, &w2) - 0.002 * 200.0).abs() < 1e-12);
        let bad = [1.0, 1.0];
        let w3 = Weighting { start_nm: 300.0, step_nm: 200.0, values: &bad };
        assert!(weighted_sum(&wl, &v, &w3).is_nan());
        // mEDI from DER and a measured illuminance.
        assert!((melanopic_edi_from_der(0.5, 300.0) - 150.0).abs() < 1e-12);
        assert!(melanopic_edi_from_der(f64::NAN, 300.0).is_nan());
        assert!(melanopic_edi_from_der(0.5, -1.0).is_nan());
    }

    #[test]
    fn cie_coverage_rule() {
        assert!(covers_cie_range(&grid(380.0, 780.0, 5.0)));
        assert!(covers_cie_range(&grid(360.0, 830.0, 1.0)));
        assert!(!covers_cie_range(&grid(380.0, 780.0, 10.0)));
        assert!(!covers_cie_range(&grid(400.0, 780.0, 5.0)));
        assert!(!covers_cie_range(&grid(380.0, 700.0, 5.0)));
    }
}
