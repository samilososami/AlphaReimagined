<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/img/hero-en-dark.webp">
  <img src="docs/img/hero-en-light.webp" alt="Your Sony Alpha deserves a better app" width="100%">
</picture>

<p align="center">
  <a href="https://github.com/samilososami/AlphaReimagined/releases/latest"><b>Download for Android</b></a> &nbsp;·&nbsp;
  <a href="https://alphareimagined.samilososami.com/">Website</a> &nbsp;·&nbsp;
  <a href="https://alphareimagined.samilososami.com/#film-step">Watch the video</a> &nbsp;·&nbsp;
  <a href="README.es.md">Español</a>
</p>

# Alpha Reimagined

A free Android app for Sony Alpha cameras. It copies your photos and videos to your phone by cable or Wi-Fi, and lets you control the camera from it. An alternative to Imaging Edge Mobile and Creators’ App.

Available in English and Spanish, with light and dark themes.

<a href="https://alphareimagined.samilososami.com/#film-step"><img src="docs/img/preview.webp" alt="Preview of the Alpha Reimagined video" width="100%"></a>

<p align="center"><sub>Click to watch the full video with sound (1:24).</sub></p>

## Copy by cable or Wi-Fi

- **Cable:** plug the camera in and the card opens by itself. JPG, RAW and video, even files over 4 GB.
- **Wi-Fi:** scan the QR code on the camera and you’re connected. If the connection drops, it picks up where it left off.
- **Every photo is checked as it copies.** If part of it is missing, the app asks for it again.
- What you already have isn’t copied twice.
- Videos recorded in log have their own filter.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/img/cable-en-dark.webp">
  <img src="docs/img/cable-en-light.webp" alt="A Sony Alpha camera connected by cable to a phone that shows its photos" width="100%">
</picture>

## Control the camera from your phone

- **Remote control:** live picture, tap to focus, aperture, shutter speed, ISO, video, timer and intervalometer.
- **Webcam:** record on your phone, keep the picture in a floating window or open it in OBS.
- **Bluetooth:** turn on the camera’s Wi-Fi without touching it, add the location to your photos and use the phone as a remote.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/img/remote-dark.webp">
  <img src="docs/img/remote-light.webp" alt="A phone controlling the camera, next to a lens with the aperture closed to f/8" width="100%">
</picture>

## Find any photo

- **By subject:** people, landscapes, city, food, animals and more, sorted automatically.
- **With words:** type *mountain*, *dog* or *snow*.
- **Bursts:** near-identical shots appear together, with the sharpest one marked.

Recognition runs entirely on your phone. No photo is uploaded.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/img/search-en-dark.webp">
  <img src="docs/img/search-en-light.webp" alt="The app’s search, surrounded by the mountain photos it finds" width="100%">
</picture>

## Color your log video

- **S-Log2, S-Log3 and HLG** from any Sony camera. Pick a video from the gallery: the app knows how it was recorded. No camera needed.
- **100 LUTs** in eight packs to download from the app: cinema film, portrait, landscape, night, black and white... Your own .cube files work too.
- **A suggestion:** the app looks at the video on your phone and picks the three that suit it best.
- **Large videos** can be edited on a light copy. The export always uses the original, at full resolution.

The LUTs belong to their [authors](luts/README.md), who share them under open licences.

## Two photos in one

- **Double exposure**, even if the camera does not have it. Eight styles: silhouette, classic, additive, lights, shadows, two inks, echo and mirror.
- **The subject is cut out on the phone**, so the second photo can fill it.
- **With a single photo**, the app looks for matches among the ones on your phone and shows how each one turns out.

## Know what’s left to copy

- **Calendar:** each day’s color shows whether its photos are on your phone. One tap copies what’s missing.
- **Free up the card:** delete from the camera what’s already on your phone. Each copy is checked first. It can also remove the RAW files that have their JPG.
- **Tidy up your phone:** remove repeated copies and keep the sharpest of near-identical shots. The rest go into a .zip inside the app and can be restored.
- **Albums and activity:** folders on your phone, busiest days and longest streak.

<picture>
  <source media="(prefers-color-scheme: dark)" srcset="docs/img/calendar-en-dark.webp">
  <img src="docs/img/calendar-en-light.webp" alt="The app’s activity, calendar and free up card screens" width="100%">
</picture>

## Cameras

| Connection | Works with |
| --- | --- |
| Cable, to copy | Any Alpha |
| Wi-Fi, with JPG, RAW and video | ZV-E10 and cameras of its generation |
| Wi-Fi, JPG only | Older models: a6000, a6300, a7 II... |
| Remote control, webcam and Bluetooth | Cameras that have those modes |

Newer cameras that pair through Creators’ App, such as the a7 IV or the ZV-E10 II, work by cable but not over Wi-Fi.

Tested on a real ZV-E10, by cable and over Wi-Fi. If yours doesn’t connect, send the log from Settings, *Share log*, in an [issue](https://github.com/samilososami/AlphaReimagined/issues). It contains no passwords or photos.

## Install

1. Download the APK from the [latest release](https://github.com/samilososami/AlphaReimagined/releases/latest).
2. Open it on your phone and allow the installation.
3. Connect the camera.

From 1.9 on, later versions install from the app itself, in Settings.

Android 10 or later. Photo recognition needs a 64-bit phone.

## Build it

JDK 17 or later, the Android SDK 36 and the NDK 29.

```bash
./gradlew :app:assembleRelease
```

```bash
./gradlew :app:testDebugUnitTest
```

The [technical notes](docs/tecnica.md) (in Spanish) cover the protocols, the quirks of these cameras, the code structure and the Blender renders. `tools/fakecam.py` simulates a ZV-E10 over Wi-Fi, to test without a camera.

## Credits

Made by [Sami González Kamel](https://samilososami.com) (me) with Claude's help.

Archivo typeface by Omnibus-Type (OFL 1.1), zxing-cpp and ZXing (Apache 2.0), SigLIP 2 by Google (Apache 2.0, modified), U²-Net by Xuebin Qin et al. (Apache 2.0), ONNX Runtime by Microsoft (MIT) and Media3 by Google (Apache 2.0). LUTs by [their authors](luts/README.md). Full texts in [`licenses/`](licenses), and sources and test data in the [technical notes](docs/tecnica.md). Sample photos from Unsplash.

Independent project, not affiliated with Sony. Sony and Alpha are trademarks of Sony Group Corporation.

## Support

Alpha Reimagined is developed just by me, alongside my studies. Supporting the
project is completely optional: nothing here is paid, and nothing changes if
you don't. Every contribution goes towards hardware, time and motivation to
keep going.

- **Bitcoin (BTC):** `bc1qa8r8ll0m0e58f3ngrauh08nnzdn0alm825nc3r`
- **Litecoin (LTC):** `ltc1qtpyddqcq6vscm0gyajkgp3y2r7msdnfythzgua`
- **PayPal:** [@samilososami](https://paypal.me/samilososami)
- **Revolut:** [@samilososami](https://revolut.me/samilososami)

Only send what you can spare. Crypto transfers are final; double-check the
address before sending.
