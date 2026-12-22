//! C ABI exported to WebAssembly (and, later, wrapped for JNI).
//!
//! Colours are returned packed as 0xRRGGBB. Unknown mode numbers return 0
//! (black), so a bad call can never light the screen.

use std::sync::Mutex;

use crate::color::{apply_intensity, cct_to_rgb, mix_linear, relative_luminance, Rgb};
use crate::dose;
use crate::modes::{self, Mode};
use crate::session::{self, Session};
use crate::sunrise::{Profile, Sunrise};

static SESSION: Mutex<Session> = Mutex::new(Session::new());

fn with_session<T>(f: impl FnOnce(&mut Session) -> T) -> T {
    let mut s = SESSION.lock().unwrap_or_else(|e| e.into_inner());
    f(&mut s)
}

#[no_mangle]
pub extern "C" fn vlp_version() -> u32 {
    crate::packed_version()
}

#[no_mangle]
pub extern "C" fn vlp_cct_to_rgb(kelvin: f64, intensity: f64) -> u32 {
    apply_intensity(cct_to_rgb(kelvin), intensity).pack()
}

#[no_mangle]
pub extern "C" fn vlp_rgb(r: f64, g: f64, b: f64, intensity: f64) -> u32 {
    apply_intensity(Rgb::from_u8(r, g, b), intensity).pack()
}

#[no_mangle]
pub extern "C" fn vlp_mode_color(mode: u32, p0: f64, p1: f64, p2: f64, intensity: f64) -> u32 {
    match Mode::from_u32(mode) {
        Some(m) => modes::color(m, [p0, p1, p2], intensity).pack(),
        None => 0,
    }
}

#[no_mangle]
pub extern "C" fn vlp_mode_default(mode: u32, idx: u32) -> f64 {
    match Mode::from_u32(mode) {
        Some(m) if idx < 3 => modes::defaults(m)[idx as usize],
        _ => f64::NAN,
    }
}

#[no_mangle]
pub extern "C" fn vlp_mode_min(mode: u32, idx: u32) -> f64 {
    Mode::from_u32(mode)
        .map(|m| modes::param_range(m, idx).0)
        .unwrap_or(f64::NAN)
}

#[no_mangle]
pub extern "C" fn vlp_mode_max(mode: u32, idx: u32) -> f64 {
    Mode::from_u32(mode)
        .map(|m| modes::param_range(m, idx).1)
        .unwrap_or(f64::NAN)
}

#[no_mangle]
pub extern "C" fn vlp_mode_clamp(mode: u32, idx: u32, v: f64) -> f64 {
    Mode::from_u32(mode)
        .map(|m| modes::clamp_param(m, idx, v))
        .unwrap_or(f64::NAN)
}

#[no_mangle]
pub extern "C" fn vlp_mode_experimental(mode: u32) -> u32 {
    Mode::from_u32(mode)
        .map(|m| m.is_experimental() as u32)
        .unwrap_or(0)
}

#[no_mangle]
pub extern "C" fn vlp_default_intensity() -> f64 {
    modes::DEFAULT_INTENSITY
}

#[no_mangle]
pub extern "C" fn vlp_sunrise_color(
    progress: f64,
    start_i: f64,
    end_i: f64,
    end_cct: f64,
    profile: u32,
) -> u32 {
    Sunrise {
        start_intensity: start_i,
        end_intensity: end_i,
        end_cct,
        profile: Profile::from_u32(profile),
    }
    .color(progress)
    .pack()
}

#[no_mangle]
pub extern "C" fn vlp_sunrise_intensity(
    progress: f64,
    start_i: f64,
    end_i: f64,
    profile: u32,
) -> f64 {
    Sunrise {
        start_intensity: start_i,
        end_intensity: end_i,
        end_cct: 5000.0,
        profile: Profile::from_u32(profile),
    }
    .intensity(progress)
}

#[no_mangle]
pub extern "C" fn vlp_sunrise_cct(progress: f64, end_cct: f64) -> f64 {
    Sunrise {
        start_intensity: 0.0,
        end_intensity: 0.0,
        end_cct,
        profile: Profile::Linear,
    }
    .cct(progress)
}

#[no_mangle]
pub extern "C" fn vlp_mix(a: u32, b: u32, t: f64) -> u32 {
    mix_linear(Rgb::unpack(a), Rgb::unpack(b), t).pack()
}

/// Scales a packed colour by a factor in linear light (fades, envelopes).
#[no_mangle]
pub extern "C" fn vlp_scale(c: u32, k: f64) -> u32 {
    apply_intensity(Rgb::unpack(c), k).pack()
}

#[no_mangle]
pub extern "C" fn vlp_relative_luminance(c: u32) -> f64 {
    relative_luminance(Rgb::unpack(c))
}

#[no_mangle]
pub extern "C" fn vlp_energy_density(irradiance_mw_cm2: f64, seconds: f64) -> f64 {
    dose::energy_density_j_per_cm2(irradiance_mw_cm2, seconds)
}

#[no_mangle]
pub extern "C" fn vlp_seconds_for_energy_density(irradiance_mw_cm2: f64, j_cm2: f64) -> f64 {
    dose::seconds_for_energy_density(irradiance_mw_cm2, j_cm2)
}

#[no_mangle]
pub extern "C" fn vlp_session_start(duration_ms: f64, now: f64) -> f64 {
    with_session(|s| s.start(duration_ms, now))
}

#[no_mangle]
pub extern "C" fn vlp_session_pause(now: f64) -> u32 {
    with_session(|s| s.pause(now) as u32)
}

#[no_mangle]
pub extern "C" fn vlp_session_resume(now: f64) -> u32 {
    with_session(|s| s.resume(now) as u32)
}

#[no_mangle]
pub extern "C" fn vlp_session_stop(now: f64) -> u32 {
    with_session(|s| s.stop(now) as u32)
}

#[no_mangle]
pub extern "C" fn vlp_session_state(now: f64) -> u32 {
    with_session(|s| s.tick(now) as u32)
}

#[no_mangle]
pub extern "C" fn vlp_session_elapsed(now: f64) -> f64 {
    with_session(|s| s.elapsed_ms(now))
}

#[no_mangle]
pub extern "C" fn vlp_session_remaining(now: f64) -> f64 {
    with_session(|s| s.remaining_ms(now))
}

#[no_mangle]
pub extern "C" fn vlp_session_progress(now: f64) -> f64 {
    with_session(|s| s.progress(now))
}

#[no_mangle]
pub extern "C" fn vlp_session_envelope(now: f64) -> f64 {
    with_session(|s| s.envelope(now))
}

#[no_mangle]
pub extern "C" fn vlp_session_duration() -> f64 {
    with_session(|s| s.duration_ms())
}

#[no_mangle]
pub extern "C" fn vlp_duration_min_ms() -> f64 {
    session::MIN_DURATION_MS
}

#[no_mangle]
pub extern "C" fn vlp_duration_max_ms() -> f64 {
    session::MAX_DURATION_MS
}

#[no_mangle]
pub extern "C" fn vlp_measure_color(target: u32, r: f64, g: f64, b: f64, intensity: f64) -> u32 {
    match crate::measure::Target::from_u32(target) {
        Some(t) => crate::measure::color(t, [r, g, b], intensity).pack(),
        None => 0,
    }
}

#[no_mangle]
pub extern "C" fn vlp_thermal_action(status: i32, headroom: f64) -> u32 {
    crate::safety::thermal_action(status, headroom) as u32
}

#[no_mangle]
pub extern "C" fn vlp_clamp_hw_brightness(v: f64) -> f64 {
    crate::safety::clamp_hw_brightness(v)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn unknown_mode_is_black() {
        assert_eq!(vlp_mode_color(0, 255.0, 255.0, 255.0, 1.0), 0);
        assert_eq!(vlp_mode_color(42, 255.0, 255.0, 255.0, 1.0), 0);
        assert!(vlp_mode_default(9, 0).is_nan());
    }

    #[test]
    fn version_packs() {
        assert_eq!(vlp_version(), 0x000200);
    }

    #[test]
    fn global_session_round_trip() {
        vlp_session_start(60_000.0, 0.0);
        assert_eq!(vlp_session_state(1.0), 1);
        assert_eq!(vlp_session_pause(10_000.0), 1);
        assert_eq!(vlp_session_state(20_000.0), 2);
        assert_eq!(vlp_session_resume(20_000.0), 1);
        assert_eq!(vlp_session_stop(25_000.0), 1);
        assert_eq!(vlp_session_state(25_000.0), 4);
        assert_eq!(vlp_session_elapsed(25_000.0), 15_000.0);
    }
}
