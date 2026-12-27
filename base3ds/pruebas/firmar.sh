#!/bin/bash
# Firma el APK ya probado con la llave privada (llega como secreto y se borra al terminar).
set -eu
HERRAMIENTAS=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
LLAVE=$(mktemp)
trap 'rm -f "$LLAVE"' EXIT
printf '%s' "$LLAVE_BASE64" | tr -d ' \r\n' | base64 -d > "$LLAVE"
mkdir -p firmado
"$HERRAMIENTAS/apksigner" sign --ks "$LLAVE" --ks-pass env:LLAVE_CLAVE --key-pass env:LLAVE_CLAVE \
  --out firmado/RetroPortatil.apk RetroPortatil.apk
"$HERRAMIENTAS/apksigner" verify --print-certs firmado/RetroPortatil.apk | grep 'SHA-256 digest'
