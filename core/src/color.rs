//! Colour arithmetic.
//!
//! Conventions:
//! - "Encoded" values are sRGB pixel values in 0..=1 (what the display is told).
//! - "Linear" values are relative linear light in 0..=1, using the sRGB
//!   transfer function from IEC 61966-2-1. This is a *nominal* model of the
//!   display. A real panel's transfer curve, primaries and white point differ
//!   and are only known after measurement (calibration, v0.3.0).
//! - Software intensity scales linear light, so 50 % intensity asks for half
//!   the nominal light output, not half the pixel value.

/// An encoded sRGB colour, each channel in 0..=1.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Rgb {
    pub r: f64,
    pub g: f64,
    pub b: f64,
}

impl Rgb {
    pub const BLACK: Rgb = Rgb {
        r: 0.0,
        g: 0.0,
        b: 0.0,
    };

    pub fn new(r: f64, g: f64, b: f64) -> Rgb {
        Rgb {
            r: clamp01(r),
            g: clamp01(g),
            b: clamp01(b),
        }
    }

    /// From 8-bit pixel values.
    pub fn from_u8(r: f64, g: f64, b: f64) -> Rgb {
        Rgb::new(r / 255.0, g / 255.0, b / 255.0)
    }

    /// Packs to 0xRRGGBB with rounding.
    pub fn pack(self) -> u32 {
        let c = |v: f64| (clamp01(v) * 255.0).round() as u32;
        (c(self.r) << 16) | (c(self.g) << 8) | c(self.b)
    }

    pub fn unpack(p: u32) -> Rgb {
        Rgb::from_u8(
            ((p >> 16) & 0xff) as f64,
            ((p >> 8) & 0xff) as f64,
            (p & 0xff) as f64,
        )
    }

    pub fn to_linear(self) -> [f64; 3] {
        [
            srgb_to_linear(self.r),
            srgb_to_linear(self.g),
            srgb_to_linear(self.b),
        ]
    }

    pub fn from_linear(l: [f64; 3]) -> Rgb {
        Rgb::new(
            linear_to_srgb(l[0]),
            linear_to_srgb(l[1]),
            linear_to_srgb(l[2]),
        )
    }
}

/// Clamps to 0..=1 and maps NaN to 0, so bad input can never become a bright screen.
pub fn clamp01(v: f64) -> f64 {
    if v.is_nan() {
        0.0
    } else {
        v.clamp(0.0, 1.0)
    }
}

/// sRGB decoding (IEC 61966-2-1).
pub fn srgb_to_linear(c: f64) -> f64 {
    let c = clamp01(c);
    if c <= 0.04045 {
        c / 12.92
    } else {
        ((c + 0.055) / 1.055).powf(2.4)
    }
}

/// sRGB encoding (IEC 61966-2-1).
pub fn linear_to_srgb(l: f64) -> f64 {
    let l = clamp01(l);
    if l <= 0.003_130_8 {
        12.92 * l
    } else {
        1.055 * l.powf(1.0 / 2.4) - 0.055
    }
}

/// Lowest and highest colour temperatures the Planckian approximation covers.
pub const CCT_MIN_K: f64 = 1667.0;
pub const CCT_MAX_K: f64 = 25000.0;

/// CIE 1931 xy chromaticity of a Planckian radiator, using the cubic
/// approximation of Kim et al. (2002), valid for 1667 K to 25000 K.
/// Input outside that range is clamped.
pub fn planckian_xy(kelvin: f64) -> (f64, f64) {
    let t = if kelvin.is_nan() {
        6500.0
    } else {
        kelvin.clamp(CCT_MIN_K, CCT_MAX_K)
    };
    let (t2, t3) = (t * t, t * t * t);
    let x = if t <= 4000.0 {
        -0.266_123_9e9 / t3 - 0.234_358_9e6 / t2 + 0.877_695_6e3 / t + 0.179_910
    } else {
        -3.025_846_9e9 / t3 + 2.107_037_9e6 / t2 + 0.222_634_7e3 / t + 0.240_390
    };
    let (x2, x3) = (x * x, x * x * x);
    let y = if t <= 2222.0 {
        -1.106_381_4 * x3 - 1.348_110_20 * x2 + 2.185_558_32 * x - 0.202_196_83
    } else if t <= 4000.0 {
        -0.954_947_6 * x3 - 1.374_185_93 * x2 + 2.091_370_15 * x - 0.167_488_67
    } else {
        3.081_758_0 * x3 - 5.873_386_70 * x2 + 3.751_129_97 * x - 0.370_014_83
    };
    (x, y)
}

/// Converts CIE XYZ to linear sRGB (D65 white).
pub fn xyz_to_linear_srgb(x: f64, y: f64, z: f64) -> [f64; 3] {
    [
        3.240_454_2 * x - 1.537_138_5 * y - 0.498_531_4 * z,
        -0.969_266_0 * x + 1.876_010_8 * y + 0.041_556_0 * z,
        0.055_643_4 * x - 0.204_025_9 * y + 1.057_225_2 * z,
    ]
}

/// The brightest encoded sRGB colour whose chromaticity approximates a
/// Planckian radiator at `kelvin`. Channels that fall outside the sRGB gamut
/// (negative) are clipped to zero, then the colour is scaled so the largest
/// channel is 1. This is an *apparent* colour temperature on a nominal sRGB
/// display; it says nothing about the spectrum the panel actually emits.
pub fn cct_to_rgb(kelvin: f64) -> Rgb {
    let (x, y) = planckian_xy(kelvin);
    let big_x = x / y;
    let big_z = (1.0 - x - y) / y;
    let mut lin = xyz_to_linear_srgb(big_x, 1.0, big_z);
    for c in lin.iter_mut() {
        if *c < 0.0 {
            *c = 0.0;
        }
    }
    let max = lin.iter().cloned().fold(0.0_f64, f64::max);
    if max <= 0.0 {
        return Rgb::BLACK;
    }
    Rgb::from_linear([lin[0] / max, lin[1] / max, lin[2] / max])
}

/// Applies software intensity (0..=1) in linear light.
pub fn apply_intensity(c: Rgb, intensity: f64) -> Rgb {
    let k = clamp01(intensity);
    let l = c.to_linear();
    Rgb::from_linear([l[0] * k, l[1] * k, l[2] * k])
}

/// Interpolates between two colours in linear light. `t` is clamped to 0..=1.
pub fn mix_linear(a: Rgb, b: Rgb, t: f64) -> Rgb {
    let t = clamp01(t);
    let (la, lb) = (a.to_linear(), b.to_linear());
    Rgb::from_linear([
        la[0] + (lb[0] - la[0]) * t,
        la[1] + (lb[1] - la[1]) * t,
        la[2] + (lb[2] - la[2]) * t,
    ])
}

/// Nominal relative luminance (Rec. 709 / sRGB coefficients) of an encoded
/// colour, 0..=1. Relative to the display's own white, never absolute.
pub fn relative_luminance(c: Rgb) -> f64 {
    let l = c.to_linear();
    0.212_6 * l[0] + 0.715_2 * l[1] + 0.072_2 * l[2]
}

#[cfg(test)]
mod tests {
    use super::*;

    fn close(a: f64, b: f64, tol: f64) -> bool {
        (a - b).abs() <= tol
    }

    #[test]
    fn srgb_round_trip() {
        for i in 0..=255 {
            let v = i as f64 / 255.0;
            assert!(close(linear_to_srgb(srgb_to_linear(v)), v, 1e-9));
        }
    }

    #[test]
    fn srgb_reference_points() {
        assert_eq!(srgb_to_linear(0.0), 0.0);
        assert!(close(srgb_to_linear(1.0), 1.0, 1e-12));
        // 50 % encoded is about 21.4 % linear (standard sRGB value).
        assert!(close(srgb_to_linear(0.5), 0.214_04, 1e-4));
    }

    #[test]
    fn nan_never_becomes_light() {
        assert_eq!(clamp01(f64::NAN), 0.0);
        assert_eq!(Rgb::new(f64::NAN, f64::NAN, f64::NAN).pack(), 0);
        assert_eq!(apply_intensity(Rgb::new(1.0, 1.0, 1.0), f64::NAN).pack(), 0);
    }

    #[test]
    fn planckian_known_points() {
        // Kim et al. approximation vs. tabulated Planckian locus chromaticity.
        let (x, y) = planckian_xy(2856.0); // CIE illuminant A temperature
        assert!(
            close(x, 0.4476, 0.002) && close(y, 0.4074, 0.002),
            "{x} {y}"
        );
        let (x, y) = planckian_xy(6500.0);
        assert!(
            close(x, 0.3135, 0.002) && close(y, 0.3237, 0.002),
            "{x} {y}"
        );
    }

    #[test]
    fn cct_white_is_near_white() {
        let c = cct_to_rgb(6500.0);
        assert!(c.r > 0.95 && c.g > 0.95 && c.b > 0.9, "{c:?}");
    }

    #[test]
    fn lower_cct_is_warmer() {
        let mut prev_b = 2.0;
        for k in [6500.0, 5000.0, 4000.0, 3000.0, 2700.0, 2000.0] {
            let c = cct_to_rgb(k);
            assert!(close(c.r, 1.0, 1e-9), "red should lead at {k}: {c:?}");
            assert!(c.b < prev_b, "blue should fall as CCT falls at {k}");
            prev_b = c.b;
        }
    }

    #[test]
    fn intensity_scales_linear_light() {
        let w = Rgb::new(1.0, 1.0, 1.0);
        let half = apply_intensity(w, 0.5);
        assert!(close(srgb_to_linear(half.r), 0.5, 1e-9));
        assert_eq!(apply_intensity(w, 0.0).pack(), 0);
        assert_eq!(apply_intensity(w, 1.0).pack(), 0xffffff);
        assert_eq!(apply_intensity(w, 7.0).pack(), 0xffffff); // clamped
    }

    #[test]
    fn mix_endpoints_and_midpoint() {
        let a = Rgb::new(1.0, 0.0, 0.0);
        let b = Rgb::new(0.0, 0.0, 1.0);
        assert_eq!(mix_linear(a, b, 0.0).pack(), a.pack());
        assert_eq!(mix_linear(a, b, 1.0).pack(), b.pack());
        let m = mix_linear(a, b, 0.5).to_linear();
        assert!(close(m[0], 0.5, 1e-9) && close(m[2], 0.5, 1e-9));
    }

    #[test]
    fn pack_unpack() {
        for p in [0u32, 0xffffff, 0x123456, 0xff8000] {
            assert_eq!(Rgb::unpack(p).pack(), p);
        }
    }
}
