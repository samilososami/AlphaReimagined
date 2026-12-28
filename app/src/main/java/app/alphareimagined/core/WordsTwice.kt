package app.alphareimagined.core

/** Textos de la edición y de la doble exposición. */
interface TwiceWords {
    val edit: String
    val editLuts: String
    val twice: String
    val twiceShort: String
    val twiceTitle: String
    val twiceNote: String
    val pickPhotos: String
    val pickSecond: String
    fun pickPhoto(n: Int): String
    val otherPhotos: String
    val photoUnreadable: String
    val photoTooBig: String
    val photoNotSaved: String
    fun blend(b: Blend): String
    fun blendNote(b: Blend): String
    val styles: String
    val mating: String
    val matings: String
    val matingNote: String
    fun matingStep(i: Int, n: Int): String
    val noMatings: String
    val mixture: String
    val variant: String
    val flip: String
    val swap: String
    val moveHint: String
    val savingPhoto: String
    val photoSaved: String
    val sharePhoto: String
    val openPhoto: String
    val printsFolder: String
    val printsDefault: String
}

internal object EnglishTwice : TwiceWords {
    override val edit = "Edit"
    override val editLuts = "Color for log video"
    override val twice = "Double exposure"
    override val twiceShort = "Two photos in one"
    override val twiceTitle = "Two photos in one"
    override val twiceNote = "Choose two photos from the gallery. With only one, the app finds a match among the ones on the phone."
    override val pickPhotos = "Choose photos"
    override val pickSecond = "Add another photo"
    override fun pickPhoto(n: Int) = "Change photo $n"
    override val otherPhotos = "Other photos"
    override val photoUnreadable = "This photo cannot be read"
    override val photoTooBig = "The photo does not fit in this phone's memory"
    override val photoNotSaved = "The photo was not saved"
    override fun blend(b: Blend) = when (b) {
        Blend.SILHOUETTE -> "Silhouette"; Blend.CLASSIC -> "Classic"; Blend.ADD -> "Additive"; Blend.LIGHTS -> "Lights"; Blend.SHADOWS -> "Shadows"; Blend.INKS -> "Two inks"; Blend.ECHO -> "Echo"; Blend.MIRROR -> "Mirror"
    }
    override fun blendNote(b: Blend) = when (b) {
        Blend.SILHOUETTE -> "The second photo fills the subject of the first"
        Blend.CLASSIC -> "Half the light from each, like two shots on one frame"
        Blend.ADD -> "The light of both adds up. Best with dark photos"
        Blend.LIGHTS -> "Only the brightest of each remains"
        Blend.SHADOWS -> "Only the darkest of each remains"
        Blend.INKS -> "Each photo printed in one ink"
        Blend.ECHO -> "The subject repeats and fades away"
        Blend.MIRROR -> "The photo and its reflection"
    }
    override val styles = "Styles"
    override val mating = "Find a match"
    override val matings = "Suggested"
    override val matingNote = "Looking for photos that suit it"
    override fun matingStep(i: Int, n: Int) = "Looking at photo ${i + 1} of $n"
    override val noMatings = "There are no camera photos on the phone to try. Another one can be added by hand."
    override val mixture = "Mix"
    override val variant = "Version"
    override val flip = "Flip"
    override val swap = "Swap photos"
    override val moveHint = "Drag or pinch to place the second photo"
    override val savingPhoto = "Saving"
    override val photoSaved = "Photo saved"
    override val sharePhoto = "Share"
    override val openPhoto = "Open"
    override val printsFolder = "Folder for double exposures"
    override val printsDefault = "Its own album in the gallery"
}

internal object SpanishTwice : TwiceWords {
    override val edit = "Editar"
    override val editLuts = "Color para vídeo en log"
    override val twice = "Doble exposición"
    override val twiceShort = "Dos fotos en una"
    override val twiceTitle = "Dos fotos en una"
    override val twiceNote = "Se eligen dos fotos de la galería. Con una sola, la app busca pareja entre las del móvil."
    override val pickPhotos = "Elegir fotos"
    override val pickSecond = "Añadir otra foto"
    override fun pickPhoto(n: Int) = "Cambiar la foto $n"
    override val otherPhotos = "Otras fotos"
    override val photoUnreadable = "Esta foto no se puede leer"
    override val photoTooBig = "La foto no cabe en la memoria de este móvil"
    override val photoNotSaved = "La foto no se ha guardado"
    override fun blend(b: Blend) = when (b) {
        Blend.SILHOUETTE -> "Silueta"; Blend.CLASSIC -> "Clásica"; Blend.ADD -> "Suma"; Blend.LIGHTS -> "Luces"; Blend.SHADOWS -> "Sombras"; Blend.INKS -> "Dos tintas"; Blend.ECHO -> "Eco"; Blend.MIRROR -> "Reflejo"
    }
    override fun blendNote(b: Blend) = when (b) {
        Blend.SILHOUETTE -> "La segunda foto llena al sujeto de la primera"
        Blend.CLASSIC -> "La mitad de luz de cada una, como dos tomas en un fotograma"
        Blend.ADD -> "La luz de las dos se suma. Mejor con fotos oscuras"
        Blend.LIGHTS -> "Solo queda lo más claro de cada una"
        Blend.SHADOWS -> "Solo queda lo más oscuro de cada una"
        Blend.INKS -> "Cada foto, impresa en una tinta"
        Blend.ECHO -> "El sujeto se repite y se desvanece"
        Blend.MIRROR -> "La foto y su reflejo"
    }
    override val styles = "Estilos"
    override val mating = "Buscar pareja"
    override val matings = "Sugeridas"
    override val matingNote = "Buscando fotos que le vayan bien"
    override fun matingStep(i: Int, n: Int) = "Mirando la foto ${i + 1} de $n"
    override val noMatings = "En el móvil no hay fotos de la cámara con las que probar. Se puede añadir otra a mano."
    override val mixture = "Mezcla"
    override val variant = "Versión"
    override val flip = "Voltear"
    override val swap = "Intercambiar las fotos"
    override val moveHint = "Con los dedos se coloca la segunda foto"
    override val savingPhoto = "Guardando"
    override val photoSaved = "Foto guardada"
    override val sharePhoto = "Compartir"
    override val openPhoto = "Abrir"
    override val printsFolder = "Carpeta de las dobles exposiciones"
    override val printsDefault = "Un álbum propio en la galería"
}
