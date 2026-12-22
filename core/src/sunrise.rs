//! Sunrise simulation (L.03): darkness, through warm colours, to white.
//!
//! The colour follows the Planckian locus from [`SUNRISE_START_CCT`] to the
//! chosen final colour temperature, interpolated in mireds (1e6 / K), which
//! spaces the warm colours more evenly than interpolating kelvin. Intensity
//! follows one of three profiles from the start level to the final level.

use crate::color::{apply_intensity, cct_to_rgb, clamp01, Rgb};

/// Warmest colour of the sequence, a deep orange on an sRGB display.
pub const SUNRISE_START_CCT: f64 = 1700.0;

#[repr(u32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Profile {
    /// Intensity rises at a constant rate.
    Linear = 0,
    /// Slow start and slow finish (smoothstep).
    Smooth = 1,
    /// Very slow start, faster finish (quadratic), closer to how a real
    /// dawn brightens.
    Gentle = 2,
}

impl Profile {
    pub fn from_u32(v: u32) -> Profile {
        match v {
            1 => Profile::Smooth,
            2 => Profile::Gentle,
            _ => Profile::Linear,
        }
    }

    pub fn shape(self, p: f64) -> f64 {
        let p = clamp01(p);
        match self {
            Profile::Linear => p,
            Profile::Smooth => p * p * (3.0 - 2.0 * p),
            Profile::Gentle => p * p,
        }
    }
}

#[derive(Clone, Copy, Debug)]
pub struct Sunrise {
    pub start_intensity: f64,
    pub end_intensity: f64,
    pub end_cct: f64,
    pub profile: Profile,
}

impl Sunrise {
    /// Intensity at progress `p` (0..=1).
    pub fn intensity(&self, p: f64) -> f64 {
        let a = clamp01(self.start_intensity);
        let b = clamp01(self.end_intensity);
        a + (b - a) * self.profile.shape(p)
    }

    /// Colour temperature at progress `p`, mired-interpolated.
    pub fn cct(&self, p: f64) -> f64 {
        let end = if self.end_cct.is_nan() {
            5000.0
        } else {
            self.end_cct.max(SUNRISE_START_CCT)
        };
        let (m0, m1) = (1e6 / SUNRISE_START_CCT, 1e6 / end);
        let p = clamp01(p);
        1e6 / (m0 + (m1 - m0) * p)
    }

    /// Displayed colour at progress `p`.
    pub fn color(&self, p: f64) -> Rgb {
        apply_intensity(cct_to_rgb(self.cct(p)), self.intensity(p))
    }
}

#[cfg(test)]
mod tests {
    use super::*;
    use crate::color::relative_luminance;

    fn s(profile: Profile) -> Sunrise {
        Sunrise {
            start_intensity: 0.0,
            end_intensity: 0.6,
            end_cct: 5000.0,
            profile,
        }
    }

    #[test]
    fn starts_dark_and_ends_at_target() {
        for pr in [Profile::Linear, Profile::Smooth, Profile::Gentle] {
            let x = s(pr);
            assert_eq!(x.color(0.0).pack(), 0, "{pr:?}");
            assert!((x.intensity(1.0) - 0.6).abs() < 1e-12);
            assert!((x.cct(1.0) - 5000.0).abs() < 1e-6);
            assert!((x.cct(0.0) - SUNRISE_START_CCT).abs() < 1e-6);
        }
    }

    #[test]
    fn brightness_never_decreases() {
        for pr in [Profile::Linear, Profile::Smooth, Profile::Gentle] {
            let x = s(pr);
            let mut prev = -1.0;
            for i in 0..=1000 {
                let l = relative_luminance(x.color(i as f64 / 1000.0));
                assert!(l + 1e-9 >= prev, "{pr:?} step {i}");
                prev = l;
            }
        }
    }

    #[test]
    fn warm_early_white_late() {
        let x = Sunrise {
            start_intensity: 0.5,
            ..s(Profile::Linear)
        };
        let early = cct_to_rgb(x.cct(0.1));
        let late = cct_to_rgb(x.cct(1.0));
        assert!(early.b < 0.3 && late.b > 0.8, "{early:?} {late:?}");
    }

    #[test]
    fn smooth_steps_are_small() {
        // At 60 frames per second over even a 1 minute sunrise, no 8-bit
        // channel should jump by more than a couple of levels per frame.
        let x = Sunrise {
            start_intensity: 0.0,
            end_intensity: 1.0,
            end_cct: 6500.0,
            profile: Profile::Smooth,
        };
        let frames = 60 * 60;
        let mut prev = x.color(0.0);
        let mut worst = 0.0_f64;
        for i in 1..=frames {
            let c = x.color(i as f64 / frames as f64);
            worst = worst.max(
                ((c.r - prev.r).abs())
                    .max((c.g - prev.g).abs())
                    .max((c.b - prev.b).abs())
                    * 255.0,
            );
            prev = c;
        }
        assert!(worst <= 3.0, "largest per-frame jump {worst} levels");
    }

    #[test]
    fn profiles_have_expected_shape() {
        assert_eq!(Profile::Linear.shape(0.5), 0.5);
        assert_eq!(Profile::Smooth.shape(0.5), 0.5);
        assert_eq!(Profile::Gentle.shape(0.5), 0.25);
        assert_eq!(Profile::from_u32(99), Profile::Linear);
    }
}
