"""Build the x64 desktop bridge from the locked npm dependency tree."""
from pathlib import Path
from PIL import Image
import subprocess, os, json, zipfile, tempfile, urllib.request, shutil

root = Path(__file__).resolve().parents[1]
os.chdir(root)
node = Path(shutil.which('node.exe'))
assert subprocess.check_output([node, '-p', 'process.arch']).strip() == b'x64'
version = subprocess.check_output([node, '-v'], text=True).strip()
csc = Path(os.environ['SystemRoot'])/'Microsoft.NET/Framework64/v4.0.30319/csc.exe'
output = Path(os.environ.get("BRIDGE_BUILD_OUT",root.parent/'Freecode-Bridge.exe')).resolve()
with tempfile.TemporaryDirectory(dir=root) as tmp:
    tmp = Path(tmp)
    icon = Image.open(root/'windows'/'icon.png')
    icon.save(tmp/'app.ico',sizes=[(16,16),(24,24),(32,32),(48,48),(64,64),(256,256)])
    package = tmp/'runtime.zip'
    with zipfile.ZipFile(package,'w',zipfile.ZIP_DEFLATED,compresslevel=5) as z:
        z.write(node,'node.exe')
        with urllib.request.urlopen('https://raw.githubusercontent.com/nodejs/node/'+version+'/LICENSE', timeout=30) as license:
            z.writestr('NODE-LICENSE.txt',license.read())
        z.write('dist/server.js'); z.write('dist/accounts.js')
        z.write('package.json')
        for name,item in json.loads(Path('package-lock.json').read_text())['packages'].items():
            if not name or item.get('dev'): continue
            folder = Path(name)
            if not folder.exists() and item.get('optional'): continue
            assert (folder/'package.json').exists(), name
            for f in folder.rglob('*'):
                rel = f.relative_to(folder).as_posix()
                if not f.is_file() or 'node_modules' in f.relative_to(folder).parts: continue
                if name=='node_modules/node-pty' and not rel.startswith(('lib/','prebuilds/win32-x64/','LICENSE','package.json')): continue
                if f.suffix in ('.pdb','.map','.ts'): continue
                z.write(f)
    subprocess.run([csc,'/nologo','/target:winexe','/platform:x64','/optimize+',
        '/r:System.IO.Compression.dll','/r:System.IO.Compression.FileSystem.dll',
        '/win32icon:'+str(tmp/'app.ico'),'/resource:'+str(package)+',runtime',
        '/codepage:65001','/out:'+str(output),'Launcher.cs','Design.cs'],cwd=root/'windows',check=True)
print(output,output.stat().st_size)
