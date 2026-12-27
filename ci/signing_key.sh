#!/usr/bin/env bash
# Fetches the signing key from its draft release, or creates both on the very first run.
set -euo pipefail
dir="$1"
name="Signing key: keep as draft"
repo="$GITHUB_REPOSITORY"
id=$(gh api "repos/$repo/releases" --paginate --jq ".[] | select(.draft and .name == \"$name\") | .id" | head -1)
fetch() {
  local asset
  asset=$(gh api "repos/$repo/releases/$id/assets" --jq ".[] | select(.name == \"$1\") | .id")
  [ -n "$asset" ] || { echo "The draft release has no $1"; exit 1; }
  gh api -H "Accept: application/octet-stream" "repos/$repo/releases/assets/$asset" > "$dir/$1"
}
if [ -n "$id" ]; then
  fetch phonoscope.jks
  fetch phonoscope.pass
else
  echo "First run: making the signing key"
  openssl rand -hex 24 | tr -d '\n' > "$dir/phonoscope.pass"
  keytool -genkeypair -keystore "$dir/phonoscope.jks" -storetype PKCS12 -alias phonoscope -keyalg RSA -keysize 4096 \
    -validity 20000 -dname "CN=Phonoscope" -storepass "$(cat "$dir/phonoscope.pass")" 2>/dev/null
  gh release create signing-key --draft --title "$name" \
    --notes "The app's signing key. Only people with write access can see this draft. Do not publish or delete it: without this key, new versions cannot install over old ones." \
    "$dir/phonoscope.jks" "$dir/phonoscope.pass"
fi
echo "::add-mask::$(cat "$dir/phonoscope.pass")"
