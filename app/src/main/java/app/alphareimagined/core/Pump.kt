package app.alphareimagined.core

import java.io.Closeable
import java.util.concurrent.ArrayBlockingQueue
import kotlin.concurrent.thread

/**
 * Lo que llega de la cámara por un lado y lo que se escribe en el móvil por otro, a la vez: así ninguno de los dos espera
 * al otro. Entre medias hay unos pocos cubos; si se llenan todos, la lectura se para hasta que se vacíe uno.
 */
class Pump(private val to: Sink, buckets: Int = 6, private val size: Int = 1 shl 20) : Sink, Closeable {
    private class Bucket(val b: ByteArray) { var n = 0 }

    private val free = ArrayBlockingQueue<Bucket>(buckets)
    private var left = buckets
    private val full = ArrayBlockingQueue<Bucket>(buckets + 1)
    private val end = Bucket(ByteArray(0))
    @Volatile private var failure: Throwable? = null
    private var now: Bucket? = null
    private val worker = thread(name = "pump", isDaemon = true) {
        while (true) {
            val k = try { full.take() } catch (_: InterruptedException) { break }
            if (k === end) break
            // Si el destino falla se sigue vaciando: quien lee se entera en su próxima escritura.
            if (failure == null) try { to.write(k.b, 0, k.n) } catch (e: Throwable) { failure = e }
            k.n = 0
            free.put(k)
        }
    }

    override fun begin(total: Long) = to.begin(total)
    override fun coming(n: Int) = to.coming(n)

    /** Un cubo vacío: uno ya usado, uno nuevo si aún quedan o, si no, el primero que se vacíe. */
    private fun bucket() = free.poll() ?: if (left > 0) { left--; Bucket(ByteArray(size)) } else free.take()

    override fun write(buf: ByteArray, off: Int, len: Int) {
        failure?.let { throw it }
        var at = off
        var more = len
        while (more > 0) {
            val k = now ?: bucket().also { now = it }
            val n = minOf(more, size - k.n)
            System.arraycopy(buf, at, k.b, k.n, n)
            k.n += n; at += n; more -= n
            if (k.n == size) { full.put(k); now = null }
        }
    }

    /** Espera a que esté todo escrito. */
    fun finish() {
        now?.let { full.put(it) }; now = null
        full.put(end)
        worker.join()
        failure?.let { throw it }
    }

    override fun close() { worker.interrupt() }
}
