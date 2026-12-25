package app.alphareimagined.link

import app.alphareimagined.core.Trace

/** Credenciales del Wi-Fi que crea la cámara. */
data class CamCode(val ssid: String, val password: String, val model: String?) {
    companion object {
        const val NFC_MIME = "application/x-sony-pmm"

        /** QR de la cámara: `W01:S:AB12;P:clave;C:ZV-E10;M:...;` o el estándar `WIFI:...`. */
        fun fromQr(text: String?): CamCode? {
            val t = text?.trim().orEmpty()
            val sony = t.startsWith("W01:", true)
            if (!sony && !t.startsWith("WIFI:", true)) return null
            val f = fields(t.substringAfter(':'))
            val s = f["S"]?.takeIf { it.isNotEmpty() } ?: return null
            val model = f["C"]?.takeIf { it.isNotEmpty() } ?: s.substringAfter(':', "").ifEmpty { null }
            val ssid = if (!sony || s.startsWith("DIRECT-", true)) s else "DIRECT-$s" + (model?.let { ":$it" } ?: "")
            Trace.add("QR read: ${f.keys.sorted().joinToString("")}, network $ssid")
            return CamCode(ssid, f["P"].orEmpty(), model)
        }

        private fun fields(s: String): Map<String, String> {
            val out = HashMap<String, String>()
            val cur = StringBuilder()
            var i = 0
            fun flush() {
                val at = cur.indexOf(":")
                if (at > 0) out[cur.substring(0, at).uppercase()] = cur.substring(at + 1)
                cur.clear()
            }
            while (i < s.length) {
                when (val c = s[i]) {
                    '\\' -> if (i + 1 < s.length) cur.append(s[++i])
                    ';' -> flush()
                    else -> cur.append(c)
                }
                i++
            }
            flush()
            return out
        }

        /** Etiqueta NFC de Sony: tramos de tipo (2 bytes), longitud (2) y valor. */
        fun fromNfc(p: ByteArray): CamCode? {
            var i = 0
            var ssid: String? = null
            var pass = ""
            while (i + 4 <= p.size) {
                fun u(k: Int) = p[k].toInt() and 0xFF
                val tag = u(i) shl 8 or u(i + 1)
                val n = u(i + 2) shl 8 or u(i + 3)
                if (i + 4 + n > p.size) break
                val v = String(p, i + 4, n, Charsets.UTF_8).trim('\u0000', ' ')
                if (tag == 0x1000) ssid = v
                if (tag == 0x1001) pass = v
                i += 4 + n
            }
            return ssid?.takeIf { it.isNotEmpty() }?.let { CamCode(it, pass, it.substringAfter(':', "").ifEmpty { null }) }
        }
    }
}
