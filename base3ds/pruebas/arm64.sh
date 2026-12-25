#!/bin/bash
# APK solo para teléfonos de 64 bits: el mismo ya compilado, sin las otras arquitecturas.
set -eu
APP=$(find base/lemuroid-app/build/outputs/apk/freeBundle/debug -name '*.apk' | head -1)
HERRAMIENTAS=$(ls -d "$ANDROID_HOME"/build-tools/* | sort -V | tail -1)
mkdir -p entrega
cp "$APP" sinfirmar.apk
zip -q -d sinfirmar.apk 'lib/x86/*' 'lib/x86_64/*' 'lib/armeabi-v7a/*'
"$HERRAMIENTAS/zipalign" -p -f 4 sinfirmar.apk entrega/RetroPortatil.apk
"$HERRAMIENTAS/apksigner" sign --ks base/debug.keystore --ks-pass pass:android --key-pass pass:android entrega/RetroPortatil.apk
# Misma firma que la versión probada: así se instala encima sin perder partidas.
huella() { "$HERRAMIENTAS/apksigner" verify --print-certs "$1" | grep 'SHA-256' | head -1; }
[ "$(huella "$APP")" = "$(huella entrega/RetroPortatil.apk)" ]
echo "TAMAÑO $(stat -c %s entrega/RetroPortatil.apk)"
unzip -l entrega/RetroPortatil.apk | sort -k1 -n -r | head -30
