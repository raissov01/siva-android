# SIVA — mobile app (Android + iOS, Kotlin Multiplatform)

Native client of SIVA (formerly «Student Hub»), the KazATU student platform (https://studenthub.studywithraissov.com).
It talks to the same Go API as the website (`~/studenthub-platform`, route table in its `docs/SECURITY.md`).

| module | what |
|---|---|
| `shared/` | everything shared: Compose Multiplatform UI (all screens), ViewModels, Ktor API client, Room KMP, Koin, settings |
| `shared/src/androidMain` | Android Keystore token store, Intents (open link, share, calendar), OkHttp engine |
| `shared/src/iosMain` | Keychain token store, UIKit share/open, Darwin engine, `MainViewController()` |
| `androidApp/` | thin Android shell: `MainActivity`, manifest, launcher icon, signing |
| `iosApp/` | thin SwiftUI shell hosting `MainViewController()` — build on a Mac: [docs/IOS-ON-MAC.md](docs/IOS-ON-MAC.md) |

Plan and phases: [docs/PLAN.md](docs/PLAN.md).

## Android

```bash
./gradlew :androidApp:assembleDebug                 # debug → local API http://127.0.0.1:8080 (adb reverse)
./gradlew :shared:testDebugUnitTest                 # unit + Compose UI tests (Robolectric)
./gradlew :androidApp:assembleRelease               # release → production API, signed with keystore/ (not in git)
```

Local API for debug builds (never test writes against production):

```bash
tools/local-backend.sh                              # Postgres container studenthub-pg, API on :8090, email codes in the log
adb -s emulator-5554 reverse tcp:8080 tcp:8090
```

Release signing: `local.properties` holds `siva.storeFile/storePassword/keyAlias/keyPassword` (git-ignored, like
`keystore/`). Keep a backup of the keystore: Play needs the same key for every update.

## Licences

Icons: Lucide (ISC), generated from the web icon set by `tools/gen_icons.py`. Fonts: Golos Text and Geologica (SIL OFL 1.1).
Texts in `shared/src/commonMain/composeResources/files/licences/`.
