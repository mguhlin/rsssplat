#!/usr/bin/env python3
"""Package only approved binaries, empty data and optional text packs."""
from pathlib import Path
import hashlib,json,shutil,zipfile,xml.etree.ElementTree as ET
root=Path(__file__).resolve().parents[1]
android_version=ET.parse(root/'android/AndroidManifest.xml').getroot().attrib['{http://schemas.android.com/apk/res/android}versionName']
version=json.loads((root/'frontend/package.json').read_text())['version']+'-preview'
out=root/('dist/release-v'+version);out.mkdir(parents=True,exist_ok=True)
report=json.loads((root/'docs/android-verification.json').read_text())
apk=root/'dist/android/RSSSplat-Android-preview.apk'
if report.get('sha256')!=hashlib.sha256(apk.read_bytes()).hexdigest() or report.get('version')!=android_version or report.get('result') not in ('PASS_SCOPED','PASS_SCOPED_WITH_REVIEW'):raise SystemExit('Verify final signed Android bytes before packaging')
if report.get('result')=='PASS_SCOPED_WITH_REVIEW' and (len(report.get('app_specific_review',[]))!=2 or any(c.get('status')!='PASS' for c in report['app_specific_review'])):raise SystemExit('Missing scheduler permission/component review')
names=['rsssplat-linux-amd64','rsssplat-windows-amd64.exe','rsssplat-windows-arm64.exe']
for name in names:shutil.copy2(root/'dist/RSSsplat'/name,out/name)
shutil.copy2(root/'dist/android/RSSSplat-Android-preview.apk',out/'RSSSplat-Android-preview.apk')
for name in ['README.md','THIRD_PARTY_NOTICES.md','RELEASE_EVIDENCE.md']:shutil.copy2(root/name,out/name)
shutil.copy2(root/'docs/android-verification.json',out/'Android-verification.json')
packs=[root/'languages'/(code+'.json') for code in ['es','vi','ar','zh','hi','ur']]
with zipfile.ZipFile(out/'RSSSplat-Portable.zip','w',zipfile.ZIP_DEFLATED,compresslevel=6) as z:
 z.writestr('RSSSplat/data/','')
 for name in names+['README.md','THIRD_PARTY_NOTICES.md','RELEASE_EVIDENCE.md']:z.write(out/name,'RSSSplat/'+name)
 for path in packs:z.write(path,'RSSSplat/languages/'+path.name)
with zipfile.ZipFile(out/'RSSSplat-Language-Packs.zip','w',zipfile.ZIP_DEFLATED,compresslevel=6) as z:
 for path in packs:z.write(path,'languages/'+path.name)
artifacts=[out/n for n in names+['RSSSplat-Android-preview.apk','RSSSplat-Portable.zip','RSSSplat-Language-Packs.zip']]
records=[{'artifact':p.name,'version':android_version if p.name=='RSSSplat-Android-preview.apk' else version,'sha256':hashlib.file_digest(p.open('rb'),'sha256').hexdigest(),'bytes':p.stat().st_size} for p in sorted(artifacts)]
(root/'docs/release-manifest.json').write_text(json.dumps(records,indent=2)+'\n')
(out/'SHA256SUMS.txt').write_text(''.join(r['sha256']+'  '+r['artifact']+'\n' for r in records))
print(json.dumps(records,indent=2))
