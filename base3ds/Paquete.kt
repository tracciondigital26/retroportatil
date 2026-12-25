package com.swordfish.lemuroid.lib.storage.local

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import com.swordfish.lemuroid.common.kotlin.calculateCrc32
import com.swordfish.lemuroid.lib.storage.BaseStorageFile
import com.swordfish.lemuroid.lib.storage.StorageFile
import com.swordfish.lemuroid.lib.storage.scanner.SerialScanner
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import me.zhanghai.android.libarchive.ArchiveException
import timber.log.Timber
import java.io.File
import java.io.IOException

/** Error con un mensaje que se puede mostrar tal cual a la persona. */
class ErrorJuego(mensaje: String) : IOException(mensaje)

/** Lectura de juegos dentro de archivos .rar (4 y 5), .7z y .zip. */
object Paquete {
    val EXTENSIONES =
        setOf("gb", "gbc", "gba", "nds", "3ds", "nes", "sfc", "smc", "n64", "z64", "v64", "md", "gen", "smd", "sms", "gg",
            "iso", "cso", "pbp", "chd", "a26", "a78", "lnx", "pce", "ngp", "ngc", "ws", "wsc", "dosz")

    /** Los juegos más grandes no se descomprimen al escanear: tardaría demasiado. */
    private const val MAXIMO_A_ANALIZAR = 128L * 1024 * 1024

    data class Entrada(val nombre: String, val tam: Long)

    fun esPaquete(nombre: String?) =
        nombre?.substringAfterLast('.', "")?.lowercase() in setOf("rar", "7z", "zip")

    private fun <T> abrir(
        context: Context,
        uri: Uri,
        bloque: (Long) -> T,
    ): T {
        val descriptor =
            context.contentResolver.openFileDescriptor(uri, "r") ?: throw ErrorJuego("No se pudo abrir el archivo")
        return descriptor.use {
            val archivo = Archive.readNew()
            try {
                Archive.readSupportFormatRar(archivo)
                Archive.readSupportFormatRar5(archivo)
                Archive.readSupportFormat7zip(archivo)
                Archive.readSupportFormatZip(archivo)
                Archive.readOpenFd(archivo, it.fd, 65536L)
                bloque(archivo)
            } catch (e: ArchiveException) {
                Timber.e(e, "Archivo comprimido ilegible")
                if (e.message.orEmpty().contains("space", ignoreCase = true)) {
                    throw ErrorJuego("No queda espacio en el teléfono")
                }
                throw ErrorJuego("No se pudo descomprimir: tiene contraseña, está dañado o está dividido en partes")
            } finally {
                Archive.readFree(archivo)
            }
        }
    }

    /** Avanza hasta la siguiente entrada que sea un juego. */
    private fun siguienteJuego(archivo: Long): Entrada? {
        while (true) {
            val entrada = Archive.readNextHeader(archivo)
            if (entrada == 0L) return null
            val ruta =
                ArchiveEntry.pathnameUtf8(entrada)
                    ?: ArchiveEntry.pathname(entrada)?.toString(Charsets.ISO_8859_1)
                    ?: continue
            val nombre = ruta.substringAfterLast('/').substringAfterLast('\\')
            val minusculas = nombre.lowercase()
            // Archivos ocultos de macOS y textos de "léeme" no son juegos.
            val basura =
                "__MACOSX" in ruta || nombre.startsWith(".") ||
                    minusculas.startsWith("readme") || minusculas.startsWith("leeme")
            if (!basura && minusculas.substringAfterLast('.', "") in EXTENSIONES) {
                return Entrada(nombre, ArchiveEntry.size(entrada))
            }
        }
    }

    fun listar(
        context: Context,
        uri: Uri,
    ): List<Entrada> =
        abrir(context, uri) { archivo ->
            generateSequence { siguienteJuego(archivo) }.toList()
        }

    fun extraer(
        context: Context,
        uri: Uri,
        nombre: String,
        destino: File,
    ) {
        val carpeta = destino.parentFile ?: throw ErrorJuego("No se pudo guardar el juego")
        carpeta.mkdirs()
        // Temporal oculto: el escáner no lo ve y nunca queda un juego a medias.
        val temporal = File(carpeta, ".extrayendo-" + destino.name)
        try {
            abrir(context, uri) { archivo ->
                while (true) {
                    val entrada =
                        siguienteJuego(archivo) ?: throw ErrorJuego("El juego ya no está en el archivo")
                    if (entrada.nombre != nombre) continue
                    if (entrada.tam > carpeta.usableSpace) throw ErrorJuego("No queda espacio en el teléfono")
                    break
                }
                ParcelFileDescriptor.open(
                    temporal,
                    ParcelFileDescriptor.MODE_CREATE or
                        ParcelFileDescriptor.MODE_TRUNCATE or
                        ParcelFileDescriptor.MODE_WRITE_ONLY,
                ).use { Archive.readDataIntoFd(archivo, it.fd) }
            }
            if (!temporal.renameTo(destino)) throw ErrorJuego("No se pudo guardar el juego")
        } finally {
            temporal.delete()
        }
    }

    /** Datos del juego de un paquete para la biblioteca, o null si no trae juegos. */
    fun analizar(
        context: Context,
        base: BaseStorageFile,
    ): StorageFile? {
        val juego = listar(context, base.uri).maxByOrNull { it.tam } ?: return null
        var crc: String? = null
        var serie: String? = null
        var sistema: com.swordfish.lemuroid.lib.library.SystemID? = null
        if (juego.tam in 1..MAXIMO_A_ANALIZAR) {
            val copia = File(context.cacheDir, "analisis/${juego.nombre}")
            try {
                extraer(context, base.uri, juego.nombre, copia)
                val disco = copia.inputStream().use { SerialScanner.extractInfo(juego.nombre, it) }
                serie = disco.serial
                sistema = disco.systemID
                crc = copia.inputStream().calculateCrc32()
            } finally {
                copia.delete()
            }
        }
        return StorageFile(juego.nombre, juego.tam, crc, serie, base.uri, base.uri.path, sistema)
    }
}
