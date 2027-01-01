package app.alphareimagined.data

import app.alphareimagined.core.Reach
import app.alphareimagined.core.Tongue
import app.alphareimagined.core.say
import app.alphareimagined.core.speak
import android.content.Context
import android.net.Uri
import android.os.Environment
import androidx.core.content.edit
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

enum class ThemeMode { SYSTEM, LIGHT, DARK }
enum class PairMode { BOTH, JPEG, RAW }
/** Quién lee la tarjeta por cable: la app, Android, o la app y si no puede, Android. */
enum class UsbAccess { AUTO, DIRECT, SYSTEM }

data class SavedCamera(val ssid: String, val password: String, val model: String)
/** La cámara emparejada por Bluetooth. */
data class SavedBlue(val address: String, val name: String)

data class Settings(
    /** Ruta dentro del almacenamiento ("DCIM/…") o la uri de un árbol SAF. */
    val folder: String = DEFAULT_FOLDER,
    /** Dónde van los vídeos que se exportan con un LUT. */
    val films: String = FILMS_FOLDER,
    /** Y dónde, las dobles exposiciones. */
    val prints: String = PRINTS_FOLDER,
    val dayFolders: Boolean = false,
    val pair: PairMode = PairMode.BOTH,
    val skipDuplicates: Boolean = true,
    val matchGallery: Boolean = false,
    val autoConnect: Boolean = false,
    val releaseWifi: Boolean = false,
    val keepScreen: Boolean = true,
    val haptics: Boolean = true,
    val sounds: Boolean = true,
    /** Mirar las fotos para agruparlas por tema, juntar las casi iguales y encontrar parecidas. Todo en el móvil. */
    val recognize: Boolean = true,
    /** Guardar en el móvil una copia de cada foto que se dispara desde él. */
    val remoteCopy: Boolean = true,
    /** Rejilla de tercios sobre la imagen en directo. */
    val grid: Boolean = false,
    val theme: ThemeMode = ThemeMode.SYSTEM,
    val columns: Int = 3,
    /** Calidad de los JPG al guardarlos. 100 es el archivo original, sin tocar. */
    val quality: Int = Squeeze.ORIGINAL,
    val language: Tongue = Tongue.ENGLISH,
    val usb: UsbAccess = UsbAccess.AUTO,
    /** La última vez solo Android supo leer la tarjeta: en automático se empieza por ahí. */
    val viaAndroid: Boolean = false,
    /** Hasta dónde aguanta la cámara las lecturas largas por cable. */
    val reach: Reach = Reach(),
    val cameras: List<SavedCamera> = emptyList(),
    val blue: SavedBlue? = null,
    /** Mandar a la cámara dónde se está, para que lo guarde en cada foto. */
    val geotag: Boolean = false,
) {
    val isTree get() = folder.startsWith("content://")
    val folderLabel get() = if (isTree) Uri.parse(folder).lastPathSegment?.substringAfter(':')?.ifEmpty { say.storage } ?: folder else plain(folder)

    val filmsLabel get() = label(films)
    val printsLabel get() = label(prints)
    private fun label(f: String) = if (f.startsWith("content://")) Uri.parse(f).lastPathSegment?.substringAfter(':')?.ifEmpty { say.storage } ?: f else plain(f)

    companion object {
        /** Una carpeta, como se enseña. Donde no hay carpetas, el nombre del álbum. */
        fun plain(path: String) = if (app.alphareimagined.Here.FOLDERS) path else path.substringAfterLast('/')
        const val FILMS_FOLDER = "Movies/Alpha Color"
        const val PRINTS_FOLDER = "Pictures/Alpha Double"
        const val DEFAULT_FOLDER = "DCIM/Alpha Reimagined"
        val PICTURES_FOLDER = "${Environment.DIRECTORY_PICTURES}/Alpha Reimagined"
    }
}

class Prefs(context: Context) {
    private val p = context.getSharedPreferences("ajustes", Context.MODE_PRIVATE)
    private val state = MutableStateFlow(load().also { speak(it.language) })
    val flow: StateFlow<Settings> = state
    val now get() = state.value

    fun update(f: (Settings) -> Settings) {
        val s = f(state.value)
        state.value = s
        speak(s.language)
        p.edit {
            putString("language", s.language.name)
            putString("usb", s.usb.name)
            putBoolean("viaAndroid", s.viaAndroid)
            putInt("reach", if (s.reach.top) -s.reach.sectors else s.reach.sectors)
            putString("folder", s.folder)
            putString("films", s.films)
            putString("prints", s.prints)
            putBoolean("dayFolders", s.dayFolders)
            putString("pair", s.pair.name)
            putBoolean("skip", s.skipDuplicates)
            putBoolean("match", s.matchGallery)
            putBoolean("autoLast", s.autoConnect)
            putBoolean("release", s.releaseWifi)
            putBoolean("screen", s.keepScreen)
            putBoolean("haptics", s.haptics)
            putBoolean("sounds", s.sounds)
            putBoolean("recognize", s.recognize)
            putBoolean("remoteCopy", s.remoteCopy)
            putBoolean("grid", s.grid)
            putString("theme", s.theme.name)
            putInt("columns", s.columns)
            putInt("quality", s.quality)
            putString("blue", s.blue?.let { "${it.address}\t${it.name}" })
            putBoolean("geotag", s.geotag)
            putString("cameras", s.cameras.joinToString("\n") { "${it.ssid}\t${it.password}\t${it.model}" })
        }
    }

    private inline fun <reified E : Enum<E>> enum(key: String, def: E) =
        enumValues<E>().firstOrNull { it.name == p.getString(key, null) } ?: def

    private fun load() = Settings(
        folder = p.getString("folder", null) ?: Settings.DEFAULT_FOLDER,
        films = p.getString("films", null) ?: Settings.FILMS_FOLDER,
        prints = p.getString("prints", null) ?: Settings.PRINTS_FOLDER,
        dayFolders = p.getBoolean("dayFolders", false),
        pair = enum("pair", PairMode.BOTH),
        skipDuplicates = p.getBoolean("skip", true),
        matchGallery = p.getBoolean("match", false),
        autoConnect = p.getBoolean("autoLast", false),
        releaseWifi = p.getBoolean("release", false),
        keepScreen = p.getBoolean("screen", true),
        haptics = p.getBoolean("haptics", true),
        sounds = p.getBoolean("sounds", true),
        recognize = p.getBoolean("recognize", true),
        remoteCopy = p.getBoolean("remoteCopy", true),
        grid = p.getBoolean("grid", false),
        theme = enum("theme", ThemeMode.SYSTEM),
        language = enum("language", Tongue.ENGLISH),
        usb = enum("usb", UsbAccess.AUTO),
        viaAndroid = p.getBoolean("viaAndroid", false),
        reach = p.getInt("reach", 0).let { Reach(kotlin.math.abs(it), it < 0) },
        columns = p.getInt("columns", 3).coerceIn(2, 6),
        quality = p.getInt("quality", Squeeze.ORIGINAL).let { q -> if (q in Squeeze.STEPS) q else Squeeze.ORIGINAL },
        blue = p.getString("blue", null)?.split('\t')?.takeIf { it.size == 2 }?.let { (a, n) -> SavedBlue(a, n) },
        geotag = p.getBoolean("geotag", false),
        cameras = p.getString("cameras", null).orEmpty().lines().mapNotNull {
            it.split('\t').takeIf { f -> f.size == 3 }?.let { (s, w, m) -> SavedCamera(s, w, m) }
        },
    )
}
