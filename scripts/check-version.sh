#!/usr/bin/env bash
# The version of the apps is app.version in gradle.properties. Xcode cannot read that file, so MARKETING_VERSION in
# Config.xcconfig repeats it: this fails when the two differ.
#
#   scripts/check-version.sh            the two values are equal (CI)
#   scripts/check-version.sh v1.2.3     the tag names that version too (release)
set -euo pipefail

root="$(cd "$(dirname "$0")/.." && pwd)"
app="$(sed -n 's/^app\.version=//p' "$root/gradle.properties")"
ios="$(sed -n 's/^MARKETING_VERSION=//p' "$root/app/iosApp/Configuration/Config.xcconfig")"

if [ -z "$app" ]; then
    echo "No app.version in gradle.properties." >&2
    exit 1
fi
if [ "$app" != "$ios" ]; then
    echo "app.version is $app in gradle.properties, MARKETING_VERSION is $ios in Config.xcconfig." >&2
    exit 1
fi
if [ $# -gt 0 ] && [ "$1" != "v$app" ]; then
    echo "The tag $1 is not v$app. Change app.version before you make a tag." >&2
    exit 1
fi
echo "Version $app"
