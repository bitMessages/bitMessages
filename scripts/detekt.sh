#!/usr/bin/env bash
# Code quality: detekt with config/detekt/detekt.yml. Fails on a finding that is not in config/detekt/baseline.xml.
#
#   scripts/detekt.sh              checks the code
#   scripts/detekt.sh --baseline   writes the baseline again: after old findings are gone, or for a new version.
#                                  Never to get a new finding through.
#
# 2.0 is still an alpha, but the last stable version (1.23.8) cannot read Kotlin 2.5.
set -euo pipefail

VERSION=2.0.0-alpha.8
SHA256=ccd64e300167dea08270c51b67d5aee0cf1d5f89b1be9f03da8a9dfd4f7dcc4c

root="$(cd "$(dirname "$0")/.." && pwd)"
source "$root/scripts/kotlin-tool.sh"
cd "$root"

options=()
if [ "${1:-}" = "--baseline" ]; then options+=(--create-baseline); fi

jar="$(kotlin_tool "detekt-$VERSION.jar" \
    "https://github.com/detekt/detekt/releases/download/v$VERSION/detekt-cli-$VERSION-all.jar" "$SHA256")"
kotlin_tool_java -jar "$jar" \
    --input app:build-logic:core:feature:shared \
    --excludes '**/build/**' \
    --analysis-mode=light \
    --parallel \
    --build-upon-default-config \
    --config config/detekt/detekt.yml \
    --baseline config/detekt/baseline.xml \
    ${options[@]+"${options[@]}"}
