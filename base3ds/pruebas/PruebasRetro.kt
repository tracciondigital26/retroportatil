package retro

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.util.Base64
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import androidx.test.uiautomator.By
import androidx.test.uiautomator.UiDevice
import androidx.test.uiautomator.Until
import com.swordfish.lemuroid.app.mobile.feature.home.Partidas
import com.swordfish.lemuroid.app.shared.library.LibraryIndexScheduler
import com.swordfish.lemuroid.lib.storage.BaseStorageFile
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import com.swordfish.lemuroid.lib.storage.local.ErrorJuego
import com.swordfish.lemuroid.lib.storage.local.Paquete
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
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
        telefono.executeShellCommand("mkdir -p /sdcard/Download/capturas")
        fun captura(nombre: String) =
            telefono.executeShellCommand("screencap -p /sdcard/Download/capturas/$nombre.png")
        app.startActivity(
            app.packageManager.getLaunchIntentForPackage(app.packageName)!!.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK),
        )
        listOf("Agregar juego", "Escanear carpeta", "Exportar partidas", "Importar partidas").forEach {
            val visible = telefono.wait(Until.hasObject(By.text(it)), 60_000)
            if (!visible) captura("0-fallo")
            val enPantalla = if (visible) "" else telefono.executeShellCommand("dumpsys window | grep mCurrentFocus")
            assertTrue("Falta el botón $it. En primer plano: $enPantalla", visible)
        }
        captura("1-inicio")

        agregar("suelto.gb")
        recurso("suelto.gb").copyTo(File(carpetas.getInternalRomsDirectory(), "color.gbc"))
        LibraryIndexScheduler.scheduleLibrarySync(app)
        val tarjeta = telefono.wait(Until.findObject(By.text("suelto")), 90_000)
        val filaColor = telefono.wait(Until.hasObject(By.text("Game Boy Color")), 30_000)
        captura("2-biblioteca")
        assertNotNull("El juego no apareció en la biblioteca", tarjeta)
        assertTrue("Falta la fila de Game Boy Color", filaColor)
        assertTrue("Falta la fila de Game Boy", telefono.hasObject(By.text("Game Boy")))

        tarjeta.click()
        Thread.sleep(25_000)
        captura("3-jugando")
        val proceso = telefono.executeShellCommand("pidof ${app.packageName}:game").trim()
        assertTrue("El juego se cerró", proceso.isNotEmpty())
    }
}
