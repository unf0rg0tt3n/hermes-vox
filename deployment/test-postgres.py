"""Run PostgreSQL regression tests in ephemeral containers without host mounts."""
import subprocess as s
import time
import sys
from pathlib import Path
name = 'vox-pg-regression'
def run(*args, **kwargs):
    return s.run(args, check=True, text=True, **kwargs)
try:
    run('docker', 'network', 'create', '--internal', name)
    run('docker', 'run', '-d', '--name', name, '--network', name,
        '--tmpfs', '/var/lib/postgresql/data', '-e', 'POSTGRES_HOST_AUTH_METHOD=trust',
        '-e', 'POSTGRES_DB=smoke', 'postgres:16-alpine')
    for _ in range(60):
        if s.run(['docker','exec',name,'pg_isready','-U','postgres','-d','smoke'],capture_output=True).returncode==0:
            break
        time.sleep(1)
    else:
        raise RuntimeError('Postgres readiness timeout')
    # Source/test files streamed, not live production mounts; only stdlib unittest needed.
    import tarfile, io
    data=io.BytesIO()
    with tarfile.open(fileobj=data,mode='w') as tar:
        tar.add('retraining/service.py',arcname='retraining/service.py')
        tar.add('retraining/tests/test_postgres_runtime.py',arcname='test_postgres_runtime.py')
    run('docker','create','--name',name+'-test','--network',name,
        '-e','DATABASE_URL=postgresql+psycopg://postgres@'+name+'/smoke',
        '--tmpfs','/smoke','--workdir','/smoke', 'hermes-vox-api:269714d',
        'python','/app/test_postgres_runtime.py')
    s.run(['docker','cp','-',name+'-test:/app'],input=data.getvalue(),check=True)
    result=s.run(['docker','start','-a',name+'-test'])
    code=s.check_output(['docker','inspect','--format','{{.State.ExitCode}}',name+'-test'],text=True)
    sys.exit(int(code))
finally:
    for n in [name+'-test',name]:
        s.run(['docker','rm','-f',n],capture_output=True)
    s.run(['docker','network','rm',name],capture_output=True)
