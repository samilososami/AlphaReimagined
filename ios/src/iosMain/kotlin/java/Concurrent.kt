package java.util.concurrent

import kotlinx.coroutines.CloseableCoroutineDispatcher
import platform.Foundation.NSCondition
import platform.Foundation.NSDate
import platform.Foundation.NSRecursiveLock
import platform.Foundation.dateWithTimeIntervalSinceNow

enum class TimeUnit(private val ns: Long) { NANOSECONDS(1), MICROSECONDS(1_000), MILLISECONDS(1_000_000), SECONDS(1_000_000_000), MINUTES(60_000_000_000); fun toNanos(n: Long) = n * ns; fun toMillis(n: Long) = n * ns / 1_000_000; fun sleep(n: Long) = Thread.sleep(toMillis(n)) }

/** Espera a que pase algo, y se despierta también si interrumpen al hilo. */
internal class Gate {
    val c = NSCondition()
    inline fun <T> within(f: () -> T): T { c.lock(); try { return f() } finally { c.unlock() } }
    fun wake() = c.broadcast()
    /** Dentro de [within]. false si se acaba el tiempo. */
    inline fun until(ns: Long = Long.MAX_VALUE, ok: () -> Boolean): Boolean { val me = Thread.currentThread(); val end = if (ns == Long.MAX_VALUE) ns else System.nanoTime() + ns; while (!ok()) { me.probe(); if (System.nanoTime() >= end) return false; c.waitUntilDate(NSDate.dateWithTimeIntervalSinceNow(minOf(.05, (end - System.nanoTime()).coerceAtLeast(0) / 1e9 + .0001))) }; return true }
}

abstract class BlockingBase<T>(private val cap: Int) {
    internal val g = Gate(); internal val q = ArrayList<T>()
    protected open fun next(): Int = 0
    fun put(x: T) { g.within { g.until { q.size < cap }; q += x; g.wake() } }
    fun add(x: T): Boolean { if (!offer(x)) throw IllegalStateException("Queue full"); return true }
    fun offer(x: T): Boolean = g.within { if (q.size >= cap) false else { q += x; g.wake(); true } }
    fun offer(x: T, n: Long, u: TimeUnit): Boolean = g.within { if (!g.until(u.toNanos(n)) { q.size < cap }) false else { q += x; g.wake(); true } }
    fun take(): T = g.within { g.until { q.isNotEmpty() }; q.removeAt(next()).also { g.wake() } }
    fun poll(): T? = g.within { if (q.isEmpty()) null else q.removeAt(next()).also { g.wake() } }
    fun poll(n: Long, u: TimeUnit): T? = g.within { if (!g.until(u.toNanos(n)) { q.isNotEmpty() }) null else q.removeAt(next()).also { g.wake() } }
    fun peek(): T? = g.within { if (q.isEmpty()) null else q[next()] }
    fun remove(x: T): Boolean = g.within { q.indexOfFirst { it === x }.let { if (it < 0) false else { q.removeAt(it); g.wake(); true } } }
    fun clear() = g.within { q.clear(); g.wake() }
    fun isEmpty() = g.within { q.isEmpty() }
    val size get() = g.within { q.size }
}
class ArrayBlockingQueue<T>(cap: Int) : BlockingBase<T>(cap)
class LinkedBlockingQueue<T>(cap: Int = Int.MAX_VALUE) : BlockingBase<T>(cap)
class PriorityBlockingQueue<T : Comparable<T>> : BlockingBase<T>(Int.MAX_VALUE) { override fun next(): Int { var b = 0; for (i in 1 until q.size) if (q[i] < q[b]) b = i; return b } }

class Semaphore(private var n: Int) {
    private val g = Gate()
    fun acquire() { g.within { g.until { n > 0 }; n-- } }
    fun tryAcquire(): Boolean = g.within { if (n > 0) { n--; true } else false }
    fun tryAcquire(t: Long, u: TimeUnit): Boolean = g.within { if (g.until(u.toNanos(t)) { n > 0 }) { n--; true } else false }
    fun release() { g.within { n++; g.wake() } }
    fun drainPermits(): Int = g.within { n.also { n = 0 } }
}
class CountDownLatch(private var n: Int) { private val g = Gate(); fun countDown() { g.within { n--; g.wake() } }; fun await() { g.within { g.until { n <= 0 } } }; fun await(t: Long, u: TimeUnit): Boolean = g.within { g.until(u.toNanos(t)) { n <= 0 } } }

/** Un mapa con llave. Al recorrerlo se recorre una copia. */
class ConcurrentHashMap<K, V>(o: Map<K, V> = emptyMap()) : MutableMap<K, V> {
    private val l = NSRecursiveLock(); private val m = HashMap(o)
    private inline fun <T> on(f: () -> T): T { l.lock(); try { return f() } finally { l.unlock() } }
    override val entries: MutableSet<MutableMap.MutableEntry<K, V>> get() = on { HashMap(m).entries }
    override val keys: MutableSet<K> get() = on { HashSet(m.keys) }
    override val values: MutableCollection<V> get() = on { ArrayList(m.values) }
    override val size get() = on { m.size }
    override fun isEmpty() = on { m.isEmpty() }
    override fun containsKey(key: K) = on { m.containsKey(key) }
    override fun containsValue(value: V) = on { m.containsValue(value) }
    override fun get(key: K): V? = on { m[key] }
    override fun put(key: K, value: V): V? = on { m.put(key, value) }
    override fun putAll(from: Map<out K, V>) = on { m.putAll(from) }
    override fun remove(key: K): V? = on { m.remove(key) }
    override fun clear() = on { m.clear() }
    fun putIfAbsent(k: K, v: V): V? = on { m[k] ?: run { m[k] = v; null } }
    fun getOrDefault(k: K, v: V): V = on { m[k] ?: v }
    fun <A> newKeySet() = HashSet<A>()
}

fun interface ThreadFactory { fun newThread(r: Runnable): Thread }
fun interface Runnable { fun run() }
/** Solo se usa para tener un hilo propio para las corrutinas. */
class ExecutorService internal constructor(internal val d: CloseableCoroutineDispatcher) { fun shutdown() = d.close() }
object Executors {
    fun newSingleThreadExecutor(f: ThreadFactory? = null) = ExecutorService(kotlinx.coroutines.newSingleThreadContext("one"))
    fun newSingleThreadExecutor(f: (Runnable) -> Thread) = ExecutorService(kotlinx.coroutines.newSingleThreadContext("one"))
    fun newFixedThreadPool(n: Int) = ExecutorService(kotlinx.coroutines.newFixedThreadPoolContext(n, "pool"))
}
