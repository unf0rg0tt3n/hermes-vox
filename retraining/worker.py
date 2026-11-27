"""Run separately from the API. Failed jobs require explicit retry."""
import hashlib
import os
import threading
import time
from pathlib import Path
from datetime import datetime
import re
from zoneinfo import ZoneInfo, ZoneInfoNotFoundError

from retraining.service import Store
from retraining.training import train


class TrainingWindow:
    def __init__(self, timezone='Europe/Amsterdam', start='04:00', end='06:00'):
        try:
            self.zone = ZoneInfo(timezone)
        except (ZoneInfoNotFoundError, ValueError) as e:
            raise ValueError('Invalid training timezone') from e
        if not all(re.fullmatch(r'[0-9]{2}:[0-9]{2}', v) for v in (start, end)):
            raise ValueError('Training window requires HH:MM')
        self.start = datetime.strptime(start, '%H:%M').time()
        self.end = datetime.strptime(end, '%H:%M').time()
        if self.start >= self.end:
            raise ValueError('Training window must start before end on the same day')

    @classmethod
    def from_env(cls):
        return cls(os.environ.get('TRAIN_TIMEZONE', 'Europe/Amsterdam'),
                   os.environ.get('TRAIN_WINDOW_START', '04:00'),
                   os.environ.get('TRAIN_WINDOW_END', '06:00'))

    def deadline(self, now):
        local = datetime.fromtimestamp(now, self.zone)
        if self.start <= local.time() < self.end:
            return datetime.combine(local.date(), self.end, self.zone).timestamp()
        return None


def run_once(store, trainer=train):
    job = store.claim()
    if not job:
        return False
    stop = threading.Event()
    lost = threading.Event()

    def renew():
        while not stop.wait(20):
            try:
                if not store.heartbeat(job):
                    lost.set()
                    return
            except Exception:
                lost.set()
                return

    thread = threading.Thread(target=renew, daemon=True)
    thread.start()
    try:
        directory = store.root / hashlib.sha256(job['id'].encode()).hexdigest() / job['claim']
        result = trainer(store.dataset(job), directory, base=os.environ.get('WHISPER_BASE', 'openai/whisper-small'),
                         steps=int(os.environ.get('TRAIN_STEPS', '10')), heartbeat=lambda: not lost.is_set())
        if lost.is_set() or not store.finish(job, result):
            raise RuntimeError('Lease lost; candidate not registered')
    except Exception as e:
        # Do not persist exception text (paths, transcripts, credentials).
        store.fail(job, type(e).__name__)
    finally:
        stop.set()
        thread.join()
    return True


def _train_child(connection, trainer, rows, directory, base, steps):
    try:
        result = trainer(rows, directory, base=base, steps=steps)
        connection.send(('ok', result))
    except Exception as e:
        connection.send(('error', type(e).__name__))
    finally:
        connection.close()


def run_scheduled_once(store, window=None, clock=time.time, trainer=train):
    """Production path: only the parent owns the claim and registers results."""
    import multiprocessing
    window = window or TrainingWindow.from_env()
    deadline = window.deadline(clock())
    if deadline is None:
        return False
    job = store.claim(claim_before=deadline)
    if not job:
        return False
    process = None
    receiver = sender = None
    deferred = False
    try:
        rows = store.dataset(job)
        directory = store.root / hashlib.sha256(job['id'].encode()).hexdigest() / job['claim']
        if clock() >= deadline:
            deferred = True
            return True
        context = multiprocessing.get_context('spawn')
        receiver, sender = context.Pipe(duplex=False)
        process = context.Process(target=_train_child, args=(sender, trainer, rows, directory,
            os.environ.get('WHISPER_BASE', 'openai/whisper-small'),
            int(os.environ.get('TRAIN_STEPS', '10'))))
        process.start()
        sender.close()
        # Monotonic budget also prevents a backwards wall-clock jump extending work.
        monotonic_end = time.monotonic() + max(0, deadline-clock())
        renew_at = time.monotonic() + 20
        while True:
            remaining = min(deadline-clock(), monotonic_end-time.monotonic())
            if remaining <= 0 or window.deadline(clock()) is None:
                deferred = True
                break
            if time.monotonic() >= renew_at:
                if not store.heartbeat(job):
                    raise RuntimeError('Lease lost')
                renew_at = time.monotonic() + 20
            if receiver.poll(min(.1, remaining)):
                status, result = receiver.recv()
                if clock() >= deadline or time.monotonic() >= monotonic_end:
                    deferred = True
                elif status != 'ok':
                    store.fail(job, result)
                elif not store.finish(job, result, finish_before=deadline):
                    deferred = True
                break
            if not process.is_alive():
                raise RuntimeError('Trainer exited without result')
    except Exception as e:
        store.fail(job, type(e).__name__)
    except BaseException:
        deferred = True
        raise
    finally:
        if process is not None and process.pid is not None:
            if process.is_alive():
                process.terminate()
                process.join(1)
                if process.is_alive():
                    process.kill()
            process.join()
            process.close()
        if receiver is not None:
            receiver.close()
        if sender is not None:
            sender.close()
        # Never release a claim while its child can still write artifacts.
        if deferred:
            store.defer(job)
    return True


def main():
    window = TrainingWindow.from_env()
    store = Store(os.environ['DATABASE_URL'], os.environ['ARTIFACT_ROOT'])
    while True:
        store.cleanup()
        if not run_scheduled_once(store, window):
            time.sleep(5)


if __name__ == '__main__':
    main()
