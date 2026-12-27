package com.swordfish.lemuroid.app.mobile.feature.home

import android.content.Context
import android.content.Intent
import android.net.Uri
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.ElevatedCard
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import kotlinx.coroutines.delay
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.swordfish.lemuroid.app.shared.library.LibraryIndexScheduler
import com.swordfish.lemuroid.lib.storage.local.ErrorJuego
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import timber.log.Timber
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Las tareas siguen aunque se cambie de pantalla mientras copian un juego grande. */
private object Tarea {
    private val alcance = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    var ocupada by mutableStateOf(false)
        private set

    fun iniciar(
        context: Context,
        trabajo: () -> String,
    ) {
        if (ocupada) return
        ocupada = true
        alcance.launch {
            val mensaje =
                withContext(Dispatchers.IO) {
                    runCatching(trabajo).getOrElse {
                        Timber.e(it, "No se pudo completar")
                        explicar(it)
                    }
                }
            ocupada = false
            Toast.makeText(context, mensaje, Toast.LENGTH_LONG).show()
        }
    }
}

private fun explicar(error: Throwable): String =
    when {
        error is ErrorJuego -> error.message.orEmpty()
        error is OutOfMemoryError -> "Ese archivo es demasiado grande"
        error.message.orEmpty().contains("ENOSPC") -> "No queda espacio en el teléfono"
        else -> "No se pudo completar. Revisa el archivo e inténtalo de nuevo"
    }

@Composable
fun AccionesRetro(
    sinJuegos: Boolean,
    onEscanear: () -> Unit,
) {
    val context = LocalContext.current.applicationContext
    var respaldoActivo by remember { mutableStateOf(Respaldo.activado(context)) }
    var avisoRespaldo by remember { mutableStateOf(false) }
    var verRespaldo by rememberSaveable { mutableStateOf(false) }
    val elegirCarpeta =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocumentTree()) { uri: Uri? ->
            if (uri != null) {
                Tarea.iniciar(context) {
                    Respaldo.activar(context, uri).also {
                        respaldoActivo = true
                        avisoRespaldo = false
                    }
                }
            }
        }

    // Al volver al inicio (por ejemplo, al cerrar un juego) se copian las partidas que cambiaron.
    val propietario = LocalLifecycleOwner.current
    val alcance = rememberCoroutineScope()
    DisposableEffect(propietario) {
        val observador =
            LifecycleEventObserver { _, evento ->
                if (evento == Lifecycle.Event.ON_RESUME) {
                    alcance.launch {
                        // Margen para que el juego termine de guardar.
                        delay(3_000)
                        val resultado = withContext(Dispatchers.IO) { runCatching { Respaldo.respaldar(context) } }
                        resultado.onFailure { Timber.e(it, "No se pudo respaldar") }
                        avisoRespaldo = resultado.isFailure
                    }
                }
            }
        propietario.lifecycle.addObserver(observador)
        onDispose { propietario.lifecycle.removeObserver(observador) }
    }
    val nueva by produceState<Aviso.Version?>(null) {
        value = withContext(Dispatchers.IO) { Aviso.consultar(context) }
    }
    var porImportar by rememberSaveable { mutableStateOf<Uri?>(null) }
    var pedirDeshacer by rememberSaveable { mutableStateOf(false) }

    // Pantallas chicas: menos margen y botones más bajos, para que los juegos se vean.
    val pantalla = LocalConfiguration.current
    val compacta = pantalla.screenWidthDp < 360 || pantalla.screenHeightDp < 640
    val margen = if (compacta) 8.dp else 16.dp
    val alto = if (compacta) 48.dp else 56.dp
    // Se vuelve a consultar cada vez que termina una tarea.
    val hayDeshacer = remember(Tarea.ocupada) { Partidas.hayDeshacer(context) }

    val agregar =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            if (uri != null) {
                Tarea.iniciar(context) {
                    // Se escanea aunque falle a la mitad: puede haber juegos que sí se copiaron.
                    try {
                        Partidas.agregarJuego(context, uri)
                    } finally {
                        LibraryIndexScheduler.scheduleLibrarySync(context)
                    }
                }
            }
        }
    val importar =
        rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
            porImportar = uri
        }
    val exportar =
        rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
            if (uri != null) {
                Tarea.iniciar(context) { Partidas.exportar(context, uri) }
            }
        }

    ElevatedCard(modifier = Modifier.fillMaxWidth().padding(horizontal = margen)) {
        Column(
            modifier = Modifier.fillMaxWidth().padding(if (compacta) 10.dp else 16.dp),
            verticalArrangement = Arrangement.spacedBy(if (compacta) 6.dp else 8.dp),
        ) {
            Text(
                text = if (sinJuegos) "Agrega tu primer juego" else "Tu colección",
                style = MaterialTheme.typography.titleMedium,
            )
            val botones: List<@Composable (Modifier) -> Unit> =
                listOf(
                    { m -> Boton("Agregar juego", m, alto, true) { agregar.launch(arrayOf("*/*")) } },
                    { m -> Boton("Escanear carpeta", m, alto, true, onEscanear) },
                    { m ->
                        Boton("Exportar partidas", m, alto) {
                            val fecha = SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date())
                            exportar.launch("RetroPortatil-partidas-$fecha.zip")
                        }
                    },
                    { m -> Boton("Importar partidas", m, alto) { importar.launch(arrayOf("*/*")) } },
                )
            botones.chunked(2).forEach { fila ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    fila.forEach { it(Modifier.weight(1f)) }
                }
            }
            nueva?.let { version ->
                Enlace("Hay una versión nueva (${version.nombre}). Descargar", Modifier.fillMaxWidth()) {
                    val abrir = Intent(Intent.ACTION_VIEW, Uri.parse(version.enlace))
                    runCatching { context.startActivity(abrir.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Enlace("Respaldo automático", Modifier.weight(1f)) {
                    if (respaldoActivo) verRespaldo = true else elegirCarpeta.launch(null)
                }
                Enlace("Compartir app", Modifier.weight(1f)) {
                    Tarea.iniciar(context) {
                        Compartir.abrirMenu(context, Compartir.preparar(context))
                        "Elige cómo enviarla"
                    }
                }
            }
            if (avisoRespaldo) {
                Text(
                    "No se pudo guardar el respaldo. Toca Respaldo automático y elige la carpeta otra vez.",
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.bodySmall,
                )
            }
            if (hayDeshacer) {
                TextButton(onClick = { pedirDeshacer = true }, enabled = !Tarea.ocupada, modifier = Modifier.fillMaxWidth()) {
                    Text("Deshacer última importación", textAlign = TextAlign.Center)
                }
            }
            if (Tarea.ocupada) LinearProgressIndicator(modifier = Modifier.fillMaxWidth())
        }
    }

    if (verRespaldo) {
        AlertDialog(
            onDismissRequest = { verRespaldo = false },
            text = {
                val ultimo = Respaldo.ultimo(context) ?: "todavía ninguna"
                Text(
                    "Respaldo automático activado. Última copia: $ultimo. " +
                        "Para recuperarlo usa Importar partidas.",
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    verRespaldo = false
                    elegirCarpeta.launch(null)
                }) { Text("Cambiar carpeta") }
            },
            dismissButton = {
                TextButton(onClick = {
                    verRespaldo = false
                    respaldoActivo = false
                    avisoRespaldo = false
                    Tarea.iniciar(context) { Respaldo.desactivar(context) }
                }) { Text("Desactivar") }
            },
        )
    }
    porImportar?.let { uri ->
        Confirmar(
            texto =
                "Las partidas del archivo reemplazarán a las que tengas de esos juegos. " +
                    "Si tienes un juego abierto, ciérralo antes.",
            aceptar = "Importar",
            alCancelar = { porImportar = null },
        ) {
            porImportar = null
            Tarea.iniciar(context) { Partidas.importar(context, uri) }
        }
    }
    if (pedirDeshacer) {
        Confirmar(
            texto = "Tus partidas volverán a como estaban antes de importar. Se pierde lo que hayas avanzado después.",
            aceptar = "Deshacer",
            alCancelar = { pedirDeshacer = false },
        ) {
            pedirDeshacer = false
            Tarea.iniciar(context) { Partidas.deshacer(context) }
        }
    }
}

@Composable
private fun Confirmar(
    texto: String,
    aceptar: String,
    alCancelar: () -> Unit,
    alAceptar: () -> Unit,
) {
    AlertDialog(
        onDismissRequest = alCancelar,
        text = { Text(texto) },
        confirmButton = { TextButton(onClick = alAceptar) { Text(aceptar) } },
        dismissButton = { TextButton(onClick = alCancelar) { Text("Cancelar") } },
    )
}

@Composable
private fun Enlace(
    texto: String,
    modifier: Modifier,
    onClick: () -> Unit,
) {
    TextButton(onClick = onClick, modifier = modifier, enabled = !Tarea.ocupada) {
        Text(texto, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
}

@Composable
private fun Boton(
    texto: String,
    modifier: Modifier,
    minimo: Dp,
    principal: Boolean = false,
    onClick: () -> Unit,
) {
    val alto = modifier.heightIn(min = minimo)
    val contenido: @Composable () -> Unit = {
        Text(text = texto, textAlign = TextAlign.Center, modifier = Modifier.fillMaxWidth())
    }
    val margen = ButtonDefaults.TextButtonContentPadding
    if (principal) {
        Button(onClick, alto, !Tarea.ocupada, contentPadding = margen) { contenido() }
    } else {
        FilledTonalButton(onClick, alto, !Tarea.ocupada, contentPadding = margen) { contenido() }
    }
}
