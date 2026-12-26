# Building Relay

Run commands from the repository root. Use absolute paths for dependency overrides. Generated files stay under `build/`. Signing keys and third-party binaries are excluded from Git.

## Android

Install JDK 17, Android SDK Platform 37, SDK Build Tools 36.0.0 and zip. Supply [ZXing Core 3.5.3](https://central.sonatype.com/artifact/com.google.zxing/core/3.5.3) locally.

```sh
export ANDROID_HOME="$HOME/Library/Android/sdk"
export ZXING_JAR="$HOME/Downloads/core-3.5.3.jar"
scripts/test.sh
scripts/build-android.sh mirror
scripts/build-android.sh control
```

If the SDK directory uses a version suffix, set `ANDROID_JAR` to the full path of its android.jar. Set `BUILD_TOOLS` to override the build tools directory.

Each build compiles the shared sources in `android/src/main` and one edition. The outputs are unsigned. Use your own Android signing key for local testing. Keep the keystore outside the checkout.

```sh
bt="${BUILD_TOOLS:-$ANDROID_HOME/build-tools/36.0.0}"
"$bt/apksigner" sign --ks "$HOME/.android/relay.jks" \
  --out build/Relay-mirror.apk build/Relay-mirror-unsigned.apk
"$bt/apksigner" verify --verbose build/Relay-mirror.apk
```

The two editions share an application ID. Android requires compatible version codes and the same signing identity for an in-place update. Never disable Play Protect to install a build.

## macOS

Use Apple silicon, macOS 26 and Xcode 26 command line tools with the macOS 26 SDK. The current build bundles the following components even if you only plan to mirror.

- OpenSSL 3 with static libraries under `/opt/homebrew/opt/openssl@3`. Override with `OPENSSL_PREFIX`.
- OBS Studio in `/Applications/OBS.app`. Relay uses its Syphon framework and license file. Override `OBS_CONTENTS` with the full path to the app’s Contents directory.
- The extracted scrcpy 5.2 macOS arm64 distribution including adb, scrcpy-server, icons and license.

```sh
export SCRCPY_DIR="$HOME/Downloads/scrcpy-macos-aarch64-v5.2"
scripts/build-macos.sh
open build/Relay.app
```

The app uses local ad hoc signing. Distribution signing and notarization are separate steps. Check the licenses for bundled dependencies before distributing any binaries.

## Verification

The JVM suite runs without Android hardware. It checks QR validation, expiry, certificate matching, camera settings and input frames. It cannot verify OS permissions, real video latency or device compatibility.

For a device smoke test, connect both devices to the same private Wi-Fi. Test Mirror first. Stop on Android and confirm the Mac stops displaying video. Repeat with Camera and verify that OBS receives clean video. For a permitted Control installation, verify that input stops after sharing ends and that ordinary Mirror sessions cannot accept control commands.
