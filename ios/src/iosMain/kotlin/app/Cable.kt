package app.alphareimagined.link

import android.content.Context
import android.hardware.usb.UsbDevice
import app.alphareimagined.core.Told
import app.alphareimagined.core.Trace
import app.alphareimagined.core.UsbPipe
import app.alphareimagined.core.say
import app.alphareimagined.onMain
import java.net.array
import java.net.data
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlinx.cinterop.ObjCSignatureOverride
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSSelectorFromString
import platform.ImageCaptureCore.*
import platform.darwin.NSObject

/**
 * El cable del iPhone. iOS no deja hablar con un aparato USB a pelo, pero sí mandar órdenes PTP a una cámara, que es justo lo que
 * hablan las Alpha en «MTP» y en «PC Remote». Como disco no se puede: iOS la enseñaría solo en Archivos.
 */
class UsbLink(context: Context) {
    sealed interface State { data object Empty : State; data class Useless(val device: UsbDevice) : State; data class Stream(val device: UsbDevice, val granted: Boolean) : State; data class NeedsPermission(val device: UsbDevice, val denied: Boolean = false) : State; data class Ready(val device: UsbDevice) : State }
    private val state = MutableStateFlow<State>(State.Empty); val flow: StateFlow<State> = state
    private var b: ICDeviceBrowser? = null
    private val ear = object : NSObject(), ICDeviceBrowserDelegateProtocol {
        @ObjCSignatureOverride
        override fun deviceBrowser(browser: ICDeviceBrowser, didAddDevice: ICDevice, moreComing: Boolean) { val c = didAddDevice as? ICCameraDevice ?: return; Trace.add("USB: ${c.name}, ${c.transportType}"); state.value = State.Ready(UsbDevice(c)) }
        @ObjCSignatureOverride
        override fun deviceBrowser(browser: ICDeviceBrowser, didRemoveDevice: ICDevice, moreGoing: Boolean) { Trace.add("USB: unplugged"); state.value = State.Empty }
    }
    fun scan(denied: Boolean = false) = onMain {
        if (b != null) return@onMain
        val x = ICDeviceBrowser().also { b = it }; x.delegate = ear
        // No todos los sistemas traen todo (el simulador, por ejemplo): se pregunta antes, que llamar a lo que no hay cierra la app.
        fun has(s: String) = x.respondsToSelector(NSSelectorFromString(s))
        if (!has("start")) Trace.add("USB: not available on this device")
        else if (has("requestControlAuthorizationWithCompletion:")) x.requestControlAuthorizationWithCompletion { s -> Trace.add("USB: permission $s"); onMain { x.start() } }
        else x.start()
    }
    fun ask(device: UsbDevice) {}
    suspend fun settle() {}
    fun isDisk(device: UsbDevice) = false
    fun open(device: UsbDevice): UsbPipe = Wired(device.camera).also { it.open() }
}

/** Hace de cable: recoge la orden como si la fuera a mandar por USB, se la da a iOS y devuelve la respuesta en el mismo formato. */
private class Wired(private val c: ICCameraDevice) : UsbPipe {
    override val packetSize = 512; override val gulp = 1 shl 20
    private var command: ByteArray? = null; private var data: ByteArray? = null; private var back = ByteArray(0); private var at = 0
    private val opened = CountDownLatch(1); private var wrong: NSError? = null
    private val ear = object : NSObject(), ICCameraDeviceDelegateProtocol {
        @ObjCSignatureOverride
        override fun device(device: ICDevice, didOpenSessionWithError: NSError?) { wrong = didOpenSessionWithError; opened.countDown() }
        @ObjCSignatureOverride
        override fun device(device: ICDevice, didCloseSessionWithError: NSError?) {}
        override fun didRemoveDevice(device: ICDevice) {}
        @ObjCSignatureOverride
        override fun cameraDevice(camera: ICCameraDevice, didAddItems: List<*>) {}
        @ObjCSignatureOverride
        override fun cameraDevice(camera: ICCameraDevice, didRemoveItems: List<*>) {}
        @ObjCSignatureOverride
        override fun cameraDevice(camera: ICCameraDevice, didRenameItems: List<*>) {}
        override fun cameraDevice(camera: ICCameraDevice, didReceiveThumbnail: kotlinx.cinterop.CPointer<cnames.structs.CGImage>?, forItem: ICCameraItem, error: NSError?) {}
        override fun cameraDevice(camera: ICCameraDevice, didReceiveMetadata: Map<Any?, *>?, forItem: ICCameraItem, error: NSError?) {}
        override fun cameraDevice(camera: ICCameraDevice, didReceivePTPEvent: NSData) {}
        override fun cameraDeviceDidChangeCapability(camera: ICCameraDevice) {}
        override fun deviceDidBecomeReadyWithCompleteContentCatalog(device: ICCameraDevice) {}
        override fun cameraDeviceDidRemoveAccessRestriction(device: ICDevice) {}
        override fun cameraDeviceDidEnableAccessRestriction(device: ICDevice) {}
    }
    fun open() { onMain { c.delegate = ear; c.requestOpenSession() }; if (!opened.await(20, TimeUnit.SECONDS) || wrong != null) { Trace.add("USB: session not opened, ${wrong?.localizedDescription ?: "no answer"}"); throw Told(say.cableLost) } }

    override fun write(data: ByteArray, len: Int): Int { val b = data.copyOf(len); if (b.size >= 12 && b[4].toInt() == 1) { command = b; this.data = null; back = ByteArray(0); at = 0 } else this.data = b.copyOfRange(12, b.size); return len }
    override fun read(into: ByteArray, off: Int, len: Int, timeoutMs: Int): Int {
        val k = command; if (k != null) { command = null; ask(k, timeoutMs).let { if (it != 0) return it } }
        if (at >= back.size) return -110
        val n = minOf(len, back.size - at); back.copyInto(into, off, at, at + n); at += n; return n
    }
    private fun ask(k: ByteArray, ms: Int): Int {
        val done = CountDownLatch(1); var got: ByteArray? = null; var said: ByteArray? = null; var bad: NSError? = null
        onMain { c.requestSendPTPCommand(k.data(), data?.data()) { d, r, e -> got = d?.array(); said = r?.array(); bad = e; done.countDown() } }
        if (!done.await(ms.toLong(), TimeUnit.MILLISECONDS)) return -110
        if (bad != null) { Trace.add("USB: ${bad?.domain} ${bad?.code}"); return -5 }
        // Los datos vienen sin cabecera. Si alguna versión de iOS se la dejara puesta, se quita.
        val d = (got ?: ByteArray(0)).let { g -> if (g.size >= 12 && ByteBuffer.wrap(g).order(ByteOrder.LITTLE_ENDIAN).let { it.getInt(0) == g.size && it.getShort(4).toInt() == 2 && g[6] == k[6] && g[7] == k[7] }) g.copyOfRange(12, g.size) else g }
        val r = said ?: return -5; val n = if (d.isEmpty()) 0 else d.size + 12; val b = ByteBuffer.allocate(n + r.size).order(ByteOrder.LITTLE_ENDIAN)
        if (n > 0) b.putInt(n).putShort(2).put(k, 6, 6).put(d)
        b.put(r); back = b.array(); at = 0; return 0
    }
    override fun close() = onMain { c.requestCloseSession() }
}
