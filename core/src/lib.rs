//! Virtual Light Panel shared core.
//!
//! Everything that is a calculation lives here so that the web app (via
//! WebAssembly) and the Android app (via JNI) produce the same
//! numbers. The modules are:
//!
//! - [`color`]: sRGB transfer functions, Planckian-locus colour temperature,
//!   linear-light intensity scaling and colour transitions.
//! - [`modes`]: the six lighting modes (L.01 to L.06), their defaults and the
//!   channel limits each mode enforces.
//! - [`sunrise`]: the sunrise sequence generator.
//! - [`session`]: the exposure timer state machine.
//! - [`dose`]: optical exposure arithmetic (energy density).
//! - [`calibration`]: the calibration data model with value provenance.
//! - [`evidence`]: shared codes for evidence classes and spectral bands used
//!   by the knowledge and protocol data in `data/` (no scientific content).
//! - [`measure`]: measurement targets for optical characterisation.
//! - [`safety`]: thermal and brightness rules shared by every platform.
//! - [`spectral`]: band integration, spectral fractions, 440 to 495 nm blue
//!   irradiance and CIE S 026 melanopic quantities from a measured SPD.
//! - [`cie`]: the CIE S 026 melanopic and V(λ) weighting tables (CIE data,
//!   CC BY-SA 4.0), generated from `data/reference/cie/`.
//! - [`stats`]: repeatability statistics and Student's t.
//! - [`compare`]: device comparison with uncertainty propagation.
//! - [`as7341`]: AS7341 raw-count handling (relative units only).
//! - [`calc`]: which calculations the available inputs allow.
//! - [`feasibility`]: whether a device can reproduce a protocol's optical
//!   parameters (v0.4.0).
//! - [`lux`]: the Lux Meter's statistics and camera estimate (v0.6.0).
//! - [`ffi`]: the C ABI exported to WebAssembly.
//! - [`jni`]: the same functions for Android through JNI (Android builds only).

pub mod as7341;
pub mod calc;
pub mod calibration;
pub mod cie;
mod cie_tables;
pub mod color;
pub mod compare;
pub mod dose;
pub mod estimate;
pub mod evidence;
pub mod feasibility;
pub mod ffi;
#[cfg(any(target_os = "android", feature = "jni-host"))]
pub mod jni;
pub mod lux;
pub mod measure;
pub mod modes;
pub mod safety;
pub mod session;
pub mod spectral;
pub mod stats;
pub mod sunrise;

/// Semantic version of the core, kept in step with the app release.
pub const VERSION: (u32, u32, u32) = (0, 6, 0);

/// Packs a version triple into one integer: major << 16 | minor << 8 | patch.
pub const fn packed_version() -> u32 {
    (VERSION.0 << 16) | (VERSION.1 << 8) | VERSION.2
}
