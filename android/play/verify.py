#!/usr/bin/env python3
"""Verify final Plus AAB/APK identity and channel boundaries; never claim Play approval."""
import argparse,hashlib,importlib.util,json,re,subprocess,sys,xml.etree.ElementTree as ET,zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parent;PROJECT=ROOT.parent.parent
NS='{http://schemas.android.com/apk/res/android}'

def verify(output,tools,preflight):
 report=json.loads((output/'build-report.json').read_text());checks=[]
 def check(name,condition,evidence):
  checks.append({'check':name,'status':'PASS' if condition else 'FAIL','evidence':evidence})
 for record in report['artifacts']:
  path=output/record['artifact'];actual=hashlib.sha256(path.read_bytes()).hexdigest()
  check('artifact-identity-'+path.suffix,actual==record['sha256'] and path.stat().st_size==record['bytes'],record['artifact'])
 aab=output/'RSSsplat-Plus-play-candidate.aab';apk=output/'RSSsplat-Plus-local-test.apk'
 signed=subprocess.check_output(['java','-m','jdk.jartool/sun.security.tools.jarsigner.Main','-verify',str(aab)],text=True)
 check('aab-upload-signature','jar verified.' in signed,'JAR signature verifies; upload identity is not Play approval or the final Play app-signing identity.')
 lock=json.loads((ROOT/'toolchain-lock.json').read_text())['bundletool'];bundletool=Path.home()/'.cache/rsssplat-play-toolchain'/lock['file']
 if hashlib.sha256(bundletool.read_bytes()).hexdigest()!=lock['sha256']:raise RuntimeError('Pinned bundletool checksum mismatch')
 actual_manifest=subprocess.check_output(['java','-jar',str(bundletool),'dump','manifest','--bundle='+str(aab),'--module=base'],text=True)
 manifest=ET.fromstring(actual_manifest);app=manifest.find('application');sdk=manifest.find('uses-sdk')
 check('declared-version',manifest.get(NS+'versionName')==report['version_name'] and int(manifest.get(NS+'versionCode'))==report['version_code'],'Version is read from the final signed app bundle.')
 certificate=subprocess.check_output(['keytool','-J-Duser.language=en','-printcert','-jarfile',str(aab)],text=True)
 fingerprint=re.search(r'SHA256:\s*([0-9A-Fa-f:]+)',certificate)
 check('aab-upload-certificate',bool(fingerprint) and fingerprint.group(1).replace(':','').lower()==report['upload_certificate_sha256'],'Final AAB signer matches the recorded public upload certificate.')
 check('paid-app-identity',manifest.get('package')=='org.splatworks.rsssplat.plus' and app.get(NS+'label')=='RSSsplat Plus','Separate application ID and label; the free app is not renamed or overwritten.')
 check('sdk-contract',sdk.get(NS+'minSdkVersion')=='26' and sdk.get(NS+'targetSdkVersion')=='36','Minimum API 26, target API 36.')
 permissions={entry.get(NS+'name') for entry in manifest.findall('uses-permission')}
 expected={'android.permission.INTERNET','android.permission.ACCESS_NETWORK_STATE','android.permission.RECEIVE_BOOT_COMPLETED'}
 check('exact-permissions',permissions==expected,'Network, network-state and persistent scheduling only; no storage, APK installer or billing permission.')
 check('release-manifest',app.get(NS+'debuggable') in (None,'false') and app.get(NS+'allowBackup')=='false' and app.get(NS+'usesCleartextTraffic')=='false' and not manifest.findall('instrumentation'),'Debugging/backup/cleartext disabled; no test instrumentation.')
 services=app.findall('service')
 check('protected-scheduler',len(services)==1 and services[0].get(NS+'name')=='org.splatworks.rsssplat.FeedRefreshJob' and services[0].get(NS+'permission')=='android.permission.BIND_JOB_SERVICE','Only the existing scheduler service, protected by Android signature permission.')
 with zipfile.ZipFile(aab) as bundle,zipfile.ZipFile(apk) as installed:
  names=bundle.namelist();dex=b''.join(bundle.read(name) for name in names if name.startswith('base/dex/') and name.endswith('.dex'))
  check('aab-layout',all(name in names for name in ['BundleConfig.pb','base/manifest/AndroidManifest.xml','base/resources.pb','base/dex/classes.dex']),'Official base-module protobuf bundle layout.')
  check('no-private-build-material',not any(name.lower().endswith(('.p12','.jks','.keystore','.db','.sqlite','.py','.class')) or '/password' in name.lower() for name in names),'No signing keys, databases, source/build scripts or class files in the bundle.')
  check('no-native-libraries',not any(name.endswith('.so') for name in names),'Java-only; native ELF/16 KB page alignment is not applicable to this package.')
  check('play-update-boundary',b'market://details?id=' in dex and b'play.google.com/store/apps/details?id=' in dex and b'api.github.com/repos/mguhlin/rsssplat/releases' not in dex and b'buymeacoffee.com' not in dex,'Only the Play update adapter is compiled; direct APK updater and donation URL are excluded.')
  check('no-test-code',b'Lorg/splatworks/rsssplat/PlusChecks;' not in dex and b'Lorg/splatworks/rsssplat/ReaderChecks;' not in dex,'Instrumentation classes are excluded from release code.')
  check('bundle-to-local-apk-code',all(installed.read(name.rsplit('/',1)[1])==bundle.read(name) for name in names if name.startswith('base/dex/') and name.endswith('.dex')),'Local test APK contains the exact DEX from the signed AAB.')
  check('license-bundled',bundle.read('base/assets/LICENSE.txt')==(PROJECT/'LICENSE').read_bytes(),'Project MIT notice included in app assets and accessible in Settings.')
 result=subprocess.check_output(['java','-jar',str(tools/'lib/apksigner.jar'),'verify','--verbose','--print-certs',str(apk)],text=True)
 match=re.search(r'Signer #1 certificate SHA-256 digest: ([0-9a-f]+)',result)
 check('local-apk-signer',bool(match) and match.group(1)==report['upload_certificate_sha256'],'Local APK uses the recorded upload key only; Play will use its separately enrolled app-signing key.')
 spec=importlib.util.spec_from_file_location('vcc_play_preflight',preflight);vcc=importlib.util.module_from_spec(spec);spec.loader.exec_module(vcc)
 baseline=vcc.inspect(apk,tools,36)
 failed={item['check'] for item in baseline if item['status']!='PASS'}
 check('baseline-preflight-reviewed',failed<={'minimal-permissions','exposed-components'},'Generic scheduler findings are retained below and reviewed by exact permission/service checks above.')
 passed=all(item['status']=='PASS' for item in checks)
 final={'result':'PASS_TECHNICAL_CANDIDATE' if passed else 'FAIL','application_id':report['application_id'],'version_name':report['version_name'],'version_code':report['version_code'],'artifacts':report['artifacts'],'upload_certificate_sha256':report['upload_certificate_sha256'],'checks':checks,'baseline_checks':baseline,'not_checked':['Google Play account and payments verification','Play App Signing enrollment','Play-generated installed APK signatures','Google Play pre-launch report and production review','physical phone speech/audio and TalkBack','minimum API 26 runtime','merchant fee rate and configured price']}
 (output/'verification.json').write_text(json.dumps(final,indent=2)+'\n')
 print(final['result'])
 return passed

def main():
 p=argparse.ArgumentParser(description=__doc__);p.add_argument('--output-dir',type=Path,default=PROJECT/'dist/play');p.add_argument('--build-tools',type=Path,default=Path.home()/'.cache/cipherenc-android-toolchain/android-16');p.add_argument('--preflight',type=Path,default=PROJECT.parent/'vcc/scripts/check_android_release.py');a=p.parse_args()
 raise SystemExit(0 if verify(a.output_dir,a.build_tools,a.preflight) else 1)
if __name__=='__main__':main()
