package app.alphareimagined.ui

import app.alphareimagined.R
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.ColorMatrix
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Color
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.Image
import androidx.compose.foundation.Canvas
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Here
import app.alphareimagined.Hub
import app.alphareimagined.Phase
import app.alphareimagined.core.Link
import app.alphareimagined.core.say

/** Abre la ficha de la conexión desde cualquier pantalla. */
val LocalConnection = staticCompositionLocalOf<() -> Unit> { {} }

/** La cámara enlazada por Bluetooth, si la hay ahora mismo. */
data class Linked(val name: String, val battery: Int? = null)
val LocalLinked = compositionLocalOf<Linked?> { null }

/** Por dónde llega la cámara. Si está por dos sitios, manda por el que van las fotos. */
private enum class Way(val icon: ImageVector) { NONE(Icons.NoCamera), CABLE(Icons.Cable), WIFI(Icons.Wifi), BLUE(Icons.Bluetooth) }
private fun wayOf(l: Link?, blue: Boolean) = when (l) { Link.USB -> Way.CABLE; Link.WIFI -> Way.WIFI; null -> if (blue) Way.BLUE else Way.NONE }

private fun linkOf(p: Phase): Link? = (p as? Phase.Online)?.link
internal fun iconOf(l: Link?): ImageVector = wayOf(l, false).icon

/** Si la cámara está conectada y por dónde: cable, Wi-Fi, Bluetooth o nada. Siempre a la vista y siempre lleva a la ficha. */
@Composable
fun LinkButton(phase: Phase, modifier: Modifier = Modifier) {
    val t = tones
    val open = LocalConnection.current
    val link = linkOf(phase)
    val way = wayOf(link, LocalLinked.current != null)
    val label = if (way == Way.BLUE) say.blueLinked else say.linkState(link)
    Box(modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).press(open, depth = .9f).semantics { contentDescription = label }, Alignment.Center) {
        AnimatedContent(way, transitionSpec = { (fadeIn() + scaleIn(initialScale = .7f)) togetherWith (fadeOut() + scaleOut(targetScale = .7f)) }, label = "link") { w ->
            Box(contentAlignment = Alignment.Center) {
                Icon(w.icon, null, tint = if (w != Way.NONE) t.ink else t.soft)
                // El piloto, encendido solo con la cámara al otro lado.
                if (w != Way.NONE) Pilot(t.bg, Modifier.align(Alignment.TopEnd).offset(4.dp, (-3).dp))
            }
        }
    }
}

@Composable
private fun Pilot(around: Color, modifier: Modifier) {
    val t = tones
    Canvas(modifier.size(12.dp)) { drawCircle(around); drawCircle(t.accent, size.minDimension * .33f) }
}

/** La cámara en pequeño: en color y con su vía si está conectada, apagada si no. */
@Composable
private fun Portrait(way: Way) {
    val t = tones
    val on by animateFloatAsState(if (way != Way.NONE) 1f else 0f, tween(500), label = "portrait")
    Box(Modifier.size(84.dp, 66.dp)) {
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).background(t.raised), Alignment.Center) {
            Image(painterResource(R.drawable.cam_front), null, Modifier.fillMaxWidth(.94f), contentScale = ContentScale.FillWidth, alpha = .45f + .55f * on,
                colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(on) }))
        }
        if (way != Way.NONE) Box(Modifier.align(Alignment.BottomEnd).offset(6.dp, 6.dp).size(30.dp).clip(RoundedCornerShape(11.dp)).background(t.surface).padding(2.5.dp).clip(RoundedCornerShape(9.dp)).background(t.accent), Alignment.Center) {
            Icon(way.icon, null, Modifier.size(17.dp), tint = t.onAccent)
        }
    }
}

@Composable
fun ConnectionSheet(hub: Hub, close: () -> Unit, open: (Screen) -> Unit, left: (Link?) -> Unit) {
    val phase by hub.phase.collectAsStateWithLifecycle()
    val shots by hub.shots.collectAsStateWithLifecycle()
    val busy by hub.transfers.active.collectAsStateWithLifecycle()
    Sheet(close) { ConnectionCard(phase, shots.size, busy, { close(); open(it) }, { close(); hub.retry() }) { close(); left((phase as? Phase.Online)?.link); hub.disconnect() } }
}

@Composable
fun ConnectionCard(phase: Phase, files: Int, busy: Boolean, open: (Screen) -> Unit, retry: () -> Unit, disconnect: () -> Unit) {
    val t = tones
    val link = linkOf(phase)
    val lost = phase as? Phase.Lost
    val blue = LocalLinked.current.takeIf { link == null && lost == null }
    Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Portrait(wayOf(link, blue != null))
        Column(Modifier.weight(1f)) {
            T((phase as? Phase.Online)?.model ?: lost?.model ?: blue?.name ?: say.linkNone, Type.head, lines = 2)
            T(when { link != null -> say.linkState(link); lost != null -> say.connectionLost; blue != null -> say.blueLinked; else -> say.linkNoneNote }, Type.small, t.soft)
            if (link != null && files > 0) T(say.files(files), Type.small, t.soft)
            blue?.battery?.let { T(say.battery(it), Type.small, t.soft) }
        }
    }
    if (busy) T(say.disconnectBusy, Type.small, t.soft, Modifier.padding(horizontal = 22.dp).padding(top = 14.dp))
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 20.dp), Arrangement.spacedBy(8.dp)) {
        when {
            link != null -> Quiet(say.disconnect, disconnect, Modifier.weight(1f), Icons.Power)
            lost != null -> { Quiet(say.disconnect, disconnect, Modifier.weight(1f), Icons.Power); Primary(say.reconnect, retry, Modifier.weight(1f)) }
            // Por Bluetooth se maneja, pero las fotos solo pasan por cable o por Wi-Fi.
            else -> { if (Here.CABLE) Quiet(say.cable, { open(Screen.Usb) }, Modifier.weight(1f), Icons.Cable); Quiet("Wi-Fi", { open(Screen.Wifi) }, Modifier.weight(1f), Icons.Wifi) }
        }
    }
    if (blue != null) Quiet(say.blueUse, { open(Screen.Blue) }, Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 8.dp), Icons.Bluetooth)
}
