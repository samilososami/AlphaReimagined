package android.system

object Os { fun setenv(k: String, v: String, o: Boolean) { platform.posix.setenv(k, v, if (o) 1 else 0) } }
class ErrnoException(m: String, val errno: Int) : Exception(m)
object OsConstants { val ENOSPC = platform.posix.ENOSPC }
