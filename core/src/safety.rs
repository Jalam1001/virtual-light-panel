//! Session safety rules shared by every platform.
//!
//! Thermal rule (v0.2.0). Android reports a thermal status from 0 (none) to
//! 6 (shutdown) through `PowerManager`, and on some devices a headroom
//! forecast where 1.0 means the device expects to throttle severely. The rule:
//! status Moderate (2) shows a warning; status Severe (3) or higher, or a
//! headroom forecast of 1.0 or more, ends the session at once. A status the
//! platform cannot report is passed as -1 and never stops a session on its
//! own (the app then says thermal monitoring is unavailable).

/// What the app should do about the current thermal reading.
#[repr(u32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum ThermalAction {
    Continue = 0,
    Warn = 1,
    Stop = 2,
}

pub const THERMAL_WARN_STATUS: i32 = 2;
pub const THERMAL_STOP_STATUS: i32 = 3;
pub const THERMAL_STOP_HEADROOM: f64 = 1.0;

pub fn thermal_action(status: i32, headroom: f64) -> ThermalAction {
    if status >= THERMAL_STOP_STATUS || (headroom.is_finite() && headroom >= THERMAL_STOP_HEADROOM) {
        ThermalAction::Stop
    } else if status >= THERMAL_WARN_STATUS {
        ThermalAction::Warn
    } else {
        ThermalAction::Continue
    }
}

/// Hardware brightness requested for a window, 0..=1, or -1 for "leave the
/// system setting alone". NaN and negative values mean leave alone.
pub fn clamp_hw_brightness(v: f64) -> f64 {
    if v.is_nan() || v < 0.0 {
        -1.0
    } else {
        v.min(1.0)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    #[test]
    fn thermal_thresholds() {
        assert_eq!(thermal_action(-1, f64::NAN), ThermalAction::Continue);
        assert_eq!(thermal_action(0, 0.2), ThermalAction::Continue);
        assert_eq!(thermal_action(1, f64::NAN), ThermalAction::Continue);
        assert_eq!(thermal_action(2, f64::NAN), ThermalAction::Warn);
        assert_eq!(thermal_action(3, f64::NAN), ThermalAction::Stop);
        assert_eq!(thermal_action(6, f64::NAN), ThermalAction::Stop);
        assert_eq!(thermal_action(0, 1.0), ThermalAction::Stop);
        assert_eq!(thermal_action(1, 0.99), ThermalAction::Continue);
    }

    #[test]
    fn hw_brightness_clamp() {
        assert_eq!(clamp_hw_brightness(f64::NAN), -1.0);
        assert_eq!(clamp_hw_brightness(-0.5), -1.0);
        assert_eq!(clamp_hw_brightness(0.0), 0.0);
        assert_eq!(clamp_hw_brightness(0.4), 0.4);
        assert_eq!(clamp_hw_brightness(7.0), 1.0);
    }
}
