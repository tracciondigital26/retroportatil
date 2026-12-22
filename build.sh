#!/bin/sh
# Requiere: aapt apksigner zipalign android-sdk-platform-23 dalvik-exchange y un JDK.
set -e
P=${ANDROID_JAR:-/usr/lib/android-sdk/platforms/android-23/android.jar}
KS=${KEYSTORE:?indica la ruta de tu llave .jks}
: "${KSPASS:?indica la contraseña de tu llave}"
rm -rf out && mkdir -p out/classes
javac -nowarn -source 8 -target 8 -bootclasspath $P -d out/classes src/com/juan/retroportatil/*.java
dalvik-exchange --dex --min-sdk-version=26 --output=out/classes.dex out/classes
aapt package -f -M AndroidManifest.xml -S res -A assets -I $P -F out/base.apk
(cd out && zip -q base.apk classes.dex)
zipalign -f 4 out/base.apk out/aligned.apk
apksigner sign --ks $KS --ks-pass env:KSPASS --out out/RetroPortatil.apk out/aligned.apk
