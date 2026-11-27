# Hermes Vox verification

## Continuous handsfree conversation & non-blocking stop — 2026-11-22 CET

Build-only verification; **not yet installed or tested on S24 Ultra**:
- `./gradlew testDebugUnitTest assembleDebug lintDebug --no-daemon`: **BUILD SUCCESSFUL**, **59 JVM tests** (`0 failures, 0 errors, 0 skipped`; `VoiceLoopStateTest`: 12, `HermesClientTest`: 10, all 51 prior tests preserved), **0 lint errors, 55 warnings**.
- `apksigner verify --verbose app/build/outputs/apk/debug/app-debug.apk`: **Verifies** (v2 true, 1 signer).
- APK: `app/build/outputs/apk/debug/app-debug.apk` (**81,981,699 bytes**), SHA-256 `473abfa67df8b9238d1f8362278435e48b62474674ef68ac8db66757daf641d7`.
- Pending live S24 checks: continuous multi-turn handsfree flow after single `"Hermes"` wake word, 45s conversation idle timeout after TTS completion, `"wacht"` / `"aanvulling"` / `"pas aan"` barge-in during active run and TTS playback, `"stop"` without wake word (including `hardStop()` during active SSE run), pending follow-up submission after interrupting an active run, and speaker-to-mic AEC behavior if TTS speaks trigger words.

## Handsfree wake word ("Hermes") & live barge-in — 2026-11-22 CET

Build-verified and installed on S24 Ultra (PID `4876`, cold launch `682 ms`, `offlineTts count=9 voice=nl-nl-x-lfc-local`, zero `AndroidRuntime` crashes):
- `./gradlew --offline --no-daemon testDebugUnitTest assembleDebug lintDebug --console=plain`: **BUILD SUCCESSFUL**, **50 JVM tests** passing (`VoiceLoopStateTest`: 5 new; `0 failures, 0 errors, 0 skipped`), **0 lint errors**.
- `apksigner verify app/build/outputs/apk/debug/app-debug.apk`: **Verifies** (v2).
- Remaining live S24 checks: handsfree `"Hermes"` wake word, 2s silence auto-submit, `"stop"` and `"hermes ..."` barge-in during speaker TTS (hardware AEC behavior), and optional screen-off foreground service.

## Live S24 Ultra acceptance — 2026-11-22 CET

Verified live on Samsung S24 Ultra (PID `26383`, commit `c5a7a9f`):
- Cold launch `746 ms`, `offlineTts count=9 voice=nl-nl-x-lfc-local`, zero `AndroidRuntime` crashes in `logcat`.
- User confirmed all features working live on device: native action icons, adaptive launcher icon, server conversation restore, session picker/reload/new conversation, readable Markdown display, and auto-scroll.

## Native action icons — 2026-11-21 CET

Build-only verification; **not installed or tested on a phone/emulator**:
- Clean baseline `45a0178`; inspected MainActivity before changes. Changes are presentation/resources only; action handlers, server/security logic, Dutch labels and model unchanged.
- TDD `ActionIconsTest`: first resource/action mapping assertion failed before implementation, then passed. Second RTL/state/48dp check failed on missing minimum target, then passed in full suite. Tests parse vector XML and inspect Activity wiring; they do **not** execute Android drawable rendering, actual touch geometry or accessibility services.
- With absolute local `.toolchain/jdk`, `.toolchain/android-sdk`, `.toolchain/gradle-home` and JDK `bin` on PATH: `./gradlew --offline --no-daemon testDebugUnitTest assembleDebug lintDebug --console=plain`: **BUILD SUCCESSFUL**.
- Counted actual JUnit `TEST-*.xml`: **45 tests, 0 failures, 0 errors, 0 skipped** (43 existing + 2 new). Parsed lint XML: **0 errors, 38 warnings**; no suppressions added.
- `apksigner verify --verbose app/build/outputs/apk/debug/app-debug.apk`: **Verifies**, v2 true, one signer.
- APK: **81,947,451 bytes**, SHA-256 `e0914dea3c61437ac7df3fe63370e612aef7da72c2d484c6ea7f0c824a4506e0`.
- Pending device checks: icon appearance/contrast in dark cards and disabled state, mic/check transition while capture starts/finishes, readable/wrapping labels at large font sizes (especially Send/Stop row and settings header), minimum touch targets, TalkBack label without duplicate icon announcement, RTL placement/mirroring, and unchanged action behavior. Existing phone acceptance for earlier builds does not validate this APK.
- No commit, push, upload, phone access, live server check or credentials reads by this worker.

## Auto-scroll, readable display formatting & adaptive app icon — 2026-11-21 CET

Build-verified locally (not yet installed on S24 Ultra):
- `./gradlew --offline --no-daemon testDebugUnitTest assembleDebug lintDebug --console=plain`: **BUILD SUCCESSFUL**, **43 JVM tests** passing (`0 failures, 0 errors, 0 skipped`; added `ConversationFormatTest`: 3), **0 lint errors**.
- `apksigner verify app/build/outputs/apk/debug/app-debug.apk`: **Verifies** (v2), SHA-256 `bb91378dca371c78b528f8555033f73c66266ba204fa1fc1ee0caf3358bea799`.

## Speech rate, voice selection, preview, conversation UI & insets — 2026-11-21 CET

Verified on Samsung S24 Ultra after `install -r` and launch:
- `offlineTts count=9 voice=nl-NL-language` confirmed in `logcat`; user confirmed speech rate slider, voice selector, offline voice preview, conversation UI, and `WindowInsets` clearance above bottom navigation buttons.
- `./gradlew --offline --no-daemon testDebugUnitTest assembleDebug lintDebug --console=plain`: **BUILD SUCCESSFUL**, **32 JVM tests** passing (added `SpeechRateTest`: 3, `VoiceSelectionTest`: 3, `ConversationHistoryTest`: 3), **0 lint errors**.
- `apksigner verify app/build/outputs/apk/debug/app-debug.apk`: **Verifies** (v2).

## Progress + incremental offline speech — 2026-11-21 CET

Built but **not installed**: parent review and phone validation remain required. Existing dirty Vosk/SSE baseline preserved; no commit/push, credentials, server configuration, model, or brain notes changed by this worker.

- Separate Dutch run/tool progress with monotonic elapsed seconds; transcript and answer remain independent. Tool started/completed/failed statuses are distinct. Stop stops local speech/capture, not the remote run.
- Incremental assistant-delta sentence buffering, common Dutch abbreviation/initial handling, hard TTS length bounds, duplicate-completion prevention, and delta-tail flush. Stop, new mic capture, background, destruction, approval, tool failure and stream/run errors suppress speech until next explicit send. Every speak rechecks offline Dutch voice; only native local TTS, no network fallback.
- **Concurrent parent review changed completion policy:** `assistant.completed.content` is display-only in `RunPresentation`; no-delta completion currently does **not** speak. The lower-level buffer supports completion-only input, but Activity policy does not use it. This differs from the original no-delta requirement and needs parent resolution/documentation. Multiple assistant turns are supported by parent's added turn reset.
- Observed behavioral RED then GREEN for sentence buffering, abbreviations, completion, bounds, progress and suppression; tool-failure coverage is in the final suite. Tests are pure logic evidence, not phone or server proof.
- `JAVA_HOME=.toolchain/jdk ANDROID_HOME=.toolchain/android-sdk GRADLE_USER_HOME=.toolchain/gradle-home ./gradlew --no-daemon testDebugUnitTest assembleDebug lintDebug --console=plain`: **BUILD SUCCESSFUL**, 54 tasks.
- **23 JVM tests**, 0 failures/errors/skips (7 presentation, 6 sentence buffer, 10 existing). Lint **0 errors, 24 warnings** (inline UI/dependency polish remains).
- `apksigner verify --verbose`: **Verifies**, v2 true, 1 signer.
- APK `app/build/outputs/apk/debug/app-debug.apk`: **81,884,280 bytes**, SHA-256 `34fe3ba014897606a223071bc10fa110b7b14c8204a57f6433bf64d397fc139a`.

### Remaining phone checks

Parent/user previously confirmed the baseline full Vosk → remote Hermes → audible answer chain; this revision has not been exercised on S24. Review before installing. Validate actual streamed event ordering and tool statuses; first audible sentence before run completion; no repeat on completed; long answers; Stop mid-queue then later SSE; background/return and rotation; approval and stream/tool errors; next-send re-enable; offline Dutch voice missing/changed and airplane-mode local capture/TTS. JVM tests do not validate Android callbacks, engine queue cancellation, real phone assets, or live gateway semantics. Sentence splitting is heuristic (common abbreviations, no full linguistic parser); completed text corrections cannot retract already heard words. Progress seconds cover transport duration through final stream closure rather than per-tool duration.

## Embedded Vosk revision — 2026-11-21 CET

Executed using isolated `.toolchain/jdk`, `.toolchain/android-sdk`, `.toolchain/gradle-home`. `adb devices` returned an empty device list. No phone/emulator or live gateway was tested. Credentials/server/SSE client files were not modified by this revision; pre-existing dirty HermesClient and HermesClientTest changes were preserved.

### Observed TDD
- Model installer happy-path test: observed 1 test / 1 failure against explicit not-implemented stub, then GREEN.
- Path traversal test: 2 tests / 1 failure against unsafe extraction, then GREEN.
- Incomplete/checksum validity test: 3 tests / 1 failure, then GREEN.
- Capture-generation/accumulation test: 1 test / 1 failure against null-return stub, then GREEN in full suite.
- The initial unresolved-symbol test run was not counted as behavioral RED; a compiling stub was added and the real assertion failure observed.

### Final build verification
- `./gradlew --no-daemon testDebugUnitTest assembleDebug lintDebug --console=plain`: **BUILD SUCCESSFUL**, 54 tasks.
- **10 JVM tests**, 0 errors/failures/skips: model installer (3), stale capture callback/transcript accumulator (1), existing URL/SSE/HTTP tests (6).
- Lint: **0 errors, 27 warnings**. Inline UI strings, missing icon/dependency/native polish remain; no lint error suppression added.
- `apksigner verify --verbose`: **Verifies**, v2 true, one signer.
- APK: `app/build/outputs/apk/debug/app-debug.apk`, **81,874,972 bytes**.
- APK SHA-256: `9a473ae8930651640c5429cecb7e6d8ca10ab8f6e53bce5e4ebd0dddbe01993f`.
- APK ZIP inspection confirmed embedded official Dutch archive, 40,441,176 bytes, SHA-256 `039811c3b829de64e4f123a9f684a53784005b212a346ac0b899dc7efce2ed0a`; both Vosk and JNA native libraries for arm64-v8a are present, along with other upstream ABIs.
- Preparation script was exercised through the real official download and checksum validation. Missing/mismatched asset makes Gradle preBuild fail rather than silently producing an online-only APK.
- One verification rerun failed due to Gradle Kotlin `java` extension shadowing `java.security`; fixed with an explicit import, then the full build/signature check rerun successfully. Native stripping tool warns that upstream `.so` files are packaged as supplied.

Reports: `app/build/reports/tests/testDebugUnitTest/index.html`, `app/build/test-results/testDebugUnitTest/TEST-*.xml`, `app/build/reports/lint-results-debug.html`.

### Not verified / limitations
Native load, microphone access, Dutch accuracy, airplane-mode first launch, speech/TTS audibility, rapid Stop/new capture, permission revocation and background/rotation behavior still require S24 testing. Pure JVM tests cover installer and generation fence, not Android Activity wiring. Model preparation repeats on Activity creation, in its own cache directory to prevent concurrent recreation workers sharing partial extraction; clean destruction removes that directory, process death leaves reclaimable cache. TTS needs an installed offline Dutch voice. Chat remains remote after explicit Send. The original CI definition included model preparation but was not executed; no private CI workflow is included in this source snapshot. Parent review remains pending.

## Earlier baseline
The previous platform-SpeechRecognizer build had six passing JVM tests, successful assemble/lint/signature verification, but Dutch support on S24 failed with platform error 12. The Vosk revision removes that OEM recognition dependency; it does not claim runtime success without a connected phone.
