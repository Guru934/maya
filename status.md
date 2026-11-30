# Maya AI Assistant — Architecture, Implementation Roadmap & Project Status

## 1. Overall Project Architecture Design

Maya follows a **modular Clean Architecture + MVVM** design with a **Voice-First Universal Assistant UI**, **Privacy-First Local Intent Layer**, **End-to-End Encrypted (E2EE) Sync**, and **Offline-First Room Persistence** paired with **Firebase AI Logic (`gemini-3.8-flash`, `gemini-4-argon`, `gemini-3.5-flash-lite`, `gemini-nano-banana-2.1`)**, **Cloud Firestore**, and **Google Workspace REST + Android Intent Integrations**.

```text
+-----------------------------------------------------------------------------------+
|                                UI Layer (Jetpack Compose M3)                      |
|  AuthScreen | AssistantScreen (EN/HI) | Settings (Workspace, Vault, Security)   |
+-----------------------------------------+-----------------------------------------+
                                          |
                                 StateFlow / Actions
                                          |
+-----------------------------------------v-----------------------------------------+
|                           ViewModel Layer (Lifecycle-Aware)                       |
|            AetherViewModel (Voice, Routing, Sync, Workspace, Memory, Vault)       |
+-----------+------------------------------+------------------------------+---------+
            |                              |                              |
+-----------v-----------+      +-----------v-----------+      +-----------v---------+
| Privacy Local Layer   |      | Cloud AI & Workspace  |      | Offline & Sync Core |
| - LocalIntentRouter   |      | - GeminiAssistantRepo |      | - CryptoVault (GCM) |
| - VoiceEngine (STT/TTS|      |   (gemini-3.8-flash)  |      | - Room (AetherDb)   |
| - DeviceActionExec    |      | - WorkspaceApiService |      | - SyncRepository    |
|   (Call/WA/Apps/Web)  |      |   (Gmail/Cal/People)  |      |   (Firestore E2EE)  |
+-----------------------+      +-----------------------+      +---------------------+
```

### Key Architectural Pillars
1. **Privacy-Focused Local Intent Processing Layer (`core/intent`)**:
   - Intercepts deterministic voice and text commands on-device (`call <contact>`, `WhatsApp <contact>`, `open <app>`, `search Play Store/YouTube/web`, `save note`, `search vault`) **before** contacting the cloud.
   - Surfaces real-time routing telemetry (`LOCAL_INTENT`, `GEMINI_CLOUD`, `OFFLINE_CACHE`) on every assistant reply.
2. **End-to-End Encryption (`core/security/CryptoVault.kt`)**:
   - Uses AES-256-GCM with cross-device `PBKDF2WithHmacSHA256` key derivation and Android Hardware Keystore verification so memories, Keep notes, and conversation turns are encrypted client-side before Room or Firestore persistence.
3. **Personalized Gemini AI Engine (`data/remote/GeminiAssistantRepository.kt`)**:
   - Powered by Firebase AI Logic (`gemini-3.8-flash`) with App Check attestation, structured JSON tool-routing (`Schema.obj`), multimodal photo streaming via Android Photo Picker, and decrypted personalized memory injection.
4. **Google Workspace & App Execution (`core/intent/DeviceActionExecutor.kt` + `data/remote/WorkspaceApiService.kt`)**:
   - Dual-mode execution: live Google Workspace REST APIs (Calendar, Gmail, Contacts, Tasks, Drive) via `AuthorizationClient` OAuth tokens AND native Android Intent actions (Phone Dialer/Call, WhatsApp, Play Store, YouTube, Google Keep, Chrome, Photo Picker).
5. **Cross-Platform Real-Time Sync & Offline Mode (`data/local` + `data/remote/SyncRepository.kt`)**:
   - Room SQLite (`AetherDatabase`) serves as the offline-first cache and pending mutation queue (`PendingSyncEntity`), automatically reconciling with user-isolated Firestore subcollections (`/users/{uid}/...`) when online.

---

## 2. Step-by-Step Implementation Roadmap & Todo Checklist

- [x] **Phase 1: Project Identity, Branding & Cloud Provisioning**
  - [x] Configure unique `applicationId` (`com.aistudio.aether.kqmzvx`), app name (`Aether`), and `metadata.json`
  - [x] Provision Firebase Firestore Enterprise & Firebase AI Logic + App Check
  - [x] Configure Google Workspace OAuth scopes (Calendar, Gmail, Contacts, Tasks, Drive)
  - [x] Install custom Google Fonts (`Space Grotesk`, `Plus Jakarta Sans`, `JetBrains Mono`) and generate adaptive app icon + hero banner
- [x] **Phase 2: Zero-Trust Security Rules & Schema**
  - [x] Author `firebase-blueprint.json`, `firestore.rules`, `firebase.json`, and `firestore.test.js`
  - [x] Verify security boundaries against local Firebase emulators (JS rules test: 5/5 passed)
  - [x] Implement Kotlin `FirestoreEmulatorTestBase`, `AetherRepositoryRuleTest` (5/5 passed), and `TestUserEmulatorRuleTest` (predefined `testuser@example.com` on Auth & Firestore emulators) and deploy rules via `DeployRules`
- [x] **Phase 3: Modular Core & Security Foundation**
  - [x] `core/security/AppCheckConfig.kt` (MainActivity intent extra wiring + synchronous `.commit()`)
  - [x] `core/security/CryptoVault.kt` (AES-256-GCM + cross-device sync passphrase key + Hardware Keystore check)
  - [x] `core/voice/VoiceEngine.kt` (`SpeechRecognizer` live RMS orb + `TextToSpeech`)
  - [x] `core/intent/LocalIntentRouter.kt` & `DeviceActionExecutor.kt` (Call, Contacts, WhatsApp, Play Store, YouTube, Browser, Calendar, Keep, Photo Picker)
- [x] **Phase 4: Offline Room Cache, Workspace API, Gemini AI & Sync**
  - [x] `data/local/*` (Room entities, DAOs, offline pending sync queue, DataStore preferences)
  - [x] `data/remote/FirestoreErrorHandler.kt` & `SyncRepository.kt` (real-time encrypted sync)
  - [x] `data/remote/WorkspaceApiService.kt` (OkHttp Gmail, Calendar, People, Tasks + `AuthorizationClient`)
  - [x] `data/remote/GeminiAssistantRepository.kt` (`gemini-3.8-flash` structured intent + streaming vision)
- [x] **Phase 5: Adaptive Compose M3 UI, 2-Tab Navigation & Bilingual EN/HI Mode**
  - [x] `ui/theme/*` (Obsidian & Luminous Cyan M3 theme + custom typography)
  - [x] `ui/auth/AuthScreen.kt` (Credential Manager Google Sign-In + silent auto sign-in + Debug `Continue as Test User`)
  - [x] `ui/assistant/AssistantScreen.kt` (Pulsing Voice Orb, EN / हिं / Both language switcher, streaming vision, local/cloud routing pills, action cards)
  - [x] `ui/roadmap/RoadmapPrivacyScreen.kt` (Unified `Settings` tab housing Google Workspace & Encrypted Vault hub cards, Language toggle, E2EE controls & Roadmap)
  - [x] `ui/workspace/WorkspaceHubScreen.kt` & `ui/vault/VaultMemoryScreen.kt` (Sub-routes accessed cleanly from Settings with `BackHandler`)
  - [x] Bilingual Voice/Intent Support (`VoiceEngine`, `LocalIntentRouter`, `GeminiAssistantRepository`, DataStore `AssistantLanguage`)
- [x] **Phase 6: Security Hardening, Background Sync & Verification**
  - [x] Execute JS & Kotlin `*RuleTest` suites (`AetherRepositoryRuleTest`, `TestUserEmulatorRuleTest` with `testuser@example.com`) against Firestore (`127.0.0.1:8085`) & Auth (`127.0.0.1:9099`) emulators and deploy verified rules
  - [x] **Background WorkManager Sync Worker** (`VaultSyncWorker` & `SyncWorkScheduler`): Periodic (15 min) and on-demand background reconciliation of offline-queued Room mutations with Firestore under network constraints
  - [x] **Biometric Vault Lock** (`BiometricVaultGuard` & `FragmentActivity` `BiometricPrompt`): Hardware biometric / device PIN gate protecting the Encrypted Vault hub and custom E2EE sync passphrase controls
  - [x] **Google Drive Encrypted Snapshot Export & Restore** (`VaultArchiveSerializer` + `drive.file` REST API + SAF `.aether` archive): AES-256-GCM zero-knowledge backup & restore of vault notes and AI memories to Google Drive or local files
  - [x] Run mechanical auth hygiene check across `app/src/main/` (0 matches)
  - [x] Compile full Android project via `compile_applet` and verify Robolectric + WorkManager test suites
- [x] **Phase 7: Gemini 4 Multi-Turn Chatbot, Search & Maps Grounding, Nano Banana 2.1 Image Studio & Google Maps Platform**
  - [x] Multi-turn `startChat` + `sendMessageStream` across `gemini-4-hydrogen` (General), `gemini-4-carbon` (Deep Reasoning), `gemini-4-argon` (Complex Interactive), and `gemini-3.1-flash-lite` (Fast Lite) with selectable `systemInstruction` roles
  - [x] Google Search Grounding (`gemini-4-hydrogen` + `Tool.googleSearch()`) with Search suggestions WebView and cited web source chips
  - [x] Google Maps Grounding (`gemini-4-hydrogen` + `Tool.googleMaps()` + `RetrievalConfig`) with compliant `"Google Maps"` attribution and clickable Maps links
  - [x] Image Studio (`ImageStudioScreen`) using `gemini-nano-banana-2.1` for text-to-image generation and Photo Picker image-to-image editing + PNG export
  - [x] Interactive Google Maps Platform (`MapsExplorerScreen` via `maps-compose:6.12.2` + `play-services-location` + Secrets `MAPS_API_KEY`)
- [x] **Phase 8: Persistent Chat Polish & Smart Auto-Routing**
  - [x] Encrypted rich message payload codec (`ChatMessageCodec`) persisting Gemini model badges and Search/Maps grounding links across app restarts & cross-device E2EE sync
  - [x] Material 3 Markdown renderer (`MarkdownMessageText`) for headings, lists, inline bold/italic/code, and copyable fenced code blocks
  - [x] Chat polish controls: **Copy**, **Listen / Stop Speaking** (with `UtteranceProgressListener`), **Stop Generating** mid-stream, and **New Chat** with confirmation dialog
  - [x] Bilingual EN/HI `SmartAutoRouter` automatically routing General-mode image prompts to Image Studio, nearby queries to Maps Grounding, and live news/weather queries to Google Search Grounding
- [x] **Phase 9: Maya Rebrand & Voice-First Universal Assistant Overhaul**
  - [x] Renamed app & assistant to **Maya** across `metadata.json`, `strings.xml`, `settings.gradle.kts`, and UI/AI system prompts
  - [x] Fixed real-device voice recognition & spoken TTS feedback (`VoiceEngine`: removed forced offline-only flag, added partial-speech capture on timeout/stop, OEM `RecognizerIntent` Activity fallback, `USAGE_ASSISTANT` TTS audio attributes + queued speech + Markdown stripping)
  - [x] Upgraded `GeminiAssistantRepository` to officially supported Firebase AI Logic models (`gemini-3.8-flash`, `gemini-4-argon`, `gemini-3.5-flash-lite`, `gemini-nano-banana-2.1`) with universal natural conversation + 17 real phone/Workspace actions
  - [x] Upgraded `DeviceActionExecutor` & `LocalIntentRouter` for fuzzy matching ANY contact in the real phonebook (with automatic `READ_CONTACTS` + `CALL_PHONE` runtime permission prompt & retry), discovering ALL installed launcher apps (`ACTION_MAIN`/`CATEGORY_LAUNCHER` query), plus SMS, Alarms, Timers, and Google Maps Navigation
  - [x] Redesigned `AssistantScreen` into a clutter-free, voice-first Maya interface: full-stage pulsing Voice Orb hero, zero dummy prompt chips, secondary expandable keyboard dock, and a clean `ModalBottomSheet` for AI modes, persona, Image Studio, Maps AI, and New Chat
- [x] **Phase 10: Gemini Live Real-Time Voice & Instant Live Function Calling**
  - [x] `core/voice/GeminiLiveVoiceManager.kt`: Full-duplex real-time audio conversation powered by Firebase AI Logic Gemini Live API (`gemini-3.1-flash-live-preview` with automatic fallback to `gemini-2.5-flash-native-audio-preview-12-2025`) and selectable native voices (`Aoede`, `Kore`, `Zephyr`, `Puck`)
  - [x] Zero-wait Live Tool Calling (`Tool.functionDeclarations` + `startAudioConversation(functionCallHandler)`): 11 immediate device actions (`call_contact`, `send_whatsapp`, `send_sms`, `open_app`, `set_alarm`, `set_timer`, `navigate_maps`, `search_youtube`, `search_play_store`, `web_search`, `save_note`) executed synchronously mid-conversation with real contacts and installed apps context
  - [x] `ui/assistant/MayaLiveCallStage.kt`: Dedicated live call UI with pulsing multi-ring neural orb, live action execution cards, Mute/Unmute, End Live, and Voice/Tools controls alongside single-turn Quick Tap voice

---

## 3. Future Enhancements (Post-v1 Backlog)
- [ ] **Interactive Map Pins & Directions**: Geocode Maps Grounding results onto the Google Map canvas with tap-to-focus.
- [ ] **Daily Briefing & Home Screen Widget**: Combined Calendar, Gmail, Tasks, and Search-grounded briefing + Glance widget.
- [ ] **Wear OS & Android Auto Companion**: Voice orb tile and hands-free driving intent bridge.
