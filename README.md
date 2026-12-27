# Retro Portátil

Emulador para Android 6 o superior, basado en [Lemuroid](https://github.com/Swordfish90/Lemuroid) (GPL-3.0).

## Funciones
- Agregar un juego (también dentro de `.rar`, `.7z` o `.zip`) o escanear una carpeta.
- Juegos separados por consola.
- Exportar, importar y deshacer partidas; respaldo automático en una carpeta.
- Compartir la app desde el propio teléfono.
- Aviso cuando hay una versión nueva (consulta `aviso.json` una vez al día). Lee los respaldos `.retro` de la versión 1.7.

La app no incluye juegos ni archivos BIOS. Usa copias de juegos que sean tuyos.

## Compilar
Esta rama guarda solo los cambios. `base3ds/aplicar.py` los aplica sobre una versión fija de Lemuroid y
`.github/workflows/base-3ds.yml` compila, prueba en un Android simulado y publica el APK.

## Licencia
GPL-3.0 (ver `LICENSE`). Usa además Lemuroid (GPL-3.0), sus núcleos libretro con sus propias licencias
y [libarchive-android](https://github.com/zhanghai/libarchive-android).

## Publicar una versión
1. Sube el número en `base3ds/version.txt` y descarga el artefacto `RetroPortatil`.
2. Publica un Release con ese APK.
3. Solo después, pon el mismo número en `aviso.json` para que las apps instaladas avisen.
