"""Authenticated correction intake. Audio is atomic with metadata in the database."""
import base64
import hashlib
import hmac
import io
import json
import os
import re
import time
import uuid
import wave
from pathlib import Path

from fastapi import FastAPI, HTTPException, Request
from sqlalchemy import (create_engine, MetaData, Table, Column, String, LargeBinary,
                        Float, Integer, Text, select, insert)

metadata = MetaData()
samples = Table('samples', metadata,
    Column('key', String, primary_key=True), Column('owner', String, nullable=False),
    Column('profile', String, nullable=False), Column('digest', String, nullable=False),
    Column('payload', Text, nullable=False), Column('audio', LargeBinary),
    Column('created', Float, nullable=False), Column('trained', Integer, nullable=False, default=0))
jobs = Table('jobs', metadata,
    Column('id', String, primary_key=True), Column('owner', String, nullable=False),
    Column('profile', String, nullable=False), Column('state', String, nullable=False),
    Column('lease', Float, nullable=False, default=0), Column('claim', String),
    Column('attempt', Integer, nullable=False, default=0), Column('dataset', Text),
    Column('result', Text), Column('error', String))
versions = Table('schema_versions', metadata, Column('version', Integer, primary_key=True))
registry = Table('registry', metadata, Column('owner', String, primary_key=True),
                 Column('job', String, nullable=False), Column('previous', String))


class Store:
    def __init__(self, url, root):
        self.engine = create_engine(url)
        self.root = Path(root)
        self.root.mkdir(parents=True, exist_ok=True, mode=0o700)
        # Explicit versioned migration, serialized across API/worker startup on PostgreSQL.
        with self.engine.begin() as c:
            if self.engine.dialect.name == 'postgresql':
                c.exec_driver_sql('SELECT pg_advisory_xact_lock(41872931)')
            metadata.create_all(c)
            if c.execute(select(versions)).first() is None:
                c.execute(insert(versions).values(version=1))
            if c.execute(select(versions.c.version)).scalar() != 1:
                raise RuntimeError('Unsupported schema version')

    def submit(self, owner, p):
        required = ['id', 'profile', 'original', 'corrected', 'model', 'audio']
        if not all(isinstance(p.get(k), str) for k in required) or p.get('consent') is not True:
            raise HTTPException(422, 'Consent and complete correction required')
        if not re.fullmatch('[a-f0-9]{32}', p['id']) or not re.fullmatch('[a-zA-Z0-9_-]{1,128}', p['profile']):
            raise HTTPException(422, 'Invalid identifier')
        if any(not p[k].strip() or len(p[k]) > 2000 for k in ['original', 'corrected', 'model']):
            raise HTTPException(422, 'Invalid transcript/model')
        try:
            audio = base64.b64decode(p['audio'], validate=True)
            with wave.open(io.BytesIO(audio)) as w:
                assert (w.getnchannels(), w.getsampwidth(), w.getframerate(), w.getcomptype()) == (1, 2, 16000, 'NONE')
                assert 1600 <= w.getnframes() <= 480000
                assert len(w.readframes(w.getnframes())) == w.getnframes()*2
            assert len(audio) <= 960044
        except Exception:
            raise HTTPException(422, 'Expected 0.1–30s PCM16 mono 16kHz WAV') from None
        canonical = json.dumps({k: p[k] for k in required if k != 'audio'}, sort_keys=True)
        digest = hashlib.sha256(canonical.encode()+audio).hexdigest()
        key = owner + ':' + p['id']
        with self.engine.begin() as c:
            # ON CONFLICT is supported by both production PostgreSQL and test SQLite.
            from sqlalchemy.dialects.postgresql import insert as pg_insert
            from sqlalchemy.dialects.sqlite import insert as sqlite_insert
            ins = pg_insert if self.engine.dialect.name == 'postgresql' else sqlite_insert
            added = c.execute(ins(samples).values(key=key, owner=owner, profile=p['profile'], digest=digest,
                payload=canonical, audio=audio, created=time.time(), trained=0)
                .on_conflict_do_nothing().returning(samples.c.key)).scalar_one_or_none()
            old = c.execute(select(samples).where(samples.c.key == key)).mappings().one()
            if old['digest'] != digest:
                raise HTTPException(409, 'Idempotency key already used')
            if added:
                c.execute(insert(jobs).values(id=key, owner=owner, profile=p['profile'], state='queued', lease=0, attempt=0))
        return {'id': p['id'], 'job': key}


    def claim(self, now=None, lease_seconds=120, claim_before=None):
        from sqlalchemy import update, or_, and_
        now = time.time() if now is None else now
        eligible = or_(jobs.c.state == 'queued', and_(jobs.c.state == 'running', jobs.c.lease <= now))
        if claim_before is not None:
            from sqlalchemy import func, extract
            # Evaluate at the UPDATE as well: a database lock may span the boundary.
            db_now = (extract('epoch', func.clock_timestamp()) if self.engine.dialect.name == 'postgresql'
                      else (func.julianday('now') - 2440587.5) * 86400)
            eligible = and_(eligible, db_now < claim_before)
        with self.engine.begin() as c:
            query = select(jobs).where(eligible).order_by(jobs.c.id).limit(1)
            if self.engine.dialect.name == 'postgresql':
                query = query.with_for_update(skip_locked=True)
            row = c.execute(query).mappings().first()
            if row is None:
                return None
            claim = uuid.uuid4().hex
            changed = c.execute(update(jobs).where(jobs.c.id == row['id'], eligible).values(
                state='running', claim=claim, lease=now+lease_seconds, attempt=jobs.c.attempt+1)).rowcount
            if not changed:
                return None
            if row['dataset'] is None:
                keys = list(c.execute(select(samples.c.key).where(samples.c.owner == row['owner'],
                    samples.c.profile == row['profile'], samples.c.audio.is_not(None)).order_by(samples.c.key)).scalars())
                c.execute(update(jobs).where(jobs.c.id == row['id']).values(dataset=json.dumps(keys)))
            return dict(c.execute(select(jobs).where(jobs.c.id == row['id'])).mappings().one())

    def heartbeat(self, job, now=None):
        from sqlalchemy import update
        now = time.time() if now is None else now
        with self.engine.begin() as c:
            return bool(c.execute(update(jobs).where(self.fence(job, now)).values(lease=now+120)).rowcount)

    def fence(self, job, now):
        from sqlalchemy import and_
        return and_(jobs.c.id == job['id'], jobs.c.claim == job['claim'], jobs.c.state == 'running', jobs.c.lease > now)

    def finish(self, job, result, now=None, finish_before=None):
        from sqlalchemy import update, and_, func, extract
        now = time.time() if now is None else now
        fence = self.fence(job, now)
        if finish_before is not None:
            db_now = (extract('epoch', func.clock_timestamp()) if self.engine.dialect.name == 'postgresql'
                      else (func.julianday('now') - 2440587.5) * 86400)
            fence = and_(fence, db_now < finish_before)
        with self.engine.begin() as c:
            if not c.execute(update(jobs).where(fence).values(state='succeeded', result=json.dumps(result))).rowcount:
                return False
            c.execute(update(samples).where(samples.c.key.in_(json.loads(job['dataset']))).values(trained=1))
            return True

    def fail(self, job, error, now=None):
        from sqlalchemy import update
        now = time.time() if now is None else now
        with self.engine.begin() as c:
            return bool(c.execute(update(jobs).where(self.fence(job, now)).values(state='failed', error=error[:200])).rowcount)

    def defer(self, job, now=None):
        """Release only our live claim; retain its dataset and all samples."""
        from sqlalchemy import update
        now = time.time() if now is None else now
        with self.engine.begin() as c:
            return bool(c.execute(update(jobs).where(self.fence(job, now)).values(
                state='queued', claim=None, lease=0, result=None, error=None)).rowcount)

    def retry(self, id, owner):
        from sqlalchemy import update
        with self.engine.begin() as c:
            return bool(c.execute(update(jobs).where(jobs.c.id == id, jobs.c.owner == owner,
                jobs.c.state == 'failed').values(state='queued', claim=None, lease=0)).rowcount)

    def cleanup(self, now=None):
        from sqlalchemy import update
        now = time.time() if now is None else now
        with self.engine.begin() as c:
            # A sample used by ANY pending/failed snapshot remains pinned.
            pinned = set()
            for j in c.execute(select(jobs).where(jobs.c.state != 'succeeded')).mappings():
                pinned.update(json.loads(j['dataset']) if j['dataset'] else [j['id']])
            return c.execute(update(samples).where(samples.c.trained == 1,
                samples.c.created <= now-7*86400, samples.c.audio.is_not(None),
                samples.c.key.not_in(pinned)).values(audio=None)).rowcount

    def active(self, owner):
        with self.engine.connect() as c:
            return c.execute(select(registry.c.job).where(registry.c.owner == owner)).scalar()

    def promote(self, id, owner):
        from sqlalchemy import update
        with self.engine.begin() as c:
            if self.engine.dialect.name == 'postgresql':
                c.exec_driver_sql('SELECT pg_advisory_xact_lock(41872932)')
            j = c.execute(select(jobs).where(jobs.c.id == id, jobs.c.owner == owner,
                jobs.c.state == 'succeeded')).mappings().first()
            if j is None:
                return False
            old = c.execute(select(registry).where(registry.c.owner == owner)).mappings().first()
            if old:
                if old['job'] == id:
                    return True
                c.execute(update(registry).where(registry.c.owner == owner).values(job=id, previous=old['job']))
            else:
                c.execute(insert(registry).values(owner=owner, job=id))
            return True

    def rollback(self, owner):
        from sqlalchemy import update
        with self.engine.begin() as c:
            if self.engine.dialect.name == 'postgresql':
                c.exec_driver_sql('SELECT pg_advisory_xact_lock(41872932)')
            old = c.execute(select(registry).where(registry.c.owner == owner)).mappings().first()
            if not old or not old['previous']:
                return False
            c.execute(update(registry).where(registry.c.owner == owner).values(job=old['previous'], previous=old['job']))
            return True

    def dataset(self, job):
        with self.engine.connect() as c:
            return [dict(r) for r in c.execute(select(samples).where(
                samples.c.key.in_(json.loads(job['dataset']))).order_by(samples.c.key)).mappings()]


def create_app(url, root, tokens, admin):
    store = Store(url, root)
    app = FastAPI(docs_url=None, redoc_url=None)
    app.state.store = store

    def identity(request):
        supplied = request.headers.get('authorization', '').removeprefix('Bearer ')
        for token, owner in tokens.items():
            if hmac.compare_digest(supplied, token) and len(token) > 0:
                return owner
        raise HTTPException(401, 'Unauthorized')

    @app.post('/samples')
    async def submit(request: Request):
        owner = identity(request)
        body = bytearray()
        async for part in request.stream():
            body.extend(part)
            if len(body) > 1300000:
                raise HTTPException(413, 'Upload too large')
        try:
            p = json.loads(body)
            if not isinstance(p, dict):
                raise ValueError()
        except Exception:
            raise HTTPException(422, 'Invalid JSON') from None
        return store.submit(owner, p)

    @app.get('/jobs')
    def list_jobs(request: Request):
        owner = identity(request)
        with store.engine.connect() as c:
            return [dict(x) for x in c.execute(select(jobs.c.id, jobs.c.state, jobs.c.attempt, jobs.c.error,
                jobs.c.result).where(jobs.c.owner == owner).limit(200)).mappings()]

    @app.post('/jobs/{sample_id}/retry')
    def retry(sample_id: str, request: Request):
        owner = identity(request)
        if not store.retry(owner+':'+sample_id, owner):
            raise HTTPException(409, 'No failed job for this owner')
        return {'queued': True}

    @app.post('/registry/{action}')
    async def registry_action(action: str, request: Request):
        if not admin or not hmac.compare_digest(request.headers.get('authorization', ''), 'Bearer '+admin):
            raise HTTPException(403, 'Administrator required')
        p = await request.json()
        owner = p.get('owner', '')
        if action == 'promote':
            ok = store.promote(p.get('job', ''), owner)
        elif action == 'rollback':
            ok = store.rollback(owner)
        else:
            raise HTTPException(404)
        if not ok:
            raise HTTPException(409, 'Candidate/previous model not available')
        return {'registry_job': store.active(owner), 'serving_changed': False}

    return app


def app_from_env():
    tokens = json.loads(Path(os.environ['TOKENS_FILE']).read_text())
    return create_app(os.environ['DATABASE_URL'], os.environ['ARTIFACT_ROOT'], tokens, '')
