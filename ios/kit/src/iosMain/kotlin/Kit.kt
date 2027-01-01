import platform.Foundation.NSData
import platform.Foundation.NSMutableData
import platform.UIKit.UIViewController

/** Un modelo abierto. */
interface Session { val inputs: List<String>; val outputs: List<String>; fun run(input: String, data: NSMutableData, shape: List<Long>, output: String): NSData? }
/** Quien sabe abrir modelos: lo hace Swift, con ONNX Runtime. */
interface Models { fun open(path: String, threads: Int): Session? }

private class Mind(private val s: Session) : ai.onnxruntime.Thought {
    override val inputs get() = s.inputs; override val outputs get() = s.outputs
    override fun run(input: String, data: NSMutableData, shape: List<Long>, output: String) = s.run(input, data, shape, output)
}

object Alpha {
    fun start(models: Models?) = app.alphareimagined.start(models?.let { m -> object : ai.onnxruntime.Brain { override fun open(path: String, threads: Int) = m.open(path, threads)?.let(::Mind) } })
    val turns get() = app.alphareimagined.turns
    fun screen(): UIViewController = app.alphareimagined.screen()
}
