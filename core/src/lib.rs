//! Virtual Light Panel shared core.
//!
//! Everything that is a calculation lives here so that the web app (via
//! WebAssembly) and the future Android app (via JNI, v0.2.0) produce the same
//! numbers. The modules are:
//!
//! - [`color`]: sRGB transfer functions, Planckian-locus colour temperature,
//!   linear-light intensity scaling and colour transitions.
//! - [`modes`]: the six lighting modes (L.01 to L.06), their defaults and the
//!   channel limits each mode enforces.
//! - [`sunrise`]: the sunrise sequence generator.
//! - [`session`]: the exposure timer state machine.
//! - [`dose`]: optical exposure arithmetic (energy density).
//! - [`calibration`]: the calibration data model with value provenance. It
//!   holds structure only; v0.1.0 ships no measurements.
//! - [`evidence`]: shared codes for evidence classes and spectral bands used
//!   by the knowledge and protocol data in `data/` (no scientific content).
//! - [`ffi`]: the C ABI exported to WebAssembly.

pub mod calibration;
pub mod color;
pub mod dose;
pub mod evidence;
pub mod ffi;
pub mod modes;
pub mod session;
pub mod sunrise;

/// Semantic version of the core, kept in step with the app release.
pub const VERSION: (u32, u32, u32) = (0, 1, 0);

/// Packs a version triple into one integer: major << 16 | minor << 8 | patch.
pub const fn packed_version() -> u32 {
    (VERSION.0 << 16) | (VERSION.1 << 8) | VERSION.2
}
