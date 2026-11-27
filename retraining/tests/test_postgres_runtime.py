"""Real PostgreSQL regression tests; run in a disposable DB, never production."""
import base64
import io
import os
import threading
import time
import unittest
import uuid
import wave
from concurrent.futures import ThreadPoolExecutor
from fastapi import HTTPException
from sqlalchemy import select, func
from retraining.service import Store, samples, jobs

@unittest.skipUnless(os.environ.get('DATABASE_URL', '').startswith('postgresql'), 'requires disposable PostgreSQL')
class PostgresRuntime(unittest.TestCase):
    def setUp(self):
        self.store = Store(os.environ['DATABASE_URL'], '/smoke/artifacts')
        self.owner = uuid.uuid4().hex
        b = io.BytesIO()
        with wave.open(b, 'wb') as w:
            w.setnchannels(1); w.setsampwidth(2); w.setframerate(16000)
            w.writeframes(b'\0'*3200)
        self.payload = dict(id=uuid.uuid4().hex, profile='synthetic', original='test',
                            corrected='test', model='smoke', consent=True,
                            audio=base64.b64encode(b.getvalue()).decode())

    def assert_single(self):
        with self.store.engine.connect() as c:
            for table in [samples, jobs]:
                self.assertEqual(c.execute(select(func.count()).select_from(table).where(table.c.owner==self.owner)).scalar(), 1)

    def test_duplicate_submit(self):
        first = self.store.submit(self.owner, self.payload)
        self.assertEqual(self.store.submit(self.owner, self.payload), first)
        self.assert_single()
        with self.assertRaises(HTTPException) as raised:
            self.store.submit(self.owner, dict(self.payload, corrected='different'))
        self.assertEqual(raised.exception.status_code, 409)
        self.assert_single()

    def test_concurrent_duplicate_submit(self):
        barrier = threading.Barrier(8)
        def submit(_):
            barrier.wait(timeout=10)
            return self.store.submit(self.owner, self.payload)
        with ThreadPoolExecutor(max_workers=8) as pool:
            results = list(pool.map(submit, range(8)))
        self.assertTrue(all(r==results[0] for r in results))
        self.assert_single()

    def test_deadline_claim_finish_and_fenced_requeue(self):
        self.store.submit(self.owner, self.payload)
        # Isolate this test from jobs queued by other tests.
        with self.store.engine.begin() as c:
            c.execute(jobs.delete().where(jobs.c.owner!=self.owner))
        self.assertIsNone(self.store.claim(claim_before=time.time()-1))
        job = self.store.claim(claim_before=time.time()+60)
        self.assertIsNotNone(job)
        self.assertFalse(self.store.finish(job, {}, finish_before=time.time()-1))
        self.assertTrue(self.store.defer(job))
        self.assertFalse(self.store.defer(job))
        next_job = self.store.claim(claim_before=time.time()+60)
        assert next_job is not None
        self.assertNotEqual(job['claim'], next_job['claim'])
        self.assertFalse(self.store.finish(job, {}, finish_before=time.time()+60))
        self.assertTrue(self.store.finish(next_job, {}, finish_before=time.time()+60))

if __name__=='__main__':
    unittest.main(verbosity=2)
