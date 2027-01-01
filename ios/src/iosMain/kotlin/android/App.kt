package android.app

open class Application : android.content.Context() { open fun onCreate() {} }
class ActivityManager {
    val isLowRamDevice get() = platform.Foundation.NSProcessInfo.processInfo.physicalMemory < (2800uL shl 20)
}
