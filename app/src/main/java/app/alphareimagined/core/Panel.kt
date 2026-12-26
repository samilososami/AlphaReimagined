package app.alphareimagined.core

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.roundToInt

/** Un ajuste de la cámara tal y como lo describe ella misma: qué vale, qué más puede valer y si ahora se deja tocar. */
data class Prop(
    val code: Int, val type: Int, private val writable: Boolean, private val state: Int,
    val now: Long, val text: String?, val values: List<Long>, val range: LongProgression?,
) {
    /** 1 es «se puede»; 0, apagado, y 2, solo para mirar. */
    val free get() = state == 1 && (writable || values.size > 1 || range != null)
    val shown get() = state != 0

    /** El valor con el ancho que espera la cámara. */
    fun pack(v: Long): ByteArray = pack(type, v)

    companion object {
        const val I8 = 1; const val U8 = 2; const val I16 = 3; const val U16 = 4; const val I32 = 5; const val U32 = 6
        private const val I64 = 7; private const val U64 = 8; private const val TEXT = 0xFFFF; private const val ARRAY = 0x4000

        fun width(type: Int) = when (type) { I8, U8 -> 1; I16, U16 -> 2; I32, U32 -> 4; else -> 8 }
        fun pack(type: Int, v: Long): ByteArray = ByteBuffer.allocate(8).order(ByteOrder.LITTLE_ENDIAN).putLong(v).array().copyOf(width(type))

        private class Cell(val n: Long, val text: String? = null)

        private fun Reader.cell(type: Int): Cell = when {
            type == TEXT -> Cell(0, str())
            type and ARRAY != 0 -> { val each = width(type and ARRAY.inv()); skip((u32() * each).toInt()); Cell(0) }
            else -> Cell(when (type) {
                I8 -> u8().toByte().toLong(); U8 -> u8().toLong(); I16 -> u16().toShort().toLong(); U16 -> u16().toLong()
                I32 -> i32().toLong(); U32 -> u32(); I64, U64 -> u64()
                9, 10 -> { skip(8); u64() }
                else -> throw Told(say.badReply)
            })
        }

        /**
         * La lista entera, que viene toda seguida: no hay tamaños, así que hay que entender cada ajuste para llegar al
         * siguiente. Si alguno no se entiende, se devuelven los anteriores.
         */
        fun list(b: ByteArray): List<Prop> {
            val r = Reader(b)
            val out = ArrayList<Prop>()
            if (r.left < 8) return out
            r.skip(8)
            try {
                while (r.left >= 6) {
                    val code = r.u16(); val type = r.u16(); val writable = r.u8() == 1; val state = r.u8()
                    r.cell(type)
                    val now = r.cell(type)
                    var values = emptyList<Long>(); var range: LongProgression? = null
                    when (if (r.left > 0) r.u8() else 0) {
                        1 -> { val a = r.cell(type).n; val z = r.cell(type).n; val s = r.cell(type).n; if (z > a) range = a..z step s.coerceAtLeast(1) }
                        2 -> {
                            values = List(r.u16()) { r.cell(type).n }
                            // Las nuevas añaden otra lista con lo que se puede elegir ahora mismo, y esa es la buena.
                            if (r.left >= 2 && r.peek16() < 0x200) values = List(r.u16()) { r.cell(type).n }
                        }
                    }
                    out += Prop(code, type, writable, state, now.n, now.text, values, range)
                }
            } catch (e: RuntimeException) {
                Trace.add("Settings list cut short after ${out.size}: ${e.javaClass.simpleName}")
            } catch (e: Told) {
                Trace.add("Settings list cut short after ${out.size}")
            }
            return out
        }
    }
}

/** Lo que se puede ajustar desde el móvil, con los códigos en los que puede venir según el cuerpo. */
enum class Knob(vararg val codes: Int) {
    MODE(0x500E), APERTURE(0x5007), SHUTTER(0xD20D), ISO(0xD21E), EV(0x5010, 0xD224), WB(0x5005), KELVIN(0xD20F),
    DRIVE(0x5013), FOCUS(0x500A), AREA(0xD22C), METER(0x500B), FLASH(0x500C),
    FORMAT(0xD253), PACKING(0x5004), QUALITY(0xD252), SIZE(0xD203), ASPECT(0xD211), EFFECT(0xD21B), DRO(0xD201),
    MOVIE_FORMAT(0xD241), MOVIE_RATE(0xD242), SAVE_TO(0xD222), COPY_SIZE(0xD268), LIVE_QUALITY(0xD26A);

    companion object {
        /** Los que se giran con el dedo. */
        val DIALS = listOf(MODE, APERTURE, SHUTTER, ISO, EV, WB, KELVIN)
        /** Los que se eligen de una lista. [SAVE_TO] no está a propósito: en «solo el móvil», la foto no llega a la tarjeta. */
        val LISTS = listOf(DRIVE, FOCUS, AREA, METER, FLASH, FORMAT, PACKING, QUALITY, SIZE, ASPECT, DRO, EFFECT, MOVIE_FORMAT, MOVIE_RATE, COPY_SIZE, LIVE_QUALITY)
    }
}

/** Una foto fija de la cámara: todos sus ajustes en un momento dado. */
class Panel(props: List<Prop> = emptyList()) {
    private val all = props.associateBy { it.code }
    val known get() = all.isNotEmpty()

    operator fun get(k: Knob): Prop? = k.codes.asSequence().firstNotNullOfOrNull { all[it] }
    fun at(code: Int): Prop? = all[code]
    private fun now(code: Int) = all[code]?.now

    val battery get() = now(0xD218)?.toInt()?.takeIf { it in 0..100 }
    val recording get() = now(0xD21D) == 1L
    val saysRecording get() = 0xD21D in all
    /** Con el dial en vídeo, cámara lenta o sus variantes, el botón grande graba. */
    val movie get() = (now(0x500E) ?: 0).toInt().and(0xFFFF).let { it in 0x8050..0x805D || it in 0x8080..0x8093 && it != 0x8089 }
    val focus get() = when (now(0xD213)?.toInt()) { 2, 6 -> Focus.LOCKED; 3, 7 -> Focus.FAILED; 5 -> Focus.SEEKING; else -> Focus.NONE }
    /** Fotos hechas que esperan a que las recojamos. */
    val waiting get() = (now(0xD215) ?: 0) and 0x8000 != 0L
    val zoom get() = now(0xD25B) == 1L || (0xD25B !in all && 0xD25D in all)
    val zoomScale get() = now(0xD25C)?.let { it / 1000f }?.takeIf { it >= 1f }
    val manualFocus get() = now(0x500A) == 1L
    /** Segundos que lleva grabando. */
    val recorded get() = now(0xD261)?.toInt()
    /** Lo que queda en la tarjeta. */
    val shotsLeft get() = now(0xD249)?.toInt()?.takeIf { it in 0..99_999 }
    val hot get() = (now(0xD251) ?: 0) == 2L
    /** La copia que manda a cada disparo es la foto tal cual, no una reducida. */
    val fullCopies get() = now(0xD268) != 2L

    /** Dos fotos iguales son la misma: si la cámara no ha cambiado nada, en pantalla no hay nada que rehacer. */
    override fun equals(other: Any?) = other is Panel && other.all == all
    override fun hashCode() = all.hashCode()
    override fun toString() = all.values.joinToString(" ") { "%04X=%X%s".format(it.code, it.now, if (it.free) "+${it.values.size}" else "") }

    companion object {
        /** Tercios de punto, para los cuerpos que dicen «de tanto a tanto» en lugar de dar la lista. */
        private val STOPS = listOf(100, 110, 120, 140, 160, 180, 200, 220, 250, 280, 320, 350, 400, 450, 500, 560, 630, 710, 800, 900, 1000, 1100, 1300, 1400, 1600, 1800, 2000, 2200, 2500, 2900, 3200).map { it.toLong() }

        /** Entre qué se puede elegir, ordenado como en el anillo de un objetivo. */
        fun choices(k: Knob, p: Prop): List<Long> {
            val raw = p.values.ifEmpty { if (k == Knob.APERTURE) STOPS else p.range?.takeIf { r -> (r.last - r.first) / r.step <= 200 }?.toList().orEmpty() }
            val l = raw.filter { Value.valid(k, it) }.distinct()
            val sorted = when (k) {
                Knob.APERTURE, Knob.KELVIN, Knob.EV -> l.sorted()
                // Los ISO ampliados llevan una marca en los bits altos: cuenta solo el número.
                Knob.ISO -> l.sortedBy { if (it and 0xFFFFFF == 0xFFFFFFL) -1 else it and 0xFFFFFF }
                // Los nuevos listan decenas de escenas y variantes: una de cada.
                Knob.MODE -> l.distinctBy { Value.text(k, it) }
                // De lento a rápido, con «Bulb» al principio.
                Knob.SHUTTER -> l.sortedByDescending(Value::seconds)
                else -> l
            }
            return if (p.now in sorted || !Value.valid(k, p.now)) sorted else if (k in listOf(Knob.APERTURE, Knob.KELVIN, Knob.EV)) (sorted + p.now).sorted() else listOf(p.now) + sorted
        }
    }
}

enum class Focus { NONE, SEEKING, LOCKED, FAILED }

/** Cómo se leen los valores de la cámara. */
object Value {
    fun valid(k: Knob, v: Long) = when (k) {
        Knob.APERTURE -> v in 50..9900
        Knob.ISO -> v != 0L
        else -> true
    }

    fun seconds(v: Long): Double {
        val n = (v shr 16 and 0xFFFF).toDouble(); val d = (v and 0xFFFF).toDouble()
        return if (v == 0L) Double.MAX_VALUE else if (d == 0.0) Double.MAX_VALUE / 2 else n / d
    }

    fun text(k: Knob, v: Long): String = when (k) {
        Knob.APERTURE -> "f/" + Meta.trim((v / 10.0).roundToInt() / 10.0)
        Knob.SHUTTER -> if (v == 0L) say.bulb else {
            val n = v shr 16 and 0xFFFF; val d = v and 0xFFFF
            if (n == 1L && d > 1) "1/$d" else if (d == 0L) "?" else Meta.trim((n * 10.0 / d).roundToInt() / 10.0) + "\""
        }
        Knob.ISO -> (v and 0xFFFFFF).let { if (it == 0xFFFFFFL) say.auto else "$it" }
        Knob.EV -> ((v / 100.0).roundToInt() / 10.0).let { e -> (if (e > 0) "+" else if (e < 0) "−" else "") + Meta.trim(abs(e)) }
        Knob.KELVIN -> "$v K"
        Knob.MODE -> mode(v.toInt() and 0xFFFF)
        else -> name(k, v) ?: "#%X".format(v)
    }

    /** Si ese valor tiene nombre conocido. Los que no, no se ofrecen. */
    fun named(k: Knob, v: Long) = name(k, v) != null

    private fun name(k: Knob, v: Long): String? = if (k == Knob.DRIVE) bracket(v.toInt() and 0xFFFF) ?: say.value(k, v and 0xFFFF) else say.value(k, v)

    /** Los horquillados van escritos en el propio número: cuántas fotos y de cuánto en cuánto. */
    private fun bracket(v: Int): String? {
        val n = v shr 8 and 0xF; val step = v shr 4 and 0xF
        if (v shr 12 != 8 || n !in listOf(3, 5, 7, 9)) return null
        val ev = when (v and 0xF) { 6, 7 -> step / 10.0; 0, 1 -> when (step) { 1, 2, 3 -> step.toDouble(); 4 -> 1.3; 6 -> 1.5; 8 -> 1.7; else -> return null }; else -> return null }
        return "$n × ${Meta.trim(ev)} EV"
    }

    private fun mode(v: Int): String = when (v) {
        1 -> "M"; 2 -> "P"; 3 -> "A"; 4 -> "S"
        0x8050 -> say.movieMode("P"); 0x8051 -> say.movieMode("A"); 0x8052 -> say.movieMode("S"); 0x8053 -> say.movieMode("M")
        0x8054, 0x8088 -> say.movieMode(null); 0x8000 -> say.auto; 0x8001 -> say.auto + "+"
        in 0x8059..0x805D, in 0x8080..0x8087 -> "S&Q"
        0x8020 -> "MR"
        else -> say.sceneMode
    }
}
