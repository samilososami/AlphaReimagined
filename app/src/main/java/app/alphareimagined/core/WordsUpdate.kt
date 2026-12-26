package app.alphareimagined.core

/** Textos de actualizar la app. */
interface UpdateWords {
    fun version(name: String): String
    fun versionOut(name: String): String
    val updates: String
    val updateCheck: String
    val updateChecking: String
    val updateLatest: String
    fun updateGet(size: String): String
    fun updateLoading(done: String, total: String): String
    val updateStop: String
    val updateReady: String
    val updateBusy: String
    val updateInstalling: String
    val updateOffline: String
    val updateAway: String
    val updateDamaged: String
    val updateBlocked: String
    val updateFailed: String
    fun updated(name: String): String
    val updatedNote: String
}

internal object EnglishUpdate : UpdateWords {
    override fun version(name: String) = "Version $name"
    override fun versionOut(name: String) = "Version $name available"
    override val updates = "Updates"
    override val updateCheck = "Check for updates"
    override val updateChecking = "Checking"
    override val updateLatest = "This is the latest version"
    override fun updateGet(size: String) = "Download and install, $size"
    override fun updateLoading(done: String, total: String) = "Downloading, $done of $total"
    override val updateStop = "Stop the download"
    override val updateReady = "Downloaded. Tap to install"
    override val updateBusy = "Downloaded. Something is still running: install it when it ends"
    override val updateInstalling = "Installing. The app will close"
    override val updateOffline = "No internet connection"
    override val updateAway = "GitHub is not responding. Try again later"
    override val updateDamaged = "The download arrived incomplete. Try again"
    override val updateBlocked = "The phone has blocked the installation"
    override val updateFailed = "Not installed. Try again"
    override fun updated(name: String) = "Updated to $name"
    override val updatedNote = "Tap to open Alpha Reimagined"
}

internal object SpanishUpdate : UpdateWords {
    override fun version(name: String) = "Versión $name"
    override fun versionOut(name: String) = "Versión $name disponible"
    override val updates = "Actualizaciones"
    override val updateCheck = "Buscar actualizaciones"
    override val updateChecking = "Buscando"
    override val updateLatest = "Es la última versión"
    override fun updateGet(size: String) = "Descargar e instalar, $size"
    override fun updateLoading(done: String, total: String) = "Descargando, $done de $total"
    override val updateStop = "Parar la descarga"
    override val updateReady = "Descargada. Toca para instalar"
    override val updateBusy = "Descargada. Hay algo en marcha: se puede instalar cuando acabe"
    override val updateInstalling = "Instalando. La app se cerrará"
    override val updateOffline = "Sin conexión a internet"
    override val updateAway = "GitHub no responde. Prueba más tarde"
    override val updateDamaged = "La descarga ha llegado incompleta. Prueba otra vez"
    override val updateBlocked = "El móvil ha bloqueado la instalación"
    override val updateFailed = "No se ha instalado. Prueba otra vez"
    override fun updated(name: String) = "Actualizada a la $name"
    override val updatedNote = "Toca para abrir Alpha Reimagined"
}
