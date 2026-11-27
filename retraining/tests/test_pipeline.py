import io
import wave
from concurrent.futures import ThreadPoolExecutor
import pytest
from fastapi.testclient import TestClient


def wav():
    b = io.BytesIO()
    with wave.open(b, 'wb') as w:
        w.setparams((1, 2, 16000, 0, 'NONE', 'not compressed'))
        w.writeframes(b'\0\0' * 1600)
    return b.getvalue()


def test_authenticated_bounded_idempotent_submission(tmp_path):
    from retraining.service import create_app
    c = TestClient(create_app('sqlite:///' + str(tmp_path/'db'), tmp_path/'data', {'secret': 'example-user'}, 'admin'))
    metadata = {'id': 'a'*32, 'profile': 'profile1', 'original': 'peren', 'corrected': 'veren', 'model': 'small', 'consent': True}
    import json, base64
    payload = dict(metadata, audio=base64.b64encode(wav()).decode())
    assert c.post('/samples', json=payload).status_code == 401
    headers = {'Authorization': 'Bearer secret'}
    r = c.post('/samples', json=payload, headers=headers)
    assert r.status_code == 200, r.text
    assert c.post('/samples', json=payload, headers=headers).json() == r.json()
    assert c.get('/jobs', headers=headers).json()[0]['state'] == 'queued'
    assert c.post('/samples', json=dict(payload, corrected='anders'), headers=headers).status_code == 409
    assert c.post('/samples', json=dict(payload, id='b'*32, consent=False), headers=headers).status_code == 422
    assert c.post('/samples', json=dict(payload, id='b'*32, audio='!'), headers=headers).status_code == 422
