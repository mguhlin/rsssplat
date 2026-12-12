import argparse,json,importlib.util,os,subprocess,zipfile
from pathlib import Path
root=Path(__file__).resolve().parent;spec=importlib.util.spec_from_file_location('build',root/'build.py');m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
parser=argparse.ArgumentParser(description='Build separate native instrumentation for one distribution channel')
parser.add_argument('--channel',choices=['direct','play'],default='direct');args=parser.parse_args()
play=args.channel=='play';target=json.loads((root/'play/edition.json').read_text())['application_id'] if play else 'org.splatworks.rsssplat'
classes=root/('play/build/classes' if play else 'build/classes')
if not classes.is_dir():raise SystemExit('Build the selected distribution channel first')
a,t=m.toolchain(Path.home()/'.cache/cipherenc-android-toolchain');b=Path('/tmp/rsssplat-plus-android-tests' if play else '/tmp/rsssplat-android-tests');b.mkdir(exist_ok=True);import shutil
sources=[file for file in sorted((root/'tests').glob('*.java')) if not (play and file.name=='UpgradeChecks.java')]
if play:sources+=sorted((root/'play/tests').glob('*.java'))
shutil.rmtree(b,ignore_errors=True);(b/'classes').mkdir(parents=True);(b/'dex').mkdir();(b/'assets').mkdir()
for ext,codec in [('mp3','libmp3lame'),('m4a','aac'),('ogg','libvorbis')]:
 m.run(['ffmpeg','-v','error','-f','lavfi','-i','sine=frequency=440:duration=3','-c:a',codec,b/'assets'/('sample.'+ext)])
m.run(['ffmpeg','-v','error','-f','lavfi','-i','color=c=purple:s=160x120:r=15:d=3','-f','lavfi','-i','sine=frequency=440:duration=3','-c:v','libx264','-pix_fmt','yuv420p','-c:a','aac','-shortest',b/'assets/sample.mp4'])
(b/'assets/go-sync-cases.json').write_bytes(subprocess.check_output(['go','run','-buildvcs=false','scripts/sync-cases.go'],cwd=root.parent))
(b/'assets/go-sync.json').write_bytes(subprocess.check_output(['go','run','-buildvcs=false','scripts/sync-fixture.go'],cwd=root.parent))
suites=[file.stem for file in sources]
manifest='<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="'+target+'.tests"><uses-sdk android:minSdkVersion="26" android:targetSdkVersion="36"/><application android:label="RSSSplat checks"/>'
manifest+=''.join('<instrumentation android:name="org.splatworks.rsssplat.'+name+'" android:targetPackage="'+target+'"/>' for name in suites)
(b/'AndroidManifest.xml').write_text(manifest+'</manifest>')
m.run([t/'aapt2','link','-I',a,'--manifest',b/'AndroidManifest.xml','-A',b/'assets','-o',b/'tests.apk'])
m.run(['java','com.sun.tools.javac.Main','-source','8','-target','8','-bootclasspath',str(t/'core-lambda-stubs.jar')+os.pathsep+str(a),'-classpath',classes,'-d',b/'classes',*sources])
m.run(['java','-cp',t/'lib/d8.jar','com.android.tools.r8.D8','--release','--min-api','26','--lib',a,'--classpath',classes,'--output',b/'dex',*sorted((b/'classes').rglob('*.class'))])
with zipfile.ZipFile(b/'tests.apk','a',zipfile.ZIP_DEFLATED) as z:
 for f in (b/'dex').glob('*.dex'):z.write(f,f.name)
m.run([t/'zipalign','-f','4',b/'tests.apk',b/'aligned.apk'])
s=Path.home()/('.local/share/rsssplat/android-play-upload' if play else '.local/share/rsssplat/android-preview-signing');env={**os.environ,'RSSSPLAT_SIGNING_PASSWORD':(s/'password').read_text().strip()}
m.run(['java','-jar',t/'lib/apksigner.jar','sign','--ks',s/('upload.p12' if play else 'preview.p12'),'--ks-key-alias','rsssplat-plus-upload' if play else 'rsssplat-preview','--ks-pass','env:RSSSPLAT_SIGNING_PASSWORD','--out',b/'signed-tests.apk',b/'aligned.apk'],env=env)
