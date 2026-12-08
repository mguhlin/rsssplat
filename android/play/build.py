#!/usr/bin/env python3
"""Build the separate paid Play app, a signed AAB, and local-test APKs. No upload."""
import argparse,hashlib,importlib.util,json,os,shutil,subprocess,urllib.request,zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parent
PROJECT=ROOT.parent.parent
spec=importlib.util.spec_from_file_location('rss_android_build',ROOT.parent/'build.py')
common=importlib.util.module_from_spec(spec);spec.loader.exec_module(common)

def digest(path):
 with path.open('rb') as stream:return hashlib.file_digest(stream,'sha256').hexdigest()

def tools(cache):
 cache.mkdir(parents=True,exist_ok=True)
 lock=json.loads((ROOT/'toolchain-lock.json').read_text())
 for item in lock.values():
  path=cache/item['file']
  if not path.exists():
   temp=path.with_suffix('.download')
   try:
    with urllib.request.urlopen(item['url'],timeout=60) as source,temp.open('wb') as destination:
     count=0
     while block:=source.read(1024*1024):
      count+=len(block)
      if count>64*1024*1024:raise RuntimeError('Build-tool archive exceeds size limit')
      destination.write(block)
    if digest(temp)!=item['sha256']:raise RuntimeError('Build-tool checksum mismatch: '+item['file'])
    temp.replace(path)
   finally:temp.unlink(missing_ok=True)
  if digest(path)!=item['sha256']:raise RuntimeError('Build-tool checksum mismatch: '+item['file'])
 with zipfile.ZipFile(cache/lock['aapt2']['file']) as archive:
  raw=archive.read('aapt2')
 executable=cache/'aapt2';temporary=cache/'aapt2.tmp';temporary.write_bytes(raw);temporary.chmod(0o700);temporary.replace(executable)
 return executable,cache/lock['bundletool']['file']

def source_hash():
 inputs=[ROOT.parent/'AndroidManifest.xml',ROOT.parent/'build.py',ROOT/'build.py',ROOT/'toolchain-lock.json',ROOT/'edition.json',PROJECT/'LICENSE']
 inputs+=common.source_files('play')
 for directory in [ROOT.parent/'res',ROOT/'res',PROJECT/'languages']:
  inputs.extend(path for path in directory.rglob('*') if path.is_file())
 inputs.append(ROOT.parent/'language-history.json')
 records={str(path.relative_to(PROJECT)):digest(path) for path in sorted(set(inputs))}
 return hashlib.sha256(json.dumps(records,sort_keys=True).encode()).hexdigest()

def build(arguments):
 profile=json.loads((ROOT/'edition.json').read_text())
 if profile['purchase_model']!='paid-upfront' or profile['application_id']!='org.splatworks.rsssplat.plus':raise RuntimeError('Review the paid edition identity before building')
 android,sdk=common.toolchain(arguments.sdk_cache.resolve());aapt,bundletool=tools(arguments.cache.resolve())
 work=ROOT/'build';identity,resources=common.prepare(work,android,sdk,channel='play',languages=arguments.languages,aapt=aapt,profile=profile)
 output=arguments.output_dir.resolve();output.mkdir(parents=True,exist_ok=True)
 common.run([aapt,'link','--proto-format','-I',android,'--manifest',work/'AndroidManifest.xml','--min-sdk-version','26','--target-sdk-version','36','-o',work/'proto.apk','-A',work/'assets',*resources])
 with zipfile.ZipFile(work/'proto.apk') as package,zipfile.ZipFile(work/'base.zip','w',zipfile.ZIP_DEFLATED) as module:
  for name in package.namelist():
   if name.endswith('/'):continue
   if name=='AndroidManifest.xml':target='manifest/AndroidManifest.xml'
   elif name=='resources.pb' or name.startswith(('res/','assets/','lib/')):target=name
   else:raise RuntimeError('Unexpected protobuf resource entry: '+name)
   module.writestr(target,package.read(name))
  for file in sorted((work/'dex').glob('*.dex')):module.write(file,'dex/'+file.name)
 aab=output/'RSSsplat-Plus-play-candidate.aab';aab.unlink(missing_ok=True)
 common.run(['java','-jar',bundletool,'build-bundle','--modules='+str(work/'base.zip'),'--output='+str(aab)])
 key,password,env=common.ensure_signing(Path.home()/'.local/share/rsssplat/android-play-upload','rsssplat-plus-upload','upload.p12','CN=RSSsplat Plus Upload, OU=Upload key, O=SplatWorks')
 common.run(['java','-m','jdk.jartool/sun.security.tools.jarsigner.Main','-keystore',key,'-storepass:env','RSSSPLAT_SIGNING_PASSWORD','-keypass:env','RSSSPLAT_SIGNING_PASSWORD','-sigalg','SHA256withRSA','-digestalg','SHA-256',aab,'rsssplat-plus-upload'],env=env)
 verified=subprocess.check_output(['java','-m','jdk.jartool/sun.security.tools.jarsigner.Main','-verify',str(aab)],text=True)
 if 'jar verified.' not in verified:raise RuntimeError('The AAB upload signature did not verify')
 common.run(['java','-jar',bundletool,'validate','--bundle='+str(aab)])
 apkset=output/'RSSsplat-Plus-local-test.apks'
 signing=['--ks='+str(key),'--ks-key-alias=rsssplat-plus-upload','--ks-pass=file:'+str(password)]
 common.run(['java','-jar',bundletool,'build-apks','--bundle='+str(aab),'--output='+str(apkset),'--overwrite','--max-threads=2','--aapt2='+str(aapt),*signing])
 universal=work/'universal.apks'
 common.run(['java','-jar',bundletool,'build-apks','--bundle='+str(aab),'--output='+str(universal),'--mode=universal','--max-threads=2','--aapt2='+str(aapt),*signing])
 apk=output/'RSSsplat-Plus-local-test.apk'
 with zipfile.ZipFile(universal) as package:apk.write_bytes(package.read('universal.apk'))
 common.run(['java','-jar',sdk/'lib/apksigner.jar','verify','--verbose',apk])
 certificate=subprocess.check_output(['keytool','-exportcert','-keystore',str(key),'-alias','rsssplat-plus-upload','-storepass:env','RSSSPLAT_SIGNING_PASSWORD'],env=env)
 (output/'upload-certificate.der').write_bytes(certificate)
 manifest=subprocess.check_output(['java','-jar',str(bundletool),'dump','manifest','--bundle='+str(aab),'--module=base'],text=True)
 (output/'AndroidManifest.xml').write_text(manifest)
 records=[{'artifact':path.name,'sha256':digest(path),'bytes':path.stat().st_size} for path in [aab,apkset,apk]]
 report={'result':'BUILT_NOT_SUBMITTED','application_id':identity['application_id'],'app_name':identity['app_name'],'version_name':identity['version_name'],'version_code':identity['version_code'],'min_sdk':26,'target_sdk':36,'source_input_sha256':source_hash(),'upload_certificate_sha256':hashlib.sha256(certificate).hexdigest(),'app_signing':'Google Play app-signing enrollment is still required; local test APKs use the upload key only.','purchase_model':'paid-upfront','price_embedded_in_app':False,'artifacts':records}
 (output/'build-report.json').write_text(json.dumps(report,indent=2)+'\n')
 (output/'SHA256SUMS.txt').write_text(''.join(record['sha256']+'  '+record['artifact']+'\n' for record in records))
 print(json.dumps(report,indent=2))

def main():
 p=argparse.ArgumentParser(description=__doc__)
 p.add_argument('--cache',type=Path,default=Path.home()/'.cache/rsssplat-play-toolchain')
 p.add_argument('--sdk-cache',type=Path,default=Path.home()/'.cache/cipherenc-android-toolchain')
 p.add_argument('--languages',default=','.join(common.LANGUAGES))
 p.add_argument('--output-dir',type=Path,default=PROJECT/'dist/play')
 build(p.parse_args())
if __name__=='__main__':main()
