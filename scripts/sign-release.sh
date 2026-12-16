#!/usr/bin/env bash
set -euo pipefail
umask 077
for name in PINPOCKET_KEYSTORE_B64 PINPOCKET_STORE_PASSWORD PINPOCKET_KEY_ALIAS PINPOCKET_KEY_PASSWORD PINPOCKET_CERT_SHA256; do
  if [[ -z "${!name:-}" ]]; then
    echo "Missing signing configuration: $name" >&2
    exit 1
  fi
done
expected="$(printf '%s' "$PINPOCKET_CERT_SHA256" | tr -d ':[:space:]' | tr '[:upper:]' '[:lower:]')"
[[ "$expected" =~ ^[0-9a-f]{64}$ ]] || { echo 'Invalid certificate SHA-256.' >&2; exit 1; }
tools="${ANDROID_HOME:-${ANDROID_SDK_ROOT:?Set ANDROID_HOME or ANDROID_SDK_ROOT}}/build-tools/35.0.0"
secret="$(mktemp -d)"
trap 'rm -rf "$secret"' EXIT
printf '%s' "$PINPOCKET_KEYSTORE_B64" | base64 --decode > "$secret/release.p12"
mkdir -p out
"$tools/zipalign" -P 16 -f 4 app/build/outputs/apk/release/app-release-unsigned.apk "$secret/aligned.apk"
"$tools/apksigner" sign --ks "$secret/release.p12" --ks-type PKCS12 \
  --ks-key-alias "$PINPOCKET_KEY_ALIAS" --ks-pass env:PINPOCKET_STORE_PASSWORD \
  --key-pass env:PINPOCKET_KEY_PASSWORD --v4-signing-enabled false \
  --out "$secret/PinPocket-universal.apk" "$secret/aligned.apk"
actual="$("$tools/apksigner" verify --print-certs "$secret/PinPocket-universal.apk" |
  sed -n 's/^Signer #1 certificate SHA-256 digest: //p')"
[[ "$actual" == "$expected" ]] || { echo 'Release signing certificate mismatch.' >&2; exit 1; }
"$tools/zipalign" -c -P 16 4 "$secret/PinPocket-universal.apk"
"$tools/aapt" dump badging "$secret/PinPocket-universal.apk" | grep -E '^package:|^sdkVersion:'
mv "$secret/PinPocket-universal.apk" out/
(cd out && sha256sum PinPocket-universal.apk > SHA256SUMS)
