package com.swordfish.lemuroid.app.mobile.feature.home

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Base64
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import com.swordfish.lemuroid.lib.storage.local.Rar
import org.json.JSONObject
import java.io.File
import java.io.IOException
import java.io.PushbackInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Agregar un juego suelto, y exportar o importar las partidas. */
object Partidas {
    private val JUEGOS =
        setOf("gb", "gbc", "gba", "nds", "3ds", "nes", "sfc", "smc", "n64", "z64", "md", "gen", "smd", "sms", "gg", "zip")

    private fun extension(nombre: String) = nombre.substringAfterLast('.', "").lowercase()

    private fun nombreDe(
        context: Context,
        uri: Uri,
    ): String {
        val columnas = arrayOf(OpenableColumns.DISPLAY_NAME)
        val nombre =
            context.contentResolver.query(uri, columnas, null, null, null)?.use {
                if (it.moveToFirst()) it.getString(0) else null
            } ?: uri.lastPathSegment ?: "juego"
        return nombre.substringAfterLast('/')
    }

    private fun abrir(
        context: Context,
        uri: Uri,
    ) = context.contentResolver.openInputStream(uri) ?: throw IOException("No se pudo abrir el archivo")

    /** Copia el juego a la biblioteca de la app. Los .rar se descomprimen. */
    fun agregarJuego(
        context: Context,
        uri: Uri,
    ): String {
        val carpeta = DirectoriesManager(context).getInternalRomsDirectory()
        val original = nombreDe(context, uri)
        if (Rar.esRar(original)) {
            val juego = Rar.buscarJuego(context, uri) ?: throw IOException("El .rar no trae ningún juego")
            val destino = File(carpeta, juego.nombre)
            Rar.extraer(context, uri, juego.nombre, destino)
            return juego.nombre
        }
        if (extension(original) !in JUEGOS) throw IOException("$original no es un juego compatible")

        // El punto inicial evita que el escáner lea una copia a medias.
        val temporal = File(carpeta, ".copiando")
        try {
            abrir(context, uri).use { entrada -> temporal.outputStream().use { entrada.copyTo(it) } }
            val destino = File(carpeta, original)
            if (!temporal.renameTo(destino)) throw IOException("No se pudo guardar el juego")
        } finally {
            temporal.delete()
        }
        return original
    }

    private fun carpetas(context: Context): Map<String, File> {
        val directorios = DirectoriesManager(context)
        return mapOf(
            "saves" to directorios.getSavesDirectory(),
            "states" to directorios.getStatesDirectory(),
            "state-previews" to directorios.getStatesPreviewDirectory(),
        )
    }

    fun exportar(
        context: Context,
        destino: Uri,
    ): Int {
        var total = 0
        val salida =
            context.contentResolver.openOutputStream(destino, "wt") ?: throw IOException("No se pudo crear el archivo")
        ZipOutputStream(salida.buffered()).use { zip ->
            carpetas(context).forEach { (prefijo, carpeta) ->
                carpeta.walkTopDown()
                    .filter { it.isFile && !it.name.endsWith(".anterior") }
                    .forEach { archivo ->
                        zip.putNextEntry(ZipEntry("$prefijo/${archivo.relativeTo(carpeta).invariantSeparatorsPath}"))
                        archivo.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                        total++
                    }
            }
        }
        return total
    }

    fun importar(
        context: Context,
        origen: Uri,
    ): String =
        PushbackInputStream(abrir(context, origen).buffered(), 2).use { entrada ->
            val inicio = ByteArray(2)
            val leidos = entrada.read(inicio)
            if (leidos > 0) entrada.unread(inicio, 0, leidos)
            when {
                leidos == 2 && inicio[0] == 'P'.code.toByte() && inicio[1] == 'K'.code.toByte() ->
                    importarZip(context, ZipInputStream(entrada))
                leidos > 0 && inicio[0] == '{'.code.toByte() ->
                    importarRetro(context, entrada.readBytes().toString(Charsets.UTF_8))
                else -> throw IOException("Ese archivo no es un respaldo de partidas")
            }
        }

    /** Si ya había una partida distinta, se guarda una copia antes de reemplazarla. */
    private fun guardarAnterior(archivo: File) {
        if (archivo.exists()) archivo.copyTo(File(archivo.path + ".anterior"), overwrite = true)
    }

    /**
     * El autoguardado se carga encima de la partida del juego; se aparta para que se vea la importada.
     */
    private fun apartarAutoguardados(
        context: Context,
        partidas: Set<String>,
        conservar: Set<String>,
    ) {
        DirectoriesManager(context).getStatesDirectory().walkTopDown()
            .filter { it.isFile && it.name.endsWith(".state") && it.absolutePath !in conservar }
            .filter { it.name.removeSuffix(".state").substringBeforeLast('.') in partidas }
            .toList()
            .forEach {
                val apartado = File(it.path + ".anterior")
                apartado.delete()
                it.renameTo(apartado)
            }
    }

    private fun importarZip(
        context: Context,
        zip: ZipInputStream,
    ): String {
        val carpetas = carpetas(context)
        val temporal = File(context.cacheDir, "importando").apply { deleteRecursively() }
        try {
            val pendientes = mutableListOf<Pair<File, File>>()
            while (true) {
                val entrada = zip.nextEntry ?: break
                if (entrada.isDirectory) continue
                val base = carpetas[entrada.name.substringBefore('/')] ?: continue
                val destino = File(base, entrada.name.substringAfter('/'))
                // Rechaza rutas que intenten salirse de su carpeta.
                if (!destino.canonicalPath.startsWith(base.canonicalPath + File.separator)) continue
                val copia = File(temporal, pendientes.size.toString())
                copia.parentFile?.mkdirs()
                copia.outputStream().use { zip.copyTo(it) }
                pendientes.add(copia to destino)
            }
            if (pendientes.isEmpty()) throw IOException("Ese .zip no trae partidas")

            // Solo se reemplaza algo cuando todo el archivo se leyó bien.
            pendientes.forEach { (copia, destino) ->
                destino.parentFile?.mkdirs()
                guardarAnterior(destino)
                copia.copyTo(destino, overwrite = true)
            }
            val destinos = pendientes.map { it.second }
            apartarAutoguardados(
                context,
                destinos.filter { it.extension == "srm" }.map { it.nameWithoutExtension }.toSet(),
                destinos.map { it.absolutePath }.toSet(),
            )
            return "Listo: ${pendientes.size} archivos de partidas importados"
        } finally {
            temporal.deleteRecursively()
        }
    }

    /** Respaldos .retro de Retro Portátil 1.7 (Game Boy, Color y Advance). */
    private fun importarRetro(
        context: Context,
        texto: String,
    ): String {
        val respaldo = JSONObject(texto)
        if (respaldo.optString("app") != "retroportatil") throw IOException("Ese archivo no es un respaldo de partidas")

        val juegos = respaldo.getJSONArray("juegos")
        val archivosPorPartida =
            (0 until juegos.length())
                .map { juegos.getJSONObject(it) }
                .associate { it.getString("partida") to it.getString("id") }

        val carpeta = DirectoriesManager(context).getSavesDirectory()
        val partidas = respaldo.getJSONArray("partidas")
        val importadas = mutableSetOf<String>()
        var omitidas = 0
        for (i in 0 until partidas.length()) {
            val partida = partidas.getJSONObject(i)
            val archivo = partida.getString("ruta").substringAfterLast('/')
            if (extension(archivo) == "rtc") continue
            val juego = archivosPorPartida[archivo.substringBeforeLast('.')]
            if (extension(archivo) != "srm" || juego == null || extension(juego) !in setOf("gb", "gbc", "gba")) {
                omitidas++
                continue
            }
            val base = juego.substringAfterLast('/').substringBeforeLast('.')
            val destino = File(carpeta, "$base.srm")
            guardarAnterior(destino)
            destino.writeBytes(Base64.decode(partida.getString("datos"), Base64.DEFAULT))
            importadas.add(base)
        }
        if (importadas.isEmpty()) throw IOException("El respaldo no trae partidas de Game Boy, Color o Advance")
        apartarAutoguardados(context, importadas, emptySet())

        val resumen = "Listo: ${importadas.size} partidas importadas"
        return if (omitidas > 0) "$resumen ($omitidas no compatibles)" else resumen
    }
}
