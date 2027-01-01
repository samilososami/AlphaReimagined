package kotlin.io

import java.io.*

// Las extensiones de kotlin.io que solo existen en la JVM.
fun InputStream.readBytes(): ByteArray { val o = ByteArrayOutputStream(maxOf(available(), 8192)); copyTo(o); return o.toByteArray() }
fun InputStream.copyTo(o: OutputStream, size: Int = 8192): Long { val b = ByteArray(maxOf(size, 65536)); var n = 0L; while (true) { val k = read(b); if (k < 0) break; o.write(b, 0, k); n += k }; return n }
fun InputStream.buffered(n: Int = 8192) = this as? BufferedInputStream ?: BufferedInputStream(this, n)
fun OutputStream.buffered(n: Int = 8192) = this as? BufferedOutputStream ?: BufferedOutputStream(this, n)
fun InputStream.bufferedReader(c: Charset = Charsets.UTF_8) = BufferedReader(this)
fun InputStream.reader() = BufferedReader(this)
fun String.byteInputStream() = ByteArrayInputStream(encodeToByteArray())
fun ByteArray.inputStream() = ByteArrayInputStream(this)
fun ByteArray.inputStream(o: Int, n: Int) = ByteArrayInputStream(this, o, n)
fun File.inputStream() = FileInputStream(this)
fun File.outputStream() = FileOutputStream(this)
fun File.readBytes(): ByteArray = inputStream().use { i -> i.readNBytes(length().toInt()) }
fun File.writeBytes(b: ByteArray) = outputStream().use { it.write(b) }
fun File.appendBytes(b: ByteArray) = FileOutputStream(this, true).use { it.write(b) }
fun File.readText(c: Charset = Charsets.UTF_8) = readBytes().toString(c)
fun File.writeText(s: String) = writeBytes(s.encodeToByteArray())
fun File.appendText(s: String) = appendBytes(s.encodeToByteArray())
fun File.readLines() = readText().removeSuffix("\n").split("\n")
fun File.bufferedReader() = BufferedReader(inputStream())
val File.extension get() = name.substringAfterLast('.', "")
val File.nameWithoutExtension get() = name.substringBeforeLast('.')
fun File.deleteRecursively(): Boolean { listFiles()?.forEach { it.deleteRecursively() }; return delete() || !exists() }
fun File.walk(): Sequence<File> = sequence { yield(this@walk); listFiles()?.forEach { yieldAll(it.walk()) } }
fun File.walkBottomUp(): Sequence<File> = sequence { listFiles()?.forEach { yieldAll(it.walkBottomUp()) }; yield(this@walkBottomUp) }
fun File.copyTo(t: File, overwrite: Boolean = false): File { t.parentFile?.mkdirs(); inputStream().use { i -> t.outputStream().use { i.copyTo(it) } }; return t }
fun File.resolve(n: String) = File(this, n)
