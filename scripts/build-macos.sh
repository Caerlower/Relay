#!/bin/zsh
set -eu
cd "${0:A:h:h}/macos/Sources"
bundle="$PWD/../../build/Relay.app"
app="$bundle/Contents"
mkdir -p "$app/MacOS" "$app/Resources"
ssl=${OPENSSL_PREFIX:-/opt/homebrew/opt/openssl@3}
clang -O2 -I"$ssl/include" receiver.c "$ssl/lib/libssl.a" "$ssl/lib/libcrypto.a" -o "$app/MacOS/RelayLink"
obs=${OBS_CONTENTS:-/Applications/OBS.app/Contents}
mkdir -p "$app/Frameworks"
ditto "$obs/Frameworks/Syphon.framework" "$app/Frameworks/Syphon.framework"
cp "$obs/PlugIns/mac-syphon.plugin/Contents/Resources/syphon_license.txt" "$app/Resources/"
swiftc -import-objc-header SyphonBridge.h -F "$app/Frameworks" -framework Syphon -Xlinker -rpath -Xlinker '@executable_path/../Frameworks' -module-cache-path "$PWD/../../build/ModuleCache" -target arm64-apple-macos26.0 -O Relay.swift WiFiInput.swift Control.swift LiveControls.swift CameraFeed.swift Video.swift PhoneAddress.swift -o "$app/MacOS/Relay"
cp ../../android/src/main/res/drawable-nodpi/tide.jpg "$app/Resources/"
kit=${SCRCPY_DIR:?Set SCRCPY_DIR to the extracted scrcpy distribution}
mkdir -p "$app/Resources/Control"
cp "$kit"/{adb,scrcpy,scrcpy-server,LICENSE,scrcpy.png,disconnected.png} "$app/Resources/Control/"
cp ../Resources/Relay.icns "$app/Resources/"
cp "$ssl/LICENSE.txt" "$app/Resources/OpenSSL-LICENSE.txt"
cp ../Resources/Info.plist "$app/"
codesign --force --sign - "$app/MacOS/RelayLink"
codesign --force --sign - "$bundle"
codesign --verify --deep --strict "$bundle"
