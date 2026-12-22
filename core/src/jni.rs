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

#[cfg(test)]
mod tests {
    use super::*;
    use std::ptr::null_mut;

    const E: Env = null_mut();
    const C: Cls = null_mut();

    #[test]
    fn wrappers_match_the_c_abi() {
        assert_eq!(Java_io_github_jalam1001_vlp_core_VlpCore_version(E, C), 0x000200);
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
    }
}
