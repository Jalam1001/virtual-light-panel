//! Shared vocabulary for the knowledge and protocol data (Supplemental PRD
//! No. 1, sections 3 and 7; v0.4.0 PRD sections 2 and 5). Vocabulary only: no scientific content lives in
//! the core. The records themselves are JSON files under `data/`, read by the
//! web and Android apps alike; these enums keep both apps' interpretation of
//! the codes identical.

/// Evidence classification (v0.4.0 PRD section 5), strongest first. It
/// describes the kind of evidence behind a record. It is stored apart from
/// the study design and from evidence certainty, and it never implies
/// clinical effectiveness on its own.
#[repr(u32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq, PartialOrd, Ord)]
pub enum Evidence {
    EstablishedClinical = 1,
    SystematicReview = 2,
    ControlledHuman = 3,
    PreliminaryHuman = 4,
    Animal = 5,
    Cellular = 6,
    Hypothesis = 7,
}

impl Evidence {
    pub const ALL: [Evidence; 7] = [
        Evidence::EstablishedClinical,
        Evidence::SystematicReview,
        Evidence::ControlledHuman,
        Evidence::PreliminaryHuman,
        Evidence::Animal,
        Evidence::Cellular,
        Evidence::Hypothesis,
    ];

    /// The code used in `data/schemas/knowledge/common.schema.json`.
    pub fn code(self) -> &'static str {
        match self {
            Evidence::EstablishedClinical => "established_clinical_or_guideline",
            Evidence::SystematicReview => "systematic_review_human",
            Evidence::ControlledHuman => "controlled_human",
            Evidence::PreliminaryHuman => "preliminary_or_observational_human",
            Evidence::Animal => "animal",
            Evidence::Cellular => "cellular_or_laboratory",
            Evidence::Hypothesis => "hypothesis_or_theoretical",
        }
    }

    pub fn from_code(s: &str) -> Option<Evidence> {
        Evidence::ALL.iter().copied().find(|e| e.code() == s)
    }

    /// Whether the evidence comes from studies in people.
    pub fn is_human(self) -> bool {
        self <= Evidence::PreliminaryHuman
    }
}

/// Verification status of a record (PRD section 5), independent of its
/// evidence class. Only "approved for practical guidance" lets a practical
/// recommendation be shown as guidance.
#[repr(u32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum Verification {
    Unreviewed = 1,
    SourceVerified = 2,
    ScientificallyReviewed = 3,
    ApprovedForGuidance = 4,
    Superseded = 5,
}

impl Verification {
    pub const ALL: [Verification; 5] = [
        Verification::Unreviewed,
        Verification::SourceVerified,
        Verification::ScientificallyReviewed,
        Verification::ApprovedForGuidance,
        Verification::Superseded,
    ];

    pub fn code(self) -> &'static str {
        match self {
            Verification::Unreviewed => "unreviewed",
            Verification::SourceVerified => "source_verified",
            Verification::ScientificallyReviewed => "scientifically_reviewed",
            Verification::ApprovedForGuidance => "approved_for_guidance",
            Verification::Superseded => "superseded_or_withdrawn",
        }
    }

    pub fn from_code(s: &str) -> Option<Verification> {
        Verification::ALL.iter().copied().find(|v| v.code() == s)
    }

    /// Reviewed far enough to be shown as a reviewed record.
    pub fn is_reviewed(self) -> bool {
        matches!(self, Verification::ScientificallyReviewed | Verification::ApprovedForGuidance)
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
        assert!(Evidence::PreliminaryHuman.is_human());
        assert!(!Evidence::Animal.is_human());
    }

    #[test]
    fn verification_codes_round_trip() {
        for v in Verification::ALL {
            assert_eq!(Verification::from_code(v.code()), Some(v));
        }
        assert!(!Verification::SourceVerified.is_reviewed());
        assert!(Verification::ApprovedForGuidance.is_reviewed());
        assert!(!Verification::Superseded.is_reviewed());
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
