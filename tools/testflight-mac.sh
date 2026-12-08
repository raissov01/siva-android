#!/usr/bin/env bash
# Archive the SIVA iOS app (Release, automatic signing) and upload it to App Store Connect / TestFlight, on a Mac.
# Required env: ASC_KEY_ID, ASC_ISSUER_ID, ASC_KEY_PATH (the AuthKey_XXXX.p8 file), APPLE_TEAM_ID, BUILD_NUMBER.
# Optional: OUT (default ./build/testflight). The key is never printed or copied.
set -euo pipefail
for v in ASC_KEY_ID ASC_ISSUER_ID ASC_KEY_PATH APPLE_TEAM_ID BUILD_NUMBER; do
  [ -n "${!v:-}" ] || { echo "missing env var: $v" >&2; exit 2; }
done
[ -f "$ASC_KEY_PATH" ] || { echo "ASC_KEY_PATH is not a file" >&2; exit 2; }
case "$BUILD_NUMBER" in ''|*[!0-9]*) echo "BUILD_NUMBER must be an integer" >&2; exit 2;; esac
cd "$(dirname "$0")/.."
OUT="${OUT:-./build/testflight}"
mkdir -p "$OUT"
OUT="$(cd "$OUT" && pwd)"
# the Kotlin/Native Release link needs more than the 2 GB gradle.properties heap
export GRADLE_OPTS="${GRADLE_OPTS:--Dorg.gradle.jvmargs=-Xmx5g -XX:MaxMetaspaceSize=1g -Dfile.encoding=UTF-8}"
AUTH=(-allowProvisioningUpdates -authenticationKeyPath "$ASC_KEY_PATH" -authenticationKeyID "$ASC_KEY_ID" -authenticationKeyIssuerID "$ASC_ISSUER_ID")

cat > "$OUT/ExportOptions.plist" <<PLIST
<?xml version="1.0" encoding="UTF-8"?>
<!DOCTYPE plist PUBLIC "-//Apple//DTD PLIST 1.0//EN" "http://www.apple.com/DTDs/PropertyList-1.0.dtd">
<plist version="1.0">
<dict>
  <key>method</key><string>app-store-connect</string>
  <key>destination</key><string>upload</string>
  <key>signingStyle</key><string>automatic</string>
  <key>teamID</key><string>${APPLE_TEAM_ID}</string>
  <key>manageAppVersionAndBuildNumber</key><false/>
  <key>uploadSymbols</key><true/>
</dict>
</plist>
PLIST

xcodebuild -project iosApp/iosApp.xcodeproj -scheme iosApp -configuration Release \
  -destination "generic/platform=iOS" -derivedDataPath "$OUT/DerivedData" \
  -archivePath "$OUT/SIVA.xcarchive" archive "${AUTH[@]}" \
  TEAM_ID="$APPLE_TEAM_ID" DEVELOPMENT_TEAM="$APPLE_TEAM_ID" CURRENT_PROJECT_VERSION="$BUILD_NUMBER"

xcodebuild -exportArchive -archivePath "$OUT/SIVA.xcarchive" -exportPath "$OUT/export" \
  -exportOptionsPlist "$OUT/ExportOptions.plist" "${AUTH[@]}"
echo "Uploaded build $BUILD_NUMBER to App Store Connect; it appears in TestFlight after processing."
