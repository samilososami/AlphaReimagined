package androidx.compose.ui.res

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.painter.BitmapPainter
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.rememberVectorPainter
import androidx.compose.ui.unit.dp
import app.alphareimagined.R
import java.io.File

internal fun bytes(id: Int): ByteArray = File(platform.Foundation.NSBundle.mainBundle.resourcePath + "/res/" + R.path(id)).readBytes()

@Composable
fun painterResource(id: Int): Painter = if (R.path(id).endsWith(".xml")) rememberVectorPainter(remember(id) { vector(id) }) else remember(id) { BitmapPainter(bytes(id).let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }!!.asImageBitmap()) }

private fun vector(id: Int): ImageVector {
    val v = org.w3c.dom.parse(bytes(id).decodeToString()).documentElement; fun n(k: String) = v.getAttribute("android:$k").removeSuffix("dp").toFloat()
    val b = ImageVector.Builder("r$id", n("width").dp, n("height").dp, n("viewportWidth"), n("viewportHeight"))
    for (p in v.getElementsByTagName("path").let { l -> List(l.length) { l.item(it) as org.w3c.dom.Element } }) b.addPath(addPathNodes(p.getAttribute("android:pathData")), fill = SolidColor(Color.White))
    return b.build()
}

@Composable
fun androidx.compose.ui.graphics.ImageBitmap.Companion.imageResource(id: Int) = remember(id) { bytes(id).let { android.graphics.BitmapFactory.decodeByteArray(it, 0, it.size) }!!.asImageBitmap() }
