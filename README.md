# Alpha Reimagined

App Android para pasar fotos y vídeos de una Sony Alpha al móvil, por cable o por Wi-Fi.
Proyecto personal, sin relación con Sony.

## Qué cámaras

| Conexión | Protocolo | Cámaras |
| --- | --- | --- |
| Cable (cámara en MTP) | PTP/MTP propio sobre USB, admite archivos de más de 4 GB | Cualquier alpha con modo MTP |
| Wi-Fi moderno | PTP/IP, puerto 15740 | ZV-E10 y su generación |
| Wi-Fi antiguo | DLNA (SOAP + HTTP), puerto 64321 | a6000, a6300, a7 II... Solo entrega JPG, no el RAW |
| Wi-Fi con Creators' App | No disponible: exige emparejar con la app oficial | a7 IV, ZV-E10 II... Usar el cable |

Rarezas de Sony tenidas en cuenta: por Wi-Fi anuncia `GetPartialObject` pero responde
`InvalidObjectHandle`, así que objetivo, ISO y GPS solo se leen por cable (y se recuerdan);
los handles pueden cambiar al reconectar, así que cada archivo se identifica por nombre, tamaño y fecha.

## Estructura

- `core/` protocolos, EXIF, cola de prioridades, filtros. Kotlin puro, con tests.
- `link/` USB, Wi-Fi, y lectura de los QR y etiquetas NFC de la cámara.
- `data/` ajustes, registro anti-duplicados, guardado en galería, caché de imágenes.
- `ui/` pantallas en Compose.
- `art/` la cámara, el móvil, el cable y el icono, modelados por código en Blender.
- `tools/fakecam.py` cámara PTP/IP simulada para probar sin cámara.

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
```

## Tipografía

Archivo, de Omnibus-Type, con licencia SIL Open Font License 1.1 (`licenses/Archivo-OFL.txt`).
