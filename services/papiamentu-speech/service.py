import io
import os
import soundfile as sf
import torch
from fastapi import FastAPI, File, Form, HTTPException, Header, UploadFile
from fastapi.responses import Response
from pydantic import BaseModel
from transformers import AutoProcessor, AutoTokenizer, VitsModel, Wav2Vec2ForCTC

app = FastAPI(title="Hermes Vox Papiamentu Speech Service", version="1.0.0")

BEARER_TOKEN = os.getenv("SPEECH_API_TOKEN", "").strip()

DEVICE = "cuda" if torch.cuda.is_available() else "cpu"

# Lazy-loaded models
asr_processor = None
asr_model = None
tts_tokenizer = None
tts_model = None

def get_asr():
    global asr_processor, asr_model
    if asr_processor is None or asr_model is None:
        model_id = "facebook/mms-1b-all"
        asr_processor = AutoProcessor.from_pretrained(model_id)
        asr_model = Wav2Vec2ForCTC.from_pretrained(model_id).to(DEVICE)
        asr_processor.tokenizer.set_target_lang("pap")
        asr_model.load_adapter("pap")
    return asr_processor, asr_model

def get_tts():
    global tts_tokenizer, tts_model
    if tts_tokenizer is None or tts_model is None:
        model_id = "facebook/mms-tts-pap"
        tts_tokenizer = AutoTokenizer.from_pretrained(model_id)
        tts_model = VitsModel.from_pretrained(model_id).to(DEVICE)
    return tts_tokenizer, tts_model

def verify_token(authorization: str | None = Header(None)):
    if BEARER_TOKEN:
        if not authorization or not authorization.startswith("Bearer "):
            raise HTTPException(status_code=401, detail="Unauthorized")
        token = authorization.split("Bearer ", 1)[1].strip()
        if token != BEARER_TOKEN:
            raise HTTPException(status_code=401, detail="Invalid token")

@app.get("/health")
def health():
    return {"status": "ok", "service": "papiamentu-speech", "device": DEVICE}

@app.post("/speech/v1/audio/transcriptions")
@app.post("/v1/audio/transcriptions")
async def transcribe(
    file: UploadFile = File(...),
    model: str = Form("facebook/mms-1b-all"),
    language: str = Form("pap"),
    prompt: str = Form(""),
    authorization: str | None = Header(None)
):
    verify_token(authorization)
    contents = await file.read()
    try:
        audio_data, sample_rate = sf.read(io.BytesIO(contents))
        if audio_data.ndim > 1:
            audio_data = audio_data.mean(axis=1)
        if sample_rate != 16000:
            import librosa
            audio_data = librosa.resample(audio_data, orig_sr=sample_rate, target_sr=16000)
    except Exception as e:
        raise HTTPException(status_code=400, detail=f"Invalid audio format: {e}")

    processor, asr = get_asr()
    inputs = processor(audio_data, sampling_rate=16000, return_tensors="pt")
    inputs = {k: v.to(DEVICE) for k, v in inputs.items()}
    with torch.no_grad():
        outputs = asr(**inputs).logits
    predicted_ids = torch.argmax(outputs, dim=-1)
    transcription = processor.batch_decode(predicted_ids)[0]
    return {"text": transcription.strip()}

class SpeechRequest(BaseModel):
    input: str
    model: str = "facebook/mms-tts-pap"
    voice: str = "facebook/mms-tts-pap"
    response_format: str = "wav"

@app.post("/speech/v1/audio/speech")
@app.post("/v1/audio/speech")
def synthesize(req: SpeechRequest, authorization: str | None = Header(None)):
    verify_token(authorization)
    text = req.input.strip()
    if not text:
        raise HTTPException(status_code=400, detail="Empty text input")

    tokenizer, tts = get_tts()
    inputs = tokenizer(text, return_tensors="pt")
    inputs = {k: v.to(DEVICE) for k, v in inputs.items()}
    with torch.no_grad():
        output = tts(**inputs).waveform

    audio_arr = output.squeeze().cpu().numpy()
    out_buf = io.BytesIO()
    sf.write(out_buf, audio_arr, samplerate=tts.config.sampling_rate, format="WAV", subtype="PCM_16")
    wav_bytes = out_buf.getvalue()
    return Response(content=wav_bytes, media_type="audio/wav")
