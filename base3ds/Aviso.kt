package com.swordfish.lemuroid.app.mobile.feature.home

import android.content.Context
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL

/** Avisa cuando hay una versión más nueva publicada. No envía ningún dato de la persona. */
object Aviso {
    private const val DIRECCION = "https://raw.githubusercontent.com/tracciondigital26/retroportatil/3ds/aviso.json"
    private const val SITIO = "https://github.com/tracciondigital26/retroportatil/"
    private const val UN_DIA = 24L * 60 * 60 * 1000

    data class Version(val nombre: String, val enlace: String)

    /** null si no es más nueva, si viene mal escrito o si el enlace no es del proyecto. */
    fun interpretar(
        texto: String,
        instalada: Long,
    ): Version? =
        runCatching {
            val json = JSONObject(texto)
            val enlace = json.getString("enlace")
            val nueva = json.getLong("codigo") > instalada && enlace.startsWith(SITIO)
            if (nueva) Version(json.getString("nombre").take(20), enlace) else null
        }.getOrNull()

    @Suppress("DEPRECATION")
    private fun instalada(context: Context): Long {
        // El código de Android es el de la base más el número propio de Retro Portátil.
        return context.packageManager.getPackageInfo(context.packageName, 0).versionCode - 252L
    }

    private fun descargar(): String? {
        val conexion = URL(DIRECCION).openConnection() as HttpURLConnection
        return try {
            conexion.connectTimeout = 5_000
            conexion.readTimeout = 5_000
            if (conexion.responseCode != HttpURLConnection.HTTP_OK) return null
            conexion.inputStream.bufferedReader().use { lector ->
                val bloque = CharArray(4_096)
                val leidos = lector.read(bloque)
                if (leidos > 0) String(bloque, 0, leidos) else null
            }
        } finally {
            conexion.disconnect()
        }
    }

    /** Consulta como mucho una vez al día; sin internet simplemente no avisa. */
    fun consultar(context: Context): Version? {
        val ajustes = context.getSharedPreferences("retro_aviso", Context.MODE_PRIVATE)
        val ahora = System.currentTimeMillis()
        if (ahora - ajustes.getLong("consultado", 0) >= UN_DIA) {
            val texto = runCatching { descargar() }.getOrNull()
            if (texto != null) ajustes.edit().putLong("consultado", ahora).putString("respuesta", texto).apply()
        }
        return ajustes.getString("respuesta", null)?.let { interpretar(it, instalada(context)) }
    }
}
