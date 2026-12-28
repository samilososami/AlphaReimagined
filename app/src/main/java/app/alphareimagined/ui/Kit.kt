package app.alphareimagined.ui

import app.alphareimagined.core.Trace
import app.alphareimagined.core.say
import android.content.Context
import android.media.AudioAttributes
import android.media.SoundPool
import android.view.HapticFeedbackConstants
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.animation.core.tween
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.alphareimagined.R
import kotlin.random.Random

val LocalHaptics = staticCompositionLocalOf { true }

@Composable
fun rememberTick(): (strong: Boolean) -> Unit {
    val view = LocalView.current
    val on = LocalHaptics.current
    return remember(view, on) { { strong -> if (on) view.performHapticFeedback(if (strong) HapticFeedbackConstants.LONG_PRESS else HapticFeedbackConstants.CLOCK_TICK) } }
}

val LocalSounds = staticCompositionLocalOf { true }

/** Clics de una pieza mecánica. Van por el canal multimedia: por el del sistema, muchos móviles los callan. */
private class Clicks(context: Context) {
    private val pool = SoundPool.Builder().setMaxStreams(8).setAudioAttributes(
        AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).setContentType(AudioAttributes.CONTENT_TYPE_SONIFICATION).build(),
    ).build()
    init { pool.setOnLoadCompleteListener { _, id, status -> if (status != 0) Trace.add("Click $id not loaded: $status") } }
    private val notch = pool.load(context, R.raw.notch, 1)
    private val tick = pool.load(context, R.raw.tick, 1)
    /** Ni dos muescas suenan exactamente igual en una pieza de verdad. */
    fun play(strong: Boolean) { pool.play(if (strong) notch else tick, 1f, 1f, if (strong) 1 else 0, 0, 1f + Random.nextFloat() * .06f - .03f) }
    fun close() = pool.release()
}

@Composable
fun rememberClick(): (strong: Boolean) -> Unit {
    val context = LocalContext.current
    val on = LocalSounds.current
    val clicks = remember(on) { if (on) runCatching { Clicks(context.applicationContext) }.getOrNull() else null }
    DisposableEffect(clicks) { onDispose { clicks?.close() } }
    return remember(clicks) { { strong -> clicks?.play(strong) } }
}

@Composable
fun T(text: String, style: TextStyle = Type.body, color: Color = LocalContentColor.current, modifier: Modifier = Modifier, lines: Int = Int.MAX_VALUE, softWrap: Boolean = true) =
    Text(text, modifier, color = color, style = style, maxLines = lines, overflow = if (softWrap) TextOverflow.Ellipsis else TextOverflow.Visible, softWrap = softWrap)

/** Se hunde un poco al pulsarlo, como un botón físico. */
@Composable
fun Modifier.press(onClick: () -> Unit, enabled: Boolean = true, role: Role = Role.Button, depth: Float = .97f): Modifier {
    val src = remember { MutableInteractionSource() }
    val down by src.collectIsPressedAsState()
    val s by animateFloatAsState(if (down) depth else 1f, spring(dampingRatio = .6f, stiffness = 900f), label = "press")
    return this.graphicsLayer { scaleX = s; scaleY = s }.clickable(src, ripple(), enabled, role = role, onClick = onClick)
}

/**
 * Lo elegido, entre las esquinas del recuadro de enfoque: se cierran sobre la imagen como cuando la cámara fija el foco. [head], [foot] y
 * [side] es lo que hay alrededor de la imagen.
 */
@Composable
internal fun Modifier.focused(on: Boolean, head: Dp, foot: Dp, side: Dp, ink: Color = tones.accent): Modifier {
    val lock by animateFloatAsState(if (on) 1f else 0f, if (on) spring(dampingRatio = .55f, stiffness = 420f) else tween(140), label = "focus")
    return drawWithContent {
        drawContent()
        if (lock > .01f) {
            val gap = (-5f + 12f * lock).dp.toPx(); val arm = 15.dp.toPx(); val l = side.toPx() + gap; val r = size.width - side.toPx() - gap; val t = head.toPx() + gap; val b = size.height - foot.toPx() - gap
            val p = Path().apply {
                moveTo(l, t + arm); lineTo(l, t); lineTo(l + arm, t); moveTo(r - arm, t); lineTo(r, t); lineTo(r, t + arm)
                moveTo(r, b - arm); lineTo(r, b); lineTo(r - arm, b); moveTo(l + arm, b); lineTo(l, b); lineTo(l, b - arm)
            }
            // Un filo oscuro por debajo: se tiene que ver también sobre un cielo blanco.
            for ((c, w) in listOf(Color.Black.copy(alpha = .45f) to 5.dp, ink to 3.dp)) drawPath(p, c, lock.coerceIn(0f, 1f), Stroke(w.toPx(), cap = StrokeCap.Square, join = StrokeJoin.Miter))
        }
    }
}

@Composable
fun Primary(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, enabled: Boolean = true) {
    val t = tones
    Solid(text, onClick, modifier, icon, if (enabled) t.accent else t.line, if (enabled) t.onAccent else t.soft, enabled)
}

@Composable
fun Quiet(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null) =
    Solid(text, onClick, modifier, icon, tones.raised, tones.ink, true)

@Composable
private fun Solid(text: String, onClick: () -> Unit, modifier: Modifier, icon: ImageVector?, bg: Color, fg: Color, enabled: Boolean) {
    Row(
        modifier.graphicsLayer {}.clip(RoundedCornerShape(18.dp)).background(bg).press(onClick, enabled).heightIn(min = 56.dp).padding(horizontal = 20.dp, vertical = 12.dp),
        Arrangement.Center, Alignment.CenterVertically,
    ) {
        if (icon != null) { Icon(icon, null, Modifier.size(22.dp), tint = fg); Spacer(Modifier.width(10.dp)) }
        T(text, Type.label, fg, lines = 1)
    }
}

@Composable
fun IconBtn(icon: ImageVector, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = LocalContentColor.current, bg: Color = Color.Transparent) {
    Box(modifier.size(48.dp).clip(RoundedCornerShape(16.dp)).background(bg).press(onClick, depth = .9f).semantics { contentDescription = label }, Alignment.Center) {
        Icon(icon, null, tint = tint)
    }
}

@Composable
fun Chip(text: String, on: Boolean, onClick: () -> Unit, modifier: Modifier = Modifier, icon: ImageVector? = null, trailing: ImageVector? = null) {
    val t = tones
    val bg by animateColorAsState(if (on) t.ink else t.raised, label = "chip")
    val fg by animateColorAsState(if (on) t.bg else t.ink, label = "chipText")
    Row(
        modifier.clip(RoundedCornerShape(12.dp)).background(bg).press(onClick, role = Role.Checkbox).heightIn(min = 42.dp).padding(horizontal = 14.dp),
        Arrangement.spacedBy(7.dp), Alignment.CenterVertically,
    ) {
        if (icon != null) Icon(icon, null, Modifier.size(18.dp), tint = fg)
        T(text, Type.chip, fg, lines = 1)
        if (trailing != null) Icon(trailing, null, Modifier.size(15.dp), tint = fg)
    }
}

/** Interruptor deslizante, como el ON/OFF de la cámara: el naranja asoma al encenderlo. */
@Composable
fun Lever(on: Boolean) {
    val t = tones
    val x by animateFloatAsState(if (on) 1f else 0f, spring(dampingRatio = .7f, stiffness = 700f), label = "lever")
    Box(Modifier.size(54.dp, 30.dp).drawBehind {
        val r = CornerRadius(10.dp.toPx())
        drawRoundRect(t.line, cornerRadius = r)
        drawRoundRect(t.accent.copy(alpha = x), cornerRadius = r)
        val w = 26.dp.toPx(); val m = 3.dp.toPx()
        val left = m + (size.width - w - 2 * m) * x
        drawRoundRect(Brush.verticalGradient(if (t.dark) listOf(Color(0xFFF4F4F5), Color(0xFFCBCCCE)) else listOf(Color(0xFF38393B), Color(0xFF161617))),
            Offset(left, m), Size(w, size.height - 2 * m), CornerRadius(8.dp.toPx()))
        for (i in -1..1) {
            val cx = left + w / 2 + i * 4.dp.toPx()
            drawLine((if (t.dark) Color.Black else Color.White).copy(alpha = .32f), Offset(cx, size.height * .34f), Offset(cx, size.height * .66f), 1.4.dp.toPx())
        }
    })
}

/** Icono al principio de una fila, siempre en la misma columna. */
@Composable
internal fun Lead(icon: ImageVector?) { if (icon != null) Icon(icon, null, Modifier.padding(end = 16.dp).size(24.dp), tint = tones.soft) }

@Composable
fun SwitchRow(title: String, note: String?, on: Boolean, icon: ImageVector? = null, onChange: (Boolean) -> Unit) {
    val tick = rememberTick()
    Row(
        Modifier.fillMaxWidth().toggleable(on, role = Role.Switch) { tick(false); onChange(it) }.padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Lead(icon)
        Column(Modifier.weight(1f)) {
            T(title, Type.label)
            if (note != null) T(note, Type.small, tones.soft, Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(16.dp))
        Lever(on)
    }
}

@Composable
fun Row2(title: String, note: String?, onClick: (() -> Unit)?, icon: ImageVector? = null, end: @Composable RowScope.() -> Unit = { Icon(Icons.Next, null, Modifier.size(20.dp), tint = tones.soft) }) {
    Row(
        Modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier).padding(horizontal = 18.dp, vertical = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Lead(icon)
        Column(Modifier.weight(1f)) {
            T(title, Type.label)
            if (note != null) T(note, Type.small, tones.soft, Modifier.padding(top = 2.dp))
        }
        Spacer(Modifier.width(14.dp))
        end()
    }
}

@Composable
fun <E> Segments(options: List<Triple<E, String, ImageVector?>>, value: E, onPick: (E) -> Unit, modifier: Modifier = Modifier) {
    val t = tones
    Row(modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(t.surface).padding(4.dp), Arrangement.spacedBy(4.dp)) {
        for ((v, name, icon) in options) {
            val on = v == value
            val bg by animateColorAsState(if (on) t.raised else t.surface, label = "seg")
            Row(
                Modifier.weight(1f).clip(RoundedCornerShape(14.dp)).background(bg).press({ onPick(v) }, role = Role.Tab).height(46.dp),
                Arrangement.spacedBy(7.dp, Alignment.CenterHorizontally), Alignment.CenterVertically,
            ) {
                CompositionLocalProvider(LocalContentColor provides if (on) t.ink else t.soft) {
                    if (icon != null) Icon(icon, null, Modifier.size(19.dp))
                    T(name, Type.chip, lines = 1)
                }
            }
        }
    }
}

fun sizeText(b: Long): String = when {
    b >= 1_000_000_000 -> String.format(say.locale, "%.1f GB", b / 1e9)
    b >= 1_000_000 -> "${Math.round(b / 1e6)} MB"
    else -> "${Math.round(b / 1e3)} kB"
}

fun speedText(v: Double): String? = if (v < 1000) null else String.format(say.locale, if (v >= 1e7) "%.0f MB/s" else "%.1f MB/s", v / 1e6)

fun eta(s: Long): String = if (s < 5) say.almostDone else say.left(s)
