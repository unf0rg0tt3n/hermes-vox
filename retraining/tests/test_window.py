from datetime import datetime, timezone

import pytest

from retraining import worker


def stamp(value):
    return datetime.fromisoformat(value).replace(tzinfo=timezone.utc).timestamp()


@pytest.mark.parametrize('day,start,end', [
    ('2026-01-15', '03:00', '05:00'),
    ('2026-07-15', '02:00', '04:00'),
    ('2026-03-29', '02:00', '04:00'),
    ('2026-10-25', '03:00', '05:00'),
])
def test_amsterdam_boundaries_in_utc(day, start, end):
    window = worker.TrainingWindow()
    first, last = stamp(f'{day}T{start}'), stamp(f'{day}T{end}')
    assert window.deadline(first - .001) is None
    assert window.deadline(first) == last
    assert window.deadline(last - .001) == last
    assert window.deadline(last) is None


@pytest.mark.parametrize('config', [
    {'timezone': 'Mars/Olympus'}, {'timezone': ''},
    {'start': '4:00'}, {'start': '24:00'}, {'end': ''},
    {'start': '06:00', 'end': '04:00'}, {'start': '04:00', 'end': '04:00'},
])
def test_invalid_window_fails_closed(config):
    with pytest.raises(ValueError):
        worker.TrainingWindow(**config)


def test_window_from_environment(monkeypatch):
    monkeypatch.setenv('TRAIN_TIMEZONE', 'UTC')
    monkeypatch.setenv('TRAIN_WINDOW_START', '01:30')
    monkeypatch.setenv('TRAIN_WINDOW_END', '02:30')
    window = worker.TrainingWindow.from_env()
    assert window.deadline(stamp('2026-07-15T01:30')) == stamp('2026-07-15T02:30')
    monkeypatch.setenv('TRAIN_WINDOW_END', '')
    with pytest.raises(ValueError):
        worker.TrainingWindow.from_env()


@pytest.mark.parametrize('when', ['2026-07-15T01:59:59', '2026-07-15T04:00:00'])
def test_real_worker_does_not_claim_outside_window(tmp_path, when):
    from retraining.service import Store, jobs
    from retraining.tests.test_worker import submit
    from sqlalchemy import select
    store = Store('sqlite:///'+str(tmp_path/'db'), tmp_path/'data')
    submit(store, 1)
    assert not worker.run_scheduled_once(store, clock=lambda: stamp(when))
    with store.engine.connect() as c:
        job = c.execute(select(jobs)).mappings().one()
        assert job['state'] == 'queued' and job['attempt'] == 0


def slow_trainer(rows, output, **kwargs):
    import signal
    import time
    from pathlib import Path
    signal.signal(signal.SIGTERM, signal.SIG_IGN)
    Path(output).mkdir(parents=True)
    (Path(output)/'started').write_text('partial')
    time.sleep(30)  # Simulates a gradient step that never calls heartbeat.
    return {'artifact': 'must-not-register'}


class ShortWindow:
    def __init__(self):
        import time
        self.end = time.time() + 1.5

    def deadline(self, now):
        return self.end if now < self.end else None


def test_deadline_kills_uncooperative_training_and_requeues(tmp_path):
    import multiprocessing
    import time
    from retraining.service import Store, jobs, samples
    from retraining.tests.test_worker import submit
    from sqlalchemy import select
    store = Store('sqlite:///'+str(tmp_path/'db'), tmp_path/'data')
    submit(store, 1)
    started = time.monotonic()
    assert worker.run_scheduled_once(store, window=ShortWindow(), trainer=slow_trainer)
    assert time.monotonic() - started < 5
    assert list((tmp_path/'data').rglob('started'))
    assert not multiprocessing.active_children()
    with store.engine.connect() as c:
        job = c.execute(select(jobs)).mappings().one()
        assert job['state'] == 'queued' and job['result'] is None
        assert job['claim'] is None and job['dataset']
        sample = c.execute(select(samples)).mappings().one()
        assert sample['trained'] == 0 and sample['audio']


def quick_trainer(rows, output, **kwargs):
    return {'artifact': str(output), 'steps': 1}


def broken_trainer(rows, output, **kwargs):
    raise ValueError('private transcript should not be stored')


@pytest.mark.parametrize('trainer,state', [(quick_trainer, 'succeeded'), (broken_trainer, 'failed')])
def test_scheduled_subprocess_result_handling(tmp_path, trainer, state):
    from retraining.service import Store, jobs, samples
    from retraining.tests.test_worker import submit
    from sqlalchemy import select
    store = Store('sqlite:///'+str(tmp_path/'db'), tmp_path/'data')
    submit(store, 1)
    assert worker.run_scheduled_once(store, window=ShortWindow(), trainer=trainer)
    with store.engine.connect() as c:
        job = c.execute(select(jobs)).mappings().one()
        assert job['state'] == state
        assert bool(job['result']) == (state == 'succeeded')
        assert job['error'] == (None if state == 'succeeded' else 'ValueError')
        assert c.execute(select(samples.c.trained)).scalar() == (state == 'succeeded')


def test_main_uses_window_gate_and_invalid_config_precedes_store(monkeypatch):
    calls = []
    class FakeStore:
        def __init__(self, *args):
            calls.append('store')
        def cleanup(self):
            pass
    def scheduled(store, window):
        calls.append(window.zone.key)
        raise KeyboardInterrupt
    monkeypatch.setenv('DATABASE_URL', 'unused')
    monkeypatch.setenv('ARTIFACT_ROOT', 'unused')
    monkeypatch.setattr(worker, 'Store', FakeStore)
    monkeypatch.setattr(worker, 'run_scheduled_once', scheduled)
    with pytest.raises(KeyboardInterrupt):
        worker.main()
    assert calls == ['store', 'Europe/Amsterdam']
    calls.clear()
    monkeypatch.setenv('TRAIN_WINDOW_START', 'bad')
    with pytest.raises(ValueError):
        worker.main()
    assert not calls
