#!/usr/bin/env bash
# Builds the Rust core to WebAssembly and assembles web/ for serving.
set -euo pipefail
ROOT="$(cd "$(dirname "$0")/.." && pwd)"
cargo build --manifest-path "$ROOT/core/Cargo.toml" --release --target wasm32-unknown-unknown
mkdir -p "$ROOT/web/core" "$ROOT/web/data"
cp "$ROOT/core/target/wasm32-unknown-unknown/release/vlp_core.wasm" "$ROOT/web/core/vlp_core.wasm"
node "$ROOT/scripts/build-devices.mjs" "$ROOT/calibration/devices" "$ROOT/web/data/devices.json"
echo "web/ ready: $(wc -c < "$ROOT/web/core/vlp_core.wasm") byte core"
# Shared scientific data (schemas and indexes), identical for web and Android.
rm -rf "$ROOT/web/data/sci" && mkdir -p "$ROOT/web/data/sci"
cp -r "$ROOT/data/schemas" "$ROOT/data/knowledge" "$ROOT/data/templates" "$ROOT/web/data/sci/"
# Synthetic test fixtures (labelled; loaded only when the user asks).
rm -rf "$ROOT/web/data/fixtures" && mkdir -p "$ROOT/web/data/fixtures"
cp "$ROOT/tests/fixtures/synthetic/measurements.synthetic.json" "$ROOT/web/data/fixtures/"
# v0.4.0: SYNTHETIC knowledge dataset and synthetic devices (demo and tests only).
cp "$ROOT/tests/fixtures/knowledge/knowledge.synthetic.json" "$ROOT/tests/fixtures/knowledge/devices.synthetic.json" "$ROOT/web/data/fixtures/"
