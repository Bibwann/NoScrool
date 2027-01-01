#!/usr/bin/env python3
"""Images de la fiche Play Store : icône 512 x 512, bannière 1024 x 500 et captures.

    SCREENSHOTS=/tmp/captures ./gradlew :app:testPlayDebugUnitTest --rerun
    python3 tools/dessins/fiche.py /tmp/captures

Demande Node et Playwright avec Chromium.
"""
import subprocess, sys, tempfile
from pathlib import Path
from formes import *

ROOT=Path(__file__).resolve().parents[2]
IMAGES=ROOT/'fastlane/metadata/android/fr-FR/images'
FONTS=ROOT/'app/src/main/res/font'

def svg(x): return f'<path d="{x[2]}" fill="{x[1]}"/>' if x[0]=='f' else f'<path d="{x[2]}" fill="none" stroke="{x[1]}" stroke-width="{x[3]}" stroke-linecap="round" stroke-linejoin="round"/>'
def draw(xs): return ''.join(map(svg,xs))
STYLE=f'''<meta charset="utf-8"><style>
@font-face{{font-family:titre;src:url({(FONTS/"display.ttf").as_uri()})}}
@font-face{{font-family:texte;src:url({(FONTS/"body.ttf").as_uri()})}}
body{{margin:0;background:{B};color:{W};overflow:hidden}}</style>'''

# Google arrondit les coins lui-même : l'icône est un carré plein.
icon=f'{STYLE}<svg viewBox="18 18 72 72" width="512" height="512" style="display:block"><g transform="translate({ICON_X},{ICON_Y}) scale({ICON_SCALE})">{draw(ICON)}</g></svg>'
banner=f'''{STYLE}<svg viewBox="0 0 360 342" width="500" height="475" style="position:absolute;right:-14px;bottom:0">{draw(flat(ART["cat_pull"]))}</svg>
<div style="position:absolute;left:64px;top:128px;width:520px"><div style="font:80px/1 titre">Scrouleau</div>
<div style="font:32px/1.3 texte;margin-top:26px">Limite Reels, TikTok et Shorts.<br>Laisse passer tes potes.</div></div>'''

SHOT='''const {chromium}=require('playwright');(async()=>{const [,,page,out,w,h]=process.argv;const b=await chromium.launch();
const p=await b.newPage({viewport:{width:+w,height:+h}});await p.goto('file://'+page);await p.evaluate(()=>document.fonts.ready);await p.screenshot({path:out});await b.close()})()'''
IMAGES.mkdir(parents=True,exist_ok=True)
pages=[('icon',icon,512,512),('featureGraphic',banner,1024,500)]
# Repasser par Chromium enlève la transparence, que Google refuse dans les captures.
if len(sys.argv)>1:
    (IMAGES/'phoneScreenshots').mkdir(exist_ok=True)
    for i,name in enumerate(('attente','bloque-pote','nuit','sante'),1):
        src=(Path(sys.argv[1])/f'{name}.png').resolve().as_uri()
        # Le bilan est une longue page : on coupe entre deux paragraphes.
        pages.append((f'phoneScreenshots/{i}',f'{STYLE}<img src="{src}" style="display:block">',1179,1850 if name=='sante' else 2100))
with tempfile.TemporaryDirectory() as tmp:
    for name,html,w,h in pages:
        page=Path(tmp)/'page.html'; page.write_text(html,encoding='utf-8')
        subprocess.run(['node','-e',SHOT.replace('[,,page','[,page'),str(page),str(IMAGES/f'{name}.png'),str(w),str(h)],check=True)
        print(IMAGES/f'{name}.png')
