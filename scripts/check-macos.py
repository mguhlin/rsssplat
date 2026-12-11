#!/usr/bin/env python3
"""Check the actual extracted macOS preview, using a disposable CI user profile."""
import hashlib,json,os,platform,plistlib,sqlite3,subprocess,sys,tempfile,time
from pathlib import Path
p=Path(sys.argv[1]).resolve();report=json.loads(p.with_name('macOS-build.json').read_text())
assert hashlib.sha256(p.read_bytes()).hexdigest()==report['sha256']
root=Path(tempfile.mkdtemp(prefix='RSSSplat Mac 検証 '));subprocess.run(['ditto','-x','-k',str(p),str(root)],check=True)
app=root/'RSSsplat.app';binary=app/'Contents/MacOS/rsssplat'
subprocess.run(['codesign','--verify','--deep','--strict',str(app)],check=True)
subprocess.run(['lipo',str(binary),'-verify_arch','arm64','x86_64'],check=True)
with (app/'Contents/Info.plist').open('rb') as f:info=plistlib.load(f)
assert info['CFBundleIdentifier']=='org.splatworks.rsssplat' and info['LSMinimumSystemVersion']=='13.0'
assert info['CFBundleShortVersionString']+'-preview'==report['version']
assert os.access(binary,os.X_OK)
assert (app/'Contents/Resources/LICENSE').is_file() and (app/'Contents/Resources/THIRD_PARTY_NOTICES.md').is_file()
def inventory():return {str(f.relative_to(app)):hashlib.sha256(f.read_bytes()).hexdigest() for f in app.rglob('*') if f.is_file()}
before=inventory();support=Path.home()/'Library/Application Support/RSSSplat'
# Refuse to use a populated profile; the workflow supplies a fresh hosted Mac.
assert not (support/'reader.db').exists(),'Use a disposable CI user with no RSSSplat database'
log=p.with_name('macOS-launch-'+platform.machine()+'.log')
with log.open('w') as output:
 proc=subprocess.Popen([str(binary)],stdout=output,stderr=subprocess.STDOUT)
 try:
  for _ in range(60):
   assert proc.poll() is None,'Application exited during launch: '+log.read_text()
   if (support/'reader.db').is_file() and (support/'languages/.seeded').is_file():break
   time.sleep(.5)
  else:raise AssertionError('Application did not create writable per-user state')
  time.sleep(5);assert proc.poll() is None
  # A screenshot records the actual embedded WKWebView for visual review.
  screenshot=p.with_name('macOS-reader-'+platform.machine()+'.png')
  capture=subprocess.run(['screencapture','-x',str(screenshot)],capture_output=True,text=True)
  script='tell application "'+str(app).replace('"','\\"')+'" to quit'
  quit_result=subprocess.run(['osascript','-e',script],capture_output=True,text=True,timeout=20)
  # Wails v2 returns NSTerminateCancel while asynchronously dispatching Quit
  # to Go. AppleScript reports -128 even when the normal shutdown succeeds.
  assert quit_result.returncode==0 or '(-128)' in quit_result.stderr,quit_result.stderr
  assert proc.wait(timeout=20)==0
 finally:
  if proc.poll() is None:proc.kill();proc.wait()
assert before==inventory(),'Launching changed the signed app bundle'
subprocess.run(['codesign','--verify','--deep','--strict',str(app)],check=True)
with sqlite3.connect(support/'reader.db') as db:assert db.execute('PRAGMA integrity_check').fetchone()[0]=='ok'
assert len(list((support/'languages').glob('*.json')))==6
result={'result':'PASS_SCOPED','artifact':p.name,'sha256':report['sha256'],'source_revision':report['source_revision'],'host_macos':platform.mac_ver()[0],'host_architecture':platform.machine(),'checks':['ZIP digest','extracted signature','universal architectures','bundle identity/minimum OS','executable mode and notices','native launch with embedded frontend','Application Support database and six optional language packs','native Quit and SQLite integrity','unchanged app bundle after launch'],'screenshot_captured':capture.returncode==0,'not_checked':report['not_checked']+['native picker gestures','VoiceOver','downloaded quarantine/Gatekeeper acceptance','manual Wi-Fi/Low Data Mode transitions']}
p.with_name('macOS-checks-'+platform.machine()+'.json').write_text(json.dumps(result,indent=2)+'\n')
print(json.dumps(result,indent=2))
