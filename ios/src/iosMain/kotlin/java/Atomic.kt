package java.util.concurrent.atomic

class AtomicInteger(v: Int = 0) {
    private val a = kotlin.concurrent.AtomicInt(v)
    fun get() = a.value; fun set(v: Int) { a.value = v }
    fun incrementAndGet() = a.addAndGet(1); fun getAndIncrement() = a.getAndAdd(1); fun decrementAndGet() = a.addAndGet(-1); fun getAndDecrement() = a.getAndAdd(-1)
    fun addAndGet(n: Int) = a.addAndGet(n); fun getAndAdd(n: Int) = a.getAndAdd(n); fun getAndSet(n: Int) = a.getAndSet(n); fun compareAndSet(x: Int, y: Int) = a.compareAndSet(x, y)
}
class AtomicLong(v: Long = 0) { private val a = kotlin.concurrent.AtomicLong(v); fun get() = a.value; fun set(v: Long) { a.value = v }; fun incrementAndGet() = a.addAndGet(1L); fun getAndIncrement() = a.getAndAdd(1L); fun addAndGet(n: Long) = a.addAndGet(n) }
class AtomicBoolean(v: Boolean = false) { private val a = kotlin.concurrent.AtomicInt(if (v) 1 else 0); fun get() = a.value == 1; fun set(v: Boolean) { a.value = if (v) 1 else 0 }; fun getAndSet(v: Boolean) = a.getAndSet(if (v) 1 else 0) == 1; fun compareAndSet(x: Boolean, y: Boolean) = a.compareAndSet(if (x) 1 else 0, if (y) 1 else 0) }
