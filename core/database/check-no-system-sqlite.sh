#!/bin/zsh
# Fails when a program links the system's libsqlite3 (ADR-006): then two SQLite would be in it, and calls that reach the wrong one would find plain
# SQLite, which takes a key without a word and encrypts nothing. For the app or for a single binary:
#   core/database/check-no-system-sqlite.sh <BitMessage.app | binary>
set -euo pipefail
target=${1:?the .app or the binary}
[[ -e "$target" ]] || { echo "no such file: $target"; exit 1 }

checked=0
found=0
while IFS= read -r -d '' file; do
    [[ "$(file -b "$file")" == Mach-O* ]] || continue
    checked=$((checked + 1))
    # Only what the binary itself names. Frameworks of the system load that library for themselves, which is no harm.
    if otool -L "$file" | grep -q "libsqlite3"; then
        echo "links the system's libsqlite3: $file"
        found=1
    fi
done < <(find "$target" -type f -print0)

[[ $checked -gt 0 ]] || { echo "no binary in $target"; exit 1 }
[[ $found -eq 0 ]] || exit 1
echo "$checked binaries, none links libsqlite3"
