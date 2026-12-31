//! C ABI exported to WebAssembly and wrapped one to one for JNI (jni.rs).
//!
//! Colours are returned packed as 0xRRGGBB. Unknown mode numbers return 0
//! (black), so a bad call can never light the screen.

use std::sync::Mutex;

use crate::color::{apply_intensity, cct_to_rgb, mix_linear, relative_luminance, Rgb};
use crate::dose;
use crate::{as7341, calc, cie, compare, feasibility, spectral, stats};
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

// ---------- v0.3.0: data buffers ----------
//
// Array inputs (spectra, repeated readings, distance series) are staged in a
// few numbered buffers, one value per call, so the WebAssembly and JNI
// interfaces stay primitive-only and identical. Buffer use:
//   0: SPD wavelengths (nm)        1: SPD values
//   2: readings, or x of a series  3: y of a series

pub const BUFFERS: usize = 4;
pub const BUFFER_MAX: usize = 200_000;

static BUFS: Mutex<[Vec<f64>; BUFFERS]> = Mutex::new([Vec::new(), Vec::new(), Vec::new(), Vec::new()]);

fn with_bufs<T>(f: impl FnOnce(&mut [Vec<f64>; BUFFERS]) -> T) -> T {
    let mut b = BUFS.lock().unwrap_or_else(|e| e.into_inner());
    f(&mut b)
}

#[no_mangle]
pub extern "C" fn vlp_buf_clear(id: u32) -> u32 {
    with_bufs(|b| match b.get_mut(id as usize) {
        Some(v) => {
            v.clear();
            1
        }
        None => 0,
    })
}

/// Appends a value; returns the new length, or 0 if the buffer is unknown or full.
#[no_mangle]
pub extern "C" fn vlp_buf_push(id: u32, x: f64) -> u32 {
    with_bufs(|b| match b.get_mut(id as usize) {
        Some(v) if v.len() < BUFFER_MAX => {
            v.push(x);
            v.len() as u32
        }
        _ => 0,
    })
}

#[no_mangle]
pub extern "C" fn vlp_buf_len(id: u32) -> u32 {
    with_bufs(|b| b.get(id as usize).map(|v| v.len() as u32).unwrap_or(0))
}

fn spd<T>(f: impl FnOnce(&[f64], &[f64]) -> T) -> T {
    with_bufs(|b| f(&b[0], &b[1]))
}

// ---------- v0.3.0: spectral ----------

/// 0 if buffers 0 and 1 hold a usable SPD, else the spectral::SpdError code.
#[no_mangle]
pub extern "C" fn vlp_spd_validate() -> u32 {
    spd(|w, v| spectral::validate(w, v).err().map(|e| e.code()).unwrap_or(0))
}

#[no_mangle]
pub extern "C" fn vlp_spd_max_step() -> f64 {
    spd(|w, _| spectral::max_step(w))
}

#[no_mangle]
pub extern "C" fn vlp_spd_covers_cie() -> u32 {
    spd(|w, v| (spectral::validate(w, v).is_ok() && spectral::covers_cie_range(w)) as u32)
}

#[no_mangle]
pub extern "C" fn vlp_spd_interp(x: f64) -> f64 {
    spd(|w, v| spectral::interp(w, v, x))
}

#[no_mangle]
pub extern "C" fn vlp_spd_band(lo: f64, hi: f64) -> f64 {
    spd(|w, v| spectral::band_integral(w, v, lo, hi))
}

#[no_mangle]
pub extern "C" fn vlp_spd_fraction(lo: f64, hi: f64, tlo: f64, thi: f64) -> f64 {
    spd(|w, v| spectral::band_fraction(w, v, lo, hi, tlo, thi))
}

#[no_mangle]
pub extern "C" fn vlp_spd_blue() -> f64 {
    spd(|w, v| spectral::blue_integral(w, v))
}

#[no_mangle]
pub extern "C" fn vlp_cie_tables() -> u32 {
    (cie::AVAILABLE && cie::s_mel().is_some() && cie::v_lambda().is_some()) as u32
}

#[no_mangle]
pub extern "C" fn vlp_spd_melanopic_irradiance() -> f64 {
    match cie::s_mel() {
        Some(s) => spd(|w, v| spectral::melanopic_irradiance(w, v, &s)),
        None => f64::NAN,
    }
}

#[no_mangle]
pub extern "C" fn vlp_spd_illuminance() -> f64 {
    match cie::v_lambda() {
        Some(vl) => spd(|w, v| spectral::illuminance(w, v, &vl)),
        None => f64::NAN,
    }
}

#[no_mangle]
pub extern "C" fn vlp_spd_mel_der() -> f64 {
    match (cie::s_mel(), cie::v_lambda()) {
        (Some(s), Some(vl)) => spd(|w, v| spectral::melanopic_der(w, v, &s, &vl)),
        _ => f64::NAN,
    }
}

#[no_mangle]
pub extern "C" fn vlp_spd_mel_edi() -> f64 {
    match cie::s_mel() {
        Some(s) => spd(|w, v| spectral::melanopic_edi(w, v, &s)),
        None => f64::NAN,
    }
}

#[no_mangle]
pub extern "C" fn vlp_mel_edi_from_der(der: f64, lux: f64) -> f64 {
    spectral::melanopic_edi_from_der(der, lux)
}

/// v0.5.0: estimated melanopic DER of a colour on a display (model, not a
/// measurement; see `estimate`). which: 0 nominal, 1 low, 2 high.
#[no_mangle]
pub extern "C" fn vlp_est_display_der(r: f64, g: f64, b: f64, which: u32) -> f64 {
    crate::estimate::display_der(r, g, b, which)
}

#[no_mangle]
pub extern "C" fn vlp_w_m2_to_mw_cm2(x: f64) -> f64 {
    if x.is_finite() { x * spectral::W_M2_TO_MW_CM2 } else { f64::NAN }
}

// ---------- v0.3.0: statistics ----------

/// Summary of buffer 2. which: 0 n, 1 mean, 2 sd, 3 cv %, 4 sem, 5 min,
/// 6 max, 7 half-width of the 95 % confidence interval.
#[no_mangle]
pub extern "C" fn vlp_stats(which: u32) -> f64 {
    let s = with_bufs(|b| stats::summarize(&b[2]));
    match which {
        0 => s.n as f64,
        1 => s.mean,
        2 => s.sd,
        3 => s.cv_percent,
        4 => s.sem,
        5 => s.min,
        6 => s.max,
        7 => s.ci95_half,
        _ => f64::NAN,
    }
}

#[no_mangle]
pub extern "C" fn vlp_t_quantile(p: f64, nu: f64) -> f64 {
    stats::t_quantile(p, nu)
}

/// Power-law fit of buffer 3 (y) against buffer 2 (x). which: 0 slope, 1 R², 2 points used.
#[no_mangle]
pub extern "C" fn vlp_loglog_fit(which: u32) -> f64 {
    let (slope, r2, n) = with_bufs(|b| stats::log_log_fit(&b[2], &b[3]));
    match which {
        0 => slope,
        1 => r2,
        2 => n as f64,
        _ => f64::NAN,
    }
}

/// which: 0 a−b, 1 its uncertainty, 2 a/b, 3 its uncertainty, 4 % difference.
#[no_mangle]
pub extern "C" fn vlp_compare(which: u32, a: f64, ua: f64, b: f64, ub: f64) -> f64 {
    let c = compare::compare(a, ua, b, ub);
    match which {
        0 => c.difference,
        1 => c.u_difference,
        2 => c.ratio,
        3 => c.u_ratio,
        4 => c.percent_difference,
        _ => f64::NAN,
    }
}

#[no_mangle]
pub extern "C" fn vlp_calc_status(calc: u32, flags: u32) -> u32 {
    calc::status(calc, flags) as u32
}

// ---------- v0.3.0: AS7341 ----------

#[no_mangle]
pub extern "C" fn vlp_as_gain(again: u32) -> f64 {
    as7341::gain_factor(again)
}

#[no_mangle]
pub extern "C" fn vlp_as_integration_ms(atime: u32, astep: u32) -> f64 {
    as7341::integration_ms(atime, astep)
}

#[no_mangle]
pub extern "C" fn vlp_as_full_scale(atime: u32, astep: u32) -> f64 {
    as7341::full_scale(atime, astep)
}

#[no_mangle]
pub extern "C" fn vlp_as_saturated(raw: f64, atime: u32, astep: u32) -> u32 {
    as7341::is_saturated(raw, atime, astep) as u32
}

#[no_mangle]
pub extern "C" fn vlp_as_dark_corrected(raw: f64, dark: f64) -> f64 {
    as7341::dark_corrected(raw, dark)
}

#[no_mangle]
pub extern "C" fn vlp_as_basic_counts(corrected: f64, again: u32, atime: u32, astep: u32) -> f64 {
    as7341::basic_counts(corrected, again, atime, astep)
}

// ---------- v0.6.0: Lux Meter ----------
// One meter at a time. The state calls return 1 so every export returns a number.

static LUX: Mutex<crate::lux::LuxStats> = Mutex::new(crate::lux::LuxStats::new());

fn with_lux<T>(f: impl FnOnce(&mut crate::lux::LuxStats) -> T) -> T {
    let mut s = LUX.lock().unwrap_or_else(|e| e.into_inner());
    f(&mut s)
}

#[no_mangle]
pub extern "C" fn vlp_lux_start() -> u32 {
    with_lux(|s| s.start());
    1
}

#[no_mangle]
pub extern "C" fn vlp_lux_reading(t: f64, v: f64) -> u32 {
    with_lux(|s| s.reading(t, v));
    1
}

#[no_mangle]
pub extern "C" fn vlp_lux_stop(t: f64) -> u32 {
    with_lux(|s| s.stop(t));
    1
}

#[no_mangle]
pub extern "C" fn vlp_lux_reset(t: f64) -> u32 {
    with_lux(|s| s.reset(t));
    1
}

#[no_mangle]
pub extern "C" fn vlp_lux_clear() -> u32 {
    with_lux(|s| *s = crate::lux::LuxStats::new());
    1
}

/// which: 0 running, 1 has a value, 2 latest lux, 3 min, 4 max, 5 readings,
/// 6 covered seconds, 7 time-weighted average, 8 lux-hours; at time t (s).
#[no_mangle]
pub extern "C" fn vlp_lux_get(which: u32, t: f64) -> f64 {
    with_lux(|s| match which {
        0 => s.running() as u32 as f64,
        1 => s.has_value() as u32 as f64,
        2 => s.last(),
        3 => s.min(),
        4 => s.max(),
        5 => s.count() as f64,
        6 => s.covered_seconds(t),
        7 => s.average(t),
        8 => s.lux_hours(t),
        _ => f64::NAN,
    })
}

#[no_mangle]
pub extern "C" fn vlp_lux_factor_valid(f: f64) -> u32 {
    crate::lux::factor_valid(f) as u32
}

#[no_mangle]
pub extern "C" fn vlp_lux_apply_factor(lux: f64, f: f64) -> f64 {
    crate::lux::apply_factor(lux, f)
}

#[no_mangle]
pub extern "C" fn vlp_lux_interval_ms(idx: u32) -> f64 {
    crate::lux::INTERVALS_MS.get(idx as usize).copied().unwrap_or(f64::NAN)
}

#[no_mangle]
pub extern "C" fn vlp_lux_camera(y: f64, exposure_s: f64, iso: f64, c: f64) -> f64 {
    crate::lux::camera_lux(y, exposure_s, iso, c)
}

#[no_mangle]
pub extern "C" fn vlp_lux_camera_default() -> f64 {
    crate::lux::DEFAULT_CAMERA_CONSTANT
}

#[no_mangle]
pub extern "C" fn vlp_lux_calibrate(c: f64, estimate: f64, reference: f64) -> f64 {
    crate::lux::calibrate_constant(c, estimate, reference)
}

/// Camera frames (web app): the page writes an RGBA frame of up to 160 × 120
/// pixels at vlp_lux_frame_ptr(), then reads its luminance.
pub const FRAME_MAX: usize = 4 * 160 * 120;
static FRAME: Mutex<[u8; FRAME_MAX]> = Mutex::new([0; FRAME_MAX]);

#[no_mangle]
pub extern "C" fn vlp_lux_frame_ptr() -> *mut u8 {
    FRAME.lock().unwrap_or_else(|e| e.into_inner()).as_mut_ptr()
}

#[no_mangle]
pub extern "C" fn vlp_lux_frame_max() -> u32 {
    FRAME_MAX as u32
}

/// which: 0 mean linear luminance (0..1), 1 share of clipped pixels; len in bytes.
#[no_mangle]
pub extern "C" fn vlp_lux_frame(len: u32, which: u32) -> f64 {
    let f = FRAME.lock().unwrap_or_else(|e| e.into_inner());
    let n = (len as usize).min(FRAME_MAX) / 4 * 4;
    let (y, clip) = crate::lux::frame_luminance(&f[..n]);
    match which {
        0 => y,
        1 => clip,
        _ => f64::NAN,
    }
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
        assert_eq!(vlp_version(), 0x000600);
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

    #[test]
    fn buffers_and_spectral_through_the_abi() {
        // Buffers 0 and 1 only: tests run in parallel and the stats test uses 2.
        assert_eq!(vlp_buf_clear(0), 1);
        assert_eq!(vlp_buf_clear(1), 1);
        assert_eq!(vlp_buf_clear(4), 0);
        assert_eq!(vlp_buf_push(9, 1.0), 0);
        for i in 0..=80 {
            vlp_buf_push(0, 380.0 + 5.0 * i as f64);
            vlp_buf_push(1, 1.0);
        }
        assert_eq!(vlp_buf_len(0), 81);
        assert_eq!(vlp_spd_validate(), 0);
        assert_eq!(vlp_spd_covers_cie(), 1);
        assert!((vlp_spd_blue() - 55.0).abs() < 1e-12);
        assert!((vlp_w_m2_to_mw_cm2(vlp_spd_blue()) - 5.5).abs() < 1e-12);
        assert_eq!(vlp_cie_tables(), 1);
        // Flat 1 W m-2 nm-1: E_mel = sum of s_mel over 380-780 nm; DER is relative, so finite.
        let edi = vlp_spd_mel_edi();
        assert!(edi.is_finite() && edi > 0.0, "mEDI {edi}");
        assert!(vlp_spd_mel_der().is_finite());
        vlp_buf_push(1, 2.0);
        assert_eq!(vlp_spd_validate(), 1);
        assert!(vlp_spd_blue().is_nan());
    }

    #[test]
    fn stats_through_the_abi() {
        vlp_buf_clear(2);
        for x in [2.0, 4.0, 4.0, 4.0, 5.0, 5.0, 7.0, 9.0] {
            vlp_buf_push(2, x);
        }
        assert_eq!(vlp_stats(0), 8.0);
        assert_eq!(vlp_stats(1), 5.0);
        assert!((vlp_stats(2) - (32.0f64 / 7.0).sqrt()).abs() < 1e-15);
        assert!(vlp_stats(8).is_nan());
        assert_eq!(vlp_calc_status(7, 0), 11);
        assert!((vlp_compare(2, 120.0, 3.0, 100.0, 4.0) - 1.2).abs() < 1e-12);
    }
}

// ---------- v0.4.0: protocol feasibility on a device ----------
//
// Codes are those of `feasibility`: kinds 1 to 10, requirement status 0
// unavailable, 1 reported, 2 derived; device status 0 unavailable,
// 1 validated, 2 measured but not validated, 3 manufacturer or estimate.
// Values passed with an unavailable status are ignored.

/// Wavelength range [lo, hi] nm against the device's peak wavelengths in buffer 2.
#[no_mangle]
pub extern "C" fn vlp_feas_wavelength(req: u32, lo: f64, hi: f64, dev: u32) -> u32 {
    with_bufs(|b| feasibility::wavelength(feasibility::Req::from_u32(req), lo, hi, feasibility::Dev::from_u32(dev), &b[2]) as u32)
}

/// Any other single parameter (see `feasibility::parameter`). Unknown kinds
/// give 6 (protocol incomplete), never a conclusion.
#[no_mangle]
pub extern "C" fn vlp_feas_param(kind: u32, req: u32, lo: f64, hi: f64, dev: u32, dev_lo: f64, dev_hi: f64) -> u32 {
    match feasibility::Kind::from_u32(kind) {
        Some(k) => feasibility::parameter(k, feasibility::Req::from_u32(req), lo, hi, feasibility::Dev::from_u32(dev), dev_lo, dev_hi) as u32,
        None => feasibility::Outcome::ProtocolIncomplete as u32,
    }
}

/// Energy density from the irradiance and duration outcomes.
#[no_mangle]
pub extern "C" fn vlp_feas_energy(req: u32, irradiance: u32, duration: u32) -> u32 {
    use feasibility::Outcome;
    let o = |v: u32| Outcome::from_u32(v).unwrap_or(Outcome::ProtocolIncomplete);
    feasibility::energy_density(feasibility::Req::from_u32(req), o(irradiance), o(duration)) as u32
}

/// Overall classification: kinds in buffer 2, outcomes in buffer 3.
/// 1 achievable, 2 partial, 3 not achievable, 4 insufficient data.
#[no_mangle]
pub extern "C" fn vlp_feas_overall() -> u32 {
    with_bufs(|b| feasibility::overall_codes(&b[2], &b[3]) as u32)
}

/// 1 if any part of [lo, hi] nm is where consumer displays emit.
#[no_mangle]
pub extern "C" fn vlp_feas_emitted(lo: f64, hi: f64) -> u32 {
    feasibility::emitted(lo, hi) as u32
}

/// 1 for a core parameter, 2 for a secondary one, 0 for an unknown kind.
#[no_mangle]
pub extern "C" fn vlp_feas_role(kind: u32) -> u32 {
    match feasibility::Kind::from_u32(kind) {
        Some(k) if k.is_core() => 1,
        Some(_) => 2,
        None => 0,
    }
}
