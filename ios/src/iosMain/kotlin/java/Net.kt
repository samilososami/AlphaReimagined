package java.net

import java.io.*
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import kotlinx.cinterop.*
import platform.Foundation.*
import platform.darwin.NSObject
import platform.darwin.freeifaddrs
import platform.darwin.getifaddrs
import platform.darwin.ifaddrs
import platform.posix.*

open class SocketException(m: String? = null) : IOException(m)
class ConnectException(m: String? = null) : SocketException(m)
class NoRouteToHostException(m: String? = null) : SocketException(m)
class SocketTimeoutException(m: String? = null) : InterruptedIOException0(m)
open class InterruptedIOException0(m: String? = null) : IOException(m)
class UnknownHostException(m: String? = null) : IOException(m)
class MalformedURLException(m: String? = null) : IOException(m)

open class InetAddress(val hostAddress: String) { val isLoopbackAddress get() = hostAddress.startsWith("127."); val isSiteLocalAddress get() = hostAddress.startsWith("10.") || hostAddress.startsWith("192.168.") || Regex("172\\.(1[6-9]|2\\d|3[01])\\..*").matches(hostAddress); val isLinkLocalAddress get() = hostAddress.startsWith("169.254."); override fun toString() = "/$hostAddress"; companion object { fun getByName(h: String) = Inet4Address(h) } }
class Inet4Address(h: String) : InetAddress(h)
class InetSocketAddress(val hostName: String, val port: Int) { constructor(a: InetAddress, p: Int) : this(a.hostAddress, p); val address get() = InetAddress.getByName(hostName) }

private fun why() = strerror(errno)?.toKString() ?: "error $errno"

class Socket internal constructor(private var h: Int) : Closeable {
    constructor() : this(-1)
    constructor(host: String, port: Int) : this() { connect(InetSocketAddress(host, port), 10_000) }
    private var wait = 0; private var nodelay = false; private var rcv = 0
    val isConnected get() = h >= 0; val isClosed get() = h < 0
    var tcpNoDelay: Boolean get() = nodelay; set(v) { nodelay = v; if (h >= 0) opt(IPPROTO_TCP, TCP_NODELAY, if (v) 1 else 0) }
    var receiveBufferSize: Int get() = rcv; set(v) { rcv = v; if (h >= 0) opt(SOL_SOCKET, SO_RCVBUF, v) }
    var sendBufferSize = 0; var keepAlive = false; var reuseAddress = false
    var soTimeout: Int get() = wait; set(v) { wait = v }
    private fun opt(l: Int, o: Int, v: Int) = memScoped { val x = alloc<IntVar>(); x.value = v; setsockopt(h, l, o, x.ptr, 4u) }
    fun connect(a: InetSocketAddress, timeout: Int = 0) {
        val f = socket(AF_INET, SOCK_STREAM, 0); if (f < 0) throw SocketException(why()); h = f
        opt(SOL_SOCKET, SO_NOSIGPIPE, 1); if (nodelay) tcpNoDelay = true; if (rcv > 0) receiveBufferSize = rcv
        try { memScoped {
            val s = alloc<sockaddr_in>(); s.sin_len = sizeOf<sockaddr_in>().toUByte(); s.sin_family = AF_INET.toUByte(); s.sin_port = ((a.port shl 8 and 0xFF00) or (a.port shr 8 and 255)).toUShort()
            if (platform.darwin.inet_pton(AF_INET, a.hostName, s.sin_addr.ptr) != 1) { val e = gethostbyname(a.hostName) ?: throw UnknownHostException(a.hostName); s.sin_addr.s_addr = e.pointed.h_addr_list!![0]!!.reinterpret<UIntVar>().pointed.value }
            val was = fcntl(f, F_GETFL, 0); fcntl(f, F_SETFL, was or O_NONBLOCK)
            if (connect(f, s.ptr.reinterpret(), sizeOf<sockaddr_in>().toUInt()) != 0) {
                if (errno != EINPROGRESS) throw ConnectException(why())
                val p = alloc<pollfd>(); p.fd = f; p.events = POLLOUT.toShort(); val r = poll(p.ptr, 1u, if (timeout > 0) timeout else -1)
                if (r == 0) throw SocketTimeoutException("connect timed out"); val e = alloc<IntVar>(); val n = alloc<UIntVar>(); n.value = 4u; getsockopt(f, SOL_SOCKET, SO_ERROR, e.ptr, n.ptr)
                if (e.value != 0) throw (if (e.value == EHOSTUNREACH || e.value == ENETUNREACH) NoRouteToHostException(strerror(e.value)?.toKString()) else ConnectException(strerror(e.value)?.toKString()))
            }
            fcntl(f, F_SETFL, was)
        } } catch (e: Throwable) { close(); throw e }
    }
    private val inp = object : InputStream() {
        override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 255 }
        override fun read(b: ByteArray, o: Int, n: Int): Int {
            if (n == 0) return 0; val f = h; if (f < 0) throw SocketException("Socket closed")
            if (wait > 0) memScoped { val p = alloc<pollfd>(); p.fd = f; p.events = POLLIN.toShort(); if (poll(p.ptr, 1u, wait) == 0) throw SocketTimeoutException("Read timed out") }
            while (true) { val r = b.usePinned { recv(f, it.addressOf(o), n.toULong(), 0) }; if (r < 0 && errno == EINTR) continue; if (r < 0) throw SocketException(if (h < 0) "Socket closed" else why()); return if (r == 0L) (if (h < 0) throw SocketException("Socket closed") else -1) else r.toInt() }
        }
        override fun available(): Int = memScoped { val n = alloc<IntVar>(); if (ioctl(h, FIONREAD0, n.ptr) < 0) 0 else n.value }
        override fun close() = this@Socket.close()
    }
    private val out = object : OutputStream() {
        override fun write(b: Int) = write(byteArrayOf(b.toByte()), 0, 1)
        override fun write(b: ByteArray, o: Int, n: Int) { var k = 0; while (k < n) { val f = h; if (f < 0) throw SocketException("Socket closed"); val r = b.usePinned { send(f, it.addressOf(o + k), (n - k).toULong(), 0) }; if (r < 0 && errno == EINTR) continue; if (r < 0) throw SocketException(why()); k += r.toInt() } }
        override fun close() = this@Socket.close()
    }
    fun getInputStream(): InputStream = inp
    fun getOutputStream(): OutputStream = out
    fun shutdownOutput() { shutdown(h, SHUT_WR) }
    val inetAddress get() = peer(h)
    val localAddress: InetAddress get() = memScoped { val s = alloc<sockaddr_in>(); val n = alloc<UIntVar>(); n.value = sizeOf<sockaddr_in>().toUInt(); getsockname(h, s.ptr.reinterpret(), n.ptr); Inet4Address(text(s)) }
    override fun close() { val f = h; h = -1; if (f >= 0) { shutdown(f, SHUT_RDWR); close(f) } }
}
private const val FIONREAD0 = 0x4004667FuL
private fun text(s: sockaddr_in): String { val v = s.sin_addr.s_addr.toLong(); return "${v and 255}.${v shr 8 and 255}.${v shr 16 and 255}.${v shr 24 and 255}" }
private fun peer(h: Int): InetAddress = memScoped { val s = alloc<sockaddr_in>(); val n = alloc<UIntVar>(); n.value = sizeOf<sockaddr_in>().toUInt(); getpeername(h, s.ptr.reinterpret(), n.ptr); Inet4Address(text(s)) }

class ServerSocket(port: Int = 0, back: Int = 50) : Closeable {
    private var h = socket(AF_INET, SOCK_STREAM, 0)
    var soTimeout = 0; var reuseAddress = true
    val isClosed get() = h < 0
    init { memScoped {
        val one = alloc<IntVar>(); one.value = 1; setsockopt(h, SOL_SOCKET, SO_REUSEADDR, one.ptr, 4u); setsockopt(h, SOL_SOCKET, SO_NOSIGPIPE, one.ptr, 4u)
        val s = alloc<sockaddr_in>(); s.sin_len = sizeOf<sockaddr_in>().toUByte(); s.sin_family = AF_INET.toUByte(); s.sin_port = ((port shl 8 and 0xFF00) or (port shr 8 and 255)).toUShort(); s.sin_addr.s_addr = 0u
        if (bind(h, s.ptr.reinterpret(), sizeOf<sockaddr_in>().toUInt()) != 0 || listen(h, back) != 0) { val w = why(); close(h); throw SocketException(w) }
    } }
    val localPort: Int get() = memScoped { val s = alloc<sockaddr_in>(); val n = alloc<UIntVar>(); n.value = sizeOf<sockaddr_in>().toUInt(); getsockname(h, s.ptr.reinterpret(), n.ptr); s.sin_port.toInt().let { (it shl 8 and 0xFF00) or (it shr 8 and 255) } }
    fun accept(): Socket { val f = h; if (f < 0) throw SocketException("Socket closed"); val c = accept(f, null, null); if (c < 0) throw SocketException(if (h < 0) "Socket closed" else why()); return Socket(c) }
    override fun close() { val f = h; h = -1; if (f >= 0) { shutdown(f, SHUT_RDWR); close(f) } }
}

class NetworkInterface private constructor(val name: String, private val l: List<String>, val isUp: Boolean) {
    val inetAddresses: List<InetAddress> get() = l.map { Inet4Address(it) }
    val isLoopback get() = name.startsWith("lo"); val isVirtual get() = false; val isPointToPoint get() = name.startsWith("utun")
    companion object { fun getNetworkInterfaces(): List<NetworkInterface> = memScoped {
        val p = alloc<CPointerVar<ifaddrs>>(); val m = LinkedHashMap<String, MutableList<String>>(); if (getifaddrs(p.ptr) != 0) return@memScoped emptyList()
        var i = p.value; while (i != null) { val a = i.pointed; val s = a.ifa_addr; if (s != null && s.pointed.sa_family.toInt() == AF_INET && a.ifa_flags.toInt() and IFF_UP != 0) m.getOrPut(a.ifa_name!!.toKString()) { ArrayList() } += text(s.reinterpret<sockaddr_in>().pointed); i = a.ifa_next }
        freeifaddrs(p.value); m.map { (n, l) -> NetworkInterface(n, l, true) }
    } }
}

class URL(private val s: String) {
    private val u = NSURL.URLWithString(s) ?: throw MalformedURLException(s)
    val host get() = u.host ?: ""; val port get() = u.port?.intValue ?: -1; val path get() = u.path ?: ""; val protocol get() = u.scheme ?: ""
    fun openConnection(): URLConnection = HttpURLConnection(s)
    override fun toString() = s
}
abstract class URLConnection
/** Una petición, con la respuesta a medida que llega. */
class HttpURLConnection internal constructor(private val at: String) : URLConnection() {
    var connectTimeout = 15_000; var readTimeout = 20_000; var requestMethod = "GET"; var doOutput = false; var useCaches = false; var instanceFollowRedirects = true
    private val head = LinkedHashMap<String, String>(); private val body = ByteArrayOutputStream()
    private val q = LinkedBlockingQueue<Any>(); private var task: NSURLSessionDataTask? = null; private var session: NSURLSession? = null; private var r: NSHTTPURLResponse? = null
    fun setRequestProperty(k: String, v: String) { head[k] = v }
    fun setFixedLengthStreamingMode(n: Long) {}
    val outputStream: OutputStream get() = body
    private val ear = object : NSObject(), NSURLSessionDataDelegateProtocol {
        override fun URLSession(session: NSURLSession, dataTask: NSURLSessionDataTask, didReceiveResponse: NSURLResponse, completionHandler: (Long) -> Unit) { q.put(didReceiveResponse); completionHandler(NSURLSessionResponseAllow) }
        override fun URLSession(session: NSURLSession, dataTask: NSURLSessionDataTask, didReceiveData: NSData) { q.put(didReceiveData) }
        override fun URLSession(session: NSURLSession, task: NSURLSessionTask, didCompleteWithError: NSError?) { q.put(didCompleteWithError ?: End) }
    }
    private object End
    fun connect() {
        if (task != null) return
        val c = NSURLSessionConfiguration.ephemeralSessionConfiguration; c.timeoutIntervalForRequest = readTimeout / 1000.0; c.waitsForConnectivity = false
        val m = NSMutableURLRequest(NSURL.URLWithString(at)!!); m.setHTTPMethod(requestMethod); m.setTimeoutInterval(readTimeout / 1000.0); for ((k, v) in head) m.setValue(v, k)
        if (doOutput || body.size() > 0) m.setHTTPBody(body.toByteArray().data())
        val s = NSURLSession.sessionWithConfiguration(c, ear, null); session = s; task = s.dataTaskWithRequest(m).also { it.resume() }
        when (val x = q.poll((connectTimeout + readTimeout).toLong(), TimeUnit.MILLISECONDS)) { is NSHTTPURLResponse -> r = x; is NSError -> throw fail(x); else -> { disconnect(); throw SocketTimeoutException("timeout") } }
    }
    private fun fail(e: NSError): IOException = when (e.code) { NSURLErrorTimedOut -> SocketTimeoutException(e.localizedDescription); NSURLErrorCannotFindHost, NSURLErrorDNSLookupFailed, NSURLErrorNotConnectedToInternet -> UnknownHostException(e.localizedDescription); else -> ConnectException(e.localizedDescription) }
    val responseCode: Int get() { connect(); return r!!.statusCode.toInt() }
    val contentLengthLong: Long get() { connect(); return r!!.expectedContentLength }
    val contentLength get() = contentLengthLong.toInt()
    fun getHeaderField(n: String): String? { connect(); return r!!.valueForHTTPHeaderField(n) }
    val inputStream: InputStream get() { connect(); return stream }
    val errorStream: InputStream? get() = stream
    private val stream = object : InputStream() {
        private var b = ByteArray(0); private var i = 0; private var over = false
        override fun read(): Int { val o = ByteArray(1); return if (read(o, 0, 1) < 0) -1 else o[0].toInt() and 255 }
        override fun read(b: ByteArray, o: Int, n: Int): Int {
            while (i >= this.b.size) { if (over) return -1; when (val x = q.poll(readTimeout.toLong(), TimeUnit.MILLISECONDS)) { is NSData -> { this.b = x.array(); i = 0 } is NSError -> { over = true; throw fail(x) } null -> throw SocketTimeoutException("Read timed out"); else -> over = true } }
            val k = minOf(n, this.b.size - i); this.b.copyInto(b, o, i, i + k); i += k; return k
        }
        override fun close() = disconnect()
    }
    fun disconnect() { task?.cancel(); session?.finishTasksAndInvalidate() }
}
fun ByteArray.data(): NSData = if (isEmpty()) NSData() else usePinned { NSData.dataWithBytes(it.addressOf(0), size.toULong()) }
fun NSData.array(): ByteArray { val n = length.toInt(); val o = ByteArray(n); if (n > 0) o.usePinned { memcpy(it.addressOf(0), bytes, length) }; return o }
