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
LANGUAGES=('es','vi','ar','zh','hi','ur')
NS='{http://schemas.android.com/apk/res/android}'

def source_files(channel='direct'):
 if channel not in ('direct','play'):raise ValueError('Unknown distribution channel')
 return sorted((ROOT/'src').rglob('*.java'))+sorted((ROOT/'channels'/channel).rglob('*.java'))

def prepare(build,android,tools,*,channel='direct',languages='es,vi,ar,zh,hi,ur',aapt=None,profile=None):
 """Compile common native code with exactly one update adapter and manifest identity."""
 import xml.etree.ElementTree as ET
 if build.exists():shutil.rmtree(build)
 for directory in ['classes','dex','assets/languages','generated/org/splatworks/rsssplat']:(build/directory).mkdir(parents=True,exist_ok=True)
 for code in filter(None,languages.split(',')):
  if code not in LANGUAGES:raise ValueError('Unknown language: '+code)
  shutil.copy2(PROJECT/'languages'/f'{code}.json',build/'assets/languages'/f'{code}.json')
 shutil.copy2(ROOT/'language-history.json',build/'assets/language-history.json')
 shutil.copy2(PROJECT/'LICENSE',build/'assets/LICENSE.txt')
 ET.register_namespace('android',NS[1:-1])
 manifest=ET.parse(ROOT/'AndroidManifest.xml');element=manifest.getroot();application=element.find('application')
 defaults={'application_id':element.get('package'),'app_name':'RSSSplat','version_name':element.get(NS+'versionName'),'version_code':int(element.get(NS+'versionCode')),'privacy_policy':'https://mguhlin.github.io/rsssplat/privacy-policy.html'}
 identity={**defaults,**(profile or {})}
 import re
 if not re.fullmatch(r'[a-z][a-z0-9_]*(?:\.[a-z][a-z0-9_]*)+',identity['application_id']):raise ValueError('Invalid application ID')
 if not isinstance(identity['version_code'],int) or not 0<identity['version_code']<=2100000000:raise ValueError('Invalid version code')
 element.set('package',identity['application_id']);element.set(NS+'versionName',identity['version_name']);element.set(NS+'versionCode',str(identity['version_code']));application.set(NS+'label',identity['app_name'])
 # Java classes retain their common namespace when the paid application ID differs.
 for component in list(application):
  name=component.get(NS+'name','')
  if name.startswith('.'):component.set(NS+'name','org.splatworks.rsssplat'+name)
 if channel=='play':application.set(NS+'icon','@drawable/rss_plus_icon')
 manifest.write(build/'AndroidManifest.xml',encoding='utf-8',xml_declaration=True)
 values={'APP_NAME':identity['app_name'],'APPLICATION_ID':identity['application_id'],'PRIVACY_POLICY':identity['privacy_policy']}
 code='package org.splatworks.rsssplat;\nfinal class Distribution {\n'
 code+=' static final boolean PLAY_STORE='+('true' if channel=='play' else 'false')+';\n'
 for name,value in values.items():code+=' static final String '+name+'='+json.dumps(value,ensure_ascii=True)+';\n'
 code+='}\n';generated=build/'generated/org/splatworks/rsssplat/Distribution.java';generated.write_text(code)
 compiler=aapt or tools/'aapt2'
 run([compiler,'compile','--dir',ROOT/'res','-o',build/'resources.zip'])
 resources=[build/'resources.zip']
 if channel=='play':
  run([compiler,'compile','--dir',ROOT/'play/res','-o',build/'play-resources.zip']);resources.append(build/'play-resources.zip')
 run(['java','com.sun.tools.javac.Main','-source','8','-target','8','-bootclasspath',str(tools/'core-lambda-stubs.jar')+os.pathsep+str(android),'-encoding','UTF-8','-d',build/'classes',*source_files(channel),generated])
 run(['java','-cp',tools/'lib/d8.jar','com.android.tools.r8.D8','--release','--min-api','26','--lib',android,'--output',build/'dex',*sorted((build/'classes').rglob('*.class'))])
 return identity,resources

def ensure_signing(directory,alias,filename,subject):
 """Create a local signing identity; never enrol, transmit or publish a private key."""
 directory.mkdir(parents=True,exist_ok=True,mode=0o700);directory.chmod(0o700)
 password=directory/'password';key=directory/filename
 if key.exists() and not password.exists():raise RuntimeError('Signing password is missing; restore the private signing backup')
 if not password.exists():password.write_text(secrets.token_urlsafe(32)+'\n');password.chmod(0o600)
 env={**os.environ,'RSSSPLAT_SIGNING_PASSWORD':password.read_text().strip()}
 if not key.exists():
  run(['keytool','-genkeypair','-keystore',key,'-storetype','PKCS12','-alias',alias,'-keyalg','RSA','-keysize','3072','-validity','10000','-dname',subject,'-storepass:env','RSSSPLAT_SIGNING_PASSWORD'],env=env);key.chmod(0o600)
 return key,password,env

def main():
 p=argparse.ArgumentParser(description=__doc__)
 p.add_argument('--languages',default=','.join(LANGUAGES),help='optional packs; English always present')
 p.add_argument('--cache',type=Path,default=Path.home()/'.cache/cipherenc-android-toolchain')
 p.add_argument('--output',type=Path,default=PROJECT/'dist/android/RSSSplat-Android-preview.apk')
 a=p.parse_args();android,tools=toolchain(a.cache.resolve());build=ROOT/'build'
 identity,resources=prepare(build,android,tools,languages=a.languages)
 run([tools/'aapt2','link','-I',android,'--manifest',build/'AndroidManifest.xml','--min-sdk-version','26','--target-sdk-version','36','-o',build/'unsigned.apk','-A',build/'assets',*resources])
 with zipfile.ZipFile(build/'unsigned.apk','a',zipfile.ZIP_DEFLATED) as package:
  for file in (build/'dex').glob('*.dex'):package.write(file,file.name)
 run([tools/'zipalign','-f','4',build/'unsigned.apk',build/'aligned.apk'])
 key,password,env=ensure_signing(Path.home()/'.local/share/rsssplat/android-preview-signing','rsssplat-preview','preview.p12','CN=RSSSplat Preview, OU=Development Preview, O=SplatWorks')
 a.output.parent.mkdir(parents=True,exist_ok=True)
 run(['java','-jar',tools/'lib/apksigner.jar','sign','--ks',key,'--ks-key-alias','rsssplat-preview','--ks-pass','env:RSSSPLAT_SIGNING_PASSWORD','--v4-signing-enabled','false','--out',a.output,build/'aligned.apk'],env=env)
 run(['java','-jar',tools/'lib/apksigner.jar','verify','--verbose','--print-certs',a.output])
 print(json.dumps({'artifact':str(a.output),'sha256':hashlib.sha256(a.output.read_bytes()).hexdigest(),'languages':a.languages,'signing':'private preview identity; not store-qualified'}))
if __name__=='__main__':main()
