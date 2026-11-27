# Hermes Vox Progress

## Papiamentu Offline TTS (sherpa-onnx VITS), Download Management & Opslagbeheer (2026-11-27, phone verified)

- **Meertaligheid & Spraakprofielen (`AppLanguage.kt`, `MainActivity.kt`)**:
  - Ondersteuning voor drie talen onder *Opties → Spraak en afspelen → Taal*: Nederlands, English en Papiamentu (Kòrsou / Boneiru).
  - Vaste wakewords **“Hermes”** en **“Hé Hermes”** plus Voice Match sprekerverificatie blijven on-device actief op de telefoon.
  - Hybride STT-architectuur: Whisper (lokaal/hybride) voor NL/EN; Meta MMS ASR via server voor PAP.
- **Offline TTS voor Papiamentu (`sherpa-onnx` 2.0.3 VITS)**:
  - Model: Meta AI MMS TTS VITS ONNX (`willwade/mms-tts-multilingual-models-onnx`, 108,7 MiB, SHA-256 gepind).
  - Runtime: officiële `sherpa-onnx-2.0.3.aar` gepind met SHA-256 verificatie vóór Gradle build via `prepare-pap-runtime.py`.
  - On-demand download in de app met geanimeerde determinate voortgangsbalk (werkelijke MiB/percentage), netwerk-timeouts, SHA-256 verificatie en atomische verplaatsing naar `noBackupFilesDir`.
  - Offline synthese zonder remote fallback; stemtest in de app (`Test stem (offline)`) werkend voor Papiamentu.
- **Opslagbeheer & Verwijderknop (`PapModelInstall.kt`, `PapOfflineController.kt`, `MainActivity.kt`)**:
  - `PapModelInstall.delete`: schoont zowel de doelmap (`pap-v1`) als achtergebleven `.partial` download-mappen recursief op.
  - Knop **"Stem verwijderen"** met prullenbak-icoon (`ic_clear`) en native bevestigingsdialoog om de 108,7 MiB direct vrij te maken.
  - De kaart blijft zichtbaar wanneer de gebruiker terugwisselt naar Nederlands of Engels zolang het Papiamentu-model nog op de telefoon staat, zodat schijfruimte direct kan worden opgeruimd. Na verwijdering verdwijnt de kaart direct.
- **Verificatie & Toestelacceptatie**:
  - **98 JVM unit tests passing** (`testDebugUnitTest`: 0 failures, 0 errors).
  - `lintDebug`: **0 errors**.
  - `apksigner verify`: debug APK v2-handtekening geverifieerd.
  - Live geïnstalleerd en geverifieerd op Samsung Galaxy S24 Ultra.

## Whisper Retraining Pipeline, Android Correction Dashboard & Categorized Settings (2026-11-24, build & smoke verified)

- **Android Correction Dashboard & Opt-In Storage (`CorrectionStore.kt`, `MainActivity.kt`)**:
  - Gated dashboard under profile: spraakcorrecties zijn strikt gekoppeld aan het unieke Voice Match-profiel van de gebruiker.
  - Alleen expliciet handmatig opgenomen spraak (`capture.accept`) wordt bewaard mits opt-in aan staat (`correction_opt_in = true`). Geen opslag van ambient geluid of handsfree achtergrondluisteren.
  - Oningediende audio wordt lokaal maximaal 7 dagen bewaard (`MAX_AGE = 7 dagen`) en via periodieke opruiming gewist.
  - Ingediende samples worden gepind totdat de trainingsjob op de backend definitief geslaagd is (`state = succeeded`). Bij gefaalde jobs blijft audio bewaard voor handmatige retry.
  - Ingebouwde audio-preview via `MediaPlayer` en handmatige bewerking van het transcript vóór indiening.
  - Categorisering van het instellingenmenu: georganiseerd in subcategorieën (*Verbinding*, *Spraak en afspelen*, *Voice Match*, *Privacy en correcties*) om het overzicht te herstellen.
- **Retraining Intake Service & Worker (`retraining/service.py`, `retraining/worker.py`, `retraining/training.py`)**:
  - Aparte FastAPI service en worker container met PostgreSQL advisory locks en `FOR UPDATE SKIP LOCKED` voor veilige gedistribueerde job claims.
  - Dataset versionering met stabiele SHA-256 hashes en held-out evaluatie zonder data leakage (groepering op unieke audio-digest).
  - Echte PyTorch/HuggingFace Whisper gradient updates (`WhisperForConditionalGeneration`, WER-berekening tegen held-out testset).
  - Geen automatische activatie of deployment: nieuwe modellen worden geregistreerd als kandidaat en vereisen expliciete admin-promotie via de model registry (`/registry/promote` en `/registry/rollback`).
- **Verificatie & Testresultaten**:
  - Android suite: **79 JVM unit tests passing**, `assembleDebug` geslaagd, `lintDebug` 0 errors, APK v2-handtekening geverifieerd via `apksigner`.
  - Python retraining suite: **8 tests passing** (`test_pipeline.py`, `test_worker.py`, `test_registry.py`, `test_concurrency.py`, `test_training_smoke.py`), inclusief een succesvolle PyTorch CPU-training smoke run met echte gradient updates (`openai/whisper-tiny`).


## Material Design 3 Voice Match Onboarding & Speaker Verification (2026-11-23, build & phone verified)

- **Voice Match Wizard UI (`MainActivity.kt`)**:
  - Fullscreen M3 onboarding overlay (`voiceEnrollOverlay`) matching Stitch design with 100% opaque surface backgrounds (`#111318`, `#1E2025`, `#282A2F`).
  - 4-step progress indicator bar with active accent tint (`#A8C7FA`).
  - Animated Voice-Orb with radial halo glow and 5 undulating audio waveform/equalizer bars in electric blue/cyan.
  - 4 tailored Dutch calibration sentences targeting phonetic differentiation (B/P, V/F, plosives, tempo, and wake word):
    1. *"Hé Hermes, breng de verse peren en blauwe vijgen naar de bakker."*
    2. *"Hermes, start de backup van de proxmox server vandaag."*
    3. *"Hermes stop, wacht even met voorlezen van de takenlijst."*
    4. *"Hé Hermes Vox, schakel de slimme verlichting in de woonkamer."*
  - Action buttons: "Opnieuw inspreken" (reset current step) en "Later instellen" (cancel/dismiss).
- **Vosk Speaker Recognition Engine (`VoiceMatch.kt`, `vosk-model-spk-0.4`)**:
  - Bundled official Vosk speaker identification model `vosk-model-spk-0.4.zip` (14 MB) in assets, unpacks to model home.
  - Extracts 128-dimensional speaker embedding vectors from utterance results via `recognizer.result`.
  - Calculates cosine similarity against enrolled user profile (threshold 0.50).
  - Averages multiple samples into a persistent `voice_match_profile` in `SharedPreferences`.
  - Gating in `MainActivity.kt`: ignores unrecognized speakers and prevents app TTS output / external voices from false-triggering wake word or barge-in stop commands.
- **Verification & Acceptance**:
  - 75 JVM unit tests passing (`VoiceMatchTest`: 11, `VoiceLoopStateTest`: 12, etc.).
  - APK deployed and accepted on Samsung Galaxy S24 Ultra (`SM_S928B`).

## Continuous Handsfree Conversation & Non-Blocking Server Stop (2026-11-22, build verified; device acceptance pending)

- Extended `VoiceLoopState` + `VoiceLoopParser` (TDD RED→GREEN):
  - `inConversation` stays active after `"Hermes"` wake word across server runs and TTS playback, automatically returning to full-vocabulary `DICTATING` after output completes.
  - 45-second idle timeout (`conversationIdleTimeoutMs = 45000L`) pauses the conversation back to `WAKE_STANDBY` only after output/run finishes and dictation remains empty.
  - 2-second silence auto-send ignores repeated unchanged Vosk partials so silence timing reflects actual speech changes.
  - `VoiceLoopParser.isInterruptCommand` (`wacht`, `aanvulling`, `pas aan`) and `isStopCommand` (`stop`) work without repeating `"Hermes"` during `BARGE_IN_WATCH` (active run or TTS playback); `isStandaloneStopCommand` exits conversation during `DICTATING` without false-triggering on sentences containing `"stop"`.
- Updated `LiveVoiceEngine` grammar to `["hermes", "stop", "wacht", "aanvulling", "pas aan", "[unk]"]` and reset only the newly activated recognizer on mode switch.
- Fixed `MainActivity.hardStop()` concurrency and client lifecycle: moved `stopRun` + `HermesClient.cancelActiveCall()` onto a dedicated `stopExecutor` (instead of queuing behind the blocking `chat` SSE call on `executor`), preserved real `/v1/runs/{run_id}/stop` success/failure reporting, and queued pending follow-ups while busy without overlapping runs.
- Updated Dutch UI labels for active conversation listening, 45s idle pause, and interrupt/stop states. Existing foreground-only default and fail-closed `handsfree_background = false` (`VoiceLoopService`) remain unchanged.
- Verified **59 JVM tests** (`0 failures, 0 errors, 0 skipped`; `VoiceLoopStateTest`: 12, `HermesClientTest`: 10), `assembleDebug`, `lintDebug` (**0 errors, 55 warnings**), and `apksigner verify` (v2). APK: `81,981,699` bytes, SHA-256 `473abfa67df8b9238d1f8362278435e48b62474674ef68ac8db66757daf641d7`.
- Not yet tested on S24 Ultra; hardware AEC echo behavior when TTS speaks `"stop"` / `"wacht"` / `"aanvulling"` / `"hermes"` over loudspeaker remains an inherent physical limitation to validate live.

## Handsfree Wake Word ("Hermes") & Live Barge-in Speech (2026-11-22, build verified; installed on S24 Ultra for live test)

- Added `VoiceLoopState` + `VoiceLoopParser` (TDD RED→GREEN): `WAKE_STANDBY`, `DICTATING` (2s silence auto-submit), and `BARGE_IN_WATCH` (`"stop"` stops playback; `"hermes ..."` interrupts playback and captures follow-up/correction).
- Added `LiveVoiceEngine` (`AudioRecord` `VOICE_COMMUNICATION` + hardware `AcousticEchoCanceler` when available) switching seamlessly between lightweight Vosk grammar (`["hermes", "stop", "[unk]"]`) and full Dutch dictation.
- Added `Handsfree ("Hermes" / "Stop")` switch in the input card (foreground by default) and optional `Luisteren met scherm uit (melding)` toggle in Settings backed by `VoiceLoopService` (`foregroundServiceType="microphone"`).
- Verified **50 JVM tests** passing (`VoiceLoopStateTest`: 5 new; `0 failures, 0 errors, 0 skipped`), `assembleDebug`, `lintDebug` (0 errors), `apksigner verify` (v2), and cold launch on S24 Ultra (`682 ms`, PID `4876`).

## Live S24 Ultra Acceptance (2026-11-22, verified on device)

- Installed and launched commit `c5a7a9f` on Samsung S24 Ultra (cold start `746 ms`, `offlineTts count=9 voice=nl-nl-x-lfc-local`, zero runtime crashes).
- User confirmed all features working live: native action icons, adaptive dark launcher icon, server conversation restore, session picker/reload/new conversation, readable Markdown display, and auto-scroll.

## Native action icons (2026-11-21, build verified; not phone tested)

- Added 24dp native vector icons for local speech, capture completion, reload/new conversation, send, session picker, settings, stop speech, offline voice preview and screen clear. Dutch labels, click handlers and dark native layout remain intact; no emoji or icon-only controls.
- Relative-start compound drawables with 8dp spacing, state-aware matching text/icon tint (muted when disabled), explicit 48dp minimum button targets and RTL-aware send-row spacing. Capture icon changes from microphone to checkmark while listening; Send/session artwork mirrors for RTL.
- Added two resource/action-wiring regression tests; observed RED then GREEN. Full JVM XML totals: **45 tests, 0 failures/errors/skips**. `testDebugUnitTest assembleDebug lintDebug` succeeds; lint **0 errors, 38 warnings**. APK v2 signature verifies.
- Actual APK: `app/build/outputs/apk/debug/app-debug.apk` (81,947,451 bytes); SHA-256 `e0914dea3c61437ac7df3fe63370e612aef7da72c2d484c6ea7f0c824a4506e0`.
- This revision has **not** been installed or visually/accessibility tested on S24 Ultra. No phone/server/credentials accessed; no commit/push/upload. Parent owns delivery and device acceptance.

## Auto-scroll, readable display formatting & adaptive app icon (2026-11-21, build verified; device acceptance pending)

- Added `ConversationFormat.cleanDisplay` (strips raw Markdown markers while preserving readable structure) and wired it into `ConversationHistory.render()`.
- Added smooth auto-scrolling to the bottom of `chatCard` on restore, submit, delta streaming, and completion without stealing focus from `transcript`.
- Added dark-themed adaptive launcher icon (`ic_launcher`, `ic_launcher_round`) in `AndroidManifest.xml` and `res/`.
- Verified **43 JVM tests** (`ConversationFormatTest`: 3 new), `assembleDebug`, `lintDebug` (0 errors), and `apksigner verify` (v2).

## Session management iteration (2026-11-21, build verified; device acceptance pending)

- Added authoritative authenticated server-history restore on reopen, reload, paginated session picker, explicit confirmed Nieuw gesprek, and clarified local-only Wis scherm. New remote session is created only on explicit send, never on history/list/open.
- Read installed server source over read-only SSH; exact list/messages contracts, projection and pagination documented in `TESTING.md`. No server/provider/model/security/token changes.
- SessionState gates active operations and stale callbacks; selection/settings are locked during run/load. History is RAM-only and never spoken; existing encrypted credential storage and disabled backups unchanged. Fixed prior assistant turn being overwritten when another assistant turn streams within the same run.
- TDD RED/GREEN exercised; full `testDebugUnitTest assembleDebug lintDebug` succeeds: **40 tests, zero failures/errors/skips; lint 0 errors, 36 warnings**. APK v2 signature verifies. Final artifact checksum is reported in worker handoff (build output remains ignored).
- No install, commit/push or external knowledge-base edits by worker. Parent owns phone acceptance and milestone synchronization; see `TESTING.md` checklist. Live authenticated server history round trip remains unverified.


## Latest Milestone: Speech Rate, Offline Dutch Voice Selection, Voice Preview & Conversation UI (2026-11-21)

### Completed & Verified on S24 Ultra
- **Embedded Vosk Dutch Recognition (`CaptureSession`, `ModelInstaller`)**: Confirmed working offline (`vosk-model-small-nl-0.22`) on Samsung Galaxy S24 Ultra without cloud fallback.
- **Run Progress & Incremental Sentence TTS (`RunPresentation`, `SentenceSpeech`)**: Visible tool status and elapsed seconds; local Dutch TTS speaks completed sentences from `assistant.delta` with suppression on Stop/background/error/approval. Measured ~40s initial query (tool calls) and ~9s follow-up in session.
- **Speech Rate Slider (`SpeechRate`)**: Adjustable `0.75x`–`2.00x` (default `1.15x`), persisted in `SharedPreferences`.
- **Offline Dutch Voice Selection & Preview (`VoiceSelection`)**: Filters `!isNetworkConnectionRequired && language == "nl"`, prefers `nl-NL` over `nl-BE` (9 offline Dutch voices detected on S24 Ultra), and provides an offline `Test stem (offline)` preview button.
- **Conversation UI & Edge-to-Edge (`ConversationHistory`, `MainActivity`)**: Multi-turn visible conversation (`Jij:` / `Hermes:`) with `Gesprek wissen`, collapsible settings panel when configured, explicit `Onderbreek & spreek lokaal` capture button, and `WindowInsets` padding for Android 15 system/navigation bars.

### Build & Unit Test Verification
- `./gradlew --offline --no-daemon testDebugUnitTest assembleDebug lintDebug`: **32 JVM tests, 0 failures/errors/skips** (`RunPresentationTest`: 7, `SentenceSpeechTest`: 6, `HermesClientTest`: 4, `ModelInstallerTest`: 3, `SpeechRateTest`: 3, `VoiceSelectionTest`: 3, `ConversationHistoryTest`: 3, `CaptureSessionTest`: 1, `EndpointPolicyTest`: 1, `SseReaderTest`: 1).
- `lintDebug`: **0 errors**.
- `apksigner verify`: **Verifies** (v2).
