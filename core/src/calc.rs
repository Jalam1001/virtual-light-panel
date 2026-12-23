//! When a scientific calculation may run (PRD v0.3.0 section 6).
//!
//! "Calculations shall only be enabled when the necessary measured inputs and
//! appropriate calibration information are available." Both apps describe
//! what they hold as a set of [flags] and ask [status] whether a calculation
//! is available; the answer is the first missing requirement, so the web app
//! and the APK enable and disable exactly the same things for the same
//! reasons. Nothing here can make an RGB value, a brightness setting or an
//! ordinary lux reading stand in for a spectrum or an irradiance.

/// What the inputs to a calculation are. Each app derives these from its
/// records (provenance, instrument calibration status, the SPD itself).
pub mod flags {
    /// A spectral power distribution is present.
    pub const SPD_PRESENT: u32 = 1 << 0;
    /// The SPD is absolute spectral irradiance (W m⁻² nm⁻¹), not relative.
    pub const SPD_ABSOLUTE: u32 = 1 << 1;
    /// The spectrometer that produced it has a valid calibration (relative
    /// spectral responsivity for a relative SPD; absolute for an absolute one).
    pub const SPD_CALIBRATED: u32 = 1 << 2;
    /// The SPD covers 380 to 780 nm at 5 nm or finer (CIE S 026).
    pub const SPD_CIE_RANGE: u32 = 1 << 3;
    /// The requested band lies inside the measured wavelength range.
    pub const BAND_IN_RANGE: u32 = 1 << 4;
    /// An irradiance value with provenance "measured".
    pub const IRR_MEASURED: u32 = 1 << 5;
    /// The radiometer that measured it is calibrated (traceable or factory).
    pub const IRR_CALIBRATED: u32 = 1 << 6;
    /// An illuminance value with provenance "measured", at the same position.
    pub const LUX_MEASURED: u32 = 1 << 7;
    /// The lux meter is calibrated (traceable or factory).
    pub const LUX_CALIBRATED: u32 = 1 << 8;
    /// The CIE weighting tables are built into this core.
    pub const CIE_TABLES: u32 = 1 << 9;
    /// A positive, finite exposure duration.
    pub const DURATION_OK: u32 = 1 << 10;
    /// At least two repeated readings.
    pub const REPEATS_OK: u32 = 1 << 11;
    /// Two measurements were taken under equivalent conditions.
    pub const CONDITIONS_MATCH: u32 = 1 << 12;
    /// Both values being compared are measured (not estimated or unavailable).
    pub const BOTH_MEASURED: u32 = 1 << 13;
}

#[repr(u32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Calc {
    EnergyDensity = 1,
    BandIrradiance = 2,
    SpectralFraction = 3,
    BlueIrradiance = 4,
    MelanopicEdi = 5,
    MelanopicDer = 6,
    Repeatability = 7,
    Comparison = 8,
}

impl Calc {
    pub const ALL: [Calc; 8] = [
        Calc::EnergyDensity,
        Calc::BandIrradiance,
        Calc::SpectralFraction,
        Calc::BlueIrradiance,
        Calc::MelanopicEdi,
        Calc::MelanopicDer,
        Calc::Repeatability,
        Calc::Comparison,
    ];
    pub fn from_u32(v: u32) -> Option<Calc> {
        Calc::ALL.iter().copied().find(|c| *c as u32 == v)
    }
}

/// Why a calculation is or is not available. The codes are shared with
/// `data/schemas/calc-status.json`, which holds the text both apps show.
#[repr(u32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Status {
    Available = 0,
    NeedsMeasuredIrradiance = 1,
    IrradianceInstrumentNotCalibrated = 2,
    NeedsDuration = 3,
    NeedsSpd = 4,
    SpdNotCalibrated = 5,
    SpdNotAbsolute = 6,
    BandOutsideMeasuredRange = 7,
    SpdRangeOrSampling = 8,
    CieTablesMissing = 9,
    NeedsCalibratedIlluminance = 10,
    NeedsRepeats = 11,
    ConditionsDiffer = 12,
    NeedsMeasuredValues = 13,
    UnknownCalculation = 14,
}

use flags::*;

fn has(f: u32, bits: u32) -> bool {
    f & bits == bits
}

/// The first unmet requirement of `calc` given `f`, or Available.
pub fn status(calc: u32, f: u32) -> Status {
    let Some(c) = Calc::from_u32(calc) else { return Status::UnknownCalculation };
    let spd_abs = |f: u32| -> Option<Status> {
        if !has(f, SPD_PRESENT) {
            return Some(Status::NeedsSpd);
        }
        if !has(f, SPD_CALIBRATED) {
            return Some(Status::SpdNotCalibrated);
        }
        if !has(f, SPD_ABSOLUTE) {
            return Some(Status::SpdNotAbsolute);
        }
        None
    };
    match c {
        Calc::EnergyDensity => {
            // Irradiance from a calibrated radiometer, or from an absolute,
            // calibrated SPD.
            let from_meter = has(f, IRR_MEASURED | IRR_CALIBRATED);
            let from_spd = has(f, SPD_PRESENT | SPD_ABSOLUTE | SPD_CALIBRATED);
            if !from_meter && !from_spd {
                if has(f, IRR_MEASURED) {
                    return Status::IrradianceInstrumentNotCalibrated;
                }
                return Status::NeedsMeasuredIrradiance;
            }
            if !has(f, DURATION_OK) {
                return Status::NeedsDuration;
            }
            Status::Available
        }
        Calc::BandIrradiance | Calc::BlueIrradiance => {
            if let Some(s) = spd_abs(f) {
                return s;
            }
            if !has(f, BAND_IN_RANGE) {
                return Status::BandOutsideMeasuredRange;
            }
            Status::Available
        }
        Calc::SpectralFraction => {
            if !has(f, SPD_PRESENT) {
                return Status::NeedsSpd;
            }
            if !has(f, SPD_CALIBRATED) {
                return Status::SpdNotCalibrated;
            }
            if !has(f, BAND_IN_RANGE) {
                return Status::BandOutsideMeasuredRange;
            }
            Status::Available
        }
        Calc::MelanopicDer | Calc::MelanopicEdi => {
            if !has(f, SPD_PRESENT) {
                return Status::NeedsSpd;
            }
            if !has(f, SPD_CALIBRATED) {
                return Status::SpdNotCalibrated;
            }
            if !has(f, SPD_CIE_RANGE) {
                return Status::SpdRangeOrSampling;
            }
            if !has(f, CIE_TABLES) {
                return Status::CieTablesMissing;
            }
            if c == Calc::MelanopicEdi && !has(f, SPD_ABSOLUTE) && !has(f, LUX_MEASURED | LUX_CALIBRATED) {
                // A relative SPD needs a calibrated illuminance at the same
                // position (mEDI = mel DER × E_v).
                return Status::NeedsCalibratedIlluminance;
            }
            Status::Available
        }
        Calc::Repeatability => {
            if has(f, REPEATS_OK) { Status::Available } else { Status::NeedsRepeats }
        }
        Calc::Comparison => {
            if !has(f, BOTH_MEASURED) {
                return Status::NeedsMeasuredValues;
            }
            if !has(f, CONDITIONS_MATCH) {
                return Status::ConditionsDiffer;
            }
            Status::Available
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn nothing_measured_means_nothing_available() {
        // Only RGB settings, brightness and an uncalibrated phone lux sensor:
        // in flag terms that is "no flags" (or LUX_MEASURED alone).
        for c in Calc::ALL {
            assert_ne!(status(c as u32, 0), Status::Available, "{c:?}");
            assert_ne!(status(c as u32, LUX_MEASURED | DURATION_OK), Status::Available, "{c:?}");
        }
        assert_eq!(status(99, u32::MAX), Status::UnknownCalculation);
    }

    #[test]
    fn energy_density_rules() {
        let e = Calc::EnergyDensity as u32;
        assert_eq!(status(e, DURATION_OK), Status::NeedsMeasuredIrradiance);
        assert_eq!(status(e, IRR_MEASURED | DURATION_OK), Status::IrradianceInstrumentNotCalibrated);
        assert_eq!(status(e, IRR_MEASURED | IRR_CALIBRATED), Status::NeedsDuration);
        assert_eq!(status(e, IRR_MEASURED | IRR_CALIBRATED | DURATION_OK), Status::Available);
        assert_eq!(status(e, SPD_PRESENT | SPD_ABSOLUTE | SPD_CALIBRATED | DURATION_OK), Status::Available);
        assert_eq!(status(e, SPD_PRESENT | SPD_CALIBRATED | DURATION_OK), Status::NeedsMeasuredIrradiance);
    }

    #[test]
    fn spectral_rules() {
        let b = Calc::BlueIrradiance as u32;
        assert_eq!(status(b, 0), Status::NeedsSpd);
        assert_eq!(status(b, SPD_PRESENT), Status::SpdNotCalibrated);
        assert_eq!(status(b, SPD_PRESENT | SPD_CALIBRATED), Status::SpdNotAbsolute);
        assert_eq!(status(b, SPD_PRESENT | SPD_CALIBRATED | SPD_ABSOLUTE), Status::BandOutsideMeasuredRange);
        assert_eq!(status(b, SPD_PRESENT | SPD_CALIBRATED | SPD_ABSOLUTE | BAND_IN_RANGE), Status::Available);
        let fr = Calc::SpectralFraction as u32;
        assert_eq!(status(fr, SPD_PRESENT | SPD_CALIBRATED | BAND_IN_RANGE), Status::Available, "relative is fine for a fraction");
    }

    #[test]
    fn melanopic_rules() {
        let m = Calc::MelanopicEdi as u32;
        let d = Calc::MelanopicDer as u32;
        let rel = SPD_PRESENT | SPD_CALIBRATED | SPD_CIE_RANGE;
        assert_eq!(status(m, SPD_PRESENT | SPD_CALIBRATED), Status::SpdRangeOrSampling);
        assert_eq!(status(m, rel), Status::CieTablesMissing);
        assert_eq!(status(d, rel | CIE_TABLES), Status::Available);
        assert_eq!(status(m, rel | CIE_TABLES), Status::NeedsCalibratedIlluminance);
        assert_eq!(status(m, rel | CIE_TABLES | LUX_MEASURED), Status::NeedsCalibratedIlluminance);
        assert_eq!(status(m, rel | CIE_TABLES | LUX_MEASURED | LUX_CALIBRATED), Status::Available);
        assert_eq!(status(m, rel | CIE_TABLES | SPD_ABSOLUTE), Status::Available);
        // An ordinary lux reading alone never gives mEDI.
        assert_eq!(status(m, LUX_MEASURED | LUX_CALIBRATED | CIE_TABLES), Status::NeedsSpd);
    }

    #[test]
    fn repeatability_and_comparison() {
        assert_eq!(status(Calc::Repeatability as u32, 0), Status::NeedsRepeats);
        assert_eq!(status(Calc::Repeatability as u32, REPEATS_OK), Status::Available);
        let c = Calc::Comparison as u32;
        assert_eq!(status(c, CONDITIONS_MATCH), Status::NeedsMeasuredValues);
        assert_eq!(status(c, BOTH_MEASURED), Status::ConditionsDiffer);
        assert_eq!(status(c, BOTH_MEASURED | CONDITIONS_MATCH), Status::Available);
    }
}
