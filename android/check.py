#!/usr/bin/env python3
"""Run destructive synthetic checks only on an explicitly selected Android emulator."""
from pathlib import Path
import argparse,subprocess,sys
root=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--serial',required=True);p.add_argument('--previous-apk',type=Path,required=True)
p.add_argument('--adb',type=Path,default=Path.home()/'.cache/rsssplat-android-emulator/platform-tools/adb')
p.add_argument('--reset-synthetic-emulator',action='store_true',help='consent to erase RSSSplat data on this disposable emulator')
p.add_argument('--logs',type=Path,required=True);a=p.parse_args()
def adb(*args,check=True):return subprocess.run([str(a.adb),'-s',a.serial,*map(str,args)],check=check,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT).stdout
if not a.reset_synthetic_emulator or not a.serial.startswith('emulator-') or adb('shell','getprop','ro.kernel.qemu').strip()!='1':raise SystemExit('Only a disposable emulator with explicit reset consent is allowed')
if not a.previous_apk.is_file():raise SystemExit('Provide the previous signed APK for upgrade retention')
a.logs.mkdir(parents=True,exist_ok=True)
subprocess.run([sys.executable,str(root/'android/test.py')],cwd=root,check=True,stdout=(a.logs/'test-build.log').open('w'),stderr=subprocess.STDOUT)
adb('uninstall','org.splatworks.rsssplat',check=False)
adb('install',a.previous_apk);adb('install','-r','/tmp/rsssplat-android-tests/signed-tests.apk')
def suite(name):
 result=adb('shell','am','instrument','-w','org.splatworks.rsssplat.tests/org.splatworks.rsssplat.'+name)
 (a.logs/(name+'.log')).write_text(result)
 if 'result=PASS:' not in result or 'result=FAIL' in result:raise SystemExit('Failed '+name+': see '+str(a.logs/(name+'.log')))
 print(next(line for line in result.splitlines()if 'result=PASS:' in line),flush=True)
suite('ReaderChecks')
adb('install','-r',root/'dist/android/RSSSplat-Android-preview.apk')
for name in ['UpgradeChecks','UXChecks','DateChecks','SubscriptionChecks','SecurityChecks','ReadingChecks','PullRefreshChecks','RefreshChecks','ReadingToolsChecks','SyncCausalChecks']:suite(name)
