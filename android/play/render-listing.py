#!/usr/bin/env python3
"""Render the existing code-native RSS/Plus mark and editable store artwork."""
from pathlib import Path
import argparse,xml.etree.ElementTree as ET
from PIL import Image,ImageDraw,ImageFont
ROOT=Path(__file__).resolve().parent;PROJECT=ROOT.parent.parent
p=argparse.ArgumentParser(description=__doc__);p.add_argument('--output-dir',type=Path,default=PROJECT/'dist/play/listing');a=p.parse_args();a.output_dir.mkdir(parents=True,exist_ok=True)
ns='{http://schemas.android.com/apk/res/android}'
vector=ET.parse(ROOT/'res/drawable/rss_plus_icon.xml').getroot()
paths=''.join('<path fill="'+node.get(ns+'fillColor')+'" d="'+node.get(ns+'pathData')+'"/>' for node in vector)
icon='<svg xmlns="http://www.w3.org/2000/svg" width="512" height="512" viewBox="0 0 108 108">'+paths+'</svg>'
feature='''<svg xmlns="http://www.w3.org/2000/svg" width="1024" height="500" viewBox="0 0 1024 500"><rect width="1024" height="500" fill="#f5f3ff"/><rect width="1024" height="10" fill="#7c3aed"/><g transform="translate(70 139) scale(2.05)">'''+paths+'''</g><g font-family="DejaVu Sans, sans-serif" fill="#171933"><text x="350" y="190" font-size="53" font-weight="bold">RSSsplat Plus</text><text x="352" y="248" font-size="25">Your feeds. Your reading space.</text><text x="352" y="306" font-size="21" fill="#5a4d76">Offline reading · Topic folders · Read aloud</text><text x="352" y="355" font-size="18" fill="#5a4d76">A one-time paid Android app for Google Play</text></g></svg>'''
(ROOT/'listing/icon-512.svg').write_text(icon);(ROOT/'listing/feature-1024x500.svg').write_text(feature)
# Quarter-circle rings use the same 108-unit geometry as the native vector mark.
def mark(size):
 scale=size*4/108;image=Image.new('RGB',(size*4,size*4),'#7c3aed');draw=ImageDraw.Draw(image)
 def box(values):return tuple(round(value*scale) for value in values)
 draw.ellipse(box((18,69,32,83)),fill='white')
 for radius in [38.5,64.5]:draw.arc(box((18-radius,90-radius,18+radius,90+radius)),270,360,fill='white',width=round(11*scale))
 draw.rectangle(box((81,12,87,40)),fill='white');draw.rectangle(box((70,23,98,29)),fill='white')
 return image.resize((size,size),Image.Resampling.LANCZOS)
mark(512).save(a.output_dir/'icon-512.png')
image=Image.new('RGB',(1024,500),'#f5f3ff');draw=ImageDraw.Draw(image);draw.rectangle((0,0,1024,9),fill='#7c3aed');image.paste(mark(221),(70,139))
fonts=Path('/usr/share/fonts/truetype/dejavu')
for xy,text,size,color,bold in [((350,137),'RSSsplat Plus',53,'#171933',True),((352,223),'Your feeds. Your reading space.',25,'#171933',False),((352,285),'Offline reading · Topic folders · Read aloud',21,'#5a4d76',False),((352,337),'A one-time paid Android app for Google Play',18,'#5a4d76',False)]:
 font=ImageFont.truetype(str(fonts/('DejaVuSans-Bold.ttf' if bold else 'DejaVuSans.ttf')),size);draw.text(xy,text,font=font,fill=color)
image.save(a.output_dir/'feature-1024x500.png');print(a.output_dir)
