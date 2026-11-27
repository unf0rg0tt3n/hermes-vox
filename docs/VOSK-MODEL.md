# Bundled Dutch Vosk model

- Official archive: https://alphacephei.com/vosk/models/vosk-model-small-nl-0.22.zip
- Catalog: https://alphacephei.com/vosk/models — Dutch row identifies **vosk-model-small-nl-0.22**, 39M, "Lightweight model for Dutch", **Apache 2.0**. Retrieved 2026-11-21 CET.
- Actual downloaded size: **40,441,176 bytes**.
- SHA-256: `039811c3b829de64e4f123a9f684a53784005b212a346ac0b899dc7efce2ed0a` (computed from the retrieved archive; not a separately signed publisher checksum).
- Upstream archive retained unmodified, including its README with evaluation WERs (22.45 Common Voice, 26.80 TV). No accuracy promise for this phone/user.
- `scripts/prepare-model.py` downloads and verifies the archive into ignored `app/src/main/assets/`. Gradle refuses a missing/mismatched archive. The APK includes it; the phone never downloads it. Run the preparation script before CI builds too.
- `ModelInstaller` independently verifies the pinned archive hash, rejects unsafe paths and incomplete model layouts, stages extraction, then publishes the private model directory. It runs away from the UI, repeating on Activity creation rather than trusting a possibly partial previous install.
- Runtime dependencies verified against Maven Central: `com.alphacephei:vosk-android:0.3.47@aar`, `net.java.dev.jna:jna:5.13.0@aar`. Vosk POM specifies this JNA AAR. Vosk is Apache 2.0; JNA is dual LGPL 2.1/Apache 2.0 (Apache option).
- License and attribution are included in the APK assets: `APACHE-2.0.txt`, `VOSK-MODEL-NOTICE.txt`.
- API implementation was checked against the **published 0.3.47 sources JAR**, especially SpeechService: `stop()` joins and posts final results; `cancel()` pauses/joins; `shutdown()` releases AudioRecord but does not close Recognizer. Our worker therefore orders cancel → shutdown → recognizer.close → model.close. Timeout explicitly obtains the pending final result. Main-thread capture generations reject late results after cancellation/new capture.

No connected device was available. JVM tests do not exercise native loading, Android microphone calls or Dutch audio accuracy. Confirm an airplane-mode first launch and capture on S24 before treating runtime behavior as verified. Older native AARs may have device/page-size compatibility limits; runtime native-load failures remain typing-only, never cloud fallback.
