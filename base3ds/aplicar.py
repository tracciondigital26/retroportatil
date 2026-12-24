#!/usr/bin/env python3
"""Aplica los cambios de Retro Portátil sobre el código de Lemuroid (GPL-3.0)."""
import re, shutil, sys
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
# Una sola app: agregar un juego, escanear carpeta, y exportar o importar partidas.
principal = base / "lemuroid-app/src/main"
paquete = principal / "java/com/swordfish/lemuroid/app/mobile"
shutil.copy(aqui / "Partidas.kt", paquete / "feature/home/Partidas.kt")
shutil.copy(aqui / "Acciones.kt", paquete / "feature/home/Acciones.kt")
shutil.copy(aqui / "Tema.kt", paquete / "shared/compose/ui/LemuroidTheme.kt")

inicio = paquete / "feature/home/HomeScreen.kt"
cambiar(inicio, "        AnimatedVisibility(state.showNoNotificationPermissionCard) {",
        "        AccionesRetro(state.showNoGamesCard, onSetDirectoryClicked)\n"
        "        AnimatedVisibility(state.showNoNotificationPermissionCard) {")
cambiar(inicio, "AnimatedVisibility(state.showNoGamesCard)", "AnimatedVisibility(false)")

# Colores, icono y nombre.
for variante in ("main", "debug"):
    colores = base / f"lemuroid-app/src/{variante}/res/values/material-colors.xml"
    texto = re.sub(r'(name="main_color">)[^<]*', r"\g<1>#1D31A8", colores.read_text())
    colores.write_text(re.sub(r'(name="main_color_light">)[^<]*', r"\g<1>#FFC62E", texto))
for icono in (aqui / "res").glob("*.xml"):
    shutil.copy(icono, principal / "res/drawable" / icono.name)
for textos in principal.glob("res/values*/strings.xml"):
    # Solo el texto visible: los nombres de los recursos van en minúsculas.
    textos.write_text(textos.read_text().replace("Lemuroid", "Retro Portátil"))
print("Cambios aplicados")
