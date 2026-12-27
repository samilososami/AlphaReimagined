package app.alphareimagined.core

/** Textos de liberar la tarjeta, reunir las fotos que ya estaban en el móvil y buscar por lo que se ve. */
interface CardWords {
    // Borrar de la tarjeta
    val freeUp: String
    fun fresh(n: Int): String
    fun freeSize(size: String): String
    fun freeNote(n: Int): String
    fun ofCard(size: String): String
    val sweepChosen: String
    val sweepAlike: String
    val sweepAlikeNote: String
    val sweepCopied: String
    val sweepOld: String
    val sweepAll: String
    val onlyCopied: String
    fun onlyCopiedNote(missing: Int): String
    val checkingCopies: String
    fun willBeLost(n: Int): String
    fun onlySmaller(n: Int): String
    val nothingCopied: String
    val copiesStay: String
    val recoverNote: String
    val holdToDelete: String
    val deleting: String
    val doNotUnplug: String
    fun freed(size: String): String
    fun filesDeleted(n: Int): String
    fun keptBecause(n: Int): String
    fun someNotDeleted(n: Int): String
    val nothingDeleted: String
    val nothingDeletedTitle: String
    val cannotDelete: String
    val cardReadOnly: String
    val cardLocked: String
    val cardUnwritable: String

    // Reunir
    val gather: String
    val gatherNote: String
    val gatherLooking: String
    val gatherLookingNote: String
    val gatherNone: String
    fun gatherNoneNote(folder: String): String
    fun gatherFound(n: Int): String
    fun gatherFoundNote(folder: String): String
    fun gatherMore(n: Int): String
    fun gatherTwins(n: Int): String
    fun gatherEdited(app: String): String
    val gatherEditedNote: String
    val gatherMove: String
    val gatherMoving: String
    fun gatherDone(n: Int): String
    val gatherDoneNote: String
    val gatherFailed: String
    fun gatherSomeFailed(n: Int): String
    val gatherFolder: String
    val gatherOld: String

    // Buscar
    val searchPhotos: String
    val searchHint: String
    val searchFound: String
    fun searchNone(word: String): String
    val searchTry: String
    val clearSearch: String
    val wrongSubject: String
    val wrongSubjectNote: String
    fun taught(n: Int): String
    val forgetTaught: String
}

internal object EnglishCard : CardWords {
    override val freeUp = "Free up card"
    override fun fresh(n: Int) = "${English.number(n)} new"
    override fun freeSize(size: String) = "Free up $size"
    override fun freeNote(n: Int) = if (n == 1) "1 file already on the phone" else "${English.number(n)} files already on the phone"
    override fun ofCard(size: String) = "of the $size on the card"
    override val sweepChosen = "Selected"
    override val sweepAlike = "Near-identical"
    override val sweepAlikeNote = "The sharpest of each set stays"
    override val sweepCopied = "Already on the phone"
    override val sweepOld = "Older than 30 days"
    override val sweepAll = "Everything on the card"
    override val onlyCopied = "Only those copied to the phone"
    override fun onlyCopiedNote(missing: Int) = if (missing == 1) "1 has no copy on the phone" else "${English.number(missing)} have no copy on the phone"
    override val checkingCopies = "Checking the copies on the phone"
    override fun willBeLost(n: Int) = if (n == 1) "1 file has no copy on the phone and will be lost." else "${English.number(n)} files have no copy on the phone and will be lost."
    override fun onlySmaller(n: Int) = if (n == 1) "The phone copy of 1 photo is compressed: its original is only on the card." else "The phone copies of ${English.number(n)} photos are compressed: their originals are only on the card."
    override val nothingCopied = "None of these are on the phone yet."
    override val copiesStay = "Only deleted from the camera. The copies on the phone stay."
    override val recoverNote = "Deleting cannot be undone. The camera may ask to recover its image database afterwards: accept it."
    override val holdToDelete = "Hold to delete"
    override val deleting = "Deleting from the card"
    override val doNotUnplug = "Keep the camera on and connected"
    override fun freed(size: String) = "$size free"
    override fun filesDeleted(n: Int) = if (n == 1) "1 file deleted from the camera" else "${English.number(n)} files deleted from the camera"
    override fun keptBecause(n: Int) = if (n == 1) "1 kept: its copy on the phone is missing or incomplete." else "${English.number(n)} kept: their copies on the phone are missing or incomplete."
    override fun someNotDeleted(n: Int) = if (n == 1) "The camera did not delete 1 file." else "The camera did not delete ${English.number(n)} files."
    override val nothingDeleted = "No file had a complete copy on the phone."
    override val nothingDeletedTitle = "Nothing deleted"
    override val cannotDelete = "The camera does not allow deleting over this connection. Over the cable, in Mass Storage mode, it is possible."
    override val cardReadOnly = "The card cannot be written over this connection."
    override val cardLocked = "The card is locked. Slide the tab on its side and try again."
    override val cardUnwritable = "The card did not accept the change. Deleting has stopped."

    override val gather = "Gather camera photos"
    override val gatherNote = "Finds those already on the phone and moves them to the app folder"
    override val gatherLooking = "Searching the phone"
    override val gatherLookingNote = "Each photo says which camera took it. Only those from a Sony camera are chosen."
    override val gatherNone = "Nothing to gather"
    override fun gatherNoneNote(folder: String) = "All the camera photos on the phone are already in $folder."
    override fun gatherFound(n: Int) = if (n == 1) "1 camera file found" else "${English.number(n)} camera files found"
    override fun gatherFoundNote(folder: String) = "They move to $folder and count as downloaded. Nothing is deleted or copied."
    override fun gatherMore(n: Int) = if (n == 1) "and 1 more folder" else "and $n more folders"
    override fun gatherTwins(n: Int) = if (n == 1) "1 repeated file stays where it is." else "${English.number(n)} repeated files stay where they are."
    override fun gatherEdited(app: String) = "Edited in $app"
    override val gatherEditedNote = "These are new versions, not copies of the originals. They stay where they are."
    override val gatherMove = "Move"
    override val gatherMoving = "Moving"
    override fun gatherDone(n: Int) = if (n == 1) "1 file gathered" else "${English.number(n)} files gathered"
    override val gatherDoneNote = "They are in the app folder and will not be downloaded again."
    override val gatherFailed = "Not gathered"
    override fun gatherSomeFailed(n: Int) = "Android did not allow moving ${English.number(n)}."
    override val gatherFolder = "The app folder is outside the gallery. Choose one inside DCIM or Pictures in Settings."
    override val gatherOld = "Moving photos between folders needs Android 11 or later."

    override val searchPhotos = "Search photos"
    override val searchHint = "beach, dog, wedding, snow"
    override val searchFound = "On this card"
    override fun searchNone(word: String) = "Nothing similar to $word"
    override val searchTry = "Try with"
    override val clearSearch = "Clear search"
    override val wrongSubject = "Change subject"
    override val wrongSubjectNote = "Similar photos follow this correction."
    override fun taught(n: Int) = if (n == 1) "1 correction" else "$n corrections"
    override val forgetTaught = "Forget corrections"
}

internal object SpanishCard : CardWords {
    override val freeUp = "Liberar tarjeta"
    override fun fresh(n: Int) = if (n == 1) "1 nuevo" else "${Spanish.number(n)} nuevos"
    override fun freeSize(size: String) = "Liberar $size"
    override fun freeNote(n: Int) = if (n == 1) "1 archivo que ya está en el móvil" else "${Spanish.number(n)} archivos que ya están en el móvil"
    override fun ofCard(size: String) = "de los $size que hay en la tarjeta"
    override val sweepChosen = "Lo seleccionado"
    override val sweepAlike = "Casi iguales"
    override val sweepAlikeNote = "Se queda la más nítida de cada serie"
    override val sweepCopied = "Lo que ya está en el móvil"
    override val sweepOld = "De hace más de 30 días"
    override val sweepAll = "Todo lo de la tarjeta"
    override val onlyCopied = "Solo lo que ya está copiado"
    override fun onlyCopiedNote(missing: Int) = if (missing == 1) "1 no tiene copia en el móvil" else "${Spanish.number(missing)} no tienen copia en el móvil"
    override val checkingCopies = "Comprobando las copias del móvil"
    override fun willBeLost(n: Int) = if (n == 1) "1 archivo no tiene copia en el móvil y se perderá." else "${Spanish.number(n)} archivos no tienen copia en el móvil y se perderán."
    override fun onlySmaller(n: Int) = if (n == 1) "La copia de 1 foto está comprimida: su original solo está en la tarjeta." else "Las copias de ${Spanish.number(n)} fotos están comprimidas: sus originales solo están en la tarjeta."
    override val nothingCopied = "Ninguna de estas está todavía en el móvil."
    override val copiesStay = "Se borran solo de la cámara. Las copias del móvil se quedan."
    override val recoverNote = "No se puede deshacer. Después, la cámara puede pedir recuperar su base de datos de imágenes: hay que aceptar."
    override val holdToDelete = "Mantener para borrar"
    override val deleting = "Borrando de la tarjeta"
    override val doNotUnplug = "La cámara tiene que seguir encendida y conectada"
    override fun freed(size: String) = "$size libres"
    override fun filesDeleted(n: Int) = if (n == 1) "1 archivo borrado de la cámara" else "${Spanish.number(n)} archivos borrados de la cámara"
    override fun keptBecause(n: Int) = if (n == 1) "1 se ha quedado: su copia en el móvil falta o no está completa." else "${Spanish.number(n)} se han quedado: sus copias en el móvil faltan o no están completas."
    override fun someNotDeleted(n: Int) = if (n == 1) "La cámara no ha borrado 1 archivo." else "La cámara no ha borrado ${Spanish.number(n)} archivos."
    override val nothingDeleted = "Ningún archivo tenía una copia completa en el móvil."
    override val nothingDeletedTitle = "No se ha borrado nada"
    override val cannotDelete = "La cámara no deja borrar por esta conexión. Por cable, en modo Almac.masivo, sí se puede."
    override val cardReadOnly = "En esta conexión no se puede escribir en la tarjeta."
    override val cardLocked = "La tarjeta está bloqueada. Hay que mover la pestaña de su lateral y repetirlo."
    override val cardUnwritable = "La tarjeta no ha admitido el cambio. El borrado se ha detenido."

    override val gather = "Reunir las fotos de la cámara"
    override val gatherNote = "Busca las que ya están en el móvil y las lleva a la carpeta de la app"
    override val gatherLooking = "Buscando en el móvil"
    override val gatherLookingNote = "Cada foto dice con qué cámara se hizo. Solo se eligen las de una cámara Sony."
    override val gatherNone = "Nada que reunir"
    override fun gatherNoneNote(folder: String) = "Todas las fotos de la cámara que hay en el móvil ya están en $folder."
    override fun gatherFound(n: Int) = if (n == 1) "1 archivo de la cámara" else "${Spanish.number(n)} archivos de la cámara"
    override fun gatherFoundNote(folder: String) = "Pasan a $folder y cuentan como descargados. No se borra ni se duplica nada."
    override fun gatherMore(n: Int) = if (n == 1) "y 1 carpeta más" else "y $n carpetas más"
    override fun gatherTwins(n: Int) = if (n == 1) "1 archivo repetido se queda donde está." else "${Spanish.number(n)} archivos repetidos se quedan donde están."
    override fun gatherEdited(app: String) = "Editadas en $app"
    override val gatherEditedNote = "Son versiones nuevas, no copias de las originales. Se quedan donde están."
    override val gatherMove = "Mover"
    override val gatherMoving = "Moviendo"
    override fun gatherDone(n: Int) = if (n == 1) "1 archivo reunido" else "${Spanish.number(n)} archivos reunidos"
    override val gatherDoneNote = "Están en la carpeta de la app y no se volverán a descargar."
    override val gatherFailed = "No se han reunido"
    override fun gatherSomeFailed(n: Int) = "Android no ha dejado mover ${Spanish.number(n)}."
    override val gatherFolder = "La carpeta de la app está fuera de la galería. En Ajustes se puede elegir una dentro de DCIM o Pictures."
    override val gatherOld = "Para mover fotos entre carpetas hace falta Android 11 o posterior."

    override val searchPhotos = "Buscar fotos"
    override val searchHint = "playa, perro, boda, nieve"
    override val searchFound = "En esta tarjeta"
    override fun searchNone(word: String) = "Nada que se parezca a $word"
    override val searchTry = "Se puede probar con"
    override val clearSearch = "Borrar la búsqueda"
    override val wrongSubject = "Cambiar el tema"
    override val wrongSubjectNote = "Las fotos parecidas siguen esta corrección."
    override fun taught(n: Int) = if (n == 1) "1 corrección" else "$n correcciones"
    override val forgetTaught = "Olvidar las correcciones"
}
