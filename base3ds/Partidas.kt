package com.swordfish.lemuroid.app.mobile.feature.home

import android.content.Context
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.OpenableColumns
import android.util.Base64
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import com.swordfish.lemuroid.lib.storage.local.ErrorJuego
import com.swordfish.lemuroid.lib.storage.local.Paquete
import org.json.JSONObject
import java.io.File
import java.io.PushbackInputStream
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream

/** Agregar un juego suelto, y exportar o importar las partidas. */
object Partidas {
    private fun extension(nombre: String) = nombre.substringAfterLast('.', "").lowercase()

    private fun datosDe(
        context: Context,
        uri: Uri,
    ): Pair<String, Long> {
        val columnas = arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        var nombre: String? = null
        var tam = -1L
        context.contentResolver.query(uri, columnas, null, null, null)?.use {
            if (it.moveToFirst()) {
                nombre = it.getString(0)
                if (!it.isNull(1)) tam = it.getLong(1)
            }
        }
        return (nombre ?: uri.lastPathSegment ?: "juego").substringAfterLast('/') to tam
    }

    private fun abrir(
        context: Context,
        uri: Uri,
    ) = context.contentResolver.openInputStream(uri) ?: throw ErrorJuego("No se pudo abrir el archivo")

    /** Copia el juego a la biblioteca de la app. Los archivos comprimidos se extraen. */
    fun agregarJuego(
        context: Context,
        uri: Uri,
    ): String {
        val carpeta = DirectoriesManager(context).getInternalRomsDirectory()
        val (original, tam) = datosDe(context, uri)

        if (Paquete.esPaquete(original)) {
            val juegos = Paquete.listar(context, uri).distinctBy { it.nombre }
            val repetidos = juegos.count { File(carpeta, it.nombre).exists() }
            juegos.forEach { Paquete.extraer(context, uri, it.nombre, File(carpeta, it.nombre)) }
            if (juegos.size == 1) return agregado(juegos[0].nombre, repetidos > 0)
            if (juegos.size > 1) return "Agregados ${juegos.size} juegos"
            // Un .zip sin juegos reconocidos puede ser de arcade: se copia entero.
            if (extension(original) != "zip") throw ErrorJuego("$original no trae ningún juego compatible")
        } else if (extension(original) !in Paquete.EXTENSIONES) {
            throw ErrorJuego("$original no es un juego compatible")
        }

        if (tam > carpeta.usableSpace) throw ErrorJuego("No queda espacio en el teléfono")
        val temporal = File(carpeta, ".copiando")
        val repetido = File(carpeta, original).exists()
        try {
            abrir(context, uri).use { entrada -> temporal.outputStream().use { entrada.copyTo(it) } }
            if (!temporal.renameTo(File(carpeta, original))) throw ErrorJuego("No se pudo guardar el juego")
        } finally {
            temporal.delete()
        }
        return agregado(original, repetido)
    }

    private fun agregado(
        nombre: String,
        repetido: Boolean,
    ) = if (repetido) "Ya tenías $nombre: se actualizó y conserva su partida" else "Agregado: $nombre"

    private fun carpetas(context: Context): Map<String, File> {
        val directorios = DirectoriesManager(context)
        return mapOf(
            "saves" to directorios.getSavesDirectory(),
            "states" to directorios.getStatesDirectory(),
            "state-previews" to directorios.getStatesPreviewDirectory(),
        )
    }

    @Synchronized
    fun exportar(
        context: Context,
        destino: Uri,
    ): String {
        var total = 0
        var completo = false
        try {
            val salida =
                context.contentResolver.openOutputStream(destino, "wt")
                    ?: throw ErrorJuego("No se pudo crear el archivo")
            ZipOutputStream(salida.buffered()).use { zip ->
                carpetas(context).forEach { (prefijo, carpeta) ->
                    carpeta.walkTopDown().filter { it.isFile }.forEach { archivo ->
                        zip.putNextEntry(ZipEntry("$prefijo/${archivo.relativeTo(carpeta).invariantSeparatorsPath}"))
                        archivo.inputStream().use { it.copyTo(zip) }
                        zip.closeEntry()
                        total++
                    }
                }
                if (total == 0) throw ErrorJuego("Todavía no hay partidas para exportar")
            }
            completo = true
        } finally {
            // Un respaldo a medias es peor que ninguno.
            if (!completo) runCatching { DocumentsContract.deleteDocument(context.contentResolver, destino) }
        }
        return "Listo: $total archivos de partidas guardados"
    }

    @Synchronized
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
                else -> throw ErrorJuego("Ese archivo no es un respaldo de partidas")
            }
        }

    private fun reemplazar(
        destino: File,
        escribir: (File) -> Unit,
    ) {
        destino.parentFile?.mkdirs()
        val nuevo = File(destino.path + ".nuevo")
        try {
            escribir(nuevo)
            if (!nuevo.renameTo(destino)) throw ErrorJuego("No se pudo guardar la partida")
        } finally {
            nuevo.delete()
        }
    }

    /** Copia de lo que había antes de la última importación, para poder deshacerla. */
    private class Deshacer(context: Context) {
        private val carpeta = File(context.filesDir, "deshacer")
        private val lista = File(carpeta, "lista.txt")
        private var numero = 0

        fun hay() = lista.exists()

        fun empezar() {
            carpeta.deleteRecursively()
            carpeta.mkdirs()
        }

        /** Se llama antes de tocar un archivo. */
        fun anotar(archivo: File) {
            val copia = if (archivo.exists()) (numero++).toString() else "-"
            if (copia != "-") archivo.copyTo(File(carpeta, copia), overwrite = true)
            lista.appendText("$copia\t${archivo.absolutePath}\n")
        }

        fun restaurar(autoguardados: File) {
            val lineas = lista.readLines()
            val anotados = lineas.map { File(it.substringAfter('\t')) }
            val partidas = anotados.filter { it.extension == "srm" }.map { it.nameWithoutExtension }.toSet()
            autoguardados.walkTopDown()
                .filter { it.isFile && it.name.endsWith(".state") && it !in anotados }
                .filter { it.name.removeSuffix(".state").substringBeforeLast('.') in partidas }
                .toList()
                .forEach { it.delete() }
            lineas.asReversed().forEach { linea ->
                val (copia, ruta) = linea.split('\t', limit = 2)
                val destino = File(ruta)
                if (copia == "-") {
                    destino.delete()
                } else {
                    reemplazar(destino) { File(carpeta, copia).copyTo(it, overwrite = true) }
                }
            }
            carpeta.deleteRecursively()
        }
    }

    fun hayDeshacer(context: Context) = Deshacer(context).hay()

    @Synchronized
    fun deshacer(context: Context): String {
        val anterior = Deshacer(context)
        if (!anterior.hay()) return "No hay nada que deshacer"
        anterior.restaurar(DirectoriesManager(context).getStatesDirectory())
        return "Listo: tus partidas quedaron como antes de importar"
    }

    /**
     * El autoguardado se carga encima de la partida del juego; se quita para que se vea la importada.
     */
    private fun apartarAutoguardados(
        context: Context,
        deshacer: Deshacer,
        partidas: Set<String>,
        conservar: Set<String>,
    ) {
        DirectoriesManager(context).getStatesDirectory().walkTopDown()
            .filter { it.isFile && it.name.endsWith(".state") && it.absolutePath !in conservar }
            .filter { it.name.removeSuffix(".state").substringBeforeLast('.') in partidas }
            .toList()
            .forEach {
                deshacer.anotar(it)
                it.delete()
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
            if (pendientes.isEmpty()) throw ErrorJuego("Ese .zip no trae partidas")

            // Solo se reemplaza algo cuando todo el archivo se leyó bien.
            val deshacer = Deshacer(context).apply { empezar() }
            pendientes.forEach { (copia, destino) ->
                deshacer.anotar(destino)
                reemplazar(destino) { copia.copyTo(it, overwrite = true) }
            }
            val destinos = pendientes.map { it.second }
            apartarAutoguardados(
                context,
                deshacer,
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
        if (respaldo.optString("app") != "retroportatil") {
            throw ErrorJuego("Ese archivo no es un respaldo de partidas")
        }

        val juegos = respaldo.getJSONArray("juegos")
        val archivosPorPartida =
            (0 until juegos.length())
                .map { juegos.getJSONObject(it) }
                .associate { it.getString("partida") to it.getString("id") }

        val carpeta = DirectoriesManager(context).getSavesDirectory()
        val partidas = respaldo.getJSONArray("partidas")
        val nuevas = mutableMapOf<String, ByteArray>()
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
            nuevas[base] = Base64.decode(partida.getString("datos"), Base64.DEFAULT)
        }
        if (nuevas.isEmpty()) throw ErrorJuego("El respaldo no trae partidas de Game Boy, Color o Advance")

        val deshacer = Deshacer(context).apply { empezar() }
        nuevas.forEach { (base, datos) ->
            val destino = File(carpeta, "$base.srm")
            deshacer.anotar(destino)
            reemplazar(destino) { it.writeBytes(datos) }
        }
        apartarAutoguardados(context, deshacer, nuevas.keys, emptySet())

        val resumen = "Listo: ${nuevas.size} partidas importadas"
        return if (omitidas > 0) "$resumen ($omitidas no compatibles)" else resumen
    }
}
