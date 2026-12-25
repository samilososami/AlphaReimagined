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
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Vigila el puerto USB: qué cámara hay, en qué modo está y si tenemos permiso. */
class UsbLink(context: Context) {
    sealed interface State {
        data object Empty : State
        /** Hay una Sony, pero solo ofrece cosas que no sirven para copiar (webcam, por ejemplo). */
        data class Useless(val device: UsbDevice) : State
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
        val camera = devices.firstOrNull { disk(it) != null } ?: devices.firstOrNull { ptp(it) != null }
        if (camera != null && camera.deviceName != last) { last = camera.deviceName; Trace.add("USB: " + describe(camera)) }
        state.value = when {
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

    fun isDisk(device: UsbDevice) = disk(device) != null

    fun open(device: UsbDevice): UsbPipe {
        val face = disk(device) ?: ptp(device) ?: throw IOException("La cámara no comparte la tarjeta por el cable")
        val connection = usb.openDevice(device) ?: throw IOException("Android no deja abrir la cámara")
        if (!connection.claimInterface(face, true)) {
            connection.close(); throw IOException("Otra app está usando la cámara")
        }
        return Pipe(connection, face)
    }

    private class Pipe(private val c: UsbDeviceConnection, private val face: UsbInterface) : UsbPipe {
        private fun end(dir: Int) = (0 until face.endpointCount).map(face::getEndpoint)
            .first { it.type == UsbConstants.USB_ENDPOINT_XFER_BULK && it.direction == dir }
        private val out: UsbEndpoint = end(UsbConstants.USB_DIR_OUT)
        private val input: UsbEndpoint = end(UsbConstants.USB_DIR_IN)
        override val packetSize = input.maxPacketSize

        override fun write(data: ByteArray, len: Int) = c.bulkTransfer(out, data, len, 5000)
        override fun read(into: ByteArray, off: Int, len: Int, timeoutMs: Int) = c.bulkTransfer(input, into, off, len, timeoutMs)
        override fun clearHalt() {
            for (e in listOf(out, input)) c.controlTransfer(0x02, 0x01, 0, e.address, null, 0, 1000)
        }
        override fun reset() {
            // Cada clase tiene su propia orden de reinicio.
            c.controlTransfer(0x21, if (face.interfaceClass == UsbConstants.USB_CLASS_MASS_STORAGE) 0xFF else 0x66, 0, face.id, null, 0, 2000)
            clearHalt()
        }
        override fun control(type: Int, request: Int, value: Int, into: ByteArray, len: Int) = c.controlTransfer(type, request, value, face.id, into, len, 1000)
        override fun close() {
            runCatching { c.releaseInterface(face) }
            c.close()
        }
    }

    companion object {
        const val SONY = 0x054C
        private const val PERMISSION = "app.alphareimagined.USB_PERMISSION"

        private fun describe(d: UsbDevice) = "%04X:%04X %s %s; ".format(d.vendorId, d.productId, d.manufacturerName, d.productName) +
            (0 until d.interfaceCount).map(d::getInterface).joinToString { "clase %d/%d/%d".format(it.interfaceClass, it.interfaceSubclass, it.interfaceProtocol) }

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
