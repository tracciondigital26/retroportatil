# Retro Portátil

Emulador para Android de Game Boy, Game Boy Color, Game Boy Advance y Nintendo DS. Funciona sin internet.

## Funciones
- Agrega juegos sueltos, en `.zip` o `.rar`, o una carpeta completa.
- Biblioteca con carátulas de colores, texturas, foto propia o captura de la partida.
- Controles táctiles con editor de tamaño y posición, en vertical y horizontal.
- Guardado de partidas, 4 ranuras con foto, rebobinado (Game Boy y GBA) y trucos.
- Nota y tiempo jugado por juego.
- Respaldo y envío de partidas (sin incluir los juegos).
- Cinco temas de color.

La app no incluye juegos ni archivos BIOS. Usa copias de juegos que sean tuyos.

## Compilar
Requiere un JDK y, en Ubuntu:

    sudo apt install aapt apksigner zipalign android-sdk-platform-23 dalvik-exchange zip
    KEYSTORE=/ruta/tu-llave.jks KSPASS=tu-contraseña sh build.sh

El APK queda en `out/RetroPortatil.apk`. La llave de firma no debe subirse al repositorio.

## Licencia
GPL-3.0 (ver `LICENSE`). Componentes de terceros en `assets/AVISOS.txt`.
