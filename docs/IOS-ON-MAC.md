# Building the SIVA iPhone app on a Mac (first time)

The app is Kotlin Multiplatform: all screens and logic live in `shared/` (Compose Multiplatform), `iosApp/` is a thin
SwiftUI shell. iOS code cannot be compiled on Linux, so **the first real iOS compile happens on your Mac** — expect
to fix a few small things in `shared/src/iosMain` the first time (they were written by review, not compiled).

## 1. Install (once)

1. **Xcode** from the App Store (≈ 10 GB). Open it once and accept the licence; let it install the iOS simulator.
2. Command line tools: `xcode-select --install`, then `sudo xcode-select -s /Applications/Xcode.app/Contents/Developer`.
3. **Homebrew** (https://brew.sh), then **JDK 17**: `brew install --cask temurin@17`.
4. Check everything: `./scripts/ios-setup.sh` (prints what is missing).

## 2. Get the code

The owner shares a private GitHub repo with you; then `git clone <url> siva && cd siva`.
No secrets are in the repo (keystore and `local.properties` are git-ignored). Create `local.properties` only if you
also build Android: `sdk.dir=/Users/<you>/Library/Android/sdk`.

## 3. First build

```bash
./gradlew :shared:linkDebugFrameworkIosSimulatorArm64   # first time 5–15 min: Kotlin/Native downloads its toolchain
open iosApp/iosApp.xcodeproj
```

In Xcode: pick a simulator (e.g. iPhone 16) at the top → **Run** (⌘R). The Xcode build phase “Compile Kotlin
Framework” runs `./gradlew :shared:embedAndSignAppleFrameworkForXcode` by itself on every build.

Debug against a local backend: set `SivaDebug` = `YES` in `iosApp/iosApp/Info.plist`; the simulator then calls
`http://127.0.0.1:8090` (run the platform API on the Mac, see `tools/local-backend.sh`). With `NO` it uses production
(read-only browsing is fine; do not create real orders while testing).

## 4. On your own iPhone

- **Free Apple ID (Personal Team):** Xcode → Settings → Accounts → add your Apple ID. In the project → target
  `iosApp` → Signing & Capabilities → Team = your name (Personal Team). If the bundle id `kz.siva.app` is “not
  available”, change it to something unique, e.g. `kz.siva.app.ramazan` (in `iosApp/Configuration/Config.xcconfig`).
  Plug in the phone, trust the computer, select it as the run target, Run. On the phone: Settings → General → VPN &
  Device Management → trust your developer certificate. The app expires after **7 days**; run again to renew.
- **TestFlight / App Store:** needs the owner's **Apple Developer Program** account ($99/year), an App Store Connect
  app record with bundle id `kz.siva.app`, then Product → Archive → Distribute App → TestFlight.

## 5. Common errors

| Error | Fix |
|---|---|
| `xcrun: error: unable to find utility "xcodebuild"` | `sudo xcode-select -s /Applications/Xcode.app/Contents/Developer` |
| `Signing for "iosApp" requires a development team` | pick your Team in Signing & Capabilities (or set `TEAM_ID` in `Config.xcconfig`) |
| `Failed to register bundle identifier` | the id is taken: use a unique one (see above) |
| `No such module 'Shared'` | build once from the terminal (`./gradlew :shared:linkDebugFrameworkIosSimulatorArm64`), then Product → Clean Build Folder |
| Gradle: `JAVA_HOME` / “Unsupported class file major version” | `export JAVA_HOME=$(/usr/libexec/java_home -v 17)` |
| First build seems stuck | Kotlin/Native downloads ~1 GB and compiles once; later builds take < 1 min |
| Kotlin compile error in `shared/src/iosMain` | expected on the very first compile (it was never compiled on Linux): send the error to the team |

Optional CI (`.github/workflows/ios.yml`, `codemagic.yaml`) does the same on cloud macOS runners; it is not needed for
the Mac path.
