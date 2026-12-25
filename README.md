# Alpha Reimagined

App Android para pasar fotos y vídeos de una Sony Alpha al móvil, por cable o por Wi-Fi.
Proyecto personal, sin relación con Sony. La app sale en inglés y se puede cambiar a español en sus ajustes.

## Qué cámaras

| Conexión | Cómo lo hace | Cámaras |
| --- | --- | --- |
| Cable, en Almac.masivo o Automático | Lee la tarjeta directamente (SCSI, exFAT y FAT32), solo lectura. Si la cámara no se deja, a través de Android | Cualquier alpha |
| Cable, en MTP | PTP/MTP propio, con archivos de más de 4 GB | Las que tengan ese modo |
| Wi-Fi moderno | PTP/IP con la sesión de transferencia de Sony | ZV-E10 y su generación |
| Wi-Fi antiguo | DLNA. Solo entrega JPG, no el RAW | a6000, a6300, a7 II... |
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
- **Por cable contesta a lo pequeño y se corta con lecturas grandes.** Se ha visto en una ZV-E10 real con
  órdenes de 128 KB. Se lee en órdenes de 64 KB troceadas en transferencias de 16 KB, y se baja si hace falta.
  La segunda unidad (LUN 1, 64 MB) es memoria interna con programas de Sony: no se toca.
- Sus fichas en el puerto 64321 contestan como las alphas antiguas, pero detrás no hay fotos.
- No lleva NFC.

Fuentes: guía de ayuda oficial de la ZV-E10 y los proyectos zv-e10-creators-app-patcher, alpha2go,
SonyPhotoTransfer y libgphoto2. Aquí no hay código suyo.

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
- **Series.** Tomas seguidas de la misma escena. La nitidez se mide en la vista previa grande, y solo en ellas. No mira
  caras ni ojos cerrados: la más nítida no siempre es la mejor.
- Trabaja cuando la conexión está libre y se detiene durante las descargas, con el ahorro de batería o con el móvil
  caliente. Necesita un móvil de 64 bits.

## Conexión

El icono de arriba a la derecha dice si la cámara está conectada y por dónde. Al tocarlo se abre su ficha, con
Desconectar: se despide de la cámara, suelta su red y para la descarga si la hay. Entrar en Wi-Fi enseña siempre la
pantalla de elegir; conectar sola con la última cámara es un ajuste y viene apagado.

El escáner usa zxing-cpp, que localiza un QR aunque todavía no pueda leerlo. Con eso el recuadro se engancha al código,
la cámara se acerca con el zoom y busca sola la exposición: una pantalla quemada no se lee por cerca que esté.

## Estructura

- `core/` protocolos, EXIF, cola de prioridades, filtros. Kotlin puro, con tests.
- `core/Albums.kt` álbumes, recuento por días y rachas.
- `core/Inspector.kt` examen de cada archivo mientras pasa. `core/Aim.kt` luz y zoom del escáner.
- `core/Glance.kt` temas, series, parecidas y nitidez. `data/Eye.kt` el modelo. `Curator.kt` quien va mirando.
- `core/Words.kt` todos los textos, en inglés y en español. Tono neutro, nunca en primera persona.
- `cpp/usbfs.c` lecturas USB con su código de error, desbloqueo de extremos y reinicio del puerto: la API de Java no llega.
- `link/` USB, Wi-Fi, y lectura de los QR y etiquetas NFC de la cámara.
- `data/` ajustes, registro anti-duplicados, guardado en galería, caché de imágenes.
- `ui/` pantallas en Compose.
- `art/` la cámara, el móvil y el cable, modelados por código en Blender, y el icono, dibujado con `icon.py`.
  `click.py` sintetiza los clics del anillo de calidad.
- `tools/fakecam.py` ZV-E10 simulada por Wi-Fi, con sus modos y sus manías, para probar sin cámara.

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

## Modelo de visión

SigLIP 2, de Google, con licencia Apache 2.0, modificado: solo la parte visual y a 4 bits. ONNX Runtime, de Microsoft, con
licencia MIT. Las licencias completas están en `licenses/`.
