package app.alphareimagined.core

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import java.util.Locale

/** Idiomas de la app. No sigue al del móvil: sale en inglés y se cambia en Ajustes. */
enum class Tongue(val title: String, val words: Words) { ENGLISH("English", English), SPANISH("Español", Spanish) }

private var tongue by mutableStateOf(Tongue.ENGLISH)

/** Textos en el idioma elegido. Leído desde una pantalla, la redibuja al cambiarlo. */
val say: Words get() = tongue.words

fun speak(t: Tongue) { if (tongue != t) tongue = t }

/**
 * Todo lo que la app le dice al usuario. Tono neutro: describe el estado o la acción, nunca en primera persona.
 * Los nombres de los menús son los de la guía oficial de la ZV-E10 en cada idioma.
 */
interface Words : StudioWords, CardWords, TidyWords {
    val locale: Locale

    // General
    val back: String
    val settings: String
    val cancel: String
    val farewell: String
    val savedCameras: String
    val manualShort: String
    val nfcShort: String
    val qrShort: String
    val howNfc: String
    val howQr: String
    val auto: String
    val exposure: String
    val aimNearHint: String
    val aimNear: String
    fun madeAnd(who: String): String
    val madeBy: String
    val love: String
    val madeWith: String
    fun allCopiedAt(q: Int): String
    val original: String
    val compressionCrop: String
    fun lastPhotoAt(from: String, to: String): String
    fun lastPhoto(size: String): String
    fun compressionOn(q: Int): String
    val compressionOff: String
    val compression: String
    val remove: String
    val removeCameraNote: String
    fun removeCamera(model: String): String
    val forgetYes: String
    val forgetSure: String
    val delete: String
    fun deleteAlbumSure(name: String): String
    val close: String
    val retry: String
    val reconnect: String
    val shareLog: String
    val logSubject: String
    val logEmpty: String
    val genericCamera: String
    fun files(n: Int): String
    fun of(n: Int, total: Int): String
    fun number(n: Int): String = String.format(locale, "%,d", n)

    // Portada
    val homeTitle: String
    fun homeLive(model: String): String
    val openCard: String
    val cable: String
    val cableNote: String
    val wifiNote: String
    fun inGallery(n: Int): String
    fun onPhone(files: String): String

    // Cable
    val cardFailed: String
    val cardOpening: String
    val cardOpeningNote: String
    val permissionTitle: String
    val permissionNote: String
    val permissionAsk: String
    val uselessTitle: String
    val uselessNote: String
    val usbTitle: String
    val usbNote: String
    val usbHelp: String
    val usbHelpCable: String
    val usbHelpModes: String
    val usbHelpOtg: String
    val usbHelpLun: String
    val grantTitle: String
    val grantNote: String
    val grantAsk: String
    val grantWrong: String
    val mounting: String
    val mountingNote: String

    // Menús de la cámara
    val menuUsb: List<String>
    val menuLun: List<String>
    val menuRemoteOff: List<String>
    val menuPhoneOff: List<String>
    val menuPhoneOn: List<String>
    val menuConnection: List<String>
    val lcdConnect: String

    // Wi-Fi
    val connected: String
    fun linkState(link: Link?): String
    val linkNone: String
    val linkNoneNote: String
    val disconnect: String
    val disconnectBusy: String
    val hereTitle: String
    val searching: String
    fun joining(ssid: String): String
    val acceptPrompt: String
    val wayQr: String
    val waySettings: String
    val wifiFailed: String
    val qrTitle: String
    val qrNote: String
    val qrThen: String
    val nfcTitle: String
    val nfcNote: String
    val nfcNone: String
    val manualTitle: String
    val manualNote: String
    val scan: String
    val nfcWaiting: String
    val nfcEnable: String
    val nfcMissing: String
    val openWifi: String
    val typeIt: String
    val network: String
    val password: String
    val connect: String
    val aim: String
    val aimJoining: String
    val aimWrong: String
    val aimHint: String
    val cameraPermission: String
    val nfcWrong: String
    val wifiNames: List<String>

    // Galería
    val card: String
    val sortFilter: String
    val folders: String
    val notDownloaded: String
    val clearSelection: String
    fun picked(n: Int): String
    fun pending(n: Int): String
    val downloadAll: String
    val download: String
    val disconnected: String
    fun reading(done: Int, total: Int): String
    fun indexing(files: String, percent: Int): String
    fun over(files: String, usb: Boolean): String
    fun range(a: String, b: String): String
    val connectionLost: String
    val pickedOnly: String
    val showAll: String
    val readingCard: String
    val emptyUsb: String
    val emptyWifi: String
    val emptyTitle: String
    val noMatch: String
    val clearFilters: String
    val reconnecting: String
    val deselect: String
    fun select(n: Int): String
    val alreadySaved: String
    fun allSaved(files: String): String
    fun someNew(n: Int, total: Int): String

    // Visor
    val selected: String
    val selectOne: String
    val viewInGallery: String
    val reducedNote: String
    val videoNote: String
    val noPreview: String
    val previewFailed: String

    // Filtros
    val groupTitle: String
    val sortBy: String
    val newest: String
    val oldest: String
    val descending: String
    val ascending: String
    val orientation: String
    val lens: String
    val place: String
    fun indexingNote(done: Int, total: Int): String
    val noPeekNote: String
    val somePeekNote: String
    val noPlaceNote: String
    fun title(s: Sort): String
    fun title(g: Group): String
    fun title(s: Subject): String
    val noSubject: String
    val notSeen: String
    val subject: String
    val groupHint: String
    fun looking(files: String, percent: Int): String
    fun comparing(series: Int, percent: Int): String
    val noSeries: String
    val noSeriesNote: String
    val stillLooking: String
    fun sharpest(n: Int): String
    val sharpestTag: String
    val findSimilar: String
    fun similarTo(name: String): String
    val recognition: String
    val recognize: String
    val recognizeNote: String
    val recognizeUnable: String
    val recognized: String
    val forgetRecognized: String
    val forgetRecognizedNote: String
    fun photos(n: Int): String
    fun title(b: IsoBand): String
    fun title(s: Shape): String
    fun title(k: Kind): String
    val lensUnknown: String
    val placeUnknown: String
    val today: String
    val yesterday: String
    val dayThisYear: String
    val dayOtherYear: String

    // Calendario
    val calendar: String
    val viewDays: String
    val viewMonths: String
    val viewYears: String
    val viewActivity: String
    val stateAll: String
    val stateSome: String
    val stateNone: String
    val syncNow: String
    val syncAll: String
    fun days(n: Int): String
    fun daysPicked(n: Int): String
    fun pendingSize(n: Int, size: String): String
    val nothingPending: String
    fun savedOf(saved: Int, total: Int): String
    fun inAlbum(name: String): String
    val hintDays: String
    val hintMonths: String
    val hintYears: String
    val viewPhotos: String
    val less: String
    val more: String
    val statPeak: String
    fun streak(n: Int): String
    val timeOfDay: String
    val peakHour: String
    val morning: String
    val afternoon: String
    val evening: String
    val night: String
    val statMonth: String
    val weekdays: List<String>

    // Álbumes
    val albums: String
    val addToAlbum: String
    val newAlbum: String
    val albumName: String
    val create: String
    val save: String
    val noAlbum: String
    val removeFromAlbum: String
    val renameAlbum: String
    val albumTaken: String
    val deleteAlbum: String
    val deleteAlbumNote: String
    val albumDaysNote: String
    val albumShotsNote: String
    val albumsEmpty: String
    fun albumWithDays(files: String, days: Int): String
    val mainFolder: String

    // Descargas
    val interrupted: String
    val stopping: String
    val nothingNew: String
    val stopped: String
    fun skipped(n: Int): String
    fun failed(n: Int, why: String): String
    val allCopied: String
    val stopNow: String
    val stop: String
    val background: String
    val done: String
    val almostDone: String
    fun left(seconds: Long): String
    val channelRunning: String
    val channelDone: String
    val preparing: String
    fun notCopied(n: Int): String
    val copied: String

    // Ajustes
    val saving: String
    val folder: String
    val dayFolders: String
    val dayFoldersNote: String
    val pairs: String
    val pairBoth: String
    val pairJpg: String
    val pairRaw: String
    val sync: String
    val skipCopies: String
    val skipCopiesNote: String
    val matchGallery: String
    val matchGalleryNote: String
    val forget: String
    val forgetSureNote: String
    fun forgetNote(files: String): String
    val connection: String
    val autoConnect: String
    val autoConnectNote: String
    val releaseWifi: String
    val releaseWifiNote: String
    val usbAccess: String
    val usbAccessNote: String
    val usbAuto: String
    val usbDirect: String
    val usbSystem: String
    fun forgetCamera(model: String): String
    val application: String
    val language: String
    val theme: String
    val themeSystem: String
    val themeLight: String
    val themeDark: String
    val keepScreen: String
    val haptics: String
    val sounds: String
    val soundsNote: String
    fun openSite(name: String): String
    val shareLogNote: String
    val clearPreviews: String
    val noPreviews: String
    fun previews(size: String): String
    fun about(version: String): String
    val whereToSave: String
    val folderDefault: String
    val folderPictures: String
    val folderOther: String
    val folderOtherNote: String
    val storage: String

    // Fallos
    val couldNotConnect: String
    val cableLost: String
    val badReply: String
    val cardUnreadable: String
    val cardDamaged: String
    val fileDamaged: String
    val cardUnknownFormat: String
    val cardEmpty: String
    val noCard: String
    val notMounted: String
    val cardGone: String
    val noUsbShare: String
    val androidRefused: String
    val usbBusy: String
    val notOnCameraWifi: String
    val noAnswer: String
    fun joinFailed(ssid: String): String
    val refused: String
    val sessionRefused: String
    val noStoreWifi: String
    val noStoreUsb: String
    val cardChanged: String
    val connectionClosed: String
    val noSharing: String
    fun status(code: Int): String
    fun code(c: Int): String
    val dlnaPicked: String
    val cameraKeepsRest: String
    val phoneFull: String
    val notOnCard: String
    val lostCamera: String
    val unknownError: String
    fun incomplete(name: String): String
    val incompleteFile: String
    fun brokenCopies(n: Int): String
    fun galleryRefused(name: String): String
    fun cannotWrite(name: String): String
    val cannotWriteFolder: String
}

private fun time(s: Long, tail: String, before: String = "") = before + when {
    s < 60 -> "$s s"
    s < 3600 -> "${(s + 30) / 60} min"
    else -> "${s / 3600} h ${s % 3600 / 60} min"
} + tail

object English : Words, StudioWords by EnglishStudio, CardWords by EnglishCard, TidyWords by EnglishTidy {
    override val locale: Locale = Locale.forLanguageTag("en-GB")

    override val back = "Back"
    override val settings = "Settings"
    override val cancel = "Cancel"
    override val farewell = "Camera disconnected"
    override val savedCameras = "Saved cameras"
    override val manualShort = "Choose the camera's network in the phone's Wi-Fi settings. The app connects automatically."
    override val nfcShort = "Touch the camera's N mark with the back of the phone."
    override val qrShort = "The camera shows it in its network menu."
    override val howNfc = "How it works"
    override val howQr = "How to show the code"
    override val auto = "Auto"
    override val exposure = "Exposure"
    override val aimNearHint = "Move closer until it fills the frame."
    override val aimNear = "QR code detected"
    override fun madeAnd(who: String) = "and $who"
    override val madeBy = "by"
    override val love = "love"
    override val madeWith = "Made with"
    override fun allCopiedAt(q: Int) = "All files copied and verified. JPG photos saved at quality $q."
    override val original = "Original"
    override val compressionCrop = "Detail of the last photo at this level"
    override fun lastPhotoAt(from: String, to: String) = "Last photo: $from, about $to at this level"
    override fun lastPhoto(size: String) = "Last photo: $size"
    override fun compressionOn(q: Int) = "Quality $q. RAW and video always stay original."
    override val compressionOff = "Original quality. Files are saved exactly as the camera recorded them."
    override val compression = "JPG compression"
    override val remove = "Remove"
    override val removeCameraNote = "The app deletes its network name and password. To connect again by Wi-Fi, scan the camera's QR code."
    override fun removeCamera(model: String) = "Remove $model?"
    override val forgetYes = "Clear"
    override val forgetSure = "Clear download history?"
    override val delete = "Delete"
    override fun deleteAlbumSure(name: String) = "Delete $name?"
    override val close = "Close"
    override val retry = "Try again"
    override val reconnect = "Reconnect"
    override val shareLog = "Share log"
    override val logSubject = "Alpha Reimagined connection log"
    override val logEmpty = "No connections recorded."
    override val genericCamera = "Sony camera"
    override fun files(n: Int) = if (n == 1) "1 file" else "${number(n)} files"
    override fun of(n: Int, total: Int) = "${number(n)} of ${number(total)}"

    override val homeTitle = "Connect your Alpha"
    override fun homeLive(model: String) = "$model connected"
    override val openCard = "Open card"
    override val cable = "Cable"
    override val cableNote = "Fastest transfer"
    override val wifiNote = "QR, NFC or manual"
    override fun inGallery(n: Int) = "${files(n)} in gallery"
    override fun onPhone(files: String) = "$files on the phone"

    override val cardFailed = "Card could not be opened"
    override val cardOpening = "Opening card"
    override val cardOpeningNote = "Reading the camera's memory card."
    override val permissionTitle = "USB permission required"
    override val permissionNote = "Android requires authorization before an app can access the camera."
    override val permissionAsk = "Grant permission"
    override val uselessTitle = "Card not shared"
    override val uselessNote = "The camera is in webcam or remote mode. Change these two settings, then reconnect the cable."
    override val usbTitle = "Connect the cable"
    override val usbNote = "Turn on the camera and connect it to the phone. The card opens automatically. If it does not, select Mass Storage on the camera."
    override val usbHelp = "Camera not detected"
    override val usbHelpCable = "Use a data cable; charging cables are not compatible. Cameras with a micro USB port require an OTG adapter."
    override val usbHelpModes = "The camera does not share the card while these functions are on. Turn both off:"
    override val usbHelpOtg = "Some phones disable power to the USB port. Search for “OTG” in the phone settings and turn it on."
    override val usbHelpLun = "If the card still cannot be opened, change this setting and reconnect the cable:"
    override val grantTitle = "Card access required"
    override val grantNote = "The camera did not allow direct access, so Android will read the card. On the next screen, select the camera's drive and confirm the folder. This is required once per card."
    override val grantAsk = "Select card"
    override val grantWrong = "No photos were found in that folder. Select the main folder of the camera's card, without opening any subfolder."
    override val mounting = "Preparing the card"
    override val mountingNote = "Waiting for Android to recognize the card. This may take a few seconds."

    override val menuUsb = listOf("MENU", "Setup", "USB Connection", "Mass Storage")
    override val menuLun = listOf("MENU", "Setup", "USB LUN Setting", "Single")
    override val menuRemoteOff = listOf("MENU", "Network", "PC Remote Function", "PC Remote", "Off")
    override val menuPhoneOff = listOf("MENU", "Network", "Smartphone Connect", "Smartphone Connection", "Off")
    override val menuPhoneOn = listOf("MENU", "Network", "Smartphone Connect", "Smartphone Connection", "On")
    override val menuConnection = listOf("MENU", "Network", "Smartphone Connect", "Connection")
    override val lcdConnect = "Smartphone\nConnect"

    override val connected = "Connected"
    override fun linkState(link: Link?) = when (link) { Link.USB -> "Connected by cable"; Link.WIFI -> "Connected by Wi-Fi"; null -> "Camera not connected" }
    override val linkNone = "No camera connected"
    override val linkNoneNote = "Connect by cable or Wi-Fi to view and download photos."
    override val disconnect = "Disconnect"
    override val disconnectBusy = "The download in progress will stop. Files already saved are kept."
    override val hereTitle = "Use the current camera network"
    override val searching = "Searching for the camera"
    override fun joining(ssid: String) = "Joining $ssid"
    override val acceptPrompt = "Accept the connection if Android asks."
    override val wayQr = "QR code"
    override val waySettings = "Manual"
    override val wifiFailed = "Connection failed"
    override val qrTitle = "Scan the camera's QR code"
    override val qrNote = "Turn on the smartphone connection:"
    override val qrThen = "Then display the code:"
    override val nfcTitle = "Hold the phone against the N mark"
    override val nfcNote = "Place the back of the phone against the N mark on the camera's grip or side while a photo is displayed on the camera."
    override val nfcNone = "Cameras without an N mark, such as the ZV-E10, connect with the QR code."
    override val manualTitle = "Join the network manually"
    override val manualNote = "With the QR code displayed, press the camera's Delete button to show the network name, which starts with DIRECT, and the password. The app connects when it returns to the foreground."
    override val scan = "Scan code"
    override val nfcWaiting = "Waiting for contact"
    override val nfcEnable = "Turn on NFC"
    override val nfcMissing = "This phone does not support NFC."
    override val openWifi = "Open Wi-Fi settings"
    override val typeIt = "Enter network and password"
    override val network = "Network"
    override val password = "Password"
    override val connect = "Connect"
    override val aim = "Point at the camera's screen"
    override val aimJoining = "Joining the camera's network"
    override val aimWrong = "This code does not belong to a Sony camera."
    override val aimHint = "Shown in Network, Smartphone Connect, Connection."
    override val cameraPermission = "Allow camera access"
    override val nfcWrong = "This tag does not belong to a Sony camera"
    override val wifiNames = listOf("Home", "DIRECT-AR16", "Studio 5G", "Guest")

    override val card = "Card"
    override val sortFilter = "Sort and filter"
    override val folders = "Folders"
    override val notDownloaded = "Not downloaded"
    override val clearSelection = "Clear selection"
    override fun picked(n: Int) = "${number(n)} selected"
    override fun pending(n: Int) = "${number(n)} not downloaded"
    override val downloadAll = "Download all"
    override val download = "Download"
    override val disconnected = "Disconnected"
    override fun reading(done: Int, total: Int) = "Reading ${of(done, total)}"
    override fun indexing(files: String, percent: Int) = "$files, reading details $percent %"
    override fun over(files: String, usb: Boolean) = "$files over ${if (usb) "cable" else "Wi-Fi"}"
    override fun range(a: String, b: String) = "$a to $b"
    override val connectionLost = "Connection lost"
    override val pickedOnly = "Showing only the files selected on the camera"
    override val showAll = "Show all"
    override val readingCard = "Reading card"
    override val emptyUsb = "The card is available, but it contains no photos or videos."
    override val emptyWifi = "The camera is connected, but it reported no files."
    override val emptyTitle = "No files found"
    override val noMatch = "No files match these filters"
    override val clearFilters = "Clear filters"
    override val reconnecting = "Reconnecting"
    override val deselect = "Deselect"
    override fun select(n: Int) = "Select ${number(n)}"
    override val alreadySaved = ", downloaded"
    override fun allSaved(files: String) = "$files, all downloaded"
    override fun someNew(n: Int, total: Int) = "${number(n)} new of ${number(total)}"

    override val selected = "Selected"
    override val selectOne = "Select"
    override val viewInGallery = "View in gallery"
    override val reducedNote = "This camera sends JPG only over Wi-Fi. Use the cable to download the original RAW."
    override val videoNote = "Download to play"
    override val noPreview = "Preview not available"
    override val previewFailed = "Preview could not be loaded"

    override val groupTitle = "Group into folders"
    override val sortBy = "Sort by"
    override val newest = "Newest first"
    override val oldest = "Oldest first"
    override val descending = "Descending"
    override val ascending = "Ascending"
    override val orientation = "Orientation"
    override val lens = "Lens"
    override val place = "Location"
    override fun indexingNote(done: Int, total: Int) = "Reading photo details: ${of(done, total)}. More filters appear as they are found."
    override val noPeekNote = "Over Wi-Fi, this camera does not provide lens or ISO data without downloading the photo. Connect once by cable to add these filters."
    override val somePeekNote = "Lens, ISO and location are available for photos already read by cable or opened in full screen."
    override val noPlaceNote = "No photos include location data. The camera records it only while linked to a phone over Bluetooth."
    override fun title(s: Sort) = when (s) { Sort.DATE -> "Date"; Sort.NAME -> "Name"; Sort.SIZE -> "Size"; Sort.LENS -> "Lens"; Sort.FOCAL -> "Focal length"; Sort.ISO -> "ISO" }
    override fun title(g: Group) = when (g) { Group.NONE -> "No folders"; Group.ALBUM -> "By album"; Group.SUBJECT -> "By subject"; Group.ALIKE -> "Near-identical"; Group.DAY -> "By day"; Group.MONTH -> "By month"; Group.LENS -> "By lens"; Group.PLACE -> "By location"; Group.KIND -> "By file type" }
    override fun title(s: Subject) = when (s) {
        Subject.PORTRAIT -> "Portraits"; Subject.PEOPLE -> "People"; Subject.ACTION -> "Sports and action"; Subject.LANDSCAPE -> "Landscapes"; Subject.WATER -> "Sea and water"
        Subject.CITY -> "City"; Subject.INDOOR -> "Interiors"; Subject.NIGHT -> "Night"; Subject.SUNSET -> "Sunset"; Subject.ANIMAL -> "Animals"; Subject.FOOD -> "Food"
        Subject.PLANT -> "Flowers and detail"; Subject.VEHICLE -> "Vehicles"; Subject.OBJECT -> "Objects"
    }
    override val noSubject = "No clear subject"
    override val notSeen = "Not recognized yet"
    override val subject = "Subject"
    override val groupHint = "Recognized on this phone"
    override fun looking(files: String, percent: Int) = "$files, recognizing $percent %"
    override fun comparing(series: Int, percent: Int) = "${number(series)} series, comparing sharpness $percent %"
    override val noSeries = "No near-identical photos"
    override val noSeriesNote = "Shots of the same scene taken one after another appear here, with the sharpest marked."
    override val stillLooking = "Still looking through the photos."
    override fun sharpest(n: Int) = if (n == 1) "Sharpest photo" else "${number(n)} sharpest"
    override val sharpestTag = "Sharpest"
    override val findSimilar = "Find similar photos"
    override fun similarTo(name: String) = "Similar to $name"
    override val recognition = "Photo recognition"
    override val recognize = "Recognize photos"
    override val recognizeNote = "Sorts them by subject, groups near-identical shots and finds similar ones. Photos never leave this phone."
    override val recognizeUnable = "This phone does not have enough memory for it."
    override val recognized = "Recognized photos"
    override val forgetRecognized = "Clear recognized photos?"
    override val forgetRecognizedNote = "The app recognizes them again the next time the camera is connected."
    override fun photos(n: Int) = if (n == 1) "1 photo" else "${number(n)} photos"
    override fun title(b: IsoBand) = when (b) { IsoBand.LOW -> "Up to 400"; IsoBand.MID -> "500 to 1600"; IsoBand.HIGH -> "2000 to 6400"; IsoBand.EXTREME -> "Above 6400" }
    override fun title(s: Shape) = when (s) { Shape.WIDE -> "Landscape"; Shape.TALL -> "Portrait" }
    override fun title(k: Kind) = when (k) { Kind.JPEG -> "JPG"; Kind.RAW -> "RAW"; Kind.VIDEO -> "Video"; Kind.OTHER -> "Other" }
    override val lensUnknown = "Lens not read"
    override val placeUnknown = "No location"
    override val today = "Today"
    override val yesterday = "Yesterday"
    override val dayThisYear = "EEEE d MMMM"
    override val dayOtherYear = "d MMMM yyyy"

    override val calendar = "Calendar"
    override val viewDays = "Days"
    override val viewMonths = "Months"
    override val viewYears = "Years"
    override val viewActivity = "Activity"
    override val stateAll = "Synced"
    override val stateSome = "Partial"
    override val stateNone = "Pending"
    override val syncNow = "Sync"
    override val syncAll = "Sync all"
    override fun days(n: Int) = if (n == 1) "1 day" else "${number(n)} days"
    override fun daysPicked(n: Int) = "${days(n)} selected"
    override fun pendingSize(n: Int, size: String) = "${number(n)} pending" + if (size.isEmpty()) "" else ", $size"
    override val nothingPending = "Everything is on the phone"
    override fun savedOf(saved: Int, total: Int) = "${of(saved, total)} synced"
    override fun inAlbum(name: String) = "Album: $name"
    override val hintDays = "Tap a day to view its photos. Hold to select, then drag or tap more days."
    override val hintMonths = "Tap a month to view its days. Hold to select, then drag or tap more months."
    override val hintYears = "Tap a year to view its months. Hold to select it."
    override val viewPhotos = "View photos"
    override val less = "Less"
    override val more = "More"
    override val statPeak = "Most active day"
    override fun streak(n: Int) = "$n days in a row"
    override val timeOfDay = "Time of day"
    override val peakHour = "peak hour"
    override val morning = "Morning"
    override val afternoon = "Afternoon"
    override val evening = "Evening"
    override val night = "Night"
    override val statMonth = "Most active month"
    override val weekdays = listOf("M", "T", "W", "T", "F", "S", "S")

    override val albums = "Albums"
    override val addToAlbum = "Add to album"
    override val newAlbum = "New album"
    override val albumName = "Name"
    override val create = "Create"
    override val save = "Save"
    override val noAlbum = "No album"
    override val removeFromAlbum = "Remove from album"
    override val renameAlbum = "Edit album"
    override val albumTaken = "Another album already uses this name."
    override val deleteAlbum = "Delete album"
    override val deleteAlbumNote = "Photos are kept and return to the main folder."
    override val albumDaysNote = "Includes every photo from the selected days, also those taken later. Each album is a folder inside Alpha Reimagined on the phone."
    override val albumShotsNote = "Each album is a folder inside Alpha Reimagined on the phone. Photos already downloaded are moved to it."
    override val albumsEmpty = "Albums are created from the calendar or by selecting photos on the card."
    override fun albumWithDays(files: String, days: Int) = "$files, ${days(days)}"
    override val mainFolder = "Main folder"

    override val interrupted = "Connection interrupted. Reconnecting to the camera"
    override val stopping = "Stopping after the current file"
    override val nothingNew = "All files were already downloaded"
    override val stopped = "The download was stopped before finishing."
    override fun skipped(n: Int) = "${files(n)} already downloaded and skipped."
    override fun failed(n: Int, why: String) = "${files(n)} could not be copied: $why"
    override val allCopied = "All files copied and verified in original quality."
    override val stopNow = "Stop now"
    override val stop = "Stop"
    override val background = "Run in background"
    override val done = "Back"
    override val almostDone = "almost done"
    override fun left(seconds: Long) = time(seconds, " left")
    override val channelRunning = "Download in progress"
    override val channelDone = "Download finished"
    override val preparing = "Preparing"
    override fun notCopied(n: Int) = "${files(n)} could not be copied"
    override val copied = "All files copied"

    override val saving = "Saving"
    override val folder = "Folder"
    override val dayFolders = "One subfolder per day"
    override val dayFoldersNote = "Each day appears as a separate album"
    override val pairs = "When a photo has both RAW and JPG"
    override val pairBoth = "Both"
    override val pairJpg = "JPG only"
    override val pairRaw = "RAW only"
    override val sync = "Synchronization"
    override val skipCopies = "Skip downloaded files"
    override val skipCopiesNote = "Keeps a record of every saved photo, over cable or Wi-Fi. Photos deleted from the gallery count as new again."
    override val matchGallery = "Match existing photos"
    override val matchGalleryNote = "Compares the card with the whole gallery by name and size. Requires permission to read photos."
    override val forget = "Clear download history"
    override val forgetSureNote = "Photos are kept. Only the history is cleared."
    override fun forgetNote(files: String) = "$files in history"
    override val connection = "Connection"
    override val autoConnect = "Connect to the last camera"
    override val autoConnectNote = "Opening Wi-Fi connects to the most recent camera"
    override val releaseWifi = "Release Wi-Fi when finished"
    override val releaseWifiNote = "Disconnects after a download to save the camera's battery"
    override val usbAccess = "Card access over cable"
    override val usbAccessNote = "Automatic reads the card directly and uses Android if the camera does not allow it"
    override val usbAuto = "Automatic"
    override val usbDirect = "Direct"
    override val usbSystem = "Android"
    override fun forgetCamera(model: String) = "Forget $model"
    override val application = "Application"
    override val language = "Language"
    override val theme = "Theme"
    override val themeSystem = "System"
    override val themeLight = "Light"
    override val themeDark = "Dark"
    override val keepScreen = "Keep screen on while downloading"
    override val haptics = "Haptic feedback"
    override val sounds = "Sounds"
    override val soundsNote = "A soft click as you turn the quality ring. Follows the media volume."
    override fun openSite(name: String) = "Open the website of $name"
    override val shareLogNote = "Technical record of the latest connections. Contains no passwords or photos."
    override val clearPreviews = "Clear previews"
    override val noPreviews = "No storage in use"
    override fun previews(size: String) = "$size in use"
    override fun about(version: String) = "Alpha Reimagined $version. Independent project, not affiliated with Sony."
    override val whereToSave = "Save location"
    override val folderDefault = "Recommended. Appears as its own album in the gallery"
    override val folderPictures = "Same album, stored in the Pictures folder"
    override val folderOther = "Another folder"
    override val folderOtherNote = "Any folder on the phone or SD card"
    override val storage = "Storage"

    override val couldNotConnect = "The connection could not be established."
    override val cableLost = "The camera stopped responding over the cable."
    override val badReply = "The camera sent an unexpected response."
    override val cardUnreadable = "The camera reported an error while reading the card."
    override val cardDamaged = "The card's file system appears to be damaged."
    override val fileDamaged = "The file is incomplete on the card."
    override val cardUnknownFormat = "The card's format is not supported. Format it in the camera."
    override val cardEmpty = "The card contains no photos or videos."
    override val noCard = "No memory card was detected in the camera."
    override val notMounted = "Neither the app nor Android could read the card. Disconnect the cable, restart the camera and try again."
    override val cardGone = "The card is no longer available."
    override val noUsbShare = "The camera is not sharing the card over the cable."
    override val androidRefused = "Android did not allow access to the camera."
    override val usbBusy = "Another app is using the camera."
    override val notOnCameraWifi = "The phone is not connected to the camera's Wi-Fi network."
    override val noAnswer = "The camera did not respond. Keep the QR code screen open on the camera."
    override fun joinFailed(ssid: String) = "The phone could not join $ssid. Keep the QR code screen open on the camera, or join the network from the Wi-Fi settings."
    override val refused = "This camera accepts Wi-Fi connections from Sony's app only. Use the cable."
    override val sessionRefused = "The camera did not open the session."
    override val noStoreWifi = "The camera responded but did not share the card. Turn off PC Remote and open Smartphone Connect, Connection."
    override val noStoreUsb = "The camera is in PC Remote mode, which does not share the card. Turn it off in Network, PC Remote Function."
    override val cardChanged = "The card has changed. Reconnect the camera."
    override val connectionClosed = "Connection closed."
    override val noSharing = "The camera is not sharing its photos."
    override fun status(code: Int) = "The camera returned HTTP error $code."
    override fun code(c: Int) = "The camera returned error ${hex(c)}."
    override val dlnaPicked = "Showing only the files selected on the camera. To view the whole card, choose “Select on Smartphone” on the camera."
    override val cameraKeepsRest = "The camera did not share the remaining files. Close Smartphone Connect, Connection on the camera and open it again."
    override val phoneFull = "The phone has no free storage."
    override val notOnCard = "No longer on the card"
    override val lostCamera = "The connection to the camera was lost."
    override val unknownError = "Unknown error"
    override fun incomplete(name: String) = "$name was received incomplete"
    override val incompleteFile = "The camera sent the file incomplete"
    override fun brokenCopies(n: Int) = if (n == 1) "1 saved photo is incomplete. It is marked as not downloaded; downloading it again replaces the copy." else "$n saved photos are incomplete. They are marked as not downloaded; downloading them again replaces the copies."
    override fun galleryRefused(name: String) = "The gallery did not accept $name"
    override fun cannotWrite(name: String) = "$name could not be written"
    override val cannotWriteFolder = "The selected folder does not allow new files"
}

object Spanish : Words, StudioWords by SpanishStudio, CardWords by SpanishCard, TidyWords by SpanishTidy {
    override val locale: Locale = Locale.forLanguageTag("es-ES")

    override val back = "Atrás"
    override val settings = "Ajustes"
    override val cancel = "Cancelar"
    override val farewell = "Cámara desconectada"
    override val savedCameras = "Cámaras guardadas"
    override val manualShort = "Elige la red de la cámara en los ajustes de Wi-Fi del móvil. La app se conecta automáticamente."
    override val nfcShort = "Toca la marca N de la cámara con la parte trasera del móvil."
    override val qrShort = "La cámara lo muestra en su menú de red."
    override val howNfc = "Cómo funciona"
    override val howQr = "Cómo mostrar el código"
    override val auto = "Auto"
    override val exposure = "Exposición"
    override val aimNearHint = "Acerca el móvil hasta que llene el recuadro."
    override val aimNear = "Código QR detectado"
    override fun madeAnd(who: String) = "y $who"
    override val madeBy = "por"
    override val love = "amor"
    override val madeWith = "Hecho con"
    override fun allCopiedAt(q: Int) = "Todos los archivos copiados y comprobados. Los JPG se han guardado con calidad $q."
    override val original = "Original"
    override val compressionCrop = "Detalle de la última foto con este nivel"
    override fun lastPhotoAt(from: String, to: String) = "Última foto: $from, unos $to con este nivel"
    override fun lastPhoto(size: String) = "Última foto: $size"
    override fun compressionOn(q: Int) = "Calidad $q. RAW y vídeo se conservan siempre originales."
    override val compressionOff = "Calidad original. Los archivos se guardan tal como los grabó la cámara."
    override val compression = "Compresión de los JPG"
    override val remove = "Eliminar"
    override val removeCameraNote = "La app borra el nombre y la contraseña de su red. Para volver a conectar por Wi-Fi hay que escanear el código QR de la cámara."
    override fun removeCamera(model: String) = "Eliminar $model"
    override val forgetYes = "Borrar"
    override val forgetSure = "Borrar el historial de descargas"
    override val delete = "Eliminar"
    override fun deleteAlbumSure(name: String) = "Eliminar $name"
    override val close = "Cerrar"
    override val retry = "Reintentar"
    override val reconnect = "Reconectar"
    override val shareLog = "Enviar registro"
    override val logSubject = "Registro de conexión de Alpha Reimagined"
    override val logEmpty = "No hay conexiones registradas."
    override val genericCamera = "Cámara Sony"
    override fun files(n: Int) = if (n == 1) "1 archivo" else "${number(n)} archivos"
    override fun of(n: Int, total: Int) = "${number(n)} de ${number(total)}"

    override val homeTitle = "Conecta tu Alpha"
    override fun homeLive(model: String) = "$model conectada"
    override val openCard = "Abrir la tarjeta"
    override val cable = "Cable"
    override val cableNote = "Máxima velocidad"
    override val wifiNote = "QR, NFC o manual"
    override fun inGallery(n: Int) = "${files(n)} en la galería"
    override fun onPhone(files: String) = "$files en el móvil"

    override val cardFailed = "No se pudo abrir la tarjeta"
    override val cardOpening = "Abriendo la tarjeta"
    override val cardOpeningNote = "Leyendo la tarjeta de memoria de la cámara."
    override val permissionTitle = "Permiso USB necesario"
    override val permissionNote = "Android requiere autorización para que una app acceda a la cámara."
    override val permissionAsk = "Conceder permiso"
    override val uselessTitle = "Tarjeta no compartida"
    override val uselessNote = "La cámara está en modo webcam o remoto. Cambia estos dos ajustes y vuelve a conectar el cable."
    override val usbTitle = "Conecta el cable"
    override val usbNote = "Enciende la cámara y conéctala al móvil. La tarjeta se abre automáticamente. Si no lo hace, selecciona Almac.masivo en la cámara."
    override val usbHelp = "Cámara no detectada"
    override val usbHelpCable = "Usa un cable de datos; los de solo carga no son compatibles. Las cámaras con micro USB necesitan un adaptador OTG."
    override val usbHelpModes = "La cámara no comparte la tarjeta con estas funciones activadas. Desactiva ambas:"
    override val usbHelpOtg = "Algunos móviles cortan la alimentación del puerto USB. Busca «OTG» en los ajustes del móvil y actívalo."
    override val usbHelpLun = "Si la tarjeta sigue sin abrirse, cambia este ajuste y vuelve a conectar el cable:"
    override val grantTitle = "Acceso a la tarjeta necesario"
    override val grantNote = "La cámara no ha permitido el acceso directo, así que Android leerá la tarjeta. En la siguiente pantalla, selecciona la unidad de la cámara y confirma la carpeta. Solo es necesario una vez por tarjeta."
    override val grantAsk = "Seleccionar tarjeta"
    override val grantWrong = "No hay fotos en esa carpeta. Selecciona la carpeta principal de la tarjeta de la cámara, sin abrir ninguna subcarpeta."
    override val mounting = "Preparando la tarjeta"
    override val mountingNote = "A la espera de que Android reconozca la tarjeta. Puede tardar unos segundos."

    override val menuUsb = listOf("MENU", "Ajustes", "Conexión USB", "Almac.masivo")
    override val menuLun = listOf("MENU", "Ajustes", "Ajuste USB LUN", "Sencillo")
    override val menuRemoteOff = listOf("MENU", "Red", "Función PC remoto", "PC remoto", "Desactivar")
    override val menuPhoneOff = listOf("MENU", "Red", "Conex. smartphone", "Conex. smartphone", "Desactivar")
    override val menuPhoneOn = listOf("MENU", "Red", "Conex. smartphone", "Conex. smartphone", "Activar")
    override val menuConnection = listOf("MENU", "Red", "Conex. smartphone", "Conexión")
    override val lcdConnect = "Conex.\nsmartphone"

    override val connected = "Conectada"
    override fun linkState(link: Link?) = when (link) { Link.USB -> "Conectada por cable"; Link.WIFI -> "Conectada por Wi-Fi"; null -> "Cámara no conectada" }
    override val linkNone = "Ninguna cámara conectada"
    override val linkNoneNote = "Conecta por cable o Wi-Fi para ver y descargar fotos."
    override val disconnect = "Desconectar"
    override val disconnectBusy = "La descarga en curso se detendrá. Los archivos guardados se conservan."
    override val hereTitle = "Usar la red de cámara actual"
    override val searching = "Buscando la cámara"
    override fun joining(ssid: String) = "Conectando a $ssid"
    override val acceptPrompt = "Acepta la conexión si Android lo solicita."
    override val wayQr = "Código QR"
    override val waySettings = "Manual"
    override val wifiFailed = "Error de conexión"
    override val qrTitle = "Escanea el código QR de la cámara"
    override val qrNote = "Activa la conexión con el smartphone:"
    override val qrThen = "Después, muestra el código:"
    override val nfcTitle = "Acerca el móvil a la marca N"
    override val nfcNote = "Coloca la parte trasera del móvil sobre la marca N de la empuñadura o el lateral de la cámara, con una foto abierta en ella."
    override val nfcNone = "Las cámaras sin marca N, como la ZV-E10, se conectan con el código QR."
    override val manualTitle = "Conéctate a la red manualmente"
    override val manualNote = "Con el código QR en pantalla, pulsa el botón de borrar de la cámara para ver el nombre de la red, que empieza por DIRECT, y la contraseña. La app se conecta al volver a ella."
    override val scan = "Escanear código"
    override val nfcWaiting = "Esperando contacto"
    override val nfcEnable = "Activar NFC"
    override val nfcMissing = "Este móvil no admite NFC."
    override val openWifi = "Abrir ajustes de Wi-Fi"
    override val typeIt = "Introducir red y contraseña"
    override val network = "Red"
    override val password = "Contraseña"
    override val connect = "Conectar"
    override val aim = "Apunta a la pantalla de la cámara"
    override val aimJoining = "Conectando a la red de la cámara"
    override val aimWrong = "Este código no pertenece a una cámara Sony."
    override val aimHint = "Se muestra en Red, Conex. smartphone, Conexión."
    override val cameraPermission = "Permitir acceso a la cámara"
    override val nfcWrong = "Esta etiqueta no pertenece a una cámara Sony"
    override val wifiNames = listOf("Casa", "DIRECT-AR16", "Estudio 5G", "Invitados")

    override val card = "Tarjeta"
    override val sortFilter = "Ordenar y filtrar"
    override val folders = "Carpetas"
    override val notDownloaded = "Sin descargar"
    override val clearSelection = "Borrar selección"
    override fun picked(n: Int) = "${number(n)} ${if (n == 1) "seleccionado" else "seleccionados"}"
    override fun pending(n: Int) = "${number(n)} sin descargar"
    override val downloadAll = "Descargar todo"
    override val download = "Descargar"
    override val disconnected = "Desconectada"
    override fun reading(done: Int, total: Int) = "Leyendo ${of(done, total)}"
    override fun indexing(files: String, percent: Int) = "$files, leyendo datos $percent %"
    override fun over(files: String, usb: Boolean) = "$files por ${if (usb) "cable" else "Wi-Fi"}"
    override fun range(a: String, b: String) = "$a a $b"
    override val connectionLost = "Conexión perdida"
    override val pickedOnly = "Solo se muestran los archivos seleccionados en la cámara"
    override val showAll = "Ver todo"
    override val readingCard = "Leyendo la tarjeta"
    override val emptyUsb = "La tarjeta está disponible, pero no contiene fotos ni vídeos."
    override val emptyWifi = "La cámara está conectada, pero no ha comunicado ningún archivo."
    override val emptyTitle = "No hay archivos"
    override val noMatch = "Ningún archivo coincide con los filtros"
    override val clearFilters = "Quitar filtros"
    override val reconnecting = "Reconectando"
    override val deselect = "Quitar"
    override fun select(n: Int) = "Seleccionar ${number(n)}"
    override val alreadySaved = ", descargada"
    override fun allSaved(files: String) = "$files, todo descargado"
    override fun someNew(n: Int, total: Int) = "${number(n)} ${if (n == 1) "nuevo" else "nuevos"} de ${number(total)}"

    override val selected = "Seleccionada"
    override val selectOne = "Seleccionar"
    override val viewInGallery = "Ver en la galería"
    override val reducedNote = "Esta cámara solo envía JPG por Wi-Fi. Para descargar el RAW original, usa el cable."
    override val videoNote = "Descarga el vídeo para reproducirlo"
    override val noPreview = "Vista previa no disponible"
    override val previewFailed = "No se pudo cargar la vista previa"

    override val groupTitle = "Agrupar en carpetas"
    override val sortBy = "Ordenar por"
    override val newest = "Recientes primero"
    override val oldest = "Antiguas primero"
    override val descending = "Descendente"
    override val ascending = "Ascendente"
    override val orientation = "Orientación"
    override val lens = "Objetivo"
    override val place = "Lugar"
    override fun indexingNote(done: Int, total: Int) = "Leyendo los datos de las fotos: ${of(done, total)}. Los filtros aparecen a medida que se encuentran."
    override val noPeekNote = "Por Wi-Fi, esta cámara no facilita el objetivo ni la ISO sin descargar la foto. Conéctala una vez por cable para añadir estos filtros."
    override val somePeekNote = "El objetivo, la ISO y el lugar están disponibles en las fotos ya leídas por cable o abiertas a pantalla completa."
    override val noPlaceNote = "Ninguna foto incluye ubicación. La cámara solo la registra si está enlazada con un móvil por Bluetooth."
    override fun title(s: Sort) = when (s) { Sort.DATE -> "Fecha"; Sort.NAME -> "Nombre"; Sort.SIZE -> "Tamaño"; Sort.LENS -> "Objetivo"; Sort.FOCAL -> "Focal"; Sort.ISO -> "ISO" }
    override fun title(g: Group) = when (g) { Group.NONE -> "Sin carpetas"; Group.ALBUM -> "Por álbum"; Group.SUBJECT -> "Por tema"; Group.ALIKE -> "Casi iguales"; Group.DAY -> "Por día"; Group.MONTH -> "Por mes"; Group.LENS -> "Por objetivo"; Group.PLACE -> "Por lugar"; Group.KIND -> "Por tipo de archivo" }
    override fun title(s: Subject) = when (s) {
        Subject.PORTRAIT -> "Retratos"; Subject.PEOPLE -> "Gente"; Subject.ACTION -> "Deporte y acción"; Subject.LANDSCAPE -> "Paisaje"; Subject.WATER -> "Mar y agua"
        Subject.CITY -> "Ciudad"; Subject.INDOOR -> "Interiores"; Subject.NIGHT -> "Noche"; Subject.SUNSET -> "Atardecer"; Subject.ANIMAL -> "Animales"; Subject.FOOD -> "Comida"
        Subject.PLANT -> "Flores y detalle"; Subject.VEHICLE -> "Vehículos"; Subject.OBJECT -> "Objetos"
    }
    override val noSubject = "Sin tema claro"
    override val notSeen = "Aún sin reconocer"
    override val subject = "Tema"
    override val groupHint = "Se reconocen en este móvil"
    override fun looking(files: String, percent: Int) = "$files, reconociendo $percent %"
    override fun comparing(series: Int, percent: Int) = "${number(series)} series, comparando nitidez $percent %"
    override val noSeries = "No hay fotos casi iguales"
    override val noSeriesNote = "Aquí aparecen las tomas seguidas de una misma escena, con la más nítida marcada."
    override val stillLooking = "Aún se están mirando las fotos."
    override fun sharpest(n: Int) = if (n == 1) "La más nítida" else "Las ${number(n)} más nítidas"
    override val sharpestTag = "La más nítida"
    override val findSimilar = "Buscar fotos parecidas"
    override fun similarTo(name: String) = "Parecidas a $name"
    override val recognition = "Reconocimiento de fotos"
    override val recognize = "Reconocer las fotos"
    override val recognizeNote = "Las agrupa por tema, junta las casi iguales y encuentra parecidas. Las fotos no salen de este móvil."
    override val recognizeUnable = "Este móvil no tiene memoria suficiente."
    override val recognized = "Fotos reconocidas"
    override val forgetRecognized = "Borrar las fotos reconocidas"
    override val forgetRecognizedNote = "La app las vuelve a reconocer la próxima vez que se conecte la cámara."
    override fun photos(n: Int) = if (n == 1) "1 foto" else "${number(n)} fotos"
    override fun title(b: IsoBand) = when (b) { IsoBand.LOW -> "Hasta 400"; IsoBand.MID -> "500 a 1600"; IsoBand.HIGH -> "2000 a 6400"; IsoBand.EXTREME -> "Más de 6400" }
    override fun title(s: Shape) = when (s) { Shape.WIDE -> "Horizontales"; Shape.TALL -> "Verticales" }
    override fun title(k: Kind) = when (k) { Kind.JPEG -> "JPG"; Kind.RAW -> "RAW"; Kind.VIDEO -> "Vídeo"; Kind.OTHER -> "Otros" }
    override val lensUnknown = "Objetivo sin leer"
    override val placeUnknown = "Sin ubicación"
    override val today = "Hoy"
    override val yesterday = "Ayer"
    override val dayThisYear = "EEEE d 'de' MMMM"
    override val dayOtherYear = "d 'de' MMMM 'de' yyyy"

    override val calendar = "Calendario"
    override val viewDays = "Días"
    override val viewMonths = "Meses"
    override val viewYears = "Años"
    override val viewActivity = "Actividad"
    override val stateAll = "Sincronizado"
    override val stateSome = "Parcial"
    override val stateNone = "Pendiente"
    override val syncNow = "Sincronizar"
    override val syncAll = "Sincronizar todo"
    override fun days(n: Int) = if (n == 1) "1 día" else "${number(n)} días"
    override fun daysPicked(n: Int) = if (n == 1) "1 día seleccionado" else "${number(n)} días seleccionados"
    override fun pendingSize(n: Int, size: String) = (if (n == 1) "1 pendiente" else "${number(n)} pendientes") + if (size.isEmpty()) "" else ", $size"
    override val nothingPending = "Todo está en el móvil"
    override fun savedOf(saved: Int, total: Int) = "${of(saved, total)} sincronizados"
    override fun inAlbum(name: String) = "Álbum: $name"
    override val hintDays = "Toca un día para ver sus fotos. Mantén pulsado para seleccionar y arrastra o toca más días."
    override val hintMonths = "Toca un mes para ver sus días. Mantén pulsado para seleccionar y arrastra o toca más meses."
    override val hintYears = "Toca un año para ver sus meses. Mantén pulsado para seleccionarlo."
    override val viewPhotos = "Ver fotos"
    override val less = "Menos"
    override val more = "Más"
    override val statPeak = "Día más activo"
    override fun streak(n: Int) = "$n días seguidos"
    override val timeOfDay = "Horas del día"
    override val peakHour = "hora punta"
    override val morning = "Mañana"
    override val afternoon = "Tarde"
    override val evening = "Atardecer"
    override val night = "Noche"
    override val statMonth = "Mes más activo"
    override val weekdays = listOf("L", "M", "X", "J", "V", "S", "D")

    override val albums = "Álbumes"
    override val addToAlbum = "Añadir a un álbum"
    override val newAlbum = "Álbum nuevo"
    override val albumName = "Nombre"
    override val create = "Crear"
    override val save = "Guardar"
    override val noAlbum = "Sin álbum"
    override val removeFromAlbum = "Quitar del álbum"
    override val renameAlbum = "Editar álbum"
    override val albumTaken = "Ya hay otro álbum con ese nombre."
    override val deleteAlbum = "Eliminar álbum"
    override val deleteAlbumNote = "Las fotos se conservan y vuelven a la carpeta principal."
    override val albumDaysNote = "Incluye todas las fotos de los días seleccionados, también las que se hagan después. Cada álbum es una carpeta dentro de Alpha Reimagined en el móvil."
    override val albumShotsNote = "Cada álbum es una carpeta dentro de Alpha Reimagined en el móvil. Las fotos ya descargadas se mueven a ella."
    override val albumsEmpty = "Los álbumes se crean desde el calendario o al seleccionar fotos de la tarjeta."
    override fun albumWithDays(files: String, days: Int) = "$files, ${days(days)}"
    override val mainFolder = "Carpeta principal"

    override val interrupted = "Conexión interrumpida. Reconectando con la cámara"
    override val stopping = "La descarga se detendrá al terminar este archivo"
    override val nothingNew = "Todos los archivos ya estaban descargados"
    override val stopped = "La descarga se detuvo antes de terminar."
    override fun skipped(n: Int) = if (n == 1) "1 archivo ya descargado, omitido." else "${files(n)} ya descargados, omitidos."
    override fun failed(n: Int, why: String) = "No se ${if (n == 1) "pudo copiar" else "pudieron copiar"} ${files(n)}: $why"
    override val allCopied = "Todos los archivos copiados y verificados en calidad original."
    override val stopNow = "Detener ya"
    override val stop = "Detener"
    override val background = "Segundo plano"
    override val done = "Volver"
    override val almostDone = "casi terminado"
    override fun left(seconds: Long) = time(seconds, "", "quedan ")
    override val channelRunning = "Descarga en curso"
    override val channelDone = "Descarga terminada"
    override val preparing = "Preparando"
    override fun notCopied(n: Int) = "No se ${if (n == 1) "pudo copiar" else "pudieron copiar"} ${files(n)}"
    override val copied = "Todos los archivos copiados"

    override val saving = "Guardado"
    override val folder = "Carpeta"
    override val dayFolders = "Una subcarpeta por día"
    override val dayFoldersNote = "Cada día aparece como un álbum independiente"
    override val pairs = "Cuando una foto tiene RAW y JPG"
    override val pairBoth = "Ambos"
    override val pairJpg = "Solo JPG"
    override val pairRaw = "Solo RAW"
    override val sync = "Sincronización"
    override val skipCopies = "Omitir archivos descargados"
    override val skipCopiesNote = "Registra cada foto guardada, por cable o por Wi-Fi. Las fotos borradas de la galería vuelven a contar como nuevas."
    override val matchGallery = "Reconocer fotos existentes"
    override val matchGalleryNote = "Compara la tarjeta con toda la galería por nombre y tamaño. Requiere permiso para leer las fotos."
    override val forget = "Borrar historial de descargas"
    override val forgetSureNote = "Las fotos se conservan. Solo se borra el historial."
    override fun forgetNote(files: String) = "$files en el historial"
    override val connection = "Conexión"
    override val autoConnect = "Conectar con la última cámara"
    override val autoConnectNote = "Al abrir Wi-Fi, se conecta con la cámara más reciente"
    override val releaseWifi = "Liberar el Wi-Fi al terminar"
    override val releaseWifiNote = "Se desconecta tras la descarga para ahorrar batería de la cámara"
    override val usbAccess = "Acceso a la tarjeta por cable"
    override val usbAccessNote = "Automático lee la tarjeta directamente y recurre a Android si la cámara no lo permite"
    override val usbAuto = "Automático"
    override val usbDirect = "Directo"
    override val usbSystem = "Android"
    override fun forgetCamera(model: String) = "Olvidar $model"
    override val application = "Aplicación"
    override val language = "Idioma"
    override val theme = "Tema"
    override val themeSystem = "Sistema"
    override val themeLight = "Claro"
    override val themeDark = "Oscuro"
    override val keepScreen = "Pantalla encendida al descargar"
    override val haptics = "Respuesta háptica"
    override val sounds = "Sonidos"
    override val soundsNote = "Un clic suave al girar el anillo de calidad. Sigue el volumen multimedia."
    override fun openSite(name: String) = "Abrir la web de $name"
    override val shareLogNote = "Registro técnico de las últimas conexiones. No contiene contraseñas ni fotos."
    override val clearPreviews = "Borrar vistas previas"
    override val noPreviews = "No ocupan espacio"
    override fun previews(size: String) = "Ocupan $size"
    override fun about(version: String) = "Alpha Reimagined $version. Proyecto independiente, sin relación con Sony."
    override val whereToSave = "Ubicación de guardado"
    override val folderDefault = "Recomendada. Aparece como álbum propio en la galería"
    override val folderPictures = "El mismo álbum, dentro de la carpeta de imágenes"
    override val folderOther = "Otra carpeta"
    override val folderOtherNote = "Cualquier carpeta del móvil o de la tarjeta SD"
    override val storage = "Almacenamiento"

    override val couldNotConnect = "No se pudo establecer la conexión."
    override val cableLost = "La cámara dejó de responder por el cable."
    override val badReply = "La cámara envió una respuesta inesperada."
    override val cardUnreadable = "La cámara comunicó un error al leer la tarjeta."
    override val cardDamaged = "El sistema de archivos de la tarjeta parece dañado."
    override val fileDamaged = "El archivo está incompleto en la tarjeta."
    override val cardUnknownFormat = "El formato de la tarjeta no es compatible. Formatéala en la cámara."
    override val cardEmpty = "La tarjeta no contiene fotos ni vídeos."
    override val noCard = "No se detectó ninguna tarjeta de memoria en la cámara."
    override val notMounted = "Ni la app ni Android pudieron leer la tarjeta. Desconecta el cable, reinicia la cámara e inténtalo de nuevo."
    override val cardGone = "La tarjeta ya no está disponible."
    override val noUsbShare = "La cámara no comparte la tarjeta por el cable."
    override val androidRefused = "Android no permitió el acceso a la cámara."
    override val usbBusy = "Otra app está usando la cámara."
    override val notOnCameraWifi = "El móvil no está conectado a la red Wi-Fi de la cámara."
    override val noAnswer = "La cámara no respondió. Mantén abierta en ella la pantalla del código QR."
    override fun joinFailed(ssid: String) = "El móvil no pudo conectarse a $ssid. Mantén abierta la pantalla del código QR en la cámara o conéctate a la red desde los ajustes de Wi-Fi."
    override val refused = "Esta cámara solo acepta conexiones Wi-Fi de la app de Sony. Usa el cable."
    override val sessionRefused = "La cámara no abrió la sesión."
    override val noStoreWifi = "La cámara respondió, pero no compartió la tarjeta. Desactiva PC remoto y abre Conex. smartphone, Conexión."
    override val noStoreUsb = "La cámara está en modo PC remoto, que no comparte la tarjeta. Desactívalo en Red, Función PC remoto."
    override val cardChanged = "La tarjeta ha cambiado. Vuelve a conectar la cámara."
    override val connectionClosed = "Conexión cerrada."
    override val noSharing = "La cámara no comparte sus fotos."
    override fun status(code: Int) = "La cámara devolvió el error HTTP $code."
    override fun code(c: Int) = "La cámara devolvió el error ${hex(c)}."
    override val dlnaPicked = "Solo se muestran los archivos seleccionados en la cámara. Para ver toda la tarjeta, elige «Selec. en smartphone» en la cámara."
    override val cameraKeepsRest = "La cámara no compartió el resto de los archivos. Cierra Conex. smartphone, Conexión en la cámara y vuelve a abrirlo."
    override val phoneFull = "El móvil no tiene espacio libre."
    override val notOnCard = "Ya no está en la tarjeta"
    override val lostCamera = "Se perdió la conexión con la cámara."
    override val unknownError = "Error desconocido"
    override fun incomplete(name: String) = "$name se recibió incompleto"
    override val incompleteFile = "La cámara ha enviado el archivo incompleto"
    override fun brokenCopies(n: Int) = if (n == 1) "1 foto guardada está incompleta. Figura como no descargada; al descargarla de nuevo se sustituye la copia." else "$n fotos guardadas están incompletas. Figuran como no descargadas; al descargarlas de nuevo se sustituyen las copias."
    override fun galleryRefused(name: String) = "La galería no aceptó $name"
    override fun cannotWrite(name: String) = "No se pudo escribir $name"
    override val cannotWriteFolder = "La carpeta seleccionada no admite archivos nuevos"
}
