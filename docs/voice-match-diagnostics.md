# Voice Match rejection investigation

## Verified code path

Enrollment uses full dictation and four long sentences. Grammar commands use independent final-result speaker vectors. Before this change an enrolled profile plus a missing `spk` field was silently rejected at the grammar gate, indistinguishable from a different speaker. The default cosine threshold remains 0.50; there is no user-adjustable threshold wired in this source. No stored credentials, profiles, audio, or vectors were read or changed for this investigation.

Upstream Vosk `src/recognizer.cc` (`GetSpkVector`, inspected on master) requires at least 50 non-silence feature frames before extracting a speaker vector. This supports, but does NOT prove on this phone, the short-wake-word hypothesis. Some Vosk result paths omit `spk_frames` together with `spk`; `frames=unavailable` is intentional, not zero frames. The Android artifact is 0.3.47; the upstream master reference is not a claim of exact binary source provenance.

## Ranked hypotheses / next evidence

1. A short `Hermes` final lacks a speaker embedding: expect `missing_embedding`; a longer uninterrupted phrase may produce `matched`.
2. Short-command versus long-enrollment embeddings differ: expect `different_speaker` with a similarity below 0.50 even though an embedding exists. Requires actual owner speech; no threshold tuning without evidence.
3. Mode/callback transition around enrollment: no evidence yet; if no grammar decision is logged, inspect capture/mode state before touching the profile. Current patch does not claim to solve stale callbacks.

## Installed diagnostic change

`HermesVoxVoiceMatch` logs allowlisted reason, available speaker-frame count, and cosine similarity only. It never logs transcripts, vectors, or PCM. Rejections remain fail-closed and now show a Dutch status message. Existing profile, threshold, and authentication remain intact. This repairs silent failure observability, not yet the unverified acoustic cause.

## Reproduction (human speech still required)

Open Hermes Vox with Handsfree enabled, leave Voice Match enrolled, and wait for standby. Say `Hermes` once, wait about 3 seconds, then say `Hé Hermes, ik wil iets vragen` naturally as one phrase. Do not reenroll or clear data. Capture only (replace the documentation-only device address with your authorized ADB endpoint):

```
.toolchain/android-sdk/platform-tools/adb -s 192.0.2.26:45111 logcat -d -s HermesVoxVoiceMatch:I '*:S'
```

Missing-embedding versus low-similarity decisions distinguish hypotheses 1 and 2. No logged decision requires investigating recognition/mode rather than weakening speaker verification.

## Verification

Test-first: `VoiceMatchDiagnosticsTest` initially failed because `evaluate` was missing; the second wiring test then failed until speaker-frame propagation and rejection feedback were connected. `./gradlew testDebugUnitTest assembleDebug lintDebug` passed (77 tests, zero failures/errors/skips). APK verified using v2 signatures; chained `adb install -r` succeeded, then `MainActivity` launched with a new live process. Live owner-speech recognition has NOT been verified.
