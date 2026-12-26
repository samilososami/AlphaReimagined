package app.alphareimagined.core

import org.json.JSONArray

/** Una versión publicada y su APK. [digest] es la huella que da GitHub del archivo, para saber si ha llegado entero. */
data class Edition(val name: String, val url: String, val size: Long, val digest: String?)

private fun numbers(v: String) = Regex("""\d+""").findAll(v.substringBefore('-').substringBefore('+')).map { it.value.toLong() }.toList()

/** Si [a] es posterior a [b]: la 1.10 va detrás de la 1.9. */
fun later(a: String, b: String): Boolean {
    val x = numbers(a); val y = numbers(b)
    for (i in 0 until maxOf(x.size, y.size)) { val d = (x.getOrElse(i) { 0 }).compareTo(y.getOrElse(i) { 0 }); if (d != 0) return d > 0 }
    return false
}

/** La más nueva de las publicadas que trae APK. Solo valen archivos de [home]: de otro sitio no se instala nada. */
fun newest(json: String, home: String): Edition? {
    val all = JSONArray(json); var best: Edition? = null
    for (i in 0 until all.length()) {
        val r = all.getJSONObject(i)
        if (r.optBoolean("draft") || r.optBoolean("prerelease")) continue
        val tag = r.optString("tag_name").trimStart('v', 'V'); if (numbers(tag).isEmpty()) continue
        val files = r.optJSONArray("assets") ?: continue
        val apk = (0 until files.length()).map(files::getJSONObject).firstOrNull { it.optString("name").endsWith(".apk", true) && it.optString("state", "uploaded") == "uploaded" && it.optString("browser_download_url").startsWith(home) } ?: continue
        val e = Edition(tag, apk.getString("browser_download_url"), apk.optLong("size"), apk.optString("digest").takeIf { it.startsWith("sha256:") }?.substringAfter(':')?.lowercase())
        if (best == null || later(e.name, best.name)) best = e
    }
    return best
}
