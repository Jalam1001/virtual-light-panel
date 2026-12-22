//! Exposure timer state machine.
//!
//! Time is passed in by the caller (milliseconds from any monotonic clock,
//! such as `performance.now()` in a browser), so the logic is deterministic
//! and testable.

#[repr(u32)]
#[derive(Clone, Copy, Debug, PartialEq, Eq)]
pub enum State {
    Idle = 0,
    Running = 1,
    Paused = 2,
    Completed = 3,
    Stopped = 4,
}

/// Shortest and longest exposure the timer accepts.
pub const MIN_DURATION_MS: f64 = 10_000.0;
pub const MAX_DURATION_MS: f64 = 180.0 * 60_000.0;

/// Fade at the start of a session, so light never appears at full level at
/// once, and at its natural end. An emergency stop has no fade.
pub const FADE_IN_MS: f64 = 3_000.0;
pub const FADE_OUT_MS: f64 = 2_000.0;

#[derive(Clone, Copy, Debug)]
pub struct Session {
    state: State,
    duration_ms: f64,
    /// Time accumulated in earlier running stretches.
    banked_ms: f64,
    /// When the current running stretch began.
    run_started_ms: f64,
    /// Elapsed time frozen when the session ended.
    final_elapsed_ms: f64,
}

impl Default for Session {
    fn default() -> Self {
        Session::new()
    }
}

pub fn clamp_duration(ms: f64) -> f64 {
    if ms.is_nan() {
        MIN_DURATION_MS
    } else {
        ms.clamp(MIN_DURATION_MS, MAX_DURATION_MS)
    }
}

impl Session {
    pub const fn new() -> Session {
        Session {
            state: State::Idle,
            duration_ms: 0.0,
            banked_ms: 0.0,
            run_started_ms: 0.0,
            final_elapsed_ms: 0.0,
        }
    }

    pub fn state(&self) -> State {
        self.state
    }

    pub fn duration_ms(&self) -> f64 {
        self.duration_ms
    }

    /// Starts (or restarts) a session. Returns the duration actually used.
    pub fn start(&mut self, duration_ms: f64, now: f64) -> f64 {
        self.duration_ms = clamp_duration(duration_ms);
        self.banked_ms = 0.0;
        self.run_started_ms = now;
        self.final_elapsed_ms = 0.0;
        self.state = State::Running;
        self.duration_ms
    }

    pub fn pause(&mut self, now: f64) -> bool {
        self.tick(now);
        if self.state != State::Running {
            return false;
        }
        self.banked_ms += (now - self.run_started_ms).max(0.0);
        self.state = State::Paused;
        true
    }

    pub fn resume(&mut self, now: f64) -> bool {
        if self.state != State::Paused {
            return false;
        }
        self.run_started_ms = now;
        self.state = State::Running;
        true
    }

    /// Immediate termination. Works from Running or Paused.
    pub fn stop(&mut self, now: f64) -> bool {
        match self.state {
            State::Running | State::Paused => {
                self.final_elapsed_ms = self.raw_elapsed(now).min(self.duration_ms);
                self.state = State::Stopped;
                true
            }
            _ => false,
        }
    }

    fn raw_elapsed(&self, now: f64) -> f64 {
        match self.state {
            State::Running => self.banked_ms + (now - self.run_started_ms).max(0.0),
            State::Paused => self.banked_ms,
            State::Completed | State::Stopped => self.final_elapsed_ms,
            State::Idle => 0.0,
        }
    }

    /// Advances the state machine; returns the state after the update.
    pub fn tick(&mut self, now: f64) -> State {
        if self.state == State::Running && self.raw_elapsed(now) >= self.duration_ms {
            self.final_elapsed_ms = self.duration_ms;
            self.state = State::Completed;
        }
        self.state
    }

    pub fn elapsed_ms(&mut self, now: f64) -> f64 {
        self.tick(now);
        self.raw_elapsed(now).min(self.duration_ms)
    }

    pub fn remaining_ms(&mut self, now: f64) -> f64 {
        let e = self.elapsed_ms(now);
        (self.duration_ms - e).max(0.0)
    }

    /// 0..=1 through the planned duration.
    pub fn progress(&mut self, now: f64) -> f64 {
        if self.duration_ms <= 0.0 {
            return 0.0;
        }
        self.elapsed_ms(now) / self.duration_ms
    }

    /// Brightness factor 0..=1 for the fade-in and fade-out. Zero once the
    /// session has ended or was stopped.
    pub fn envelope(&mut self, now: f64) -> f64 {
        match self.tick(now) {
            State::Running | State::Paused => {}
            _ => return 0.0,
        }
        let e = self.raw_elapsed(now);
        let fade_in = (e / FADE_IN_MS).min(1.0);
        let left = self.duration_ms - e;
        let fade_out = (left / FADE_OUT_MS).clamp(0.0, 1.0);
        fade_in.min(fade_out).max(0.0)
    }
}

#[cfg(test)]
mod tests {
    use super::*;

    const MIN: f64 = 60_000.0;

    #[test]
    fn start_runs_and_completes() {
        let mut s = Session::new();
        assert_eq!(s.start(MIN, 1000.0), MIN);
        assert_eq!(s.tick(1000.0 + MIN - 1.0), State::Running);
        assert_eq!(s.tick(1000.0 + MIN), State::Completed);
        assert_eq!(s.remaining_ms(1e12), 0.0);
        assert_eq!(s.elapsed_ms(1e12), MIN);
    }

    #[test]
    fn pause_freezes_time_and_resume_continues() {
        let mut s = Session::new();
        s.start(MIN, 0.0);
        assert!(s.pause(10_000.0));
        assert_eq!(s.elapsed_ms(500_000.0), 10_000.0);
        assert_eq!(s.state(), State::Paused);
        assert!(s.resume(500_000.0));
        assert_eq!(s.elapsed_ms(505_000.0), 15_000.0);
        assert_eq!(s.tick(500_000.0 + 50_000.0 - 1.0), State::Running);
        assert_eq!(s.tick(500_000.0 + 50_000.0), State::Completed);
    }

    #[test]
    fn stop_is_immediate_from_running_or_paused() {
        let mut s = Session::new();
        s.start(MIN, 0.0);
        assert!(s.stop(20_000.0));
        assert_eq!(s.state(), State::Stopped);
        assert_eq!(s.envelope(20_000.0), 0.0);
        assert_eq!(s.elapsed_ms(99_999.0), 20_000.0);

        let mut s = Session::new();
        s.start(MIN, 0.0);
        s.pause(5_000.0);
        assert!(s.stop(9_000.0));
        assert_eq!(s.elapsed_ms(9_000.0), 5_000.0);
    }

    #[test]
    fn invalid_transitions_are_refused() {
        let mut s = Session::new();
        assert!(!s.pause(0.0));
        assert!(!s.resume(0.0));
        assert!(!s.stop(0.0));
        s.start(MIN, 0.0);
        assert!(!s.resume(1.0));
        s.tick(MIN + 1.0);
        assert!(!s.pause(MIN + 2.0));
        assert!(!s.stop(MIN + 2.0));
    }

    #[test]
    fn duration_is_clamped() {
        let mut s = Session::new();
        assert_eq!(s.start(1.0, 0.0), MIN_DURATION_MS);
        assert_eq!(s.start(1e12, 0.0), MAX_DURATION_MS);
        assert_eq!(s.start(f64::NAN, 0.0), MIN_DURATION_MS);
    }

    #[test]
    fn envelope_fades_in_and_out() {
        let mut s = Session::new();
        s.start(MIN, 0.0);
        assert_eq!(s.envelope(0.0), 0.0);
        assert!((s.envelope(FADE_IN_MS / 2.0) - 0.5).abs() < 1e-9);
        assert_eq!(s.envelope(30_000.0), 1.0);
        assert!((s.envelope(MIN - FADE_OUT_MS / 2.0) - 0.5).abs() < 1e-9);
        assert_eq!(s.envelope(MIN), 0.0);
    }

    #[test]
    fn clock_going_backwards_does_not_add_time() {
        let mut s = Session::new();
        s.start(MIN, 10_000.0);
        assert_eq!(s.elapsed_ms(5_000.0), 0.0);
    }
}
