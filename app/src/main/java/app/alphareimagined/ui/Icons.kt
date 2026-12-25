package app.alphareimagined.ui

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.unit.dp

/** Iconos propios, trazo de 1,8 sobre una retícula de 24. */
object Icons {
    private fun icon(vararg strokes: String, fill: String? = null): ImageVector =
        ImageVector.Builder(defaultWidth = 24.dp, defaultHeight = 24.dp, viewportWidth = 24f, viewportHeight = 24f).apply {
            strokes.forEach {
                addPath(addPathNodes(it), stroke = SolidColor(Color.Black), strokeLineWidth = 1.8f, strokeLineCap = StrokeCap.Round, strokeLineJoin = StrokeJoin.Round)
            }
            fill?.let { addPath(addPathNodes(it), fill = SolidColor(Color.Black)) }
        }.build()

    val Back = icon("M14.5 5.5 8 12l6.5 6.5")
    val Next = icon("M9.5 5.5 16 12l-6.5 6.5")
    val Down = icon("M5.5 9.5 12 16l6.5-6.5")
    val Close = icon("M6 6l12 12M18 6 6 18")
    val Check = icon("M5 12.5l4.6 4.6L19 7.4")
    val Settings = icon("M4 7.5h7M17 7.5h3M4 16.5h3M13 16.5h7", "M14 5a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5Z", "M10 14a2.5 2.5 0 1 0 0 5 2.5 2.5 0 0 0 0-5Z")
    val Filter = icon("M4 6.5h16M7 12h10M10 17.5h4")
    val Calendar = icon("M5 6.2h14a1 1 0 0 1 1 1V19a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7.200a1 1 0 0 1 1-1ZM4 10.500h16M8 4v3.500M16 4v3.500")
    val Folder = icon("M3.500 18V6.500a1 1 0 0 1 1-1h4.800l2.200 2.500h8a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1Z")
    val Grid = icon("M4.500 4.500h6v6h-6ZM13.500 4.500h6v6h-6ZM4.500 13.500h6v6h-6ZM13.500 13.500h6v6h-6Z")
    val Download = icon("M12 4v11M7.300 10.600 12 15.300l4.700-4.700M5 19.500h14")
    val Minimize = icon("M19 5l-6.500 6.500M12.500 6.500v5h5M5 13v5a1 1 0 0 0 1 1h5")
    val Qr = icon("M4 4h6v6H4ZM14 4h6v6h-6ZM4 14h6v6H4ZM14 14h2.500v2.500M20 14v3M14 20h2M19.500 20h.5")
    val Nfc = icon("M7 8.500a7 7 0 0 1 0 7M10.500 6a11 11 0 0 1 0 12M14 3.500a15 15 0 0 1 0 17")
    val Wifi = icon("M3.500 9.500a12 12 0 0 1 17 0M6.700 13a7.500 7.500 0 0 1 10.600 0", fill = "M12 15.200a1.900 1.900 0 1 0 0 3.800 1.900 1.900 0 0 0 0-3.800Z")
    val Up = icon("M12 19V5.500M6 11l6-6 6 6")
    val Play = icon(fill = "M8 5.300v13.400a.8.8 0 0 0 1.200.7l10.600-6.700a.8.8 0 0 0 0-1.400L9.200 4.600a.8.8 0 0 0-1.200.7Z")
    val Info = icon("M12 11v5.500M12 3.500a8.500 8.500 0 1 0 0 17 8.500 8.500 0 0 0 0-17Z", fill = "M12 6.600a1.100 1.100 0 1 0 0 2.200 1.100 1.100 0 0 0 0-2.200Z")
}
