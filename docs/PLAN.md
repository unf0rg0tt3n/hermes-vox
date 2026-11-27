# Hermes Vox implementation plan

## Inputs and boundaries
- Native Kotlin phone client targeting Samsung S24 Ultra, Android 12+ (API 31).
- Clone the source into a local working directory and configure the documented build toolchain.
- Provision a Hermes native API endpoint with trusted HTTPS and obtain a bearer token through your own authorized credential-management process. Never commit credentials or include them in diagnostic output.
- Enter the endpoint and token in the app; credentials remain protected by Android Keystore. Repository publication and deployment credentials are configured separately.
- No production model, credentials or approvals were changed during the initial implementation.

## Source-informed protocol
Installed source inspected read-only: `gateway/platforms/api_server.py` in an installed Hermes workspace (not a Git checkout).
- Bearer validation: `_check_auth` area, lines 1414–1440.
- Routes: `_http_route_table`, lines 1563–1572.
- Create: `POST /api/sessions`, JSON `{}`, response `id` (lines 2574 onward).
- Reuse: `POST /api/sessions/{id}/chat/stream`, JSON `message`; no model/provider fields sent.
- SSE: `assistant.delta` contains `delta` (3114–3116); `assistant.completed` contains `content` and effective `session_id`; `run.completed/failed/cancelled`; final `done` contains no completion flag (3152–3185).
- Approval: `approval.request` (3216 onward). Vox has no approval endpoint and never approves. Resolve using a trusted existing Hermes interface; approval continuation from that interface remains an integration test, not a claim.
- No OpenAI compatibility endpoint or web UI auth presumed. Deployment must already expose the native API over trusted HTTPS.

## Implemented slices
1. Explicit URL policy + fail-red/pass-green JVM tests.
2. SSE parser + fail-red/pass-green JVM tests.
3. Authenticated session HTTP client + local MockWebServer protocol tests.
4. Talk/edit/send UI. Embedded Vosk Android 0.3.47 + bundled official small Dutch 0.22 model; OEM recognition services are not used. Missing/broken model leaves typing available.
5. Offline Dutch TTS voice selection (`!isNetworkConnectionRequired`), streaming text, final offline speech, stop speech.
6. Android Keystore AES-GCM encrypted token; no plaintext credential persistence; backups and screenshots disabled. HTTPS with normal certificate validation and redirects disabled. Debug exception only exact localhost/127.0.0.1.
7. Pinned build, wrapper checksum, local toolchain, CI and acceptance checklist.

## Remaining acceptance on S24 Ultra
- Install APK; deny mic permission, verify typing remains usable.
- Airplane-mode first launch: wait for bundled Vosk model readiness, grant mic, capture Dutch, tap Spreek / klaar, edit transcript. No speech downloads/OEM recognition assets should be needed. Install an offline Dutch **TTS** voice separately for playback.
- Check no speech-network fallback, no automatic Send, Stop/background/rotation/new-capture rejection of stale callbacks, permission denial/revocation and the 60-second timeout. Force a model/native-load error on a test build and confirm typing-only behavior.
- Verify actual trusted HTTPS gateway authentication, existing-session continuity, tool events, model unchanged and approval request behavior without approving in Vox.
- Test certificate failure, expired credentials, stream break, rotation, backgrounding, large responses and Talk/Stop.
- Confirm decrypted token never appears in logs/backups. Check OEM device-transfer behavior.

## Known PoC scope
No session browser/history, approval UI, replay/reconnect, durable in-flight state, foreground service or automatic retries. Rotation recreates the screen and closes the stream (server may interrupt the turn); inspect session before retry. UI messages are inline Dutch (lint translation warnings). No device/emulator/live gateway tests were performed; no real secrets read.
