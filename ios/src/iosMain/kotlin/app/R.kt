package app.alphareimagined

object BuildConfig { const val VERSION_NAME = "2.1"; const val DEBUG = false }

/** Las imágenes, letras y sonidos de la app de Android, que viajan dentro en «res». */
object R {
    private val all = ArrayList<String>()
    private fun add(p: String): Int { all += p; return all.lastIndex }
    fun path(id: Int): String { drawable; font; raw; return all[id] }
    object drawable { val cam_front = add("drawable-nodpi/cam_front.webp"); val ic_mark = add("drawable/ic_mark.xml"); val phone = add("drawable-nodpi/phone.webp"); val tile_usb = add("drawable-nodpi/tile_usb.webp"); val tile_wifi = add("drawable-nodpi/tile_wifi.webp") }
    object font { val archivo_medium = add("font/archivo_medium.ttf"); val archivo_regular = add("font/archivo_regular.ttf"); val archivo_semibold = add("font/archivo_semibold.ttf"); val archivo_wide_bold = add("font/archivo_wide_bold.ttf"); val archivo_wide_semibold = add("font/archivo_wide_semibold.ttf") }
    object raw { val notch = add("raw/notch.wav"); val tick = add("raw/tick.wav") }
}
