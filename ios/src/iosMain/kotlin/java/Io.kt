package java.io

import kotlinx.cinterop.addressOf
import kotlinx.cinterop.alloc
import kotlinx.cinterop.allocArray
import kotlinx.cinterop.memScoped
import kotlinx.cinterop.plus
import kotlinx.cinterop.pointed
import kotlinx.cinterop.ptr
import kotlinx.cinterop.toKString
import kotlinx.cinterop.usePinned
import platform.Foundation.NSFileManager
import platform.Foundation.NSFileSystemFreeSize
import platform.Foundation.NSNumber
import platform.posix.*

open class IOException(m: String? = null, cause: Throwable? = null) : Exception(m, cause) { constructor(cause: Throwable?) : this(cause?.toString(), cause) }
class EOFException(m: String? = null) : IOException(m)
class FileNotFoundException(m: String? = null) : IOException(m)
class InterruptedIOException(m: String? = null) : IOException(m)

interface Closeable : AutoCloseable
interface Flushable { fun flush() }

abstract class InputStream : Closeable {
    abstract fun read(): Int
    open fun read(b: ByteArray): Int = read(b, 0, b.size)
    open fun read(b: ByteArray, o: Int, n: Int): Int { if (n == 0) return 0; var i = 0; while (i < n) { val c = read(); if (c < 0) break; b[o + i++] = c.toByte() }; return if (i == 0) -1 else i }
    open fun skip(n: Long): Long { val b = ByteArray(minOf(n, 65536).toInt().coerceAtLeast(1)); var left = n; while (left > 0) { val k = read(b, 0, minOf(left, b.size.toLong()).toInt()); if (k < 0) break; left -= k }; return n - left }
    open fun available() = 0
    override fun close() {}
    fun readNBytes(n: Int): ByteArray { val b = ByteArray(n); var i = 0; while (i < n) { val k = read(b, i, n - i); if (k < 0) break; i += k }; return if (i == n) b else b.copyOf(i) }
    fun readAllBytes() = readBytes()
}
abstract class OutputStream : Closeable, Flushable {
    abstract fun write(b: Int)
    open fun write(b: ByteArray) = write(b, 0, b.size)
    open fun write(b: ByteArray, o: Int, n: Int) { for (i in o until o + n) write(b[i].toInt()) }
    override fun flush() {}
    override fun close() {}
}
class ByteArrayInputStream(private val b: ByteArray, private var at: Int, n: Int) : InputStream() {
    constructor(b: ByteArray) : this(b, 0, b.size)
    private val end = at + n
    override fun read() = if (at < end) b[at++].toInt() and 255 else -1
    override fun read(b: ByteArray, o: Int, n: Int): Int { if (at >= end) return -1; val k = minOf(n, end - at); this.b.copyInto(b, o, at, at + k); at += k; return k }
    override fun skip(n: Long): Long { val k = minOf(n, (end - at).toLong()); at += k.toInt(); return k }
    override fun available() = end - at
}
open class ByteArrayOutputStream(n: Int = 1024) : OutputStream() {
    private var b = ByteArray(n.coerceAtLeast(16)); private var at = 0
    private fun grow(n: Int) { if (at + n > b.size) b = b.copyOf(maxOf(b.size * 2, at + n)) }
    override fun write(b: Int) { grow(1); this.b[at++] = b.toByte() }
    override fun write(b: ByteArray, o: Int, n: Int) { grow(n); b.copyInto(this.b, at, o, o + n); at += n }
    fun toByteArray() = b.copyOf(at)
    fun size() = at
    fun reset() { at = 0 }
    fun writeTo(o: OutputStream) = o.write(b, 0, at)
    override fun toString() = b.decodeToString(0, at)
}
open class FilterInputStream(protected val i: InputStream) : InputStream() {
    override fun read() = i.read(); override fun read(b: ByteArray, o: Int, n: Int) = i.read(b, o, n); override fun skip(n: Long) = i.skip(n); override fun available() = i.available(); override fun close() = i.close()
}
class BufferedInputStream(i: InputStream, size: Int = 8192) : FilterInputStream(i) {
    private val b = ByteArray(size); private var at = 0; private var end = 0
    private fun more(): Boolean { at = 0; end = i.read(b, 0, b.size); if (end < 0) { end = 0; return false }; return true }
    override fun read(): Int { if (at >= end && !more()) return -1; return b[at++].toInt() and 255 }
    override fun read(b: ByteArray, o: Int, n: Int): Int {
        if (n == 0) return 0
        if (at >= end) { if (n >= this.b.size) return i.read(b, o, n); if (!more()) return -1 }
        val k = minOf(n, end - at); this.b.copyInto(b, o, at, at + k); at += k; return k
    }
    override fun skip(n: Long): Long { val k = minOf(n, (end - at).toLong()); at += k.toInt(); return if (k == n) n else k + i.skip(n - k) }
    override fun available() = end - at + i.available()
}
class BufferedOutputStream(private val o: OutputStream, size: Int = 8192) : OutputStream() {
    private val b = ByteArray(size); private var at = 0
    private fun push() { if (at > 0) o.write(b, 0, at); at = 0 }
    override fun write(b: Int) { if (at == this.b.size) push(); this.b[at++] = b.toByte() }
    override fun write(b: ByteArray, o: Int, n: Int) { if (n > this.b.size - at) push(); if (n >= this.b.size) this.o.write(b, o, n) else { b.copyInto(this.b, at, o, o + n); at += n } }
    override fun flush() { push(); o.flush() }
    override fun close() { try { push() } finally { o.close() } }
}
class DataInputStream(i: InputStream) : FilterInputStream(i) {
    fun readFully(b: ByteArray) = readFully(b, 0, b.size)
    fun readFully(b: ByteArray, o: Int, n: Int) { var k = 0; while (k < n) { val r = i.read(b, o + k, n - k); if (r < 0) throw EOFException(); k += r } }
    fun readUnsignedByte(): Int { val v = i.read(); if (v < 0) throw EOFException(); return v }
    fun readByte() = readUnsignedByte().toByte()
    fun readUnsignedShort() = readUnsignedByte() shl 8 or readUnsignedByte()
    fun readShort() = readUnsignedShort().toShort()
    fun readInt() = readUnsignedShort() shl 16 or readUnsignedShort()
    fun readLong() = (readInt().toLong() shl 32) or (readInt().toLong() and 0xFFFFFFFFL)
    fun readFloat() = Float.fromBits(readInt())
}

private fun why(): String = strerror(errno)?.toKString() ?: "error $errno"
class FileDescriptor internal constructor(val fd: Int) { fun sync() { fsync(fd) }; fun valid() = fd >= 0 }

class File(p: String) : Comparable<File> {
    constructor(d: File?, n: String) : this(if (d == null) n else d.path.trimEnd('/') + "/" + n.trimStart('/'))
    constructor(d: String?, n: String) : this(d?.let(::File), n)
    val path: String = if (p.length > 1) p.trimEnd('/') else p
    val absolutePath get() = path
    val canonicalPath get() = path
    val name get() = path.substringAfterLast('/')
    val parent get() = path.substringBeforeLast('/', "").ifEmpty { null }
    val parentFile get() = parent?.let(::File)
    private fun <T> st(none: T, f: (stat) -> T): T = memScoped { val s = alloc<stat>(); if (stat(path, s.ptr) != 0) none else f(s) }
    fun exists() = access(path, F_OK) == 0
    fun canRead() = access(path, R_OK) == 0
    val isDirectory get() = st(false) { it.st_mode.toInt() and S_IFMT == S_IFDIR }
    val isFile get() = st(false) { it.st_mode.toInt() and S_IFMT == S_IFREG }
    val isHidden get() = name.startsWith('.')
    fun length() = st(0L) { it.st_size }
    fun lastModified() = st(0L) { it.st_mtimespec.tv_sec * 1000 + it.st_mtimespec.tv_nsec / 1_000_000 }
    fun setLastModified(ms: Long): Boolean = memScoped { val t = alloc<utimbuf>(); t.actime = ms / 1000; t.modtime = ms / 1000; utime(path, t.ptr) == 0 }
    fun mkdirs(): Boolean = NSFileManager.defaultManager.createDirectoryAtPath(path, true, null, null)
    fun mkdir() = mkdir(path, 0x1EDu) == 0
    fun delete() = remove(path) == 0
    fun deleteOnExit() {}
    fun createNewFile(): Boolean { if (exists()) return false; val f = open(path, O_CREAT or O_EXCL or O_WRONLY, 0x1A4); if (f < 0) throw IOException(why()); close(f); return true }
    fun renameTo(f: File) = rename(path, f.path) == 0
    fun list(): Array<String>? = if (!isDirectory) null else NSFileManager.defaultManager.contentsOfDirectoryAtPath(path, null)?.map { it as String }?.toTypedArray()
    fun listFiles(): Array<File>? = list()?.map { File(this, it) }?.toTypedArray()
    fun listFiles(f: (File) -> Boolean): Array<File>? = listFiles()?.filter(f)?.toTypedArray()
    val usableSpace: Long get() = ((NSFileManager.defaultManager.attributesOfFileSystemForPath(if (exists()) path else parent ?: "/", null)?.get(NSFileSystemFreeSize)) as? NSNumber)?.longLongValue ?: 0
    val totalSpace: Long get() = 0
    override fun toString() = path
    override fun equals(other: Any?) = other is File && other.path == path
    override fun hashCode() = path.hashCode()
    override fun compareTo(other: File) = path.compareTo(other.path)
    companion object {
        private var n = 0
        fun createTempFile(p: String, s: String?, d: File? = null): File { val dir = d ?: File(platform.Foundation.NSTemporaryDirectory()); dir.mkdirs(); while (true) { val f = File(dir, p + (System.nanoTime() xor n++.toLong()).toULong().toString(36) + (s ?: ".tmp")); if (f.createNewFile()) return f } }
    }
}

class RandomAccessFile(f: File, mode: String) : Closeable {
    constructor(p: String, mode: String) : this(File(p), mode)
    private var h = open(f.path, if (mode == "r") O_RDONLY else O_RDWR or O_CREAT, 0x1A4).also { if (it < 0) throw FileNotFoundException("${f.path}: ${why()}") }
    val fd get() = FileDescriptor(h)
    val filePointer get() = lseek(h, 0, SEEK_CUR)
    fun seek(at: Long) { if (lseek(h, at, SEEK_SET) < 0) throw IOException(why()) }
    fun length(): Long = memScoped { val s = alloc<stat>(); if (fstat(h, s.ptr) != 0) throw IOException(why()); s.st_size }
    fun setLength(n: Long) { if (ftruncate(h, n) != 0) throw IOException(why()); if (filePointer > n) seek(n) }
    fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 255 }
    fun read(b: ByteArray) = read(b, 0, b.size)
    fun read(b: ByteArray, o: Int, n: Int): Int = readFd(h, b, o, n)
    fun readFully(b: ByteArray) = readFully(b, 0, b.size)
    fun readFully(b: ByteArray, o: Int, n: Int) { var k = 0; while (k < n) { val r = read(b, o + k, n - k); if (r < 0) throw EOFException(); k += r } }
    fun write(b: ByteArray) = write(b, 0, b.size)
    fun write(b: ByteArray, o: Int, n: Int) = writeFd(h, b, o, n)
    fun write(b: Int) = write(byteArrayOf(b.toByte()))
    override fun close() { if (h >= 0) close(h); h = -1 }
}
internal fun readFd(h: Int, b: ByteArray, o: Int, n: Int): Int { if (n == 0) return 0; val r = b.usePinned { platform.posix.read(h, it.addressOf(o), n.toULong()) }; if (r < 0) throw IOException(why()); return if (r == 0L) -1 else r.toInt() }
internal fun writeFd(h: Int, b: ByteArray, o: Int, n: Int) { var k = 0; while (k < n) { val r = b.usePinned { platform.posix.write(h, it.addressOf(o + k), (n - k).toULong()) }; if (r < 0) throw IOException(why()); k += r.toInt() } }

class FileInputStream private constructor(private var h: Int, private val own: Boolean) : InputStream() {
    constructor(f: File) : this(open(f.path, O_RDONLY).also { if (it < 0) throw FileNotFoundException("${f.path}: ${why()}") }, true)
    constructor(p: String) : this(File(p))
    constructor(d: FileDescriptor) : this(d.fd, false)
    val fd get() = FileDescriptor(h)
    override fun read(): Int { val b = ByteArray(1); return if (read(b, 0, 1) < 0) -1 else b[0].toInt() and 255 }
    override fun read(b: ByteArray, o: Int, n: Int) = readFd(h, b, o, n)
    override fun skip(n: Long): Long { val a = lseek(h, 0, SEEK_CUR); val end = memScoped { val s = alloc<stat>(); fstat(h, s.ptr); s.st_size }; val to = minOf(a + n, end); lseek(h, to, SEEK_SET); return to - a }
    override fun available(): Int { val a = lseek(h, 0, SEEK_CUR); val end = memScoped { val s = alloc<stat>(); fstat(h, s.ptr); s.st_size }; return (end - a).coerceIn(0, Int.MAX_VALUE.toLong()).toInt() }
    override fun close() { if (own && h >= 0) close(h); h = -1 }
}
class FileOutputStream private constructor(private var h: Int, private val own: Boolean) : OutputStream() {
    constructor(f: File, append: Boolean = false) : this(open(f.path, O_WRONLY or O_CREAT or if (append) O_APPEND else O_TRUNC, 0x1A4).also { if (it < 0) throw FileNotFoundException("${f.path}: ${why()}") }, true)
    constructor(p: String, append: Boolean = false) : this(File(p), append)
    constructor(d: FileDescriptor) : this(d.fd, false)
    val fd get() = FileDescriptor(h)
    override fun write(b: Int) = writeFd(h, byteArrayOf(b.toByte()), 0, 1)
    override fun write(b: ByteArray, o: Int, n: Int) = writeFd(h, b, o, n)
    override fun close() { if (own && h >= 0) close(h); h = -1 }
}
abstract class Writer : Closeable, Flushable { abstract fun write(s: String); fun append(s: String): Writer { write(s); return this }; override fun flush() {} }
class FileWriter(f: File, append: Boolean = false) : Writer() { private val o = FileOutputStream(f, append); override fun write(s: String) = o.write(s.encodeToByteArray()); override fun close() = o.close() }
/** Por líneas. Solo se usa con archivos de texto pequeños y respuestas cortas. */
class BufferedReader(private val i: InputStream) : Closeable {
    private val b = if (i is BufferedInputStream) i else BufferedInputStream(i)
    fun readLine(): String? { val o = ByteArrayOutputStream(64); var any = false; while (true) { val c = b.read(); if (c < 0) break; any = true; if (c == 10) break; o.write(c) }; return if (!any) null else o.toString().removeSuffix("\r") }
    fun readText() = b.readBytes().decodeToString()
    fun readLines(): List<String> = buildList { while (true) add(readLine() ?: break) }
    fun lineSequence() = generateSequence { readLine() }
    override fun close() = b.close()
}
