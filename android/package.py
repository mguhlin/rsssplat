#!/usr/bin/env python3
"""Package an already-tested Android candidate; never rebuild or include app data."""
from pathlib import Path
import hashlib,json,shutil,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[1]
manifest=ET.parse(root/'android/AndroidManifest.xml').getroot()
version=manifest.attrib['{http://schemas.android.com/apk/res/android}versionName']
apk=root/'dist/android/RSSSplat-Android-preview.apk'
digest=hashlib.sha256(apk.read_bytes()).hexdigest()
report=json.loads((root/'docs/android-verification.json').read_text())
if report.get('sha256')!=digest or report.get('result') not in ('PASS_SCOPED','PASS_SCOPED_WITH_REVIEW') or report.get('version')!=version:
 raise SystemExit('Run final APK preflight and record matching version/bytes before packaging')
if report.get('result')=='PASS_SCOPED_WITH_REVIEW' and (len(report.get('app_specific_review',[]))!=2 or any(c.get('status')!='PASS' for c in report['app_specific_review'])):raise SystemExit('Missing scheduler permission/component review')
out=root/('dist/release-v'+version);out.mkdir(parents=True,exist_ok=True)
for source,name in [(apk,apk.name),(root/'docs/android-verification.json','Android-verification.json'),(root/'RELEASE_EVIDENCE.md','RELEASE_EVIDENCE.md')]:shutil.copy2(source,out/name)
record={'artifact':apk.name,'version':version,'sha256':digest,'bytes':apk.stat().st_size}
(root/'docs/android-release-manifest.json').write_text(json.dumps([record],indent=2)+'\n')
(out/'SHA256SUMS.txt').write_text(digest+'  '+apk.name+'\n')
print(out)
