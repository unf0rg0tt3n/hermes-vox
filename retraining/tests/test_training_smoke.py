import io
import json
import wave
import pytest
from retraining.training import train, split_dataset, wer


def generate_wav(duration_s=0.5, freq=440):
    import math
    b = io.BytesIO()
    samples = int(16000 * duration_s)
    with wave.open(b, 'wb') as w:
        w.setparams((1, 2, 16000, 0, 'NONE', 'not compressed'))
        frames = bytearray()
        for i in range(samples):
            v = int(10000 * math.sin(2 * math.pi * freq * i / 16000))
            frames.extend((v & 0xffff).to_bytes(2, 'little', signed=False))
        w.writeframes(frames)
    return b.getvalue()


def test_real_whisper_tiny_gradient_smoke(tmp_path):
    rows = [
        {'key': 'k1', 'payload': json.dumps({'corrected': 'hallo hermes'}), 'audio': generate_wav(0.5, 440)},
        {'key': 'k2', 'payload': json.dumps({'corrected': 'stop hermes'}), 'audio': generate_wav(0.5, 880)},
        {'key': 'k3', 'payload': json.dumps({'corrected': 'start de lampen'}), 'audio': generate_wav(0.5, 660)},
    ]
    out = tmp_path / 'out'
    res = train(rows, out, base='openai/whisper-tiny', steps=2)
    assert res['steps'] == 2
    assert len(res['losses']) == 2
    assert all(l > 0 for l in res['losses'])
    assert (out / 'model' / 'model.safetensors').exists()
    assert (out / 'model' / 'config.json').exists()
    assert (out / 'metrics.json').exists()
    assert res['promoted'] is False
