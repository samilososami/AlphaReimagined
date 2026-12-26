package app.alphareimagined.link

/** Llamadas directas a usbfs (cpp/usbfs.c). Todas devuelven un número negativo, -errno, si fallan. */
internal object Usbfs {
    init { System.loadLibrary("usbfs") }

    /** Lee como mucho 16 KB de una vez. */
    @JvmStatic external fun read(fd: Int, endpoint: Int, into: ByteArray, off: Int, len: Int, timeoutMs: Int): Int
    @JvmStatic external fun write(fd: Int, endpoint: Int, from: ByteArray, len: Int, timeoutMs: Int): Int
    @JvmStatic external fun clearHalt(fd: Int, endpoint: Int): Int
    @JvmStatic external fun resetPort(fd: Int): Int
    @JvmStatic external fun giveBack(fd: Int, face: Int): Int
    @JvmStatic external fun abilities(fd: Int): Int
    /** Lee de una vez todo lo que quepa. Solo si [abilities] incluye [SCATTER]. */
    @JvmStatic external fun gulp(fd: Int, endpoint: Int, into: ByteArray, off: Int, len: Int, timeoutMs: Int): Int

    /** Un caudal continuo de paquetes, para el vídeo. Devuelve su referencia o un número negativo si no se puede. */
    @JvmStatic external fun flowOpen(fd: Int, endpoint: Int, size: Int, packets: Int, urbs: Int, bulk: Boolean): Long
    @JvmStatic external fun flowRead(handle: Long, into: ByteArray, sizes: IntArray, timeoutMs: Int): Int
    @JvmStatic external fun flowClose(handle: Long)

    const val SCATTER = 8
}
