def test_retry_is_owner_scoped_and_registry_manual(tmp_path):
    from retraining.service import Store, create_app
    from fastapi.testclient import TestClient
    from retraining.tests.test_worker import submit
    s = Store('sqlite:///'+str(tmp_path/'db'), tmp_path/'data')
    submit(s, 2)
    j = s.claim(now=100)
    assert s.finish(j, {'artifact': 'candidate', 'wer': 0.3}, now=101)
    assert s.active('example-user') is None
    assert not s.promote(j['id'], 'other')
    assert s.promote(j['id'], 'example-user')
    assert s.active('example-user') == j['id']
    assert s.rollback('example-user') is False
    c = TestClient(create_app('sqlite:///'+str(tmp_path/'db'), tmp_path/'data', {'u': 'example-user'}, 'admin'))
    assert c.post('/registry/promote', json={'job': j['id']}, headers={'Authorization': 'Bearer u'}).status_code == 403


def test_intake_max_size_wrong_owner_and_format(tmp_path):
    from retraining.service import create_app
    from fastapi.testclient import TestClient
    c = TestClient(create_app('sqlite:///'+str(tmp_path/'db'), tmp_path/'data', {'u': 'a', 'v': 'b'}, 'admin'))
    assert c.post('/samples', content=b'x'*1300001, headers={'Authorization': 'Bearer u'}).status_code == 413
    assert c.get('/jobs', headers={'Authorization': 'Bearer v'}).json() == []
