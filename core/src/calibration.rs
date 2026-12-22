//! Calibration data model (PRD section 7). Structure only until v0.3.0.
//!
//! Every value carries its provenance so that a measured number can never be
//! confused with an estimate, and an absent number is recorded as absent
//! rather than guessed. The database itself (`calibration/devices/*.json`)
//! and measurement entry arrive in v0.3.0.

#[repr(u32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Provenance {
    Unavailable = 0,
    ExperimentallyMeasured = 1,
    ManufacturerSpecified = 2,
    TheoreticallyEstimated = 3,
}

impl Provenance {
    pub fn from_code(s: &str) -> Option<Provenance> {
        match s {
            "unavailable" => Some(Provenance::Unavailable),
            "measured" => Some(Provenance::ExperimentallyMeasured),
            "manufacturer" => Some(Provenance::ManufacturerSpecified),
            "estimated" => Some(Provenance::TheoreticallyEstimated),
            _ => None,
        }
    }
}

/// One calibration quantity with its unit, provenance and supporting detail.
#[derive(Clone, Debug, PartialEq)]
pub struct CalValue {
    pub value: Option<f64>,
    pub unit: &'static str,
    pub provenance: Provenance,
    /// Standard uncertainty in the same unit, if known.
    pub uncertainty: Option<f64>,
    pub source: Option<String>,
    pub date: Option<String>,
}

impl CalValue {
    pub fn unavailable(unit: &'static str) -> CalValue {
        CalValue {
            value: None,
            unit,
            provenance: Provenance::Unavailable,
            uncertainty: None,
            source: None,
            date: None,
        }
    }

    /// A value is usable for exposure arithmetic only if it exists, is not a
    /// placeholder, and (unless measured) names its source.
    pub fn is_usable(&self) -> bool {
        match (self.value, self.provenance) {
            (None, _) | (_, Provenance::Unavailable) => false,
            (Some(_), Provenance::ExperimentallyMeasured) => {
                self.source.is_some() && self.date.is_some()
            }
            (Some(_), _) => self.source.is_some(),
        }
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn unavailable_is_never_usable() {
        assert!(!CalValue::unavailable("cd/m2").is_usable());
        let fake = CalValue {
            value: Some(500.0),
            provenance: Provenance::Unavailable,
            ..CalValue::unavailable("cd/m2")
        };
        assert!(!fake.is_usable());
    }

    #[test]
    fn measured_needs_source_and_date() {
        let mut v = CalValue {
            value: Some(1.0),
            provenance: Provenance::ExperimentallyMeasured,
            ..CalValue::unavailable("mW/cm2")
        };
        assert!(!v.is_usable());
        v.source = Some("lux meter".into());
        assert!(!v.is_usable());
        v.date = Some("2027-01-01".into());
        assert!(v.is_usable());
    }

    #[test]
    fn provenance_names() {
        for (s, p) in [
            ("unavailable", Provenance::Unavailable),
            ("measured", Provenance::ExperimentallyMeasured),
            ("manufacturer", Provenance::ManufacturerSpecified),
            ("estimated", Provenance::TheoreticallyEstimated),
        ] {
            assert_eq!(Provenance::from_code(s), Some(p));
        }
        assert_eq!(Provenance::from_code("guess"), None);
    }
}
