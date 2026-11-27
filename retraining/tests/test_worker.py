import base64
import time
import pytest
from sqlalchemy import select, update
from retraining.service import Store, jobs, samples
from retraining.tests.test_pipeline import wav


def submit(s, n):
    return s.submit('example-user', dict(id=f'{n:032x}', profile='p', original='een', corrected='twee', model='small', consent=True, audio=base64.b64encode(wav()+b'\0'*n).decode()))


def test_claim_fencing_retry_and_success_unpins(tmp_path):
    s = Store('sqlite:///'+str(tmp_path/'db'), tmp_path/'data')
    submit(s, 1)
    first = s.claim(now=100, lease_seconds=10)
    assert first is not None
    assert s.claim(now=109) is None
    second = s.claim(now=110)
    assert second['claim'] != first['claim']
    assert not s.finish(first, {'artifact': 'stale'}, now=111)
    assert s.fail(second, 'trainer failed', now=111)
    assert s.cleanup(now=time.time()+8*86400) == 0
    assert s.retry(second['id'], 'example-user')
    third = s.claim(now=112)
    assert s.finish(third, {'artifact': 'candidate', 'wer': 0.5}, now=113)
    assert s.cleanup(now=time.time()+8*86400) == 1
    with s.engine.connect() as c:
        assert c.execute(select(samples.c.audio)).scalar() is None


def test_expired_window_cannot_claim_queued_or_expired_jobs(tmp_path):
    s = Store('sqlite:///'+str(tmp_path/'db'), tmp_path/'data')
    submit(s, 1)
    assert s.claim(claim_before=time.time()-1) is None
    running = s.claim(now=100, lease_seconds=1)
    assert s.claim(claim_before=time.time()-1) is None
    with s.engine.connect() as c:
        row = c.execute(select(jobs)).mappings().one()
        assert row['claim'] == running['claim'] and row['attempt'] == 1


def test_late_result_is_not_registered(tmp_path):
    s = Store('sqlite:///'+str(tmp_path/'db'), tmp_path/'data')
    submit(s, 1)
    job = s.claim()
    assert not s.finish(job, {'artifact': 'late'}, finish_before=time.time()-1)
    with s.engine.connect() as c:
        assert c.execute(select(jobs.c.state)).scalar() == 'running'
        assert c.execute(select(samples.c.trained)).scalar() == 0


def test_window_requeue_is_fenced_and_preserves_snapshot(tmp_path):
    s = Store('sqlite:///'+str(tmp_path/'db'), tmp_path/'data')
    submit(s, 1)
    first = s.claim(now=100, lease_seconds=10)
    second = s.claim(now=110)
    assert not s.defer(first, now=111)
    assert s.defer(second, now=111)
    assert not s.finish(second, {'artifact': 'partial'}, now=112)
    with s.engine.connect() as c:
        row = c.execute(select(jobs)).mappings().one()
        assert row['state'] == 'queued'
        assert row['claim'] is None and row['lease'] == 0
        assert row['result'] is None
        assert row['dataset'] == second['dataset']
        sample = c.execute(select(samples)).mappings().one()
        assert sample['audio'] and sample['trained'] == 0
    assert s.cleanup(now=time.time()+8*86400) == 0
    third = s.claim(now=112)
    assert third['dataset'] == second['dataset']
    assert third['claim'] != second['claim']
    assert not s.defer(second, now=113)


def test_dataset_version_is_immutable_and_no_audio_leakage(tmp_path):
    from retraining.training import split_dataset, wer
    rows = [{'key': str(i), 'digest': str(i//2), 'payload': '{}'} for i in range(20)]
    train, held = split_dataset(rows)
    assert {r['digest'] for r in train}.isdisjoint({r['digest'] for r in held})
    assert train and held
    assert wer(['de rode peer'], ['de peer']) == pytest.approx(1/3)
    assert wer(['een'], ['twee']) == 1
