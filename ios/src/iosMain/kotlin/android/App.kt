package android.app

object Activity { const val RESULT_OK = -1 }
open class Application : android.content.Context() { open fun onCreate() {} }
class ActivityManager {
    val isLowRamDevice get() = platform.Foundation.NSProcessInfo.processInfo.physicalMemory < (2800uL shl 20)
}
