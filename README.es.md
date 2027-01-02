<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/img/hero-es-dark.webp">
  <img src="docs/img/hero-es-light.webp" alt="Tu Sony Alpha se merece una app mejor" width="100%">
</picture>

<p align="center">
  <a href="https://github.com/samilososami/AlphaReimagined/releases/latest"><b>Descargar para Android</b></a> &nbsp;·&nbsp;
  <a href="https://alphareimagined.samilososami.com/es/">Web</a> &nbsp;·&nbsp;
  <a href="https://alphareimagined.samilososami.com/es/#film-step">Ver el vídeo</a> &nbsp;·&nbsp;
  <a href="README.md">English</a>
</p>

# Alpha Reimagined

App gratuita de Android para cámaras Sony Alpha. Copia las fotos y los vídeos al móvil por cable o por Wi-Fi, y permite controlar la cámara desde él. Una alternativa a Imaging Edge Mobile y Creators’ App.

Disponible en español y en inglés, con tema claro y oscuro.

<a href="https://alphareimagined.samilososami.com/es/#film-step"><img src="docs/img/preview.webp" alt="Avance del vídeo de Alpha Reimagined" width="100%"></a>

<p align="center"><sub>Al pulsar se abre el vídeo completo, con sonido y subtítulos en español (1:24).</sub></p>

## Copiar por cable o por Wi-Fi

- **Cable:** al conectar la cámara, la tarjeta se abre sola. JPG, RAW y vídeo, también archivos de más de 4 GB.
- **Wi-Fi:** se escanea el código QR de la cámara y queda conectada. Si la conexión se corta, la copia continúa donde estaba.
- **Cada foto se comprueba mientras se copia.** Si falta una parte, la app vuelve a pedirla.
- Lo que ya está en el móvil no se copia dos veces.
- Los vídeos grabados en log tienen su propio filtro.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/img/cable-es-dark.webp">
  <img src="docs/img/cable-es-light.webp" alt="Una cámara Sony Alpha conectada por cable a un móvil que muestra sus fotos" width="100%">
</picture>

## Controlar la cámara desde el móvil

- **Control remoto:** imagen en directo, enfoque con un toque, diafragma, velocidad, ISO, vídeo, temporizador e intervalómetro.
- **Webcam:** grabación en el móvil, ventana flotante o emisión para OBS.
- **Bluetooth:** enciende el Wi-Fi de la cámara sin tocarla, añade la ubicación a las fotos y sirve de mando a distancia.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/img/remote-dark.webp">
  <img src="docs/img/remote-light.webp" alt="Un móvil controla la cámara, junto a un objetivo con el diafragma cerrado a f/8" width="100%">
</picture>

## Encontrar cualquier foto

- **Por tema:** gente, paisaje, ciudad, comida, animales y más, sin ordenar nada a mano.
- **Con palabras:** basta con escribir *montaña*, *perro* o *nieve*.
- **Ráfagas:** las tomas casi iguales aparecen juntas, con la más nítida señalada.

El reconocimiento funciona dentro del móvil. No se sube ninguna foto.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/img/search-es-dark.webp">
  <img src="docs/img/search-es-light.webp" alt="El buscador de la app, rodeado de las fotos de montaña que encuentra" width="100%">
</picture>

## Dar color al vídeo en log

- **S-Log2, S-Log3 y HLG** de cualquier cámara Sony. Se elige un vídeo de la galería y la app sabe cómo se grabó. No hace falta tener la cámara.
- **100 LUTs** en ocho paquetes que se descargan desde la app: cine, retrato, paisaje, noche, blanco y negro... También se pueden importar archivos .cube.
- **Sugerencias:** la app mira el vídeo dentro del móvil y propone los tres que mejor le quedan.
- **Los vídeos grandes** se pueden editar sobre una copia ligera. Al exportar se usa siempre el original, en su resolución.

Los LUTs son de sus [autores](luts/README.md), que los comparten con licencias abiertas.

## Dos fotos en una

- **Doble exposición**, aunque la cámara no la tenga. Ocho estilos: silueta, clásica, suma, luces, sombras, dos tintas, eco y reflejo.
- **El sujeto se recorta en el propio móvil**, para que la segunda foto lo llene.
- **Con una sola foto**, la app busca pareja entre las del móvil y enseña cómo queda cada una.

## Saber qué falta por copiar

- **Calendario:** el color de cada día indica si sus fotos están en el móvil. Con un toque se copia lo que falta.
- **Liberar la tarjeta:** elimina de la cámara lo que ya está en el móvil, tras comprobar cada copia. También los RAW que tienen su JPG.
- **Ordenar el móvil:** quita las copias repetidas y, de las fotos casi iguales, deja la más nítida. Las demás van a un .zip dentro de la app y se pueden recuperar.
- **Álbumes y actividad:** carpetas en el móvil, días con más fotos y racha más larga.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/img/calendar-es-dark.webp">
  <img src="docs/img/calendar-es-light.webp" alt="Las pantallas de actividad, calendario y liberar la tarjeta" width="100%">
</picture>

## Cámaras

| Conexión | Funciona con |
| --- | --- |
| Cable, para copiar | Cualquier Alpha |
| Wi-Fi, con JPG, RAW y vídeo | ZV-E10 y cámaras de su generación |
| Wi-Fi, solo JPG | Modelos anteriores: a6000, a6300, a7 II... |
| Control remoto, webcam y Bluetooth | Las cámaras que tengan esos modos |

Las cámaras nuevas que se emparejan con Creators’ App, como la a7 IV o la ZV-E10 II, funcionan por cable, pero no por Wi-Fi.

Probada con una ZV-E10 real, por cable y por Wi-Fi. Si una cámara no conecta, se puede enviar el registro desde Ajustes, *Enviar registro*, en una [incidencia](https://github.com/samilososami/AlphaReimagined/issues). No contiene contraseñas ni fotos.

## Instalar

1. Descargar el APK de la [última versión](https://github.com/samilososami/AlphaReimagined/releases/latest).
2. Abrirlo en el móvil y permitir la instalación.
3. Conectar la cámara.

A partir de la 1.9, las siguientes se instalan desde la propia app, en Ajustes.

Android 10 o posterior. El reconocimiento de fotos necesita un móvil de 64 bits.

## Compilar

JDK 17 o posterior, el SDK 36 de Android y el NDK 29.

```bash
./gradlew :app:assembleRelease
```

```bash
./gradlew :app:testDebugUnitTest
```

Las [notas técnicas](docs/tecnica.md) explican los protocolos, las manías de estas cámaras, la estructura del código y los renders de Blender. `tools/fakecam.py` simula una ZV-E10 por Wi-Fi, para probar sin cámara.

## Créditos

Hecha por [Sami González Kamel](https://samilososami.com) (yo) con la ayuda de Claude.

Tipografía Archivo, de Omnibus-Type (OFL 1.1); zxing-cpp y ZXing (Apache 2.0); SigLIP 2, de Google (Apache 2.0, modificado); U²-Net, de Xuebin Qin y otros (Apache 2.0); ONNX Runtime, de Microsoft (MIT), y Media3, de Google (Apache 2.0). LUTs de [sus autores](luts/README.md). Los textos completos están en [`licenses/`](licenses), y las fuentes y los datos de prueba, en las [notas técnicas](docs/tecnica.md). Fotos de ejemplo de Unsplash.

Proyecto independiente, sin relación con Sony. Sony y Alpha son marcas de Sony Group Corporation.
