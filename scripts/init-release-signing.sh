#!/usr/bin/env bash
# Provision a permanent, dedicated Eskerra Go release keystore outside the repository.
# Idempotent: refuses to overwrite an existing keystore or signing.properties.
# Never prints passwords or secrets to stdout/stderr.
set -euo pipefail

SIGNING_DIR="${ESKERRA_RELEASE_SIGNING_DIR:-${XDG_CONFIG_HOME:-$HOME/.config}/eskerra-go/signing}"
KEYSTORE="$SIGNING_DIR/eskerra-go-release.jks"
PROPS="$SIGNING_DIR/signing.properties"
ALIAS="eskerra-go-release"

if [[ -e "$KEYSTORE" || -e "$PROPS" ]]; then
  echo "init-release-signing: signing files already exist in $SIGNING_DIR; refusing to overwrite." >&2
  exit 1
fi

if ! command -v keytool >/dev/null 2>&1 || ! command -v openssl >/dev/null 2>&1; then
  echo "init-release-signing: keytool (JDK 17+) and openssl are required." >&2
  exit 1
fi

umask 077
mkdir -p "$SIGNING_DIR"
chmod 700 "$SIGNING_DIR"

PW="$(openssl rand -base64 32 | tr -d '\n/+=')"

keytool -genkeypair \
  -keystore "$KEYSTORE" \
  -storetype PKCS12 \
  -alias "$ALIAS" \
  -keyalg RSA \
  -keysize 4096 \
  -validity 10000 \
  -dname "CN=Eskerra Go Release, O=Eskerra" \
  -storepass "$PW" \
  -keypass "$PW" >/dev/null 2>&1
chmod 600 "$KEYSTORE"

cat > "$PROPS" <<EOF
storeFile=$KEYSTORE
storePassword=$PW
keyAlias=$ALIAS
keyPassword=$PW
EOF
chmod 600 "$PROPS"

echo "Created permanent release keystore in $SIGNING_DIR"
echo "Public certificate fingerprint (safe for assetlinks.json):"
keytool -list -v -keystore "$KEYSTORE" -alias "$ALIAS" -storepass "$PW" 2>/dev/null \
  | grep -E "Owner:|Valid from:|SHA256:"
unset PW
echo "Back up both files in $SIGNING_DIR to your password manager (see specs/architecture/release-signing.md)."
