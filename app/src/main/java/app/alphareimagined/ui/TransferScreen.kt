package app.alphareimagined.ui

import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Hub
import app.alphareimagined.Transfer
import app.alphareimagined.core.Link
import java.io.IOException

@Composable
fun TransferScreen(hub: Hub, background: () -> Unit, done: () -> Unit, show: (List<String>) -> Unit) {
    val tr by hub.transfers.flow.collectAsStateWithLifecycle()
    // Al salir la descarga se vacía antes de que acabe la animación: seguimos pintando la última.
    var last by remember { mutableStateOf(tr) }
    LaunchedEffect(tr) { if (tr != null) last = tr else done() }
    val now = tr ?: last ?: return
    val tick = rememberTick()
    LaunchedEffect(now.state) { if (now.state == Transfer.State.DONE) tick(true) }
    var photo by remember { mutableStateOf<Bitmap?>(null) }
    val shot = now.current
    LaunchedEffect(shot?.key) {
        // Entre archivos la cámara tiene un hueco: ahí cabe pedir la miniatura del siguiente.
        if (shot != null) photo = hub.images.peekMemory(shot) ?: try { hub.images.thumb(shot) } catch (_: IOException) { null }
    }
    BackHandler { if (now.active) background() else { hub.transfers.dismiss(); done() } }
    TransferView(now, photo, background, { if (now.state == Transfer.State.STOPPING) hub.transfers.abort() else hub.transfers.stop() },
        { hub.transfers.dismiss(); done() }, { show(now.saved) })
}

@Composable
fun TransferView(tr: Transfer, photo: Bitmap?, background: () -> Unit, stop: () -> Unit, done: () -> Unit, show: () -> Unit) {
    val t = tones
    val image = remember(photo) { photo?.asImageBitmap() }
    Column(Modifier.fillMaxSize().backdrop(.26f).statusBarsPadding().navigationBarsPadding()) {
        Spacer(Modifier.weight(.35f))
        CableStage(connected = true, link = tr.link == Link.USB, photo = image, reveal = if (tr.active) tr.itemFraction else 1f,
            flow = if (tr.state == Transfer.State.RUNNING || tr.state == Transfer.State.STOPPING) 1f else 0f)
        Spacer(Modifier.weight(.35f))
        Barrel(tr.fraction)
        Column(Modifier.padding(horizontal = 22.dp).padding(top = 20.dp)) {
            if (tr.active) {
                Row(verticalAlignment = Alignment.Bottom) {
                    T("${tr.index + 1}", Type.huge)
                    T("de ${thousands(tr.items.size)}", Type.head, t.soft, Modifier.padding(start = 10.dp, bottom = 9.dp).weight(1f))
                    Column(Modifier.padding(bottom = 7.dp), horizontalAlignment = Alignment.End) {
                        T(speedText(tr.speed).orEmpty(), Type.num.copy(fontSize = Type.head.fontSize))
                        T(tr.secondsLeft?.let(::eta).orEmpty(), Type.num, t.soft)
                    }
                }
                T(when (tr.state) {
                    Transfer.State.RECONNECTING -> "Se ha cortado. Reconectando con la cámara"
                    Transfer.State.STOPPING -> "Paro en cuanto acabe este archivo"
                    else -> tr.current?.let { it.name + (if (tr.itemTotal > 0) ", " + sizeText(tr.itemTotal) else "") }.orEmpty()
                }, Type.body, t.soft, Modifier.padding(top = 4.dp), lines = 1)
            } else {
                val n = tr.saved.size
                T(if (n == 0 && tr.skipped > 0) "Ya las tenías todas" else if (n == 1) "1 archivo en tu galería" else "${thousands(n)} archivos en tu galería", Type.title)
                val notes = listOfNotNull(
                    tr.error,
                    if (tr.state == Transfer.State.STOPPED && tr.error == null) "Has parado la descarga antes de acabar." else null,
                    if (tr.skipped > 0 && n > 0) "${files(tr.skipped)} ya ${if (tr.skipped == 1) "estaba" else "estaban"}, no se ${if (tr.skipped == 1) "ha" else "han"} repetido." else null,
                    if (tr.failed.isNotEmpty()) "No se ha podido con ${files(tr.failed.size)}: ${tr.failed.first().second}" else null,
                )
                T(notes.joinToString(" ").ifEmpty { "Todo copiado y comprobado, en calidad original." }, color = t.soft, modifier = Modifier.padding(top = 6.dp))
            }
        }
        Row(Modifier.padding(16.dp).padding(top = 8.dp), Arrangement.spacedBy(10.dp)) {
            if (tr.active) {
                Quiet(if (tr.state == Transfer.State.STOPPING) "Cortar ya" else "Parar", stop, Modifier.weight(1f))
                Primary("Segundo plano", background, Modifier.weight(1.5f), Icons.Minimize)
            } else {
                Quiet("Volver", done, Modifier.weight(1f))
                if (tr.saved.isNotEmpty()) Primary("Ver en la galería", show, Modifier.weight(1.5f))
            }
        }
    }
}
