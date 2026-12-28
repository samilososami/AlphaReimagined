package app.alphareimagined.core

/** Textos de la mesa de color, de los LUTs y de lo que ocupa la app. */
interface LabWords {
    val logOnly: String
    val tryLuts: String
    val luts: String
    val lutsTitle: String
    val lutsNote: String
    val pickVideo: String
    val otherVideo: String
    val opening: String
    val clipNoVideo: String
    val clipUnreadable: String

    // Copia ligera
    val heavyTitle: String
    fun heavyNote(what: String, size: String): String
    val heavyLight: String
    val heavyWhole: String
    val thinning: String
    val thinningNote: String

    // La mesa
    fun curve(name: String): String
    val curveTitle: String
    val curveNote: String
    val curvePlain: String
    val curvePlainNote: String
    val asShot: String
    val play: String
    val pause: String
    val strength: String
    val light: String
    val export: String
    fun lookName(id: String, name: String): String
    fun packName(id: String): String
    val myLuts: String
    val moreLuts: String
    val lutUnreadable: String
    val lutAway: String
    fun lutMissing(pack: String, size: String): String

    // La ia
    val suggest: String
    val suggesting: String
    fun trying(name: String): String
    val suggested: String
    fun seen(what: List<String>): String
    val seenNothing: String
    val noAdvice: String
    val adviceUnable: String
    fun scene(id: String): String

    // Exportar
    val exportingVideo: String
    val exportingNote: String
    val videoSaved: String
    fun videoSavedIn(folder: String): String
    val openVideo: String
    val shareVideo: String
    val keepEditing: String
    val exportFailed2: String
    val stopExport: String

    // La biblioteca
    fun lutsIn(n: Int): String
    fun lutsHave(n: Int, all: Int): String
    val getAll: String
    fun getAllNote(size: String): String
    val getPack: String
    val deletePack: String
    val importLut: String
    val importLutNote: String
    fun imported(n: Int): String
    val madeFor: String
    val deleteLut: String
    fun deletePackSure(name: String): String
    val deletePackNote: String
    val byLicence: String

    // Lo que ocupa
    val storageRow: String
    val storageTotal: String
    val storagePhone: String
    val kindApp: String
    val kindAppNote: String
    val kindEye: String
    val kindEyeNote: String
    val kindLuts: String
    val kindAside: String
    val kindPreviews: String
    val kindPreviewsNote: String
    val kindLight: String
    val kindLightNote: String
    val kindData: String
    val kindDataNote: String
    val empty: String
    val clear: String
    val deleteAll: String
    fun deleteAllSure(what: String): String
    val manage: String
    val filmsFolder: String
    val filmsDefault: String
    val filmsBeside: String
}

internal object EnglishLab : LabWords {
    override val logOnly = "Log"
    override val tryLuts = "Try LUTs"
    override val luts = "LUTs"
    override val lutsTitle = "Color for log video"
    override val lutsNote = "Choose a video from the gallery and try LUTs on it. S-Log2, S-Log3 and HLG from any Sony camera. No camera needed."
    override val pickVideo = "Choose a video"
    override val otherVideo = "Another video"
    override val opening = "Opening the video"
    override val clipNoVideo = "This file has no video"
    override val clipUnreadable = "This phone cannot read this video. 4:2:2 10-bit recordings usually need a computer; 4:2:0 works."
    override val heavyTitle = "Edit with a light copy?"
    override fun heavyNote(what: String, size: String) = "This video is $what, $size. A small copy plays without stutter while choosing the LUT. The export always uses the original, at full resolution."
    override val heavyLight = "Make a light copy"
    override val heavyWhole = "Use the original"
    override val thinning = "Making the light copy"
    override val thinningNote = "Only for editing. The original stays as it is."
    override fun curve(name: String) = "Recorded in $name"
    override val curveTitle = "How it was recorded"
    override val curveNote = "The camera writes it in the video. Change it only if the colors look wrong."
    override val curvePlain = "Not log"
    override val curvePlainNote = "A normal video. LUTs work on it too, with less room."
    override val asShot = "As recorded"
    override val play = "Play"
    override val pause = "Pause"
    override val strength = "Strength"
    override val light = "Light"
    override val export = "Export"
    override fun lookName(id: String, name: String) = when (id) { "base/natural" -> "Natural"; "base/soft" -> "Soft"; "base/deep" -> "Contrast"; else -> name }
    override fun packName(id: String) = when (id) { "base" -> "Basic"; "mine" -> "Mine"; "cinema" -> "Cinema"; "portrait" -> "Portrait"; "vivid" -> "Vivid"; "landscape" -> "Landscape"; "golden" -> "Golden hour"; "night" -> "Night"; "vintage" -> "Vintage"; "mono" -> "Black and white"; else -> id }
    override val myLuts = "Imported"
    override val moreLuts = "More LUTs"
    override val lutUnreadable = "This LUT cannot be read"
    override val lutAway = "This LUT is not downloaded"
    override fun lutMissing(pack: String, size: String) = "Preview only. It comes in the $pack pack, $size"
    override val suggest = "Suggest a LUT"
    override val suggesting = "Looking at the video"
    override fun trying(name: String) = "Trying $name"
    override val suggested = "Suggested"
    override fun seen(what: List<String>) = "Seen: " + what.joinToString()
    override val seenNothing = "The three that suit this video best"
    override val noAdvice = "No suggestion this time"
    override val adviceUnable = "This phone cannot run the model"
    override fun scene(id: String) = when (id) { "day" -> "daylight"; "night" -> "night"; "neon" -> "neon lights"; "indoor" -> "indoors"; "people" -> "people"; "portrait" -> "a face"; "warm" -> "warm light"; "city" -> "city"; "landscape" -> "landscape"; "forest" -> "trees"; "beach" -> "sea"; "snow" -> "snow"; "sunset" -> "sunset"; "overcast" -> "cloudy sky"; "action" -> "action"; "food" -> "food"; else -> id }
    override val exportingVideo = "Exporting the video"
    override val exportingNote = "From the original, at full resolution. The app can be left meanwhile."
    override val videoSaved = "Video exported"
    override fun videoSavedIn(folder: String) = "Saved in $folder"
    override val openVideo = "Open"
    override val shareVideo = "Share"
    override val keepEditing = "Keep editing"
    override val exportFailed2 = "The video was not exported"
    override val stopExport = "Stop exporting?"
    override fun lutsIn(n: Int) = if (n == 1) "1 LUT" else "$n LUTs"
    override fun lutsHave(n: Int, all: Int) = "$n of $all on the phone"
    override val getAll = "Download all"
    override fun getAllNote(size: String) = size
    override val getPack = "Download"
    override val deletePack = "Delete pack"
    override val importLut = "Import a LUT"
    override val importLutNote = ".cube, .3dl or a Hald image"
    override fun imported(n: Int) = when (n) { 0 -> "None of those files is a LUT"; 1 -> "1 LUT imported"; else -> "$n LUTs imported" }
    override val madeFor = "Made for"
    override val deleteLut = "Delete LUT"
    override fun deletePackSure(name: String) = "Delete the $name pack?"
    override val deletePackNote = "It can be downloaded again at any time. Videos already exported do not change."
    override val byLicence = "Shared by their authors under open licences. Film names say which stock each look imitates."
    override val storageRow = "What the app takes up and how to free space"
    override val storageTotal = "taken up by the app"
    override val storagePhone = "Free on the phone"
    override val kindApp = "App"
    override val kindAppNote = "The app itself"
    override val kindEye = "Recognition model"
    override val kindEyeNote = "Part of the app. Recognizes photos, suggests LUTs and cuts out subjects"
    override val kindLuts = "LUTs"
    override val kindAside = "Photos set aside"
    override val kindPreviews = "Previews"
    override val kindPreviewsNote = "Made again as they are needed"
    override val kindLight = "Light copy of the video"
    override val kindLightNote = "Deleted when another video is opened"
    override val kindData = "History and albums"
    override val kindDataNote = "What has been downloaded and how it is organized"
    override val empty = "Empty"
    override val clear = "Clear"
    override val deleteAll = "Delete all"
    override fun deleteAllSure(what: String) = "Delete all: $what?"
    override val manage = "Manage"
    override val filmsFolder = "Folder for exported videos"
    override val filmsDefault = "Its own album in the gallery"
    override val filmsBeside = "Together with the camera photos"
}

internal object SpanishLab : LabWords {
    override val logOnly = "Log"
    override val tryLuts = "Probar LUTs"
    override val luts = "LUTs"
    override val lutsTitle = "Color para vídeo en log"
    override val lutsNote = "Se elige un vídeo de la galería y se le prueban LUTs. S-Log2, S-Log3 y HLG de cualquier cámara Sony. No hace falta tenerla conectada."
    override val pickVideo = "Elegir un vídeo"
    override val otherVideo = "Otro vídeo"
    override val opening = "Abriendo el vídeo"
    override val clipNoVideo = "Este archivo no tiene vídeo"
    override val clipUnreadable = "Este móvil no puede leer este vídeo. Lo grabado en 4:2:2 de 10 bits suele necesitar un ordenador; en 4:2:0 funciona."
    override val heavyTitle = "Editar con una copia ligera?"
    override fun heavyNote(what: String, size: String) = "Este vídeo es $what y ocupa $size. Una copia pequeña se mueve sin tirones mientras se elige el LUT. Al exportar se usa siempre el original, en su resolución."
    override val heavyLight = "Hacer una copia ligera"
    override val heavyWhole = "Usar el original"
    override val thinning = "Haciendo la copia ligera"
    override val thinningNote = "Solo para editar. El original se queda como está."
    override fun curve(name: String) = "Grabado en $name"
    override val curveTitle = "Cómo se grabó"
    override val curveNote = "La cámara lo deja escrito en el vídeo. Solo hay que cambiarlo si los colores salen mal."
    override val curvePlain = "Sin log"
    override val curvePlainNote = "Un vídeo normal. Los LUTs también le valen, con menos margen."
    override val asShot = "Como se grabó"
    override val play = "Reproducir"
    override val pause = "Pausar"
    override val strength = "Fuerza"
    override val light = "Luz"
    override val export = "Exportar"
    override fun lookName(id: String, name: String) = when (id) { "base/natural" -> "Natural"; "base/soft" -> "Suave"; "base/deep" -> "Contraste"; else -> name }
    override fun packName(id: String) = when (id) { "base" -> "Básicos"; "mine" -> "Míos"; "cinema" -> "Cine"; "portrait" -> "Retrato"; "vivid" -> "Vívido"; "landscape" -> "Paisaje"; "golden" -> "Hora dorada"; "night" -> "Noche"; "vintage" -> "Vintage"; "mono" -> "Blanco y negro"; else -> id }
    override val myLuts = "Importados"
    override val moreLuts = "Más LUTs"
    override val lutUnreadable = "Este LUT no se puede leer"
    override val lutAway = "Este LUT no está descargado"
    override fun lutMissing(pack: String, size: String) = "Solo es una muestra. Viene en el paquete $pack, $size"
    override val suggest = "Sugerir un LUT"
    override val suggesting = "Mirando el vídeo"
    override fun trying(name: String) = "Probando $name"
    override val suggested = "Sugeridos"
    override fun seen(what: List<String>) = "Se ve: " + what.joinToString()
    override val seenNothing = "Los tres que mejor le quedan a este vídeo"
    override val noAdvice = "Esta vez no hay sugerencia"
    override val adviceUnable = "Este móvil no puede con el modelo"
    override fun scene(id: String) = when (id) { "day" -> "luz de día"; "night" -> "noche"; "neon" -> "luces de neón"; "indoor" -> "interior"; "people" -> "gente"; "portrait" -> "una cara"; "warm" -> "luz cálida"; "city" -> "ciudad"; "landscape" -> "paisaje"; "forest" -> "árboles"; "beach" -> "mar"; "snow" -> "nieve"; "sunset" -> "atardecer"; "overcast" -> "cielo nublado"; "action" -> "acción"; "food" -> "comida"; else -> id }
    override val exportingVideo = "Exportando el vídeo"
    override val exportingNote = "Desde el original, en su resolución. Mientras tanto se puede salir de la app."
    override val videoSaved = "Vídeo exportado"
    override fun videoSavedIn(folder: String) = "Guardado en $folder"
    override val openVideo = "Abrir"
    override val shareVideo = "Compartir"
    override val keepEditing = "Seguir editando"
    override val exportFailed2 = "El vídeo no se ha exportado"
    override val stopExport = "Parar la exportación?"
    override fun lutsIn(n: Int) = if (n == 1) "1 LUT" else "$n LUTs"
    override fun lutsHave(n: Int, all: Int) = "$n de $all en el móvil"
    override val getAll = "Descargar todos"
    override fun getAllNote(size: String) = size
    override val getPack = "Descargar"
    override val deletePack = "Borrar paquete"
    override val importLut = "Importar un LUT"
    override val importLutNote = ".cube, .3dl o una imagen Hald"
    override fun imported(n: Int) = when (n) { 0 -> "Ninguno de esos archivos es un LUT"; 1 -> "1 LUT importado"; else -> "$n LUTs importados" }
    override val madeFor = "Hecho para"
    override val deleteLut = "Borrar LUT"
    override fun deletePackSure(name: String) = "Borrar el paquete $name?"
    override val deletePackNote = "Se puede volver a descargar cuando se quiera. Los vídeos ya exportados no cambian."
    override val byLicence = "Compartidos por sus autores con licencias abiertas. El nombre de cada película dice a cuál imita."
    override val storageRow = "Qué ocupa la app y cómo liberar espacio"
    override val storageTotal = "ocupa la app"
    override val storagePhone = "Libre en el móvil"
    override val kindApp = "App"
    override val kindAppNote = "La propia app"
    override val kindEye = "Modelo de reconocimiento"
    override val kindEyeNote = "Va dentro de la app. Reconoce fotos, sugiere LUTs y recorta sujetos"
    override val kindLuts = "LUTs"
    override val kindAside = "Fotos apartadas"
    override val kindPreviews = "Vistas previas"
    override val kindPreviewsNote = "Se vuelven a hacer cuando hacen falta"
    override val kindLight = "Copia ligera del vídeo"
    override val kindLightNote = "Se borra al abrir otro vídeo"
    override val kindData = "Historial y álbumes"
    override val kindDataNote = "Qué se ha descargado y cómo está ordenado"
    override val empty = "Vacío"
    override val clear = "Vaciar"
    override val deleteAll = "Borrar todo"
    override fun deleteAllSure(what: String) = "Borrar todo: $what?"
    override val manage = "Gestionar"
    override val filmsFolder = "Carpeta de los vídeos exportados"
    override val filmsDefault = "Un álbum propio en la galería"
    override val filmsBeside = "Junto a las fotos de la cámara"
}
