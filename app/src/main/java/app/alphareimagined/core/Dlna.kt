package app.alphareimagined.core

import app.alphareimagined.core.Lane.Priority
import java.io.IOException
import java.io.InputStream
import java.net.HttpURLConnection
import java.net.URL
import java.time.LocalDateTime
import java.time.OffsetDateTime
import java.time.ZoneId
import java.util.concurrent.ConcurrentHashMap
import javax.xml.parsers.DocumentBuilderFactory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flow
import org.w3c.dom.Element

/**
 * Las alphas anteriores a PTP/IP (a6000, a6300, a7 II...) sirven las fotos como un DLNA:
 * SOAP para listar y HTTP para descargar, en el puerto 64321. No entregan el RAW original.
 */
class DlnaSource private constructor(private val base: String, override val model: String) : CameraSource {
    private class Urls(val full: String, val thumb: String?, val large: String?)

    private val urls = ConcurrentHashMap<Int, Urls>()
    private val lane = Lane("dlna")
    private val state = MutableStateFlow(true)
    private var pushing = false
    override val alive: StateFlow<Boolean> = state
    override val link = Link.WIFI
    override val canPeek = false
    @Volatile override var limit: String? = null; private set

    private suspend fun <T> on(p: Priority, block: () -> T): T = lane.run(p) {
        try {
            block()
        } catch (e: CameraError) {
            throw e
        } catch (e: SinkError) {
            throw e
        } catch (e: IOException) {
            state.value = false; throw e
        } catch (e: Exception) {
            throw BadReply(e)
        }
    }

    override fun list(): Flow<Batch> = flow {
        // PushRoot: lo elegido en la cámara. PhotoRoot: toda la tarjeta.
        val push = on(Priority.BROWSE) { try { browse("PushRoot", 0) } catch (_: HttpError) { null } }
        val root = if (push != null && push.total > 0) "PushRoot" else "PhotoRoot"
        if (root == "PushRoot") {
            pushing = on(Priority.BROWSE) { push("X_TransferStart", "") }
            limit = "Esta cámara solo enseña lo que has marcado en ella. Para ver toda la tarjeta, elige «Selec. en smartphone»."
        }
        var seen = 0
        var total = 0
        val pending = ArrayDeque(listOf(root))
        val visited = HashSet<String>()
        while (pending.isNotEmpty()) {
            val id = pending.removeFirst()
            if (!visited.add(id)) continue
            val first = on(Priority.BROWSE) { browse(id, 0) }
            val step = first.returned.coerceAtLeast(1)
            // De atrás hacia delante: la cámara lista primero lo más viejo.
            var at = if (first.total > 0) (first.total - 1) / step * step else 0
            total += first.total
            val folders = ArrayList<String>()
            while (at >= 0) {
                val page = if (at == 0) first else on(Priority.BROWSE) { browse(id, at) }
                folders += page.folders.asReversed()
                seen += page.returned
                emit(Batch(page.shots.asReversed(), seen, total))
                at -= step
            }
            pending.addAll(0, folders)
        }
    }

    private class Page(val shots: List<Shot>, val folders: List<String>, val returned: Int, val total: Int)

    private fun browse(id: String, start: Int): Page {
        val doc = xml(soap("ContentDirectory", CD, "Browse",
            "<ObjectID>${esc(id)}</ObjectID><BrowseFlag>BrowseDirectChildren</BrowseFlag><Filter>*</Filter>" +
                "<StartingIndex>$start</StartingIndex><RequestedCount>$PAGE</RequestedCount><SortCriteria></SortCriteria>"))
        val inner = doc.first("Result")?.textContent?.takeIf { it.isNotBlank() }?.let { xml(it) }
        return Page(
            inner?.all("item")?.mapNotNull(::shot).orEmpty(),
            inner?.all("container")?.map { it.getAttribute("id") }.orEmpty(),
            doc.first("NumberReturned")?.textContent?.trim()?.toIntOrNull() ?: 0,
            doc.first("TotalMatches")?.textContent?.trim()?.toIntOrNull() ?: 0,
        )
    }

    private fun shot(item: Element): Shot? {
        val title = item.first("title")?.textContent?.trim().orEmpty()
        if (title.isEmpty()) return null
        class Res(val url: String, val info: String, val size: Long, val w: Int, val h: Int)
        val all = item.all("res").map { r ->
            val wh = r.getAttribute("resolution").split('x').mapNotNull { it.toIntOrNull() }
            Res(r.textContent.trim(), r.getAttribute("protocolInfo"), r.getAttribute("size").toLongOrNull() ?: 0,
                wh.getOrElse(0) { 0 }, wh.getOrElse(1) { 0 })
        }.filter { it.url.startsWith("http://") }
        if (all.isEmpty()) return null
        val small = all.filter { "_TN" in it.info || "_SM" in it.info }
        val large = all.firstOrNull { "_LRG" in it.info }
        val original = all.filter { it !in small && it !== large }.maxByOrNull { it.size }
        val best = original ?: large ?: all.last()
        val kind = kindOf(0, title)
        val raw = kind == Kind.RAW && "jpeg" in best.info
        val name = if (raw) title.substringBeforeLast('.') + ".JPG" else title
        val id = item.getAttribute("id").ifEmpty { best.url }
        val handle = id.hashCode()
        urls[handle] = Urls(best.url, (small.lastOrNull() ?: large)?.url, large?.url)
        return Shot(handle, name, best.size, best.w, best.h, date(item.first("date")?.textContent.orEmpty()),
            if (raw) Kind.JPEG else kind, reduced = raw || (original == null && kind == Kind.JPEG)).takeIf { it.kind != Kind.OTHER }
    }

    override suspend fun thumb(shot: Shot): ByteArray? {
        val u = urls[shot.handle]?.thumb ?: return null
        return on(Priority.BROWSE) { MemorySink().also { get(u, it) }.bytes }
    }

    override suspend fun peek(shot: Shot, offset: Long, size: Int, priority: Priority): ByteArray? = null

    override suspend fun fetch(shot: Shot, sink: Sink, priority: Priority) {
        val u = urls[shot.handle] ?: throw MovedError()
        on(priority) { get(u.full, sink) }
    }

    override suspend fun ping() { on(Priority.IDLE) { get("$base/DmsDescPush.xml", NullSink) } }

    override fun close() {
        state.value = false
        lane.close()
        // Libera la pantalla «Transfiriendo» de la cámara.
        if (pushing) kotlin.concurrent.thread { push("X_TransferEnd", "<ErrCode>0</ErrCode>") }
    }

    private fun push(action: String, body: String) = runCatching { soap("XPushList", PUSH, action, body) }.isSuccess

    private fun soap(service: String, urn: String, action: String, body: String): String {
        val c = URL("$base/upnp/control/$service").openConnection() as HttpURLConnection
        c.connectTimeout = 6000; c.readTimeout = 20_000
        c.requestMethod = "POST"; c.doOutput = true
        c.setRequestProperty("SOAPACTION", "\"$urn#$action\"")
        c.setRequestProperty("Content-Type", "text/xml; charset=\"utf-8\"")
        val envelope = "<?xml version=\"1.0\"?><s:Envelope xmlns:s=\"http://schemas.xmlsoap.org/soap/envelope/\" " +
            "s:encodingStyle=\"http://schemas.xmlsoap.org/soap/encoding/\"><s:Body><u:$action xmlns:u=\"$urn\">$body</u:$action></s:Body></s:Envelope>"
        c.outputStream.use { it.write(envelope.toByteArray()) }
        if (c.responseCode != 200) throw HttpError(c.responseCode)
        return c.inputStream.use(InputStream::readBytes).toString(Charsets.UTF_8)
    }

    class HttpError(val code: Int) : CameraError("La cámara respondió HTTP $code")

    companion object {
        const val PORT = 64321
        private const val PAGE = 60
        private const val CD = "urn:schemas-upnp-org:service:ContentDirectory:1"
        private const val PUSH = "urn:schemas-sony-com:service:XPushList:1"

        fun open(host: String, port: Int = PORT): DlnaSource {
            val base = "http://$host:$port"
            val desc = listOf("DmsDescPush.xml", "dd.xml", "DmsDesc.xml").firstNotNullOfOrNull { path ->
                try { MemorySink().also { get("$base/$path", it) }.bytes } catch (_: HttpError) { null }
            } ?: throw IOException("La cámara no ofrece sus fotos")
            Trace.add("Descripción DLNA en $base")
            val name = runCatching { xml(desc.toString(Charsets.UTF_8)).first("friendlyName")?.textContent?.trim() }.getOrNull()
            val source = DlnaSource(base, name?.takeIf { it.isNotEmpty() } ?: "Cámara Sony")
            // Las alphas modernas también contestan aquí, pero sin fotos detrás: solo vale si deja listar.
            val works = listOf("PushRoot", "PhotoRoot").any { try { source.browse(it, 0); true } catch (_: HttpError) { false } }
            if (!works) { source.lane.close(); throw IOException("La cámara no ofrece sus fotos por DLNA") }
            return source
        }

        /** true si la cámara declara que sus fotos van por PTP/IP: entonces no hay que buscar más. */
        fun saysPtp(host: String): Boolean = try {
            val d = MemorySink().also { get("http://$host:$PORT/DigitalImagingDesc.xml", it) }.bytes.toString(Charsets.UTF_8)
            Trace.add("Ficha de la cámara: " + Regex("<(?:\\w+:)?(X_[A-Za-z_]*(?:Version|Versions|Function|Necessity|Name|MediaServer\\w*))>([^<]*)<").findAll(d).joinToString { it.groupValues[1] + "=" + it.groupValues[2] })
            "X_PTP" in d
        } catch (_: IOException) { false }

        private fun get(url: String, sink: Sink) {
            val c = URL(url).openConnection() as HttpURLConnection
            c.connectTimeout = 6000; c.readTimeout = 15_000
            try {
                if (c.responseCode != 200) throw HttpError(c.responseCode)
                val expected = c.contentLengthLong
                fun <T> guard(f: () -> T): T = try { f() } catch (e: Exception) { throw SinkError(e) }
                guard { sink.begin(expected) }
                val buf = ByteArray(64 * 1024)
                var got = 0L
                c.inputStream.use { i ->
                    while (true) {
                        val n = i.read(buf)
                        if (n < 0) break
                        guard { sink.write(buf, 0, n) }
                        got += n
                    }
                }
                if (expected in 0 until Long.MAX_VALUE && got != expected) throw IOException("Descarga incompleta")
            } finally {
                c.disconnect()
            }
        }

        private fun xml(s: String): Element = DocumentBuilderFactory.newInstance().apply { isNamespaceAware = true }
            .newDocumentBuilder().parse(s.trim().byteInputStream()).documentElement

        private fun Element.all(tag: String): List<Element> =
            getElementsByTagNameNS("*", tag).let { l -> List(l.length) { l.item(it) as Element } }

        private fun Element.first(tag: String) = getElementsByTagNameNS("*", tag).item(0) as? Element
        private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

        private fun date(s: String): Long = runCatching { OffsetDateTime.parse(s).toLocalDateTime() }
            .recoverCatching { LocalDateTime.parse(s.take(19)) }
            .recoverCatching { java.time.LocalDate.parse(s.take(10)).atStartOfDay() }
            .map { it.atZone(ZoneId.systemDefault()).toInstant().toEpochMilli() }.getOrDefault(0L)
    }
}
