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
}
