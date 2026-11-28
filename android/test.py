import importlib.util,os,subprocess,zipfile
from pathlib import Path
root=Path(__file__).resolve().parent;spec=importlib.util.spec_from_file_location('build',root/'build.py');m=importlib.util.module_from_spec(spec);spec.loader.exec_module(m)
a,t=m.toolchain(Path.home()/'.cache/cipherenc-android-toolchain');b=Path('/tmp/rsssplat-android-tests');b.mkdir(exist_ok=True);import shutil
shutil.rmtree(b,ignore_errors=True);(b/'classes').mkdir(parents=True);(b/'dex').mkdir();(b/'assets').mkdir()
for ext,codec in [('mp3','libmp3lame'),('m4a','aac'),('ogg','libvorbis')]:
 m.run(['ffmpeg','-v','error','-f','lavfi','-i','sine=frequency=440:duration=3','-c:a',codec,b/'assets'/('sample.'+ext)])
m.run(['ffmpeg','-v','error','-f','lavfi','-i','color=c=purple:s=160x120:r=15:d=3','-f','lavfi','-i','sine=frequency=440:duration=3','-c:v','libx264','-pix_fmt','yuv420p','-c:a','aac','-shortest',b/'assets/sample.mp4'])
(b/'assets/go-sync.json').write_bytes(subprocess.check_output(['go','run','-buildvcs=false','scripts/sync-fixture.go'],cwd=root.parent))
# Same-signer higher-version and rejected-identity fixtures, never release assets.
import secrets
s=Path.home()/'.local/share/rsssplat/android-preview-signing';env={**os.environ,'RSSSPLAT_SIGNING_PASSWORD':(s/'password').read_text().strip()}
fixture_manifest=(root/'AndroidManifest.xml').read_text().replace('android:versionCode="3"','android:versionCode="4"').replace('0.3.0-preview','0.3.1-preview')
wrong_env={**os.environ,'RSSSPLAT_TEST_PASSWORD':secrets.token_urlsafe(24)}
m.run(['keytool','-genkeypair','-keystore',b/'wrong.p12','-storetype','PKCS12','-alias','test','-keyalg','RSA','-keysize','2048','-validity','30','-dname','CN=Synthetic Wrong Signer','-storepass:env','RSSSPLAT_TEST_PASSWORD'],env=wrong_env,stdout=subprocess.DEVNULL,stderr=subprocess.DEVNULL)
(b/'wrong.p12').chmod(0o600)
for name in ['future','wrong-package','wrong-signer']:
 manifest=fixture_manifest.replace('package="org.splatworks.rsssplat"','package="org.splatworks.fixture"') if name=='wrong-package' else fixture_manifest
 (b/'fixture.xml').write_text(manifest)
 m.run([t/'aapt2','link','-I',a,'--manifest',b/'fixture.xml','-A',root/'build/assets',root/'build/resources.zip','-o',b/'fixture.apk'])
 with zipfile.ZipFile(b/'fixture.apk','a',zipfile.ZIP_DEFLATED) as z:
  for f in (root/'build/dex').glob('*.dex'):z.write(f,f.name)
 m.run([t/'zipalign','-f','4',b/'fixture.apk',b/'fixture-aligned.apk'])
 wrong=name=='wrong-signer'
 m.run(['java','-jar',t/'lib/apksigner.jar','sign','--ks',b/'wrong.p12' if wrong else s/'preview.p12','--ks-key-alias','test' if wrong else 'rsssplat-preview','--ks-pass','env:RSSSPLAT_TEST_PASSWORD' if wrong else 'env:RSSSPLAT_SIGNING_PASSWORD','--v4-signing-enabled','false','--out',b/'assets'/(name+'.apk'),b/'fixture-aligned.apk'],env=wrong_env if wrong else env)
(b/'AndroidManifest.xml').write_text('<manifest xmlns:android="http://schemas.android.com/apk/res/android" package="org.splatworks.rsssplat.tests"><uses-sdk android:minSdkVersion="26" android:targetSdkVersion="36"/><application android:label="RSSSplat checks"/><instrumentation android:name="org.splatworks.rsssplat.ReaderChecks" android:targetPackage="org.splatworks.rsssplat"/><instrumentation android:name="org.splatworks.rsssplat.UpgradeChecks" android:targetPackage="org.splatworks.rsssplat"/><instrumentation android:name="org.splatworks.rsssplat.InstallChecks" android:targetPackage="org.splatworks.rsssplat"/></manifest>')
m.run([t/'aapt2','link','-I',a,'--manifest',b/'AndroidManifest.xml','-A',b/'assets','-o',b/'tests.apk'])
m.run(['java','com.sun.tools.javac.Main','-source','8','-target','8','-bootclasspath',str(t/'core-lambda-stubs.jar')+os.pathsep+str(a),'-classpath',root/'build/classes','-d',b/'classes',*sorted((root/'tests').glob('*.java'))])
m.run(['java','-cp',t/'lib/d8.jar','com.android.tools.r8.D8','--release','--min-api','26','--lib',a,'--classpath',root/'build/classes','--output',b/'dex',*sorted((b/'classes').rglob('*.class'))])
with zipfile.ZipFile(b/'tests.apk','a',zipfile.ZIP_DEFLATED) as z:
 for f in (b/'dex').glob('*.dex'):z.write(f,f.name)
m.run([t/'zipalign','-f','4',b/'tests.apk',b/'aligned.apk'])
s=Path.home()/'.local/share/rsssplat/android-preview-signing';env={**os.environ,'RSSSPLAT_SIGNING_PASSWORD':(s/'password').read_text().strip()}
m.run(['java','-jar',t/'lib/apksigner.jar','sign','--ks',s/'preview.p12','--ks-key-alias','rsssplat-preview','--ks-pass','env:RSSSPLAT_SIGNING_PASSWORD','--out',b/'signed-tests.apk',b/'aligned.apk'],env=env)
