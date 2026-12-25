package app.alphareimagined.ui

import app.alphareimagined.R
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.graphics.drawscope.Stroke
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
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.alphareimagined.Hub
import app.alphareimagined.Phase
import app.alphareimagined.core.Link
import app.alphareimagined.core.say

/** Abre la ficha de la conexión desde cualquier pantalla. */
val LocalConnection = staticCompositionLocalOf<() -> Unit> { {} }

private fun linkOf(p: Phase): Link? = (p as? Phase.Online)?.link
internal fun iconOf(l: Link?): ImageVector = when (l) { Link.USB -> Icons.Cable; Link.WIFI -> Icons.Wifi; null -> Icons.Camera }

/** Si la cámara está conectada y por dónde: cable, Wi-Fi o nada. Siempre a la vista y siempre lleva a la ficha. */
@Composable
fun LinkButton(phase: Phase, modifier: Modifier = Modifier) {
    val t = tones
    val open = LocalConnection.current
    val link = linkOf(phase)
    val label = say.linkState(link)
    Box(modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).press(open, depth = .9f).semantics { contentDescription = label }, Alignment.Center) {
        AnimatedContent(link, transitionSpec = { (fadeIn() + scaleIn(initialScale = .7f)) togetherWith (fadeOut() + scaleOut(targetScale = .7f)) }, label = "link") { l ->
            Box(contentAlignment = Alignment.Center) {
                Icon(iconOf(l), null, tint = if (l != null) t.ink else t.soft)
                // El piloto: encendido con la cámara al otro lado, hueco si no la hay.
                Pilot(l != null, t.bg, Modifier.align(Alignment.TopEnd).offset(4.dp, (-3).dp))
            }
        }
    }
}

@Composable
private fun Pilot(on: Boolean, around: Color, modifier: Modifier) {
    val t = tones
    Canvas(modifier.size(12.dp)) {
        drawCircle(around)
        if (on) drawCircle(t.accent, size.minDimension * .33f) else drawCircle(t.soft, size.minDimension * .27f, style = Stroke(1.7.dp.toPx()))
    }
}

/** La cámara en pequeño: en color y con su vía si está conectada, apagada si no. */
@Composable
private fun Portrait(link: Link?) {
    val t = tones
    val on by animateFloatAsState(if (link != null) 1f else 0f, tween(500), label = "portrait")
    Box(Modifier.size(84.dp, 66.dp)) {
        Box(Modifier.fillMaxSize().clip(RoundedCornerShape(20.dp)).background(t.raised), Alignment.Center) {
            Image(painterResource(R.drawable.cam_front), null, Modifier.fillMaxWidth(.94f), contentScale = ContentScale.FillWidth, alpha = .45f + .55f * on,
                colorFilter = ColorFilter.colorMatrix(ColorMatrix().apply { setToSaturation(on) }))
        }
        if (link != null) Box(Modifier.align(Alignment.BottomEnd).offset(6.dp, 6.dp).size(30.dp).clip(RoundedCornerShape(11.dp)).background(t.surface).padding(2.5.dp).clip(RoundedCornerShape(9.dp)).background(t.accent), Alignment.Center) {
            Icon(iconOf(link), null, Modifier.size(17.dp), tint = t.onAccent)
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
    Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Portrait(link)
        Column(Modifier.weight(1f)) {
            T((phase as? Phase.Online)?.model ?: lost?.model ?: say.linkNone, Type.head, lines = 2)
            T(when { link != null -> say.linkState(link); lost != null -> say.connectionLost; else -> say.linkNoneNote }, Type.small, t.soft)
            if (link != null && files > 0) T(say.files(files), Type.small, t.soft)
        }
    }
    if (busy) T(say.disconnectBusy, Type.small, t.soft, Modifier.padding(horizontal = 22.dp).padding(top = 14.dp))
    Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp).padding(top = 20.dp), Arrangement.spacedBy(8.dp)) {
        when {
            link != null -> Quiet(say.disconnect, disconnect, Modifier.weight(1f), Icons.Power)
            lost != null -> { Quiet(say.disconnect, disconnect, Modifier.weight(1f), Icons.Power); Primary(say.reconnect, retry, Modifier.weight(1f)) }
            else -> { Quiet(say.cable, { open(Screen.Usb) }, Modifier.weight(1f), Icons.Cable); Quiet("Wi-Fi", { open(Screen.Wifi) }, Modifier.weight(1f), Icons.Wifi) }
        }
    }
}
