# ULTRON for Android

A personalized Android assistant built with Kotlin and Jetpack Compose.

## App launching

Use commands such as `open Canva`, `open Figma`, `open WhatsApp`, `open Telegram`, `open Instagram`, `open Discord`, `open Spotify`, `open Zoom`, `open Google Meet`, `open Notion`, `open Trello`, `open Google Drive`, `open Docs`, `open Sheets`, `open Slides`, `open GitHub`, `open Word`, `open Excel`, `open PowerPoint`, `open OneNote`, `open Dropbox`, `open OneDrive`, `open Classroom`, or `open Duolingo`.

Availability depends on the app being installed and its package ID being supported by the current build. ULTRON reports when it cannot find an app.

## Integrations manager

Open **APPS** in ULTRON to see a categorized app catalogue, check which apps are installed, and launch them. The catalogue covers design, documents, productivity, development, communication, social, media, files, learning, and utilities.

## User-approved sharing

- Type `share text <your text>` or use the APPS panel's text field to open Android's Sharesheet.
- Select a text file with `read file`; the APPS panel can then share the selected file through Android's Sharesheet.
- Choose the destination app and review the content before sending.
- Share plain text from another app to ULTRON, or select text and use Android's Process Text action where the source app exposes it.
- ULTRON does not silently send messages or upload content.

## Integration levels

1. **Launch integration:** open another installed app.
2. **Android handoff:** pass text through Android intents and let the user choose/confirm the destination.
3. **Official account integration:** use the service's supported API and OAuth scopes. This requires developer-app registration, approved redirect/callback configuration, and user authorization. It is not enabled merely by installing the Android app.

Canva and Figma account access require their official OAuth setup. Canva documents OAuth 2.0 for its REST APIs, and Figma documents OAuth apps and callback endpoints:
- https://www.canva.dev/docs/apps/rest-apis/authentication/
- https://developers.figma.com/docs/rest-api/oauth-apps/

Do not place API secrets in source control or chat. Store credentials securely and request only the minimum scopes needed.

## Current limitations

The app-launch and Android text handoff features do not yet provide direct Canva/Figma editing, workspace synchronization, cloud file upload, or automatic messaging. Those require separate API integrations and verification.
