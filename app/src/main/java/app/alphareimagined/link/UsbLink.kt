package app.alphareimagined.link

import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbEndpoint
import android.hardware.usb.UsbInterface
import android.hardware.usb.UsbManager
import androidx.core.content.ContextCompat
import app.alphareimagined.BuildConfig
import app.alphareimagined.core.Trace
import app.alphareimagined.core.UsbPipe
import app.alphareimagined.core.Told
import app.alphareimagined.core.errno
import app.alphareimagined.core.say
import android.os.SystemClock
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Vigila el puerto USB: qué cámara hay, en qué modo está y si tenemos permiso. */
class UsbLink(context: Context) {
    sealed interface State {
        data object Empty : State
        /** Hay una Sony, pero en un modo que no sirve para nada de lo que hace la app. */
        data class Useless(val device: UsbDevice) : State
        /** Está en «Transmisión USB»: no comparte archivos, manda vídeo como una webcam. */
        data class Stream(val device: UsbDevice, val granted: Boolean) : State
        data class NeedsPermission(val device: UsbDevice, val denied: Boolean = false) : State
        data class Ready(val device: UsbDevice) : State
    }

    private val app = context.applicationContext
    private val usb = app.getSystemService(UsbManager::class.java)
    private val state = MutableStateFlow<State>(State.Empty)
    val flow: StateFlow<State> = state

    init {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context, i: Intent) {
                if (i.action == PERMISSION && !i.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false)) scan(denied = true) else scan()
            }
        }
        ContextCompat.registerReceiver(app, receiver, IntentFilter().apply {
            addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
            addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            addAction(PERMISSION)
        }, ContextCompat.RECEIVER_NOT_EXPORTED)
        scan()
    }

    fun scan(denied: Boolean = false) {
        val devices = runCatching { usb.deviceList.values.toList() }.getOrDefault(emptyList())
        val video = devices.firstOrNull { it.vendorId == SONY && UvcLink.isVideo(it) }
        val camera = video ?: devices.firstOrNull { disk(it) != null } ?: devices.firstOrNull { ptp(it) != null }
        if (camera?.deviceName != last) {
            last = camera?.deviceName
            since = SystemClock.elapsedRealtime()
            Trace.add(if (camera != null) "USB: " + describe(camera) else "USB: camera disconnected")
        }
        state.value = when {
            video != null -> State.Stream(video, usb.hasPermission(video))
            camera != null && usb.hasPermission(camera) -> State.Ready(camera)
            camera != null -> State.NeedsPermission(camera, denied)
            else -> devices.firstOrNull { it.vendorId == SONY }?.let { State.Useless(it) } ?: State.Empty
        }
    }

    fun ask(device: UsbDevice) {
        val i = Intent(PERMISSION).setPackage(app.packageName)
        usb.requestPermission(device, PendingIntent.getBroadcast(app, 0, i, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }

    private var last: String? = null
    private var since = 0L

    /** Recién enchufada, Android aún la está mirando: si se la quitamos a mitad, se queda a medias. */
    suspend fun settle() { delay((SETTLE - (SystemClock.elapsedRealtime() - since)).coerceAtLeast(0)) }

    fun isDisk(device: UsbDevice) = disk(device) != null

    fun open(device: UsbDevice): UsbPipe {
        val face = disk(device) ?: ptp(device) ?: throw Told(say.noUsbShare)
        val connection = usb.openDevice(device) ?: throw Told(say.androidRefused)
        if (!connection.claimInterface(face, true)) {
            connection.close(); throw Told(say.usbBusy)
        }
        return Pipe(connection, face)
    }

    private class Pipe(private val c: UsbDeviceConnection, private val face: UsbInterface) : UsbPipe {
        private fun end(dir: Int) = (0 until face.endpointCount).map(face::getEndpoint)
            .first { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK && it.direction == dir }
        private val out: UsbEndpoint = end(UsbConstants.USB_DIR_OUT)
        private val input: UsbEndpoint = end(UsbConstants.USB_DIR_IN)
        override val packetSize = input.maxPacketSize

        private val fd = c.fileDescriptor
        override var gulp = if (Usbfs.abilities(fd) and Usbfs.SCATTER != 0) 1 shl 20 else SIP; private set

        override fun write(data: ByteArray, len: Int) = Usbfs.write(fd, out.address, data, len, 5000)
        override fun read(into: ByteArray, off: Int, len: Int, timeoutMs: Int): Int {
            if (len <= SIP || gulp <= SIP) return Usbfs.read(fd, input.address, into, off, len, timeoutMs)
            val n = Usbfs.gulp(fd, input.address, into, off, minOf(len, gulp), timeoutMs)
            // Sin memoria para tanto, no ha llegado a pedirse nada: a sorbos, como siempre.
            if (n != -12 && n != -22) return n
            gulp = SIP
            Trace.add("USB: large reads not possible (${errno(n)})")
            return Usbfs.read(fd, input.address, into, off, len, timeoutMs)
        }
        override fun clearHalt(input: Boolean) { Usbfs.clearHalt(fd, (if (input) this.input else out).address) }
        override fun resetClass() {
            // Cada clase tiene su propia orden de reinicio.
            c.controlTransfer(0x21, if (face.interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE) 0xFF else 0x66, 0, face.id, null, 0, 2000)
        }
        override fun resetPort(): Boolean {
            c.releaseInterface(face)
            val r = Usbfs.resetPort(fd)
            if (r < 0) Trace.add("Port reset: ${errno(r)}")
            return c.claimInterface(face, true) && r >= 0
        }
        override fun control(type: Int, request: Int, value: Int, into: ByteArray, len: Int) = c.controlTransfer(type, request, value, face.id, into, len, 1000)
        override fun close() {
            runCatching { Usbfs.giveBack(fd, face.id) }
            c.close()
        }
    }

    companion object {
        const val SONY = 0x054C
        private const val SIP = 16 * 1024
        private const val SETTLE = 1500L
        private const val PERMISSION = "app.alphareimagined.USB_PERMISSION"

        private fun describe(d: UsbDevice) = "%04X:%04X %s %s; ".format(d.vendorId, d.productId, d.manufacturerName, d.productName) +
            (0 until d.interfaceCount).map(d::getInterface).joinToString { "class %d/%d/%d".format(it.interfaceClass, it.interfaceSubclass, it.interfaceProtocol) }

        /** Almacenamiento masivo de una Sony. A otros discos ni nos acercamos. */
        fun disk(d: UsbDevice): UsbInterface? = (0 until d.interfaceCount).map(d::getInterface).firstOrNull { i ->
            (d.vendorId == SONY || BuildConfig.DEBUG) && i.interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE && i.interfaceSubclass == 6 && i.interfaceProtocol == 0x50
        }

        fun ptp(d: UsbDevice): UsbInterface? = (0 until d.interfaceCount).map(d::getInterface).firstOrNull { i ->
            val image = i.interfaceClass == UsbConstants.USB_CLASS_STILL_IMAGE
            val vendorMtp = i.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC && i.name?.contains("MTP", true) == true
            (image || vendorMtp) && (0 until i.endpointCount).count { i.getEndpoint(it).type == UsbConstants.USB_ENDPOINT_XFER_BULK } >= 2
        }
    }
}
