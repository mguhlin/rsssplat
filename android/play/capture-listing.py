#!/usr/bin/env python3
"""Capture authored sample screens only on an explicitly selected disposable emulator."""
import argparse,subprocess,sys
from pathlib import Path
ROOT=Path(__file__).resolve().parent;PROJECT=ROOT.parent.parent
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--serial',required=True);p.add_argument('--reset-synthetic-emulator',action='store_true');p.add_argument('--adb',type=Path,default=Path.home()/'.cache/rsssplat-android-emulator/platform-tools/adb');a=p.parse_args()
def adb(*args,check=True):return subprocess.run([str(a.adb),'-s',a.serial,*map(str,args)],check=check,text=True,stdout=subprocess.PIPE,stderr=subprocess.STDOUT,timeout=180).stdout
if not a.reset_synthetic_emulator or not a.serial.startswith('emulator-') or adb('shell','getprop','ro.kernel.qemu').strip()!='1':raise SystemExit('Use an explicitly selected disposable emulator; screenshots replace its synthetic Plus data')
subprocess.run([sys.executable,str(PROJECT/'android/test.py'),'--channel','play'],check=True)
adb('install','-r','/tmp/rsssplat-plus-android-tests/signed-tests.apk')
adb('shell','pm','clear','org.splatworks.rsssplat.plus')
result=adb('shell','am','instrument','-w','org.splatworks.rsssplat.plus.tests/org.splatworks.rsssplat.ListingScreens')
if 'result=PASS:' not in result:raise SystemExit(result)
output=PROJECT/'dist/play/listing';output.mkdir(parents=True,exist_ok=True)
for name in ['01-topic-folders.png','02-offline-reading.png','03-select-subscriptions.png']:adb('pull','/sdcard/Android/data/org.splatworks.rsssplat.plus/files/listing/'+name,output/name)
print('PASS: captured three native Plus screenshots with authored sample content')
