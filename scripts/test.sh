#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")/../android/src"
tmp=$(mktemp -d)
trap 'rm -rf "$tmp"' EXIT
j=java/local/relay/screen
keytool -genkeypair -alias fixture -keyalg EC -groupname secp256r1 \
  -keystore "$tmp/test.p12" -storepass test-only -dname CN=Fixture -validity 1
for edition in mirror control; do
  echo "Testing $edition"
  out="$tmp/$edition"
  mkdir -p "$out"
  javac --release 17 -d "$out" "main/$j/PeerTLS.java" "$edition/$j/Invite.java" \
    "${edition}Test/$j/SecurityChecks.java"
  java -cp "$out" local.relay.screen.SecurityChecks "$tmp/test.p12"
done
javac --release 17 -d "$tmp" "main/$j/LensSettings.java" "test/$j/LensTests.java" \
  "control/$j/InputFrames.java" "controlTest/$j/InputTests.java"
java -cp "$tmp" local.relay.screen.LensTests
java -cp "$tmp" local.relay.screen.InputTests
