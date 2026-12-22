//! Measurement targets for optical characterisation (v0.2.0).
//!
//! A measurement shows one steady, uniform colour so an external instrument
//! can read the display. The colour is a *pixel value request* only: it is
//! never a measured wavelength, and the hardware brightness and software
//! intensity that go with it are settings, never measured irradiance.

use crate::color::{apply_intensity, Rgb};

#[repr(u32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Target {
    Red = 1,
    Green = 2,
    Blue = 3,
    White = 4,
    Cyan = 5,
    Amber = 6,
    Custom = 7,
}

impl Target {
    pub const ALL: [Target; 7] = [
        Target::Red,
        Target::Green,
        Target::Blue,
        Target::White,
        Target::Cyan,
        Target::Amber,
        Target::Custom,
    ];

    pub fn from_u32(v: u32) -> Option<Target> {
        Target::ALL.iter().copied().find(|t| *t as u32 == v)
    }

    pub fn key(self) -> &'static str {
        match self {
            Target::Red => "red",
            Target::Green => "green",
            Target::Blue => "blue",
            Target::White => "white",
            Target::Cyan => "cyan",
            Target::Amber => "amber",
            Target::Custom => "custom",
        }
    }

    /// Full-scale pixel values for the fixed targets. Amber uses the same
    /// pixel recipe as the L.04 default (255, 110, 0).
    pub fn pixels(self) -> Option<[f64; 3]> {
        match self {
            Target::Red => Some([255.0, 0.0, 0.0]),
            Target::Green => Some([0.0, 255.0, 0.0]),
            Target::Blue => Some([0.0, 0.0, 255.0]),
            Target::White => Some([255.0, 255.0, 255.0]),
            Target::Cyan => Some([0.0, 255.0, 255.0]),
            Target::Amber => Some([255.0, 110.0, 0.0]),
            Target::Custom => None,
        }
    }
}

/// Clamps a custom pixel value to 0..=255 whole numbers; NaN becomes 0.
pub fn clamp_pixel(v: f64) -> f64 {
    if v.is_nan() {
        0.0
    } else {
        v.clamp(0.0, 255.0).round()
    }
}

/// Pixel values requested for a target (custom values are clamped).
pub fn pixels(t: Target, custom: [f64; 3]) -> [f64; 3] {
    t.pixels().unwrap_or([
        clamp_pixel(custom[0]),
        clamp_pixel(custom[1]),
        clamp_pixel(custom[2]),
    ])
}

/// Colour shown: the target's pixels with software intensity in linear light.
pub fn color(t: Target, custom: [f64; 3], intensity: f64) -> Rgb {
    let p = pixels(t, custom);
    apply_intensity(Rgb::from_u8(p[0], p[1], p[2]), intensity)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn primaries_are_pure() {
        assert_eq!(color(Target::Red, [0.0; 3], 1.0).pack(), 0xff0000);
        assert_eq!(color(Target::Green, [0.0; 3], 1.0).pack(), 0x00ff00);
        assert_eq!(color(Target::Blue, [0.0; 3], 1.0).pack(), 0x0000ff);
        assert_eq!(color(Target::White, [0.0; 3], 1.0).pack(), 0xffffff);
        assert_eq!(color(Target::Cyan, [0.0; 3], 1.0).pack(), 0x00ffff);
        assert_eq!(color(Target::Amber, [0.0; 3], 1.0).pack(), 0xff6e00);
    }

    #[test]
    fn custom_is_clamped_and_fixed_targets_ignore_custom() {
        assert_eq!(pixels(Target::Custom, [300.0, -4.0, f64::NAN]), [255.0, 0.0, 0.0]);
        assert_eq!(pixels(Target::Custom, [12.4, 12.6, 0.0]), [12.0, 13.0, 0.0]);
        assert_eq!(pixels(Target::Red, [9.0, 9.0, 9.0]), [255.0, 0.0, 0.0]);
    }

    #[test]
    fn intensity_is_linear_light_and_never_brightens() {
        let half = color(Target::White, [0.0; 3], 0.5).pack();
        // 50 % linear light is pixel 188 in sRGB, not 128.
        assert_eq!(half, 0xbcbcbc);
        assert_eq!(color(Target::White, [0.0; 3], 0.0).pack(), 0);
        assert_eq!(color(Target::White, [0.0; 3], 2.0).pack(), 0xffffff);
    }

    #[test]
    fn targets_round_trip() {
        for t in Target::ALL {
            assert_eq!(Target::from_u32(t as u32), Some(t));
        }
        assert_eq!(Target::from_u32(0), None);
        assert_eq!(Target::from_u32(8), None);
    }
}
