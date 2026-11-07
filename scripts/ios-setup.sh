#!/usr/bin/env bash
# Checks what a Mac needs to build the SIVA iOS app and prints what is missing (changes nothing).
ok=0
need() { printf '  [missing] %s\n      → %s\n' "$1" "$2"; ok=1; }
have() { printf '  [ok] %s\n' "$1"; }
echo "SIVA iOS prerequisites"
[ "$(uname)" = "Darwin" ] && have "macOS $(sw_vers -productVersion)" || need "macOS" "iOS builds need a Mac"
if xcodebuild -version >/dev/null 2>&1; then have "$(xcodebuild -version | head -1)"; else need "Xcode" "install Xcode from the App Store, open it once"; fi
xcode-select -p 2>/dev/null | grep -q Xcode.app && have "xcode-select → $(xcode-select -p)" || need "xcode-select points at Xcode" "sudo xcode-select -s /Applications/Xcode.app/Contents/Developer"
xcrun simctl list runtimes 2>/dev/null | grep -q iOS && have "iOS simulator runtime" || need "iOS simulator runtime" "Xcode → Settings → Components → iOS"
if /usr/libexec/java_home -v 17 >/dev/null 2>&1 || java -version 2>&1 | grep -q '"17'; then have "JDK 17"; else need "JDK 17" "brew install --cask temurin@17"; fi
command -v git >/dev/null && have "git" || need "git" "xcode-select --install"
[ -x ./gradlew ] && have "gradlew (run from the repo root)" || need "repo root" "cd into the cloned repo first"
[ $ok = 0 ] && echo "All set: ./gradlew :shared:linkDebugFrameworkIosSimulatorArm64 && open iosApp/iosApp.xcodeproj"
exit $ok
