#!/usr/bin/env bash
# Build a signed release APK into dist/ and print the gh command to publish it (Mac/Linux twin of release.ps1).
# Usage: tools/release.sh <version> "<notes>"
set -euo pipefail
[ $# -eq 2 ] || { echo "usage: $0 <version> \"<notes>\"" >&2; exit 2; }
version=$1
notes=$2
export JAVA_HOME=${JAVA_HOME:-/opt/homebrew/opt/openjdk@17}
cd "$(dirname "$0")/.."

./gradlew :app:assembleRelease "-PappVersion=$version"

src=app/build/outputs/apk/release/app-release.apk
[ -f "$src" ] || { echo "Signed release APK not found (is signing configured in ~/.gradle/gradle.properties?): $src" >&2; exit 1; }
mkdir -p dist
dst="dist/anime-seven-$version.apk"
cp -f "$src" "$dst"
echo "APK: $dst"
echo
echo "Publish with (not run):"
printf 'gh release create v%s %s --repo panuwat-oat/anime-seven-app --title "v%s" --notes %q\n' "$version" "$dst" "$version" "$notes"
