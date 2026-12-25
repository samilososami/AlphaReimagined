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
import app.alphareimagined.core.UsbPipe
import java.io.IOException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

/** Vigila el puerto USB: qué cámara hay, en qué modo está y si tenemos permiso. */
class UsbLink(context: Context) {
    sealed interface State {
        data object Empty : State
        /** Hay una Sony pero montada como disco: hay que pasarla a MTP. */
        data class WrongMode(val device: UsbDevice) : State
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
        val camera = devices.firstOrNull { ptp(it) != null }
        state.value = when {
            camera != null && usb.hasPermission(camera) -> State.Ready(camera)
            camera != null -> State.NeedsPermission(camera, denied)
            else -> devices.firstOrNull { it.vendorId == SONY }?.let { State.WrongMode(it) } ?: State.Empty
        }
    }

    fun ask(device: UsbDevice) {
        val i = Intent(PERMISSION).setPackage(app.packageName)
        usb.requestPermission(device, PendingIntent.getBroadcast(app, 0, i, PendingIntent.FLAG_MUTABLE or PendingIntent.FLAG_UPDATE_CURRENT))
    }

    fun open(device: UsbDevice): UsbPipe {
        val face = ptp(device) ?: throw IOException("La cámara no está en modo MTP")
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
        override fun read(into: ByteArray, len: Int, timeoutMs: Int) = c.bulkTransfer(input, into, len, timeoutMs)
        override fun clearHalt() {
            // Restablece la clase Still Image y desatasca los dos extremos.
            c.controlTransfer(0x21, 0x66, 0, face.id, null, 0, 1000)
            for (e in listOf(out, input)) c.controlTransfer(0x02, 0x01, 0, e.address, null, 0, 1000)
        }
        override fun close() {
            runCatching { c.releaseInterface(face) }
            c.close()
        }
    }

    companion object {
        const val SONY = 0x054C
        private const val PERMISSION = "app.alphareimagined.USB_PERMISSION"

        fun ptp(d: UsbDevice): UsbInterface? = (0 until d.interfaceCount).map(d::getInterface).firstOrNull { i ->
            val image = i.interfaceClass == UsbConstants.USB_CLASS_STILL_IMAGE
            val vendorMtp = i.interfaceClass == UsbConstants.USB_CLASS_VENDOR_SPEC && i.name?.contains("MTP", true) == true
            (image || vendorMtp) && (0 until i.endpointCount).count { i.getEndpoint(it).type == UsbConstants.USB_ENDPOINT_XFER_BULK } >= 2
        }
    }
}
