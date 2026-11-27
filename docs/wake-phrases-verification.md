# Wake phrase selection milestone

- Select Hermes, Hé Hermes, or both (default) under Opties → Spraak en afspelen → Wakewoorden. Stable persisted values feed both state parser and live Vosk grammar; grammar updates run on its audio worker.
- RED/GREEN cycles: exact leading boundaries; per-selection standby/barge-in + payload/Stop; grammar generation; persistence and native wiring. New API cycles initially failed compilation on missing feature symbols, followed by passing full tests.
- Verified: 81 JVM tests, zero failures/errors; assembleDebug; lintDebug (zero errors, 86 warnings: 81 SetTextI18n, 2 ObsoleteSdkInt, 2 MonochromeLauncherIcon, 1 ClickableViewAccessibility); APK v2 signature.
- Installed with `install -r` preserving data at the user-authorized current endpoint; launch succeeded. Version remains 0.1.0 / code 1. Current PID 12791 emitted offline local Dutch TTS initialization; no current-process AndroidRuntime fatal seen in targeted logs.
- No Voice Match profile was read, changed, or cleared. Threshold remains 0.50 and missing embeddings remain rejected for enrolled profiles. No acoustic success claimed; owner wake/barge-in testing remains required. Native settings rendering/persistence on phone not yet manually exercised (UI dump did not expose settings controls).
- Independent reviewer tooling was unavailable in this subagent; parent review remains pending. Commit/push requested on feat/correction-retraining, no merge authorized.
