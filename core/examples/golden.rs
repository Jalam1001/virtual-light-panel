//! Writes the golden cases that both the WebAssembly build and the Android
//! JNI build are checked against, so the two apps produce identical numbers.
//!
//!     cargo run --example golden > ../tests/golden/core-golden.json
//!
//! `core/tests/golden.rs` fails if the committed file is out of date.

use vlp_core::ffi::*;

fn main() {
    print!("{}", vlp_core_golden());
}

fn num(v: f64) -> String {
    assert!(v.is_finite(), "golden arguments must be finite");
    format!("{v:?}")
}

/// Results may be NaN (an unavailable calculation); that is written as null.
fn res(v: f64) -> String {
    if v.is_nan() { "null".into() } else { num(v) }
}

fn case(out: &mut Vec<String>, f: &str, args: &[f64], r: f64) {
    let a: Vec<String> = args.iter().map(|v| num(*v)).collect();
    out.push(format!("    {{\"f\": \"{f}\", \"a\": [{}], \"r\": {}}}", a.join(", "), res(r)));
}


fn grid(lo: f64, hi: f64, step: f64) -> Vec<f64> {
    let n = ((hi - lo) / step).round() as usize;
    (0..=n).map(|i| lo + step * i as f64).collect()
}

fn list(v: &[f64]) -> String {
    v.iter().map(|x| num(*x)).collect::<Vec<_>>().join(", ")
}

/// A sequence case: fill the buffers, then call functions that read them.
fn sequence(out: &mut Vec<String>, name: &str, bufs: &[(u32, Vec<f64>)], calls: &[(&str, Vec<f64>, fn(&[f64]) -> f64)]) {
    for id in 0..4 {
        vlp_buf_clear(id);
    }
    for (id, v) in bufs {
        for x in v {
            vlp_buf_push(*id, *x);
        }
    }
    let b: Vec<String> = bufs.iter().map(|(id, v)| format!("\"{id}\": [{}]", list(v))).collect();
    let cs: Vec<String> = calls
        .iter()
        .map(|(f, a, g)| format!("        {{\"f\": \"{f}\", \"a\": [{}], \"r\": {}}}", list(a), res(g(a))))
        .collect();
    out.push(format!("    {{\"name\": \"{name}\", \"bufs\": {{{}}},\n      \"calls\": [\n{}\n      ]}}", b.join(", "), cs.join(",\n")));
}

fn spd_calls() -> Vec<(&'static str, Vec<f64>, fn(&[f64]) -> f64)> {
    vec![
        ("spdValidate", vec![], |_| vlp_spd_validate() as f64),
        ("spdMaxStep", vec![], |_| vlp_spd_max_step()),
        ("spdCoversCie", vec![], |_| vlp_spd_covers_cie() as f64),
        ("spdBand", vec![440.0, 495.0], |a| vlp_spd_band(a[0], a[1])),
        ("spdBand", vec![380.0, 780.0], |a| vlp_spd_band(a[0], a[1])),
        ("spdBand", vec![443.0, 497.0], |a| vlp_spd_band(a[0], a[1])),
        ("spdFraction", vec![440.0, 495.0, 380.0, 780.0], |a| vlp_spd_fraction(a[0], a[1], a[2], a[3])),
        ("spdBlue", vec![], |_| vlp_spd_blue()),
        ("spdInterp", vec![452.5], |a| vlp_spd_interp(a[0])),
        ("spdMelanopicIrradiance", vec![], |_| vlp_spd_melanopic_irradiance()),
        ("spdIlluminance", vec![], |_| vlp_spd_illuminance()),
        ("spdMelDer", vec![], |_| vlp_spd_mel_der()),
        ("spdMelEdi", vec![], |_| vlp_spd_mel_edi()),
    ]
}

fn stats_calls() -> Vec<(&'static str, Vec<f64>, fn(&[f64]) -> f64)> {
    (0..=7).map(|w| ("stats", vec![w as f64], (|a: &[f64]| vlp_stats(a[0] as u32)) as fn(&[f64]) -> f64)).collect()
}

pub fn vlp_core_sequences() -> Vec<String> {
    let mut s = Vec::new();
    let flat_wl = grid(380.0, 780.0, 5.0);
    sequence(&mut s, "flat SPD 1 W/m2/nm, 380-780 nm at 5 nm", &[(0, flat_wl.clone()), (1, vec![1.0; flat_wl.len()])], &spd_calls());
    let g_wl = grid(380.0, 780.0, 1.0);
    let g_v: Vec<f64> = g_wl.iter().map(|x| (-(x - 460.0f64).powi(2) / 200.0).exp()).collect();
    sequence(&mut s, "Gaussian SPD peak 460 nm, sigma 10 nm, 1 nm steps", &[(0, g_wl), (1, g_v)], &spd_calls());
    let l_wl = grid(400.0, 600.0, 10.0);
    let l_v: Vec<f64> = l_wl.iter().map(|x| 2.0 * x).collect();
    sequence(&mut s, "linear SPD 2*nm, 400-600 nm at 10 nm (band outside range is null)", &[(0, l_wl), (1, l_v)], &spd_calls());
    sequence(&mut s, "invalid SPD (wavelengths not increasing)", &[(0, vec![500.0, 450.0, 460.0]), (1, vec![1.0, 1.0, 1.0])], &spd_calls());
    sequence(&mut s, "repeatability 2,4,4,4,5,5,7,9", &[(2, vec![2.0, 4.0, 4.0, 4.0, 5.0, 5.0, 7.0, 9.0])], &stats_calls());
    let mut big = vec![10_000_000.2];
    for _ in 0..500 {
        big.push(10_000_000.1);
        big.push(10_000_000.3);
    }
    sequence(&mut s, "repeatability 1001 values around 10000000.2", &[(2, big)], &stats_calls());
    sequence(&mut s, "repeatability single value", &[(2, vec![3.0])], &stats_calls());
    let xs = vec![5.0, 10.0, 20.0, 30.0, 50.0];
    let ys: Vec<f64> = xs.iter().map(|x: &f64| 1000.0 * x.powf(-1.37)).collect();
    sequence(&mut s, "power-law fit of exact y = 1000 x^-1.37", &[(2, xs), (3, ys)], &[
        ("logLogFit", vec![0.0], |a| vlp_loglog_fit(a[0] as u32)),
        ("logLogFit", vec![1.0], |a| vlp_loglog_fit(a[0] as u32)),
        ("logLogFit", vec![2.0], |a| vlp_loglog_fit(a[0] as u32)),
    ]);
    let wl: Vec<(&str, Vec<f64>, fn(&[f64]) -> f64)> = vec![
        ("feasWavelength", vec![1.0, 620.0, 640.0, 1.0], |a| vlp_feas_wavelength(a[0] as u32, a[1], a[2], a[3] as u32) as f64),
        ("feasWavelength", vec![1.0, 655.0, 665.0, 1.0], |a| vlp_feas_wavelength(a[0] as u32, a[1], a[2], a[3] as u32) as f64),
        ("feasWavelength", vec![1.0, 620.0, 640.0, 2.0], |a| vlp_feas_wavelength(a[0] as u32, a[1], a[2], a[3] as u32) as f64),
        ("feasWavelength", vec![1.0, 305.0, 315.0, 1.0], |a| vlp_feas_wavelength(a[0] as u32, a[1], a[2], a[3] as u32) as f64),
        ("feasWavelength", vec![0.0, 0.0, 0.0, 1.0], |a| vlp_feas_wavelength(a[0] as u32, a[1], a[2], a[3] as u32) as f64),
    ];
    sequence(&mut s, "device peaks 450, 530, 630 nm", &[(2, vec![450.0, 530.0, 630.0])], &wl);
    sequence(&mut s, "no device peaks", &[(2, vec![])], &wl);
    let ov: Vec<(&str, Vec<f64>, fn(&[f64]) -> f64)> = vec![("feasOverall", vec![], |_| vlp_feas_overall() as f64)];
    sequence(&mut s, "overall: all core met", &[(2, vec![1.0, 4.0, 7.0, 8.0]), (3, vec![0.0, 0.0, 0.0, 0.0])], &ov);
    sequence(&mut s, "overall: core met, area not met", &[(2, vec![1.0, 4.0, 7.0, 9.0]), (3, vec![0.0, 0.0, 0.0, 1.0])], &ov);
    sequence(&mut s, "overall: irradiance not met", &[(2, vec![1.0, 4.0, 7.0, 8.0]), (3, vec![0.0, 1.0, 0.0, 1.0])], &ov);
    sequence(&mut s, "overall: wavelength not physical", &[(2, vec![1.0, 4.0]), (3, vec![2.0, 3.0])], &ov);
    sequence(&mut s, "overall: device unavailable", &[(2, vec![1.0, 4.0, 7.0]), (3, vec![3.0, 3.0, 0.0])], &ov);
    sequence(&mut s, "overall: no amount reported", &[(2, vec![1.0, 7.0]), (3, vec![0.0, 0.0])], &ov);
    sequence(&mut s, "overall: mismatched lengths", &[(2, vec![1.0, 4.0]), (3, vec![0.0])], &ov);
    // v0.6.0 Lux Meter session: the calls run in order on one meter.
    let lux: Vec<(&str, Vec<f64>, fn(&[f64]) -> f64)> = vec![
        ("luxClear", vec![], |_| vlp_lux_clear() as f64),
        ("luxGet", vec![7.0, 0.0], |a| vlp_lux_get(a[0] as u32, a[1])),
        ("luxReading", vec![0.0, 50.0], |a| vlp_lux_reading(a[0], a[1]) as f64),
        ("luxGet", vec![5.0, 0.0], |a| vlp_lux_get(a[0] as u32, a[1])),
        ("luxStart", vec![], |_| vlp_lux_start() as f64),
        ("luxReading", vec![0.0, 100.0], |a| vlp_lux_reading(a[0], a[1]) as f64),
        ("luxReading", vec![30.0, 400.0], |a| vlp_lux_reading(a[0], a[1]) as f64),
        ("luxReading", vec![31.0, -5.0], |a| vlp_lux_reading(a[0], a[1]) as f64),
        ("luxGet", vec![7.0, 40.0], |a| vlp_lux_get(a[0] as u32, a[1])),
        ("luxGet", vec![8.0, 40.0], |a| vlp_lux_get(a[0] as u32, a[1])),
        ("luxStop", vec![40.0], |a| vlp_lux_stop(a[0]) as f64),
        ("luxGet", vec![0.0, 50.0], |a| vlp_lux_get(a[0] as u32, a[1])),
        ("luxGet", vec![2.0, 50.0], |a| vlp_lux_get(a[0] as u32, a[1])),
        ("luxGet", vec![3.0, 50.0], |a| vlp_lux_get(a[0] as u32, a[1])),
        ("luxGet", vec![4.0, 50.0], |a| vlp_lux_get(a[0] as u32, a[1])),
        ("luxGet", vec![5.0, 50.0], |a| vlp_lux_get(a[0] as u32, a[1])),
        ("luxGet", vec![6.0, 50.0], |a| vlp_lux_get(a[0] as u32, a[1])),
        ("luxGet", vec![7.0, 50.0], |a| vlp_lux_get(a[0] as u32, a[1])),
        ("luxGet", vec![8.0, 50.0], |a| vlp_lux_get(a[0] as u32, a[1])),
        ("luxStart", vec![], |_| vlp_lux_start() as f64),
        ("luxReading", vec![100.0, 0.0], |a| vlp_lux_reading(a[0], a[1]) as f64),
        ("luxGet", vec![7.0, 110.0], |a| vlp_lux_get(a[0] as u32, a[1])),
        ("luxReset", vec![110.0], |a| vlp_lux_reset(a[0]) as f64),
        ("luxGet", vec![5.0, 120.0], |a| vlp_lux_get(a[0] as u32, a[1])),
        ("luxGet", vec![6.0, 120.0], |a| vlp_lux_get(a[0] as u32, a[1])),
        ("luxGet", vec![9.0, 120.0], |a| vlp_lux_get(a[0] as u32, a[1])),
        ("luxClear", vec![], |_| vlp_lux_clear() as f64),
    ];
    sequence(&mut s, "Lux Meter session: 100 lx 30 s, 400 lx 10 s, stop, restart at 0 lx, reset", &[], &lux);
    s
}

pub fn vlp_core_golden() -> String {
    let mut c = Vec::new();
    let intensities = [0.0, 0.05, 0.3, 0.5, 0.7, 1.0];
    for m in 1..=6u32 {
        let d = [vlp_mode_default(m, 0), vlp_mode_default(m, 1), vlp_mode_default(m, 2)];
        for i in intensities {
            case(&mut c, "modeColor", &[m as f64, d[0], d[1], d[2], i], vlp_mode_color(m, d[0], d[1], d[2], i) as f64);
        }
        for p in [[255.0, 255.0, 255.0], [17.0, 200.0, 99.0], [3000.0, 0.0, 0.0], [-5.0, 400.0, 128.0]] {
            case(&mut c, "modeColor", &[m as f64, p[0], p[1], p[2], 0.6], vlp_mode_color(m, p[0], p[1], p[2], 0.6) as f64);
        }
        for idx in 0..3u32 {
            case(&mut c, "modeDefault", &[m as f64, idx as f64], vlp_mode_default(m, idx));
            case(&mut c, "modeMin", &[m as f64, idx as f64], vlp_mode_min(m, idx));
            case(&mut c, "modeMax", &[m as f64, idx as f64], vlp_mode_max(m, idx));
            case(&mut c, "modeClamp", &[m as f64, idx as f64, 9000.0], vlp_mode_clamp(m, idx, 9000.0));
        }
        case(&mut c, "modeExperimental", &[m as f64], vlp_mode_experimental(m) as f64);
    }
    for k in [1700.0, 2700.0, 3500.0, 4000.0, 5000.0, 5600.0, 6500.0, 10000.0] {
        for i in [0.3, 1.0] {
            case(&mut c, "cctToRgb", &[k, i], vlp_cct_to_rgb(k, i) as f64);
        }
    }
    for prof in 0..3u32 {
        for p in [0.0, 0.1, 0.25, 0.5, 0.75, 0.9, 1.0] {
            case(&mut c, "sunriseColor", &[p, 0.0, 0.5, 5000.0, prof as f64], vlp_sunrise_color(p, 0.0, 0.5, 5000.0, prof) as f64);
            case(&mut c, "sunriseIntensity", &[p, 0.05, 0.7, prof as f64], vlp_sunrise_intensity(p, 0.05, 0.7, prof));
        }
    }
    for p in [0.0, 0.33, 1.0] {
        case(&mut c, "sunriseCct", &[p, 6500.0], vlp_sunrise_cct(p, 6500.0));
    }
    for t in 1..=7u32 {
        for i in [0.1, 0.5, 1.0] {
            case(&mut c, "measureColor", &[t as f64, 40.0, 180.0, 255.0, i], vlp_measure_color(t, 40.0, 180.0, 255.0, i) as f64);
        }
    }
    for (a, b, t) in [(0xff0000u32, 0x0000ffu32, 0.5), (0x000000, 0xffffff, 0.25), (0xff6e00, 0xffffff, 0.8)] {
        case(&mut c, "mix", &[a as f64, b as f64, t], vlp_mix(a, b, t) as f64);
    }
    for (col, k) in [(0xffffffu32, 0.5), (0xff6e00, 0.3), (0x00ff00, 0.0)] {
        case(&mut c, "scale", &[col as f64, k], vlp_scale(col, k) as f64);
    }
    for col in [0xffffffu32, 0xff0000, 0x00ff00, 0x0000ff, 0x808080] {
        case(&mut c, "relativeLuminance", &[col as f64], vlp_relative_luminance(col));
    }
    case(&mut c, "energyDensity", &[10.0, 600.0], vlp_energy_density(10.0, 600.0));
    for (s, h) in [(-1, 0.0), (0, 0.1), (2, 0.5), (3, 0.0), (1, 1.0)] {
        case(&mut c, "thermalAction", &[s as f64, h], vlp_thermal_action(s, h) as f64);
    }
    for v in [-1.0, 0.0, 0.25, 1.0, 3.0] {
        case(&mut c, "clampHwBrightness", &[v], vlp_clamp_hw_brightness(v));
    }
    // v0.3.0 scalar functions.
    for (p, nu) in [(0.975, 1.0), (0.975, 4.0), (0.975, 9.0), (0.975, 29.0), (0.95, 12.0), (0.025, 7.0)] {
        case(&mut c, "tQuantile", &[p, nu], vlp_t_quantile(p, nu));
    }
    for (a, ua, b, ub) in [(120.0, 3.0, 100.0, 4.0), (0.5, 0.01, 2.0, 0.05), (1.0, -1.0, 2.0, 0.1), (3.0, 0.1, 0.0, 0.1)] {
        for w in 0..5u32 {
            case(&mut c, "compare", &[w as f64, a, ua, b, ub], vlp_compare(w, a, ua, b, ub));
        }
    }
    for calc in 0..=9u32 {
        for f in [0u32, 0x20, 0x60, 0x460, 0x7, 0x6, 0x17, 0x13, 0x0f, 0x20f, 0x38d, 0x30d, 0x800, 0x2000, 0x3000, 0x3fff] {
            case(&mut c, "calcStatus", &[calc as f64, f as f64], vlp_calc_status(calc, f) as f64);
        }
    }
    for g in 0..=11u32 {
        case(&mut c, "asGain", &[g as f64], vlp_as_gain(g));
    }
    for (at, st) in [(29u32, 599u32), (0, 0), (100, 999), (255, 65534), (256, 1)] {
        case(&mut c, "asIntegrationMs", &[at as f64, st as f64], vlp_as_integration_ms(at, st));
        case(&mut c, "asFullScale", &[at as f64, st as f64], vlp_as_full_scale(at, st));
        case(&mut c, "asSaturated", &[18000.0, at as f64, st as f64], vlp_as_saturated(18000.0, at, st) as f64);
    }
    for (r, d) in [(1250.0, 50.0), (40.0, 50.0), (0.0, 0.0), (-1.0, 0.0)] {
        case(&mut c, "asDarkCorrected", &[r, d], vlp_as_dark_corrected(r, d));
    }
    for (x, g) in [(1200.0, 4u32), (2400.0, 5), (-10.0, 0), (5.0, 11)] {
        case(&mut c, "asBasicCounts", &[x, g as f64, 29.0, 599.0], vlp_as_basic_counts(x, g, 29, 599));
    }
    case(&mut c, "melEdiFromDer", &[0.5, 300.0], vlp_mel_edi_from_der(0.5, 300.0));
    case(&mut c, "melEdiFromDer", &[0.5, -1.0], vlp_mel_edi_from_der(0.5, -1.0));
    for rgb in [[1.0, 1.0, 1.0], [0.0, 0.0, 1.0], [0.0, 1.0, 0.0], [1.0, 0.0, 0.0], [1.0, 0.55, 0.1], [0.0, 0.0, 0.0], [1.5, 0.0, 0.0]] {
        for w in 0..4u32 {
            case(&mut c, "estDisplayDer", &[rgb[0], rgb[1], rgb[2], w as f64], vlp_est_display_der(rgb[0], rgb[1], rgb[2], w));
        }
    }
    case(&mut c, "wM2ToMwCm2", &[55.0], vlp_w_m2_to_mw_cm2(55.0));
    case(&mut c, "secondsForEnergyDensity", &[10.0, 0.6], vlp_seconds_for_energy_density(10.0, 0.6));
    case(&mut c, "energyDensity", &[2.5, 1200.0], vlp_energy_density(2.5, 1200.0));
    case(&mut c, "cieTables", &[], vlp_cie_tables() as f64);
    case(&mut c, "defaultIntensity", &[], vlp_default_intensity());
    case(&mut c, "durationMinMs", &[], vlp_duration_min_ms());
    case(&mut c, "durationMaxMs", &[], vlp_duration_max_ms());
    case(&mut c, "version", &[], vlp_version() as f64);
    // v0.4.0 feasibility. Requirement and device statuses cover every code.
    for kind in 0..=11u32 {
        case(&mut c, "feasRole", &[kind as f64], vlp_feas_role(kind) as f64);
        for req in 0..=2u32 {
            for dev in 0..=3u32 {
                for (lo, hi, dlo, dhi) in [(5.0, 10.0, 0.5, 6.0), (5.0, 10.0, 0.0, 2.0), (10.0, 10.0, 10.4, 10.4), (600.0, 600.0, 0.0, 0.0), (0.0, 20.0, 25.0, 30.0), (12.0, 4.0, 1.0, 1.0)] {
                    let a = [kind as f64, req as f64, lo, hi, dev as f64, dlo, dhi];
                    case(&mut c, "feasParam", &a, vlp_feas_param(kind, req, lo, hi, dev, dlo, dhi) as f64);
                }
            }
        }
    }
    for req in 0..=2u32 {
        for irr in 0..=8u32 {
            for dur in [0u32, 1, 5, 6] {
                case(&mut c, "feasEnergy", &[req as f64, irr as f64, dur as f64], vlp_feas_energy(req, irr, dur) as f64);
            }
        }
    }
    for (lo, hi) in [(280.0, 315.0), (380.0, 410.0), (620.0, 640.0), (749.0, 760.0), (750.0, 1400.0), (500.0, 400.0)] {
        case(&mut c, "feasEmitted", &[lo, hi], vlp_feas_emitted(lo, hi) as f64);
    }
    // v0.6.0 Lux Meter: pure functions.
    for (y, e, iso, k) in [(1.0, 0.01, 100.0, 4500.0), (0.18, 1.0 / 120.0, 100.0, 4500.0), (0.5, 0.0, 100.0, 4500.0), (0.3, 0.02, 0.0, 4500.0), (-0.1, 0.01, 100.0, 4500.0), (0.25, 0.004, 400.0, 6750.0)] {
        case(&mut c, "luxCamera", &[y, e, iso, k], vlp_lux_camera(y, e, iso, k));
    }
    for (k, est, r) in [(4500.0, 300.0, 450.0), (4500.0, 0.0, 450.0), (4500.0, 300.0, -1.0), (6750.0, 1210.0, 1000.0)] {
        case(&mut c, "luxCalibrate", &[k, est, r], vlp_lux_calibrate(k, est, r));
    }
    for f in [0.0, 0.009, 0.01, 1.0, 1.25, 100.0, 100.01] {
        case(&mut c, "luxFactorValid", &[f], vlp_lux_factor_valid(f) as f64);
        case(&mut c, "luxApplyFactor", &[341.0, f], vlp_lux_apply_factor(341.0, f));
    }
    for i in 0..=8u32 {
        case(&mut c, "luxIntervalMs", &[i as f64], vlp_lux_interval_ms(i));
    }
    case(&mut c, "luxCameraDefault", &[], vlp_lux_camera_default());
    let seqs = vlp_core_sequences();
    format!("{{\n  \"about\": \"Golden values from the Rust core. The WASM and Android JNI builds must return exactly these (null means NaN: the calculation is unavailable). Sequences fill the data buffers first. Regenerate with: cargo run --manifest-path core/Cargo.toml --example golden > tests/golden/core-golden.json\",\n  \"cases\": [\n{}\n  ],\n  \"sequences\": [\n{}\n  ]\n}}\n", c.join(",\n"), seqs.join(",\n"))
}
