#!/usr/bin/env bash
# Signs the two release APKs, checks them, and writes the text of the release. For .github/workflows/release.yml.
#   release.sh version                    the version that app and watch agree on
#   release.sh sign <in> <out> <key>      <in> holds app-release-unsigned.apk and wear-release-unsigned.apk
set -euo pipefail
cd "$(dirname "$0")/.."
# Of the key that signed 1.0.0. Android only installs an update whose certificate is the same.
CERT=126dca49cc7c189ebe09f9d6667fc1c390b0a7f60f9685f5a8d46f7cf65f3819
die() { echo "::error::$*" >&2; exit 1; }
field() { sed -nE "s/^ *$2 = \"?([^\"]+)\"?$/\1/p" "$1/build.gradle.kts"; }

VERSION=$(field app versionName)
CODE=$(field app versionCode)
[[ $VERSION =~ ^[0-9]+(\.[0-9]+)+$ && $CODE =~ ^[0-9]+$ ]] || die "no version can be read from app/build.gradle.kts"
[ "$(field wear versionName) $(field wear versionCode)" = "$VERSION $CODE" ] || die "the phone app and the watch app have different versions"
NEWS=fastlane/metadata/android/en-US/changelogs/$CODE.txt
[ -s "$NEWS" ] || die "$NEWS is missing: it says what is new"

case ${1:-} in
  version) echo "$VERSION" ;;
  sign)
    IN=$2 OUT=$3 KEY=$4
    TOOLS=$(find "$ANDROID_HOME/build-tools" -mindepth 1 -maxdepth 1 | sort -V | tail -n 1)
    mkdir -p "$OUT"
    for part in app wear; do
      name=material-radar-$VERSION.apk
      [ $part = wear ] && name=material-radar-wear-$VERSION.apk
      # The password is the one of every debug key. What must stay secret is the file.
      "$TOOLS/apksigner" sign --ks "$KEY" --ks-pass pass:android --out "$OUT/$name" "$IN/$part-release-unsigned.apk" ||
        die "signing failed: is the secret RELEASE_KEY the whole text of the key?"
      rm -f "$OUT/$name.idsig"
      found=$("$TOOLS/apksigner" verify --print-certs "$OUT/$name" | sed -nE 's/.*certificate SHA-256 digest: ([0-9a-f]{64})$/\1/p' | sort -u)
      [ "$found" = $CERT ] || die "$name is signed with another key, so it could not be installed over older versions"
      badge=$("$TOOLS/aapt2" dump badging "$OUT/$name" | sed -n 1p)
      [[ $badge == *"versionCode='$CODE' versionName='$VERSION'"* ]] || die "$name is not version $VERSION: $badge"
    done
    cat "$NEWS" - >"$OUT/notes.md" <<END

**To install on a phone** (Android 8.0 or later): download \`material-radar-$VERSION.apk\` below, open it, and allow the browser to install apps if Android asks. It installs over older versions and keeps places and settings.

**To install on a watch** (Wear OS 3 or later): switch on ADB debugging and wireless debugging in the watch's developer options, choose "Pair new device" there, and on a computer in the same Wi-Fi run

\`\`\`
adb pair <address and port shown for pairing>
adb connect <address and port under Wireless debugging>
adb install material-radar-wear-$VERSION.apk
\`\`\`

No ads, accounts or tracking. This app is no replacement for the emergency alerts of your phone: its warnings can come late, or not at all.
END
    echo "both APKs of $VERSION ($CODE) are signed"
    ;;
  *) die "release.sh version | sign <in> <out> <key>" ;;
esac
