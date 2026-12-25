package app.alphareimagined

import app.alphareimagined.core.*
import java.io.DataInputStream
import java.net.InetAddress
import java.net.ServerSocket
import kotlin.concurrent.thread
import kotlinx.coroutines.flow.toList
import kotlinx.coroutines.runBlocking
import org.junit.Assert.*
import org.junit.Test

/** Una alpha antigua: DLNA con 130 fotos en una carpeta por fecha y los RAW convertidos a JPG. */
class DlnaTest {
    private fun esc(s: String) = s.replace("&", "&amp;").replace("<", "&lt;").replace(">", "&gt;")

    @Test fun listaYDescarga() = runBlocking {
        val body = ByteArray(200_000) { it.toByte() }
        val srv = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1"))
        val base = "http://127.0.0.1:${srv.localPort}"
        fun handle(path: String, req: String, reply: (Int, ByteArray) -> Unit) {
            when {
                path == "/DmsDescPush.xml" -> reply(200, "<root xmlns=\"urn:x\"><device><friendlyName>ILCE-6000</friendlyName></device></root>".toByteArray())
                path == "/upnp/control/ContentDirectory" -> {
                    fun tag(t: String) = Regex("<$t>(.*?)</$t>").find(req)!!.groupValues[1]
                    val id = tag("ObjectID"); val at = tag("StartingIndex").toInt()
                    if (id == "PushRoot") { reply(500, ByteArray(0)); return }
                    val total = if (id == "PhotoRoot") 1 else 130
                    val range = at until minOf(total, at + 50)
                    val inner = range.joinToString("") { i ->
                        if (id == "PhotoRoot") "<container id=\"dia1\"><dc:title>2026-12-24</dc:title></container>"
                        else {
                            val raw = i == 129
                            val name = "DSC%05d.%s".format(i, if (raw) "ARW" else "JPG")
                            "<item id=\"o$i\"><dc:title>$name</dc:title><dc:date>2026-12-24T10:%02d:%02d</dc:date>".format(i / 60, i % 60) +
                                (if (raw) "" else "<res protocolInfo=\"http-get:*:image/jpeg:DLNA.ORG_PN=JPEG_ORG\" size=\"200000\" resolution=\"6000x4000\">$base/full/$i</res>") +
                                "<res protocolInfo=\"http-get:*:image/jpeg:DLNA.ORG_PN=JPEG_LRG\">$base/lrg/$i</res><res protocolInfo=\"http-get:*:image/jpeg:DLNA.ORG_PN=JPEG_TN\">$base/tn/$i</res></item>"
                        }
                    }
                    val didl = "<DIDL-Lite xmlns=\"urn:d\" xmlns:dc=\"urn:dc\">$inner</DIDL-Lite>"
                    reply(200, ("<s:Envelope xmlns:s=\"urn:s\"><s:Body><u:BrowseResponse xmlns:u=\"urn:u\"><Result>${esc(didl)}</Result>" +
                        "<NumberReturned>${range.count()}</NumberReturned><TotalMatches>$total</TotalMatches></u:BrowseResponse></s:Body></s:Envelope>").toByteArray())
                }
                path.startsWith("/tn/") -> reply(200, "mini".toByteArray())
                else -> reply(200, body)
            }
        }
        thread(isDaemon = true) {
            while (true) {
                val c = try { srv.accept() } catch (_: java.io.IOException) { break }
                c.use {
                    val i = DataInputStream(c.getInputStream())
                    val head = StringBuilder()
                    while (!head.endsWith("\r\n\r\n")) head.append(i.readByte().toInt().toChar())
                    val n = Regex("(?i)content-length: (\\d+)").find(head)?.groupValues?.get(1)?.toInt() ?: 0
                    val b = ByteArray(n).also { x -> i.readFully(x) }
                    handle(head.split(" ")[1], b.toString(Charsets.UTF_8)) { code, r ->
                        c.getOutputStream().run { write("HTTP/1.1 $code X\r\nContent-Length: ${r.size}\r\nConnection: close\r\n\r\n".toByteArray()); write(r); flush() }
                    }
                }
            }
        }
        try {
            val s = DlnaSource.open("127.0.0.1", srv.localPort)
            assertEquals("ILCE-6000", s.model)
            val shots = s.list().toList().flatMap { it.shots }
            assertEquals(130, shots.size); assertEquals(130, shots.map { it.key }.toSet().size)
            val first = shots.first()
            assertEquals("lo último, primero", "DSC00129.JPG", first.name); assertTrue(first.reduced)
            assertFalse(shots[1].reduced); assertEquals(200_000L, shots[1].size)
            val got = MemorySink(); s.fetch(shots[1], got); assertArrayEquals(body, got.bytes)
            assertEquals("mini", s.thumb(shots[1])!!.bytes.toString(Charsets.UTF_8))
            assertNull(s.limit)
        } finally {
            srv.close()
        }
    }
}
