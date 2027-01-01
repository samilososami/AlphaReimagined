package java.text

import java.util.Date
import java.util.Locale
import platform.Foundation.NSString
import platform.Foundation.decomposedStringWithCanonicalMapping
import platform.Foundation.precomposedStringWithCanonicalMapping

object Normalizer { enum class Form { NFD, NFC }; fun normalize(s: CharSequence, f: Form): String { @Suppress("CAST_NEVER_SUCCEEDS") val n = s.toString() as NSString; return if (f == Form.NFD) n.decomposedStringWithCanonicalMapping else n.precomposedStringWithCanonicalMapping } }
class SimpleDateFormat(private val p: String, private val l: Locale = Locale.US) { fun format(d: Date) = java.time.write(p, l, java.time.LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(d.time), java.time.ZoneId.systemDefault())) }
