package app.alphareimagined.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp

/** La base de la película y el color de sus agujeros. */
internal val Base = Color(0xFF171310)
private val Hole = Color(0xFF3A332D)

internal fun DrawScope.holes(y: Float, n: Int) { val step = size.width / n; val w = step * .56f; for (k in 0 until n) drawRoundRect(Hole, Offset(step * k + (step - w) / 2, y), Size(w, 6.dp.toPx()), CornerRadius(1.6.dp.toPx())) }

@Composable
internal fun Card(icon: ImageVector?, title: String, note: String?, menu: List<String>? = null, content: (@Composable () -> Unit)? = null) = Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(22.dp)).background(tones.surface).padding(18.dp)) {
    Row(verticalAlignment = Alignment.CenterVertically) { if (icon != null) Icon(icon, null, Modifier.padding(end = 14.dp).size(24.dp), tint = tones.soft); T(title, Type.head) }
    if (note != null) T(note, Type.body, tones.soft, Modifier.padding(top = 8.dp))
    if (content != null) { Spacer(Modifier.height(16.dp)); content() }
    if (menu != null) Guide(menu, modifier = Modifier.padding(top = 4.dp))
}
