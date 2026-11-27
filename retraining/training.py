"""Real Whisper gradient updates and held-out decoding; never activates a model."""
import hashlib
import io
import json
import wave
from pathlib import Path


def split_dataset(rows):
    # Group exact PCM, independent of transcript/id, to prevent duplicate-audio leakage.
    groups = sorted({r['digest'] for r in rows})
    if len(groups) < 2:
        raise ValueError('Need at least two distinct recordings for held-out evaluation')
    held = set(groups[::5])
    return ([r for r in rows if r['digest'] not in held], [r for r in rows if r['digest'] in held])


def wer(references, predictions):
    errors = words = 0
    for reference, prediction in zip(references, predictions, strict=True):
        a, b = reference.lower().split(), prediction.lower().split()
        prev = list(range(len(b)+1))
        for i, word in enumerate(a, 1):
            curr = [i]
            for j, other in enumerate(b, 1):
                curr.append(min(prev[j]+1, curr[-1]+1, prev[j-1]+(word != other)))
            prev = curr
        errors += prev[-1]
        words += len(a)
    if not words:
        raise ValueError('Empty evaluation reference')
    return errors/words


def train(rows, output, base='openai/whisper-small', steps=10, heartbeat=lambda: True):
    import numpy as np
    import torch
    from transformers import WhisperProcessor, WhisperForConditionalGeneration
    if steps < 1:
        raise ValueError('Training steps must be positive')
    # Stable audio group digest, not payload digest (corrections may differ).
    rows = [dict(r, digest=hashlib.sha256(r['audio'][44:]).hexdigest()) for r in rows]
    training, held = split_dataset(rows)
    output = Path(output)
    output.mkdir(parents=True, exist_ok=False, mode=0o700)
    manifest = {k: [dict(key=r['key'], sha256=r['digest'], transcript=json.loads(r['payload'])['corrected']) for r in v]
                for k, v in [('train', training), ('held_out', held)]}
    encoded = json.dumps(manifest, sort_keys=True).encode()
    (output/'dataset.json').write_bytes(encoded)
    processor = WhisperProcessor.from_pretrained(base, language='Dutch', task='transcribe')
    model = WhisperForConditionalGeneration.from_pretrained(base)
    device = 'cuda' if torch.cuda.is_available() else 'cpu'
    model.to(device)
    model.config.use_cache = False
    model.generation_config.language = 'nl'
    model.generation_config.task = 'transcribe'
    model.generation_config.forced_decoder_ids = None

    def features(row):
        with wave.open(io.BytesIO(row['audio'])) as w:
            pcm = np.frombuffer(w.readframes(w.getnframes()), dtype='<i2').astype(np.float32)/32768
        return processor(pcm, sampling_rate=16000, return_tensors='pt').input_features.to(device)

    def evaluate():
        model.eval()
        with torch.no_grad():
            predictions = [processor.batch_decode(model.generate(features(r), max_new_tokens=128), skip_special_tokens=True)[0] for r in held]
        return wer([json.loads(r['payload'])['corrected'] for r in held], predictions)

    baseline = evaluate()
    optimizer = torch.optim.AdamW(model.parameters(), lr=1e-5)
    losses = []
    for step in range(steps):
        if not heartbeat():
            raise RuntimeError('Job lease lost')
        row = training[step % len(training)]
        labels = processor.tokenizer(json.loads(row['payload'])['corrected'], return_tensors='pt').input_ids.to(device)
        model.train()
        optimizer.zero_grad()
        loss = model(input_features=features(row), labels=labels).loss
        if not torch.isfinite(loss):
            raise RuntimeError('Non-finite training loss')
        loss.backward()
        optimizer.step()
        losses.append(float(loss.detach().cpu()))
    candidate = evaluate()
    model.save_pretrained(output/'model', safe_serialization=True)
    processor.save_pretrained(output/'model')
    result = dict(artifact=str(output/'model'), base=base, steps=steps, losses=losses,
                  baseline_wer=baseline, wer=candidate, held_out=len(held), training=len(training),
                  dataset_sha256=hashlib.sha256(encoded).hexdigest(), promoted=False)
    (output/'metrics.json').write_text(json.dumps(result))
    return result
