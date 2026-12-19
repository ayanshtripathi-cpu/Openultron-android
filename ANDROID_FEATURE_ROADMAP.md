# ULTRON Android feature roadmap

ULTRON is an Android-native adaptation of [OpenUltron](https://github.com/codeWithNitish01/OpenUltron), not a direct port of its Windows desktop application. Android permissions, background-execution rules, and device resources determine the implementation.

## Implemented in the app (compile-verified)

- Text chat with locally stored conversation history.
- Push-to-talk speech recognition using Android SpeechRecognizer.
- Spoken replies using Android TextToSpeech.
- English (India), Hindi, and English (US) voice-language choices.
- Local saved memories with commands to add, view, and clear them.
- Offline task manager: add, list, edit, complete, delete, clear completed tasks, and generate a daily task briefing. Task data is stored locally on the device.
- Optional keyword-matched saved-memory context; off by default.
- App launching for supported installed apps, Android Settings, web search, battery, and media-volume commands.
- Relative reminders using Android AlarmManager and notifications.
- Android-native email composition; user reviews and sends manually.
- Calendar event form launch; user reviews and saves manually.
- Alarm creation through the installed Clock app.
- Turn-by-turn navigation handoff to Maps or a browser.
- Android Sharesheet text target; shared content is reviewed before sending to AI.
- User-selected plain-text, Markdown, and CSV file preview through Android Storage Access Framework; content is not automatically sent to AI.
- Explicit clipboard preview; clipboard text is not automatically persisted or sent to AI. Local-only file and clipboard previews are now excluded from saved conversation history and cloud AI context.
- Configurable profiles for OpenAI, Gemini, Claude, Grok, DeepSeek, Mistral, OpenRouter, and custom OpenAI-compatible endpoints.
- Ordered provider fallback and simple task-category routing. Routing is heuristic, not a model benchmark or parallel multi-model council.
- Live model catalogue discovery for OpenAI-compatible and Anthropic-style `data` lists, plus Gemini `models` lists; Gemini entries are filtered to models supporting `generateContent`.
- API keys encrypted at rest using Android Keystore (AES-GCM).
- Best-effort redaction of common API-key, OTP, password/token, and payment-card-like patterns before cloud requests. This cannot guarantee that every sensitive value is detected.
- OpenAI-compatible function calling for three read-only tools: device time, date, and battery level.
- Reviewed phone-call handoff: accepts a phone number or opens Android's contact picker, displays the selected number for review, then opens ACTION_DIAL; ULTRON never places the call directly.
- AI gateway now rejects non-HTTPS or malformed provider endpoints before sending credentials; HTTP requests explicitly declare JSON/UTF-8 headers and close connections after response.
- Voice controls include a visible Stop button that cancels active speech recognition and stops text-to-speech output; cancellation callbacks are ignored so a late recognizer error cannot overwrite the stopped state.
- No automatic sending of email/messages or silent screen/microphone capture.

## Remaining Android adaptations

| OpenUltron capability | Android adaptation | Status |
|---|---|---|
| Local Ollama fallback | Connect to a user-owned local-network inference host; research on-device models separately | Pending |
| Hands-free wake word | Explicit opt-in foreground microphone service with persistent notification | Pending |
| Voice ID | On-device speaker verification with enrollment and delete controls | Pending |
| Voice HUD / orb | Richer in-app listening/thinking/speaking states; optional overlay only after permission | Basic in-app orb exists; polish pending |
| AI tool use | Restricted Android tool registry with provider-native function calling | Read-only time/date/battery tools work through OpenAI-compatible protocol; Gemini/Claude tool calling pending |
| Instant device actions | Android intents and supported system APIs | Partial; supported app launch, volume, alarm, and navigation handoffs exist |
| Memory | Local retrieval, review/edit/delete controls, and semantic context | Basic command memory and opt-in keyword matching exist; richer manager pending |
| Web research | Search provider and source-aware result handling | Browser search handoff exists; structured research pending |
| Scheduled briefings | WorkManager notifications and user-configured schedules | Pending |
| Gmail and Calendar | User-approved Android intents or supported APIs | Draft/event handoffs exist; inbox reading and sync pending |
| File understanding | User-selected file access, text extraction, PDF parsing | Text/Markdown/CSV preview exists; PDF parsing and indexing pending |
| Screen understanding | Android MediaProjection consent flow; capture only while visibly active | Pending |
| Camera vision | CameraX preview and user-triggered analysis | Pending |
| PC Pilot / desktop automation | Transparent Android-native intents; Accessibility only for clearly disclosed, user-enabled workflows | Not a direct desktop port; Android equivalent pending |
| Phone calling | Contact/number selection and reviewed Android dialler handoff | Implemented; device/SIM testing pending |
| AI internet calling | Real-time bidirectional voice connection with explicit call controls | Pending; requires a real-time voice provider and secure backend |
| Automated tests | JVM tests for AI endpoint security, provider model-list parsing, and local-only preview history exclusion | Added; latest successful CI run passed all 9 JVM tests (endpoint security, provider model parsing, and local-only preview exclusion) |
| Telegram channel | Optional bot integration with explicit account setup | Pending |
| Action safety | Confirmation for consequential actions and action history | Partial; external compose/forms hand off to Android for review |

## Latest stability work

- Provider model-list parsing now handles the response shapes used by OpenAI-compatible, Anthropic, and Gemini catalogue endpoints; Gemini embedding-only entries are excluded.
- Gemini model identifiers are URL-encoded before request construction.
- HTTP response bodies are decoded as UTF-8 consistently.
- Voice cancellation now suppresses late recognition callbacks after the user taps Stop.
- Unit tests cover endpoint validation, provider model-list parsing, and local-only preview exclusion. Test JSON uses a JVM-compatible `org.json` dependency. The latest CI run passed all 9 tests and built the debug APK; this verifies the tested code paths and compilation, not live API credentials or on-device behavior.

## AI gateway setup

Open **Settings** in the app and select a provider. Enter the provider's documented API base URL, exact model identifier, and API key. Use **LOAD MODELS** when that provider exposes a compatible model-list endpoint. The app encrypts saved keys with Android Keystore.

Cloud API use may have limits or charges. Check provider terms and get a parent or guardian's approval before enabling any service that could incur costs. Never put API keys in GitHub commits, issues, or chat messages.

## Build and device testing

GitHub Actions builds a debug APK on pushes to `main`. A successful cloud build confirms compilation only; it does not prove runtime behavior or provider compatibility. Target-device testing is still required on the Motorola phone for microphone permissions, speech recognition/TTS availability, reminders and notifications, provider requests, battery behavior, and Android-version differences.

## Privacy and compatibility principles

- No silent microphone or screen capture.
- Request Android permissions when a feature is used.
- Keep personal memories and provider credentials on-device by default.
- Any future background listening mode must show a persistent notification and have an obvious stop control.
- Require user review before sending messages, changing accounts, or performing consequential actions.
- Never claim an action succeeded unless Android or the connected service confirms it.


## On-device AI integration (v1.6.0 · build verification pending)

- Added Google's LiteRT-LM Android runtime (0.18.0) using its Kotlin API.
- Added an explicit AI-settings download flow for the Qwen3-0.6B LiteRT-LM artifact. The 614 MB model is stored in app-private files and is never bundled in the APK.
- Download is user-initiated, reports progress, checks the exact expected byte count, and verifies SHA-256 before making the model available.
- The local engine uses the CPU backend for broad device compatibility and initializes on a dedicated single-thread worker, not the UI thread.
- When the verified local model is installed, ULTRON tries it before optional cloud providers. No API key is required for local inference; cloud providers remain optional.
- The model can consume substantial RAM and may be slow or unavailable on some phones. Actual compatibility and performance must be tested on the target Motorola device. The first model download requires internet and about 614 MB of data plus storage; subsequent inference can run offline.
- No model file is included in the APK. The user must explicitly approve the download in AI settings.
