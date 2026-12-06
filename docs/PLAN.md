# SIVA Android — plan

Native Android client (Kotlin + Jetpack Compose) for SIVA (formerly «Student Hub»), the KazATU student platform.
The "original" is our own web app (`~/studenthub-platform/frontend`); the app talks to the same Go API
(`/api/*`, route table in `docs/SECURITY.md` of the platform repo). No new backend unless a gap is essential.

## Stack — Kotlin Multiplatform (owner decision: one codebase for Android and iPhone)

| layer | choice | why |
|---|---|---|
| build | AGP 8.13.2, Kotlin 2.2.21, Gradle 8.14.5, compileSdk/targetSdk 36, minSdk 26, iOS 15+ | owner's proven Android toolchain |
| UI | Compose Multiplatform 1.10.3 + Material3 1.9 as a base, own flat theme | every screen lives in `shared/commonMain` |
| navigation / VM | JetBrains `navigation-compose` 2.9.1 + `lifecycle-viewmodel-compose` 2.9.6 (KMP ports of the AndroidX libs) | same API as AndroidX, so the Android code moved with almost no change; Voyager/Decompose would mean rewriting every screen |
| DI | Koin 4.1 | Hilt is Android-only; Koin runs in commonMain with Compose ViewModel support |
| HTTP | Ktor 3.3 (OkHttp engine on Android, Darwin on iOS) + kotlinx.serialization | lenient JSON (`verified_at` can be null etc.) |
| local data | Room KMP 2.8 (timetable, own events, pins, saved, scores, applications, feed cache); multiplatform-settings (prefs) | the web keeps these on the device too (localStorage `studenthub.v1`) |
| dates | kotlinx-datetime 0.7 | java.time is JVM-only |
| secrets | session token: Android Keystore AES-GCM (androidMain), iOS Keychain (iosMain) | |
| map | MapLibre 13.6 on Android (OpenFreeMap tiles, as joltap); iOS placeholder until phase 3 | no CMP map yet |
| i18n | inline `tr(kk, ru, en)` in commonMain (the twin of the web's `tt()`), fonts + app name in `composeResources` | switching language in Settings re-renders at once; resource qualifiers follow the system locale only |

## Auth and session (no backend change needed)

- Email + password with a 6-digit code (`/api/auth/email/register|verify|login|resend|reset/*`).
  Unverified login → 403 `email_not_verified` → code screen.
- The server answers with `Set-Cookie: sh_session=…`. The app's interceptor captures that value, stores it encrypted,
  and sends it back as `Cookie: sh_session=…` itself (so the Secure flag over local http does not matter). Sliding
  refresh arrives as a new `Set-Cookie` and is stored the same way. Bearer is not needed.
- Every write must pass `auth.Write`: the app sends `Origin: <base url>` (host is in `ALLOWED_HOSTS`).
- After sign-in with `needsConsent: true` → consent screen → `POST /api/me/consent {isAdult}`.
- `GET /api/me` on start (slides the session, gives `inboxUnread`).
- Telegram sign-in: the Login Widget only works on the registered web domain and the Mini App only inside Telegram,
  so native Telegram login is a gap (see below). Email works for everyone, including accounts first made in Telegram
  once they link an email on the web.
- Logout → `POST /api/auth/logout`, local token wiped.
- The app works signed out (like the web): only inbox, consent and profile sync need an account.

## API used per flow (phase 1)

| flow | endpoints | auth |
|---|---|---|
| config / feature flags | GET /api/config | — |
| feed: jobs, opportunities, discounts, events, places | GET /api/content | — |
| sign-in | POST /api/auth/email/{login,register,verify,resend,reset/request,reset/confirm}, POST /api/auth/logout | — |
| me, consent, profile | GET/PATCH /api/me, POST /api/me/consent, DELETE /api/me | signed in |
| inbox | GET /api/me/inbox?limit&before&unread, POST /api/me/inbox/read | signed in |
| notification settings (later) | GET/PUT /api/me/notifications | signed in |

Device-only (Room), exactly as the web keeps them on the device: timetable, own deadlines/events/to-dos, calendar
pins (add-to-calendar), saved items, onboarding answers, GPA. Courses come from static data (lib/data/static.ts).

## Phase 1 — core (must ship)

| id | screen | states |
|---|---|---|
| S01 | Onboarding: language, faculty (specialty), course — skippable | first run only |
| S02 | Sign-in: email/password, register, code, reset | loading, wrong password, unverified, rate-limited, offline |
| S03 | Consent | loading, error |
| S04 | Home: greeting, search, today's classes / next class, deadlines (7 days), news (events + opportunities) | empty timetable, no feed, offline |
| S05 | Sections hub: Жұмыс / Тағылымдама / Іс-шаралар / Курстар / Жеңілдіктер with sub-tabs (lib/sections.ts logic) | loading, empty tab, offline (cached) |
| S06 | Filters: search text, city, no-experience, funded, specialty | |
| S07 | Detail: job / opportunity / event / discount / course — save, add to calendar, open source / apply link, share | |
| S08 | Timetable: weekly list, add/edit/delete class | empty, validation errors |
| S09 | Calendar: month grid + week view, layers (classes, pins, own), add own event/deadline, day agenda | |
| S10 | Inbox | signed out, empty, unread filter, paging, mark all read |
| S11 | Profile + saved list | signed out / signed in |
| S12 | Settings: language kk/ru/en, theme (system/light/dark), account (logout, delete), about/licences, debug base URL | |

Bottom navigation (since 2026-12, parity with the site's lib/nav.ts): Бүгін · Оқу · ЖИ · Барлығы; on the tab roots the
header has search, the bell (inbox, unread count) and the round avatar (profile). The service catalog (MODULES, HUBS,
visibility rules, pathOf) is ported to `logic/Nav.kt`, `Pages.kt`, `NavSections.kt`, `WebRoutes.kt`; `ui/Open.kt`
decides per view: native screen if the app has one, else the site page in the in-app `WebScreen` (signed in with the
app's session, site chrome hidden).

## Phase 2 — services

Café pre-order (menu, options, slot, pay at counter / Kaspi link-out, order status + pickup code), print shop
(SAF upload, options, price, pay, status, QR pickup code), clubs, campus map (MapLibre + pins from
`frontend/src/lib/data/campus.ts`), lost&found, Q&A, grades/attendance (device-local as on the web),
applications tracker (device-local).

## Phase 3 — later

FCM push behind `BuildConfig.PUSH_ENABLED` (needs the owner's Firebase project; server has only Web Push today), quiz
player, staff boards (barista / print operator, tablet layout).

## Parts that bite

- **Time zone**: every date is an Almaty day (UTC+5 all year); calendar logic ported from lib/calendar.ts with tests.
- **Origin guard / CSRF**: writes without `Origin` get 403 `bad_origin` — interceptor adds it.
- **Rate limits**: 30 writes/min per IP+user; email codes 10/15 min per address — show server messages (kk/ru).
- **Lenient parsing**: feed records come from AI/sheets; nullable fields, unknown keys ignored, bad records dropped.
- **Offline**: last feed cached in Room (JSON blob) and shown at once; refreshed in the background.
- **Prod safety**: never create accounts or orders on prod; write flows are tested only against a local backend.
- **Deletion**: DELETE /api/me needs `{confirm:"DELETE"}`; local data wiped on account delete.

## Testing

Unit: calendar/timetable/sections logic, JSON parsing of real `/api/content` samples, session interceptor,
ViewModels (fake API). Compose UI tests (Robolectric): onboarding skip, sign-in error states, timetable add,
inbox empty state. Emulator: `adb -s emulator-5554` only, screenshots per screen in `docs/screens/`.

## Build order

1. Vertical slice: shell + theme + fonts + icons → feed → sections → detail.
2. Local data: timetable, calendar, saved, pins.
3. Account: sign-in, consent, inbox, profile, settings.
4. Tests, emulator pass, release APK → `dist/`.
