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
    assert!(v.is_finite(), "golden values must be finite");
    let s = format!("{v:?}");
    s
}

fn case(out: &mut Vec<String>, f: &str, args: &[f64], r: f64) {
    let a: Vec<String> = args.iter().map(|v| num(*v)).collect();
    out.push(format!("    {{\"f\": \"{f}\", \"a\": [{}], \"r\": {}}}", a.join(", "), num(r)));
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
    case(&mut c, "defaultIntensity", &[], vlp_default_intensity());
    case(&mut c, "durationMinMs", &[], vlp_duration_min_ms());
    case(&mut c, "durationMaxMs", &[], vlp_duration_max_ms());
    case(&mut c, "version", &[], vlp_version() as f64);
    format!("{{\n  \"about\": \"Golden values from the Rust core. The WASM and Android JNI builds must return exactly these. Regenerate with: cargo run --manifest-path core/Cargo.toml --example golden > tests/golden/core-golden.json\",\n  \"cases\": [\n{}\n  ]\n}}\n", c.join(",\n"))
}
