#!/bin/sh
# Detect-only audit: reports silent-failure patterns, never modifies app code.
# Exit 1 iff any FAIL (bridge contract break, missing asset, JS syntax error).
set -eu
cd "$(dirname "$0")/.."
exec python3 tools/audit.py "$@"
