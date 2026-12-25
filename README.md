# Alpha Reimagined

App Android para pasar fotos y vídeos de una Sony Alpha al móvil, por cable o por Wi-Fi.
Proyecto personal, sin relación con Sony.

## Qué cámaras

| Conexión | Cómo lo hace | Cámaras |
| --- | --- | --- |
| Cable, en Almac.masivo o Automático | Lee la tarjeta directamente (SCSI, exFAT y FAT32), solo lectura | Cualquier alpha |
| Cable, en MTP | PTP/MTP propio, con archivos de más de 4 GB | Las que tengan ese modo |
| Wi-Fi moderno | PTP/IP con la sesión de transferencia de Sony | ZV-E10 y su generación |
| Wi-Fi antiguo | DLNA. Solo entrega JPG, no el RAW | a6000, a6300, a7 II... |
| Wi-Fi con Creators' App | No disponible: exige emparejar con la app oficial | a7 IV, ZV-E10 II... Usar el cable |

### Lo que hay que saber de la ZV-E10

- **Tiene dos modos Wi-Fi con código QR.** Para explorar la tarjeta: Red, Conex. smartphone, Conexión.
  «Enviar a smartphone» solo enseña lo que has marcado en la cámara. PC remoto no enseña nada.
- **La sesión PTP normal no sirve.** Deja la cámara en control remoto y `GetStorageIDs` responde
  `StoreNotAvailable`. Hay que abrir con `SDIO_OpenSession(1, 1)`, presentarse con `SDIO_Connect` 1, 2 y 3,
  y pedir la tarjeta con `SDIO_SetContentsTransferMode(2, 1, 0)`.
- `GetPartialObject` está anunciado pero responde `InvalidObjectHandle`; para leer trozos se usa
  `SDIO_GetPartialLargeObject`.
- Sus fichas en el puerto 64321 contestan como las alphas antiguas, pero detrás no hay fotos.
- No lleva NFC.

Fuentes: guía de ayuda oficial de la ZV-E10 y los proyectos zv-e10-creators-app-patcher, alpha2go,
SonyPhotoTransfer y libgphoto2. Aquí no hay código suyo.

## Estructura

- `core/` protocolos, EXIF, cola de prioridades, filtros. Kotlin puro, con tests.
- `link/` USB, Wi-Fi, y lectura de los QR y etiquetas NFC de la cámara.
- `data/` ajustes, registro anti-duplicados, guardado en galería, caché de imágenes.
- `ui/` pantallas en Compose.
- `art/` la cámara, el móvil, el cable y el icono, modelados por código en Blender.
- `tools/fakecam.py` ZV-E10 simulada por Wi-Fi, con sus modos y sus manías, para probar sin cámara.

## Compilar

JDK 17+ y el SDK 36 de Android.

```bash
./gradlew :app:assembleRelease
```

La firma sale de `keystore.properties` y `alpha.keystore`, que no se suben al repositorio.
Guárdalos: sin ellos no podrás actualizar la app instalada sin desinstalarla.

```bash
./gradlew :app:testDebugUnitTest
```

## Renders

```bash
pip install bpy && python art/render.py renders turn 0 48 && python art/pack.py renders app/src/main
# escena del cable: fotogramas 0 a 12 y «nocable»
python art/scene.py escena 12 && python art/pack.py renders app/src/main escena
```

## Tipografía

Archivo, de Omnibus-Type, con licencia SIL Open Font License 1.1 (`licenses/Archivo-OFL.txt`).
