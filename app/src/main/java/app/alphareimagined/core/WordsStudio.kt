package app.alphareimagined.core

/** Textos de manejar la cámara desde el móvil: toma remota, webcam y Bluetooth. */
interface StudioWords {
    // Toma remota
    val shoot: String
    val backToShoot: String
    val remoteOpening: String
    val remoteFailed: String
    val remoteRefused: String
    val shootWifi: String
    val shootWifiNote: String
    val shootCable: String
    val shootCableNote: String
    val shootBlue: String
    val shootBlueNote: String
    val wakeAndConnect: String
    val finishFirst: String
    val finishFirstNote: String
    val menuRemoteOn: List<String>
    val shutterButton: String
    val holdToFocus: String
    val focusing: String
    val slideToShoot: String
    val focusedSlide: String
    val startRecording: String
    val stopRecording: String
    val recording: String
    val zoomIn: String
    val zoomOut: String
    val liveView: String
    val waitingPicture: String
    val lastShot: String
    val shootOptions: String
    val shotRefused: String
    val recordRefused: String
    val knobRefused: String
    val aimRefused: String
    val cameraHot: String
    fun shotsLeft(n: Int): String
    fun shotsDone(n: Int): String
    fun battery(percent: Int): String
    fun fixedBy(name: String, k: Knob): String
    val selfTimer: String
    val interval: String
    val howMany: String
    val noLimit: String
    val off: String
    val on: String
    fun seconds(n: Int): String
    fun minutes(n: Int): String
    val remoteCopyShort: String
    val remoteCopyNote: String
    val grid: String
    val bulb: String
    fun movieMode(letter: String?): String
    val sceneMode: String
    fun title(k: Knob): String
    /** Nombre de un valor de la cámara. null si no se conoce. */
    fun value(k: Knob, v: Long): String?

    // Webcam
    val webcam: String
    val webcamOpening: String
    val webcamFailed: String
    val webcamStopped: String
    val noUsbVideo: String
    val webcamCable: String
    val webcamCableNote: String
    val webcamWifi: String
    val webcamWifiNote: String
    val webcamLimit: String
    val menuStreaming: List<String>
    val floating: String
    val fillScreen: String
    val mirror: String
    val soundOn: String
    val soundOff: String
    val recordingSaved: String
    val recordingFailed: String
    val open: String
    val cast: String
    val castNote: String
    val castNoNetwork: String
    val castFailed: String
    val stopCast: String
    val copyAddress: String
    val copiedAddress: String
    fun viewers(n: Int): String

    // Bluetooth
    val blueNone: String
    val blueNoneNote: String
    val blueAllow: String
    val blueAllowNote: String
    val blueOff: String
    val blueOffNote: String
    val blueTurnOn: String
    val blueSearching: String
    val blueSearchingNote: String
    val blueSearchFailed: String
    val blueNotFound: String
    val bluePrepare: String
    /** Encabeza los pasos plegados. */
    val inCameraMenu: String
    val menuBlueOn: List<String>
    val menuBluePair: List<String>
    val menuBlueRemote: List<String>
    val menuBlueSleep: List<String>
    val menuLocation: List<String>
    val readyToPair: String
    val notReadyToPair: String
    val pairing: String
    val pairingNote: String
    val pairFailed: String
    val blueConnected: String
    val blueWaiting: String
    val wakeTitle: String
    val wakeNote: String
    val wakeBlocked: String
    val wakeCard: String
    val wakeShoot: String
    val waking: String
    val wakeRefused: String
    val wakeUnable: String
    val geotag: String
    val geotagNote: String
    val geotagWaiting: String
    fun geotagOn(name: String): String
    val locating: String
    val locationLater: String
    val locationNeeded: String
    val locationOff: String
    val locationTaken: String
    val locationRefused: String
    val locationUnable: String
    fun locationSent(ago: Int, within: Int): String
    val commander: String
    val commanderNote: String
    val commanderOff: String
    val commanderChecking: String
    fun commanderRefused(code: Int): String
    val pairAgain: String
    val blueChoose: String
    val blueAsleep: String
    val blueLinked: String
    val blueUse: String
    val unpairByHand: String
    val photoMode: String
    val videoMode: String
    fun blueButtonRefused(code: Int): String
    val sleepCamera: String
    val sleepCameraNote: String
    val sleepRefused: String
    fun unpair(name: String): String
    val unpairAction: String
    val unpairNote: String
}

private fun <T> pick(v: Long, vararg names: Pair<Int, T>): T? = names.firstOrNull { it.first.toLong() == v }?.second

internal object EnglishStudio : StudioWords {
    override val shoot = "Shoot"
    override val backToShoot = "Remote control"
    override val remoteOpening = "Opening remote control"
    override val remoteFailed = "Remote control not available"
    override val remoteRefused = "The camera is connected but does not accept remote control in its current mode."
    override val shootWifi = "Over Wi-Fi"
    override val shootWifiNote = "The same connection used to copy photos: scan the camera's code and the live view opens here."
    override val shootCable = "Over the cable"
    override val shootCableNote = "Set the camera to PC Remote and plug it in. The live view is smoother than over Wi-Fi."
    override val shootBlue = "Without touching the camera"
    override val shootBlueNote = "Its Wi-Fi is switched on over Bluetooth."
    override val wakeAndConnect = "Connect"
    override val finishFirst = "Downloads in progress"
    override val finishFirstNote = "The camera can copy photos or be controlled, not both at once. Remote control is available when the downloads end."
    override val menuRemoteOn = listOf("MENU", "Network", "PC Remote Function", "PC Remote", "On")
    override val shutterButton = "Shutter button"
    override val holdToFocus = "Hold to focus"
    override val focusing = "Focusing"
    override val slideToShoot = "Slide up to shoot"
    override val focusedSlide = "In focus, slide up to shoot"
    override val startRecording = "Start recording"
    override val stopRecording = "Stop recording"
    override val recording = "Recording"
    override val zoomIn = "Zoom in"
    override val zoomOut = "Zoom out"
    override val liveView = "Live view"
    override val waitingPicture = "Waiting for the image"
    override val lastShot = "Last photo"
    override val shootOptions = "Shooting options"
    override val shotRefused = "The camera did not take the photo."
    override val recordRefused = "The camera did not start or stop recording. It must be in movie mode."
    override val knobRefused = "The camera kept its previous setting."
    override val aimRefused = "The camera does not allow choosing the focus point in this mode."
    override val cameraHot = "Camera overheating"
    override fun shotsLeft(n: Int) = "${English.number(n)} left"
    override fun shotsDone(n: Int) = if (n == 1) "1 photo" else "$n photos"
    override fun battery(percent: Int) = "$percent % battery"
    override fun fixedBy(name: String, k: Knob) = when (k) {
        Knob.APERTURE -> "Aperture can be set in modes A and M."
        Knob.SHUTTER -> "Shutter speed can be set in modes S and M."
        Knob.EV -> "Exposure compensation is not available in this mode."
        Knob.KELVIN -> "Choose the K white balance to set the temperature."
        else -> "$name cannot be changed from the phone right now."
    }
    override val selfTimer = "Self-timer"
    override val interval = "Interval"
    override val howMany = "Number of photos"
    override val noLimit = "No limit"
    override val off = "Off"
    override val on = "On"
    override fun seconds(n: Int) = "$n s"
    override fun minutes(n: Int) = "$n min"
    override val remoteCopyShort = "Copy to the phone"
    override val remoteCopyNote = "Each photo is also kept on the card"
    override val grid = "Grid"
    override val bulb = "Bulb"
    override fun movieMode(letter: String?) = if (letter == null) "Movie" else "Movie $letter"
    override val sceneMode = "Scene"
    override fun title(k: Knob) = when (k) {
        Knob.MODE -> "Mode"; Knob.APERTURE -> "Aperture"; Knob.SHUTTER -> "Shutter"; Knob.ISO -> "ISO"; Knob.EV -> "Exposure"; Knob.WB -> "White bal."; Knob.KELVIN -> "Temp."
        Knob.DRIVE -> "Drive mode"; Knob.FOCUS -> "Focus mode"; Knob.AREA -> "Focus area"; Knob.METER -> "Metering"; Knob.FLASH -> "Flash"; Knob.FORMAT, Knob.PACKING -> "File format"; Knob.QUALITY -> "JPEG quality"
        Knob.SIZE -> "Image size"; Knob.ASPECT -> "Aspect ratio"; Knob.EFFECT -> "Picture effect"; Knob.DRO -> "Dynamic range"; Knob.MOVIE_FORMAT -> "Movie format"; Knob.MOVIE_RATE -> "Movie quality"
        Knob.SAVE_TO -> "Save to"; Knob.COPY_SIZE -> "Copy size"; Knob.LIVE_QUALITY -> "Live view quality"
    }
    override fun value(k: Knob, v: Long): String? = when (k) {
        Knob.WB -> pick(v, 2 to "Auto", 4 to "Sun", 0x8011 to "Shade", 0x8010 to "Cloudy", 6 to "Lamp", 0x8001 to "Fl. −1", 0x8002 to "Fl. 0", 0x8003 to "Fl. +1", 0x8004 to "Fl. +2", 7 to "Flash", 0x8030 to "Water", 0x8012 to "K", 0x8020 to "C 1", 0x8021 to "C 2", 0x8022 to "C 3", 0x8023 to "Custom")
        Knob.DRIVE -> pick(v, 1 to "Single", 2 to "Burst Hi", 0x8010 to "Burst Hi+", 0x8012 to "Burst Lo", 0x8013 to "Burst", 0x8015 to "Burst Mid", 0x8014 to "Burst S", 0x8005 to "Timer 2 s", 0x8003 to "Timer 5 s", 0x8004 to "Timer 10 s")
        Knob.FOCUS -> pick(v, 1 to "Manual", 2 to "AF-S", 0x8004 to "AF-C", 0x8005 to "AF-A", 0x8006 to "DMF")
        Knob.AREA -> pick(v, 1 to "Wide", 2 to "Zone", 3 to "Centre", 0x101 to "Spot S", 0x102 to "Spot M", 0x103 to "Spot L", 0x104 to "Expanded spot", 0x201 to "Tracking wide", 0x202 to "Tracking zone", 0x203 to "Tracking centre", 0x204 to "Tracking S", 0x205 to "Tracking M", 0x206 to "Tracking L", 0x207 to "Tracking expanded")
        Knob.METER -> pick(v, 1 to "Average", 2 to "Centre", 3 to "Multi", 4 to "Spot", 0x8001 to "Multi", 0x8002 to "Centre", 0x8003 to "Average", 0x8004 to "Spot", 0x8005 to "Large spot", 0x8006 to "Highlight")
        Knob.FLASH -> pick(v, 1 to "Auto", 2 to "Off", 3 to "Always", 0x8001 to "Slow", 0x8003 to "Rear", 0x8032 to "Slow")
        Knob.FORMAT -> pick(v, 1 to "RAW", 2 to "RAW + JPEG", 3 to "JPEG", 4 to "RAW + HEIF", 5 to "HEIF")
        Knob.PACKING -> pick(v, 2 to "Standard", 3 to "Fine", 4 to "Extra fine", 0x10 to "RAW", 0x13 to "RAW + JPEG")
        Knob.QUALITY -> pick(v, 1 to "Extra fine", 2 to "Fine", 3 to "Standard", 4 to "Light")
        Knob.SIZE -> pick(v, 1 to "L", 2 to "M", 3 to "S")
        Knob.ASPECT -> pick(v, 1 to "3:2", 2 to "16:9", 3 to "4:3", 4 to "1:1")
        Knob.DRO -> pick(v, 1 to "Off", 0x1F to "DRO auto", 0x11 to "DRO 1", 0x12 to "DRO 2", 0x13 to "DRO 3", 0x14 to "DRO 4", 0x15 to "DRO 5", 0x20 to "HDR auto")
        Knob.SAVE_TO -> pick(v, 1 to "Phone", 0x10 to "Card", 0x11 to "Phone and card")
        Knob.COPY_SIZE -> pick(v, 1 to "Original", 2 to "2 MP")
        Knob.LIVE_QUALITY -> pick(v, 1 to "Light", 2 to "High")
        else -> null
    }

    override val webcam = "Webcam"
    override val webcamOpening = "Opening the camera's video"
    override val webcamFailed = "No image from the camera"
    override val webcamStopped = "The camera stopped sending video."
    override val noUsbVideo = "The camera does not offer video over this cable."
    override val webcamCable = "Over the cable, with sound"
    override val webcamCableNote = "Up to 720p at 30 frames. Start USB Streaming on the camera first, then plug in the cable: the image opens here."
    override val webcamWifi = "Over Wi-Fi"
    override val webcamWifiNote = "No cables, with the phone's microphone. The camera sends its live view, with less detail and fewer frames."
    override val webcamLimit = "Android does not let an app act as a camera for other apps, so WhatsApp or Instagram cannot choose it directly. In video calls, share the screen with this window. On a computer, open the address shown in the broadcast button with OBS or a browser."
    override val menuStreaming = listOf("MENU", "Camera Settings2", "USB Streaming")
    override val floating = "Floating window"
    override val fillScreen = "Fill the screen"
    override val mirror = "Mirror"
    override val soundOn = "Sound on"
    override val soundOff = "Sound off"
    override val recordingSaved = "Video saved to the phone"
    override val recordingFailed = "The video could not be recorded."
    override val open = "Open"
    override val cast = "Broadcast on the network"
    override val castNote = "Open one of these addresses on another device on the same network, in a browser or as a browser source in OBS. Only those with the address can see it."
    override val castNoNetwork = "The phone is not on a shared network. Connect it to Wi-Fi or turn on its hotspot, and use the camera over the cable."
    override val castFailed = "The broadcast could not start."
    override val stopCast = "Stop broadcast"
    override val copyAddress = "Copy"
    override val copiedAddress = "Copied"
    override fun viewers(n: Int) = when (n) { 0 -> "Nobody watching yet"; 1 -> "1 device watching"; else -> "$n devices watching" }

    override val blueNone = "Bluetooth not available"
    override val blueNoneNote = "This phone does not have Bluetooth Low Energy."
    override val blueAllow = "Nearby devices"
    override val blueAllowNote = "Android asks for permission to find the camera and talk to it over Bluetooth."
    override val blueOff = "Bluetooth is off"
    override val blueOffNote = "Turn it on to find the camera."
    override val blueTurnOn = "Turn on"
    override val blueSearching = "Looking for the camera"
    override val blueSearchingNote = "With the camera on its pairing screen, it appears here in a few seconds."
    override val blueSearchFailed = "Android stopped the search. Turn Bluetooth off and on again."
    override val blueNotFound = "The camera is not answering over Bluetooth. Check that it is nearby and that its Bluetooth function is on."
    override val bluePrepare = "How to prepare the camera"
    override val inCameraMenu = "In the camera menu"
    override val menuBlueOn = listOf("MENU", "Network", "Bluetooth Settings", "Bluetooth Function", "On")
    override val menuBluePair = listOf("MENU", "Network", "Bluetooth Settings", "Pairing")
    override val menuBlueRemote = listOf("MENU", "Network", "Bluetooth Rmt Ctrl", "On")
    override val menuBlueSleep = listOf("MENU", "Network", "Smartphone Connect", "Cnct. while Power OFF", "On")
    override val menuLocation = listOf("MENU", "Network", "Location Info. Link Set.", "Location Info. Link", "On")
    override val readyToPair = "Ready to pair"
    override val notReadyToPair = "Open its pairing screen"
    override val pairing = "Pairing"
    override val pairingNote = "Accept the request on the phone and on the camera screen."
    override val pairFailed = "Pairing was not completed. Open the pairing screen on the camera and try again."
    override val blueConnected = "Connected"
    override val blueWaiting = "Waiting for the camera"
    override val wakeTitle = "Connect without touching the camera"
    override val wakeNote = "Switches on its Wi-Fi and connects. With Cnct. while Power OFF enabled, it also works with the camera switched off."
    override val wakeBlocked = "Not available while Bluetooth Rmt Ctrl is on in the camera."
    override val wakeCard = "Open card"
    override val wakeShoot = "Remote"
    override val waking = "Switching on the camera's Wi-Fi"
    override val wakeRefused = "The camera did not switch on its Wi-Fi. Set Smartphone Connection to On and try again."
    override val wakeUnable = "This camera does not allow switching on its Wi-Fi over Bluetooth. If Bluetooth Rmt Ctrl is on, turn it off."
    override val geotag = "Location in photos"
    override val geotagNote = "The phone tells the camera where it is, and the camera writes it into each photo"
    override val geotagWaiting = "Waiting for the camera to share the location"
    override fun geotagOn(name: String) = "Sharing the location with $name"
    override val locating = "Finding the phone's position"
    override val locationLater = "Starts when the camera is switched on"
    override val locationNeeded = "Without location permission, photos cannot be placed on the map."
    override val locationOff = "Location linking is off on the camera."
    override val locationTaken = "Another app is already sending its location to the camera."
    override val locationRefused = "The camera is not accepting the location."
    override val locationUnable = "The camera is not offering location linking. Bluetooth Rmt Ctrl must be off."
    override fun locationSent(ago: Int, within: Int) = "Sent " + (if (ago < 2) "just now" else "$ago s ago") + ", within $within m"
    override val commander = "Remote commander"
    override val commanderNote = "Shoots, records and zooms without Wi-Fi and using very little battery. There is no live view."
    override val commanderOff = "It is off on the camera. Once it is on, the app notices by itself."
    override val commanderChecking = "Asking the camera if it allows it"
    override fun commanderRefused(code: Int) = "The camera does not accept this phone as a remote, code $code. Pairing it again with Bluetooth Rmt Ctrl already on usually fixes it."
    override val pairAgain = "Pair again"
    override val blueChoose = "With Bluetooth Rmt Ctrl on, the phone works as a remote. With it off, it can add the location to photos and switch on the camera's Wi-Fi. The camera does not allow both at once."
    override val blueAsleep = "Switched off"
    override val blueLinked = "Connected by Bluetooth"
    override val blueUse = "Remote and location"
    override val unpairByHand = "Android did not remove the pairing. It can be deleted in the phone's Bluetooth settings."
    override val photoMode = "Photo"
    override val videoMode = "Video"
    override fun blueButtonRefused(code: Int) = "The camera did not accept the button, code $code. Connecting again to find out why."
    override val sleepCamera = "Turn off the camera"
    override val sleepCameraNote = "The power lever stays at ON"
    override val sleepRefused = "This camera did not accept being turned off over Bluetooth."
    override fun unpair(name: String) = "Remove $name"
    override val unpairAction = "Remove this camera"
    override val unpairNote = "The phone forgets the pairing. To use it again, the camera has to be paired from its menu."
}

internal object SpanishStudio : StudioWords {
    override val shoot = "Disparar"
    override val backToShoot = "Control remoto"
    override val remoteOpening = "Abriendo el control remoto"
    override val remoteFailed = "Control remoto no disponible"
    override val remoteRefused = "La cámara está conectada, pero no admite el control remoto en el modo en el que está."
    override val shootWifi = "Por Wi-Fi"
    override val shootWifiNote = "La misma conexión que para copiar fotos: se escanea el código de la cámara y aquí se abre la imagen en directo."
    override val shootCable = "Por cable"
    override val shootCableNote = "Con la cámara en PC remoto, basta con enchufarla. La imagen va más fluida que por Wi-Fi."
    override val shootBlue = "Sin tocar la cámara"
    override val shootBlueNote = "Su Wi-Fi se enciende por Bluetooth."
    override val wakeAndConnect = "Conectar"
    override val finishFirst = "Hay descargas en marcha"
    override val finishFirstNote = "La cámara puede copiar fotos o dejarse manejar, pero no a la vez. El control remoto estará disponible cuando terminen."
    override val menuRemoteOn = listOf("MENU", "Red", "Función PC remoto", "PC remoto", "Activar")
    override val shutterButton = "Disparador"
    override val holdToFocus = "Mantener para enfocar"
    override val focusing = "Enfocando"
    override val slideToShoot = "Deslizar hacia arriba para disparar"
    override val focusedSlide = "Enfocada, deslizar hacia arriba para disparar"
    override val startRecording = "Empezar a grabar"
    override val stopRecording = "Parar la grabación"
    override val recording = "Grabando"
    override val zoomIn = "Acercar"
    override val zoomOut = "Alejar"
    override val liveView = "Imagen en directo"
    override val waitingPicture = "Esperando la imagen"
    override val lastShot = "Última foto"
    override val shootOptions = "Opciones de disparo"
    override val shotRefused = "La cámara no ha hecho la foto."
    override val recordRefused = "La cámara no ha cambiado la grabación. Tiene que estar en modo vídeo."
    override val knobRefused = "La cámara ha mantenido el ajuste anterior."
    override val aimRefused = "En este modo la cámara no deja elegir el punto de enfoque."
    override val cameraHot = "Cámara muy caliente"
    override fun shotsLeft(n: Int) = "Quedan ${Spanish.number(n)}"
    override fun shotsDone(n: Int) = if (n == 1) "1 foto" else "$n fotos"
    override fun battery(percent: Int) = "$percent % de batería"
    override fun fixedBy(name: String, k: Knob) = when (k) {
        Knob.APERTURE -> "El diafragma se elige en los modos A y M."
        Knob.SHUTTER -> "La velocidad se elige en los modos S y M."
        Knob.EV -> "La compensación no está disponible en este modo."
        Knob.KELVIN -> "La temperatura se elige con el balance de blancos en K."
        else -> "Ahora mismo no se puede cambiar desde el móvil."
    }
    override val selfTimer = "Temporizador"
    override val interval = "Intervalo"
    override val howMany = "Número de fotos"
    override val noLimit = "Sin límite"
    override val off = "No"
    override val on = "Sí"
    override fun seconds(n: Int) = "$n s"
    override fun minutes(n: Int) = "$n min"
    override val remoteCopyShort = "Copiar al móvil"
    override val remoteCopyNote = "Cada foto se queda también en la tarjeta"
    override val grid = "Cuadrícula"
    override val bulb = "Bulb"
    override fun movieMode(letter: String?) = if (letter == null) "Vídeo" else "Vídeo $letter"
    override val sceneMode = "Escena"
    override fun title(k: Knob) = when (k) {
        Knob.MODE -> "Modo"; Knob.APERTURE -> "Diafragma"; Knob.SHUTTER -> "Velocidad"; Knob.ISO -> "ISO"; Knob.EV -> "Exposición"; Knob.WB -> "Blancos"; Knob.KELVIN -> "Temp."
        Knob.DRIVE -> "Modo de disparo"; Knob.FOCUS -> "Modo de enfoque"; Knob.AREA -> "Zona de enfoque"; Knob.METER -> "Medición"; Knob.FLASH -> "Flash"; Knob.FORMAT, Knob.PACKING -> "Formato de archivo"; Knob.QUALITY -> "Calidad JPEG"
        Knob.SIZE -> "Tamaño de imagen"; Knob.ASPECT -> "Relación de aspecto"; Knob.EFFECT -> "Efecto de foto"; Knob.DRO -> "Rango dinámico"; Knob.MOVIE_FORMAT -> "Formato de vídeo"; Knob.MOVIE_RATE -> "Calidad de vídeo"
        Knob.SAVE_TO -> "Guardar en"; Knob.COPY_SIZE -> "Tamaño de la copia"; Knob.LIVE_QUALITY -> "Calidad de la imagen en directo"
    }
    override fun value(k: Knob, v: Long): String? = when (k) {
        Knob.WB -> pick(v, 2 to "Auto", 4 to "Sol", 0x8011 to "Sombra", 0x8010 to "Nubes", 6 to "Bombilla", 0x8001 to "Fl. −1", 0x8002 to "Fl. 0", 0x8003 to "Fl. +1", 0x8004 to "Fl. +2", 7 to "Flash", 0x8030 to "Agua", 0x8012 to "K", 0x8020 to "P 1", 0x8021 to "P 2", 0x8022 to "P 3", 0x8023 to "Propio")
        Knob.DRIVE -> pick(v, 1 to "Única", 2 to "Ráfaga Hi", 0x8010 to "Ráfaga Hi+", 0x8012 to "Ráfaga Lo", 0x8013 to "Ráfaga", 0x8015 to "Ráfaga Mid", 0x8014 to "Ráfaga S", 0x8005 to "Temp. 2 s", 0x8003 to "Temp. 5 s", 0x8004 to "Temp. 10 s")
        Knob.FOCUS -> pick(v, 1 to "Manual", 2 to "AF-S", 0x8004 to "AF-C", 0x8005 to "AF-A", 0x8006 to "DMF")
        Knob.AREA -> pick(v, 1 to "Amplio", 2 to "Zona", 3 to "Centro", 0x101 to "Punto S", 0x102 to "Punto M", 0x103 to "Punto L", 0x104 to "Punto ampliado", 0x201 to "Seguimiento amplio", 0x202 to "Seguimiento zona", 0x203 to "Seguimiento centro", 0x204 to "Seguimiento S", 0x205 to "Seguimiento M", 0x206 to "Seguimiento L", 0x207 to "Seguimiento ampliado")
        Knob.METER -> pick(v, 1 to "Promedio", 2 to "Centro", 3 to "Multi", 4 to "Puntual", 0x8001 to "Multi", 0x8002 to "Centro", 0x8003 to "Promedio", 0x8004 to "Puntual", 0x8005 to "Puntual grande", 0x8006 to "Altas luces")
        Knob.FLASH -> pick(v, 1 to "Auto", 2 to "No", 3 to "Siempre", 0x8001 to "Lento", 0x8003 to "Trasero", 0x8032 to "Lento")
        Knob.FORMAT -> pick(v, 1 to "RAW", 2 to "RAW + JPEG", 3 to "JPEG", 4 to "RAW + HEIF", 5 to "HEIF")
        Knob.PACKING -> pick(v, 2 to "Estándar", 3 to "Fina", 4 to "Extrafina", 0x10 to "RAW", 0x13 to "RAW + JPEG")
        Knob.QUALITY -> pick(v, 1 to "Extrafina", 2 to "Fina", 3 to "Estándar", 4 to "Ligera")
        Knob.DRO -> pick(v, 1 to "No", 0x1F to "DRO auto", 0x11 to "DRO 1", 0x12 to "DRO 2", 0x13 to "DRO 3", 0x14 to "DRO 4", 0x15 to "DRO 5", 0x20 to "HDR auto")
        Knob.SAVE_TO -> pick(v, 1 to "Móvil", 0x10 to "Tarjeta", 0x11 to "Móvil y tarjeta")
        Knob.LIVE_QUALITY -> pick(v, 1 to "Ligera", 2 to "Alta")
        else -> EnglishStudio.value(k, v)
    }

    override val webcam = "Webcam"
    override val webcamOpening = "Abriendo el vídeo de la cámara"
    override val webcamFailed = "La cámara no manda imagen"
    override val webcamStopped = "La cámara ha dejado de mandar vídeo."
    override val noUsbVideo = "La cámara no ofrece vídeo por este cable."
    override val webcamCable = "Por cable, con sonido"
    override val webcamCableNote = "Hasta 720p a 30 fotogramas. Primero se pone la cámara en Transm. por USB y después se enchufa el cable: la imagen se abre aquí."
    override val webcamWifi = "Por Wi-Fi"
    override val webcamWifiNote = "Sin cables y con el micrófono del móvil. La cámara manda su imagen en directo, con menos detalle y menos fotogramas."
    override val webcamLimit = "Android no deja que una app haga de cámara para las demás, así que WhatsApp o Instagram no pueden elegirla directamente. En una videollamada, se comparte la pantalla con esta ventana. En un ordenador, se abre con OBS o un navegador la dirección que sale en el botón de emitir."
    override val menuStreaming = listOf("MENU", "Ajustes de cámara2", "Transm. por USB")
    override val floating = "Ventana flotante"
    override val fillScreen = "Llenar la pantalla"
    override val mirror = "Espejo"
    override val soundOn = "Con sonido"
    override val soundOff = "Sin sonido"
    override val recordingSaved = "Vídeo guardado en el móvil"
    override val recordingFailed = "El vídeo no se ha grabado."
    override val open = "Abrir"
    override val cast = "Emitir en la red"
    override val castNote = "Se abre una de estas direcciones en otro equipo de la misma red, con un navegador o como fuente de navegador en OBS. Solo la ve quien tenga la dirección."
    override val castNoNetwork = "El móvil no está en una red compartida. Hay que conectarlo a un Wi-Fi o activar su zona Wi-Fi, y usar la cámara por cable."
    override val castFailed = "La emisión no ha empezado."
    override val stopCast = "Dejar de emitir"
    override val copyAddress = "Copiar"
    override val copiedAddress = "Copiada"
    override fun viewers(n: Int) = when (n) { 0 -> "Todavía no hay nadie mirando"; 1 -> "1 equipo mirando"; else -> "$n equipos mirando" }

    override val blueNone = "Bluetooth no disponible"
    override val blueNoneNote = "Este móvil no tiene Bluetooth de bajo consumo."
    override val blueAllow = "Dispositivos cercanos"
    override val blueAllowNote = "Android pide permiso para encontrar la cámara y hablar con ella por Bluetooth."
    override val blueOff = "El Bluetooth está apagado"
    override val blueOffNote = "Hay que activarlo para encontrar la cámara."
    override val blueTurnOn = "Activar"
    override val blueSearching = "Buscando la cámara"
    override val blueSearchingNote = "Con la cámara en su pantalla de emparejamiento, aparece aquí en unos segundos."
    override val blueSearchFailed = "Android ha parado la búsqueda. Suele arreglarse apagando y encendiendo el Bluetooth."
    override val blueNotFound = "La cámara no contesta por Bluetooth. Tiene que estar cerca y con su función Bluetooth activada."
    override val bluePrepare = "Cómo preparar la cámara"
    override val inCameraMenu = "En el menú de la cámara"
    override val menuBlueOn = listOf("MENU", "Red", "Ajustes Bluetooth", "Función Bluetooth", "Activar")
    override val menuBluePair = listOf("MENU", "Red", "Ajustes Bluetooth", "Emparejamiento")
    override val menuBlueRemote = listOf("MENU", "Red", "M. a dist. Bluetooth", "Activar")
    override val menuBlueSleep = listOf("MENU", "Red", "Conex. smartphone", "Conex. dur. APAG.", "Activar")
    override val menuLocation = listOf("MENU", "Red", "Ajust vínc info ubic", "Vínculo info. ubicac.", "Activar")
    override val readyToPair = "Lista para emparejar"
    override val notReadyToPair = "Falta abrir su pantalla de emparejamiento"
    override val pairing = "Emparejando"
    override val pairingNote = "Hay que aceptar en el móvil y en la pantalla de la cámara."
    override val pairFailed = "El emparejamiento no ha terminado. Hay que abrir la pantalla de emparejamiento de la cámara y repetirlo."
    override val blueConnected = "Conectada"
    override val blueWaiting = "Esperando a la cámara"
    override val wakeTitle = "Conectar sin tocar la cámara"
    override val wakeNote = "Le enciende el Wi-Fi y se conecta. Con Conex. dur. APAG. activado, funciona incluso con la cámara apagada."
    override val wakeBlocked = "No disponible mientras M. a dist. Bluetooth esté activado en la cámara."
    override val wakeCard = "Abrir la tarjeta"
    override val wakeShoot = "Disparar"
    override val waking = "Encendiendo el Wi-Fi de la cámara"
    override val wakeRefused = "La cámara no ha encendido su Wi-Fi. Conex. smartphone tiene que estar en Activar."
    override val wakeUnable = "Esta cámara no deja encender su Wi-Fi por Bluetooth. Si M. a dist. Bluetooth está activado, hay que desactivarlo."
    override val geotag = "Ubicación en las fotos"
    override val geotagNote = "El móvil le dice a la cámara dónde está, y ella lo escribe en cada foto"
    override val geotagWaiting = "Esperando a la cámara para compartir la ubicación"
    override fun geotagOn(name: String) = "Compartiendo la ubicación con $name"
    override val locating = "Buscando la posición del móvil"
    override val locationLater = "Empieza al encender la cámara"
    override val locationNeeded = "Sin permiso de ubicación, las fotos no se pueden situar en el mapa."
    override val locationOff = "El vínculo de ubicación está desactivado en la cámara."
    override val locationTaken = "Otra app ya le está mandando la ubicación a la cámara."
    override val locationRefused = "La cámara no está aceptando la ubicación."
    override val locationUnable = "La cámara no ofrece el vínculo de ubicación. M. a dist. Bluetooth tiene que estar desactivado."
    override fun locationSent(ago: Int, within: Int) = "Enviada " + (if (ago < 2) "ahora mismo" else "hace $ago s") + ", con $within m de margen"
    override val commander = "Mando a distancia"
    override val commanderNote = "Dispara, graba y hace zoom sin Wi-Fi y con muy poca batería. No hay imagen en directo."
    override val commanderOff = "Está desactivado en la cámara. Al activarlo, la app se entera sola."
    override val commanderChecking = "Preguntando a la cámara si lo permite"
    override fun commanderRefused(code: Int) = "La cámara no admite este móvil como mando, código $code. Suele arreglarse emparejándolo otra vez con M. a dist. Bluetooth ya activado."
    override val pairAgain = "Emparejar"
    override val blueChoose = "Con M. a dist. Bluetooth activado, el móvil hace de mando. Desactivado, puede poner la ubicación en las fotos y encender el Wi-Fi de la cámara. La cámara no permite las dos cosas a la vez."
    override val blueAsleep = "Apagada"
    override val blueLinked = "Conectada por Bluetooth"
    override val blueUse = "Mando y ubicación"
    override val unpairByHand = "Android no ha borrado el emparejamiento. Se puede quitar en los ajustes de Bluetooth del móvil."
    override val photoMode = "Foto"
    override val videoMode = "Vídeo"
    override fun blueButtonRefused(code: Int) = "La cámara no ha aceptado el botón, código $code. Se vuelve a conectar para saber por qué."
    override val sleepCamera = "Apagar la cámara"
    override val sleepCameraNote = "La palanca de encendido se queda en ON"
    override val sleepRefused = "Esta cámara no ha aceptado apagarse por Bluetooth."
    override fun unpair(name: String) = "Quitar $name"
    override val unpairAction = "Quitar esta cámara"
    override val unpairNote = "El móvil olvida el emparejamiento. Para volver a usarla hay que emparejarla desde el menú de la cámara."
}
