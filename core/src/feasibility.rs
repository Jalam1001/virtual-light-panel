//! Physical feasibility of a published exposure protocol on a given device
//! (v0.4.0, PRD section 9).
//!
//! Each optical parameter a protocol reports is compared with what the
//! selected device is known to deliver. Only validated measurements can show
//! a parameter is met. Missing or unvalidated device data never turns into a
//! conclusion: it gives "insufficient measurement data". Two rules from the
//! PRD are built in:
//!
//! - Physical feasibility does not establish biological efficacy. Nothing
//!   here looks at outcomes or evidence.
//! - A longer exposure never makes up for too little irradiance or the wrong
//!   wavelength: energy density is met only when the irradiance itself is met
//!   and the duration is one the app can run.
//!
//! The one conclusion drawn without device measurements is physical: a
//! consumer display emits visible light only (see `evidence::BANDS`), so a
//! wavelength wholly outside 400 to 750 nm is not achievable with any display.
//!
//! Codes cross the C ABI as plain integers; `data/schemas/knowledge/feasibility.json`
//! holds the texts both apps show.

use crate::evidence::BANDS;
use crate::session::{MAX_DURATION_MS, MIN_DURATION_MS};

/// A protocol parameter that can be compared with a device.
#[repr(u32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Kind {
    Wavelength = 1,
    Bandwidth = 2,
    Spd = 3,
    Irradiance = 4,
    Illuminance = 5,
    Luminance = 6,
    Duration = 7,
    EnergyDensity = 8,
    Area = 9,
    Distance = 10,
}

impl Kind {
    pub const ALL: [Kind; 10] = [
        Kind::Wavelength,
        Kind::Bandwidth,
        Kind::Spd,
        Kind::Irradiance,
        Kind::Illuminance,
        Kind::Luminance,
        Kind::Duration,
        Kind::EnergyDensity,
        Kind::Area,
        Kind::Distance,
    ];

    pub fn from_u32(v: u32) -> Option<Kind> {
        Kind::ALL.iter().copied().find(|k| *k as u32 == v)
    }

    /// Core parameters decide whether a protocol can be reproduced at all;
    /// secondary ones decide whether it is reproduced in full.
    pub fn is_core(self) -> bool {
        matches!(
            self,
            Kind::Wavelength | Kind::Irradiance | Kind::Illuminance | Kind::Duration | Kind::EnergyDensity
        )
    }

    /// The parameters that state how much light: at least one must be reported.
    pub fn is_amount(self) -> bool {
        matches!(self, Kind::Irradiance | Kind::Illuminance | Kind::EnergyDensity)
    }
}

/// How the protocol states a parameter.
#[repr(u32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Req {
    Unavailable = 0,
    Reported = 1,
    /// Worked out from other reported values (for example irradiance from
    /// energy density and duration).
    Derived = 2,
}

impl Req {
    pub fn from_u32(v: u32) -> Req {
        match v {
            1 => Req::Reported,
            2 => Req::Derived,
            _ => Req::Unavailable,
        }
    }
}

/// What is known about the device for a parameter.
#[repr(u32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Dev {
    Unavailable = 0,
    /// Measured with a calibrated instrument, profile validated.
    Validated = 1,
    /// Measured, but the device profile is not validated.
    NotValidated = 2,
    /// Only a manufacturer figure or an estimate.
    Unmeasured = 3,
}

impl Dev {
    pub fn from_u32(v: u32) -> Dev {
        match v {
            1 => Dev::Validated,
            2 => Dev::NotValidated,
            3 => Dev::Unmeasured,
            _ => Dev::Unavailable,
        }
    }
}

/// Result for one parameter.
#[repr(u32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Outcome {
    Met = 0,
    NotMet = 1,
    /// Outside what any consumer display emits.
    NotPhysical = 2,
    DeviceUnavailable = 3,
    DeviceNotValidated = 4,
    /// The protocol does not report this parameter: nothing to reproduce.
    NotRequired = 5,
    /// The protocol reports it, but not enough to compare (for example an
    /// energy density with no duration and no irradiance).
    ProtocolIncomplete = 6,
    /// Needs a comparison of whole spectra by a person; never met automatically.
    NeedsReview = 7,
}

impl Outcome {
    pub fn from_u32(v: u32) -> Option<Outcome> {
        use Outcome::*;
        [Met, NotMet, NotPhysical, DeviceUnavailable, DeviceNotValidated, NotRequired, ProtocolIncomplete, NeedsReview]
            .into_iter()
            .find(|o| *o as u32 == v)
    }
}

/// The four classifications of PRD section 9.
#[repr(u32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Overall {
    Achievable = 1,
    Partial = 2,
    NotAchievable = 3,
    Insufficient = 4,
}

/// Distance match tolerance for a single reported distance (cm). A
/// comparison setting, not a published value.
pub const DISTANCE_TOL_CM: f64 = 0.5;

/// Lowest and highest wavelength any organisational band marked as emitted
/// by displays covers (400 to 750 nm).
pub fn display_emission_nm() -> (f64, f64) {
    let lo = BANDS.iter().filter(|b| b.display_emits).map(|b| b.min_nm).fold(f64::INFINITY, f64::min);
    let hi = BANDS.iter().filter(|b| b.display_emits).map(|b| b.max_nm).fold(f64::NEG_INFINITY, f64::max);
    (lo, hi)
}

/// Whether any part of [lo, hi] nm lies where displays emit.
pub fn emitted(lo: f64, hi: f64) -> bool {
    let (a, b) = display_emission_nm();
    lo.is_finite() && hi.is_finite() && lo <= hi && hi >= a && lo < b
}

fn range_ok(lo: f64, hi: f64) -> bool {
    lo.is_finite() && hi.is_finite() && lo <= hi
}

fn device_gate(dev: Dev) -> Option<Outcome> {
    match dev {
        Dev::Validated => None,
        Dev::Unavailable => Some(Outcome::DeviceUnavailable),
        Dev::NotValidated | Dev::Unmeasured => Some(Outcome::DeviceNotValidated),
    }
}

/// The wavelength range [lo, hi] against the device's measured peak
/// wavelengths. Met when a validated peak falls inside the range.
pub fn wavelength(req: Req, lo: f64, hi: f64, dev: Dev, peaks: &[f64]) -> Outcome {
    if req == Req::Unavailable {
        return Outcome::NotRequired;
    }
    if !range_ok(lo, hi) {
        return Outcome::ProtocolIncomplete;
    }
    if !emitted(lo, hi) {
        return Outcome::NotPhysical;
    }
    if let Some(o) = device_gate(dev) {
        return o;
    }
    let finite: Vec<f64> = peaks.iter().copied().filter(|p| p.is_finite()).collect();
    if finite.is_empty() {
        return Outcome::DeviceUnavailable;
    }
    if finite.iter().any(|p| *p >= lo && *p <= hi) {
        Outcome::Met
    } else {
        Outcome::NotMet
    }
}

/// One parameter other than wavelength and energy density. `dev_lo` and
/// `dev_hi` are what the device delivers:
///
/// - irradiance, illuminance, luminance, area: `dev_hi` is the most the device
///   delivers; met when it reaches the protocol's lower bound (a display can
///   always be dimmed).
/// - bandwidth: `dev_lo` is the narrowest measured bandwidth; met when it is
///   no wider than the protocol's upper bound.
/// - distance: `dev_lo` is the validated measurement distance nearest the
///   protocol's; met when it is within the range (or within
///   [`DISTANCE_TOL_CM`] of a single value).
/// - duration: the app's session limits, whatever the device; met when the
///   whole range fits. Device status is ignored.
/// - spectral power distribution: never met automatically.
pub fn parameter(kind: Kind, req: Req, lo: f64, hi: f64, dev: Dev, dev_lo: f64, dev_hi: f64) -> Outcome {
    if req == Req::Unavailable {
        return Outcome::NotRequired;
    }
    if !range_ok(lo, hi) {
        return Outcome::ProtocolIncomplete;
    }
    match kind {
        Kind::Duration => {
            let (min_s, max_s) = (MIN_DURATION_MS / 1000.0, MAX_DURATION_MS / 1000.0);
            if lo >= min_s && hi <= max_s {
                Outcome::Met
            } else {
                Outcome::NotMet
            }
        }
        Kind::Spd => match device_gate(dev) {
            Some(o) => o,
            None => Outcome::NeedsReview,
        },
        Kind::Wavelength => wavelength(req, lo, hi, dev, &[dev_lo, dev_hi]),
        Kind::EnergyDensity => Outcome::ProtocolIncomplete,
        _ => {
            if let Some(o) = device_gate(dev) {
                return o;
            }
            match kind {
                Kind::Irradiance | Kind::Illuminance | Kind::Luminance | Kind::Area => {
                    if !dev_hi.is_finite() {
                        Outcome::DeviceUnavailable
                    } else if dev_hi >= lo {
                        Outcome::Met
                    } else {
                        Outcome::NotMet
                    }
                }
                Kind::Bandwidth => {
                    if !dev_lo.is_finite() {
                        Outcome::DeviceUnavailable
                    } else if dev_lo <= hi {
                        Outcome::Met
                    } else {
                        Outcome::NotMet
                    }
                }
                Kind::Distance => {
                    if !dev_lo.is_finite() {
                        Outcome::DeviceUnavailable
                    } else {
                        let (a, b) = if lo == hi { (lo - DISTANCE_TOL_CM, hi + DISTANCE_TOL_CM) } else { (lo, hi) };
                        if dev_lo >= a && dev_lo <= b {
                            Outcome::Met
                        } else {
                            Outcome::NotMet
                        }
                    }
                }
                _ => Outcome::ProtocolIncomplete,
            }
        }
    }
}

/// Energy density from the irradiance and duration outcomes. A longer
/// duration never makes up for an irradiance that is not met.
pub fn energy_density(req: Req, irradiance: Outcome, duration: Outcome) -> Outcome {
    if req == Req::Unavailable {
        return Outcome::NotRequired;
    }
    match irradiance {
        Outcome::NotMet | Outcome::NotPhysical => return Outcome::NotMet,
        Outcome::NotRequired | Outcome::ProtocolIncomplete => return Outcome::ProtocolIncomplete,
        _ => {}
    }
    match duration {
        Outcome::NotMet => return Outcome::NotMet,
        Outcome::NotRequired | Outcome::ProtocolIncomplete => return Outcome::ProtocolIncomplete,
        _ => {}
    }
    irradiance
}

/// Combines the per-parameter outcomes into one classification.
pub fn overall(results: &[(Kind, Outcome)]) -> Overall {
    let core = || results.iter().filter(|(k, _)| k.is_core());
    if core().any(|(_, o)| matches!(o, Outcome::NotMet | Outcome::NotPhysical)) {
        return Overall::NotAchievable;
    }
    let amount_given = results.iter().any(|(k, o)| k.is_amount() && *o != Outcome::NotRequired);
    if !amount_given {
        return Overall::Insufficient;
    }
    if core().any(|(_, o)| !matches!(o, Outcome::Met | Outcome::NotRequired)) {
        return Overall::Insufficient;
    }
    if results
        .iter()
        .filter(|(k, _)| !k.is_core())
        .any(|(_, o)| !matches!(o, Outcome::Met | Outcome::NotRequired))
    {
        return Overall::Partial;
    }
    Overall::Achievable
}

/// `overall` from parallel lists of kind and outcome codes (the C ABI form).
/// Unknown codes make the result insufficient rather than guessing.
pub fn overall_codes(kinds: &[f64], outcomes: &[f64]) -> Overall {
    if kinds.len() != outcomes.len() {
        return Overall::Insufficient;
    }
    let mut v = Vec::with_capacity(kinds.len());
    for (kf, of) in kinds.iter().zip(outcomes) {
        if kf.fract() != 0.0 || of.fract() != 0.0 || *kf < 0.0 || *of < 0.0 {
            return Overall::Insufficient;
        }
        match (Kind::from_u32(*kf as u32), Outcome::from_u32(*of as u32)) {
            (Some(k), Some(o)) => v.push((k, o)),
            _ => return Overall::Insufficient,
        }
    }
    overall(&v)
}

#[cfg(test)]
mod tests {
    use super::*;
    use Outcome::*;

    const V: Dev = Dev::Validated;
    const R: Req = Req::Reported;

    #[test]
    fn display_emits_400_to_750() {
        assert_eq!(display_emission_nm(), (400.0, 750.0));
        assert!(emitted(620.0, 640.0));
        assert!(emitted(380.0, 410.0));
        assert!(!emitted(280.0, 315.0));
        assert!(!emitted(810.0, 850.0));
        assert!(!emitted(750.0, 760.0));
    }

    #[test]
    fn ultraviolet_and_infrared_are_not_achievable_without_any_measurement() {
        assert_eq!(wavelength(R, 308.0, 312.0, Dev::Unavailable, &[]), NotPhysical);
        assert_eq!(wavelength(R, 850.0, 850.0, Dev::Unavailable, &[]), NotPhysical);
        assert_eq!(overall(&[(Kind::Wavelength, NotPhysical), (Kind::Irradiance, DeviceUnavailable)]), Overall::NotAchievable);
    }

    #[test]
    fn missing_or_unvalidated_device_data_is_never_a_conclusion() {
        assert_eq!(wavelength(R, 620.0, 640.0, Dev::Unavailable, &[630.0]), DeviceUnavailable);
        assert_eq!(wavelength(R, 620.0, 640.0, Dev::NotValidated, &[630.0]), DeviceNotValidated);
        assert_eq!(wavelength(R, 620.0, 640.0, Dev::Unmeasured, &[630.0]), DeviceNotValidated);
        assert_eq!(parameter(Kind::Irradiance, R, 5.0, 5.0, Dev::NotValidated, f64::NAN, 50.0), DeviceNotValidated);
        assert_eq!(parameter(Kind::Irradiance, R, 5.0, 5.0, V, f64::NAN, f64::NAN), DeviceUnavailable);
        let r = [(Kind::Wavelength, DeviceUnavailable), (Kind::Irradiance, DeviceUnavailable), (Kind::Duration, Met)];
        assert_eq!(overall(&r), Overall::Insufficient);
    }

    #[test]
    fn validated_values_meet_or_miss() {
        assert_eq!(wavelength(R, 620.0, 640.0, V, &[450.0, 530.0, 630.0]), Met);
        assert_eq!(wavelength(R, 655.0, 665.0, V, &[450.0, 530.0, 630.0]), NotMet);
        assert_eq!(parameter(Kind::Irradiance, R, 5.0, 10.0, V, 0.0, 6.0), Met);
        assert_eq!(parameter(Kind::Irradiance, R, 5.0, 10.0, V, 0.0, 0.4), NotMet);
        assert_eq!(parameter(Kind::Bandwidth, R, 0.0, 20.0, V, 25.0, 30.0), NotMet);
        assert_eq!(parameter(Kind::Bandwidth, R, 0.0, 20.0, V, 18.0, 30.0), Met);
        assert_eq!(parameter(Kind::Distance, R, 10.0, 10.0, V, 10.4, 10.4), Met);
        assert_eq!(parameter(Kind::Distance, R, 10.0, 10.0, V, 20.0, 20.0), NotMet);
        assert_eq!(parameter(Kind::Spd, R, 0.0, 0.0, V, 0.0, 0.0), NeedsReview);
    }

    #[test]
    fn unreported_parameters_are_not_required_and_unknown_never_becomes_zero() {
        assert_eq!(parameter(Kind::Irradiance, Req::Unavailable, f64::NAN, f64::NAN, V, 0.0, 10.0), NotRequired);
        assert_eq!(parameter(Kind::Irradiance, R, f64::NAN, f64::NAN, V, 0.0, 10.0), ProtocolIncomplete);
        // Only a wavelength and a duration: no amount of light, so no conclusion.
        assert_eq!(overall(&[(Kind::Wavelength, Met), (Kind::Duration, Met)]), Overall::Insufficient);
    }

    #[test]
    fn duration_uses_the_session_limits() {
        assert_eq!(parameter(Kind::Duration, R, 600.0, 600.0, Dev::Unavailable, f64::NAN, f64::NAN), Met);
        assert_eq!(parameter(Kind::Duration, R, 5.0, 5.0, V, 0.0, 0.0), NotMet);
        assert_eq!(parameter(Kind::Duration, R, 3600.0, 4.0 * 3600.0, V, 0.0, 0.0), NotMet);
    }

    #[test]
    fn longer_duration_never_compensates_for_irradiance() {
        let irr = parameter(Kind::Irradiance, R, 50.0, 50.0, V, 0.0, 2.0);
        let dur = parameter(Kind::Duration, R, 600.0, 600.0, V, 0.0, 0.0);
        assert_eq!(energy_density(R, irr, dur), NotMet);
        assert_eq!(energy_density(R, Met, NotMet), NotMet);
        assert_eq!(energy_density(R, Met, Met), Met);
        assert_eq!(energy_density(R, DeviceNotValidated, Met), DeviceNotValidated);
        assert_eq!(energy_density(R, NotRequired, Met), ProtocolIncomplete);
        assert_eq!(energy_density(Req::Unavailable, Met, Met), NotRequired);
        let all = [(Kind::Wavelength, Met), (Kind::Irradiance, irr), (Kind::Duration, dur), (Kind::EnergyDensity, NotMet)];
        assert_eq!(overall(&all), Overall::NotAchievable);
    }

    #[test]
    fn partial_and_full() {
        let core = [(Kind::Wavelength, Met), (Kind::Irradiance, Met), (Kind::Duration, Met), (Kind::EnergyDensity, Met)];
        assert_eq!(overall(&core), Overall::Achievable);
        let mut v = core.to_vec();
        v.push((Kind::Area, NotMet));
        assert_eq!(overall(&v), Overall::Partial);
        let mut w = core.to_vec();
        w.push((Kind::Bandwidth, DeviceUnavailable));
        assert_eq!(overall(&w), Overall::Partial);
        let mut s = core.to_vec();
        s.push((Kind::Spd, NeedsReview));
        assert_eq!(overall(&s), Overall::Partial);
    }

    #[test]
    fn codes_round_trip_and_bad_codes_are_insufficient() {
        for k in Kind::ALL {
            assert_eq!(Kind::from_u32(k as u32), Some(k));
        }
        assert_eq!(overall_codes(&[1.0, 4.0], &[0.0, 0.0]), Overall::Achievable);
        assert_eq!(overall_codes(&[1.0, 4.0], &[0.0]), Overall::Insufficient);
        assert_eq!(overall_codes(&[99.0], &[0.0]), Overall::Insufficient);
        assert_eq!(overall_codes(&[4.0], &[42.0]), Overall::Insufficient);
        assert_eq!(overall_codes(&[4.5], &[0.0]), Overall::Insufficient);
        assert_eq!(overall_codes(&[], &[]), Overall::Insufficient);
    }
}
