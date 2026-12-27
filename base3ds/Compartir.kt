package com.swordfish.lemuroid.app.mobile.feature.home

import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.core.content.FileProvider
import com.swordfish.lemuroid.lib.storage.local.ErrorJuego
import java.io.File

/** Enviar la propia app (su APK instalado) a otra persona. */
object Compartir {
    private const val CODIGO = "https://github.com/tracciondigital26/retroportatil"

    fun preparar(context: Context): Uri {
        val instalado = File(context.applicationInfo.sourceDir)
        val carpeta = File(context.cacheDir, "compartir").apply { mkdirs() }
        val copia = File(carpeta, "RetroPortatil.apk")
        if (copia.length() != instalado.length() || copia.lastModified() < instalado.lastModified()) {
            if (instalado.length() > carpeta.usableSpace) throw ErrorJuego("No queda espacio en el teléfono")
            val temporal = File(carpeta, "copiando")
            try {
                instalado.copyTo(temporal, overwrite = true)
                if (!temporal.renameTo(copia)) throw ErrorJuego("No se pudo preparar la app")
            } finally {
                temporal.delete()
            }
        }
        return FileProvider.getUriForFile(context, "${context.packageName}.compartir", copia)
    }

    fun abrirMenu(
        context: Context,
        uri: Uri,
    ) {
        val envio =
            Intent(Intent.ACTION_SEND)
                .setType("application/vnd.android.package-archive")
                .putExtra(Intent.EXTRA_STREAM, uri)
                .putExtra(Intent.EXTRA_TEXT, "Retro Portátil, emulador gratuito. Código: $CODIGO")
                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        envio.clipData = ClipData.newRawUri("", uri)
        context.startActivity(Intent.createChooser(envio, "Compartir app").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }
}
