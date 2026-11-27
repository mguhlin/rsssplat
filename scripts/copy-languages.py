#!/usr/bin/env python3
"""Stage optional language text packs. English is compiled into the interface."""
import argparse,json,shutil
from pathlib import Path
root=Path(__file__).resolve().parents[1]
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--destination',type=Path,required=True);p.add_argument('--languages',default='es,vi,ar,zh,hi,ur');a=p.parse_args()
codes=list(filter(None,a.languages.split(',')))
if any(code not in {'es','vi','ar','zh','hi','ur'} for code in codes):raise SystemExit('Unknown language pack')
a.destination.mkdir(parents=True,exist_ok=True)
for code in ['es','vi','ar','zh','hi','ur']:
 target=a.destination/(code+'.json')
 if code in codes:shutil.copy2(root/'languages'/(code+'.json'),target)
 elif target.exists():target.unlink()
print('Optional text packs:',','.join(codes) or 'none (English only)')
