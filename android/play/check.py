#!/usr/bin/env python3
"""Install bundle-generated split APKs and test Plus on an explicitly selected emulator."""
import argparse,json,subprocess,sys
from pathlib import Path
ROOT=Path(__file__).resolve().parent;PROJECT=ROOT.parent.parent
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--serial',required=True);p.add_argument('--reset-synthetic-emulator',action='store_true');p.add_argument('--logs',type=Path,required=True);p.add_argument('--adb',type=Path,default=Path.home()/'.cache/rsssplat-android-emulator/platform-tools/adb');a=p.parse_args()
def adb(*args,check=True):return subprocess.run([str(a.adb),'-s',a.serial,*map(str,args)],check=check,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=240).stdout
if not a.reset_synthetic_emulator or not a.serial.startswith('emulator-') or adb('shell','getprop','ro.kernel.qemu').strip()!='1':raise SystemExit('Use only an explicitly selected disposable emulator')
output=PROJECT/'dist/play';report=json.loads((output/'build-report.json').read_text());package=report['application_id'];a.logs.mkdir(parents=True,exist_ok=True)
subprocess.run([sys.executable,str(PROJECT/'android/test.py'),'--channel','play'],check=True,stdout=(a.logs/'test-build.log').open('w'),stderr=subprocess.STDOUT)
adb('uninstall',package,check=False);adb('uninstall',package+'.tests',check=False)
bundletool=Path.home()/'.cache/rsssplat-play-toolchain/bundletool-all-1.18.3.jar'
subprocess.run(['java','-jar',str(bundletool),'install-apks','--apks='+str(output/'RSSsplat-Plus-local-test.apks'),'--device-id='+a.serial,'--adb='+str(a.adb)],check=True)
adb('install','-r','/tmp/rsssplat-plus-android-tests/signed-tests.apk')
results={}
for name in ['PlusChecks','ReaderChecks','UXChecks','DateChecks','SubscriptionChecks','SecurityChecks','ReadingChecks','PullRefreshChecks','RefreshChecks','ReadingToolsChecks','SyncCausalChecks']:
 result=adb('shell','am','instrument','-w',package+'.tests/org.splatworks.rsssplat.'+name);(a.logs/(name+'.log')).write_text(result)
 if 'result=PASS:' not in result or 'result=FAIL' in result:raise SystemExit('Failed '+name+': '+str(a.logs/(name+'.log')))
 line=next(line for line in result.splitlines()if 'result=PASS:' in line);results[name]=line;print(line,flush=True)
final={'result':'PASS_INSTALLED_LOCAL_SPLITS','environment':'Android 16 x86_64 disposable emulator; synthetic data','application_id':package,'artifacts':report['artifacts'],'suites':results,'limitations':'Installed split APKs use the local upload key. Play delivery, purchase flow, Play signing, physical phones and TalkBack remain unverified.'}
(output/'runtime-verification.json').write_text(json.dumps(final,indent=2)+'\n')
