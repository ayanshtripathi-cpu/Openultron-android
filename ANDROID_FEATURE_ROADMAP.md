# ULTRON Android feature roadmap

This project is an Android-native adaptation of [OpenUltron](https://github.com/codeWithNitish01/OpenUltron), not a direct port of its Windows desktop application. Android permissions, background-execution rules, and device resources determine the implementation.

## Implemented in the current app

- Text chat with locally stored conversation history.
- Push-to-talk speech recognition using the Android speech service.
- Spoken replies using Android TextToSpeech.
- English (India) and Hindi speech-language selection.
- Local saved memories with commands to add, view, and clear them.
- App launching for supported installed apps, Android Settings, web search, battery and media-volume commands.
- Relative reminders using Android AlarmManager and notification permission.
- Android-native email composition (opens a draft; never auto-sends).
- Calendar event form launch (user reviews and saves).
- Alarm creation through the installed Clock app.
- Turn-by-turn navigation handoff to Maps or a browser.
- Android Sharesheet text target so users can share selected text/articles into ULTRON and review before sending it to AI.\n- User-selected plain-text/Markdown/CSV file preview through Android Storage Access Framework; content is previewed locally and not automatically sent to AI.\n- Explicit clipboard preview command; clipboard text is not persisted or sent to AI automatically.
- Configurable OpenAI-compatible chat endpoint and model.
- API key encrypted at rest using Android Keystore (AES-GCM).

## Planned Android equivalents

| OpenUltron capability | Android adaptation | Status |
|---|---|---|
| Cloud model routing | Provider profiles, editable model IDs, and ordered fallback | Multi-provider routing added; needs device/provider tests |
| Local Ollama fallback | Connect to a user-owned local-network inference host; optional on-device model research | Pending; phone hardware and network constraints |
| Hands-free wake word | Explicit opt-in foreground microphone service with visible notification | Pending; Android background limits apply |
| Voice ID | On-device speaker verification with enrollment and delete controls | Pending; privacy and performance review |
| Voice HUD / orb | In-app animated assistant states and optional Android overlay only after permission | Basic in-app orb; richer states pending |
| AI tool use | Model-directed function calls to a restricted Android tool registry | OpenAI-compatible models can call read-only time/date/battery tools; broader tool registry and native Gemini/Claude function calling pending |\n| Instant device actions | Android intents and supported system APIs | Partial: app launch, volume, battery, alarm, navigation |
| Memory | Local persistent memory with retrieval and context injection | Command-based memory plus opt-in keyword-matched context; richer semantic retrieval and memory manager pending |
| Web search and weather | Browser search and share-to-assistant context handoff; structured results when a safe provider is configured | Browser search and Android text share target; structured web search pending |
| Reminders and morning brief | AlarmManager/WorkManager notifications and scheduled summaries | Relative reminders only |
| Gmail and Calendar | Android email compose and Calendar insert intents | Compose/event handoff implemented; inbox reading and sync pending |
| File and clipboard tools | Android Storage Access Framework and user-initiated clipboard access | Text-file preview and local-only clipboard preview added; PDF parsing and richer indexing pending |
| Screen understanding | Android MediaProjection consent flow; capture only while visibly active | Pending |
| Camera vision | CameraX preview and one-frame-at-a-time user-triggered analysis | Pending |
| PC Pilot / desktop automation | Not portable as-is; Android app intents and Accessibility only for transparent, user-enabled workflows | Android-native equivalent pending |
| Telegram channel | Optional bot integration with explicit account setup | Pending |
| Safety controls | Confirmation before consequential actions, secret redaction, action history | Basic confirmation/security layer pending |

## Current AI gateway setup

Open **Settings** in the app and enter:
- API base URL ending in `/v1` (for example, a compatible provider's documented base URL).
- Exact model identifier supported by that provider.
- API key supplied by the provider.

The app sends the current prompt to `/chat/completions`. The key is encrypted with Android Keystore before being saved. Do not paste API keys into chats, issues, or public repositories. Removing the key clears the encrypted local copy.

## Build and testing

GitHub Actions builds a debug APK on pushes to `main`. A successful cloud build confirms compilation, not real-device behavior. Each feature still needs testing on the target Motorola phone, especially microphone permissions, notification delivery, battery restrictions, provider compatibility, and Android version differences.

## Compatibility and privacy principles

- No silent microphone or screen capture.
- Ask for Android permissions at the point a feature is used.
- Keep personal memories and provider credentials on-device by default.
- Show a persistent notification for any future foreground listening mode.
- Require confirmation before sending messages, changing accounts, or performing other consequential actions.
- Never claim that a command succeeded unless Android or the connected service confirms it.
