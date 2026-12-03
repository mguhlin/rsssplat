#!/usr/bin/env python3
"""Run closed-reader and reboot scheduling checks on an explicitly selected disposable emulator.

Uses this project's own public GitHub Atom feed. Requires the separate instrumentation
APK built by android/test.py. Does not reset data or operate on physical devices.
"""
import argparse,subprocess,time
from pathlib import Path
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--serial',required=True);p.add_argument('--logs',type=Path,required=True);p.add_argument('--reboot-emulator',action='store_true');a=p.parse_args()
adb=Path.home()/'.cache/rsssplat-android-emulator/platform-tools/adb'
def command(*args,timeout=120):return subprocess.check_output([str(adb),'-s',a.serial,*args],text=True,stderr=subprocess.STDOUT,timeout=timeout)
if not a.serial.startswith('emulator-') or command('shell','getprop','ro.kernel.qemu').strip()!='1':raise SystemExit('Only a disposable Android emulator is allowed')
a.logs.mkdir(parents=True,exist_ok=True)
def suite(stage):
 output=command('shell','am','instrument','-w','-e','stage',stage,'org.splatworks.rsssplat.tests/org.splatworks.rsssplat.BackgroundRefreshChecks')
 (a.logs/(stage+'.log')).write_text(output)
 if 'result=PASS:' not in output or 'result=FAIL' in output:raise SystemExit(output)
 print(output.strip(),flush=True)
suite('seed')
if a.reboot_emulator:
 # JobScheduler writes persisted jobs asynchronously; let the platform flush its store.
 time.sleep(8)
 command('reboot');time.sleep(3)
 for n in range(90):
  try:
   if command('shell','getprop','sys.boot_completed',timeout=5).strip()=='1':break
  except (subprocess.SubprocessError,OSError):pass
  time.sleep(2)
 else:raise SystemExit('Emulator did not finish rebooting')
 command('shell','input','keyevent','82');suite('reboot')
command('shell','am','kill','org.splatworks.rsssplat')
print(command('shell','cmd','jobscheduler','run','-f','org.splatworks.rsssplat','7308').strip(),flush=True)
time.sleep(2)  # Allow the scheduled service to start before querying completion.
for n in range(60):
 state=command('shell','cmd','jobscheduler','get-job-state','org.splatworks.rsssplat','7308')
 if not any(word in state.split() for word in ('active','pending','ready')):break
 time.sleep(1)
else:raise SystemExit('Background job did not finish')
suite('verify')
