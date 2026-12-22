//! Shared vocabulary for the knowledge and protocol data (Supplemental PRD
//! No. 1, sections 3 and 7). Vocabulary only: no scientific content lives in
//! the core. The records themselves are JSON files under `data/`, read by the
//! web and Android apps alike; these enums keep both apps' interpretation of
//! the codes identical.

/// Evidence classification, strongest first.
#[repr(u32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord)]
pub enum Evidence {
    EstablishedClinical = 1,
    ControlledHuman = 2,
    PreliminaryHuman = 3,
    AnimalOrCellular = 4,
    Hypothesis = 5,
}

impl Evidence {
    pub const ALL: [Evidence; 5] = [
        Evidence::EstablishedClinical,
        Evidence::ControlledHuman,
        Evidence::PreliminaryHuman,
        Evidence::AnimalOrCellular,
        Evidence::Hypothesis,
    ];

    /// The code used in `data/schemas/common.schema.json`.
    pub fn code(self) -> &'static str {
        match self {
            Evidence::EstablishedClinical => "established_clinical",
            Evidence::ControlledHuman => "controlled_human",
            Evidence::PreliminaryHuman => "preliminary_human",
            Evidence::AnimalOrCellular => "animal_or_cellular",
            Evidence::Hypothesis => "hypothesis",
        }
    }

    pub fn from_code(s: &str) -> Option<Evidence> {
        Evidence::ALL.iter().copied().find(|e| e.code() == s)
    }
}

/// Spectral regions used to organise records. These are organisational
/// categories given in the supplemental PRD, not biological boundaries.
#[derive(Clone, Copy, Debug, PartialEq)]
pub struct Band {
    pub code: &'static str,
    pub name: &'static str,
    pub min_nm: f64,
    pub max_nm: f64,
    /// Whether a consumer display emits anything in this region at all.
    /// Emission is not the same as a useful dose; that needs measurement.
    pub display_emits: bool,
}

pub const BANDS: [Band; 9] = [
    Band {
        code: "UVC",
        name: "UVC",
        min_nm: 100.0,
        max_nm: 280.0,
        display_emits: false,
    },
    Band {
        code: "UVB",
        name: "UVB",
        min_nm: 280.0,
        max_nm: 315.0,
        display_emits: false,
    },
    Band {
        code: "UVA",
        name: "UVA",
        min_nm: 315.0,
        max_nm: 400.0,
        display_emits: false,
    },
    Band {
        code: "violet_blue",
        name: "Violet and blue",
        min_nm: 400.0,
        max_nm: 495.0,
        display_emits: true,
    },
    Band {
        code: "green",
        name: "Green",
        min_nm: 495.0,
        max_nm: 570.0,
        display_emits: true,
    },
    Band {
        code: "yellow_amber",
        name: "Yellow and amber",
        min_nm: 570.0,
        max_nm: 620.0,
        display_emits: true,
    },
    Band {
        code: "red",
        name: "Red",
        min_nm: 620.0,
        max_nm: 750.0,
        display_emits: true,
    },
    Band {
        code: "NIR_IRA",
        name: "Near-infrared (IR-A)",
        min_nm: 750.0,
        max_nm: 1400.0,
        display_emits: false,
    },
    Band {
        code: "longwave_IR",
        name: "Longer-wave infrared",
        min_nm: 1400.0,
        max_nm: 1_000_000.0,
        display_emits: false,
    },
];

/// The organisational band containing `nm` (lower bound inclusive).
pub fn band_for(nm: f64) -> Option<&'static Band> {
    BANDS.iter().find(|b| nm >= b.min_nm && nm < b.max_nm)
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn evidence_codes_round_trip_and_order() {
        for e in Evidence::ALL {
            assert_eq!(Evidence::from_code(e.code()), Some(e));
        }
        assert!(Evidence::EstablishedClinical < Evidence::Hypothesis);
        assert_eq!(Evidence::from_code("proven"), None);
    }

    #[test]
    fn bands_are_contiguous() {
        for w in BANDS.windows(2) {
            assert_eq!(w[0].max_nm, w[1].min_nm);
        }
        assert_eq!(band_for(450.0).unwrap().code, "violet_blue");
        assert_eq!(band_for(630.0).unwrap().code, "red");
        assert_eq!(band_for(850.0).unwrap().code, "NIR_IRA");
        assert!(band_for(50.0).is_none());
    }

    #[test]
    fn displays_emit_visible_only() {
        for b in BANDS {
            assert_eq!(
                b.display_emits,
                b.min_nm >= 400.0 && b.max_nm <= 750.0,
                "{}",
                b.code
            );
        }
    }
}
