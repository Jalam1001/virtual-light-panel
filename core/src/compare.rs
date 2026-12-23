//! Device capability comparison (PRD v0.3.0 section 6).
//!
//! Compares two measured values of the same quantity taken under equivalent
//! conditions (same target, settings, distance and orientation; the apps
//! check that before calling). Uncertainties are standard uncertainties in
//! the value's unit and are combined as uncorrelated (root sum of squares).

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Comparison {
    /// a − b and its standard uncertainty.
    pub difference: f64,
    pub u_difference: f64,
    /// a / b and its standard uncertainty (first-order propagation).
    pub ratio: f64,
    pub u_ratio: f64,
    /// (a − b) / b × 100.
    pub percent_difference: f64,
}

/// Compares a (± ua) with b (± ub). An unknown uncertainty is NaN and makes
/// the combined uncertainty NaN, never zero. Ratio needs b > 0.
pub fn compare(a: f64, ua: f64, b: f64, ub: f64) -> Comparison {
    let nan = f64::NAN;
    if !a.is_finite() || !b.is_finite() {
        return Comparison { difference: nan, u_difference: nan, ratio: nan, u_ratio: nan, percent_difference: nan };
    }
    let unc_ok = |u: f64| u.is_finite() && u >= 0.0;
    let difference = a - b;
    let u_difference = if unc_ok(ua) && unc_ok(ub) { (ua * ua + ub * ub).sqrt() } else { nan };
    let (ratio, u_ratio, percent_difference) = if b > 0.0 {
        let r = a / b;
        let ur = if unc_ok(ua) && unc_ok(ub) && a != 0.0 {
            r.abs() * ((ua / a).powi(2) + (ub / b).powi(2)).sqrt()
        } else if unc_ok(ua) && unc_ok(ub) {
            ua / b
        } else {
            nan
        };
        (r, ur, (a - b) / b * 100.0)
    } else {
        (nan, nan, nan)
    };
    Comparison { difference, u_difference, ratio, u_ratio, percent_difference }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn reference_example() {
        // 120 ± 3 lx vs 100 ± 4 lx: difference 20 ± 5; ratio 1.2 ± 1.2·√(0.025² + 0.04²).
        let c = compare(120.0, 3.0, 100.0, 4.0);
        assert_eq!(c.difference, 20.0);
        assert!((c.u_difference - 5.0).abs() < 1e-12);
        assert!((c.ratio - 1.2).abs() < 1e-12);
        assert!((c.u_ratio - 1.2 * (0.025f64.powi(2) + 0.04f64.powi(2)).sqrt()).abs() < 1e-12);
        assert!((c.percent_difference - 20.0).abs() < 1e-12);
    }

    #[test]
    fn unknown_uncertainty_stays_unknown() {
        let c = compare(120.0, f64::NAN, 100.0, 4.0);
        assert!(c.u_difference.is_nan() && c.u_ratio.is_nan());
        assert!((c.ratio - 1.2).abs() < 1e-12);
        let z = compare(1.0, 0.1, 0.0, 0.1);
        assert!(z.ratio.is_nan() && z.percent_difference.is_nan());
        assert_eq!(z.difference, 1.0);
    }
}
