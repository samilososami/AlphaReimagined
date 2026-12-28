package app.alphareimagined.core

/** Una forma de juntar dos fotos. [swap], si va mejor con la segunda delante. */
class Proposal(val mix: Mix, val place: Place, val swap: Boolean, val score: Float)

private val BEINGS = setOf(Subject.PORTRAIT, Subject.PEOPLE, Subject.ANIMAL, Subject.ACTION)
/** Lo que llena bien una silueta: tiene textura por todas partes. */
val SCENES = listOf(Subject.LANDSCAPE, Subject.CITY, Subject.PLANT, Subject.WATER, Subject.NIGHT, Subject.SUNSET)
/** Lo que se recorta bien contra un paisaje. */
val SUBJECTS = listOf(Subject.PORTRAIT, Subject.ANIMAL, Subject.PEOPLE, Subject.ACTION, Subject.OBJECT, Subject.VEHICLE)

/**
 * Qué dobles exposiciones le van a estas dos fotos, de la mejor a la peor y sin repetir estilo. Decide lo que decidiría quien las hace: si
 * hay un sujeto recortable, dónde hay blancos que dejen pasar a la otra y dónde negros en los que se vean sus luces. [ra] y [rb] son su
 * ancho entre su alto.
 */
fun propose(a: Negative, b: Negative, ra: Float, rb: Float, sa: Subject? = null, sb: Subject? = null): List<Proposal> {
    val out = ArrayList<Proposal>()
    fun add(m: Mix, swap: Boolean, score: Float, p: Place = Place()) { out += Proposal(m, p, swap, score) }
    for (swap in listOf(false, true)) {
        val n = if (swap) b else a; val o = if (swap) a else b; val sn = if (swap) sb else sa; val so = if (swap) sa else sb
        val tie = if (swap) -.02f else 0f
        if (n.cut) {
            // Un sujeto grande y entero, y dentro algo que no sea otro sujeto ni casi todo blanco.
            val room = (n.share / .1f).coerceAtMost(1f); val busy = if (o.cut && so in BEINGS) .35f else 0f
            // Un horizonte de lado a lado no es un sujeto: recortado parece un trozo de papel.
            val strip = n.box!!.let { b -> if (b[2] - b[0] > .88f && b[3] - b[1] < .6f) .6f else 0f }
            add(Mix(Blend.SILHOUETTE), swap, .6f + .75f * room + (if (sn in BEINGS) .25f else 0f) + (if (so in SCENES) .15f else 0f) - busy - strip - .5f * o.bright + tie, n.fill(if (swap) ra else rb))
        }
        // Ramas contra el cielo, papel, niebla: lo claro de una deja ver la otra.
        add(Mix(Blend.SHADOWS), swap, .55f + .9f * n.bright.coerceAtMost(.6f) - 1.1f * (minOf(n.dark, .6f) * minOf(o.dark, .6f)) * 2 - (if (n.key < .3f && o.key < .3f) .7f else 0f) - 2.5f * (.24f - o.key).coerceAtLeast(0f) + tie)
        // Una noche con luces, o un fondo negro: solo entra lo que brilla.
        val night = n.key < .36f && o.key < .36f && n.dark > .25f && o.dark > .1f && n.bright < .04f && o.bright < .04f && so !in BEINGS && sn !in BEINGS
        add(Mix(Blend.LIGHTS), swap, .45f + .8f * n.dark.coerceAtMost(.8f) + (if (sn == Subject.NIGHT || night) .6f else 0f) - .6f * n.bright + tie - .01f)
    }
    add(Mix(Blend.ADD), false, .5f + (if (a.key < .32f && b.key < .32f) .5f else 0f) - .6f * maxOf(a.bright, b.bright))
    add(Mix(Blend.CLASSIC), false, .8f - .4f * kotlin.math.abs(a.key - b.key))
    val even = 1 - kotlin.math.abs(a.key - b.key)
    add(Mix(Blend.INKS), false, .5f + .4f * even + (if (a.cut || b.cut) .15f else 0f) - .5f * maxOf(a.dark, b.dark))
    if (a.cut && a.share < .32f) add(Mix(Blend.ECHO, kind = if (a.box!![0] + a.box[2] > 1f) 1 else 0), false, if (a.share < .06f) .85f else .6f)
    return out.groupBy { it.mix.blend }.map { (_, l) -> l.maxBy { it.score } }.sortedByDescending { it.score }
}
