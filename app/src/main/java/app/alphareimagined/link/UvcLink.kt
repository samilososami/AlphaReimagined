package app.alphareimagined.link

import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import app.alphareimagined.core.Reel
import app.alphareimagined.core.Told
import app.alphareimagined.core.Trace
import app.alphareimagined.core.Uvc
import app.alphareimagined.core.errno
import app.alphareimagined.core.say
import app.alphareimagined.core.unplugged
import java.io.Closeable
import java.io.IOException
import kotlin.concurrent.thread
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow

/** La cámara en «Transmisión USB»: se presenta como una webcam y manda vídeo de corrido por el cable. */
class UvcLink private constructor(private val c: UsbDeviceConnection, private val faces: List<UsbInterface>, private val video: Uvc, private val deal: Uvc.Deal, private val pipe: Uvc.Pipe, val name: String) : Closeable {
    private val _live = MutableSharedFlow<ByteArray>(1, 2, BufferOverflow.DROP_OLDEST)
    val live: SharedFlow<ByteArray> = _live
    private val state = MutableStateFlow(true)
    val alive: StateFlow<Boolean> = state
    val width get() = deal.picture.width
    val height get() = deal.picture.height
    val fps get() = 1e7 / deal.interval.coerceAtLeast(1)
    @Volatile private var open = true

    private val worker = thread(name = "uvc", isDaemon = true, start = false) { pump() }.apply { priority = Thread.MAX_PRIORITY }

    private fun pump() {
        val fd = c.fileDescriptor
        val packets = if (pipe.bulk) 1 else 32
        val size = if (pipe.bulk) deal.payload.coerceIn(16 * 1024, 1 shl 20) else pipe.bytes
        val flow = Usbfs.flowOpen(fd, pipe.endpoint, size, packets, if (pipe.bulk) 4 else 10, pipe.bulk)
        if (flow in -4095..0) { Trace.add("USB video: could not start, ${errno(flow.toInt())}"); state.value = false; return }
        val into = ByteArray(size * packets); val sizes = IntArray(packets)
        var frames = 0
        val since = System.nanoTime()
        val reel = Reel(deal.frameBytes) { f -> if (frames++ == 0) Trace.add("USB video: first frame, ${f.size} bytes"); _live.tryEmit(f) }
        try {
            while (open) {
                val n = Usbfs.flowRead(flow, into, sizes, 3000)
                if (n < 0) {
                    if (!open) break
                    Trace.add("USB video: ${errno(n)}")
                    if (n == -32) { Usbfs.clearHalt(fd, pipe.endpoint); continue }
                    if (unplugged(n) || frames == 0 || n == -110) break
                    continue
                }
                var at = 0
                for (k in 0 until n) { reel.packet(into, at, sizes[k]); at += sizes[k] }
            }
        } finally {
            Usbfs.flowClose(flow)
            val s = (System.nanoTime() - since) / 1e9
            Trace.add("USB video: ended after $frames frames, %.1f per second, ${reel.dropped} lost".format(frames / s.coerceAtLeast(.001)))
            state.value = false
        }
    }

    override fun close() {
        if (!open) return
        open = false
        worker.join(1500)
        // El ancho de banda se devuelve poniendo el interfaz en reposo.
        runCatching { faces.firstOrNull { it.id == video.face && it.alternateSetting == 0 }?.let(c::setInterface) }
        for (f in faces.distinctBy { it.id }) runCatching { c.releaseInterface(f); Usbfs.giveBack(c.fileDescriptor, f.id) }
        c.close()
        state.value = false
    }

    companion object {
        fun isVideo(d: UsbDevice) = (0 until d.interfaceCount).any { d.getInterface(it).interfaceClass == Uvc.VIDEO }

        /** Bloqueante: acuerda el formato con la cámara y arranca. */
        fun open(usb: UsbManager, d: UsbDevice): UvcLink {
            val c = usb.openDevice(d) ?: throw Told(say.androidRefused)
            try {
                val video = Uvc.parse(c.rawDescriptors ?: ByteArray(0)) ?: throw Told(say.noUsbVideo)
                val faces = (0 until d.interfaceCount).map(d::getInterface).filter { it.interfaceClass == UsbConstants.USB_CLASS_VIDEO }
                for (f in faces.distinctBy { it.id }) if (!c.claimInterface(f, true)) throw Told(say.usbBusy)
                val p = video.best!!
                Trace.add("USB video ${"%04X".format(video.version)}: ${video.formats.joinToString { "${it.width}x${it.height}@${it.fps.toInt()}" }}; packets ${video.pipes.joinToString { "${it.bytes}${if (it.bulk) " bulk" else ""}" }}")
                val deal = negotiate(c, video, p)
                val pipe = video.pipe(deal.payload) ?: throw Told(say.noUsbVideo)
                Trace.add("USB video: ${deal.picture.width}x${deal.picture.height}, interval ${deal.interval}, payload ${deal.payload}, packets of ${pipe.bytes}")
                if (!pipe.bulk) faces.firstOrNull { it.id == video.face && it.alternateSetting == pipe.alternate }?.let { if (!c.setInterface(it)) throw IOException("alternate ${pipe.alternate} refused") } ?: throw Told(say.noUsbVideo)
                return UvcLink(c, faces, video, deal, pipe, d.productName ?: say.genericCamera).also { it.worker.start() }
            } catch (e: Throwable) {
                Trace.add("USB video not available: ${e.message ?: e}")
                c.close()
                throw if (e is RuntimeException) Told(say.badReply, e) else e
            }
        }

        private fun negotiate(c: UsbDeviceConnection, v: Uvc, p: Uvc.Picture): Uvc.Deal {
            fun put(what: Int, b: ByteArray) = c.controlTransfer(0x21, 0x01, what shl 8, v.face, b, b.size, 2000)
            fun get(what: Int, b: ByteArray) = c.controlTransfer(0xA1, 0x81, what shl 8, v.face, b, b.size, 2000)
            val ask = v.ask(p, p.intervals.minOrNull()?.takeIf { it > 0 } ?: p.usual)
            val got = ask.copyOf()
            // Se propone, se lee lo que la cámara acepta y se confirma eso mismo.
            val sent = put(1, ask)
            val read = get(1, got)
            if (read < 26 && sent < 0) throw IOException("probe refused")
            val final = if (read >= 26) got else ask
            if (put(2, final) < 0) throw IOException("commit refused")
            return v.deal(p, final)
        }
    }
}
