//! JNI entry points for the Android app.
//!
//! Each function wraps the C ABI in [`crate::ffi`] one to one, so Android and
//! the web call exactly the same code. They take and return only primitive
//! JNI types (`jint` = i32, `jdouble` = f64), which needs no `JNIEnv` calls
//! and therefore no `jni` crate. The Kotlin side is
//! `io.github.jalam1001.vlp.core.VlpCore`, whose methods are `@JvmStatic
//! external`, so the second argument is the class.
//!
//! Compiled for Android targets, and on a desktop host with the `jni-host`
//! feature so the wrappers are unit-tested there too.

use std::ffi::c_void;

use crate::ffi;

type Env = *mut c_void;
type Cls = *mut c_void;

macro_rules! jni_fn {
    ($name:ident ( $($arg:ident : $ty:ty),* ) -> $ret:ty => $body:expr) => {
        #[no_mangle]
        #[allow(non_snake_case)]
        pub extern "system" fn $name(_env: Env, _cls: Cls, $($arg: $ty),*) -> $ret {
            $body
        }
    };
}

jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_version() -> i32 => ffi::vlp_version() as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_cctToRgb(k: f64, i: f64) -> i32 => ffi::vlp_cct_to_rgb(k, i) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_rgb(r: f64, g: f64, b: f64, i: f64) -> i32 => ffi::vlp_rgb(r, g, b, i) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_modeColor(m: i32, p0: f64, p1: f64, p2: f64, i: f64) -> i32 => ffi::vlp_mode_color(m as u32, p0, p1, p2, i) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_modeDefault(m: i32, idx: i32) -> f64 => ffi::vlp_mode_default(m as u32, idx as u32));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_modeMin(m: i32, idx: i32) -> f64 => ffi::vlp_mode_min(m as u32, idx as u32));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_modeMax(m: i32, idx: i32) -> f64 => ffi::vlp_mode_max(m as u32, idx as u32));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_modeClamp(m: i32, idx: i32, v: f64) -> f64 => ffi::vlp_mode_clamp(m as u32, idx as u32, v));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_modeExperimental(m: i32) -> i32 => ffi::vlp_mode_experimental(m as u32) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_defaultIntensity() -> f64 => ffi::vlp_default_intensity());
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_sunriseColor(p: f64, s: f64, e: f64, cct: f64, prof: i32) -> i32 => ffi::vlp_sunrise_color(p, s, e, cct, prof as u32) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_sunriseIntensity(p: f64, s: f64, e: f64, prof: i32) -> f64 => ffi::vlp_sunrise_intensity(p, s, e, prof as u32));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_sunriseCct(p: f64, cct: f64) -> f64 => ffi::vlp_sunrise_cct(p, cct));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_mix(a: i32, b: i32, t: f64) -> i32 => ffi::vlp_mix(a as u32, b as u32, t) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_scale(c: i32, k: f64) -> i32 => ffi::vlp_scale(c as u32, k) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_relativeLuminance(c: i32) -> f64 => ffi::vlp_relative_luminance(c as u32));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_energyDensity(irr: f64, s: f64) -> f64 => ffi::vlp_energy_density(irr, s));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_sessionStart(d: f64, now: f64) -> f64 => ffi::vlp_session_start(d, now));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_sessionPause(now: f64) -> i32 => ffi::vlp_session_pause(now) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_sessionResume(now: f64) -> i32 => ffi::vlp_session_resume(now) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_sessionStop(now: f64) -> i32 => ffi::vlp_session_stop(now) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_sessionState(now: f64) -> i32 => ffi::vlp_session_state(now) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_sessionElapsed(now: f64) -> f64 => ffi::vlp_session_elapsed(now));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_sessionRemaining(now: f64) -> f64 => ffi::vlp_session_remaining(now));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_sessionProgress(now: f64) -> f64 => ffi::vlp_session_progress(now));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_sessionEnvelope(now: f64) -> f64 => ffi::vlp_session_envelope(now));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_durationMinMs() -> f64 => ffi::vlp_duration_min_ms());
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_durationMaxMs() -> f64 => ffi::vlp_duration_max_ms());
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_measureColor(t: i32, r: f64, g: f64, b: f64, i: f64) -> i32 => ffi::vlp_measure_color(t as u32, r, g, b, i) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_thermalAction(status: i32, headroom: f64) -> i32 => ffi::vlp_thermal_action(status, headroom) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_clampHwBrightness(v: f64) -> f64 => ffi::vlp_clamp_hw_brightness(v));

jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_secondsForEnergyDensity(irr: f64, d: f64) -> f64 => ffi::vlp_seconds_for_energy_density(irr, d));
// v0.3.0: buffers, spectral, statistics, comparison, calculation rules, AS7341.
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_bufClear(id: i32) -> i32 => ffi::vlp_buf_clear(id as u32) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_bufPush(id: i32, x: f64) -> i32 => ffi::vlp_buf_push(id as u32, x) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_bufLen(id: i32) -> i32 => ffi::vlp_buf_len(id as u32) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_spdValidate() -> i32 => ffi::vlp_spd_validate() as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_spdMaxStep() -> f64 => ffi::vlp_spd_max_step());
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_spdCoversCie() -> i32 => ffi::vlp_spd_covers_cie() as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_spdInterp(x: f64) -> f64 => ffi::vlp_spd_interp(x));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_spdBand(lo: f64, hi: f64) -> f64 => ffi::vlp_spd_band(lo, hi));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_spdFraction(lo: f64, hi: f64, tlo: f64, thi: f64) -> f64 => ffi::vlp_spd_fraction(lo, hi, tlo, thi));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_spdBlue() -> f64 => ffi::vlp_spd_blue());
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_cieTables() -> i32 => ffi::vlp_cie_tables() as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_spdMelanopicIrradiance() -> f64 => ffi::vlp_spd_melanopic_irradiance());
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_spdIlluminance() -> f64 => ffi::vlp_spd_illuminance());
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_spdMelDer() -> f64 => ffi::vlp_spd_mel_der());
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_spdMelEdi() -> f64 => ffi::vlp_spd_mel_edi());
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_melEdiFromDer(der: f64, lux: f64) -> f64 => ffi::vlp_mel_edi_from_der(der, lux));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_estDisplayDer(r: f64, g: f64, b: f64, which: i32) -> f64 => ffi::vlp_est_display_der(r, g, b, which as u32));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_wM2ToMwCm2(x: f64) -> f64 => ffi::vlp_w_m2_to_mw_cm2(x));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_stats(which: i32) -> f64 => ffi::vlp_stats(which as u32));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_tQuantile(p: f64, nu: f64) -> f64 => ffi::vlp_t_quantile(p, nu));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_logLogFit(which: i32) -> f64 => ffi::vlp_loglog_fit(which as u32));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_compare(which: i32, a: f64, ua: f64, b: f64, ub: f64) -> f64 => ffi::vlp_compare(which as u32, a, ua, b, ub));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_calcStatus(calc: i32, flags: i32) -> i32 => ffi::vlp_calc_status(calc as u32, flags as u32) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_asGain(again: i32) -> f64 => ffi::vlp_as_gain(again as u32));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_asIntegrationMs(atime: i32, astep: i32) -> f64 => ffi::vlp_as_integration_ms(atime as u32, astep as u32));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_asFullScale(atime: i32, astep: i32) -> f64 => ffi::vlp_as_full_scale(atime as u32, astep as u32));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_asSaturated(raw: f64, atime: i32, astep: i32) -> i32 => ffi::vlp_as_saturated(raw, atime as u32, astep as u32) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_asDarkCorrected(raw: f64, dark: f64) -> f64 => ffi::vlp_as_dark_corrected(raw, dark));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_asBasicCounts(c: f64, again: i32, atime: i32, astep: i32) -> f64 => ffi::vlp_as_basic_counts(c, again as u32, atime as u32, astep as u32));


// v0.4.0: protocol feasibility.
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_feasWavelength(req: i32, lo: f64, hi: f64, dev: i32) -> i32 => ffi::vlp_feas_wavelength(req as u32, lo, hi, dev as u32) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_feasParam(kind: i32, req: i32, lo: f64, hi: f64, dev: i32, dlo: f64, dhi: f64) -> i32 => ffi::vlp_feas_param(kind as u32, req as u32, lo, hi, dev as u32, dlo, dhi) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_feasEnergy(req: i32, irr: i32, dur: i32) -> i32 => ffi::vlp_feas_energy(req as u32, irr as u32, dur as u32) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_feasOverall() -> i32 => ffi::vlp_feas_overall() as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_feasEmitted(lo: f64, hi: f64) -> i32 => ffi::vlp_feas_emitted(lo, hi) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_feasRole(kind: i32) -> i32 => ffi::vlp_feas_role(kind as u32) as i32);

// v0.6.0: Lux Meter.
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_luxStart() -> i32 => ffi::vlp_lux_start() as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_luxReading(t: f64, v: f64) -> i32 => ffi::vlp_lux_reading(t, v) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_luxStop(t: f64) -> i32 => ffi::vlp_lux_stop(t) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_luxReset(t: f64) -> i32 => ffi::vlp_lux_reset(t) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_luxClear() -> i32 => ffi::vlp_lux_clear() as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_luxGet(which: i32, t: f64) -> f64 => ffi::vlp_lux_get(which as u32, t));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_luxFactorValid(f: f64) -> i32 => ffi::vlp_lux_factor_valid(f) as i32);
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_luxApplyFactor(lux: f64, f: f64) -> f64 => ffi::vlp_lux_apply_factor(lux, f));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_luxIntervalMs(i: i32) -> f64 => ffi::vlp_lux_interval_ms(i as u32));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_luxCamera(y: f64, e: f64, iso: f64, c: f64) -> f64 => ffi::vlp_lux_camera(y, e, iso, c));
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_luxCameraDefault() -> f64 => ffi::vlp_lux_camera_default());
jni_fn!(Java_io_github_jalam1001_vlp_core_VlpCore_luxCalibrate(c: f64, est: f64, r: f64) -> f64 => ffi::vlp_lux_calibrate(c, est, r));

#[cfg(test)]
mod tests {
    use super::*;
    use std::ptr::null_mut;

    const E: Env = null_mut();
    const C: Cls = null_mut();

    #[test]
    fn wrappers_match_the_c_abi() {
        assert_eq!(Java_io_github_jalam1001_vlp_core_VlpCore_version(E, C), 0x000600);
        assert_eq!(
            Java_io_github_jalam1001_vlp_core_VlpCore_modeColor(E, C, 6, 255.0, 0.0, 0.0, 1.0),
            0xff0000
        );
        assert_eq!(Java_io_github_jalam1001_vlp_core_VlpCore_modeColor(E, C, -1, 255.0, 255.0, 255.0, 1.0), 0);
        assert_eq!(
            Java_io_github_jalam1001_vlp_core_VlpCore_measureColor(E, C, 5, 0.0, 0.0, 0.0, 1.0),
            0x00ffff
        );
        assert_eq!(Java_io_github_jalam1001_vlp_core_VlpCore_thermalAction(E, C, 3, f64::NAN), 2);
        assert_eq!(
            Java_io_github_jalam1001_vlp_core_VlpCore_cctToRgb(E, C, 5000.0, 1.0),
            ffi::vlp_cct_to_rgb(5000.0, 1.0) as i32
        );
        assert_eq!(Java_io_github_jalam1001_vlp_core_VlpCore_calcStatus(E, C, 5, 0), 4);
        assert_eq!(Java_io_github_jalam1001_vlp_core_VlpCore_bufPush(E, C, -1, 1.0), 0);
        assert_eq!(Java_io_github_jalam1001_vlp_core_VlpCore_asGain(E, C, 4), 8.0);
        assert_eq!(Java_io_github_jalam1001_vlp_core_VlpCore_cieTables(E, C), 1);
        assert_eq!(Java_io_github_jalam1001_vlp_core_VlpCore_feasParam(E, C, 4, 1, 5.0, 5.0, 1, 0.0, 6.0), 0);
        assert_eq!(Java_io_github_jalam1001_vlp_core_VlpCore_feasEmitted(E, C, 300.0, 310.0), 0);
        assert_eq!(Java_io_github_jalam1001_vlp_core_VlpCore_feasRole(E, C, 9), 2);
        assert_eq!(Java_io_github_jalam1001_vlp_core_VlpCore_luxFactorValid(E, C, 0.0), 0);
        assert_eq!(Java_io_github_jalam1001_vlp_core_VlpCore_luxCamera(E, C, 1.0, 0.01, 100.0, 4500.0), 4500.0);
        assert_eq!(Java_io_github_jalam1001_vlp_core_VlpCore_luxIntervalMs(E, C, 0), 250.0);
    }
}
