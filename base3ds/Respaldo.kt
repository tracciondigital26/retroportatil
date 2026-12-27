package com.swordfish.lemuroid.app.mobile.feature.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import com.swordfish.lemuroid.lib.storage.local.ErrorJuego
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Copia automática de las partidas en una carpeta que la persona elige. */
object Respaldo {
    private const val PREFIJO = "RetroPortatil-auto-"
    private const val CONSERVAR = 5

    private fun ajustes(context: Context) = context.getSharedPreferences("retro_respaldo", Context.MODE_PRIVATE)

    fun activado(context: Context) = ajustes(context).contains("carpeta")

    fun ultimo(context: Context): String? = ajustes(context).getString("ultimo", null)

    fun activar(
        context: Context,
        uri: Uri,
    ): String {
        val permisos = Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
        context.contentResolver.takePersistableUriPermission(uri, permisos)
        ajustes(context).edit().clear().putString("carpeta", uri.toString()).apply()
        val hecho = respaldar(context)
        return if (hecho) "Respaldo activado y guardado" else "Respaldo activado: se guardará cuando tengas partidas"
    }

    fun desactivar(context: Context): String {
        ajustes(context).edit().clear().apply()
        return "Respaldo automático desactivado. Las copias ya guardadas se quedan"
    }

    /** Cambia cuando se crea, borra o modifica cualquier partida. Vacío si no hay ninguna. */
    private fun huella(context: Context): String {
        val directorios = DirectoriesManager(context)
        val archivos =
            listOf(directorios.getSavesDirectory(), directorios.getStatesDirectory())
                .flatMap { carpeta -> carpeta.walkTopDown().filter { it.isFile }.toList() }
        if (archivos.isEmpty()) return ""
        return "${archivos.size}:${archivos.maxOf { it.lastModified() }}:${archivos.sumOf { it.length() }}"
    }

    /** Devuelve true si guardó una copia nueva. */
    fun respaldar(context: Context): Boolean {
        val guardada = ajustes(context).getString("carpeta", null) ?: return false
        val carpeta = DocumentFile.fromTreeUri(context, Uri.parse(guardada))
        return respaldarEn(context, carpeta)
    }

    @Synchronized
    fun respaldarEn(
        context: Context,
        carpeta: DocumentFile?,
    ): Boolean {
        val actual = huella(context)
        if (actual.isEmpty() || actual == ajustes(context).getString("huella", null)) return false
        if (carpeta == null || !carpeta.canWrite()) throw ErrorJuego("No se puede escribir en la carpeta de respaldo")

        val fecha = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
        val nombre = "$PREFIJO$fecha"
        // Primero a un temporal: la copia buena de hoy no se toca hasta tener la nueva completa.
        carpeta.findFile("${PREFIJO}tmp.zip")?.delete()
        val temporal =
            carpeta.createFile("application/zip", "${PREFIJO}tmp") ?: throw ErrorJuego("No se pudo crear el respaldo")
        try {
            Partidas.exportar(context, temporal.uri)
            carpeta.findFile("$nombre.zip")?.delete()
            if (!temporal.renameTo("$nombre.zip")) throw ErrorJuego("No se pudo guardar el respaldo")
        } finally {
            carpeta.findFile("${PREFIJO}tmp.zip")?.delete()
        }

        // Solo se borran copias propias y antiguas.
        val propias = Regex("$PREFIJO\\d{4}-\\d{2}-\\d{2}\\.zip")
        carpeta.listFiles()
            .filter { propias.matches(it.name.orEmpty()) }
            .sortedByDescending { it.name }
            .drop(CONSERVAR)
            .forEach { it.delete() }

        ajustes(context).edit().putString("huella", actual).putString("ultimo", fecha).apply()
        return true
    }
}
