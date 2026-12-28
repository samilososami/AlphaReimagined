package app.alphareimagined.data

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.content.Context
import android.graphics.Bitmap
import android.system.Os
import app.alphareimagined.core.Chart
import app.alphareimagined.core.Trace
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/** El modelo que separa al sujeto del fondo: U²-Net en su versión pequeña (Qin y otros, Apache 2.0). Va en la app y no usa la red. */
class Scissors private constructor(private val session: OrtSession) : Closeable {
    private val env = OrtEnvironment.getEnvironment()

    /** Cuánto es del sujeto cada punto, de 0 a 1, en una imagen de [w] por [h]. */
    @Synchronized
    fun cut(b: Bitmap, w: Int, h: Int): FloatArray {
        val s = Bitmap.createScaledBitmap(b, SIDE, SIDE, true); val x = IntArray(SIDE * SIDE); s.getPixels(x, 0, SIDE, 0, 0, SIDE, SIDE)
        val top = x.maxOf { maxOf(it shr 16 and 255, it shr 8 and 255, it and 255) }.coerceAtLeast(1).toFloat()
        val input = ByteBuffer.allocateDirect(3 * x.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        for (c in 0..2) for (i in x.indices) input.put(c * x.size + i, ((x[i] shr (16 - 8 * c) and 255) / top - MEAN[c]) / SPREAD[c])
        val out = OnnxTensor.createTensor(env, input, longArrayOf(1, 3, SIDE.toLong(), SIDE.toLong())).use { t ->
            session.run(mapOf(session.inputNames.first() to t), setOf(session.outputNames.first())).use { r -> (r[0] as OnnxTensor).floatBuffer.let { f -> FloatArray(f.remaining()).also(f::get) } }
        }
        val low = out.min(); val span = (out.max() - low).coerceAtLeast(1e-6f)
        val small = Chart(SIDE, SIDE, FloatArray(out.size) { (out[it] - low) / span })
        val o = FloatArray(w * h); val row = FloatArray(w)
        for (y in 0 until h) { small.row((y + .5f) / h, row); row.copyInto(o, y * w) }
        return o
    }

    override fun close() = session.close()

    companion object {
        private const val SIDE = 320
        private val MEAN = floatArrayOf(.485f, .456f, .406f); private val SPREAD = floatArrayOf(.229f, .224f, .225f)

        /** null si este móvil no puede con él. */
        fun open(context: Context): Scissors? = if (!Eye.able(context)) null else try {
            Os.setenv("ORT_DISABLE_TELEMETRY", "1", true)
            val model = context.assets.openFd("vision/cut.onnx").use { f -> f.createInputStream().channel.use { it.map(FileChannel.MapMode.READ_ONLY, f.startOffset, f.length) } }
            OrtSession.SessionOptions().use { o ->
                o.setIntraOpNumThreads(minOf(4, Runtime.getRuntime().availableProcessors())); o.addConfigEntry("session.intra_op.allow_spinning", "0")
                Scissors(OrtEnvironment.getEnvironment().createSession(model, o))
            }
        } catch (e: Exception) { Trace.add("Subject cut-out unavailable: ${e.javaClass.simpleName} ${e.message}"); null } catch (e: LinkageError) { Trace.add("Subject cut-out unavailable: ${e.javaClass.simpleName} ${e.message}"); null }
    }
}
