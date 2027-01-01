# Notas técnicas

Cómo funciona Alpha Reimagined por dentro: protocolos, manías de las cámaras, estructura del código y renders.
La presentación está en el [README](../README.es.md).

## Qué cámaras

| Conexión | Cómo lo hace | Cámaras |
| --- | --- | --- |
| Cable, en Almac.masivo o Automático | Lee la tarjeta directamente (SCSI, exFAT y FAT32). Solo escribe para borrar, si se le pide. Si la cámara no se deja, a través de Android | Cualquier alpha |
| Cable, en MTP | PTP/MTP propio, con archivos de más de 4 GB | Las que tengan ese modo |
| Wi-Fi moderno | PTP/IP con la sesión de transferencia de Sony | ZV-E10 y su generación |
| Wi-Fi antiguo | DLNA. Solo entrega JPG, no el RAW | a6000, a6300, a7 II... |
| Cable, en PC remoto | Control remoto: PTP con las órdenes de Sony | Las que tengan ese modo |
| Cable, en Transm. por USB | Vídeo y sonido como una webcam (UVC) | ZV-E10 y las que tengan ese menú |
| Bluetooth | Mando, ubicación, apagarla y encenderle el Wi-Fi | ZV-E10 y las que lo admitan |
| Wi-Fi con Creators' App | No disponible: exige emparejar con la app oficial | a7 IV, ZV-E10 II... Usar el cable |

### Lo que hay que saber de la ZV-E10

Probada con una de verdad, por cable y por Wi-Fi.

- **Tiene dos modos Wi-Fi con código QR.** Para explorar la tarjeta: Red, Conex. smartphone, Conexión.
  «Enviar a smartphone» solo enseña lo que has marcado en la cámara. PC remoto no enseña nada.
- **La sesión PTP normal no basta.** Suele dejar la cámara en control remoto y `GetStorageIDs` responde
  `StoreNotAvailable`. Se prueba después de la de Sony, porque hay cuerpos y menús en los que es la única
  que funciona. La de Sony se abre con `SDIO_OpenSession(1, 1)`, presentarse con `SDIO_Connect` 1, 2 y 3,
  y pedir la tarjeta con `SDIO_SetContentsTransferMode(2, 1, 0)`.
- `GetPartialObject` está anunciado pero responde `InvalidObjectHandle`; para leer trozos se usa
  `SDIO_GetPartialLargeObject`. **No basta con contar los bytes que llegan**: en una ZV-E10 real las vistas
  previas llegaban con el tamaño bueno y cortadas. Lo más probable es que rellene lo que no ha leído, así que solo cuentan
  los bytes que declara en el primer parámetro de la respuesta. Se lee en
  bloques que no cruzan múltiplos de 128 KB, y los archivos en bloques de 3 MB desde posiciones redondas, como la app
  oficial.
- Por cable la miniatura sale del EXIF, sin girar y con barras negras. Por Wi-Fi, Sony la manda ya de pie.
- **Por cable contesta a lo pequeño y se cortó con lecturas grandes.** Se vio en una ZV-E10 real con órdenes de
  128 KB, sin saber si el límite era de la cámara o de la memoria del móvil. Se empieza en órdenes de 64 KB y, si van
  bien, se prueba con el doble hasta 1 MB, con poca paciencia y apuntándolo antes: si falla una vez, no se repite.
  La segunda unidad (LUN 1, 64 MB) es memoria interna con programas de Sony: no se toca.
- Sus fichas en el puerto 64321 contestan como las alphas antiguas, pero detrás no hay fotos.
- No lleva NFC.

Fuentes: guía de ayuda oficial de la ZV-E10 y los proyectos zv-e10-creators-app-patcher, alpha2go,
SonyPhotoTransfer y libgphoto2. Para el control remoto y el Bluetooth, además, CameraSync, SonyGpsApp, sony-ble-remote,
freemote, alpha-fairy, sony-camera-android y sony-alpha-webcam. Aquí no hay código suyo; los volcados de
`app/src/test/resources/sony` son de alpha2go (Apache 2.0) y sony-alpha-webcam (MIT).

## Disparar desde el móvil

La imagen en directo, los ajustes en el mismo anillo que el resto de la app y el disparador de la ZV-E10, con su palanca
W/T. Se enfoca tocando, hay temporizador e intervalómetro, graba vídeo y cada foto puede copiarse al móvil al momento.

El disparador tiene dos tiempos. Un toque hace la foto; mantenerlo enfoca y se queda así, y deslizar hacia arriba aprieta
del todo. Sobre la imagen se ve dónde enfoca: son los recuadros que la propia cámara manda junto a cada fotograma y, si no
los manda, los de la zona que tenga puesta. En el mando Bluetooth, sin imagen, lo dice el botón.

El resto de ajustes van en un dial de dos coronas, como el de encima de la cámara: la de dentro elige el ajuste y la de
fuera, su valor. Deja la imagen a la vista, para ver el efecto mientras se gira. También está en la webcam por Wi-Fi.

- **La tarjeta y el control remoto son sesiones distintas.** Por Wi-Fi se pasa de una a otra sin soltar la red. Por cable
  manda el modo en el que esté la cámara: PC remoto para manejarla, Almac.masivo para copiar.
- La cámara describe sus propios ajustes (`0x9209`): solo se le mandan valores que ella ha ofrecido. En los cuerpos que no
  aceptan un valor concreto se va paso a paso. Todo botón que se pulsa se suelta, aunque se corte a mitad.
- Cada disparo deja una copia en la memoria de la cámara que hay que recoger, o deja de disparar.

## Webcam

A pantalla completa, sin nada encima: se graba en el móvil, se deja en una ventana flotante o se emite en la red local
para abrirla en OBS o en un navegador. Por cable, hasta 720p a 30 fotogramas con el sonido de la cámara; por Wi-Fi, su
imagen en directo con el micrófono del móvil.

Android no deja que una app haga de cámara para las demás: ni WhatsApp ni Instagram pueden elegirla. Lo más parecido es
compartir la pantalla con la ventana.

## Bluetooth

- **Conectar sin tocar la cámara.** Le enciende el Wi-Fi, lee su red y su contraseña y se conecta. Con «Conex. dur. APAG.»
  activado, también con la cámara apagada.
- **Ubicación en las fotos.** El móvil le dice dónde está cada cinco segundos y ella lo escribe en el EXIF.
- **Mando a distancia** sin Wi-Fi, y **apagarla**. El mando y la ubicación no funcionan a la vez: es así en la cámara.

Con la app abierta el enlace se mantiene solo, y el icono de arriba lo dice. Lo que cuesta averiguar de estas cámaras:

- Deciden si admiten el mando **al conectar**. Si se activa en el menú con el móvil ya enlazado, siguen rechazando los
  botones hasta que se vuelve a entrar. La app lo prueba nada más conectar, soltando un disparador que nadie ha apretado,
  y si dice que no, corta y entra otra vez.
- Al emparejar o al activar el mando ofrecen otra lista de servicios, y Android guarda la antigua. Hay que pedirla de cero
  en cada conexión.
- El primer byte de una orden cuenta los que la siguen. La de apagar que circula, `03 08 13`, está incompleta: le falta un
  cero. Es una deducción por el formato, sin comprobar aún en todos los cuerpos.
- Conectarse a una cámara apagada con «Conex. dur. APAG.» la despierta. Antes se mira su anuncio, que dice si está
  encendida.

`BondTest` lo repite con una cámara simulada que tiene esas mismas manías.

## Liberar la tarjeta

Se borra lo seleccionado, un día, un álbum, lo que ya está copiado o las casi iguales menos la más nítida de cada serie.

- El botón es la propia tarjeta, llena hasta donde llega lo que ya está en el móvil, y dice cuánto se libera.
- De entrada solo borra lo que tiene copia en el móvil, y antes la comprueba: que existe, que mide lo que debe y que se
  abre entera. Avisa de lo que se perdería y de las copias comprimidas. El botón hay que mantenerlo pulsado.
- Por cable escribe lo mínimo en la tarjeta: primero quita la ficha y después libera el sitio, y relee cada sector. Si se
  tira del cable a mitad, como mucho queda espacio sin recuperar. `EraseTest` lo comprueba con `fsck` y cortando en cada
  escritura; las tarjetas de prueba las hace `tools/cards.sh`.
- Por Wi-Fi depende de que la cámara lo admita. Si no, lo dice.

## Reunir lo que ya había

En Ajustes, busca por todo el móvil las fotos hechas con una cámara Sony, por su EXIF y no por el nombre, y las lleva a la
carpeta de la app. Cuentan como descargadas. Lo repetido se queda donde está.

## Calendario y álbumes

- **Calendario** por días, meses y años. Naranja, todo en el móvil; gris, una parte; blanco, nada. Tocar abre, mantener
  selecciona y arrastrar amplía. Sincronizar descarga solo lo que falta.
- **Actividad**: mapa de calor, día y mes más activos, racha más larga y horas a las que se dispara.
- **Álbumes**: de días enteros (entran también las fotos que se hagan después) o de fotos sueltas. Cada uno es una
  subcarpeta de la de la app. Al renombrar o eliminar un álbum las copias se mueven, nunca se borran.

## Fotos enteras, siempre

Cada archivo se inspecciona mientras se copia: la vista previa que lleva dentro tiene que acabar donde dice, y no puede
haber un tramo largo de relleno. Si algo no cuadra se vuelve a pedir entero de una vez, y solo se acepta si pasa el examen
o si llega idéntico dos veces. Las copias guardadas con versiones anteriores se repasan una vez al abrir la app; las
incompletas figuran como no descargadas y se sustituyen al bajarlas otra vez.

## Compresión

Un anillo en Ajustes elige la calidad de los JPG. En «Original» se guarda el archivo de la cámara byte a byte. En los
demás niveles se comprime después de comprobarlo, conservando el EXIF. RAW y vídeo no se tocan nunca.

## Reconocimiento de fotos

La app mira las fotos de la tarjeta dentro del móvil: las agrupa por tema, junta las que son casi iguales, marca la más
nítida de cada serie y encuentra parecidas a una dada. No usa la red y no sale nada del teléfono. Se apaga en Ajustes.

- **Modelo.** La mitad visual de [SigLIP 2](https://huggingface.co/google/siglip2-base-patch32-256), de Google, comprimida
  a 4 bits: 58 MB dentro del APK, ejecutados con ONNX Runtime. `tools/vision.py` lo descarga, lo comprime y calcula las
  frases que describen cada tema. Si cambian las frases o el modelo, basta con volver a ejecutarlo.
- **Le basta la miniatura.** De cada foto se guarda una huella de 768 números. Se calcula con la miniatura de 160 px que
  da la cámara, una sola vez, y sirve igual por cable que por Wi-Fi.
- **Acierto.** Con 200 fotos etiquetadas a mano, vistas en miniatura, agrupa 175 y acierta en el 94 %. Las dudosas van a
  «Sin tema claro».
- **Buscar con palabras.** Más de trescientas cosas, en inglés y en español (`tools/words.tsv`), ya convertidas en huellas:
  ocupan 0,3 MB, y así no hace falta llevar en la app la mitad que entiende texto, que pesa mil veces más. Con mil fotos de
  COCO vistas en miniatura, casi 4 de cada 5 de las cinco primeras son lo que se pide. Falla con cosas pequeñas: un
  cuchillo, un bolso.
- **Aprende.** Si el tema de una foto está mal, se corrige en el visor y las que se le parecen mucho cambian con ella.
- **Series.** Tomas seguidas de la misma escena. La nitidez se mide en la vista previa grande, y solo en ellas. No mira
  caras ni ojos cerrados: la más nítida no siempre es la mejor.
- Trabaja cuando la conexión está libre y se detiene durante las descargas, con el ahorro de batería o con el móvil
  caliente. Necesita un móvil de 64 bits.

## Vídeo en log

Se elige un vídeo de la galería, se le prueban LUTs y se exporta. No hace falta ninguna cámara.

- **Con qué curva se grabó.** Sony lo escribe dos veces: en los datos de cada fotograma (SMPTE RDD 18, etiqueta `0x3210`), que
  empiezan justo detrás de la cabecera del vídeo, y en un texto XML al final (`CaptureGammaEquation`). Basta con leer unos KB,
  también por cable y por Wi-Fi: de ahí sale el filtro «Log» de la tarjeta. Comprobado con archivos de una A7S, una A7S II y una
  A7S III. Si el vídeo ha pasado por otra app y ya no lo dice, se deduce de la imagen, y siempre se puede cambiar a mano.
- **Rango completo.** Estas cámaras graban el log usando los 256 (o 1024) valores, no solo el tramo legal. Tratarlo como un vídeo
  corriente estropea los negros. Si la gráfica lo permite (`GL_EXT_YUV_target`), la app recibe el vídeo sin convertir y hace ella
  las cuentas, con sus 10 bits si los trae. Si no, compara el primer fotograma con lo que da el lector: hay gráficas que lo estiran como si
  fuera un vídeo corriente, y entonces lo deshace.
- **El revelado** (`core/Tone.kt`). De la señal a la luz de la escena con las curvas que publica Sony, y de ahí a Rec.709 con una curva
  en S de hombro largo. Los LUTs de película entran por S-Log3 / S-Gamut3.Cine; los demás, por la imagen ya revelada. Así valen todos
  para S-Log2, S-Log3 y HLG. `film/Shades.kt` hace las mismas cuentas en la gráfica, y `FilmTest` comprueba que dan lo mismo.
- **Los LUTs** (`luts/`, `tools/luts.py`). Cien, de ocho autores que permiten repartirlos. Se han dejado fuera los que no lo permiten,
  aunque sean gratis, y una colección con licencia abierta cuyos nombres coinciden con los que trae Photoshop. En la app va una
  versión diminuta de cada uno (17 puntos por lado): con ella se enseñan sobre una foto propia antes de descargarlos.
- **Sugerir** (`Colorist.kt`, `tools/taste.py`). El modelo que reconoce las fotos mira nueve fotogramas, y unas frases dicen qué hay. Se
  prueban de verdad los 38 LUTs que más encajan y puntúa cada resultado una capa de 3 KB entrenada con fotos retocadas a mano
  (MMArt-Bench, Apache 2.0). Con fotos que no había visto, prefiere el color del retocador al de un LUT al azar el 84 % de las veces,
  y lo pone el primero de nueve el 55 %; a ciegas sería el 11 %.
- **Copia ligera.** Un vídeo grande se puede editar sobre una copia a 720p con la señal sin revelar. Se exporta siempre desde el original.
- **Exportar** (`film/Press.kt`). Misma resolución, mismos fotogramas y mismo giro, en HEVC o en H.264. El sonido de Sony va sin comprimir y pasa a AAC.
  Conserva la fecha y el lugar del original.
- **Lo que no puede.** El 4:2:2 de 10 bits depende del móvil: si no trae quien lo lea, la app lo dice al abrirlo.

## Doble exposición

Dos fotos del móvil en una, sin cámara. La mezcla es Kotlin puro (`core/Twice.kt`), por franjas y en varios hilos (`data/Darkroom.kt`): la
vista previa y la foto entera pasan por las mismas cuentas, así que lo que se ve es lo que se guarda.

- **Los estilos.** Clásica, suma, luces y sombras son los cuatro modos de las cámaras que traen exposición múltiple, y se calculan en luz
  lineal, como en el sensor. Silueta, dos tintas, eco y reflejo son del laboratorio.
- **El recorte** (`data/Scissors.kt`). [U²-Net](https://github.com/xuebinqin/U-2-Net) en su versión pequeña, de 4,6 MB. Da una máscara de
  320 puntos, y un filtro guiado la ciñe a los bordes de la foto. Los recortes buenos dudan en menos de la mitad de lo que ocupan y los malos en
  casi todo: con eso se decide si es de fiar. Si no lo es, como en un primerísimo plano, la silueta se hace por la luz.
- **Las propuestas** (`core/Pairing.kt`) son reglas: si hay un sujeto recortable, dónde hay blancos que dejen pasar a la otra foto y dónde negros en los
  que se vean sus luces.
- **Buscar pareja.** Usa lo que ya se sabe de reconocer y de ordenar las fotos. A un sujeto le busca un sitio, y a un sitio, un sujeto.

## Ordenar las fotos del móvil

Lo que se mira de cada archivo (datos, huella, nitidez y resumen del contenido) se guarda, y mientras no cambie no se vuelve a abrir. También se
apunta con qué fotos de cada serie se decidió quedarse: esa serie solo vuelve a salir si entra una nueva.

## Conexión

El icono de arriba a la derecha dice si la cámara está conectada y por dónde. Al tocarlo se abre su ficha, con
Desconectar: se despide de la cámara, suelta su red y para la descarga si la hay. Entrar en Wi-Fi enseña siempre la
pantalla de elegir; conectar sola con la última cámara es un ajuste y viene apagado.

El escáner usa zxing-cpp, que localiza un QR aunque todavía no pueda leerlo. Con eso el recuadro se engancha al código,
la cámara se acerca con el zoom y busca sola la exposición: una pantalla quemada no se lee por cerca que esté.

## Estructura

- `core/` protocolos, EXIF, cola de prioridades, filtros. Kotlin puro, con tests.
- `core/Remote.kt` manejar la cámara, `core/Panel.kt` sus ajustes, `core/Sights.kt` los recuadros de enfoque, `core/Uvc.kt` el vídeo por USB, `core/Broadcast.kt` la
  emisión, `core/Blue.kt` los mensajes de Bluetooth, `core/Pump.kt` leer y escribir a la vez.
- `Studio.kt`, `Webcam.kt`, `Bond.kt`, `Sweeper.kt` y `Gatherer.kt`: disparar, webcam, Bluetooth, liberar y reunir.
- `core/Albums.kt` álbumes, recuento por días y rachas.
- `core/Inspector.kt` examen de cada archivo mientras pasa. `core/Aim.kt` luz y zoom del escáner.
- `core/Glance.kt` temas, series, parecidas y nitidez. `core/Lexicon.kt` la búsqueda con palabras. `data/Eye.kt` el modelo. `Curator.kt` quien va mirando.
- `core/Tone.kt` curvas y revelado, `core/Cube.kt` LUTs, `core/Rushes.kt` con qué curva se grabó, `core/Taste.kt` el criterio para sugerir. `film/` abrir,
  ver y exportar vídeo. `Lab.kt` la mesa de color y `data/Looks.kt` los paquetes. `Twofold.kt` la doble exposición.
- `core/Words*.kt` todos los textos, en inglés y en español. Tono neutro, nunca en primera persona.
- `cpp/usbfs.c` lecturas USB con su código de error, lecturas largas y vídeo isócrono, desbloqueo de extremos y reinicio del
  puerto: la API de Java no llega.
- `link/` USB, Wi-Fi, y lectura de los QR y etiquetas NFC de la cámara.
- `data/` ajustes, registro anti-duplicados, guardado en galería, caché de imágenes.
- `ui/` pantallas en Compose.
- `art/` la cámara, el móvil y el cable, modelados por código en Blender, y el icono, dibujado con `icon.py`.
  `click.py` sintetiza los clics del anillo de calidad.
- `web/` la página de la app, sin dependencias ni compilación: `index.html` en inglés y `es/` en español. Vercel la publica al
  subir cambios a `main`.
- `tools/fakecam.py` ZV-E10 simulada por Wi-Fi, con sus modos y sus manías, que también se deja manejar. Para probar sin
  cámara.

## Compilar

JDK 17+, el SDK 36 de Android y el NDK 29 (Gradle lo descarga solo si las licencias están aceptadas).

```bash
./gradlew :app:assembleRelease
```

La firma sale de `keystore.properties` y `alpha.keystore`, que no se suben al repositorio.
Guárdalos: sin ellos no podrás actualizar la app instalada sin desinstalarla.

```bash
./gradlew :app:testDebugUnitTest
```

## Cuando algo no conecta

Ajustes, Aplicación, Share log (Enviar registro). Guarda las últimas conexiones aunque la app se cierre, con lo que
contestó la cámara y el error exacto del puerto USB. No lleva contraseñas ni fotos.

## Renders

```bash
pip install bpy
python art/render.py piezas front && python art/render.py piezas phone
# escena del cable: fotogramas 0 a 12 y «nocable»
python art/scene.py escena 12
# recorridos entre pantallas: 32 hacia la trasera, 24 hacia la mesa (el último ya es la escena del cable)
python art/moves.py recorridos plan 32
python art/moves.py recorridos wifi 0 32 1440 44 && python art/moves.py recorridos wifi 31 32 1440 44
python art/moves.py recorridos wifi 1-30 32 760 28 && python art/moves.py recorridos cable 1-22 24 760 28
python art/pack.py piezas app/src/main escena recorridos
```

Con un rango, la cámara se construye una vez. Blender se cuelga a veces a mitad: basta con repetir la orden, los
fotogramas ya hechos se saltan.

## Tipografía

Archivo, de Omnibus-Type, con licencia SIL Open Font License 1.1 (`licenses/Archivo-OFL.txt`).

## Lector de códigos

[zxing-cpp](https://github.com/zxing-cpp/zxing-cpp) y ZXing, con licencia Apache 2.0.

## Datos de prueba

`prints.bin.gz` son huellas de 283 fotos de [COCO](https://cocodataset.org), con sus etiquetas (CC BY 4.0); las fotos no están.
Los volcados de `sony/` vienen de alpha2go (Apache 2.0) y sony-alpha-webcam (MIT, `licenses/sony-alpha-webcam-MIT.txt`).

## Modelo de visión

SigLIP 2, de Google, con licencia Apache 2.0, modificado: solo la parte visual y a 4 bits. ONNX Runtime, de Microsoft, con
licencia MIT. U²-Net, de Xuebin Qin y otros, con licencia Apache 2.0, sin cambios. Las licencias completas están en `licenses/`. Las de los LUTs, dentro de cada paquete.

## La versión de iPhone

Está en `ios/`. No es otra app: compila **los mismos archivos** de `app/src/main/java`, con Kotlin/Native y Compose Multiplatform.

- `compartido.txt` dice qué archivos de Android entran y cuáles no. Gradle los copia a `build/espejo` antes de compilar y por el camino hace tres cosas: mete en un cerrojo las funciones con `@Synchronized` (en Kotlin/Native no existe), cambia «Android» por «iOS» en los textos y pide el modo USB MTP en vez de Mass Storage.
- `src/iosMain/kotlin/java`, `android` y `androidx` son la capa que imita a Java y a Android con piezas de Apple: archivos y sockets POSIX, zlib, `NSURLSession`, hilos, fechas, SQLite, `Bitmap` y `Matrix` sobre Skia, ImageIO para abrir fotos, los selectores de iOS detrás de `rememberLauncherForActivityResult`… Solo está lo que la app usa.
- `src/iosMain/kotlin/app` son las clases que en iPhone se hacen de otra manera, con el mismo nombre y la misma forma que en Android: `Saver` (fototeca y álbumes), `Stock`, `BlueLink` (CoreBluetooth), `UsbLink` (ImageCaptureCore), `WifiLink`, `Paper`, el vídeo (AVFoundation) y el lector de QR.
- `Here` dice qué deja hacer cada sistema. Lo que no se puede, no se enseña.
- El color del vídeo se calcula con las cuentas de Kotlin de siempre y se pasa a un cubo de 64 puntos por lado (`bake`), que aplica CoreImage. No hay sombreadores nuevos.
- La ia es la misma: los mismos modelos y la misma versión de ONNX Runtime, que `onnx.sh` saca del paquete oficial de Microsoft comprobando su huella.
- `kit/` es la única puerta a Swift. Si se expone la app entera, Swift no puede ni leer la cabecera.

Diferencias con Android: no hay webcam por cable (un iPhone no la admite), ni NFC, ni carpetas, ni actualizaciones desde la app. La tarjeta se lee por PTP y no como disco. Para unirse al Wi-Fi de la cámara sin salir de la app hace falta un permiso que Apple solo da a las cuentas de pago; sin él, la contraseña se deja copiada y se une a mano.

### Compilar y probar

Con un Mac, `xcodegen` y Xcode: `ios/onnx.sh`, `cd ios && xcodegen` y abrir `Alpha.xcodeproj`. Desde Linux se puede comprobar que compila contra los frameworks de Apple, pero no enlazar:

```bash
cd ios && ./gradlew :kit:compileKotlinIosArm64
```

`.github/workflows/ios.yml` hace el resto en un Mac de GitHub con cada subida a `main` o `ios` que toque la app: construye la app, arranca un iPhone simulado con `tools/fakecam.py` al otro lado, la recorre con `pruebas/Paseo.swift` y guarda una captura de cada paso. En paralelo, `CapaTest` compara la capa con lo que contesta Java de verdad. Con `[ipa]` en el mensaje del commit sale además la app para un iPhone real, sin firmar.

El simulador no tiene Bluetooth, USB ni cámara: esas partes están escritas contra los frameworks de Apple, pero **no se han probado con un iPhone de verdad**.
