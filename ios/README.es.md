# Alpha Reimagined para iPhone (beta)

[English](README.md) · Español

La versión de iPhone comparte casi todo el código con la de Android. Es una primera versión de prueba: funciona en un iPhone simulado, pero todavía no se ha abierto en uno real.

**Por qué no está en la App Store.** Alpha Reimagined es un proyecto independiente y sin financiación, y publicar ahí cuesta 99 USD al año (unos 100 €). Por ahora, la forma gratuita de probarla es firmar la app con el propio Apple ID, con los pasos de abajo. Si el proyecto consigue algo de [apoyo](../README.md#support), la App Store es el siguiente paso.

## Qué hace falta

- Un iPhone con iOS 16 o posterior.
- Un PC con Windows o un Mac, y un cable para conectar el iPhone.
- Un Apple ID. Basta con una cuenta gratuita. Es recomendable usar una secundaria: [Sideloadly](https://sideloadly.io) pide la contraseña e indica que solo se envía a Apple, pero es un programa de terceros.

## Instalar

1. Instalar [Sideloadly](https://sideloadly.io) en el ordenador. En Windows, instalar también iTunes y iCloud desde la web de Apple, no desde la Microsoft Store.
2. Descargar el archivo `.ipa` de la [versión 2.1](https://github.com/samilososami/AlphaReimagined/releases/tag/v2.1).
3. Conectar el iPhone con el cable, desbloquearlo y pulsar **Confiar**.
4. Arrastrar el archivo `.ipa` a Sideloadly, escribir el Apple ID y pulsar **Start**.
5. En el iPhone, abrir **Ajustes, General, VPN y gestión de dispositivos**, tocar el Apple ID y después **Confiar**.
6. Abrir **Ajustes, Privacidad y seguridad, Modo de desarrollador**, activarlo y reiniciar el iPhone.
7. Abrir la app. Cuando iOS pregunte por Fotos, elegir **Permitir acceso total**. Con acceso limitado, las fotos se guardan sin álbum y *Ordenar las fotos* no está disponible.

Con una cuenta gratuita, la app deja de abrirse a los 7 días. Para renovarla, se repite el paso 4 con el mismo Apple ID. Las fotos copiadas siguen en la app Fotos.

## Conectar la cámara

- **Wi-Fi:** la app enseña cómo abrir el código QR en la cámara. Con una cuenta gratuita, iOS no deja que la app se una sola a la red. En su lugar copia la contraseña: hay que elegir la red que empieza por DIRECT en Ajustes, Wi-Fi, pegar la contraseña y volver a la app.
- **Cable:** los iPhone 15 y posteriores usan un cable USB-C. Los anteriores necesitan un adaptador de Lightning a USB.

## Qué funciona por ahora

| | |
| --- | --- |
| Visto funcionar en un iPhone simulado | Copia por Wi-Fi, galería, calendario, reconocimiento de fotos, disparo remoto, LUTs y doble exposición |
| Sin probar todavía en un iPhone real | Cable, Bluetooth y escáner de QR |
| Solo en Android | Webcam, NFC, elegir carpetas, actualizar desde la app y reunir las fotos que ya están en el móvil |

Hasta que se haya probado en un iPhone real, es mejor no borrar nada de la tarjeta desde la app.

## Si algo falla

Abrir una [incidencia](https://github.com/samilososami/AlphaReimagined/issues) con el modelo de iPhone, la versión de iOS, el modelo de cámara y el registro de los ajustes de la app, *Enviar registro*. No contiene contraseñas ni fotos.

Si la app se cierra antes de abrirse, enviar el informe que empieza por «Alpha» en **Ajustes, Privacidad y seguridad, Análisis y mejoras, Datos de análisis**.
