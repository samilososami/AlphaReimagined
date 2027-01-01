package kotlin

import kotlin.concurrent.AtomicInt
import kotlin.math.roundToInt
import kotlin.math.roundToLong
import kotlin.native.identityHashCode
import kotlin.native.setUnhandledExceptionHook
import kotlin.reflect.KClass
import kotlinx.cinterop.alloc
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.ptr
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.IO as NativeIO
import platform.Foundation.NSCondition
import platform.Foundation.NSDate
import platform.Foundation.NSProcessInfo
import platform.Foundation.NSRecursiveLock
import platform.Foundation.NSThread
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Foundation.timeIntervalSince1970
import platform.posix.CLOCK_UPTIME_RAW
import platform.posix.clock_gettime_nsec_np

// En Android esto viene de java.lang, y se usa sin importarlo.

typealias Volatile = kotlin.concurrent.Volatile
@Target(AnnotationTarget.FIELD, AnnotationTarget.PROPERTY)
@OptIn(ExperimentalMultiplatform::class)
annotation class JvmField
annotation class JvmStatic

class InterruptedException(m: String? = null) : Exception(m)
class SecurityException(m: String? = null) : RuntimeException(m)
open class LinkageError(m: String? = null) : Error(m)

/** Un cerrojo por objeto. Compartirlos entre varios ahorraría memoria, pero podría dejar a dos hilos esperándose el uno al otro. */
private val locks = HashMap<Int, NSRecursiveLock>(); private val door = NSRecursiveLock()
@PublishedApi internal fun lockOf(x: Any): NSRecursiveLock { val k = x.identityHashCode(); door.lock(); try { return locks.getOrPut(k) { NSRecursiveLock() } } finally { door.unlock() } }
/** Como el de Java: el mismo hilo puede entrar dos veces. */
@OptIn(kotlin.contracts.ExperimentalContracts::class)
inline fun <R> synchronized(lock: Any, block: () -> R): R { kotlin.contracts.contract { callsInPlace(block, kotlin.contracts.InvocationKind.EXACTLY_ONCE) }; val l = lockOf(lock); l.lock(); try { return block() } finally { l.unlock() } }

object System {
    fun nanoTime(): Long = clock_gettime_nsec_np(CLOCK_UPTIME_RAW.toUInt()).toLong()
    fun currentTimeMillis(): Long = (NSDate().timeIntervalSince1970 * 1000).toLong()
    fun arraycopy(s: ByteArray, a: Int, d: ByteArray, b: Int, n: Int) { s.copyInto(d, b, a, a + n) }
    fun arraycopy(s: IntArray, a: Int, d: IntArray, b: Int, n: Int) { s.copyInto(d, b, a, a + n) }
    fun arraycopy(s: FloatArray, a: Int, d: FloatArray, b: Int, n: Int) { s.copyInto(d, b, a, a + n) }
    fun arraycopy(s: ShortArray, a: Int, d: ShortArray, b: Int, n: Int) { s.copyInto(d, b, a, a + n) }
}

object Math {
    const val PI = kotlin.math.PI
    fun abs(v: Double) = kotlin.math.abs(v); fun abs(v: Float) = kotlin.math.abs(v); fun abs(v: Int) = kotlin.math.abs(v)
    fun pow(a: Double, b: Double) = platform.posix.pow(a, b)
    fun sqrt(v: Double) = kotlin.math.sqrt(v); fun cbrt(v: Double) = platform.posix.cbrt(v); fun ceil(v: Double) = kotlin.math.ceil(v)
    fun round(v: Float): Int = if (v.isNaN()) 0 else v.roundToInt()
    fun round(v: Double): Long = if (v.isNaN()) 0 else v.roundToLong()
    fun toRadians(v: Double) = v / 180 * PI
    fun floorMod(a: Int, b: Int) = a.mod(b)
}

class Runtime private constructor() {
    fun availableProcessors() = NSProcessInfo.processInfo.activeProcessorCount.toInt()
    fun maxMemory() = NSProcessInfo.processInfo.physicalMemory.toLong() / 2
    companion object { private val one = Runtime(); fun getRuntime() = one }
}

/** Un hilo de verdad. Interrumpirlo despierta a las esperas de esta capa, que es lo único que se usa. */
class Thread(private val job: (() -> Unit)? = null, var name: String = "") {
    constructor(job: () -> Unit) : this(job, "")
    var isDaemon = true
    var priority = 5
    private val done = NSCondition(); private var over = false
    private val stop = AtomicInt(0)
    private var native: NSThread? = null
    fun start() {
        val t = NSThread { mine = this; try { job?.invoke() } catch (_: InterruptedException) {} finally { done.lock(); over = true; done.broadcast(); done.unlock() } }
        t.name = name; t.stackSize = 1_048_576u; native = t; t.start()
    }
    fun run() { job?.invoke() }
    fun interrupt() { stop.value = 1 }
    val isInterrupted get() = stop.value == 1
    val isAlive get() = native != null && !over
    fun join() { done.lock(); while (!over) done.wait(); done.unlock() }
    fun join(ms: Long) { val end = System.nanoTime() + ms * 1_000_000; done.lock(); while (!over && System.nanoTime() < end) done.waitUntilDate(NSDate.dateWithTimeIntervalSinceNow(.05)); done.unlock() }
    fun probe() { if (stop.compareAndSet(1, 0)) throw InterruptedException() }
    fun interface UncaughtExceptionHandler { fun uncaughtException(t: Thread, e: Throwable) }
    companion object {
        const val MAX_PRIORITY = 10
        private var last: UncaughtExceptionHandler? = null
        fun getDefaultUncaughtExceptionHandler() = last
        fun setDefaultUncaughtExceptionHandler(h: (Thread, Throwable) -> Unit) { setUnhandledExceptionHook { e -> h(currentThread(), e) } }
        fun currentThread(): Thread = mine ?: Thread(null, NSThread.currentThread.name ?: "main").also { mine = it }
        fun sleep(ms: Long) { val t = currentThread(); val end = System.nanoTime() + ms * 1_000_000; while (true) { t.probe(); val left = end - System.nanoTime(); if (left <= 0) break; platform.posix.usleep((minOf(left, 50_000_000) / 1000).toUInt()) } }
    }
}
@kotlin.native.concurrent.ThreadLocal private var mine: Thread? = null

/** De una clase solo se le pregunta el nombre, para el registro. */
class Kind0(val simpleName: String, val name: String)
val Any.javaClass: Kind0 get() = this::class.let { Kind0(it.simpleName ?: "Object", it.qualifiedName ?: "Object") }

val Dispatchers.IO: CoroutineDispatcher get() = Dispatchers.NativeIO

fun Number.toPlain() = toString()
val Throwable.stackText get() = stackTraceToString()
fun AutoCloseable.shut() = close()
