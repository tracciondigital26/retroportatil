#!/usr/bin/env python3
"""Aplica los cambios de Retro Portátil sobre el código de Lemuroid (GPL-3.0)."""
import shutil, sys
from pathlib import Path

base = Path(sys.argv[1])
aqui = Path(__file__).resolve().parent
lib = base / "retrograde-app-shared"
src = lib / "src/main/java/com/swordfish/lemuroid/lib"

def cambiar(ruta, antes, despues):
    texto = ruta.read_text()
    if antes not in texto:
        sys.exit(f"No se encontró en {ruta.name}: {antes!r}")
    ruta.write_text(texto.replace(antes, despues, 1))

shutil.copy(aqui / "Rar.kt", src / "storage/local/Rar.kt")

cambiar(lib / "build.gradle.kts", "dependencies {\n",
        'dependencies {\n    implementation("me.zhanghai.android.libarchive:library:1.1.4")\n')

parser = src / "storage/local/DocumentFileParser.kt"
cambiar(parser, '        return if (baseStorageFile.extension == "zip") {', '''        if (Rar.esRar(baseStorageFile.name)) {
            val juego = runCatching { Rar.buscarJuego(context, baseStorageFile.uri) }
                .onFailure { Timber.e(it, "No se pudo leer ${baseStorageFile.name}") }
                .getOrNull()
            if (juego != null) {
                return StorageFile(
                    juego.nombre,
                    juego.tam,
                    null,
                    null,
                    baseStorageFile.uri,
                    baseStorageFile.uri.path,
                    null,
                )
            }
        }
        return if (baseStorageFile.extension == "zip") {''')

saf = src / "storage/local/StorageAccessFrameworkProvider.kt"
cambiar(saf, "        return when {\n            isZipped", '''        if (Rar.esRar(originalDocument.name) && originalDocument.name != game.fileName && dataFiles.isEmpty()) {
            val cacheFile = GameCacheUtils.getCacheFileForGame(SAF_CACHE_SUBFOLDER, context, game)
            if (!cacheFile.exists()) {
                Rar.extraer(context, originalDocument.uri, game.fileName, cacheFile)
            }
            return RomFiles.Standard(listOf(cacheFile))
        }

        return when {
            isZipped''')

# 3DS: menos tirones (experimental; se puede ajustar desde la app).
sistemas = src / "library/GameSystem.kt"
cambiar(sistemas, 'CoreVariable("citra_use_hw_shader_cache", "disabled"),',
        'CoreVariable("citra_use_hw_shader_cache", "enabled"),\n' + " " * 36 +
        'CoreVariable("citra_use_acc_geo_shaders", "disabled"),')

app = base / "lemuroid-app/build.gradle.kts"
cambiar(app, '"LemuroiDebug"', '"Retro Portátil"')
print("Cambios aplicados")
