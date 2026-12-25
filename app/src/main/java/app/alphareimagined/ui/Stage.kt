package app.alphareimagined.ui

import android.graphics.BlurMaskFilter
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.asAndroidPath
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.res.imageResource
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import app.alphareimagined.R

/** Fondo de estudio: un foco suave sobre papel gris. */
@Composable
fun Modifier.backdrop(y: Float = .3f): Modifier {
    val t = tones
    return drawBehind {
        drawRect(t.bg)
        drawRect(Brush.radialGradient(listOf(t.glow, t.glow.copy(alpha = 0f)), Offset(size.width * .5f, size.height * y), size.width * .95f))
    }
}

/** Deshace el borde inferior de la escena para que no se corte en seco. */
fun Modifier.fadeBottom(part: Float = .16f): Modifier = graphicsLayer(compositingStrategy = CompositingStrategy.Offscreen).drawWithContent {
    drawContent()
    drawRect(Brush.verticalGradient(listOf(Color.Black, Color.Transparent), size.height * (1 - part), size.height), blendMode = BlendMode.DstIn)
}

/** Todas las piezas se dibujan a la misma escala real: u = 1 cm. */
class Props(val front: ImageBitmap, val back: ImageBitmap, val phone: ImageBitmap)

@Composable
fun rememberProps(): Props {
    val f = ImageBitmap.imageResource(R.drawable.cam_front)
    val b = ImageBitmap.imageResource(R.drawable.cam_back)
    val p = ImageBitmap.imageResource(R.drawable.phone)
    return remember { Props(f, b, p) }
}

internal fun DrawScope.sprite(img: ImageBitmap, center: Offset, w: Float, h: Float, alpha: Float = 1f) = drawImage(
    img, dstOffset = IntOffset((center.x - w / 2).toInt(), (center.y - h / 2).toInt()), dstSize = IntSize(w.toInt(), h.toInt()),
    alpha = alpha, filterQuality = FilterQuality.High,
)

internal fun DrawScope.shadow(path: Path, dy: Float, blur: Float, alpha: Float) = drawIntoCanvas {
    val p = android.graphics.Paint().apply {
        isAntiAlias = true
        color = Color.Black.copy(alpha = alpha).toArgb()
        maskFilter = BlurMaskFilter(blur, BlurMaskFilter.Blur.NORMAL)
    }
    it.nativeCanvas.save(); it.nativeCanvas.translate(0f, dy); it.nativeCanvas.drawPath(path.asAndroidPath(), p); it.nativeCanvas.restore()
}

internal fun box(cx: Float, cy: Float, w: Float, h: Float, r: Float) =
    Path().apply { addRoundRect(RoundRect(Rect(cx - w / 2, cy - h / 2, cx + w / 2, cy + h / 2), CornerRadius(r))) }
