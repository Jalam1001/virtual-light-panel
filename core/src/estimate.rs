//! v0.5.0: estimated (not calibrated) melanopic DER for light shown on a
//! display, for use when no spectrometer is available.
//!
//! This is a MODEL, not a measurement. A display's light is treated as the
//! sum of its three primaries, each modelled as a Gaussian band (a peak
//! wavelength and a full width at half maximum). The amounts of the three
//! primaries are solved so that their mixture has the CIE XYZ of the sRGB
//! colour sent to the screen (IEC 61966-2-1 matrix, D65 white). Two cases are
//! covered: a colour-managed screen (the mixture matches the sRGB colour) and
//! an unmanaged one (each channel drives its own primary directly, scaled so
//! that full white is D65). XYZ of each band uses the multi-lobe analytic
//! approximation of the CIE 1931 colour-matching functions by Wyman, Sloan
//! and Shirley (2013), JCGT 2(2):1-11, Table 1. The melanopic DER of the
//! mixture then uses the CIE S 026 tables in [`crate::cie`].
//!
//! No device in this project has a measured spectrum, so the band parameters
//! are not device data. They span a range meant to cover both LCD panels lit
//! by blue LEDs with phosphor (broad green and red) and OLED panels (narrower
//! bands); the low and high results are the extremes over that grid and over
//! both cases, so a real display can still fall outside them. Nothing here is
//! used by the feasibility check, which still needs calibrated measurements.

use crate::cie;
use crate::color::srgb_to_linear;
use crate::spectral::K_MEL_D65_W_PER_LM;

/// Model grid for each primary: (peak wavelengths nm, FWHM values nm).
/// Nominal values are the middle entries.
pub const BLUE: ([f64; 3], [f64; 3]) = ([445.0, 455.0, 465.0], [20.0, 25.0, 35.0]);
pub const GREEN: ([f64; 3], [f64; 3]) = ([520.0, 530.0, 545.0], [30.0, 45.0, 70.0]);
pub const RED: ([f64; 3], [f64; 3]) = ([610.0, 620.0, 635.0], [20.0, 35.0, 60.0]);

/// sRGB linear to XYZ (D65), IEC 61966-2-1.
const SRGB_XYZ: [[f64; 3]; 3] = [[0.4124, 0.3576, 0.1805], [0.2126, 0.7152, 0.0722], [0.0193, 0.1192, 0.9505]];

fn lobe(l: f64, a: f64, b: f64, g: f64, d: f64) -> f64 {
    let t = (l - b) * if l < b { g } else { d };
    a * (-0.5 * t * t).exp()
}

/// CIE 1931 2° colour-matching functions, analytic approximation
/// (Wyman, Sloan and Shirley 2013, Table 1).
pub fn cmf(l: f64) -> [f64; 3] {
    [
        lobe(l, 0.362, 442.0, 0.0624, 0.0374) + lobe(l, 1.056, 599.8, 0.0264, 0.0323) + lobe(l, -0.065, 501.1, 0.0490, 0.0382),
        lobe(l, 0.821, 568.8, 0.0213, 0.0247) + lobe(l, 0.286, 530.9, 0.0613, 0.0322),
        lobe(l, 1.217, 437.0, 0.0845, 0.0278) + lobe(l, 0.681, 459.0, 0.0385, 0.0725),
    ]
}

/// One band's integrals on the CIE 380 to 780 nm 1 nm grid, for unit peak:
/// [X, Y, Z] from the analytic CMFs, E_v / Km (from the CIE V(λ) table) and
/// E_mel (from the CIE s_mel table).
#[derive(Clone, Copy, Debug)]
pub struct Band {
    pub xyz: [f64; 3],
    pub v: f64,
    pub mel: f64,
}

pub fn band(peak_nm: f64, fwhm_nm: f64) -> Option<Band> {
    let (s, v) = (cie::s_mel()?, cie::v_lambda()?);
    if !(peak_nm.is_finite() && fwhm_nm.is_finite() && fwhm_nm > 0.0) {
        return None;
    }
    let sigma = fwhm_nm / (2.0 * (2.0 * std::f64::consts::LN_2).sqrt());
    let mut b = Band { xyz: [0.0; 3], v: 0.0, mel: 0.0 };
    for (i, (&sv, &vv)) in s.values.iter().zip(v.values.iter()).enumerate() {
        let l = s.start_nm + s.step_nm * i as f64;
        let e = (-0.5 * ((l - peak_nm) / sigma).powi(2)).exp();
        let c = cmf(l);
        for k in 0..3 {
            b.xyz[k] += e * c[k];
        }
        b.v += e * vv;
        b.mel += e * sv;
    }
    Some(b)
}

/// Melanopic DER of one band alone.
pub fn band_der(peak_nm: f64, fwhm_nm: f64) -> f64 {
    match band(peak_nm, fwhm_nm) {
        Some(b) if b.v > 0.0 => (b.mel / (crate::spectral::KM_PHOTOPIC * b.v)) / K_MEL_D65_W_PER_LM,
        _ => f64::NAN,
    }
}

fn solve3(m: [[f64; 3]; 3], y: [f64; 3]) -> Option<[f64; 3]> {
    let det = |a: [[f64; 3]; 3]| a[0][0] * (a[1][1] * a[2][2] - a[1][2] * a[2][1]) - a[0][1] * (a[1][0] * a[2][2] - a[1][2] * a[2][0]) + a[0][2] * (a[1][0] * a[2][1] - a[1][1] * a[2][0]);
    let d = det(m);
    if d.abs() < 1e-12 {
        return None;
    }
    let mut x = [0.0; 3];
    for c in 0..3 {
        let mut a = m;
        for r in 0..3 {
            a[r][c] = y[r];
        }
        x[c] = det(a) / d;
    }
    Some(x)
}

/// DER of a mixture of three bands for one case (managed or not).
fn mixture_der(bands: &[Band; 3], lin: [f64; 3], managed: bool) -> f64 {
    // Columns: XYZ of red, green, blue bands.
    let m = [[bands[0].xyz[0], bands[1].xyz[0], bands[2].xyz[0]], [bands[0].xyz[1], bands[1].xyz[1], bands[2].xyz[1]], [bands[0].xyz[2], bands[1].xyz[2], bands[2].xyz[2]]];
    let target = |c: [f64; 3]| [0, 1, 2].map(|r| SRGB_XYZ[r][0] * c[0] + SRGB_XYZ[r][1] * c[1] + SRGB_XYZ[r][2] * c[2]);
    let amounts = if managed {
        match solve3(m, target(lin)) {
            Some(a) => a.map(|v| v.max(0.0)), // outside the model gamut: nearest the screen can do
            None => return f64::NAN,
        }
    } else {
        match solve3(m, target([1.0, 1.0, 1.0])) {
            Some(w) => [w[0] * lin[0], w[1] * lin[1], w[2] * lin[2]],
            None => return f64::NAN,
        }
    };
    let ev: f64 = (0..3).map(|i| amounts[i] * bands[i].v).sum();
    let mel: f64 = (0..3).map(|i| amounts[i] * bands[i].mel).sum();
    if !(ev > 0.0) {
        return f64::NAN;
    }
    (mel / (crate::spectral::KM_PHOTOPIC * ev)) / K_MEL_D65_W_PER_LM
}

/// Estimated melanopic DER of a colour shown on a display.
/// `r`, `g`, `b` are sRGB-encoded channel values 0..1 as sent to the screen.
/// `which`: 0 nominal, 1 low end, 2 high end of the model range.
/// NaN for black or invalid input.
pub fn display_der(r: f64, g: f64, b: f64, which: u32) -> f64 {
    if ![r, g, b].iter().all(|c| c.is_finite() && (0.0..=1.0).contains(c)) || which > 2 || r + g + b == 0.0 {
        return f64::NAN;
    }
    let lin = [srgb_to_linear(r), srgb_to_linear(g), srgb_to_linear(b)];
    let mk = |p: &([f64; 3], [f64; 3]), i: usize, j: usize| band(p.0[i], p.1[j]);
    if which == 0 {
        let bs = match (mk(&RED, 1, 1), mk(&GREEN, 1, 1), mk(&BLUE, 1, 1)) {
            (Some(a), Some(b), Some(c)) => [a, b, c],
            _ => return f64::NAN,
        };
        return mixture_der(&bs, lin, true);
    }
    let all = |p: &([f64; 3], [f64; 3])| -> Vec<Band> { (0..3).flat_map(|i| (0..3).filter_map(move |j| mk(p, i, j))).collect() };
    let (rs, gs, bls) = (all(&RED), all(&GREEN), all(&BLUE));
    let mut lo = f64::INFINITY;
    let mut hi = f64::NEG_INFINITY;
    for rb in &rs {
        for gb in &gs {
            for bb in &bls {
                for managed in [true, false] {
                    let d = mixture_der(&[*rb, *gb, *bb], lin, managed);
                    if d.is_finite() {
                        lo = lo.min(d);
                        hi = hi.max(d);
                    }
                }
            }
        }
    }
    if which == 1 { lo } else { hi }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn bands_order_blue_green_red() {
        let b = band_der(455.0, 25.0);
        let g = band_der(530.0, 45.0);
        let r = band_der(620.0, 35.0);
        assert!(b > g && g > r, "{b} {g} {r}");
        assert!(r < 0.05, "red has almost no melanopic effect: {r}");
        // Analytic CMF check: y-bar near V(555) = 1.
        assert!((cmf(555.0)[1] - 1.0).abs() < 0.02);
        assert!(b > 1.0, "blue is more melanopic than D65 per lux: {b}");
    }

    #[test]
    fn range_contains_nominal_and_black_is_unavailable() {
        for c in [[1.0, 1.0, 1.0], [0.0, 0.0, 1.0], [1.0, 0.0, 0.0], [0.0, 1.0, 0.0], [1.0, 0.5, 0.1]] {
            let n = display_der(c[0], c[1], c[2], 0);
            let lo = display_der(c[0], c[1], c[2], 1);
            let hi = display_der(c[0], c[1], c[2], 2);
            assert!(lo <= n && n <= hi, "{c:?}: {lo} {n} {hi}");
        }
        assert!(display_der(0.0, 0.0, 0.0, 0).is_nan());
        assert!(display_der(1.2, 0.0, 0.0, 0).is_nan());
        assert!(display_der(1.0, 1.0, 1.0, 3).is_nan());
    }

    #[test]
    fn white_is_near_daylight_and_red_is_far_below() {
        // A three-primary white has less melanopic light per lux than D65.
        let n = display_der(1.0, 1.0, 1.0, 0);
        assert!(n > 0.5 && n < 1.2, "{n}");
        assert!(display_der(1.0, 0.0, 0.0, 2) < 0.5);
        assert!(display_der(0.0, 0.0, 1.0, 1) > 2.0);
    }
}
