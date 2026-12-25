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
    val Album = icon("M3.500 18V6.500a1 1 0 0 1 1-1h4.800l2.200 2.500h8a1 1 0 0 1 1 1v9a1 1 0 0 1-1 1h-15a1 1 0 0 1-1-1ZM12 10.800v5M9.500 13.300h5")
    val Pencil = icon("M4.500 19.500l1-4.200L16 4.800a1.500 1.500 0 0 1 2.100 0l1.100 1.100a1.500 1.500 0 0 1 0 2.100L8.700 18.500ZM14 6.800l3.200 3.200")
    val Grid = icon("M4.500 4.500h6v6h-6ZM13.500 4.500h6v6h-6ZM4.500 13.500h6v6h-6ZM13.500 13.500h6v6h-6Z")
    val Download = icon("M12 4v11M7.300 10.600 12 15.300l4.700-4.700M5 19.500h14")
    val Minimize = icon("M19 5l-6.500 6.500M12.500 6.500v5h5M5 13v5a1 1 0 0 0 1 1h5")
    val Qr = icon("M4 4h6v6H4ZM14 4h6v6h-6ZM4 14h6v6H4ZM14 14h2.500v2.500M20 14v3M14 20h2M19.500 20h.5")
    val Nfc = icon("M7 8.500a7 7 0 0 1 0 7M10.500 6a11 11 0 0 1 0 12M14 3.500a15 15 0 0 1 0 17")
    val Wifi = icon("M3.500 9.500a12 12 0 0 1 17 0M6.700 13a7.500 7.500 0 0 1 10.600 0", fill = "M12 15.200a1.900 1.900 0 1 0 0 3.800 1.900 1.900 0 0 0 0-3.800Z")
    val Up = icon("M12 19V5.500M6 11l6-6 6 6")
    val Play = icon(fill = "M8 5.300v13.400a.8.8 0 0 0 1.200.7l10.600-6.700a.8.8 0 0 0 0-1.400L9.200 4.600a.8.8 0 0 0-1.200.7Z")
    val Info = icon("M12 11v5.500M12 3.500a8.500 8.500 0 1 0 0 17 8.500 8.500 0 0 0 0-17Z", fill = "M12 6.600a1.100 1.100 0 1 0 0 2.200 1.100 1.100 0 0 0 0-2.200Z")

    // Fotografía y ajustes. Mismo trazo y misma rejilla que los de arriba.
    val Image = icon("M4 5.500h16v13H4ZM4.300 16.500 9 11.800l3.300 3.300 2.400-2.400 5 5", "M15.6 7.8a1.2 1.2 0 1 0 0 2.4 1.2 1.2 0 0 0 0-2.4Z")
    val Pair = icon("M4 4.500h10.500V15H4ZM9.500 15v4.500H20V9h-5.500")
    val Sync = icon("M5 11.500a7 7 0 0 1 12.100-4.300L19.500 9.600M19.500 5v4.600h-4.600M19 12.500a7 7 0 0 1-12.100 4.300L4.500 14.400M4.500 19v-4.600h4.600")
    val Search = icon("M10.6 4.6a6 6 0 1 0 0 12 6 6 0 0 0 0-12Z", "M15.100 15.100 20 20")
    val Clock = icon("M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16Z", "M12 7.800V12.300l3 1.900")
    val Camera = icon("M5.600 7.800h2l1.300-2a1 1 0 0 1 .840-.450h4.520a1 1 0 0 1 .840.450l1.300 2h2a2.100 2.100 0 0 1 2.100 2.100v6.900a2.100 2.100 0 0 1-2.100 2.100H5.600a2.100 2.100 0 0 1-2.100-2.100V9.900a2.100 2.100 0 0 1 2.100-2.100Z", "M12 9.900a3.350 3.350 0 1 0 0 6.700 3.350 3.350 0 0 0 0-6.700Z")
    val Cable = icon("M9.200 3.500h5.600v4.800H9.200ZM7.500 8.300h9v4.700a3 3 0 0 1-3 3h-3a3 3 0 0 1-3-3ZM12 16v4.500")
    val Globe = icon("M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16Z", "M4.300 12h15.400M12 4c2.300 2.300 3.300 5 3.300 8s-1 5.700-3.300 8c-2.300-2.300-3.300-5-3.300-8s1-5.700 3.300-8Z")
    val Sun = icon("M12 8.4a3.6 3.6 0 1 0 0 7.2 3.6 3.6 0 0 0 0-7.2Z", "M12 3.500v1.600M12 18.900v1.600M3.500 12h1.600M18.900 12h1.600M6 6l1.100 1.100M16.900 16.900 18 18M6 18l1.100-1.100M16.900 7.100 18 6")
    val Moon = icon("M19 14.300A7.600 7.600 0 0 1 9.700 5a7.600 7.600 0 1 0 9.300 9.300Z")
    val Dawn = icon("M7.500 16a4.500 4.500 0 0 1 9 0M3.500 16h1.700M18.800 16h1.700M5.700 9.700l1.200 1.200M17.100 10.900l1.200-1.200M4.500 19.500h15M12 9V4M9.700 6.200 12 4l2.300 2.200")
    val Dusk = icon("M7.500 16a4.500 4.500 0 0 1 9 0M3.500 16h1.700M18.800 16h1.700M5.700 9.700l1.200 1.200M17.100 10.900l1.200-1.200M4.500 19.500h15M12 4v5M9.700 6.800 12 9l2.300-2.200")
    val Phone = icon("M8 3.500h8a1 1 0 0 1 1 1v15a1 1 0 0 1-1 1H8a1 1 0 0 1-1-1v-15a1 1 0 0 1 1-1ZM10.800 17.700h2.400")
    val Vibrate = icon("M9 5h6v14H9ZM5.600 9v6M18.400 9v6M2.800 10.800v2.400M21.200 10.800v2.400")
    val Sound = icon("M4 9.700v4.600h3.300l4.500 3.800V5.900L7.300 9.700ZM15 9.300a3.900 3.900 0 0 1 0 5.400M17.600 6.800a7.400 7.400 0 0 1 0 10.400")
    val Out = icon("M8 16l8-8M9.200 8H16v6.800")
    val Log = icon("M6.500 3.500H14l4 4v13H6.500ZM14 3.500v4h4M9.500 12h5.500M9.500 15.500h5.500")
    val Trash = icon("M5 7h14M9.500 7V4.500h5V7M7 7l.8 12.500h8.400L17 7")
    val Lens = icon("M12 3.8a8.2 8.2 0 1 0 0 16.4 8.2 8.2 0 0 0 0-16.4Z", "M12 7.2a4.8 4.8 0 1 0 0 9.6 4.8 4.8 0 0 0 0-9.6Z", "M9.700 12a2.300 2.300 0 0 1 2.300-2.300")
    val Aperture = icon("M12 3.8a8.2 8.2 0 1 0 0 16.4 8.2 8.2 0 0 0 0-16.4Z", "M13.70 14.94L18.38 6.84M10.30 14.94L19.65 14.94M8.60 12.00L13.28 20.10M10.30 9.06L5.62 17.16M13.70 9.06L4.35 9.06M15.40 12.00L10.72 3.90")
    val Shutter = icon("M12 6.4a7 7 0 1 0 0 14 7 7 0 0 0 0-14Z", "M10 3.500h4M12 3.500v2.900M12 9.800v3.800l2.500 1.500")
    val Place = icon("M12 20.500s-6.500-5.500-6.500-10.400a6.500 6.500 0 0 1 13 0c0 4.900-6.500 10.400-6.500 10.400Z", "M12 7.7a2.3 2.3 0 1 0 0 4.6 2.3 2.3 0 0 0 0-4.6Z")
    val Day = icon("M5 6.2h14a1 1 0 0 1 1 1V19a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7.200a1 1 0 0 1 1-1ZM4 10.500h16M8 4v3.500M16 4v3.500", "M9.800 13.300h4.400v3.600H9.800Z")
    val Month = icon("M5 6.2h14a1 1 0 0 1 1 1V19a1 1 0 0 1-1 1H5a1 1 0 0 1-1-1V7.200a1 1 0 0 1 1-1ZM4 10.500h16M8 4v3.500M16 4v3.500", "M7.500 13.700h2M11 13.700h2M14.500 13.700h2M7.500 16.700h2M11 16.700h2")
    val Iso = icon("M4 6h16v12H4Z", "M7.500 9.500h9v5h-9Z", "M10.500 9.500v5M13.500 9.500v5")
    val Wide = icon("M3.500 7h17v10h-17Z")
    val Tall = icon("M7 3.500h10v17H7Z")
    val Sort = icon("M7 5v14M3.500 15.500 7 19l3.500-3.500M13.500 7H20.500M13.500 12h5M13.500 17h3")
    val Film = icon("M5 4.500h14v15H5ZM8.700 4.500v15M15.300 4.500v15M5 8.300h3.700M5 12h3.700M5 15.700h3.700M15.300 8.300H19M15.300 12H19M15.300 15.700H19")
    val Focal = icon("M4 12 20 5M4 12l16 7M12.400 8.300a9.200 9.200 0 0 1 0 7.400")
    val Theme = icon("M12 4a8 8 0 1 0 0 16 8 8 0 0 0 0-16Z", fill = "M12 4a8 8 0 0 1 0 16Z")
    val Power = icon("M12 4v7.500", "M7.700 7.200a7.200 7.200 0 1 0 8.600 0")
    val Heart = icon(fill = "M12 20.300C6.500 16.200 3 13 3 9.100 3 6.400 5.100 4.400 7.600 4.400c1.700 0 3.400.9 4.400 2.500 1-1.600 2.700-2.500 4.400-2.500C18.900 4.400 21 6.400 21 9.100c0 3.900-3.500 7.100-9 11.200Z")
    val Squeeze = icon("M12 3.500v5.700M9.200 6.700 12 9.500l2.800-2.800M12 20.500v-5.700M9.200 17.300 12 14.500l2.800 2.800M4.500 12h15")
}
