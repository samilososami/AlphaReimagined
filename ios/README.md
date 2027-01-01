# Alpha Reimagined for iPhone (beta)

English · [Español](README.es.md)

The iPhone version shares almost all of its code with the Android one. This is a first test build: it works on a simulated iPhone, but it has not been opened on a real one yet.

**Why it is not on the App Store.** Alpha Reimagined is an independent project with no funding, and publishing there costs 99 USD a year (around €100). For now, the free way to try it is to sign the app with your own Apple ID, following the steps below. If the project gets some [support](../README.md#support), the App Store is the next step.

## What you need

- An iPhone with iOS 16 or later.
- A Windows PC or a Mac, and a cable to connect the iPhone.
- An Apple ID. A free account is enough. A secondary one is recommended: [Sideloadly](https://sideloadly.io) asks for its password and states that it is only sent to Apple, but it is a third-party program.

## Install

1. Install [Sideloadly](https://sideloadly.io) on the computer. On Windows, also install iTunes and iCloud from Apple’s website, not from the Microsoft Store.
2. Download the `.ipa` file from [release 2.1](https://github.com/samilososami/AlphaReimagined/releases/tag/v2.1).
3. Connect the iPhone with the cable, unlock it and tap **Trust**.
4. Drag the `.ipa` file onto Sideloadly, enter the Apple ID and press **Start**.
5. On the iPhone, open **Settings, General, VPN & Device Management**, tap the Apple ID and then **Trust**.
6. Open **Settings, Privacy & Security, Developer Mode**, turn it on and restart the iPhone.
7. Open the app. When iOS asks about Photos, choose **Allow Full Access**. With limited access, photos are saved without an album and *Tidy up photos* is not available.

With a free account, the app stops opening after 7 days. To renew it, repeat step 4 with the same Apple ID. Copied photos stay in the Photos app.

## Connect the camera

- **Wi-Fi:** the app shows how to open the QR code on the camera. With a free account, iOS does not let the app join the network by itself. The app copies the password instead: choose the network that starts with DIRECT in Settings, Wi-Fi, paste the password and return to the app.
- **Cable:** iPhone 15 and later use a USB-C cable. Earlier models need a Lightning to USB adapter.

## What works so far

| | |
| --- | --- |
| Seen working on a simulated iPhone | Wi-Fi copy, gallery, calendar, photo recognition, remote shooting, LUTs and double exposure |
| Not tested on a real iPhone yet | Cable, Bluetooth and the QR scanner |
| Android only | Webcam, NFC, choosing folders, updating from the app and gathering the photos already on the phone |

Until it has been tested on a real iPhone, it is best not to delete anything from the card with the app.

## If something fails

Open an [issue](https://github.com/samilososami/AlphaReimagined/issues) with the iPhone model, the iOS version, the camera model and the log from the app’s Settings, *Share log*. It contains no passwords or photos.

If the app closes before it opens, send the report that starts with “Alpha” in **Settings, Privacy & Security, Analytics & Improvements, Analytics Data**.
