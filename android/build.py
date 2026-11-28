#!/usr/bin/env python3
"""Build a signed RSSSplat native Android preview; keys stay outside the repo."""
import argparse,hashlib,json,os,secrets,shutil,subprocess,urllib.request,zipfile
from pathlib import Path
ROOT=Path(__file__).resolve().parent
PROJECT=ROOT.parent
ARTIFACTS=(('platform-36_r02.zip','2c1a80dd4d9f7d0e6dd336ec603d9b5c55a6f576'),('build-tools_r36_linux.zip','b0b6376977657e8ad9b969bacf4093601da2c6fb'))
def run(args, **kwargs):
    subprocess.run([str(value) for value in args], check=True, **kwargs)

def toolchain(cache):
    cache.mkdir(parents=True, exist_ok=True)
    for name, digest in ARTIFACTS:
        archive = cache / name
        if not archive.exists():
            print('Downloading official Android toolchain:', name, flush=True)
            urllib.request.urlretrieve('https://dl.google.com/android/repository/' + name, archive)
        if hashlib.sha1(archive.read_bytes()).hexdigest() != digest:
            raise SystemExit('Android toolchain checksum mismatch: ' + name)
        with zipfile.ZipFile(archive) as package:
            for info in package.infolist():
                destination = (cache / info.filename).resolve()
                if not destination.is_relative_to(cache.resolve()):
                    raise SystemExit('Invalid toolchain archive path')
                if destination.exists():
                    continue
                package.extract(info, cache)
                mode = (info.external_attr >> 16) & 0o777
                if mode and destination.is_file():
                    destination.chmod(mode)
    android = next(cache.rglob('android.jar'))
    aapt = next(cache.rglob('aapt2'))
    return android, aapt.parent
def main():
 p=argparse.ArgumentParser(description=__doc__)
 p.add_argument('--languages',default='es,vi,ar,zh,hi,ur',help='optional packs; English always present')
 p.add_argument('--cache',type=Path,default=Path.home()/'.cache/cipherenc-android-toolchain')
 p.add_argument('--output',type=Path,default=PROJECT/'dist/android/RSSSplat-Android-preview.apk')
 a=p.parse_args();android,tools=toolchain(a.cache.resolve());build=ROOT/'build'
 if build.exists():shutil.rmtree(build)
 for d in ['classes','dex','assets/languages']:(build/d).mkdir(parents=True)
 for code in filter(None,a.languages.split(',')):
  if code not in ['es','vi','ar','zh','hi','ur']:raise SystemExit('Unknown language: '+code)
  shutil.copy2(PROJECT/'languages'/f'{code}.json',build/'assets/languages'/f'{code}.json')
 shutil.copy2(ROOT/'language-history.json',build/'assets/language-history.json')
 run([tools/'aapt2','compile','--dir',ROOT/'res','-o',build/'resources.zip'])
 run([tools/'aapt2','link','-I',android,'--manifest',ROOT/'AndroidManifest.xml','--min-sdk-version','26','--target-sdk-version','36','-o',build/'unsigned.apk','-A',build/'assets',build/'resources.zip'])
 run(['java','com.sun.tools.javac.Main','-source','8','-target','8','-bootclasspath',str(tools/'core-lambda-stubs.jar')+os.pathsep+str(android),'-encoding','UTF-8','-d',build/'classes',*sorted((ROOT/'src').rglob('*.java'))])
 run(['java','-cp',tools/'lib/d8.jar','com.android.tools.r8.D8','--release','--min-api','26','--lib',android,'--output',build/'dex',*sorted((build/'classes').rglob('*.class'))])
 with zipfile.ZipFile(build/'unsigned.apk','a',zipfile.ZIP_DEFLATED) as z:
  for f in (build/'dex').glob('*.dex'):z.write(f,f.name)
 run([tools/'zipalign','-f','4',build/'unsigned.apk',build/'aligned.apk'])
 signing=Path.home()/'.local/share/rsssplat/android-preview-signing';signing.mkdir(parents=True,exist_ok=True,mode=0o700);signing.chmod(0o700)
 password=signing/'password';key=signing/'preview.p12'
 if not password.exists():password.write_text(secrets.token_urlsafe(32)+'\n');password.chmod(0o600)
 env={**os.environ,'RSSSPLAT_SIGNING_PASSWORD':password.read_text().strip()}
 if not key.exists():
  run(['keytool','-genkeypair','-keystore',key,'-storetype','PKCS12','-alias','rsssplat-preview','-keyalg','RSA','-keysize','3072','-validity','10000','-dname','CN=RSSSplat Preview, OU=Development Preview, O=SplatWorks','-storepass:env','RSSSPLAT_SIGNING_PASSWORD'],env=env);key.chmod(0o600)
 a.output.parent.mkdir(parents=True,exist_ok=True)
 run(['java','-jar',tools/'lib/apksigner.jar','sign','--ks',key,'--ks-key-alias','rsssplat-preview','--ks-pass','env:RSSSPLAT_SIGNING_PASSWORD','--v4-signing-enabled','false','--out',a.output,build/'aligned.apk'],env=env)
 run(['java','-jar',tools/'lib/apksigner.jar','verify','--verbose','--print-certs',a.output])
 print(json.dumps({'artifact':str(a.output),'sha256':hashlib.sha256(a.output.read_bytes()).hexdigest(),'languages':a.languages,'signing':'private preview identity; not store-qualified'}))
if __name__=='__main__':main()
