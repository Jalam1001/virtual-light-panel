//! CIE weighting tables used by [`crate::spectral`].
//!
//! The melanopic action spectrum s_mel(λ) of CIE S 026/E:2018 and the CIE
//! 1924 photopic luminous efficiency function V(λ) must come from CIE's own
//! published data files, never retyped or approximated. They are generated
//! into this module by `scripts/build-cie-tables.mjs` from the files in
//! `data/reference/cie/` (with their source and SHA-256 recorded there).
//!
//! Until those files are in the repository this module holds no tables, the
//! core reports [`AVAILABLE`] = false, and melanopic DER, melanopic EDI and
//! illuminance-from-SPD stay unavailable in both apps
//! (`calc::Status::CieTablesMissing`).

use crate::spectral::Weighting;

pub const AVAILABLE: bool = false;

/// CIE S 026 melanopic action spectrum, 1 nm grid. None until generated.
pub fn s_mel() -> Option<Weighting<'static>> {
    None
}

/// CIE 1924 photopic V(λ), 1 nm grid. None until generated.
pub fn v_lambda() -> Option<Weighting<'static>> {
    None
}
