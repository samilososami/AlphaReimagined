package app.alphareimagined.core

/** Cómo distinguir una foto de la cámara entre todas las del móvil. */
object Finds {
    /** Sony también hace móviles: el modelo tiene que ser de cámara. */
    private val CAMERA = Regex("^(ILCE|ILCA|ILME|ILX|ZV|DSC|SLT|NEX|DSLR|MPC|PXW|FDR|HDR|FX\\d|FX-)", RegexOption.IGNORE_CASE)
    private val COPY = Regex("""( ?\(\d{1,3}\)|~\d{1,3}|_copy)$""", RegexOption.IGNORE_CASE)
    /** Nombres que ponen los móviles, las capturas y las apps de mensajería: ahí no se mira. */
    private val PHONE = Regex("""^(\d{8}_\d{6}|IMG-\d{8}-WA|VID-\d{8}-WA|Screenshot|Screen_Recording|PXL_|IMG_\d{8}_|VID_\d{8}_|MVIMG)""", RegexOption.IGNORE_CASE)
    private val ELSEWHERE = Regex("""(Screenshots|WhatsApp|Telegram|\.thumbnails)""", RegexOption.IGNORE_CASE)
    private val CLIP = Regex("""^(C\d{4}|MAH\d{5}|\d{5}|MAQ\d{5})\.(mp4|mts|m2ts)$""", RegexOption.IGNORE_CASE)

    fun isCamera(make: String?, model: String?) = make?.trim().equals("SONY", true) && model != null && CAMERA.containsMatchIn(model.trim())

    /** Nombre original de una copia: «DSC01234 (1).JPG» es DSC01234.JPG. */
    fun clean(name: String): String {
        val stem = name.substringBeforeLast('.'); val ext = name.substringAfterLast('.', "")
        return stem.replace(COPY, "") + if (ext.isEmpty()) "" else ".$ext"
    }

    /** El nombre de un editor sin su versión ni su sistema: «Adobe Lightroom 9.1 (Android)» es «Lightroom». */
    fun editor(signed: String): String = if (signed.contains("Lightroom", true)) "Lightroom" else signed.removePrefix("Adobe ").replace(Regex("""\s+(\(.*|v?\d+(\.\d+)*(\s.*)?)$"""), "").trim().ifEmpty { signed.trim() }.take(24)

    /** Si merece la pena abrir el archivo para salir de dudas. */
    fun worthLooking(name: String, path: String, video: Boolean): Boolean {
        val ext = name.substringAfterLast('.', "").lowercase()
        if (video) return ext in setOf("mp4", "mts", "m2ts") && !PHONE.containsMatchIn(name)
        if (ext == "arw") return true
        return ext in setOf("jpg", "jpeg", "hif", "heif") && !PHONE.containsMatchIn(name) && !ELSEWHERE.containsMatchIn(path)
    }

    /** Los vídeos de las Sony se declaran XAVC al principio del archivo. */
    fun isClip(head: ByteArray, name: String): Boolean {
        if (head.size >= 12 && String(head, 4, 4, Charsets.ISO_8859_1) == "ftyp") return String(head, 8, minOf(40, head.size - 8), Charsets.ISO_8859_1).contains("XAVC")
        return CLIP.matches(name) && head.size > 200 && (head[0] == 0x47.toByte() || head[4] == 0x47.toByte())
    }
}
