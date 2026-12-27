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

shutil.copy(aqui / "Paquete.kt", src / "storage/local/Paquete.kt")

cambiar(lib / "build.gradle.kts", "dependencies {\n",
        'dependencies {\n    implementation("me.zhanghai.android.libarchive:library:1.1.4")\n')

# .rar, .7z y .zip (también con carpetas dentro). Si no traen juegos, sigue el camino original.
parser = src / "storage/local/DocumentFileParser.kt"
cambiar(parser, '''        return if (baseStorageFile.extension == "zip") {''', '''        if (Paquete.esPaquete(baseStorageFile.name)) {
            val juego = runCatching { Paquete.analizar(context, baseStorageFile) }
                .onFailure { Timber.e(it, "No se pudo leer ${baseStorageFile.name}") }
                .getOrNull()
            if (juego != null) return juego
        }
        return if (baseStorageFile.extension == "zip") {''')

saf = src / "storage/local/StorageAccessFrameworkProvider.kt"
cambiar(saf, "        return when {\n            isZipped", '''        val nombreOriginal = originalDocument.name
        if (Paquete.esPaquete(nombreOriginal) && nombreOriginal != game.fileName && dataFiles.isEmpty()) {
            val dentro = game.fileName.substringAfterLast('/')
            val cacheFile = GameCacheUtils.getCacheFileForGame(SAF_CACHE_SUBFOLDER, context, game)
            val destino = java.io.File(cacheFile.parentFile, dentro)
            if (!destino.exists()) {
                Paquete.extraer(context, originalDocument.uri, dentro, destino)
            }
            return RomFiles.Standard(listOf(destino))
        }

        return when {
            isZipped''')

# Las copias a la caché pasan por un temporal: un cierre a media copia no deja el juego dañado.
util = base / "retrograde-util/src/main/java/com/swordfish/lemuroid/common/kotlin/FileKt.kt"
cambiar(util, '''        file.outputStream().use { outputStream ->
            inputStream.copyTo(outputStream)
        }''', '''        val temporal = File(file.parentFile, file.name + ".parcial")
        try {
            temporal.outputStream().use { outputStream ->
                inputStream.copyTo(outputStream)
            }
            if (!temporal.renameTo(file)) throw java.io.IOException("No se pudo guardar ${file.name}")
        } finally {
            temporal.delete()
        }''')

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

# El inicio muestra una fila por consola.
dao = src / "library/db/dao/GameDao.kt"
cambiar(dao, '''    @Query("SELECT * FROM games WHERE systemId = :systemId''',
        '''    @Query("SELECT * FROM games ORDER BY COALESCE(customName, title) ASC")
    fun observarTodos(): Flow<List<Game>>

    @Query("SELECT * FROM games WHERE systemId = :systemId''')
modelo = paquete / "feature/home/HomeViewModel.kt"
cambiar(modelo, "    fun getViewStates(): Flow<UIState> {",
        "    val todos: Flow<List<Game>> = retrogradeDb.gameDao().observarTodos()\n\n"
        "    fun getViewStates(): Flow<UIState> {")
cambiar(inicio, "    HomeScreen(\n        modifier,\n        state.value,",
        "    val todos = viewModel.todos.collectAsState(emptyList())\n"
        "    HomeScreen(\n        modifier,\n        state.value,\n        todos.value,")
cambiar(inicio, "    state: HomeViewModel.UIState,\n    onGameClicked",
        "    state: HomeViewModel.UIState,\n    todos: List<Game>,\n    onGameClicked")
cambiar(inicio, '''        HomeRow(
            stringResource(id = R.string.discover),
            state.discoveryGames,
            onGameClicked,
            onGameLongClick,
        )''', '''        porConsola(todos).forEach { (sistema, juegos) ->
            androidx.compose.runtime.key(sistema.id) {
                HomeRow(
                    stringResource(id = sistema.titleResId),
                    juegos,
                    onGameClicked,
                    onGameLongClick,
                )
            }
        }''')
inicio.write_text(inicio.read_text() + '''
/** Primero las consolas portátiles, en orden de salida; después las demás. */
private fun porConsola(
    juegos: List<Game>,
): List<Pair<com.swordfish.lemuroid.lib.library.GameSystem, List<Game>>> {
    val primero = listOf("gb", "gbc", "gba", "nds", "3ds")
    return juegos
        .groupBy { com.swordfish.lemuroid.lib.library.GameSystem.findById(it.systemId) }
        .toList()
        .sortedBy { (sistema, _) ->
            primero.indexOf(sistema.id.dbname).takeIf { it >= 0 } ?: (primero.size + sistema.id.ordinal)
        }
}
''')

# Quitar juegos agregados, desde el menú de cada juego.
shutil.copy(aqui / "Quitar.kt", paquete / "feature/main/Quitar.kt")
menu = paquete / "feature/main/MainGameContextActions.kt"
cambiar(menu, "    var showCustomNameDialog by remember { mutableStateOf(false) }\n",
        "    var showCustomNameDialog by remember { mutableStateOf(false) }\n"
        "    var confirmarQuitar by remember { mutableStateOf(false) }\n")
cambiar(menu, '''        if (selectedGame.customCoverUri != null) {''', '''        if (Quitar.sePuede(context, selectedGame)) {
            ContextActionEntry(
                label = "Quitar de la biblioteca",
                icon = Icons.Default.Clear,
                onClick = { confirmarQuitar = true },
            )
        }

        if (selectedGame.customCoverUri != null) {''')
cambiar(menu, "    if (showCustomNameDialog) {", '''    if (confirmarQuitar) {
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { confirmarQuitar = false },
            text = { Text("Se borrará la copia del juego guardada en la app. Tus partidas se conservan.") },
            confirmButton = {
                androidx.compose.material3.TextButton(onClick = {
                    confirmarQuitar = false
                    Quitar.quitar(context, selectedGame)
                    selectedGameState.value = null
                }) { Text("Quitar") }
            },
            dismissButton = {
                androidx.compose.material3.TextButton(onClick = { confirmarQuitar = false }) { Text("Cancelar") }
            },
        )
    }

    if (showCustomNameDialog) {''')

# Tarjetas más chicas en pantallas angostas.
cambiar(inicio, ".widthIn(0.dp, 144.dp)",
        ".widthIn(0.dp, if (androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp < 360) 112.dp else 144.dp)")

# Copia en la nube sin los juegos, e icono para Android 6 y 7.
(principal / "res/xml").mkdir(exist_ok=True)
for regla in ("retro_respaldo.xml", "retro_extraccion.xml"):
    shutil.copy(aqui / "res" / regla, principal / "res/xml" / regla)
cambiar(principal / "AndroidManifest.xml", 'android:allowBackup="true"',
        'android:allowBackup="true"\n        android:fullBackupContent="@xml/retro_respaldo"\n'
        '        android:dataExtractionRules="@xml/retro_extraccion"')
shutil.copytree(aqui / "res/mipmap", principal / "res", dirs_exist_ok=True)

# Respaldo automático y compartir la app.
for nombre in ("Respaldo.kt", "Compartir.kt"):
    shutil.copy(aqui / nombre, paquete / "feature/home" / nombre)
shutil.copy(aqui / "res/retro_compartir.xml", principal / "res/xml/retro_compartir.xml")
cambiar(principal / "AndroidManifest.xml", "    </application>",
        '''        <provider
            android:name="androidx.core.content.FileProvider"
            android:authorities="${applicationId}.compartir"
            android:exported="false"
            android:grantUriPermissions="true">
            <meta-data
                android:name="android.support.FILE_PROVIDER_PATHS"
                android:resource="@xml/retro_compartir" />
        </provider>
    </application>''')
# Para que el teléfono la trate como juego (modos de rendimiento del fabricante).
cambiar(principal / "AndroidManifest.xml", 'android:isGame="true"', 'android:isGame="true"\n        android:appCategory="game"')
# Elegir la carpeta de juegos no debe quitar el permiso de la carpeta de respaldo (lectura y escritura).
selector = base / "lemuroid-app/src/main/java/com/swordfish/lemuroid/app/shared/settings/StorageFrameworkPickerLauncher.kt"
cambiar(selector, ".filter { it.isReadPermission }", ".filter { it.isReadPermission && !it.isWritePermission }")

# Identidad propia: se instala junto a las pruebas anteriores, sin borrar sus partidas.
codigo = int((aqui / "version.txt").read_text())
cambiar(app, "versionCode = 252", f"versionCode = {252 + codigo}")
cambiar(app, 'versionName = "1.17.0"', f'versionName = "2.{codigo}"')
cambiar(app, 'applicationId = "com.swordfish.lemuroid"', 'applicationId = "app.retroportatil"')
cambiar(app, 'versionNameSuffix = "-DEBUG"', "")
shutil.copy(aqui / "Aviso.kt", paquete / "feature/home/Aviso.kt")

# Colores, icono y nombre.
for variante in ("main", "debug"):
    colores = base / f"lemuroid-app/src/{variante}/res/values/material-colors.xml"
    texto = re.sub(r'(name="main_color">)[^<]*', r"\g<1>#1D31A8", colores.read_text())
    colores.write_text(re.sub(r'(name="main_color_light">)[^<]*', r"\g<1>#FFC62E", texto))
for icono in (aqui / "res").glob("lemuroid_*.xml"):
    shutil.copy(icono, principal / "res/drawable" / icono.name)
for textos in principal.glob("res/values*/strings.xml"):
    # Solo el texto visible: los nombres de los recursos van en minúsculas.
    textos.write_text(textos.read_text().replace("Lemuroid", "Retro Portátil"))
# Versión que no es "depurable": va más fluida y otros no pueden leer sus datos por cable.
cambiar(app, 'applicationIdSuffix = ".debug"', 'isDebuggable = false')
# Al desinstalar, Android pregunta si se conservan los datos (partidas).
cambiar(principal / "AndroidManifest.xml", 'android:allowBackup="true"',
        'android:allowBackup="true"\n        android:hasFragileUserData="true"')

# Pruebas en un Android simulado.
cambiar(app, 'applicationId = "com.swordfish.lemuroid"', 'applicationId = "com.swordfish.lemuroid"\n'
        '        testInstrumentationRunner = "androidx.test.runner.AndroidJUnitRunner"')
cambiar(app, "dependencies {\n", 'dependencies {\n'
        '    androidTestImplementation("androidx.test:runner:1.5.2")\n'
        '    androidTestImplementation("androidx.test.ext:junit:1.1.5")\n'
        '    androidTestImplementation("androidx.test.uiautomator:uiautomator:2.2.0")\n')
pruebas = base / "lemuroid-app/src/androidTest"
shutil.copytree(aqui / "pruebas/assets", pruebas / "assets")
(pruebas / "java/retro").mkdir(parents=True)
shutil.copy(aqui / "pruebas/PruebasRetro.kt", pruebas / "java/retro/PruebasRetro.kt")
print("Cambios aplicados")
