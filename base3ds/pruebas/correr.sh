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

# Segunda vuelta: teléfono chico (320 x 569 dp) y con la letra grande.
adb shell am force-stop $PAQUETE
adb shell wm size 480x854
adb shell wm density 240
adb shell settings put system font_scale 1.3
adb shell am instrument -w -r -e sufijo -chico -e class retro.PruebasRetro#abreLaAppYArrancaUnJuego \
  $PAQUETE.test/androidx.test.runner.AndroidJUnitRunner | tee resultado-chico.txt
adb shell wm size reset
adb shell wm density reset

mkdir -p capturas
adb pull /sdcard/Download/capturas/. capturas/
for f in capturas/*.png; do
  [ -f "$f" ] || continue
  echo "CAPTURA-INICIO $(basename "$f" .png)"
  base64 -w 3000 "$f"
  echo "CAPTURA-FIN"
done

if ! grep -q '^OK (' resultado.txt || ! grep -q '^OK (' resultado-chico.txt; then
  echo "--- errores del sistema ---"
  adb logcat -d | grep -E -A40 'FATAL EXCEPTION|AndroidRuntime|Fatal signal' | head -200
  exit 1
fi
