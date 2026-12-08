#!/usr/bin/env python3
"""Report remaining owner/store actions separately from local technical evidence."""
import argparse,json,urllib.request
from pathlib import Path
ROOT=Path(__file__).resolve().parent;PROJECT=ROOT.parent.parent

def main():
 parser=argparse.ArgumentParser(description=__doc__);parser.add_argument('--check-live-policy',action='store_true');args=parser.parse_args()
 edition=json.loads((ROOT/'edition.json').read_text());output=PROJECT/'dist/play';pending=[]
 technical=None;runtime=None
 if (output/'verification.json').exists():technical=json.loads((output/'verification.json').read_text())
 if (output/'runtime-verification.json').exists():runtime=json.loads((output/'runtime-verification.json').read_text())
 if not technical or technical['result']!='PASS_TECHNICAL_CANDIDATE':pending.append('Complete final AAB/local-APK technical verification.')
 if not runtime or runtime['result']!='PASS_INSTALLED_LOCAL_SPLITS' or not technical or runtime['artifacts']!=technical['artifacts']:pending.append('Run installed split-APK tests against these exact candidate bytes.')
 if not edition.get('publisher_display_name'):pending.append('Choose the verified publisher display name and complete Play Console account verification.')
 if not edition.get('support_email'):pending.append('Provide the public customer-support email for the paid store listing.')
 if not edition.get('fee_rate_confirmed_in_play_console'):pending.append('Confirm applicable merchant/service-fee program; recalculate the price if needed.')
 if not edition.get('price_configured_in_play_console'):pending.append('Configure paid-upfront pricing in Play Console; proposed US price is $'+edition['proposed_base_price']+'.')
 pending.extend(['Complete the payments profile, bank payout and tax information in Google Play.','Enrol Play App Signing and register the local upload certificate.','Complete and review the Data safety, content-rating, audience and any news-app declarations.','Install from a Play test track and verify purchase/delivery, Play signatures and updates.','Complete physical-phone speech/audio, TalkBack, minimum-OS and real-provider testing.','Complete any account-specific closed-test/production-access requirement, then submit for review.'])
 policy='NOT_CHECKED'
 if args.check_live_policy:
  try:
   request=urllib.request.Request(edition['privacy_policy'],headers={'User-Agent':'RSSsplat-Plus-release-verification'})
   with urllib.request.urlopen(request,timeout=30) as response:html=response.read(512*1024).decode()
   if 'RSSsplat Plus' not in html:raise ValueError('Expected app name missing')
   policy='PASS'
  except Exception:policy='FAIL';pending.append('Publish and verify the Plus privacy-policy URL.')
 result={'status':'PREPARED_NOT_SUBMITTED','application_id':edition['application_id'],'technical_result':technical['result'] if technical else 'NOT_RUN','runtime_result':runtime['result'] if runtime else 'NOT_RUN','public_privacy_policy':policy,'pricing':{key:edition[key] for key in ['currency','target_proceeds','assumed_service_fee_percent','proposed_base_price']},'remaining_owner_and_store_actions':pending}
 output.mkdir(parents=True,exist_ok=True);(output/'submission-readiness.json').write_text(json.dumps(result,indent=2)+'\n');print(json.dumps(result,indent=2))
if __name__=='__main__':main()
