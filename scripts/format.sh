#!/usr/bin/env bash
# Formats the Kotlin code with ktfmt: Kotlin style, the width from .editorconfig.
#
#   scripts/format.sh                 every Kotlin file of the repository
#   scripts/format.sh a.kt b.kts      only these files
#   scripts/format.sh --check [...]   changes nothing, lists what is not formatted and fails (CI)
#
# A new version: change VERSION and SHA256, run the script, commit the result on its own and add that commit to
# .git-blame-ignore-revs.
set -euo pipefail

VERSION=0.65.1
SHA256=97caf2a7f78fe4d129e96b53d6df238d00540c2fc35cb930a86548ebfeb36da1

root="$(cd "$(dirname "$0")/.." && pwd)"
source "$root/scripts/kotlin-tool.sh"

options=(--kotlinlang-style --enable-editorconfig --quiet)
check=false
if [ "${1:-}" = "--check" ]; then
    check=true
    options+=(--dry-run --set-exit-if-changed)
    shift
fi

args="$(mktemp)"
trap 'rm -f "$args"' EXIT
printf '%s\n' "${options[@]}" > "$args"
if [ $# -gt 0 ]; then
    printf '%s\n' "$@" >> "$args"
else
    # Files that are deleted but not yet committed are still in the index.
    git -C "$root" ls-files --cached --others --exclude-standard -- '*.kt' '*.kts' | sort -u |
        while IFS= read -r file; do
            if [ -f "$root/$file" ]; then echo "$root/$file"; fi
        done >> "$args"
fi

jar="$(kotlin_tool "ktfmt-$VERSION.jar" \
    "https://github.com/Kotlin/ktfmt/releases/download/v$VERSION/ktfmt-$VERSION-with-dependencies.jar" "$SHA256")"
if ! kotlin_tool_java -jar "$jar" "@$args"; then
    if $check; then echo "Not formatted (or not readable), see above. Run scripts/format.sh and commit the result." >&2; fi
    exit 1
fi
