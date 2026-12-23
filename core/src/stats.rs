//! Measurement repeatability statistics (PRD v0.3.0 section 6).
//!
//! Summary statistics of repeated readings of one quantity under one set of
//! conditions: count, mean, sample standard deviation (n − 1), coefficient of
//! variation, standard error of the mean, extremes and a two-sided 95 %
//! confidence interval for the mean from Student's t distribution. The mean
//! and standard deviation use a two-pass algorithm so large offsets (for
//! example 10000000.2 ± 0.1) keep full precision.

#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Summary {
    pub n: usize,
    pub mean: f64,
    /// Sample standard deviation (divisor n − 1). NaN for n < 2.
    pub sd: f64,
    /// sd / |mean| × 100 %. NaN when the mean is 0 or n < 2.
    pub cv_percent: f64,
    /// sd / √n. NaN for n < 2.
    pub sem: f64,
    pub min: f64,
    pub max: f64,
    /// Half-width of the two-sided 95 % confidence interval of the mean,
    /// t(0.975, n − 1) × sem. NaN for n < 2.
    pub ci95_half: f64,
}

/// Summarises the finite values; non-finite entries are ignored.
pub fn summarize(xs: &[f64]) -> Summary {
    let v: Vec<f64> = xs.iter().copied().filter(|x| x.is_finite()).collect();
    let n = v.len();
    let nan = f64::NAN;
    if n == 0 {
        return Summary { n, mean: nan, sd: nan, cv_percent: nan, sem: nan, min: nan, max: nan, ci95_half: nan };
    }
    let mean0 = v.iter().sum::<f64>() / n as f64;
    // Second pass corrects the mean for rounding in the first.
    let mean = mean0 + v.iter().map(|x| x - mean0).sum::<f64>() / n as f64;
    let min = v.iter().copied().fold(f64::INFINITY, f64::min);
    let max = v.iter().copied().fold(f64::NEG_INFINITY, f64::max);
    if n < 2 {
        return Summary { n, mean, sd: nan, cv_percent: nan, sem: nan, min, max, ci95_half: nan };
    }
    let ss: f64 = v.iter().map(|x| (x - mean) * (x - mean)).sum();
    let comp: f64 = v.iter().map(|x| x - mean).sum();
    let var = (ss - comp * comp / n as f64) / (n - 1) as f64;
    let sd = var.max(0.0).sqrt();
    let sem = sd / (n as f64).sqrt();
    let cv_percent = if mean != 0.0 { sd / mean.abs() * 100.0 } else { nan };
    let ci95_half = t_quantile(0.975, (n - 1) as f64) * sem;
    Summary { n, mean, sd, cv_percent, sem, min, max, ci95_half }
}

/// Natural log of the gamma function (Lanczos, g = 7, n = 9; |error| < 1e-14
/// for x > 0).
pub fn ln_gamma(x: f64) -> f64 {
    const G: [f64; 9] = [
        0.999_999_999_999_809_9,
        676.520_368_121_885_1,
        -1_259.139_216_722_402_8,
        771.323_428_777_653_1,
        -176.615_029_162_140_6,
        12.507_343_278_686_905,
        -0.138_571_095_265_720_12,
        9.984_369_578_019_572e-6,
        1.505_632_735_149_311_6e-7,
    ];
    if x < 0.5 {
        // Reflection.
        return (std::f64::consts::PI / (std::f64::consts::PI * x).sin()).ln() - ln_gamma(1.0 - x);
    }
    let x = x - 1.0;
    let mut a = G[0];
    let t = x + 7.5;
    for (i, g) in G.iter().enumerate().skip(1) {
        a += g / (x + i as f64);
    }
    0.5 * (2.0 * std::f64::consts::PI).ln() + (x + 0.5) * t.ln() - t + a.ln()
}

/// Continued fraction for the regularized incomplete beta function
/// (modified Lentz).
fn beta_cf(a: f64, b: f64, x: f64) -> f64 {
    const TINY: f64 = 1e-300;
    let (qab, qap, qam) = (a + b, a + 1.0, a - 1.0);
    let mut c = 1.0;
    let mut d = 1.0 - qab * x / qap;
    if d.abs() < TINY {
        d = TINY;
    }
    d = 1.0 / d;
    let mut h = d;
    for m in 1..400 {
        let m = m as f64;
        let m2 = 2.0 * m;
        let aa = m * (b - m) * x / ((qam + m2) * (a + m2));
        d = 1.0 + aa * d;
        if d.abs() < TINY {
            d = TINY;
        }
        c = 1.0 + aa / c;
        if c.abs() < TINY {
            c = TINY;
        }
        d = 1.0 / d;
        h *= d * c;
        let aa = -(a + m) * (qab + m) * x / ((a + m2) * (qap + m2));
        d = 1.0 + aa * d;
        if d.abs() < TINY {
            d = TINY;
        }
        c = 1.0 + aa / c;
        if c.abs() < TINY {
            c = TINY;
        }
        d = 1.0 / d;
        let del = d * c;
        h *= del;
        if (del - 1.0).abs() < 1e-16 {
            break;
        }
    }
    h
}

/// Regularized incomplete beta function I_x(a, b).
pub fn inc_beta(a: f64, b: f64, x: f64) -> f64 {
    if !(a > 0.0 && b > 0.0) || !(0.0..=1.0).contains(&x) {
        return f64::NAN;
    }
    if x == 0.0 || x == 1.0 {
        return x;
    }
    let ln_bt = ln_gamma(a + b) - ln_gamma(a) - ln_gamma(b) + a * x.ln() + b * (1.0 - x).ln();
    let bt = ln_bt.exp();
    if x < (a + 1.0) / (a + b + 2.0) {
        bt * beta_cf(a, b, x) / a
    } else {
        1.0 - bt * beta_cf(b, a, 1.0 - x) / b
    }
}

/// Student's t cumulative distribution function with ν degrees of freedom.
pub fn t_cdf(t: f64, nu: f64) -> f64 {
    if !t.is_finite() || !(nu > 0.0) {
        return f64::NAN;
    }
    let x = nu / (nu + t * t);
    let tail = 0.5 * inc_beta(0.5 * nu, 0.5, x);
    if t >= 0.0 { 1.0 - tail } else { tail }
}

/// Quantile of Student's t distribution (p in (0, 1)), by bisection on the
/// CDF to about 1e-12.
pub fn t_quantile(p: f64, nu: f64) -> f64 {
    if !(p > 0.0 && p < 1.0) || !(nu > 0.0) {
        return f64::NAN;
    }
    if p == 0.5 {
        return 0.0;
    }
    if p < 0.5 {
        return -t_quantile(1.0 - p, nu);
    }
    let (mut lo, mut hi) = (0.0, 1.0);
    while t_cdf(hi, nu) < p {
        hi *= 2.0;
        if hi > 1e12 {
            return f64::NAN;
        }
    }
    for _ in 0..200 {
        let mid = 0.5 * (lo + hi);
        if t_cdf(mid, nu) < p {
            lo = mid;
        } else {
            hi = mid;
        }
        if hi - lo < 1e-13 * hi.max(1.0) {
            break;
        }
    }
    0.5 * (lo + hi)
}

/// Least-squares slope and coefficient of determination of ln(y) against
/// ln(x): a power law y = k·x^slope fitted to measured points only. Points
/// with x <= 0 or y <= 0 are skipped. Needs at least 3 usable points (NaN
/// otherwise). This describes the data; it does not assume any law.
pub fn log_log_fit(xs: &[f64], ys: &[f64]) -> (f64, f64, usize) {
    let pts: Vec<(f64, f64)> = xs
        .iter()
        .zip(ys)
        .filter(|(x, y)| x.is_finite() && y.is_finite() && **x > 0.0 && **y > 0.0)
        .map(|(x, y)| (x.ln(), y.ln()))
        .collect();
    let n = pts.len();
    if n < 3 {
        return (f64::NAN, f64::NAN, n);
    }
    let mx = pts.iter().map(|p| p.0).sum::<f64>() / n as f64;
    let my = pts.iter().map(|p| p.1).sum::<f64>() / n as f64;
    let sxx: f64 = pts.iter().map(|p| (p.0 - mx).powi(2)).sum();
    let sxy: f64 = pts.iter().map(|p| (p.0 - mx) * (p.1 - my)).sum();
    let syy: f64 = pts.iter().map(|p| (p.1 - my).powi(2)).sum();
    if sxx == 0.0 {
        return (f64::NAN, f64::NAN, n);
    }
    let slope = sxy / sxx;
    let r2 = if syy == 0.0 { 1.0 } else { (sxy * sxy) / (sxx * syy) };
    (slope, r2, n)
}

#[cfg(test)]
mod tests {
    use super::*;

    fn close(a: f64, b: f64, tol: f64) -> bool {
        (a - b).abs() <= tol * b.abs().max(1.0)
    }

    #[test]
    fn textbook_example() {
        // 2, 4, 4, 4, 5, 5, 7, 9: mean 5, Σ(x−x̄)² = 32, sample sd = √(32/7).
        let s = summarize(&[2.0, 4.0, 4.0, 4.0, 5.0, 5.0, 7.0, 9.0]);
        assert_eq!(s.n, 8);
        assert!(close(s.mean, 5.0, 1e-15));
        assert!(close(s.sd, (32.0f64 / 7.0).sqrt(), 1e-15));
        assert!(close(s.sem, (32.0f64 / 7.0).sqrt() / 8f64.sqrt(), 1e-15));
        assert!(close(s.cv_percent, (32.0f64 / 7.0).sqrt() / 5.0 * 100.0, 1e-14));
        assert_eq!((s.min, s.max), (2.0, 9.0));
        // t(0.975, 7) = 2.364624 (standard tables).
        assert!(close(s.ci95_half / s.sem, 2.364_624, 1e-6));
    }

    #[test]
    fn large_offset_precision_analytic_cases() {
        // Constructed like NIST StRD NumAcc1..4; mean and sd follow exactly
        // from the construction.
        let s = summarize(&[10_000_001.0, 10_000_003.0, 10_000_002.0]);
        assert!(close(s.mean, 10_000_002.0, 1e-15));
        assert!(close(s.sd, 1.0, 1e-12));
        for base in [1.2, 1_000_000.2, 10_000_000.2] {
            // base, then 500 pairs of base − 0.1 and base + 0.1 (1001 values):
            // mean = base, sd = √(1000 × 0.01 / 1000) = 0.1.
            let mut v = vec![base];
            for _ in 0..500 {
                v.push(base - 0.1);
                v.push(base + 0.1);
            }
            let s = summarize(&v);
            assert_eq!(s.n, 1001);
            assert!(close(s.mean, base, 1e-15), "{base}: {}", s.mean);
            assert!((s.sd - 0.1).abs() < 1e-8, "{base}: {}", s.sd);
        }
    }

    #[test]
    fn small_samples_and_bad_values() {
        let one = summarize(&[3.0, f64::NAN, f64::INFINITY]);
        assert_eq!(one.n, 1);
        assert_eq!(one.mean, 3.0);
        assert!(one.sd.is_nan() && one.ci95_half.is_nan() && one.cv_percent.is_nan());
        assert!(summarize(&[]).mean.is_nan());
        let zero = summarize(&[-1.0, 1.0]);
        assert_eq!(zero.mean, 0.0);
        assert!(zero.cv_percent.is_nan());
        let same = summarize(&[4.0, 4.0, 4.0]);
        assert_eq!(same.sd, 0.0);
        assert_eq!(same.cv_percent, 0.0);
    }

    #[test]
    fn t_quantiles_match_standard_tables() {
        // Two-sided 95 % critical values, t(0.975, ν).
        let table = [
            (1.0, 12.706_205), (2.0, 4.302_653), (3.0, 3.182_446), (4.0, 2.776_445),
            (5.0, 2.570_582), (6.0, 2.446_912), (7.0, 2.364_624), (8.0, 2.306_004),
            (9.0, 2.262_157), (10.0, 2.228_139), (15.0, 2.131_450), (20.0, 2.085_963),
            (25.0, 2.059_539), (29.0, 2.045_230), (30.0, 2.042_272),
        ];
        for (nu, want) in table {
            let got = t_quantile(0.975, nu);
            assert!((got - want).abs() < 2e-6, "ν={nu}: {got} vs {want}");
        }
        // ν → ∞ tends to the normal quantile 1.959964.
        assert!((t_quantile(0.975, 1e7) - 1.959_964).abs() < 1e-5);
        assert!((t_cdf(0.0, 5.0) - 0.5).abs() < 1e-15);
        assert!((t_quantile(0.025, 7.0) + 2.364_624).abs() < 2e-6);
        assert!(t_quantile(1.0, 3.0).is_nan());
    }

    #[test]
    fn ln_gamma_values() {
        assert!(close(ln_gamma(1.0), 0.0, 1e-14));
        assert!(close(ln_gamma(5.0), 24f64.ln(), 1e-14));
        assert!(close(ln_gamma(0.5), std::f64::consts::PI.sqrt().ln(), 1e-14));
    }

    #[test]
    fn power_law_fit_recovers_exponent_from_points_only() {
        // y = 1000 · x^−1.37 exactly: slope −1.37, R² = 1.
        let xs = [5.0, 10.0, 20.0, 30.0, 50.0];
        let ys: Vec<f64> = xs.iter().map(|x: &f64| 1000.0 * x.powf(-1.37)).collect();
        let (slope, r2, n) = log_log_fit(&xs, &ys);
        assert_eq!(n, 5);
        assert!((slope + 1.37).abs() < 1e-12);
        assert!((r2 - 1.0).abs() < 1e-12);
        // Two points are not enough; zero and negative readings are skipped.
        assert!(log_log_fit(&[5.0, 10.0], &[1.0, 0.5]).0.is_nan());
        assert_eq!(log_log_fit(&[5.0, 10.0, 20.0, 30.0], &[1.0, 0.0, -1.0, 0.2]).2, 2);
    }
}
