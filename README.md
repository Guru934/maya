# Maya — Bilingual Voice-First AI Assistant for Android

**Maya** is a modern Android personal assistant built with **Kotlin**, **Jetpack Compose (Material 3)**, **Firebase AI Logic (Gemini)**, and **local-first device control**. She speaks and understands **English, Hindi, and Hinglish**, controls everyday phone actions with zero cloud latency, and supports natural full-duplex voice conversations via Gemini Live.

---

## Key Features

- **Gemini Live Real-Time Voice & Car / Hands-Free Mode**
  - Full-duplex voice conversations with session resumption, context window compression, automatic reconnection, and instant barge-in.
  - Adjustable reply pace (`Patient` / `Normal` / `Fast`), optional live camera vision (*Show Maya*), Bluetooth headset button trigger, and a dedicated foreground Hands-Free / Car Mode.
- **Local-First, Model-Last Speed Routing**
  - Handles greetings, time/date, battery status, volume, brightness, flashlight, DND, ringer mode, opening apps, alarms, timers, reminders, and media playback controls directly on-device with instant replies and zero model latency.
  - Cloud AI calls run via **Firebase AI Logic** (App Check attested — no client-side Gemini API key required) with automatic model fallback and a **Smart mode** toggle for deeper questions.
- **Real Media Playback (YouTube Music, YouTube & Universal Controls)**
  - Direct playback on **YouTube Music** (`MEDIA_PLAY_FROM_SEARCH` with song/artist/album/playlist focus) and honest fallbacks when YT Music is missing or doesn't auto-play.
  - Direct **YouTube** video playback via YouTube Data API v3 (filters live streams & Shorts unless asked, ranks official channels first) with rich in-chat video cards (**Play again**, **Next result**, **Open in YouTube**).
  - Universal `MediaSession` controls (play, pause, next, previous, stop, seek ±10s), **"What's playing?"** track reader, Audio Focus ducking while Maya speaks, and a compact top-of-chat mini-player.
- **Calls, Messages & Daily Productivity**
  - Smart contact disambiguation (remembers nicknames), permission-first flow, and read-back confirmation before sending SMS or WhatsApp messages.
  - Interactive **Today** card on the home screen (date/time, live battery & charging state with low-battery alerts, next reminder, next calendar event).
  - Chat history drawer with search, pin, rename, delete, and clear-all confirmation.
- **Encrypted Storage & Cross-Device Sync**
  - Client-side **AES-256-GCM** encryption (`CryptoVault`) for notes, memories, and chat history synced between **Room** (offline-first cache) and **Cloud Firestore**, plus optional **Biometric Vault Lock** and Google Drive encrypted backup.
- **System-Wide Quick Access & Visual Polish**
  - Jetpack Glance Home Screen widget, Quick Settings tile (*Ask Maya*), Android Digital Assistant (`ACTION_ASSIST`) registration, and app icon shortcuts.
  - Adaptive Material 3 UI with `System` / `Light` / `Dark` / `AMOLED` themes, 5 accent colors, custom typography, and a searchable **What can Maya do?** screen.

---

## Tech Stack

- **Language & UI:** Kotlin, Jetpack Compose, Material 3, Navigation Compose (type-safe routes), Jetpack Glance
- **AI & Cloud:** Firebase AI Logic (Gemini & Gemini Live), Firebase Authentication (Credential Manager Google Sign-In), Cloud Firestore, Firebase App Check
- **Local & Sync:** Room SQLite, DataStore Preferences, WorkManager, Android Keystore / BiometricPrompt
- **Networking & Media:** OkHttp, Retrofit, Moshi, Coil, Android `MediaSessionManager` & `AudioManager`, Google Maps Compose

---

## Project Setup & Secrets Configuration

All API keys, signing keystores, and Firebase configuration files are excluded via `.gitignore` so secrets are never pushed to GitHub.

### 1. Environment Variables (`.env`)

Copy `.env.example` to `.env` in the project root (or configure these keys in the **Secrets panel in Google AI Studio**):

```properties
# Firebase AI Logic uses App Check attestation and does not require a GEMINI_API_KEY.
MAPS_API_KEY=your_google_maps_api_key
YOUTUBE_API_KEY=your_youtube_data_api_v3_key
```

- `MAPS_API_KEY`: Optional — enables interactive map tiles and markers in the Maps Explorer screen.
- `YOUTUBE_API_KEY`: Optional — enables direct YouTube Data API v3 video lookup and in-chat video cards (without it, Maya gracefully falls back to opening YouTube search results).
- No `GEMINI_API_KEY` is needed because cloud Gemini calls authenticate through **Firebase AI Logic + App Check**.

### 2. Firebase Configuration Files

Create a Firebase project (or connect an existing one) with **Authentication (Google Sign-In)**, **Cloud Firestore**, **Firebase AI Logic**, and **App Check** enabled, then add the following gitignored files locally:

1. **`app/google-services.json`** — Download from Firebase Console (see `app/google-services.json.example` for reference structure).
2. **`firebase-applet-config.json`** — Copy `firebase-applet-config.json.example` to `firebase-applet-config.json` and fill in your Firebase project values.
3. **`app/src/main/res/values/firebase_applet_config.xml`** — Create with your Firestore database ID and reCAPTCHA site key:

```xml
<?xml version="1.0" encoding="utf-8"?>
<resources>
    <string name="firestore_database_id" translatable="false">(default)</string>
    <string name="recaptcha_site_key" translatable="false">YOUR_RECAPTCHA_SITE_KEY</string>
</resources>
```

---

## Build & Test

Use Gradle (Kotlin DSL) from the repository root:

```bash
# Build debug APK
gradle :app:assembleDebug

# Run local JVM & Robolectric unit/UI tests
gradle :app:testDebugUnitTest
```

---

## Security & Git Hygiene

The following files are intentionally ignored in `.gitignore` and **must never be committed**:

- `.env` and `.env.*` (only `.env.example` with placeholders is tracked)
- `app/google-services.json`, `firebase-applet-config.json`, `app/src/main/res/values/firebase_applet_config.xml`
- `*.keystore`, `*.jks`, `*.p12`, `debug.keystore`, `debug.keystore.base64`

### If Secrets Were Already Pushed to GitHub

Because Git preserves past commits in history, updating `.gitignore` alone will not remove keys from older commits. Before pushing again:

1. **Rotate / restrict any exposed API keys immediately** in [Google Cloud Console -> APIs & Services -> Credentials](https://console.cloud.google.com/apis/credentials) (regenerate exposed keys and restrict them by Android package name + SHA-1 fingerprint and specific APIs).
2. **Untrack sensitive files from Git index** (keeps your local files intact):
   ```bash
   git rm --cached -f .env app/google-services.json firebase-applet-config.json app/src/main/res/values/firebase_applet_config.xml debug.keystore.base64 2>/dev/null || true
   ```
3. **Scrub old commits from Git history** (e.g., using `git filter-repo` or BFG Repo-Cleaner, or push to a fresh orphan branch/commit), then push cleanly:
   ```bash
   git add .gitignore app/.gitignore README.md app/google-services.json.example firebase-applet-config.json.example
   git commit -m "Hide secrets via .gitignore, add templates and README"
   git push --force
   ```

> **APK Security Note:** API keys injected via `BuildConfig` (such as `MAPS_API_KEY` and `YOUTUBE_API_KEY`) are compiled into the APK for local/prototype use and can be extracted by decompiling the APK. Restrict keys in Google Cloud Console and do not share debug/prototype APKs containing live keys publicly.
