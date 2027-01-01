package java.nio.channels

/** Solo sirve para entregar un modelo: en vez de sus bytes, dónde está. */
class FileChannel(private val path: String) : java.io.Closeable { enum class MapMode { READ_ONLY }; fun map(m: MapMode, at: Long, n: Long) = java.nio.ByteBuffer.allocate(0).also { it.origin = path }; override fun close() {} }
