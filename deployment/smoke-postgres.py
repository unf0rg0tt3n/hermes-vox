import subprocess as s,json,time,secrets
net='vox-smoke-269714d'; db=net+'-db'; api=net+'-api'
def run(*a,**kw):
 p=s.run(a,text=True,capture_output=True,**kw)
 if p.returncode:
  print(p.stdout,p.stderr)
  if api in a: print(s.run(['docker','logs',api],text=True,capture_output=True).stderr)
  p.check_returncode()
 return p.stdout.strip()
try:
 run('docker','network','create','--internal',net)
 run('docker','run','-d','--name',db,'--network',net,'--tmpfs','/var/lib/postgresql/data','-e','POSTGRES_HOST_AUTH_METHOD=trust','-e','POSTGRES_DB=hermes_vox','postgres:16-alpine')
 for i in range(60):
  p=s.run(['docker','exec',db,'pg_isready','-U','postgres','-d','hermes_vox'],capture_output=True)
  if p.returncode==0: break
  time.sleep(1)
 else: raise RuntimeError('Postgres readiness timeout')
 run('docker','run','-d','--name',api,'--network',net,'-e','DATABASE_URL=postgresql+psycopg://postgres@'+db+'/hermes_vox','-e','ARTIFACT_ROOT=/smoke/artifacts','-e','TOKENS_FILE=/smoke/tokens.json','--tmpfs','/smoke','hermes-vox-api:c315bb2','sh','-c','printf \'{"synthetic-smoke-token":"smoke"}\' > /smoke/tokens.json; exec uvicorn retraining.service:app_from_env --factory --host 0.0.0.0 --port 8000 --log-level error')
 code='''import json,urllib.request,urllib.error,io,wave,base64,time
url='http://127.0.0.1:8000'
def req(path, token, data=None):
 r=urllib.request.Request(url+path,data=None if data is None else json.dumps(data).encode(),headers={'Authorization':'Bearer '+token,'Content-Type':'application/json'})
 try:
  with urllib.request.urlopen(r) as response: return response.status,json.load(response)
 except urllib.error.HTTPError as e: return e.code,None
for i in range(100):
 try:
  assert req('/jobs','invalid')[0]==401; break
 except OSError: time.sleep(.1)
assert req('/jobs','synthetic-smoke-token')==(200,[])
b=io.BytesIO()
with wave.open(b,'wb') as w:
 w.setnchannels(1); w.setsampwidth(2); w.setframerate(16000); w.writeframes(b'\\0'*3200)
p=dict(id='a'*32,profile='synthetic',original='test',corrected='test',model='smoke',audio=base64.b64encode(b.getvalue()).decode(),consent=True)
assert req('/samples','synthetic-smoke-token',p)[0]==200
assert req('/samples','synthetic-smoke-token',p)[0]==200
status,jobs=req('/jobs','synthetic-smoke-token'); assert status==200 and len(jobs)==1 and jobs[0]['state']=='queued'
print('PostgreSQL packaged runtime PASS: migration v1; invalid auth 401; jobs 200; WAV intake 200; idempotent replay; exactly one queued job; worker absent')
'''
 print(run('docker','exec','-i',api,'python','-',input=code))
 print(run('docker','exec',db,'psql','-U','postgres','-d','hermes_vox','-Atc','SELECT version FROM schema_versions; SELECT count(*) FROM registry;'))
finally:
 for name in [api,db]: s.run(['docker','rm','-f',name],capture_output=True)
 s.run(['docker','network','rm',net],capture_output=True)
