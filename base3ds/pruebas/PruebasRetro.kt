package retro

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.documentfile.provider.DocumentFile
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.UiObject2
import androidx.test.uiautomator.Until
import com.swordfish.lemuroid.app.mobile.feature.home.Aviso
import com.swordfish.lemuroid.app.mobile.feature.home.Compartir
import com.swordfish.lemuroid.app.mobile.feature.home.Partidas
import com.swordfish.lemuroid.app.mobile.feature.home.Respaldo
import com.swordfish.lemuroid.app.shared.library.LibraryIndexScheduler
import com.swordfish.lemuroid.lib.storage.BaseStorageFile
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import com.swordfish.lemuroid.lib.storage.local.ErrorJuego
import com.swordfish.lemuroid.lib.storage.local.Paquete
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipFile
import java.util.zip.ZipOutputStream

@RunWith(AndroidJUnit4::class)
class PruebasRetro {
    private val instrumentacion = InstrumentationRegistry.getInstrumentation()
    private val app: Context = instrumentacion.targetContext
    private val carpetas = DirectoriesManager(app)
    private val temporal = File(app.cacheDir, "pruebas")

    @Before
    fun limpiar() {
        listOf(
            temporal,
            File(app.filesDir, "deshacer"),
            carpetas.getSavesDirectory(),
            carpetas.getStatesDirectory(),
            carpetas.getInternalRomsDirectory(),
        ).forEach { it.deleteRecursively() }
        temporal.mkdirs()
    }

    private fun recurso(nombre: String): File {
        val destino = File(temporal, nombre)
        instrumentacion.context.assets.open(nombre).use { entrada ->
            destino.outputStream().use { entrada.copyTo(it) }
        }
        return destino
    }

    private val rom by lazy { recurso("suelto.gb").readBytes() }

    private fun agregar(nombre: String) = Partidas.agregarJuego(app, Uri.fromFile(recurso(nombre)))

    private fun juegos() = carpetas.getInternalRomsDirectory().list().orEmpty().toList()

    private fun falla(bloque: () -> Unit): String {
        try {
            bloque()
        } catch (e: ErrorJuego) {
            return e.message.orEmpty()
        }
        throw AssertionError("Debía fallar")
    }

    @Test
    fun agregaSueltoRarZipY7z() {
        listOf("suelto.gb" to "suelto.gb", "juego.rar" to "prueba.gb", "juego.zip" to "prueba.gb", "juego.7z" to "prueba.gb")
            .forEach { (archivo, esperado) ->
                carpetas.getInternalRomsDirectory().deleteRecursively()
                agregar(archivo)
                // Sin textos de léeme, basura de macOS ni temporales.
                assertEquals(archivo, listOf(esperado), juegos())
                assertArrayEquals(archivo, rom, File(carpetas.getInternalRomsDirectory(), esperado).readBytes())
            }
    }

    @Test
    fun avisaDeContrasenaYArchivosRaros() {
        assertTrue(falla { agregar("clave.rar") }.contains("contraseña"))
        val raro = File(temporal, "foto.jpg").apply { writeText("x") }
        assertTrue(falla { Partidas.agregarJuego(app, Uri.fromFile(raro)) }.contains("no es un juego"))
        val roto = File(temporal, "roto.rar").apply { writeText("esto no es un rar") }
        falla { Partidas.agregarJuego(app, Uri.fromFile(roto)) }
        assertEquals(emptyList<String>(), juegos())
    }

    @Test
    fun analizaPaquetesParaLaBiblioteca() {
        listOf("juego.rar", "juego.zip", "juego.7z").forEach { nombre ->
            val archivo = recurso(nombre)
            val base = BaseStorageFile(nombre, archivo.length(), Uri.fromFile(archivo), archivo.path)
            val juego = Paquete.analizar(app, base)
            assertNotNull(nombre, juego)
            assertEquals("prueba.gb", juego!!.name)
            assertNotNull("CRC para título y carátula", juego.crc)
        }
    }

    private fun escribir(
        carpeta: File,
        ruta: String,
        texto: String,
    ) = File(carpeta, ruta).apply {
        parentFile?.mkdirs()
        writeText(texto)
    }

    @Test
    fun exportaImportaYDeshace() {
        val partida = escribir(carpetas.getSavesDirectory(), "prueba.srm", "vieja")
        val respaldo = File(temporal, "respaldo.zip")
        Partidas.exportar(app, Uri.fromFile(respaldo))
        ZipFile(respaldo).use { assertNotNull(it.getEntry("saves/prueba.srm")) }

        partida.writeText("nueva")
        val auto = escribir(carpetas.getStatesDirectory(), "gambatte/prueba.gb.state", "auto")
        Partidas.importar(app, Uri.fromFile(respaldo))
        assertEquals("vieja", partida.readText())
        assertFalse("el autoguardado taparía la partida", auto.exists())

        Partidas.deshacer(app)
        assertEquals("nueva", partida.readText())
        assertEquals("auto", auto.readText())
    }

    @Test
    fun deshacerNoDejaAutoguardadosPosteriores() {
        val partida = escribir(carpetas.getSavesDirectory(), "prueba.srm", "vieja")
        val respaldo = File(temporal, "respaldo.zip")
        Partidas.exportar(app, Uri.fromFile(respaldo))
        partida.writeText("nueva")
        Partidas.importar(app, Uri.fromFile(respaldo))
        val posterior = escribir(carpetas.getStatesDirectory(), "gambatte/prueba.gb.state", "jugado")
        Partidas.deshacer(app)
        assertEquals("nueva", partida.readText())
        assertFalse(posterior.exists())
    }

    @Test
    fun aceptaDiscosYAvisaSiYaEstaba() {
        val disco = File(temporal, "disco.iso").apply { writeText("x") }
        assertTrue(Partidas.agregarJuego(app, Uri.fromFile(disco)).startsWith("Agregado"))
        assertTrue(Partidas.agregarJuego(app, Uri.fromFile(disco)).startsWith("Ya tenías"))
    }

    @Test
    fun respaldoAutomaticoGuardaSoloCambiosYConservaCinco() {
        app.getSharedPreferences("retro_respaldo", Context.MODE_PRIVATE).edit().clear().commit()
        val destino = File(temporal, "copias").apply { mkdirs() }
        val carpeta = DocumentFile.fromFile(destino)
        fun copias() = destino.list().orEmpty().filter { it.startsWith("RetroPortatil-auto-") }.sorted()

        assertFalse("sin partidas no se crea nada", Respaldo.respaldarEn(app, carpeta))
        assertEquals(emptyList<String>(), copias())

        val antiguas = (1..6).map { "RetroPortatil-auto-2020-01-0$it.zip" }
        antiguas.forEach { File(destino, it).writeText("antigua") }
        File(destino, "otra-cosa.zip").writeText("no se toca")
        val partida = escribir(carpetas.getSavesDirectory(), "prueba.srm", "uno")
        assertTrue(Respaldo.respaldarEn(app, carpeta))
        assertEquals(5, copias().size)
        assertTrue(File(destino, "otra-cosa.zip").exists())
        assertFalse("sin cambios no se repite", Respaldo.respaldarEn(app, carpeta))

        partida.writeText("dos, más larga")
        assertTrue(Respaldo.respaldarEn(app, carpeta))
        assertEquals("el mismo día se reemplaza", 5, copias().size)
        ZipFile(File(destino, copias().last())).use { zip ->
            val guardada = zip.getInputStream(zip.getEntry("saves/prueba.srm")).readBytes().toString(Charsets.UTF_8)
            assertEquals("dos, más larga", guardada)
        }
    }

    @Test
    fun preparaLaAppParaCompartir() {
        val uri = Compartir.preparar(app)
        // Por partes: el APK no cabe entero en la memoria.
        val bytes =
            app.contentResolver.openInputStream(uri)!!.use { entrada ->
                val bloque = ByteArray(1 shl 16)
                generateSequence { entrada.read(bloque).takeIf { it >= 0 } }.sumOf { it.toLong() }
            }
        assertEquals(File(app.applicationInfo.sourceDir).length(), bytes)
    }

    @Test
    fun avisaSoloDeVersionesNuevasDelProyecto() {
        fun aviso(
            codigo: Int,
            enlace: String = "https://github.com/tracciondigital26/retroportatil/releases",
        ) = """{"codigo":$codigo,"nombre":"9.9","enlace":"$enlace"}"""
        assertEquals("9.9", Aviso.interpretar(aviso(2), 1)?.nombre)
        assertNull(Aviso.interpretar(aviso(1), 1))
        assertNull(Aviso.interpretar(aviso(2, "https://otro-sitio.example/app.apk"), 1))
        assertNull(Aviso.interpretar("<html>error</html>", 1))
    }

    @Test
    fun noExportaSiNoHayNada() {
        val respaldo = File(temporal, "vacio.zip")
        falla { Partidas.exportar(app, Uri.fromFile(respaldo)) }
    }

    @Test
    fun rechazaZipQueSeSaleDeLaCarpeta() {
        val malo = File(temporal, "malo.zip")
        ZipOutputStream(malo.outputStream()).use {
            it.putNextEntry(ZipEntry("saves/../../../escapado.txt"))
            it.write(1)
        }
        falla { Partidas.importar(app, Uri.fromFile(malo)) }
        assertFalse(File(carpetas.getSavesDirectory(), "../../../escapado.txt").exists())
    }

    @Test
    fun importaRespaldoDeLaVersion17() {
        val datos = Base64.encodeToString("partida17".toByteArray(), Base64.NO_WRAP)
        val retro =
            File(temporal, "a.retro").apply {
                writeText(
                    """{"app":"retroportatil","v":1,"juegos":[{"id":"Mi Juego.gba","partida":"Mi Juego"}],""" +
                        """"partidas":[{"ruta":"/data/saves/mGBA/Mi Juego.srm","datos":"$datos"}],"ranuras":[]}""",
                )
            }
        Partidas.importar(app, Uri.fromFile(retro))
        assertEquals("partida17", File(carpetas.getSavesDirectory(), "Mi Juego.srm").readText())
    }

    @Test
    fun abreLaAppYArrancaUnJuego() {
        val telefono = UiDevice.getInstance(instrumentacion)
        // La captura la toma el sistema, en una carpeta que luego se puede descargar.
        val sufijo = InstrumentationRegistry.getArguments().getString("sufijo").orEmpty()
        telefono.executeShellCommand("mkdir -p /sdcard/Download/capturas")
        fun captura(nombre: String) =
            telefono.executeShellCommand("screencap -p /sdcard/Download/capturas/$nombre$sufijo.png")

        // En pantallas chicas hay que desplazarse para encontrar las cosas.
        fun buscar(texto: String): UiObject2? {
            repeat(8) {
                telefono.wait(Until.findObject(By.text(texto)), 4_000)?.let { return it }
                val x = telefono.displayWidth / 2
                telefono.swipe(x, telefono.displayHeight * 7 / 10, x, telefono.displayHeight * 4 / 10, 20)
            }
            return null
        }

        app.startActivity(
            app.packageManager.getLaunchIntentForPackage(app.packageName)!!
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TASK),
        )
        listOf("Agregar juego", "Escanear carpeta", "Exportar partidas", "Importar partidas").forEach {
            val visible = telefono.wait(Until.hasObject(By.text(it)), 60_000)
            if (!visible) captura("0-fallo")
            assertTrue("Falta el botón $it", visible)
        }
        captura("1-inicio")
        listOf("Respaldo automático", "Compartir app").forEach { assertNotNull("Falta $it", buscar(it)) }
        captura("1b-extras")

        agregar("suelto.gb")
        recurso("suelto.gb").copyTo(File(carpetas.getInternalRomsDirectory(), "color.gbc"), overwrite = true)
        LibraryIndexScheduler.scheduleLibrarySync(app)
        Thread.sleep(20_000)

        // Quitar un juego desde su menú.
        val sobra = buscar("color")
        captura("2-biblioteca")
        assertNotNull("No apareció el juego de Game Boy Color", sobra)
        // Se espera a que la lista deje de deslizarse: una pulsación en movimiento solo la detiene.
        var quitar: UiObject2? = null
        var intentos = 0
        while (quitar == null && intentos++ < 3) {
            Thread.sleep(2_000)
            val centro = telefono.findObject(By.text("color"))?.visibleCenter ?: break
            // Mantener presionado: un arrastre sin moverse dura un segundo.
            telefono.swipe(centro.x, centro.y, centro.x, centro.y, 200)
            quitar = telefono.wait(Until.findObject(By.text("Quitar de la biblioteca")), 5_000)
        }
        // En pantallas chicas la opción puede quedar abajo, dentro del menú.
        if (quitar == null) quitar = buscar("Quitar de la biblioteca")
        captura("3-menu")
        assertNotNull("Falta la opción de quitar", quitar)
        quitar!!.click()
        telefono.wait(Until.findObject(By.text("Quitar")), 10_000).click()
        assertTrue("El juego no se quitó", telefono.wait(Until.gone(By.text("color")), 30_000))

        // La lista quedó desplazada: se vuelve arriba antes de buscar el otro juego.
        repeat(4) {
            val x = telefono.displayWidth / 2
            telefono.swipe(x, telefono.displayHeight * 3 / 10, x, telefono.displayHeight * 8 / 10, 20)
        }
        val tarjeta = buscar("suelto")
        assertNotNull("El juego no apareció en la biblioteca", tarjeta)
        tarjeta!!.click()
        Thread.sleep(25_000)
        captura("4-jugando")
        val proceso = telefono.executeShellCommand("pidof ${app.packageName}:game").trim()
        assertTrue("El juego se cerró", proceso.isNotEmpty())
    }
}
