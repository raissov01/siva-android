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
