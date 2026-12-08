# iOS — what the owner needs to do

The iPhone app is the same Kotlin Multiplatform code (`shared/`), wrapped by `iosApp/`. It is built on a Mac
(Ramazan's MacBook): step by step in [IOS-ON-MAC.md](IOS-ON-MAC.md). Nothing iOS-specific can be compiled on the
Linux laptop, so `shared/src/iosMain` (Keychain, share sheet, document picker, MapViewController entry) is first
compiled there.

1. **Share the repo** with Ramazan: create a private GitHub repo, push `~/siva-android`, invite him. No secrets are
   tracked (the Android keystore, `local.properties` and `tools/bin` are git-ignored).
2. **Testing on his own iPhone** works with a free Apple ID (Personal Team, re-sign every 7 days).
3. **TestFlight / App Store** needs the **Apple Developer Program** ($99/year) in the owner's name, then:
   register the bundle id `kz.siva.app`, create the app record in App Store Connect («SIVA»), and either archive from
   Xcode or create an App Store Connect API key (Issuer ID, Key ID, .p8) for the optional `codemagic.yaml` /
   `.github/workflows/ios.yml` cloud builds.
4. Still missing on iOS (phase 3): the native map view (MapLibre iOS), QR image, calendar via EventKit, push (APNs).

## TestFlight upload

Prerequisites: Apple Developer Program, bundle id `kz.siva.app` registered, and the app record «SIVA» created in
App Store Connect **first** (an upload without it is rejected). An App Store Connect API key (role App Manager or
Admin) gives Key ID, Issuer ID and the `.p8` file. The build number (`CFBundleVersion`) must be higher than any
earlier upload.

- **CI (manual):** Actions, workflow `testflight`, Run workflow, set `build_number`. Repository secrets:
  `ASC_KEY_ID`, `ASC_ISSUER_ID`, `ASC_KEY_P8` (the whole `.p8` text), `APPLE_TEAM_ID`. Nothing is kept as an artifact
  (the repo is public); the build goes straight to App Store Connect and appears in TestFlight after processing.
- **On a Mac:** `ASC_KEY_ID=... ASC_ISSUER_ID=... ASC_KEY_PATH=~/keys/AuthKey_XXXX.p8 APPLE_TEAM_ID=... BUILD_NUMBER=2 tools/testflight-mac.sh`
  (output under `OUT`, default `./build/testflight`).

A Release build always talks to https://studenthub.studywithraissov.com: `SivaDebug` is `NO`, the launch hook needs a
debug framework, and the Settings API override applies only when `AppEnv.debug` is true.

## Debug launch hook (simulator QA)

`simctl` cannot tap, so a **Debug** build reads a few launch arguments
(`shared/src/iosMain/kotlin/kz/siva/app/MainViewController.kt`, `DebugLaunch`). They are read only when the Kotlin
framework is a debug binary (`Platform.isDebugBinary`). A Release build ignores them, and no URL scheme reaches them.

```bash
ID=$(cat ~/siva-build/sim-id)
xcrun simctl launch $ID kz.siva.app -sivaOnboarded 1 -sivaLang kk -sivaTheme dark -sivaApi prod -sivaRoute calendar
xcrun simctl io $ID screenshot shot.png
```

| Argument | Values |
|---|---|
| `-sivaRoute` | a tab id (`home`, `learn`, `ai`, `all`), a site path opened the way a link to it opens (`/grants`, `/quiz/join`), or an app route as is (`calendar`, `study/tools`, `campus/qa`, `sections?s=grants`, `detail/opp%3Afeed-738`, `web?p=/useful`). An unknown route is ignored. |
| `-sivaOnboarded` | `1` skips onboarding, `0` shows it again |
| `-sivaLang` | `kk`, `ru`, `en` |
| `-sivaTheme` | `light`, `dark`, `system` |
| `-sivaApi` | `prod` (https://studenthub.studywithraissov.com, read-only, signed out: never submit anything there) or an origin such as `http://127.0.0.1:8090` |

Onboarding, language and theme are saved like a normal choice in Settings. The route and API apply to that launch only.
Screens from the first iOS pass are in `docs/screens/ios-2026-12-06/`.
