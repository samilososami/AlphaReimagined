package app.alphareimagined

import app.alphareimagined.core.*
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.*
import org.junit.Test

/** Los recuadros de enfoque: los que vienen con la imagen y los que se dibujan cuando no vienen. */
class SightsTest {
    private val jpeg = byteArrayOf(-1, -40, -1, 1, 2, 3, -1, -39)
    /** Una respuesta como las de la cámara, con [n] recuadros anunciados y los que de verdad caben. */
    private fun reply(marks: List<IntArray>, n: Int = marks.size, spare: Int = 0, across: Int = 640, size: Int? = null): ByteArray {
        val f = ByteBuffer.allocate(72 + spare * 24 + marks.size * 24).order(ByteOrder.LITTLE_ENDIAN)
        f.putShort(300).position(48); f.putShort(spare.toShort()).position(56 + spare * 24); f.putInt(across).putInt(480).putShort(n.toShort()).position(72 + spare * 24)
        for (m in marks) { f.putShort(m[0].toShort()).putShort(m[1].toShort()).putInt(0).putInt(m[2]).putInt(m[3]).putInt(m[5]).putInt(m[4]) }
        val at = 136
        return ByteBuffer.allocate(at + jpeg.size + f.capacity()).order(ByteOrder.LITTLE_ENDIAN).putInt(at).putInt(jpeg.size).putInt(at + jpeg.size).putInt(size ?: f.capacity()).apply { position(at) }.put(jpeg).put(f.array()).array()
    }

    @Test fun losDeLaCamara() {
        val b = reply(listOf(intArrayOf(6, 2, 320, 120, 64, 48), intArrayOf(16, 1, 64, 480, 32, 24)), spare = 2)
        assertEquals(listOf(Mark(.5f, .25f, .1f, .1f, Focus.LOCKED), Mark(.1f, 1f, .05f, .05f, Focus.NONE, true)), Sights.read(b))
        assertArrayEquals("la imagen no cambia", jpeg, Remote.frame(b))
    }

    /** Cuerpos que no los mandan, los dejan a cero o traen otra cosa: ninguno, y sin romperse. */
    @Test fun cuandoNoVienen() {
        val one = listOf(intArrayOf(6, 2, 320, 120, 64, 48))
        for (b in listOf(jpeg, ByteArray(0), ByteArray(400), reply(emptyList()), reply(one, across = 0), reply(one, size = 40), reply(one, size = 1 shl 28), reply(one, size = -5), reply(listOf(intArrayOf(6, 2, 9000, 120, 64, 48))), reply(one).copyOf(150)))
            assertTrue(Sights.read(b).isEmpty())
        assertEquals("anuncia más de los que hay", 1, Sights.read(reply(one, n = 900)).size)
        val r = java.util.Random(7); repeat(3000) { val b = reply(one, spare = 1); for (k in 0 until 6) b[r.nextInt(b.size)] = r.nextInt().toByte(); Sights.read(b); Remote.frame(b) }
    }

    @Test fun losDeCadaZona() {
        assertTrue(Sights.of(null).isEmpty()); assertTrue(Sights.of(0x999).isEmpty())
        assertEquals(1, Sights.of(1).size); assertEquals(2, Sights.of(0x104).size); assertEquals(Sights.of(0x102), Sights.of(0x205))
        val s = Sights.of(0x101).single(); val l = Sights.of(0x103).single(); assertTrue(s.w < l.w)
        // Donde se toca, pero sin salirse de la imagen. El del centro no se mueve.
        val m = Sights.of(0x103, 1f, 0f).single(); assertEquals(1f, m.x + m.w / 2, .001f); assertEquals(0f, m.y - m.h / 2, .001f)
        assertEquals(.5f, Sights.of(3, .1f, .1f).single().x, 0f)
    }
}
