package app.alphareimagined.data

import ai.onnxruntime.OnnxTensor
import ai.onnxruntime.OrtEnvironment
import ai.onnxruntime.OrtSession
import android.app.ActivityManager
import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.system.Os
import app.alphareimagined.core.Glance
import app.alphareimagined.core.Trace
import java.io.Closeable
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.nio.channels.FileChannel

/**
 * El modelo que mira las fotos: SigLIP 2 de Google, comprimido a 4 bits y metido en la propia app (`tools/vision.py`).
 * Convierte una miniatura en su huella. No usa la red ni sale nada del móvil.
 */
class Eye private constructor(private val session: OrtSession) : Closeable {
    private val env = OrtEnvironment.getEnvironment()
    private val pixels = IntArray(SIDE * SIDE)
    private val input = ByteBuffer.allocateDirect(3 * SIDE * SIDE * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()

    fun look(b: Bitmap): ShortArray {
        val s = if (b.width == SIDE && b.height == SIDE) b else Bitmap.createScaledBitmap(b, SIDE, SIDE, true)
        s.getPixels(pixels, 0, SIDE, 0, 0, SIDE, SIDE)
        // Primero todo el rojo, luego el verde y el azul, entre -1 y 1.
        for ((c, shift) in intArrayOf(16, 8, 0).withIndex()) for (i in pixels.indices) input.put(c * pixels.size + i, (pixels[i] shr shift and 255) / 127.5f - 1f)
        input.rewind()
        OnnxTensor.createTensor(env, input, longArrayOf(1, 3, SIDE.toLong(), SIDE.toLong())).use { t ->
            session.run(mapOf(session.inputNames.first() to t)).use { r ->
                val out = (r[0] as OnnxTensor).floatBuffer
                return Glance.of(FloatArray(out.remaining()).also { out.get(it) })
            }
        }
    }

    override fun close() = session.close()

    companion object {
        /** Cambia con el modelo: las huellas de uno no valen para otro. */
        const val VERSION = 1
        private const val SIDE = 256

        /** Hace falta un móvil de 64 bits con memoria suficiente. */
        fun able(context: Context) = Build.SUPPORTED_ABIS.firstOrNull() in setOf("arm64-v8a", "x86_64") &&
            !context.getSystemService(ActivityManager::class.java).isLowRamDevice

        /** null si este móvil no puede con él. */
        fun open(context: Context): Eye? = try {
            // El interruptor que documenta Microsoft; hay que ponerlo antes de tocar la librería.
            Os.setenv("ORT_DISABLE_TELEMETRY", "1", true)
            // Se lee desde el propio APK, sin copiarlo antes a ningún sitio.
            val model = context.assets.openFd("vision/eye.onnx").use { f -> f.createInputStream().channel.use { it.map(FileChannel.MapMode.READ_ONLY, f.startOffset, f.length) } }
            open(model)
        } catch (e: Exception) {
            Trace.add("Photo recognition unavailable: ${e.javaClass.simpleName} ${e.message}"); null
        } catch (e: LinkageError) {
            Trace.add("Photo recognition unavailable: ${e.javaClass.simpleName} ${e.message}"); null
        }

        internal fun open(model: ByteBuffer): Eye = OrtSession.SessionOptions().use { o ->
            o.setIntraOpNumThreads(minOf(4, Runtime.getRuntime().availableProcessors()))
            // Entre foto y foto los hilos duermen en vez de esperar dando vueltas: gasta menos batería.
            o.addConfigEntry("session.intra_op.allow_spinning", "0")
            Eye(OrtEnvironment.getEnvironment().createSession(model, o))
        }
    }
}
