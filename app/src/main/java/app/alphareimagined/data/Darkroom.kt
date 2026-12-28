package app.alphareimagined.data

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Shader
import app.alphareimagined.core.Blend
import app.alphareimagined.core.Mix
import app.alphareimagined.core.Negative
import app.alphareimagined.core.Place
import app.alphareimagined.core.Twice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext

/** Junta dos fotos por franjas, varias a la vez. Lo mismo hace la vista previa que la foto entera: solo cambia el tamaño. */
object Darkroom {
    private const val ROWS = 48

    /** Coloca una foto de [bw] por [bh] sobre otra de [w] por [h]. */
    fun lay(bw: Int, bh: Int, w: Int, h: Int, p: Place) = Matrix().apply {
        val s = maxOf(w / bw.toFloat(), h / bh.toFloat()) * p.zoom
        setTranslate(-bw / 2f, -bh / 2f); postScale(if (p.flip) -s else s, s); postRotate(p.turn); postTranslate(p.x * w, p.y * h)
    }

    /** La propia foto, reflejada hacia abajo, hacia un lado o las dos cosas. */
    private fun mirror(w: Int, h: Int, kind: Int) = Matrix().apply { setScale(if (kind == 0) 1f else -1f, if (kind == 1) 1f else -1f, w / 2f, h / 2f) }

    /**
     * [a] manda en el tamaño. [b] se repite en espejo más allá de sus bordes, así que moverla nunca deja huecos. Escribe en [out], que puede
     * ser la propia [a] salvo en el reflejo, que lee de otras filas.
     */
    suspend fun develop(a: Bitmap, b: Bitmap?, n: Negative, m: Mix, p: Place, out: Bitmap = Bitmap.createBitmap(a.width, a.height, Bitmap.Config.ARGB_8888), step: (Float) -> Unit = {}): Bitmap = withContext(Dispatchers.Default) {
        val w = a.width; val h = a.height; require(!(m.blend == Blend.MIRROR && out === a))
        val second = if (m.blend == Blend.MIRROR) a else if (m.blend.solo) null else b ?: a
        val shader = second?.let { s -> BitmapShader(s, Shader.TileMode.MIRROR, Shader.TileMode.MIRROR).apply { setLocalMatrix(if (m.blend == Blend.MIRROR) mirror(w, h, m.kind) else lay(s.width, s.height, w, h, p)) } }
        val lanes = Runtime.getRuntime().availableProcessors().coerceIn(1, 6); val next = java.util.concurrent.atomic.AtomicInteger(); val all = (h + ROWS - 1) / ROWS; val done = java.util.concurrent.atomic.AtomicInteger()
        coroutineScope {
            List(minOf(lanes, all)) {
                async {
                    val x = IntArray(w * ROWS); val y = IntArray(w * ROWS); val o = IntArray(w * ROWS); val work = Twice.Work(w)
                    val part = shader?.let { Bitmap.createBitmap(w, ROWS, Bitmap.Config.ARGB_8888) }; val canvas = part?.let(::Canvas)
                    val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { this.shader = shader }
                    while (true) {
                        ensureActive()
                        val k = next.getAndIncrement(); if (k >= all) break
                        val top = k * ROWS; val rows = minOf(ROWS, h - top)
                        a.getPixels(x, 0, w, 0, top, w, rows)
                        if (canvas != null) { canvas.save(); canvas.translate(0f, -top.toFloat()); canvas.drawPaint(paint); canvas.restore(); part.getPixels(y, 0, w, 0, 0, w, rows) }
                        for (r in 0 until rows) Twice.row(m, n, x, y, o, r * w, w, (top + r + .5f) / h, work)
                        out.setPixels(o, 0, w, 0, top, w, rows)
                        step(done.incrementAndGet() / all.toFloat())
                    }
                    part?.recycle()
                }
            }.awaitAll()
        }
        out
    }
}
