# Hermes Vox

Native Android voice client for the Hermes Agent ecosystem with offline wake word, hybrid speech-to-text, on-device speaker verification, and an end-to-end Whisper retraining pipeline.

- **Application ID:** `com.dkict.hermesvox`
- **Repository:** `https://github.com/unf0rg0tt3n/hermes-vox`

<p align="center">
  <img src="docs/assets/hermes-vox-demo.gif" width="340" alt="Hermes Vox Voice Client Demo" /><br>
  <em>Geanimeerde interactie: Handsfree standby, "Hé Hermes" wake-word, Vosk STT en lokale spraaksynthese.</em>
</p>

<p align="center">
  <img src="docs/assets/screenshot-main.png" width="23%" alt="Voice Interface" />
  <img src="docs/assets/screenshot-listening.png" width="23%" alt="Active Listening & Equalizer" />
  <img src="docs/assets/screenshot-settings.png" width="23%" alt="Instellingen & Offline Papiamentu TTS" />
  <img src="docs/assets/screenshot-voicematch.png" width="23%" alt="Voice Match Kalibratie" />
</p>

---

## Architecture & Features

### 1. Android Client (`app/`)
- **Multi-Language Support:** In *Opties → Spraak en afspelen → Taal*, select **Nederlands (NL)**, **English (EN)**, or **Papiamentu (PAP - Kòrsou/Boneiru)**:
  - **NL & EN:** Use local Android TTS offline voices and route dictation to standard Whisper (`/stt/v1/audio/transcriptions`).
  - **Papiamentu (PAP):** Routes dictation to the dedicated MMS ASR endpoint (`/speech/v1/audio/transcriptions`). Spraaksynthese (TTS) werkt volledig offline via een ingebedde **sherpa-onnx** VITS-runtime (`willwade/mms-tts-multilingual-models-onnx`, 108,7 MiB). Het model kan direct via de instellingen on-demand worden gedownload met een geanimeerde voortgangsbalk, offline worden getest via de "Test stem"-knop, of worden gewist via de "Stem verwijderen"-knop om de 108,7 MiB direct weer vrij te geven.
  - **Wake words & Voice Match:** Standby wake words (*"Hermes"*, *"Hé Hermes"*) and speaker verification remain 100% on-device and active across all language selections.
- **Offline Wake Word & Barge-In:** Embedded **Vosk Android 0.3.47** with `vosk-model-small-nl-0.22` handles continuous on-device wake-word detection (*"Hermes"*), silence detection (2s auto-send), and speech interruption (*"Stop"* or *"Hermes..."*).
- **Wake phrases:** In *Opties → Spraak en afspelen → Wakewoorden*, select **Hermes**, **Hé Hermes**, or **both** (default). The persisted choice updates both the local Vosk standby/barge-in grammar and phrase parser; `he hermes` and `hey hermes` are aliases for Hé Hermes. Only a phrase at the start with a complete word boundary wakes the app. Stop and follow-up commands remain available. This is a selection feature, not a Voice Match fix: enrolled profiles still require a speaker embedding and cosine similarity ≥ 0.50. A longer phrase does not guarantee an embedding, recognition, or acceptance; acoustic behavior needs owner testing on the phone.
- **Hybrid STT:** Vosk acts as the fast offline wake word and fallback recognizer; dictation audio is streamed at 16 kHz PCM to remote server-side Whisper (`/stt/v1/audio/transcriptions`) for high-accuracy recognition.
- **Voice Match & Speaker Verification:** Bundled 128-dimensional Vosk speaker model (`vosk-model-spk-0.4`). Onboarding wizard guides through 4 phonetic Dutch calibration sentences. Cosine similarity threshold (0.50) filters external voices and prevents the client from responding to its own TTS output.
- **Material Design 3 Voice Interface:** Central 80dp Voice-Orb with radial glow, dynamic equalizer waveforms, card layouts, and full dark-theme styling.
- **Categorized Settings Submenus:**
  - *Verbinding:* Gateway URL, Bearer token, and session ID management.
  - *Spraak en afspelen:* Voice selection (offline Dutch voices), speech rate (0.75x–2.00x), and AudioFocus policy (`AUDIOFOCUS_GAIN_TRANSIENT_EXCLUSIVE`).
  - *Voice Match:* Profile enrollment wizard, similarity threshold, and calibration status.
  - *Privacy en correcties:* Opt-in toggle, sample retention status, and the **Correction Dashboard** to review recognized audio, fix transcripts, and submit samples for model retraining.
- **Privacy & Storage Retention:** Audio recordings are stored in private app storage. Unsubmitted samples expire after 7 days (`MAX_AGE`). Submitting a sample pins the audio until the server retraining job has completed.

### 2. Retraining Server Stack (`retraining/`)
- **PostgreSQL 16 Storage:** Tracks audio samples, cryptographic digests, job leases, and model registry entries. Uses transaction advisory locks and `FOR UPDATE SKIP LOCKED` for concurrency safety.
- **Intake API Service (`retraining.service`):** FastAPI application listening on port `8017`. Enforces Bearer token authentication, PCM16 mono 16 kHz WAV validation, and idempotent replay handling.
- **Trainingsworker (`retraining.worker` & `retraining.training`):**
  - Fine-tunes `openai/whisper-small` (or configured base) using PyTorch and Hugging Face Transformers.
  - **Held-out WER Evaluation:** Evaluates candidates on unseen audio grouped by raw PCM digest to prevent train/test leakage.
  - **Nightly Window:** Enforces training strictly between **04:00 inclusive and 06:00 exclusive (Europe/Amsterdam)**. Outside this window, the worker idles safely. Ongoing training jobs reaching 06:00 are gracefully canceled (SIGTERM/SIGKILL) and fenced back to `queued` without losing samples.
  - **Model Registry:** Models are never automatically activated in production. Candidates are registered with WER metrics for manual review, promotion (`/registry/promote`), or rollback (`/registry/rollback`).

### 3. Papiamentu Speech Service (`services/papiamentu-speech/`)
Because OpenAI Whisper and faster-whisper lack native support for Papiamentu (no `pap` language token exists in the model), Papiamentu is served by an isolated dedicated service:
- **ASR:** Meta MMS-1B-all with Papiamentu adapter (`facebook/mms-1b-all`, adapter `pap`). Exposes `POST /speech/v1/audio/transcriptions`.
- **TTS:** Meta MMS-TTS Papiamentu (`facebook/mms-tts-pap`, VITS architecture, 16 kHz mono WAV, ~0.8s latency on CPU). Exposes `POST /speech/v1/audio/speech`.
- **Licensing:** The Meta MMS models are licensed under **Creative Commons Attribution-NonCommercial 4.0 International (CC-BY-NC 4.0)** for non-commercial homelab use.
- **Deployment:**
  ```bash
  cd services/papiamentu-speech
  docker compose -f docker-compose.speech.yml up -d
  ```

---

## Android App: Build & Installation

### Requirements
- **JDK 17** (e.g. Eclipse Temurin / OpenJDK 17)
- **Android SDK Platform 35** and **Build-Tools 35.0.0**
- Gradle Wrapper 8.9 (included)

### Toolchain & Models Preparation
```bash
# Set environment variables
export JAVA_HOME=/path/to/jdk17
export ANDROID_HOME=/path/to/android-sdk
export PATH="$JAVA_HOME/bin:$ANDROID_HOME/platform-tools:$PATH"

# Download and unpack Vosk models (ASR nl-0.22 and speaker model spk-0.4)
python3 scripts/prepare-model.py

# Download and verify sherpa-onnx Android runtime AAR for Papiamentu TTS
python3 scripts/prepare-pap-runtime.py
```

### Build & Test
```bash
# Run unit tests (98 JVM unit tests), build debug APK, and run lint
./gradlew testDebugUnitTest assembleDebug lintDebug

# Verify APK v2 signature
"$ANDROID_HOME/build-tools/35.0.0/apksigner" verify app/build/outputs/apk/debug/app-debug.apk
```

### Deploy to Android Device via ADB
```bash
# Connect over Wi-Fi ADB or USB
adb connect <DEVICE_IP>:<PORT>

# Install the APK preserving application data
adb -s <DEVICE_IP>:<PORT> install -r app/build/outputs/apk/debug/app-debug.apk

# Start the application
adb -s <DEVICE_IP>:<PORT> shell am start -n com.dkict.hermesvox/.MainActivity
```

---

## Retraining Stack: Deployment & Installation

The retraining service runs as an independent Docker Compose stack (recommended directory: `/opt/vox-retraining` on the server).

### 1. Directory Structure
```text
/opt/vox-retraining/
├── docker-compose.retrain.yml   # Compose configuration
├── Dockerfile                   # Multi-stage image build (API / Worker)
├── pyproject.toml               # Python dependencies
├── .env                         # Environment settings & secrets (0600)
├── tokens.json                  # Authorized Bearer tokens (0600)
└── data/
    ├── db/                      # PostgreSQL persistent data volume
    ├── artifacts/               # Model snapshots and training manifests
    └── cache/                   # Hugging Face model cache
```

### 2. Configuration (`.env` and `tokens.json`)
Create `/opt/vox-retraining/.env`:
```env
POSTGRES_USER=hermes
POSTGRES_PASSWORD=<STRONG_RANDOM_PASSWORD>
POSTGRES_DB=hermes_vox
DATABASE_URL=postgresql+psycopg://hermes:<STRONG_RANDOM_PASSWORD>@hermes-vox-db:5432/hermes_vox
ARTIFACT_ROOT=/data/artifacts
TRAIN_WINDOW_START=04:00
TRAIN_WINDOW_END=06:00
TRAIN_TIMEZONE=Europe/Amsterdam
BEARER_TOKEN=<STRONG_RANDOM_TOKEN>
```

Create `/opt/vox-retraining/tokens.json`:
```json
{
  "<STRONG_RANDOM_TOKEN>": "owner"
}
```

### 3. Launching the Stack
```bash
# Start database and API
docker compose -f docker-compose.retrain.yml up -d

# Start the worker (approved profile)
docker compose -f docker-compose.retrain.yml --profile vox-training-approved up -d
```

### 4. Verification & Testing
```bash
# Check container status
docker compose -f docker-compose.retrain.yml ps

# Test unauthenticated access (returns 401)
curl -i http://127.0.0.1:8017/jobs

# Test authenticated access (returns 200)
curl -i -H "Authorization: Bearer <STRONG_RANDOM_TOKEN>" http://127.0.0.1:8017/jobs
```

### 5. Hardware Acceleration (GPU)
The worker supports passing `/dev/dri/card0` and `/dev/dri/renderD128` (Intel Iris Xe / Gen Graphics). If the container environment lacks Intel oneAPI Compute Runtime, the worker automatically falls back to CPU execution within the configured night window (`04:00–06:00`).

---

## Mobile Client Setup

Once the stack is running:
1. Open **Hermes Vox** on your Android device.
2. Navigate to **Instellingen → Privacy en correcties**.
3. Fill in:
   - **Trainingsservice URL:** `http://<SERVER_IP>:8017`
   - **Trainingssleutel:** Your configured `<STRONG_RANDOM_TOKEN>`
   - Enable **Opt-in spraakfragmenten**.
4. When misrecognized speech occurs, open the **Correction Dashboard**, edit the text, and tap **Submit**. The sample is queued for nightly retraining.

---

## Security & Privacy Guidelines
- **Audio processing:** Wake words and Voice Match stay on-device. Server STT is enabled by default: dictation audio goes to your configured server, including handsfree auto-send. Disable server STT for local Vosk recognition. Correction uploads are a separate opt-in and require explicit submission; opting out of corrections does not disable server STT.
- **Credential Storage:** Gateway tokens on Android are stored encrypted in the Android Keystore (AES-GCM). Server bearer tokens are stored in strict permission files (`chmod 0600`).
- **No Automatic Activation:** Candidate Whisper models require explicit manual verification and promotion via the model registry before being deployed to the active speech recognition pipeline.

---

## License

This project is licensed under the **PolyForm Noncommercial License 1.0.0** (`LICENSE`).
You are free to view, use, modify, and share this software for noncommercial purposes. Commercial use, resale, and monetization are strictly prohibited.
