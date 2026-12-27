#!/bin/sh
# Single verification runner for OSIRIS browser.
# Runs static audit, Kotlin unit tests, Detekt, Android Lint, debug APK build,
# and Rust tests. Pass --device to also run the live CDP WebView smoke test.
#
# Usage:
#   sh tools/verify.sh
#   sh tools/verify.sh --device [--serial <adb-serial>]
set -eu
cd "$(dirname "$0")/.."

echo "== [1/4] tools/audit.sh =="
sh tools/audit.sh

echo ""
echo "== [2/4] Gradle: testDebugUnitTest detekt lintDebug assembleDebug =="
./gradlew testDebugUnitTest detekt lintDebug assembleDebug

echo ""
echo "== [3/4] Rust: cargo test --release =="
if command -v cargo >/dev/null 2>&1; then
    cargo test --release --manifest-path rust/adblock-jni/Cargo.toml
else
    echo "cargo not found; skipping Rust tests"
fi

echo ""
if [ "${1:-}" = "--device" ]; then
    shift
    echo "== [4/4] Live WebView CDP smoke test =="
    node tools/smoke-webview.mjs "$@"
else
    echo "== [4/4] Device smoke skipped (run with --device to test on phone/emulator) =="
fi

echo ""
echo "VERIFY: OK"
