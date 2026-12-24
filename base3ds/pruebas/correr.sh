#!/bin/bash
# Se ejecuta con el Android simulado ya encendido.
set -u
PAQUETE=com.swordfish.lemuroid.debug
SALIDAS=base/lemuroid-app/build/outputs/apk
find "$SALIDAS" -name '*.apk' -exec ls -l {} \;
APP=$(find "$SALIDAS/freeBundle/debug" -name '*.apk' | head -1)
PRUEBA=$(find "$SALIDAS/androidTest" -name '*.apk' | head -1)
adb install -g -t "$APP" || exit 1
adb install -g -t "$PRUEBA" || exit 1
adb logcat -c
adb shell am instrument -w -r $PAQUETE.test/androidx.test.runner.AndroidJUnitRunner | tee resultado.txt

mkdir -p capturas
adb pull /sdcard/Android/data/$PAQUETE/files/capturas/. capturas/
for f in capturas/*.png; do
  [ -f "$f" ] || continue
  echo "CAPTURA-INICIO $(basename "$f" .png)"
  convert "$f" -resize 360x -quality 55 jpg:- | base64 -w 3000
  echo "CAPTURA-FIN"
done

if ! grep -q '^OK (' resultado.txt; then
  echo "--- errores del sistema ---"
  adb logcat -d | grep -E -A40 'FATAL EXCEPTION|AndroidRuntime|Fatal signal' | head -200
  exit 1
fi
