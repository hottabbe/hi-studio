#!/usr/bin/env bash
# Local fallback when CI is unavailable. Creates/updates a GitHub release for the
# version currently declared in app/build.gradle.kts. Keystore stays outside the repo.
set -euo pipefail
cd "$(dirname "$0")/.."
source "${HI_STUDIO_KEYSTORE_ENV:-$HOME/.config/hi-studio/keystore.properties}"
export HI_STUDIO_KEYSTORE HI_STUDIO_KEYSTORE_PASSWORD HI_STUDIO_KEY_ALIAS HI_STUDIO_KEY_PASSWORD
version=$(sed -n 's/.*versionName = "\([^"]*\)".*/\1/p' app/build.gradle.kts)
tag="v$version"
./gradlew :app:assembleRelease --console=plain
cp app/build/outputs/apk/release/app-release.apk HI-Studio.apk
gh release view "$tag" >/dev/null 2>&1 && gh release upload "$tag" HI-Studio.apk --clobber \
  || gh release create "$tag" HI-Studio.apk --latest --title "HI Studio $version" --generate-notes
