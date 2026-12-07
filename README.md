# SiteDeck 📺📱

A self-contained, personal-use Android app (Kotlin, minSdk 24 / targetSdk 35) that opens any
website in a hardened WebView. It runs on **both Android phones (touch) and Android TV
(D-Pad remote + Leanback launcher)** — no Play Store, no billing, just a sideloadable APK.

## Features

- **Dynamic Site Manager** — Add / Edit / Delete / Reorder / Reset sites (stored as a JSON array
  in `SharedPreferences`), pre-populated with sample sites on first launch. Bulk-sync via an
  **Import JSON URL** field (Firebase / GitHub raw link) so you never type URLs on a TV remote.
- **Adaptive dual UI** — Phones get a slim, collapsible horizontal site-chip bar; Android TV
  gets a focusable left navigation rail with large high-contrast D-Pad focus rings
  (auto-hides for fullscreen video, opens with the remote **Menu** key or **Left**).
- **TV virtual mouse** — Toggleable on-screen cursor: D-Pad moves it smoothly, **OK/Center**
  dispatches a real touch tap at its coordinates (perfect for web video player buttons).
- **Aggressive pop-up / ad / redirect blocker**
  - `setSupportMultipleWindows(false)` + `onCreateWindow → false` (blocks `window.open` / `target=_blank`)
  - `onJsAlert / onJsConfirm / onJsPrompt` → `result.cancel()` (no JS dialogs)
  - **Main-frame-only Domain-Lock** (`shouldOverrideUrlLoading` with `isForMainFrame`) — iframes
    and embedded players load normally; top-level redirects to ad networks / external domains
    are stopped with a subtle "Blocked redirect" badge
  - **Invisible click-shield cleaner** injected in `onPageFinished` — sets `pointer-events:none`
    on transparent (opacity ≈ 0) full-screen high-z-index overlay `<div>`s so the first tap
    hits the real Play button
  - **Request-level ad blocker** (`shouldInterceptRequest`) using `assets/ad_hosts.txt`
  - Quick toolbar toggles: **Desktop/Mobile UA**, **Strict Redirect Lock**, **Ad-Block**
- **True fullscreen HTML5 video** (`onShowCustomView` / `onHideCustomView`, landscape on phones)
- **Smart Back** — WebView history first, then chrome, then double-tap-to-exit.

## Project structure

```
SiteDeck/
├── settings.gradle.kts
├── build.gradle.kts
├── gradle.properties
├── gradle/wrapper/gradle-wrapper.properties
├── .github/workflows/build-apk.yml      # CI: builds APK, uploads artifact
└── app/
    ├── build.gradle.kts
    ├── proguard-rules.pro
    └── src/main/
        ├── AndroidManifest.xml          # leanback required=false, TV banner
        ├── assets/ad_hosts.txt          # built-in ad/tracker blocklist
        ├── java/com/sitedeck/app/
        │   ├── MainActivity.kt          # WebView, shields, TV mouse, fullscreen
        │   ├── ManageSitesActivity.kt   # add/edit/delete/reorder/reset + JSON import
        │   ├── SiteManagerAdapter.kt    # (in ManageSitesActivity.kt file)
        │   ├── Site.kt / SiteStore.kt   # model + SharedPreferences JSON storage
        │   ├── AdBlocker.kt             # request-level blocklist matcher
        │   └── TvCursorView.kt          # TV virtual mouse cursor
        └── res/
            ├── layout/                  # mobile UI
            ├── layout-television/       # Android TV UI (auto-selected)
            ├── drawable/                # focus-ring chips, banner, icon
            └── values/                  # colors, themes, strings
```

## Build locally (Android Studio)

1. Open **Android Studio** → *File → Open* → select the `SiteDeck` folder.
2. Let it sync (it downloads AGP 8.7.3 / Gradle 8.9 / Kotlin 2.0.21 automatically).
   - If the wrapper JAR is missing, run `gradle wrapper --gradle-version 8.9` once
     (or let Studio regenerate it) — Studio can also just use its embedded Gradle.
3. **Build → Build Bundle(s)/APK(s) → Build APK(s)**.
4. APK lands in `app/build/outputs/apk/debug/app-debug.apk`.

## Build via command line

```bash
cd SiteDeck
gradle assembleDebug        # requires Gradle 8.9+ (or use ./gradlew after `gradle wrapper`)
```

## Build on GitHub (automatic)

1. Push this folder to a GitHub repository.
2. The included workflow (`.github/workflows/build-apk.yml`) builds on every push.
3. Open the run → download the **app-debug** artifact → unzip → `app-debug.apk`.
   - *(Optional)* add repo secrets `ANDROID_KEYSTORE_BASE64`,
     `ANDROID_KEYSTORE_PASSWORD`, `ANDROID_KEY_ALIAS`, `ANDROID_KEY_PASSWORD`
     to also get a signed `app-release.apk` artifact.

## Sideload on Android Phone

```bash
adb install -r app-debug.apk
```
or copy the APK to the phone and open it (enable "Install unknown apps" first).

## Sideload on Android TV

```bash
adb connect <TV_IP>:5555
adb install -r app-debug.apk
```
or copy the APK to a USB stick / send via a file manager app and install it.
The app appears in the TV **Apps row** (Leanback launcher) with its banner.

### TV remote cheat-sheet

| Key | Action |
|---|---|
| **Menu** / **Left** (edge) | Show/hide site rail |
| **Up / Down / Left / Right** | Focus ring navigation (or move mouse cursor when Mouse: ON) |
| **OK / Center** | Open focused site (or click at cursor position in Mouse mode) |
| **Mouse toggle button in rail** | Enable/disable virtual mouse cursor |
| **Back** | Cursor mode → exit mouse · inside site → history back · root → rail → double-tap exits |

## Import JSON format

Point the **Import JSON URL** field at any hosted JSON like:

```json
[
  { "name": "Twitch", "url": "https://twitch.tv" },
  { "name": "Reddit", "url": "https://old.reddit.com" }
]
```
or wrapped: `{ "sites": [ ... ] }`. Imported entries are merged (duplicates by URL skipped).

## Notes

- `usesCleartextTraffic=true` is enabled because some personal sites are plain `http`.
- Site data stays on-device in `SharedPreferences` (no analytics, no SDKs, no billing).
- Ad blocklist lives in `app/src/main/assets/ad_hosts.txt` — add/remove fragments freely.
