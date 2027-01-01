package android.os

import platform.Foundation.NSProcessInfo
import platform.Foundation.NSProcessInfoThermalState
import platform.Foundation.isLowPowerModeEnabled
import platform.Foundation.thermalState
import platform.UIKit.UIDevice

object Build {
    val MANUFACTURER = "Apple"; val MODEL: String get() = UIDevice.currentDevice.model; val SUPPORTED_ABIS = arrayOf("arm64-v8a")
    object VERSION { const val SDK_INT = 36; val RELEASE: String get() = UIDevice.currentDevice.systemVersion }
    object VERSION_CODES { const val Q = 29; const val R = 30; const val S = 31; const val TIRAMISU = 33; const val UPSIDE_DOWN_CAKE = 34; const val VANILLA_ICE_CREAM = 35 }
}
object SystemClock { fun elapsedRealtime() = System.nanoTime() / 1_000_000; fun uptimeMillis() = elapsedRealtime(); fun elapsedRealtimeNanos() = System.nanoTime() }
object Process { fun setThreadPriority(n: Int) { platform.Foundation.NSThread.setThreadPriority(if (n > 0) .3 else .5) } }
class PowerManager {
    val isPowerSaveMode get() = NSProcessInfo.processInfo.isLowPowerModeEnabled()
    val currentThermalStatus get() = NSProcessInfo.processInfo.thermalState.ordinal
    companion object { const val THERMAL_STATUS_SEVERE = 2 }
}
object Environment { const val DIRECTORY_PICTURES = "Pictures"; const val DIRECTORY_DCIM = "DCIM"; const val DIRECTORY_MOVIES = "Movies" }
class ParcelFileDescriptor internal constructor(private val f: java.io.RandomAccessFile) : java.io.Closeable { val fileDescriptor get() = f.fd; val statSize get() = f.length(); override fun close() = f.close()
    companion object { const val MODE_READ_ONLY = 1; fun open(f: java.io.File, mode: Int) = ParcelFileDescriptor(java.io.RandomAccessFile(f, if (mode == MODE_READ_ONLY) "r" else "rw")) } }
class Looper { companion object { fun getMainLooper() = Looper() } }
