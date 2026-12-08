#!/usr/bin/env python3
"""Review the final APK's exact scheduler permissions alongside the unchanged VCC preflight."""
import argparse,hashlib,importlib.util,json,re,subprocess,xml.etree.ElementTree as ET
from pathlib import Path
root=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser(description=__doc__)
p.add_argument('--preflight',type=Path,required=True)
p.add_argument('--build-tools',type=Path,required=True)
p.add_argument('--output',type=Path,default=root/'docs/android-verification.json')
a=p.parse_args();apk=root/'dist/android/RSSSplat-Android-preview.apk'
spec=importlib.util.spec_from_file_location('vcc',a.preflight);vcc=importlib.util.module_from_spec(spec);spec.loader.exec_module(vcc)
checks=vcc.inspect(apk,a.build_tools,36)
tree=subprocess.check_output([str(a.build_tools/'aapt2'),'dump','xmltree','--file','AndroidManifest.xml',str(apk)],text=True)
permissions=subprocess.check_output([str(a.build_tools/'aapt2'),'dump','permissions',str(apk)],text=True)
expected={'android.permission.INTERNET','android.permission.ACCESS_NETWORK_STATE','android.permission.RECEIVE_BOOT_COMPLETED'}
declared=set(re.findall(r"uses-permission: name='([^']+)'",permissions))
components=re.split(r'(?=\n\s*E: (?:activity|service|receiver|provider)\b)',tree)[1:]
service=[b for b in components if 'E: service' in b.splitlines()[1]]
service_ok=len(service)==1 and any(name in service[0] for name in ['=".FeedRefreshJob"','="org.splatworks.rsssplat.FeedRefreshJob"']) and '="android.permission.BIND_JOB_SERVICE"' in service[0] and 'exported(0x01010010)=true' in service[0]
exports=[]
for block in components:
 if re.search(r'exported[^\n]*=(?:true|0xffffffff)',block):
  exports.append('launcher' if 'android.intent.category.LAUNCHER' in block else 'scheduler' if any(name in block for name in ['=".FeedRefreshJob"','="org.splatworks.rsssplat.FeedRefreshJob"']) and '="android.permission.BIND_JOB_SERVICE"' in block else 'unexpected')
reviews=[
 {'check':'minimal-permissions','status':'PASS' if declared==expected else 'FAIL','evidence':'Exact INTERNET, ACCESS_NETWORK_STATE (network-constrained jobs), RECEIVE_BOOT_COMPLETED (persisted schedule); normal permissions, no runtime prompt or APK installer.'},
 {'check':'exposed-components','status':'PASS' if service_ok and sorted(exports)==['launcher','scheduler'] else 'FAIL','evidence':'Only launcher and FeedRefreshJob exported; service requires signature-level android.permission.BIND_JOB_SERVICE, so other apps cannot bind/start it.'}
]
failed={c['check'] for c in checks if c['status']!='PASS'}
passed=failed<={'minimal-permissions','exposed-components'} and all(c['status']=='PASS' for c in reviews)
manifest=ET.parse(root/'android/AndroidManifest.xml').getroot();ns='{http://schemas.android.com/apk/res/android}'
report={'artifact':apk.name,'sha256':hashlib.sha256(apk.read_bytes()).hexdigest(),'version':manifest.get(ns+'versionName'),'versionCode':int(manifest.get(ns+'versionCode')),
 'result':'PASS_SCOPED_WITH_REVIEW' if passed else 'FAIL','checks':checks,'app_specific_review':reviews,
 'review_note':'Generic INTERNET-only/launcher-only findings remain unchanged above. The exact system scheduling permissions and protected service are reviewed separately.',
 'not_checked':['physical phones','TalkBack','minimum API 26 runtime','Windows runtime and network-cost detection','real cloud-provider delivery','Play Protect/store approval']}
a.output.write_text(json.dumps(report,indent=2)+'\n');print(report['result']);raise SystemExit(0 if passed else 1)
