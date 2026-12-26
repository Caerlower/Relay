<p align="center"><img src="android/src/main/res/drawable-nodpi/relay.png" width="96" alt="Relay app icon"></p>

# Relay

Mirror an Android screen on your Mac or use the phone as a wireless camera. Relay sends video over your local Wi-Fi network using TLS 1.3. No Relay account or cloud relay is required.

**Start with Mirror.** It supports screen sharing and camera streaming without requesting Android Accessibility. This repository contains source code. Follow the [build guide](docs/build.md) to create the apps.

## What works where

| Mode | Android edition | What you can do |
| --- | --- | --- |
| Mirror | Mirror or Control | Share one app or the whole screen at 720p or 1080p |
| Camera | Mirror or Control | Send clean video to OBS at 1080p or 4K on supported phones |
| Wireless Control | Control only | Tap, swipe, navigate and type using the Mac |

**Wireless Control is experimental.** It requires Android Accessibility and per-session screen sharing approval. Play Protect blocked installation of the Control build on a test Pixel. Keep protection enabled. End-to-end control on that device remains unverified.

## Connect your phone

Use an Apple silicon Mac running macOS 26 or later and a phone running Android 14 or later.

1. Connect both devices to the same trusted private Wi-Fi network.
2. Open Relay on the Mac and choose **Mirror** or **Camera**.
3. In Relay on Android, scan the QR code on your Mac. Check the destination and approve sharing.
4. Enter the digits shown on the phone into the Mac app and connect. For mirroring, leave the Relay setup screen to see the app you want to share.

To finish, stop sharing on either device. If the code expires, generate a new one. If the devices cannot connect, check whether guest Wi-Fi isolates clients. Relay currently uses the Mac’s `en0` interface and private IPv4 addresses.

### Use the camera in another app

In OBS, add **Sources → + → Syphon Client** and select **Relay Camera**. Click **Start Virtual Camera**, then select **OBS Virtual Camera** in your calling app. Keep Relay and OBS open. Video quality depends on the phone, encoder, network and receiving app.

## Privacy and permissions

- The QR code contains a temporary secret and certificate fingerprint. Keep it private. The Mac connects to a temporary phone listener on the local subnet.
- Camera access supports QR scanning and webcam mode. Android asks separately for screen capture. Protected screens may appear black.
- The Control edition can issue gestures and type across apps during an approved session. Accessibility permission persists until revoked in Android settings. Keep the phone unlocked during use.
- The Mac also offers optional wired and debugging tools. Normal Mirror and Camera sessions require neither Bluetooth nor developer settings.

## Repository layout

| Path | Contents |
| --- | --- |
| [macos](macos) | SwiftUI app, video decoder, Syphon integration and C transport |
| [android/src/main](android/src/main) | Shared camera, certificate checks and visual assets |
| [android/src/mirror](android/src/mirror) | Mirror edition and its Android manifest |
| [android/src/control](android/src/control) | Experimental control edition and Accessibility service |
| [scripts](scripts) | Build and test entry points |
| [docs](docs) | Dependency setup and verification |

Run `scripts/test.sh` with JDK 17 to check both editions. When reporting a bug, include the mode, phone model, OS versions and exact error. Remove pairing codes, addresses and private screen content first.
