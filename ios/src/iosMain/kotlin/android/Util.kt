package android.util

class Size(val width: Int, val height: Int)
open class LruCache<K : Any, V : Any>(private var max: Int) {
    private val m = LinkedHashMap<K, V>(); private val l = platform.Foundation.NSRecursiveLock(); private var used = 0
    protected open fun sizeOf(key: K, value: V) = 1
    private inline fun <T> on(f: () -> T): T { l.lock(); try { return f() } finally { l.unlock() } }
    operator fun get(k: K): V? = on { m.remove(k)?.also { m[k] = it } }
    fun put(k: K, v: V): V? = on { val old = m.remove(k); if (old != null) used -= sizeOf(k, old); m[k] = v; used += sizeOf(k, v); trimToSize(max); old }
    fun remove(k: K): V? = on { m.remove(k)?.also { used -= sizeOf(k, it) } }
    fun trimToSize(n: Int) = on { while (used > n && m.isNotEmpty()) { val k = m.keys.first(); used -= sizeOf(k, m.remove(k)!!) } }
    fun evictAll() = on { m.clear(); used = 0 }
    fun size() = used
}
