package ai.onnxruntime

import java.nio.ByteBuffer
import java.nio.FloatBuffer
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.usePinned
import platform.Foundation.NSData
import platform.Foundation.NSMutableData
import platform.Foundation.dataWithBytes
import platform.posix.memcpy

/** Un modelo abierto. Lo hace Swift, que es quien habla con ONNX Runtime. */
interface Thought { val inputs: List<String>; val outputs: List<String>; fun run(input: String, data: NSMutableData, shape: List<Long>, output: String): NSData? }
interface Brain { fun open(path: String, threads: Int): Thought? }
object Brains { var one: Brain? = null }

class OrtEnvironment private constructor() {
    fun createSession(model: ByteBuffer, o: OrtSession.SessionOptions): OrtSession = OrtSession(Brains.one?.open(model.origin!!, o.threads) ?: throw LinkageError("no ONNX Runtime"))
    companion object { private val one = OrtEnvironment(); fun getEnvironment() = one }
}
class OnnxTensor internal constructor(internal val data: FloatArray, internal val shape: LongArray) : java.io.Closeable {
    val floatBuffer: FloatBuffer get() = FloatBuffer.wrap(data)
    override fun close() {}
    companion object { fun createTensor(e: OrtEnvironment, b: FloatBuffer, shape: LongArray) = OnnxTensor(b.array(), shape) }
}
class OrtSession internal constructor(private val t: Thought) : java.io.Closeable {
    val inputNames: Set<String> get() = t.inputs.toSet(); val outputNames: Set<String> get() = t.outputs.toSet()
    fun run(i: Map<String, OnnxTensor>, o: Set<String> = setOf(t.outputs.first())): Result {
        val (name, x) = i.entries.first()
        val d = x.data.usePinned { NSMutableData.dataWithBytes(it.addressOf(0), (x.data.size * 4).toULong()) as NSMutableData }
        val r = t.run(name, d, x.shape.toList(), o.first()) ?: throw IllegalStateException("model failed")
        val out = FloatArray((r.length / 4uL).toInt()); out.usePinned { memcpy(it.addressOf(0), r.bytes, r.length) }; return Result(OnnxTensor(out, longArrayOf()))
    }
    override fun close() {}
    class Result(private val t: OnnxTensor) : java.io.Closeable { operator fun get(i: Int): Any = t; override fun close() {} }
    class SessionOptions : java.io.Closeable { internal var threads = 2; fun setIntraOpNumThreads(n: Int) { threads = n }; fun addConfigEntry(k: String, v: String) {}; override fun close() {} }
}
