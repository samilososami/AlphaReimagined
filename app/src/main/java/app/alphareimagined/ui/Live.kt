package app.alphareimagined.ui

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.State
import androidx.compose.runtime.produceState
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import kotlin.math.roundToInt
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.withContext

/**
 * Pasa los JPEG a imágenes sin pedir memoria en cada fotograma: tres lienzos que se van turnando, para no escribir
 * nunca en el que está en pantalla.
 */
internal class Projector {
    private val reel = arrayOfNulls<Bitmap>(3)
    private var next = 0

    fun show(jpeg: ByteArray): Bitmap? {
        val o = BitmapFactory.Options().apply { inMutable = true; inBitmap = reel[next]; inSampleSize = 1 }
        val b = runCatching { BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, o) }.getOrElse {
            // Ha cambiado de tamaño: el lienzo viejo ya no vale.
            o.inBitmap = null
            runCatching { BitmapFactory.decodeByteArray(jpeg, 0, jpeg.size, o) }.getOrNull()
        } ?: return null
        reel[next] = b
        next = (next + 1) % reel.size
        return b
    }
}

/** Un fotograma. Cada uno es un objeto nuevo aunque el lienzo se repita, para que Compose lo vuelva a pintar. */
class Still(val bitmap: Bitmap) { val image = bitmap.asImageBitmap(); val ratio get() = bitmap.width / bitmap.height.toFloat() }

@Composable
fun rememberLive(frames: Flow<ByteArray>?): State<Still?> = produceState<Still?>(null, frames) {
    value = null
    val p = Projector()
    frames?.conflate()?.collect { f -> withContext(Dispatchers.Default) { p.show(f) }?.let { value = Still(it) } }
}

/**
 * La proporción de la imagen, o null si aún no ha llegado. Quien solo necesita esto no se rehace con cada fotograma: la
 * imagen cambia treinta veces por segundo, y su forma, nunca.
 */
@Composable
fun State<Still?>.shape(): Float? = remember(this) { derivedStateOf { value?.ratio } }.value

/** La imagen en directo, entera y centrada. [flip] la enseña como un espejo. */
@Composable
fun LiveImage(still: State<Still?>, modifier: Modifier = Modifier, fill: Boolean = false, flip: Boolean = false, grid: Boolean = false) = Canvas(modifier) {
    val s = still.value ?: return@Canvas
    val k = if (fill) maxOf(size.width / s.bitmap.width, size.height / s.bitmap.height) else minOf(size.width / s.bitmap.width, size.height / s.bitmap.height)
    val w = s.bitmap.width * k; val h = s.bitmap.height * k
    val at = Offset((size.width - w) / 2, (size.height - h) / 2)
    drawContext.canvas.save()
    if (flip) { drawContext.transform.translate(size.width, 0f); drawContext.transform.scale(-1f, 1f, Offset.Zero) }
    drawImage(s.image, dstOffset = IntOffset(at.x.roundToInt(), at.y.roundToInt()), dstSize = IntSize(w.roundToInt(), h.roundToInt()), filterQuality = FilterQuality.Medium)
    drawContext.canvas.restore()
    if (grid) for (i in 1..2) for ((from, by) in listOf(Offset(at.x + w * i / 3, at.y) to Offset(0f, h), Offset(at.x, at.y + h * i / 3) to Offset(w, 0f))) {
        // Una línea clara con otra oscura al lado: se ve tanto sobre el cielo como sobre la sombra.
        drawLine(Color.Black.copy(alpha = .16f), from, from + by, 2.2f * density)
        drawLine(Color.White.copy(alpha = .55f), from, from + by, .9f * density)
    }
}

/** Qué punto de la imagen hay bajo el dedo, de 0 a 1. null si cae fuera. */
internal fun spot(p: Offset, box: Size, ratio: Float): Offset? {
    val w = minOf(box.width, box.height * ratio); val h = w / ratio
    val x = (p.x - (box.width - w) / 2) / w; val y = (p.y - (box.height - h) / 2) / h
    return Offset(x, y).takeIf { x in 0f..1f && y in 0f..1f }
}
