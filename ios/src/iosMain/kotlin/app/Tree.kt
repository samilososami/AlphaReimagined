package app.alphareimagined.data

import android.content.ContentResolver
import android.net.Uri
import app.alphareimagined.core.Node
import app.alphareimagined.core.Sink
import app.alphareimagined.core.Store
import app.alphareimagined.core.Told
import app.alphareimagined.core.say
import java.io.Closeable

/** En Android, la tarjeta leída a través del sistema. iOS no la monta. */
class TreeStore(cr: ContentResolver, tree: Uri) : Store, Closeable {
    override val root: Node get() = throw Told(say.cardGone)
    override fun list(dir: Node): List<Node> = emptyList()
    override fun read(n: Node, offset: Long, length: Long, sink: Sink) = throw Told(say.cardGone)
    override fun close() {}
}
