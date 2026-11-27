def test_worker_failure_does_not_unpin_and_no_fake_success(tmp_path):
    from retraining.service import Store, jobs
    from retraining.worker import run_once
    from retraining.tests.test_worker import submit
    from sqlalchemy import select
    s = Store('sqlite:///'+str(tmp_path/'db'), tmp_path/'data')
    submit(s, 1)
    def broken(*args, **kwargs):
        raise RuntimeError('secret transcript must not appear')
    assert run_once(s, broken)
    with s.engine.connect() as c:
        j = c.execute(select(jobs)).mappings().one()
        assert j['state'] == 'failed'
        assert j['error'] == 'RuntimeError'
        assert j['result'] is None
    assert s.cleanup(now=10**12) == 0


def test_parallel_claims_are_unique(tmp_path):
    from concurrent.futures import ThreadPoolExecutor
    from retraining.service import Store
    from retraining.tests.test_worker import submit
    s = Store('sqlite:///'+str(tmp_path/'db'), tmp_path/'data')
    for n in range(10):
        submit(s, n)
    with ThreadPoolExecutor(4) as pool:
        claimed = [r for r in pool.map(lambda _: s.claim(), range(20)) if r]
    assert len(claimed) == 10
    assert len({r['id'] for r in claimed}) == 10
