#!/usr/bin/env python3
"""inside.py: puts Droidmony Tools (harmony/) into the app, with the app's own version.

HUAWEI's tools are needed to compile it and GitHub does not have them. So harmony/build.sh compiles it on a Mac into tools/inside.zip: the parts of the package, without a version, and as the file's comment the sources they were made from (git's tree of harmony/).
The same sources give the same file, on any computer with the same DevEco Studio.

  keep HAP         what was compiled becomes tools/inside.zip
  pack [--must]    build/assets/harmony.hap from the parts. If they are of other sources, the app is built without it; with --must that is an error
  same METADATA    has the packed one the version of the APK? METADATA is Gradle's output-metadata.json
  known            are the parts those of harmony/ as it is here?
"""
import io, json, os, re, subprocess, sys, tempfile, zipfile

os.chdir(os.path.join(os.path.dirname(os.path.abspath(__file__)), '..'))
HAP = 'build/assets/harmony.hap'; PARTS = 'tools/inside.zip'; CI = os.environ.get('GITHUB_ACTIONS')
def end(s): sys.exit(('::error::' if CI else '') + s)
def git(*a, **e): return subprocess.run(['git', *a], check=True, capture_output=True, text=True, env={**os.environ, **e}).stdout.strip()

def tree():
    with tempfile.TemporaryDirectory() as d: # an index of its own: also what is not committed yet counts
        e = {'GIT_INDEX_FILE': os.path.join(d, 'index')}; git('add', 'harmony', **e); return git('write-tree', '--prefix=harmony/', **e)

def stale():
    t = tree()
    with zipfile.ZipFile(PARTS) as z: return None if z.comment.decode() == t else f'{PARTS} is not made from harmony/ as it is here ({t}): run sh harmony/build.sh (docs/building.md)'

def write(entries, comment=''): # always the same bytes for the same content
    b = io.BytesIO()
    with zipfile.ZipFile(b, 'w', zipfile.ZIP_STORED) as z:
        z.comment = comment.encode()
        for n, x in entries: z.writestr(zipfile.ZipInfo(n, (2026, 1, 1, 0, 0, 0)), x)
    return b.getvalue()

def read(b):
    with zipfile.ZipFile(io.BytesIO(b)) as z: return [(i.filename, z.read(i)) for i in z.infolist()]

def put(path, b):
    os.makedirs(os.path.dirname(path), exist_ok=True)
    with open(path + '.new', 'wb') as f: f.write(b)
    os.replace(path + '.new', path)

def version(): # as Gradle has it: app/build.gradle.kts
    t = open('app/build.gradle.kts').read(); k = re.search(r'versionCode = (\d+)', t)
    return re.search(r'versionName = "([^"]+)"', t)[1], int(k[1]) if k else int(git('rev-list', '--count', 'HEAD'))

def pack(must):
    if os.path.exists(HAP): os.remove(HAP) # one of other sources or another version
    s = stale()
    if s:
        if must: end(s)
        print(('::warning::' if CI else '') + s + '. The app is built without it', file=sys.stderr); return
    name, code = version(); out = []
    for n, x in read(open(PARTS, 'rb').read()):
        if n in ('module.json', 'pack.info'):
            j = json.loads(x)
            if n == 'module.json': j['app'].update(versionName=name, versionCode=code)
            else: j['summary']['app']['version'].update(name=name, code=code)
            x = json.dumps(j, ensure_ascii=False, separators=(',', ':')).encode() + x[len(x.rstrip()):]
        out.append((n, x))
    put(HAP, write(out)); print(f'Droidmony Tools {name} ({code})')

def same(meta):
    if not os.path.exists(HAP): return
    a = json.load(open(meta))['elements'][0]; h = json.loads(dict(read(open(HAP, 'rb').read()))['module.json'])['app']
    if (a['versionName'], a['versionCode']) != (h['versionName'], h['versionCode']): end(f"the app is {a['versionName']} ({a['versionCode']}), Droidmony Tools in it {h['versionName']} ({h['versionCode']})")

c, *a = sys.argv[1:] or ['']
if c == 'keep': put(PARTS, write(read(open(a[0], 'rb').read()), tree()))
elif c == 'pack': pack('--must' in a)
elif c == 'same': same(a[0])
elif c == 'known':
    s = stale()
    if s: end(s)
else: sys.exit(__doc__)
