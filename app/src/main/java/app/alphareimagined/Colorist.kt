package app.alphareimagined

import android.graphics.Bitmap
import app.alphareimagined.core.Gamma
import app.alphareimagined.core.Glance
import app.alphareimagined.core.Plate
import app.alphareimagined.core.Taste
import app.alphareimagined.core.Trace
import app.alphareimagined.data.Eye
import app.alphareimagined.data.Look
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive

/** Elige LUT para un vídeo: mira qué hay en él, prueba de verdad los que más pegan y se queda con los que mejor quedan. */
class Colorist(private val eye: Eye, private val taste: Taste) {
    /** [step] va diciendo por dónde va. [mine] son los importados: de esos no se sabe para qué van bien, así que se prueban siempre. */
    suspend fun think(frames: List<Frame>, g: Gamma, scale: Pair<Float, Float>, looks: List<Look>, mine: List<Look>, step: (Advice) -> Unit): Advice {
        val start = System.nanoTime()
        fun see(p: Plate, x: IntArray) = eye.look(Bitmap.createBitmap(x, p.width, p.height, Bitmap.Config.ARGB_8888))
        val plates = frames.map { Plate.of(it.pixels, it.width, it.height, g, scale) }
        // Primero, qué hay y con cuánta luz: con ella en su sitio se reconoce mejor.
        val rough = plates.map { currentCoroutineContext().ensureActive(); see(it, it.print(null)) }
        val dark = Taste.key(plates.map { it.light }) < Taste.DARK
        val night = taste.scene(rough, dark).let { (it["night"] ?: 0f) > 1f || (it["neon"] ?: 0f) > 1.5f }
        val stops = Taste.stops(plates.map { it.light }, night)
        val lit = plates.map { it.exposed(stops) }
        val prints = if (stops == 0f) rough else lit.map { currentCoroutineContext().ensureActive(); see(it, it.print(null)) }
        val scene = taste.scene(prints, dark)
        val named = scene.entries.filter { it.value > 1f && it.key !in QUIET }.sortedByDescending { it.value }.take(3).map { it.key }
        // De todos, los que más pegan con la escena.
        val fits = looks.associateWith { Taste.fit(it.fits, scene) }
        val short = looks.sortedByDescending { fits.getValue(it) }.take(SHORT) + mine.take(12)
        // Se prueban en dos fotogramas que no se parezcan.
        val other = prints.indices.minByOrNull { Glance(prints[it]).like(Glance(prints[0])) } ?: 0
        val on = listOf(0, other).distinct().map { lit[it] to lit[it].print(null) }
        val score = HashMap<Look, Float>(); val worn = HashMap<Look, Glance>()
        for (l in short) {
            currentCoroutineContext().ensureActive()
            step(Advice(named, emptyList(), stops, l, false))
            var sum = 0f
            for ((plate, plain) in on) { val x = plate.print(l.mini); val e = see(plate, x); if (l !in worn) worn[l] = Glance(e); sum += taste.like(e) - Taste.far(plain, x) }
            score[l] = sum / on.size + FIT * (fits[l] ?: 0f)
        }
        val best = ArrayList<Look>()
        for (l in short.sortedByDescending { score.getValue(it) }) {
            // Tres que se distingan: uno por paquete, y si dos dejan casi la misma imagen, sobra uno.
            if (best.any { worn.getValue(it).like(worn.getValue(l)) > ALIKE } || best.any { it.pack == l.pack }) continue
            best += l; if (best.size == 3) break
        }
        Trace.add("Suggested for ${named.joinToString()}: ${best.joinToString { it.name }}, $stops stops, ${short.size} tried in ${(System.nanoTime() - start) / 1_000_000} ms")
        return Advice(named, best, stops)
    }

    private companion object {
        /** Cuántos LUTs se prueban de verdad. Con todos tardaría el triple para acabar en los mismos. */
        const val SHORT = 38
        /** Lo que pesa que vaya con la escena frente a que quede bien. */
        const val FIT = .55f
        const val ALIKE = .992f
        /** Rasgos que sirven para elegir pero no dicen nada al contarlos. */
        val QUIET = setOf("mono", "vintage", "soft", "vivid")
    }
}
