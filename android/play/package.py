#!/usr/bin/env python3
"""Package a locally verified, unsubmitted Play candidate and review material. No keys."""
import base64,hashlib,json,textwrap,zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parent;PROJECT=ROOT.parent.parent;OUTPUT=PROJECT/'dist/play'

def sha(path):
 with path.open('rb') as file:return hashlib.file_digest(file,'sha256').hexdigest()

def main():
 build=json.loads((OUTPUT/'build-report.json').read_text());technical=json.loads((OUTPUT/'verification.json').read_text());runtime=json.loads((OUTPUT/'runtime-verification.json').read_text());ready=json.loads((OUTPUT/'submission-readiness.json').read_text())
 if technical['result']!='PASS_TECHNICAL_CANDIDATE' or runtime['result']!='PASS_INSTALLED_LOCAL_SPLITS' or technical['artifacts']!=runtime['artifacts'] or technical['artifacts']!=build['artifacts']:raise SystemExit('Verify and test these exact candidate bytes before packaging')
 if ready['public_privacy_policy']!='PASS':raise SystemExit('Publish and verify the public Plus privacy policy before packaging the submission kit')
 for item in build['artifacts']:
  if sha(OUTPUT/item['artifact'])!=item['sha256']:raise SystemExit('Artifact bytes changed after verification: '+item['artifact'])
 if sha(OUTPUT/'upload-certificate.der')!=build['upload_certificate_sha256']:raise SystemExit('Public upload certificate does not match')
 certificate=(OUTPUT/'upload-certificate.der').read_bytes()
 pem='-----BEGIN CERTIFICATE-----\n'+'\n'.join(textwrap.wrap(base64.b64encode(certificate).decode('ascii'),64))+'\n-----END CERTIFICATE-----\n'
 (OUTPUT/'upload-certificate.pem').write_text(pem)
 sources={
  'RSSsplat-Plus-play-candidate.aab':OUTPUT/'RSSsplat-Plus-play-candidate.aab',
  'upload-certificate.der':OUTPUT/'upload-certificate.der',
  'upload-certificate.pem':OUTPUT/'upload-certificate.pem',
  'build-report.json':OUTPUT/'build-report.json',
  'verification.json':OUTPUT/'verification.json',
  'runtime-verification.json':OUTPUT/'runtime-verification.json',
  'submission-readiness.json':OUTPUT/'submission-readiness.json',
  'PREPARATION.md':ROOT/'README.md',
  'store-listing.json':ROOT/'store-listing.json',
  'data-safety-review.json':ROOT/'data-safety-review.json',
  'pricing-and-identity.json':ROOT/'edition.json',
  'LICENSE.txt':PROJECT/'LICENSE'
 }
 for file in sorted((OUTPUT/'listing').glob('*.png')):sources['listing/'+file.name]=file
 for file in sorted((ROOT/'listing').glob('*.svg')):sources['listing/'+file.name]=file
 if len([name for name in sources if name.endswith('.png')])!=5:raise SystemExit('Render the two graphics and capture three native screenshots first')
 records=[{'file':name,'sha256':sha(path),'bytes':path.stat().st_size} for name,path in sorted(sources.items())]
 destination=OUTPUT/'RSSsplat-Plus-submission-kit.zip'
 with zipfile.ZipFile(destination,'w',zipfile.ZIP_DEFLATED) as package:
  for name,path in sources.items():package.write(path,'RSSsplat-Plus/'+name)
  package.writestr('RSSsplat-Plus/KIT-MANIFEST.json',json.dumps({'status':'PREPARED_NOT_SUBMITTED','files':records},indent=2)+'\n')
  package.writestr('RSSsplat-Plus/SHA256SUMS.txt',''.join(record['sha256']+'  '+record['file']+'\n' for record in records))
 print(json.dumps({'artifact':str(destination),'sha256':sha(destination),'bytes':destination.stat().st_size,'status':'PREPARED_NOT_SUBMITTED'},indent=2))
if __name__=='__main__':main()
