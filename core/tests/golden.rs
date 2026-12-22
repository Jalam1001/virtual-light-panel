//! The committed golden file must match what the core produces now.
use std::process::Command;

#[test]
fn golden_file_is_current() {
    let out = Command::new(env!("CARGO"))
        .args(["run", "-q", "--example", "golden"])
        .current_dir(env!("CARGO_MANIFEST_DIR"))
        .output()
        .expect("run golden example");
    assert!(out.status.success());
    let now = String::from_utf8(out.stdout).unwrap();
    let path = concat!(env!("CARGO_MANIFEST_DIR"), "/../tests/golden/core-golden.json");
    let committed = std::fs::read_to_string(path).expect("tests/golden/core-golden.json");
    assert!(now == committed, "golden file is stale: regenerate it");
}
