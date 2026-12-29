#!/bin/sh
# Makes sqlite3.c and sqlite3.h, the source of SQLCipher for Apple targets, from Zetetic's tagged release (ADR-006). Nothing in a build runs
# this: the two files lie in the repository, and the Gradle task that compiles them checks them against SHA256SUMS.
#
#   update.sh            makes them again and fails when anything differs from SHA256SUMS
#   update.sh 4.23.0     takes another version and writes SHA256SUMS anew; then change `sqlcipher` in gradle/libs.versions.toml to the
#                        same version, and read the CHANGELOG of the release for new build flags
#
# Needs curl, make and the clang of Xcode. The steps are those of SQLCipher's README ("make sqlite3.c").
set -eu

here=$(cd "$(dirname "$0")" && pwd)
version=${1:-$(cat "$here/VERSION")}
archive="sqlcipher-$version.tar.gz"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT

curl --fail --silent --show-error --location --output "$work/$archive" \
    "https://github.com/sqlcipher/sqlcipher/archive/refs/tags/v$version.tar.gz"
# The archive is checked before anything of it runs.
if [ $# -eq 0 ]; then
    (cd "$work" && grep " $archive\$" "$here/SHA256SUMS" | shasum -a 256 --check -)
fi

tar -xzf "$work/$archive" -C "$work"
(
    cd "$work/sqlcipher-$version"
    # These flags only let `configure` pass its checks. What the library is compiled with is in core/database/build.gradle.kts.
    ./configure --with-tempstore=yes \
        CFLAGS="-DSQLITE_HAS_CODEC -DSQLCIPHER_CRYPTO_CC -DSQLITE_EXTRA_INIT=sqlcipher_extra_init -DSQLITE_EXTRA_SHUTDOWN=sqlcipher_extra_shutdown" \
        LDFLAGS="-framework Security -framework CoreFoundation" > /dev/null
    make sqlite3.c > /dev/null
    cp sqlite3.c sqlite3.h LICENSE.md "$work/"
)

(cd "$work" && shasum -a 256 "$archive" sqlite3.c sqlite3.h LICENSE.md) > "$work/SHA256SUMS"
if [ $# -eq 0 ]; then
    diff "$here/SHA256SUMS" "$work/SHA256SUMS"
else
    cp "$work/SHA256SUMS" "$here/"
    printf '%s\n' "$version" > "$here/VERSION"
fi
cp "$work/sqlite3.c" "$work/sqlite3.h" "$work/LICENSE.md" "$here/"
echo "SQLCipher $version: sqlite3.c and sqlite3.h are as SHA256SUMS says"
