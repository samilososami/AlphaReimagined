package app.alphareimagined.ui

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
import androidx.compose.foundation.shape.CircleShape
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
internal fun iconOf(l: Link?): ImageVector = when (l) { Link.USB -> Icons.Cable; Link.WIFI -> Icons.Wifi; null -> Icons.CameraOff }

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
                // El piloto: encendido solo con la cámara al otro lado.
                if (l != null) Box(Modifier.align(Alignment.TopEnd).offset(3.dp, (-2).dp).size(11.dp).clip(CircleShape).background(t.bg).padding(2.dp).clip(CircleShape).background(t.accent))
            }
        }
    }
}

@Composable
fun ConnectionSheet(hub: Hub, close: () -> Unit, open: (Screen) -> Unit, left: () -> Unit) {
    val phase by hub.phase.collectAsStateWithLifecycle()
    val shots by hub.shots.collectAsStateWithLifecycle()
    val busy by hub.transfers.active.collectAsStateWithLifecycle()
    Sheet(close) { ConnectionCard(phase, shots.size, busy, { close(); open(it) }, { close(); hub.retry() }) { close(); left(); hub.disconnect() } }
}

@Composable
fun ConnectionCard(phase: Phase, files: Int, busy: Boolean, open: (Screen) -> Unit, retry: () -> Unit, disconnect: () -> Unit) {
    val t = tones
    val link = linkOf(phase)
    val lost = phase as? Phase.Lost
    Row(Modifier.fillMaxWidth().padding(horizontal = 22.dp), Arrangement.spacedBy(16.dp), Alignment.CenterVertically) {
        Box(Modifier.size(56.dp).clip(RoundedCornerShape(18.dp)).background(if (link != null) t.accent else t.raised), Alignment.Center) {
            Icon(iconOf(link), null, Modifier.size(28.dp), tint = if (link != null) t.onAccent else t.soft)
        }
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
