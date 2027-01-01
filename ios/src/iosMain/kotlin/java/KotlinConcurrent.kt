package kotlin.concurrent

import java.util.concurrent.locks.ReentrantLock

fun thread(start: Boolean = true, isDaemon: Boolean = false, name: String? = null, priority: Int = -1, block: () -> Unit): Thread = Thread(block, name ?: "").also { if (start) it.start() }
inline fun <T> ReentrantLock.withLock(f: () -> T): T { lock(); try { return f() } finally { unlock() } }
