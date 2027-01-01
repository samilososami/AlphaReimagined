package app.alphareimagined.core

/** Textos de ordenar las fotos del móvil, de las apartadas y de lo que solo se puede hacer con el cable. */
interface TidyWords {
    // Los RAW que tienen su JPG
    val sweepPaired: String
    val sweepPairedNote: String
    val jpegStays: String
    fun keptAlone(n: Int): String

    // Por Wi-Fi no se borra
    val cableToFree: String
    val cableToFreeNote: String
    val connectCable: String

    // Ordenar
    val tidy: String
    val tidyNote: String
    val tidyReading: String
    val tidyMatching: String
    val tidySeeing: String
    val tidyComparing: String
    val tidyLookingNote: String
    val tidyNone: String
    fun tidyNoneNote(files: Int): String
    val tidyFrees: String
    fun tidyTwins(n: Int): String
    val tidyTwinsNote: String
    fun tidySeries(n: Int): String
    fun tidySplit(keep: Int, away: Int): String
    val keepAll: String
    val keepBest: String
    val nextSeries: String
    fun tidyFresh(n: Int, since: String): String
    val tidyPast: String
    fun tidyPastNote(size: String, aside: Int, twins: Int): String
    fun tidyStay(keep: Int, all: Int): String
    val tidyRest: String
    val packSmall: String
    fun packSmallNote(percent: Int): String
    val packWhole: String
    val packWholeNote: String
    val packRaw: String
    fun packRawKept(size: String): String
    fun packRawLost(size: String): String
    val tidyUntouched: String
    val tidyGo: String
    fun zipWill(size: String): String
    val nothingToZip: String
    val stays: String
    val toZip: String
    val magnify: String
    val tidying: String
    val tidyingNote: String
    fun tidied(size: String): String
    fun tidiedAside(n: Int): String
    fun tidiedTwins(n: Int): String
    fun tidyLeft(n: Int): String
    val tidyFailed: String
    val tidyFolder: String
    val tidyOld: String

    // Apartadas
    val aside: String
    fun asideNote(files: String, size: String): String
    val asideWhere: String
    val asideEmpty: String
    val asideEmptyNote: String
    val viewAside: String
    val restore: String
    val restoring: String
    fun restored(n: Int): String
    val restoreFailed: String
    val exportZip: String
    val exporting: String
    val exported: String
    val exportFailed: String
    fun deleteAside(n: Int): String
    val deleteAsideNote: String
    val selectAll: String
    val lighter: String
}

internal object EnglishTidy : TidyWords {
    private fun files(n: Int) = English.files(n)
    override val sweepPaired = "RAW with their JPG"
    override val sweepPairedNote = "The JPG stays on the card. A RAW without a JPG is never deleted."
    override val jpegStays = "The JPG of each one stays on the camera."
    override fun keptAlone(n: Int) = if (n == 1) "1 RAW kept: its JPG could not be confirmed on the card." else "${English.number(n)} RAW kept: their JPG could not be confirmed on the card."
    override val cableToFree = "Freed over the cable"
    override val cableToFreeNote = "Over Wi-Fi the camera does not allow deleting. With the cable, in Mass Storage mode, it takes one button."
    override val connectCable = "Connect the cable"

    override val tidy = "Tidy up photos"
    override val tidyNote = "Repeated and near-identical ones on the phone"
    override val tidyReading = "Opening each photo"
    override val tidyMatching = "Looking for repeated files"
    override val tidySeeing = "Looking at the photos"
    override val tidyComparing = "Comparing sharpness"
    override val tidyLookingNote = "All of it on the phone. Next time only the new ones are looked at."
    override val tidyNone = "Everything in order"
    override fun tidyNoneNote(files: Int) = "${files(files)} checked. Nothing repeated and no near-identical photos."
    override val tidyFrees = "to free on the phone"
    override fun tidyTwins(n: Int) = if (n == 1) "1 exact copy" else "${English.number(n)} exact copies"
    override val tidyTwinsNote = "Deleted. One of each stays."
    override fun tidySeries(n: Int) = if (n == 1) "1 near-identical set" else "${English.number(n)} near-identical sets"
    override fun tidySplit(keep: Int, away: Int) = (if (keep == 1) "1 stays" else "${English.number(keep)} stay") + ", " + if (away == 1) "1 is set aside" else "${English.number(away)} are set aside"
    override val keepAll = "Keep all"
    override val keepBest = "Keep the best"
    override val nextSeries = "Next"
    override fun tidyFresh(n: Int, since: String) = (if (n == 0) "Nothing new" else if (n == 1) "1 new file" else "${English.number(n)} new files") + " since $since"
    override val tidyPast = "Previous times"
    override fun tidyPastNote(size: String, aside: Int, twins: Int) = listOfNotNull("$size freed", "${English.number(aside)} set aside".takeIf { aside > 0 }, (if (twins == 1) "1 copy removed" else "${English.number(twins)} copies removed").takeIf { twins > 0 }).joinToString(", ")
    override fun tidyStay(keep: Int, all: Int) = if (keep == 1) "1 of $all stays" else "$keep of $all stay"
    override val tidyRest = "The rest go into a .zip inside the app"
    override val packSmall = "Extra small"
    override fun packSmallNote(percent: Int) = "Each JPG takes $percent % less, at the same resolution. The original quality cannot be recovered."
    override val packWhole = "Originals"
    override val packWholeNote = "Identical files, but hardly any smaller: photos leave the camera already compressed."
    override val packRaw = "Keep their RAW too"
    override fun packRawKept(size: String) = "$size that cannot be made smaller"
    override fun packRawLost(size: String) = "$size of RAW will be deleted. Their JPG are kept."
    override val tidyUntouched = "Edited photos and videos are only removed when they are exact copies."
    override val tidyGo = "Tidy up"
    override fun zipWill(size: String) = "The .zip will take about $size"
    override val nothingToZip = "Nothing goes into the .zip"
    override val stays = "Stays"
    override val toZip = "To the .zip"
    override val magnify = "Compare up close"
    override val tidying = "Tidying up"
    override val tidyingNote = "Each photo is read back from the .zip before leaving the gallery."
    override fun tidied(size: String) = "$size free"
    override fun tidiedAside(n: Int) = if (n == 1) "1 file set aside in the .zip" else "${English.number(n)} files set aside in the .zip"
    override fun tidiedTwins(n: Int) = if (n == 1) "1 repeated copy deleted" else "${English.number(n)} repeated copies deleted"
    override fun tidyLeft(n: Int) = if (n == 1) "1 file could not be moved and is still in the gallery." else "${English.number(n)} files could not be moved and are still in the gallery."
    override val tidyFailed = "Not tidied up"
    override val tidyFolder = "The app folder is outside the gallery. Choose one inside DCIM or Pictures in Settings."
    override val tidyOld = "Tidying up needs Android 11 or later."

    override val aside = "Set aside"
    override fun asideNote(files: String, size: String) = "$files, $size"
    override val asideWhere = "In a .zip inside the app. Uninstalling it without keeping its data deletes them."
    override val asideEmpty = "Nothing set aside"
    override val asideEmptyNote = "Near-identical photos end up here when tidying up."
    override val viewAside = "View in Set aside"
    override val restore = "Restore"
    override val restoring = "Restoring"
    override fun restored(n: Int) = if (n == 1) "1 file back in the gallery" else "${English.number(n)} files back in the gallery"
    override val restoreFailed = "Not restored"
    override val exportZip = "Export the .zip"
    override val exporting = "Exporting"
    override val exported = ".zip exported"
    override val exportFailed = "Not exported"
    override fun deleteAside(n: Int) = if (n == 1) "Delete 1 file forever" else "Delete ${English.number(n)} files forever"
    override val deleteAsideNote = "They leave the .zip and cannot be recovered."
    override val selectAll = "Select all"
    override val lighter = "Compressed"
}

internal object SpanishTidy : TidyWords {
    private fun files(n: Int) = Spanish.files(n)
    override val sweepPaired = "RAW que tienen su JPG"
    override val sweepPairedNote = "El JPG se queda en la tarjeta. Un RAW sin JPG no se borra nunca."
    override val jpegStays = "El JPG de cada uno se queda en la cámara."
    override fun keptAlone(n: Int) = if (n == 1) "1 RAW se ha quedado: no se ha podido confirmar su JPG en la tarjeta." else "${Spanish.number(n)} RAW se han quedado: no se ha podido confirmar su JPG en la tarjeta."
    override val cableToFree = "Se libera por cable"
    override val cableToFreeNote = "Por Wi-Fi la cámara no deja borrar. Con el cable, en modo Almac.masivo, basta un botón."
    override val connectCable = "Conectar por cable"

    override val tidy = "Ordenar las fotos"
    override val tidyNote = "Las repetidas y las casi iguales del móvil"
    override val tidyReading = "Abriendo cada foto"
    override val tidyMatching = "Buscando archivos repetidos"
    override val tidySeeing = "Mirando las fotos"
    override val tidyComparing = "Comparando la nitidez"
    override val tidyLookingNote = "Todo ocurre en el móvil. La próxima vez solo se miran las nuevas."
    override val tidyNone = "Todo en orden"
    override fun tidyNoneNote(files: Int) = "${files(files)} revisados. No hay copias repetidas ni fotos casi iguales."
    override val tidyFrees = "que se liberan en el móvil"
    override fun tidyTwins(n: Int) = if (n == 1) "1 copia exacta" else "${Spanish.number(n)} copias exactas"
    override val tidyTwinsNote = "Se eliminan. De cada una queda un archivo."
    override fun tidySeries(n: Int) = if (n == 1) "1 serie casi igual" else "${Spanish.number(n)} series casi iguales"
    override fun tidySplit(keep: Int, away: Int) = (if (keep == 1) "Se queda 1" else "Se quedan ${Spanish.number(keep)}") + " y " + (if (away == 1) "se aparta 1" else "se apartan ${Spanish.number(away)}")
    override val keepAll = "Dejar todas"
    override val keepBest = "Dejar la mejor"
    override val nextSeries = "Siguiente"
    override fun tidyFresh(n: Int, since: String) = (if (n == 0) "Nada nuevo" else if (n == 1) "1 archivo nuevo" else "${Spanish.number(n)} archivos nuevos") + " desde " + (if (since.startsWith("ayer") || since.startsWith("hoy")) since else "el $since")
    override val tidyPast = "Otras veces"
    override fun tidyPastNote(size: String, aside: Int, twins: Int) = listOfNotNull("$size liberados", (if (aside == 1) "1 apartada" else "${Spanish.number(aside)} apartadas").takeIf { aside > 0 }, (if (twins == 1) "1 copia eliminada" else "${Spanish.number(twins)} copias eliminadas").takeIf { twins > 0 }).joinToString(", ")
    override fun tidyStay(keep: Int, all: Int) = if (keep == 1) "Se queda 1 de $all" else "Se quedan $keep de $all"
    override val tidyRest = "Las demás van a un .zip dentro de la app"
    override val packSmall = "Supercomprimidas"
    override fun packSmallNote(percent: Int) = "Cada JPG ocupa un $percent % menos, con la misma resolución. La calidad original no se puede recuperar."
    override val packWhole = "Originales"
    override val packWholeNote = "Archivos idénticos, pero casi no encogen: las fotos ya salen comprimidas de la cámara."
    override val packRaw = "Guardar también sus RAW"
    override fun packRawKept(size: String) = "$size que no se pueden encoger"
    override fun packRawLost(size: String) = "Se eliminan $size en RAW. Sus JPG se guardan."
    override val tidyUntouched = "Las fotos editadas y los vídeos solo se quitan si son copias exactas."
    override val tidyGo = "Ordenar"
    override fun zipWill(size: String) = "El .zip ocupará unos $size"
    override val nothingToZip = "Nada va al .zip"
    override val stays = "Se queda"
    override val toZip = "Al .zip"
    override val magnify = "Comparar de cerca"
    override val tidying = "Ordenando"
    override val tidyingNote = "Cada foto se lee de vuelta desde el .zip antes de salir de la galería."
    override fun tidied(size: String) = "$size libres"
    override fun tidiedAside(n: Int) = if (n == 1) "1 archivo apartado en el .zip" else "${Spanish.number(n)} archivos apartados en el .zip"
    override fun tidiedTwins(n: Int) = if (n == 1) "1 copia repetida eliminada" else "${Spanish.number(n)} copias repetidas eliminadas"
    override fun tidyLeft(n: Int) = if (n == 1) "1 archivo no se ha podido mover y sigue en la galería." else "${Spanish.number(n)} archivos no se han podido mover y siguen en la galería."
    override val tidyFailed = "No se han ordenado"
    override val tidyFolder = "La carpeta de la app está fuera de la galería. En Ajustes se puede elegir una dentro de DCIM o Pictures."
    override val tidyOld = "Para ordenar las fotos hace falta Android 11 o posterior."

    override val aside = "Apartadas"
    override fun asideNote(files: String, size: String) = "$files, $size"
    override val asideWhere = "En un .zip dentro de la app. Si se desinstala sin conservar sus datos, se pierden."
    override val asideEmpty = "Nada apartado"
    override val asideEmptyNote = "Aquí llegan las fotos casi iguales al ordenar."
    override val viewAside = "Ver en Apartadas"
    override val restore = "Recuperar"
    override val restoring = "Recuperando"
    override fun restored(n: Int) = if (n == 1) "1 archivo de vuelta en la galería" else "${Spanish.number(n)} archivos de vuelta en la galería"
    override val restoreFailed = "No se han recuperado"
    override val exportZip = "Exportar el .zip"
    override val exporting = "Exportando"
    override val exported = ".zip exportado"
    override val exportFailed = "No se ha exportado"
    override fun deleteAside(n: Int) = if (n == 1) "Eliminar 1 archivo para siempre" else "Eliminar ${Spanish.number(n)} archivos para siempre"
    override val deleteAsideNote = "Salen del .zip y no se pueden recuperar."
    override val selectAll = "Seleccionar todas"
    override val lighter = "Comprimida"
}
