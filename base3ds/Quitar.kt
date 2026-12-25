package com.swordfish.lemuroid.app.mobile.feature.main

import android.content.Context
import android.net.Uri
import android.widget.Toast
import com.swordfish.lemuroid.app.shared.library.LibraryIndexScheduler
import com.swordfish.lemuroid.lib.library.db.entity.Game
import com.swordfish.lemuroid.lib.storage.DirectoriesManager
import java.io.File

/** Quitar un juego que se agregó con "Agregar juego". Sus partidas se conservan. */
object Quitar {
    private fun archivo(
        context: Context,
        game: Game,
    ): File? {
        val uri = Uri.parse(game.fileUri)
        if (uri.scheme != "file") return null
        val archivo = File(uri.path ?: return null)
        val carpeta = DirectoriesManager(context).getInternalRomsDirectory()
        return archivo.takeIf { it.canonicalPath.startsWith(carpeta.canonicalPath + File.separator) }
    }

    /** Los juegos de una carpeta escaneada son de la persona: esos no se borran desde aquí. */
    fun sePuede(
        context: Context,
        game: Game,
    ) = archivo(context, game) != null

    fun quitar(
        context: Context,
        game: Game,
    ) {
        val borrado = archivo(context, game)?.delete() == true
        if (borrado) LibraryIndexScheduler.scheduleLibrarySync(context.applicationContext)
        val mensaje = if (borrado) "Juego quitado. Tus partidas se conservan" else "No se pudo quitar el juego"
        Toast.makeText(context, mensaje, Toast.LENGTH_LONG).show()
    }
}
