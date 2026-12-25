package app.alphareimagined.core

import java.util.concurrent.PriorityBlockingQueue
import java.util.concurrent.atomic.AtomicLong
import kotlin.concurrent.thread
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException
import kotlinx.coroutines.CancellableContinuation
import kotlinx.coroutines.suspendCancellableCoroutine

/**
 * La cámara solo atiende una petición a la vez. Este carril las ordena por importancia
 * y descarta las miniaturas de celdas que ya han salido de pantalla antes de pedirlas.
 */
class Lane(name: String) {
    enum class Priority { OPEN, FETCH, BROWSE, IDLE }

    private class Task(val priority: Priority, val order: Long, val run: () -> Unit, val fail: () -> Unit) : Comparable<Task> {
        override fun compareTo(other: Task) = compareValuesBy(this, other, { it.priority.ordinal }, { it.order })
    }

    private val queue = PriorityBlockingQueue<Task>()
    private val seq = AtomicLong()
    @Volatile private var open = true
    private val worker = thread(isDaemon = true, name = name) {
        try {
            while (open) queue.take().run()
        } catch (_: InterruptedException) {
        }
        while (true) (queue.poll() ?: break).fail()
    }

    suspend fun <T> run(priority: Priority, block: () -> T): T = suspendCancellableCoroutine { c: CancellableContinuation<T> ->
        if (!open) { c.resumeWithException(java.io.IOException("Conexión cerrada")); return@suspendCancellableCoroutine }
        val task = Task(priority, seq.getAndIncrement(), {
            if (c.isActive) {
                val r = runCatching(block)
                if (c.isActive) r.fold({ c.resume(it) }, { c.resumeWithException(it) })
            }
        }, { if (c.isActive) c.resumeWithException(java.io.IOException("Conexión cerrada")) })
        queue.add(task)
        c.invokeOnCancellation { queue.remove(task) }
        if (!open && queue.remove(task)) task.fail()
    }

    fun close() {
        open = false
        worker.interrupt()
    }
}
