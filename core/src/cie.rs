//! CIE weighting tables used by [`crate::spectral`].
//!
//! The melanopic action spectrum s_mel(λ) of CIE S 026/E:2018 and the CIE
//! photopic luminous efficiency function V(λ) come from CIE's own published
//! data files in `data/reference/cie/`, copied unchanged into
//! `cie_tables.rs` by `scripts/build-cie-tables.mjs` after their SHA-256 is
//! checked. Data © International Commission on Illumination (CIE), licensed
//! CC BY-SA 4.0. Both tables cover 380 to 780 nm at 1 nm.
//!
//! Having the tables does not make melanopic quantities available by
//! itself: `calc` still requires a measured spectrum from a calibrated
//! spectrometer covering 380 to 780 nm (and an absolute one, or a calibrated
//! illuminance, for EDI).

use crate::cie_tables::{START_NM, STEP_NM, S_MEL, V_LAMBDA};
use crate::spectral::Weighting;

pub const AVAILABLE: bool = true;

/// CIE S 026 melanopic action spectrum, 1 nm grid, 380 to 780 nm.
pub fn s_mel() -> Option<Weighting<'static>> {
    Some(Weighting { start_nm: START_NM, step_nm: STEP_NM, values: &S_MEL })
}

/// CIE photopic V(λ), 1 nm grid, 380 to 780 nm.
pub fn v_lambda() -> Option<Weighting<'static>> {
    Some(Weighting { start_nm: START_NM, step_nm: STEP_NM, values: &V_LAMBDA })
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::spectral::{illuminance, melanopic_der, melanopic_edi, melanopic_irradiance, K_MEL_D65_W_PER_LM};

    fn d65() -> (Vec<f64>, Vec<f64>) {
        let text = include_str!("../../data/reference/cie/CIE_std_illum_D65.csv");
        let mut w = Vec::new();
        let mut v = Vec::new();
        for line in text.lines() {
            let mut it = line.trim().split(',');
            let nm: f64 = it.next().unwrap().parse().unwrap();
            let x: f64 = it.next().unwrap().parse().unwrap();
            if (380.0..=780.0).contains(&nm) {
                w.push(nm);
                v.push(x);
            }
        }
        (w, v)
    }

    #[test]
    fn tables_are_the_published_ones() {
        assert_eq!(S_MEL.len(), 401);
        assert_eq!(V_LAMBDA.len(), 401);
        // Peaks as published: melanopic 1.0 at 490 nm, V(λ) 1.0 at 555 nm.
        let peak = |t: &[f64]| START_NM + t.iter().enumerate().fold((0, 0.0), |a, (i, &x)| if x > a.1 { (i, x) } else { a }).0 as f64;
        assert_eq!(peak(&S_MEL), 490.0);
        assert_eq!(peak(&V_LAMBDA), 555.0);
        assert_eq!(S_MEL[110], 1.0);
        // CIE's sample row for 499 nm: melanopic 9.72451E-01.
        assert_eq!(S_MEL[119], 9.72451e-1);
    }

    #[test]
    fn d65_gives_the_cie_s026_constant_and_der_of_one() {
        // CIE S 026: K_mel,v^D65 = 1.3262 mW/lm, so D65 has melanopic DER 1.
        let (w, v) = d65();
        let s = s_mel().unwrap();
        let vl = v_lambda().unwrap();
        let k = melanopic_irradiance(&w, &v, &s) / (illuminance(&w, &v, &vl));
        assert!((k - K_MEL_D65_W_PER_LM).abs() / K_MEL_D65_W_PER_LM < 1e-4, "K_mel,v^D65 = {k}");
        let der = melanopic_der(&w, &v, &s, &vl);
        assert!((der - 1.0).abs() < 1e-4, "D65 DER {der}");
        // An absolute D65 scaled to 1000 lx has a melanopic EDI of 1000 lx.
        let ev = illuminance(&w, &v, &vl);
        let scaled: Vec<f64> = v.iter().map(|x| x * 1000.0 / ev).collect();
        let edi = melanopic_edi(&w, &scaled, &s);
        assert!((edi - 1000.0).abs() < 0.1, "EDI {edi}");
    }

    #[test]
    fn narrow_spectrum_outside_the_table_needs_coverage() {
        // An SPD that stops at 700 nm cannot be weighted (no extrapolation).
        let w: Vec<f64> = (400..=700).map(|x| x as f64).collect();
        let v = vec![1.0; w.len()];
        assert!(melanopic_irradiance(&w, &v, &s_mel().unwrap()).is_nan());
    }
}
