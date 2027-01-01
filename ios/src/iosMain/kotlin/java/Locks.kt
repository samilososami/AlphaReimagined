package java.util.concurrent.locks

import java.util.concurrent.TimeUnit
import platform.Foundation.NSCondition
import platform.Foundation.NSDate
import platform.Foundation.dateWithTimeIntervalSinceNow

/** El cerrojo y sus esperas van juntos: NSCondition no deja entrar dos veces, así que se lleva la cuenta de quién está dentro. */
class ReentrantLock(fair: Boolean = false) {
    internal val c = NSCondition(); internal var owner: Thread? = null; internal var depth = 0
    fun lock() { val me = Thread.currentThread(); c.lock(); while (owner != null && owner !== me) c.wait(); owner = me; depth++; c.unlock() }
    fun unlock() { c.lock(); if (--depth == 0) { owner = null; c.broadcast() }; c.unlock() }
    fun tryLock(): Boolean { val me = Thread.currentThread(); c.lock(); val ok = owner == null || owner === me; if (ok) { owner = me; depth++ }; c.unlock(); return ok }
    fun newCondition() = Condition(this)
}
class Condition internal constructor(private val l: ReentrantLock) {
    private var turn = 0
    fun signalAll() { l.c.lock(); turn++; l.c.broadcast(); l.c.unlock() }
    fun signal() = signalAll()
    fun await() { await(Long.MAX_VALUE / 4, TimeUnit.NANOSECONDS) }
    fun await(n: Long, u: TimeUnit): Boolean {
        val me = Thread.currentThread(); val end = System.nanoTime() + u.toNanos(n); l.c.lock(); val was = turn; val d = l.depth; l.depth = 0; l.owner = null; l.c.broadcast()
        try { while (turn == was && System.nanoTime() < end) { me.probe(); l.c.waitUntilDate(NSDate.dateWithTimeIntervalSinceNow(.05)) }; return turn != was } finally { while (l.owner != null) l.c.wait(); l.owner = me; l.depth = d; l.c.unlock() }
    }
}
