package app.alphareimagined.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.alphareimagined.core.say

/** Pregunta antes de algo que no se puede deshacer. */
@Composable
fun Ask(icon: ImageVector, title: String, note: String, yes: String, close: () -> Unit, go: () -> Unit) = Dialog(close) {
    val pop = remember { Animatable(.92f) }
    LaunchedEffect(Unit) { pop.animateTo(1f, spring(.62f, 520f)) }
    AskCard(icon, title, note, yes, close, { close(); go() }, Modifier.graphicsLayer { scaleX = pop.value; scaleY = pop.value; alpha = ((pop.value - .92f) / .05f).coerceIn(0f, 1f) })
}

@Composable
fun AskCard(icon: ImageVector, title: String, note: String, yes: String, close: () -> Unit, go: () -> Unit, modifier: Modifier = Modifier) {
    val t = tones
    CompositionLocalProvider(LocalContentColor provides t.ink) {
        Column(modifier.fillMaxWidth().clip(RoundedCornerShape(28.dp)).background(t.surface).padding(16.dp)) {
            Column(Modifier.padding(horizontal = 6.dp).padding(top = 6.dp)) {
                Box(Modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(t.raised), Alignment.Center) { Icon(icon, null, Modifier.size(24.dp), tint = t.accentInk) }
                T(title, Type.head, modifier = Modifier.padding(top = 16.dp))
                T(note, Type.body, t.soft, Modifier.padding(top = 6.dp, bottom = 22.dp))
            }
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) { Quiet(say.cancel, close, Modifier.weight(1f)); Primary(yes, go, Modifier.weight(1f)) }
        }
    }
}
