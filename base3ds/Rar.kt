package com.swordfish.lemuroid.lib.storage.local

import android.content.Context
import android.net.Uri
import android.os.ParcelFileDescriptor
import me.zhanghai.android.libarchive.Archive
import me.zhanghai.android.libarchive.ArchiveEntry
import java.io.File
import java.io.IOException

/** Lectura de juegos dentro de archivos .rar (formatos 4 y 5). */
object Rar {
    private val EXTENSIONES =
        setOf("gb", "gbc", "gba", "nds", "3ds", "nes", "sfc", "smc", "n64", "z64", "md", "gen", "sms", "gg")

    data class Entrada(val nombre: String, val tam: Long)

    fun esRar(nombre: String?) = nombre?.endsWith(".rar", ignoreCase = true) == true

    private fun <T> abrir(
        context: Context,
        uri: Uri,
        bloque: (Long) -> T,
    ): T {
        val descriptor = context.contentResolver.openFileDescriptor(uri, "r") ?: throw IOException("No se pudo abrir")
        return descriptor.use {
            val archivo = Archive.readNew()
            try {
                Archive.readSupportFormatRar(archivo)
                Archive.readSupportFormatRar5(archivo)
                Archive.readOpenFd(archivo, it.fd, 65536L)
                bloque(archivo)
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
            if (nombre.substringAfterLast('.', "").lowercase() in EXTENSIONES) {
                return Entrada(nombre, ArchiveEntry.size(entrada))
            }
        }
    }

    fun buscarJuego(
        context: Context,
        uri: Uri,
    ): Entrada? = abrir(context, uri) { siguienteJuego(it) }

    fun extraer(
        context: Context,
        uri: Uri,
        nombre: String,
        destino: File,
    ) {
        // Se extrae a un temporal para no dejar un juego a medias si algo falla.
        val temporal = File(destino.parentFile, destino.name + ".tmp")
        try {
            abrir(context, uri) { archivo ->
                while (true) {
                    val entrada = siguienteJuego(archivo) ?: throw IOException("El juego no está en el .rar")
                    if (entrada.nombre == nombre) break
                }
                ParcelFileDescriptor.open(
                    temporal,
                    ParcelFileDescriptor.MODE_CREATE or
                        ParcelFileDescriptor.MODE_TRUNCATE or
                        ParcelFileDescriptor.MODE_WRITE_ONLY,
                ).use { Archive.readDataIntoFd(archivo, it.fd) }
            }
            if (!temporal.renameTo(destino)) throw IOException("No se pudo guardar el juego")
        } finally {
            temporal.delete()
        }
    }
}
