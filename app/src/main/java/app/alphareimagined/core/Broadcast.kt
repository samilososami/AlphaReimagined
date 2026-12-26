package app.alphareimagined.core

import java.io.Closeable
import java.io.IOException
import java.io.OutputStream
import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.ServerSocket
import java.net.Socket
import java.security.SecureRandom
import java.util.concurrent.atomic.AtomicInteger
import java.util.concurrent.locks.ReentrantLock
import kotlin.concurrent.thread
import kotlin.concurrent.withLock

/**
 * Emite la imagen en la red local para que la abra cualquier navegador u OBS. La dirección lleva una clave al azar: solo
 * la ve quien la tenga.
 */
class Broadcast(private val title: String, ports: IntRange = 8088..8098) : Closeable {
    private val key = SecureRandom().let { r -> String(CharArray(6) { "abcdefghjkmnpqrstuvwxyz23456789"[r.nextInt(31)] }) }
    private val server = ports.firstNotNullOfOrNull { p -> runCatching { ServerSocket(p) }.getOrNull() } ?: ServerSocket(0)
    private val lock = ReentrantLock()
    private val fresh = lock.newCondition()
    private var latest: ByteArray? = null
    private var number = 0L
    @Volatile private var open = true
    private val viewers = AtomicInteger()
    val port get() = server.localPort
    val watching get() = viewers.get()

    init {
        thread(isDaemon = true, name = "broadcast") {
            while (open) {
                val s = try { server.accept() } catch (_: IOException) { break }
                thread(isDaemon = true, name = "viewer") { s.use { runCatching { serve(it) } } }
            }
        }
    }

    fun offer(jpeg: ByteArray) = lock.withLock { latest = jpeg; number++; fresh.signalAll() }

    fun address(host: String) = "http://$host:$port/$key"

    private fun serve(s: Socket) {
        s.soTimeout = 8000
        s.tcpNoDelay = true
        val line = StringBuilder()
        val i = s.getInputStream()
        while (line.length < 2048) { val c = i.read(); if (c < 0 || c == '\n'.code) break; line.append(c.toChar()) }
        val path = line.split(' ').getOrNull(1)?.substringBefore('?')?.trimEnd('/').orEmpty()
        val o = s.getOutputStream()
        when (path) {
            "/$key" -> o.reply("text/html; charset=utf-8", page().toByteArray())
            "/$key/shot.jpg" -> { val f = lock.withLock { latest }; if (f == null) o.missing() else o.reply("image/jpeg", f) }
            "/$key/video" -> stream(o)
            else -> o.missing()
        }
    }

    private fun OutputStream.head(status: String, vararg lines: String) = write(("HTTP/1.1 $status\r\n" + lines.joinToString("") { "$it\r\n" } + "Cache-Control: no-store\r\nConnection: close\r\n\r\n").toByteArray())
    private fun OutputStream.reply(type: String, b: ByteArray) { head("200 OK", "Content-Type: $type", "Content-Length: ${b.size}"); write(b); flush() }
    private fun OutputStream.missing() { head("404 Not Found", "Content-Length: 0"); flush() }

    private fun stream(o: OutputStream) {
        viewers.incrementAndGet()
        try {
            o.head("200 OK", "Content-Type: multipart/x-mixed-replace; boundary=alpha")
            var last = -1L
            while (open) {
                val f = lock.withLock {
                    if (number == last && !fresh.await(5, java.util.concurrent.TimeUnit.SECONDS)) null else { last = number; latest }
                } ?: continue
                // Todo de una vez: así el navegador pinta el fotograma en cuanto llega.
                val head = "--alpha\r\nContent-Type: image/jpeg\r\nContent-Length: ${f.size}\r\n\r\n".toByteArray()
                o.write(head + f + "\r\n".toByteArray()); o.flush()
            }
        } finally { viewers.decrementAndGet() }
    }

    private fun page() = """<!doctype html><meta charset=utf-8><meta name=viewport content="width=device-width"><title>$title</title>
<style>html,body{margin:0;height:100%;background:#000}img{width:100%;height:100%;object-fit:contain;display:block}</style><img src="/$key/video" alt="$title">"""

    override fun close() { open = false; runCatching { server.close() }; lock.withLock { fresh.signalAll() } }

    companion object {
        /** Direcciones del móvil a las que puede llegar otro equipo. La red de la cámara no cuenta: ahí no hay nadie más. */
        fun hosts(): List<String> = runCatching {
            NetworkInterface.getNetworkInterfaces().asSequence().filter { it.isUp && !it.isLoopback && !it.name.startsWith("rmnet") && !it.name.startsWith("ccmni") }
                .flatMap { it.inetAddresses.asSequence() }.filterIsInstance<Inet4Address>().filter(InetAddress::isSiteLocalAddress)
                .mapNotNull { it.hostAddress }.filter { !it.startsWith("192.168.122.") }.toList()
        }.getOrDefault(emptyList())
    }
}
