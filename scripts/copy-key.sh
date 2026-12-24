#!/usr/bin/env bash
# Copies Material Radar's signing key to the other apps as their secret RELEASE_KEY, then removes the token it used. For .github/workflows/copy-key.yml.
# The key stays here as it is. Takes RELEASE_KEY (the key in Base64) and COPY_TOKEN (a fine-grained GitHub token that may write secrets) from the environment.
set -euo pipefail
OWNER=L0GIC0L
HOME_REPO=$OWNER/material-radar
# The same as CERT in release.sh.
CERT=126dca49cc7c189ebe09f9d6667fc1c390b0a7f60f9685f5a8d46f7cf65f3819
APPS=(Chances Classy_Calc AndSlice Anduino Emotional_Chess FEundation FileFold Foodie NPP-Tracker Pepperjack Photogram Roulade Viber)
die() { echo "::error::$*"; exit 1; }

[ -n "${RELEASE_KEY:-}" ] || die "The secret RELEASE_KEY is missing in $HOME_REPO. Nothing was copied."
key=$(mktemp)
base64 -di <<<"$RELEASE_KEY" >"$key" || die "RELEASE_KEY is not the Base64 text of the key. Nothing was copied."
list=$(keytool -list -v -keystore "$key" -storepass android 2>/dev/null) || die "RELEASE_KEY cannot be opened. Nothing was copied."
[ "$(grep -c 'Entry type: PrivateKeyEntry' <<<"$list")" = 1 ] || die "RELEASE_KEY does not hold exactly one key. Nothing was copied."
cert=$(sed -n 's/.*SHA256: //p' <<<"$list" | tr -d ': ' | tr A-F a-f | sort -u)
[ "$cert" = "$CERT" ] || die "RELEASE_KEY is not the key that signed Material Radar. Nothing was copied."
echo "::notice::RELEASE_KEY is the key that signed Material Radar."

COPY_TOKEN=$(tr -d '[:space:]' <<<"${COPY_TOKEN:-}")
[ -n "$COPY_TOKEN" ] || die "The secret COPY_TOKEN is missing in $HOME_REPO. Nothing was copied."
export GH_TOKEN=$COPY_TOKEN
failed=()
for app in "${APPS[@]}"; do
  if printf %s "$RELEASE_KEY" | gh secret set RELEASE_KEY --repo "$OWNER/$app"; then
    echo "$app: done"
  else
    failed+=("$app")
  fi
done
[ ${#failed[@]} = 0 ] || die "Not copied to: ${failed[*]}. Does the token cover these repositories, with Secrets set to read and write?"

# Only the token goes. RELEASE_KEY stays: Material Radar's releases need it.
gh secret delete COPY_TOKEN --repo "$HOME_REPO"
unset GH_TOKEN
printf '{"credentials":["%s"]}' "$COPY_TOKEN" |
  curl -fsS -o /dev/null -X POST -H "Accept: application/vnd.github+json" --data-binary @- https://api.github.com/credentials/revoke ||
  echo "::warning::The token could not be revoked. It runs out by itself after a day."
echo "::notice::All ${#APPS[@]} apps have the key. The token is gone."
