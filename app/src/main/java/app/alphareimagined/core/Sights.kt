package app.alphareimagined.core

import java.nio.ByteBuffer
import java.nio.ByteOrder

/** Un recuadro de enfoque sobre la imagen: su centro y su tamaño, de 0 a 1. */
data class Mark(val x: Float, val y: Float, val w: Float, val h: Float, val focus: Focus = Focus.NONE, val cross: Boolean = false)

/** Los recuadros de enfoque: los que manda la cámara o, si no los manda, los que corresponden a la zona que tiene puesta. */
object Sights {
    /**
     * Los que van junto a cada fotograma de la imagen en directo. La respuesta empieza diciendo dónde está el JPG y, después,
     * dónde están ellos. Hay cuerpos que no los incluyen o dejan el hueco a cero: entonces, ninguno.
     */
    fun read(b: ByteArray): List<Mark> {
        if (b.size < 16) return emptyList()
        val h = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        // Sin esa cabecera, lo primero que hay ya es la imagen.
        if (h.getInt(0) !in 16 until b.size || b.isJpeg(0)) return emptyList()
        val at = h.getInt(8); val n = h.getInt(12)
        if (at < 16 || n < HEAD || at + n.toLong() > b.size) return emptyList()
        // Versión, un hueco y una lista reservada; luego la escala y los recuadros, de 24 bytes cada uno.
        var i = at + 48
        val spare = h.getShort(i).toInt() and 0xFFFF
        i += 8 + spare * 24
        if (i + 16 > at + n) return emptyList()
        val across = h.getInt(i); val down = h.getInt(i + 4); val count = h.getShort(i + 8).toInt() and 0xFFFF
        if (across <= 0 || down <= 0 || count == 0) return emptyList()
        i += 16
        return (0 until minOf(count, 64)).mapNotNull { k ->
            val o = i + k * 24
            if (o + 24 > at + n) return@mapNotNull null
            val x = h.getInt(o + 8) / across.toFloat(); val y = h.getInt(o + 12) / down.toFloat()
            val high = h.getInt(o + 16) / down.toFloat(); val wide = h.getInt(o + 20) / across.toFloat()
            if (x !in 0f..1f || y !in 0f..1f || wide !in 0f..1f || high !in 0f..1f || wide * high == 0f) return@mapNotNull null
            Mark(x, y, wide, high, when (h.getShort(o + 2).toInt()) { 2 -> Focus.LOCKED; 4 -> Focus.SEEKING; else -> Focus.NONE }, h.getShort(o).toInt() == 0x10)
        }
    }
    private const val HEAD = 72

    /**
     * Cómo es la zona puesta en la cámara, para cuando no manda los recuadros. [x], [y]: dónde se ha tocado, o el centro. Las
     * medidas son las que se ven en su pantalla, a ojo: sirven para saber hacia dónde mira, no para medir.
     */
    fun of(area: Long?, x: Float = .5f, y: Float = .5f): List<Mark> {
        fun around(w: Float, h: Float, cx: Float = x, cy: Float = y) = Mark(cx.coerceIn(w / 2, 1 - w / 2), cy.coerceIn(h / 2, 1 - h / 2), w, h)
        return when (area?.toInt()?.let { if (it in 0x201..0x207) TRACKED[it - 0x201] else it }) {
            1 -> listOf(around(.84f, .80f, .5f, .5f))
            2 -> listOf(around(.42f, .46f))
            3 -> listOf(around(.13f, .17f, .5f, .5f))
            0x101 -> listOf(around(.055f, .08f))
            0x102 -> listOf(around(.085f, .125f))
            0x103 -> listOf(around(.13f, .19f))
            // El punto ampliado también se apoya en lo que tiene alrededor.
            0x104 -> around(.085f, .125f).let { m -> listOf(m, m.copy(w = .2f, h = .29f)) }
            else -> emptyList()
        }
    }
    /** Los de seguimiento son las mismas zonas, enganchadas a lo que se mueve. */
    private val TRACKED = listOf(1, 2, 3, 0x101, 0x102, 0x103, 0x104)
}
