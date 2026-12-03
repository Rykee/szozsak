#!/usr/bin/env bash
# Creates the Android app's release signing key and stores it as GitHub Actions secrets for android.yml.
# Run it yourself, once: the passwords are typed into prompts and never shown or written to the repository.
#
#   bash android/create-keystore.sh
#
# Keep the .jks file it creates somewhere safe (a password manager or an offline backup). Every update of
# the sideloaded app must be signed with this key. Google Play keeps its own copy once you enrol in Play
# App Signing, so there a lost key can be replaced.
set -euo pipefail

KEYSTORE="${1:-$HOME/szozsak-release.jks}"
ALIAS="szozsak"
# Prefer the JDK in JAVA_HOME: the keytool first on PATH can be an old Java 8 one.
KEYTOOL=keytool
if [[ -n "${JAVA_HOME:-}" ]]; then
  KEYTOOL="$(cygpath -u "$JAVA_HOME" 2>/dev/null || echo "$JAVA_HOME")/bin/keytool"
fi

if [[ -e "$KEYSTORE" ]]; then
  echo "$KEYSTORE already exists. Pass another path, or delete it first." >&2
  exit 1
fi

read -r -s -p "Keystore password (at least 6 characters): " STORE_PASSWORD; echo
read -r -s -p "Same password again: " AGAIN; echo
[[ "$STORE_PASSWORD" == "$AGAIN" ]] || { echo "The passwords differ." >&2; exit 1; }
(( ${#STORE_PASSWORD} >= 6 )) || { echo "Too short." >&2; exit 1; }
export STORE_PASSWORD

"$KEYTOOL" -genkeypair -keystore "$KEYSTORE" -storetype PKCS12 -alias "$ALIAS" \
  -keyalg RSA -keysize 4096 -validity 10000 \
  -dname "CN=Szozsak" -storepass:env STORE_PASSWORD -keypass:env STORE_PASSWORD

base64 -w0 "$KEYSTORE" | gh secret set ANDROID_KEYSTORE_BASE64
printf '%s' "$STORE_PASSWORD" | gh secret set ANDROID_KEYSTORE_PASSWORD
printf '%s' "$STORE_PASSWORD" | gh secret set ANDROID_KEY_PASSWORD
printf '%s' "$ALIAS" | gh secret set ANDROID_KEY_ALIAS

echo
echo "Created $KEYSTORE and set the four ANDROID_* secrets. Back up the .jks file."
echo "Its SHA-256 fingerprint, which goes into the site's assetlinks.json (it is public):"
"$KEYTOOL" -list -keystore "$KEYSTORE" -alias "$ALIAS" -storepass:env STORE_PASSWORD | grep -i "SHA-256\|SHA256" || \
  "$KEYTOOL" -list -v -keystore "$KEYSTORE" -alias "$ALIAS" -storepass:env STORE_PASSWORD | grep -i "SHA256"
