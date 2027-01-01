#!/usr/bin/env python3
"""Écrit les dessins de l'appli à partir de formes.py.

    python3 tools/dessins/generer.py

Ne pas modifier les fichiers XML produits à la main : changer formes.py et relancer.
"""
from pathlib import Path
from formes import *

OUT_DIR=Path(__file__).resolve().parents[2]/'app/src/main/res/drawable'
names={P:'paper',PS:'paper_shadow',PL:'paper_light',K:'kraft',KS:'kraft_shadow',KL:'kraft_light',KD:'kraft_hole',N:'cat',W:'eye',I:'pupil',M:'metal'}

# --- Animations
def g(name,pivot,kids,*anims): return ('g',name,pivot,kids,anims)
def a(prop,ms,keys,loop=True): return (prop,ms,keys,loop)
BLINK=a('scaleY',4200,[(0,1),(.93,1),(.955,.06),(.98,1),(1,1)])
def sway(deg,ms=2600): return a('rotation',ms,[(0,0),(.25,deg),(.5,0),(.75,-deg),(1,0)])
def face(x,y,look=0,blink=BLINK,lookanim=None):
    """Tête avec les yeux à part pour qu'ils clignent."""
    h=head(x,y,look); base=h[:3]+h[7:]; eyes=h[3:5]; pup=h[5:7]
    pup=[g('pupils',(0,0),pup,lookanim)] if lookanim else pup
    return base+[g('eyes',(x,y-4),eyes+pup,blink)]
OUT={}
c=ART['cat_pull']
# 0 tige,1 papier,2 rouleau,3 ombre,4 clair,5 kraft,6 trou,7-8 perforations,9 queue,10 corps,11 bras,... tête, pattes
PULL=[(0,0),(.08,0),(.34,1),(.5,1),(.7,0),(1,0)]
OUT['cat_pull']=[c[0],c[1],
 g('perfs',(0,0),[perf(168,332,116),perf(168,332,196),perf(168,332,276)],a('translateY',1900,[(0,0),(.08,0),(.34,80),(1,80)])),
 *c[2:7],
 g('tail',(60,334),[c[9]],sway(5)), c[10],
 g('arm',(128,236),[c[11],c[-1]],a('rotation',1900,[(0,-10),(.08,-10),(.34,16),(.5,16),(.72,-10),(1,-10)])),
 *face(103,170)]
c=ART['cat_end']
OUT['cat_end']=[*c[:7],c[7],
 g('scrap',(235,66),[c[8],c[9]],sway(2,3000)), c[10],
 *face(250,262,look=-7,lookanim=a('translateX',5200,[(0,0),(.3,0),(.36,13),(.62,13),(.68,0),(1,0)]))]
c=ART['cat_sleep']
n=len(c)
OUT['cat_sleep']=[*c[:5],
 g('tail',(302,182),[c[6]],sway(4,4200)),
 g('body',(200,202),[c[5]],a('scaleY',3600,[(0,1),(.5,1.035),(1,1)])),
 *c[7:n-1],
 g('zbig',(250,55),[s(W,7,'M236,40L264,40L237,70L266,70')],a('translateY',3600,[(0,6),(.5,-6),(1,6)])),
 g('zsmall',(296,20),[s(W,7,'M286,16L306,16L287,37L307,37')],a('translateY',3600,[(0,-4),(.5,8),(1,-4)]))]
c=ART['cat_back']
OUT['cat_back']=[*c[:8],
 g('sheet',(276,240),[c[8],c[9]],a('translateY',800,[(0,-70),(.55,0),(.72,-9),(.86,0),(1,0)],False),a('rotation',800,[(0,-14),(.55,3),(1,0)],False)),
 g('tail',(126,330),[c[10]],sway(5)), c[11]]
c=ART['cat_gift']
OUT['cat_gift']=[g('tail',(108,330),[c[0]],sway(6)), c[1],
 g('offer',(174,330),[*face(174,142),c[-7],c[-6],g('play',(181,219),[c[-5]],a('scaleX',1500,[(0,1),(.5,1.13),(1,1)]),a('scaleY',1500,[(0,1),(.5,1.13),(1,1)])),*c[-4:]],
   a('translateY',650,[(0,70),(.6,-8),(1,0)],False))]

# --- Écriture en XML Android
def indent(n): return '    '*n
def shape(x,d):
    col='@color/'+names[x[1]]; i=indent(d)
    if x[0]=='f': return f'{i}<path\n{i}    android:fillColor="{col}"\n{i}    android:pathData="{x[2]}" />'
    return f'{i}<path\n{i}    android:pathData="{x[2]}"\n{i}    android:strokeWidth="{x[3]}"\n{i}    android:strokeColor="{col}"\n{i}    android:strokeLineCap="round"\n{i}    android:strokeLineJoin="round" />'
def tree(xs,d,targets):
    o=[]
    for x in xs:
        if x[0]!='g': o.append(shape(x,d)); continue
        _,name,(px,py),kids,anims=x; i=indent(d)
        targets.append((name,anims))
        first={p:k[0][1] for p,_,k,_ in anims}
        extra=''.join(f'\n{i}    android:{p}="{v}"' for p,v in first.items() if (p.startswith('scale') and v!=1) or (not p.startswith('scale') and v!=0))
        o.append(f'{i}<group\n{i}    android:name="{name}"\n{i}    android:pivotX="{px}"\n{i}    android:pivotY="{py}">\n{tree(kids,d+1,targets)}\n{i}</group>')
    return '\n'.join(o)
def avd(xs):
    t=[]; body=tree(xs,3,t)
    o=['<?xml version="1.0" encoding="utf-8"?>\n<animated-vector xmlns:android="http://schemas.android.com/apk/res/android"\n    xmlns:aapt="http://schemas.android.com/aapt">\n    <aapt:attr name="android:drawable">\n        <vector\n            android:width="360dp"\n            android:height="342dp"\n            android:viewportWidth="360"\n            android:viewportHeight="342">\n'+body+'\n        </vector>\n    </aapt:attr>']
    for name,anims in t:
        an=[]
        for prop,ms,keys,loop in anims:
            k='\n'.join(f'                        <keyframe\n                            android:fraction="{fr}"\n                            android:value="{v}"\n                            android:interpolator="@android:interpolator/fast_out_slow_in" />' for fr,v in keys)
            rep='\n                    android:repeatCount="infinite"' if loop else ''
            an.append(f'                <objectAnimator\n                    android:duration="{ms}"{rep}>\n                    <propertyValuesHolder android:propertyName="{prop}" android:valueType="floatType">\n{k}\n                    </propertyValuesHolder>\n                </objectAnimator>')
        o.append(f'    <target android:name="{name}">\n        <aapt:attr name="android:animation">\n            <set>\n'+'\n'.join(an)+'\n            </set>\n        </aapt:attr>\n    </target>')
    return '\n'.join(o)+'\n</animated-vector>\n'

def still(w,h,xs): return f'''<?xml version="1.0" encoding="utf-8"?>
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="{w}dp"
    android:height="{h}dp"
    android:viewportWidth="{w}"
    android:viewportHeight="{h}">
'''+'\n'.join(shape(x,1) for x in xs)+'\n</vector>\n'

# --- Icônes, en couleurs fixes
def body(a,mono=None):
    o=[]
    for x in a:
        c=mono or {I:N,M:N}.get(x[1],x[1])
        if x[0]=='f': o.append(f'        <path\n            android:fillColor="{c}"\n            android:pathData="{x[2]}" />')
        else: o.append(f'        <path\n            android:pathData="{x[2]}"\n            android:strokeWidth="{x[3]}"\n            android:strokeColor="{c}"\n            android:strokeLineCap="round" />')
    return '\n'.join(o)
def vec(size,g,tx,ty,inner,note): return f'''<?xml version="1.0" encoding="utf-8"?>
<!-- {note} -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="{size}dp"
    android:height="{size}dp"
    android:viewportWidth="{size}"
    android:viewportHeight="{size}">
    <group
        android:scaleX="{g}"
        android:scaleY="{g}"
        android:translateX="{tx:.2f}"
        android:translateY="{ty:.2f}">
{inner}
    </group>
</vector>
'''
def hole(cx,cy,rx,ry): return f'M{cx-rx},{cy}a{rx},{ry} 0,1 0,{2*rx} 0a{rx},{ry} 0,1 0,{-2*rx} 0z'
# Une couleur : la tête seule, yeux percés (sens inverse pour que le trou reste un trou).
h=head(0,0)[0][2]+hole(-23,-4,15,16)+hole(23,-5,15,16)+el(-23,-3,6,10)+el(23,-4,6,10)
inner=f'        <path\n            android:fillColor="#FFFFFF"\n            android:fillType="evenOdd"\n            android:pathData="{h}" />'

files={n:avd(xs) for n,xs in OUT.items()}
files|={n:still(132,112,ART[n]) for n in ('cat_face_good','cat_face_watch','cat_face_high')}
# Tête sans yeux, pour l'en-tête : les yeux sont dessinés par CatHead.
whole=head(66,64); files['cat_head']=still(132,112,whole[:3]+whole[7:])
files['ic_mark']=vec(108,ICON_SCALE,ICON_X,ICON_Y,body(ICON),"Le chat derrière son rouleau. Couleurs fixes : l'icône ne change pas la nuit.")
files['ic_mono']=vec(108,0.46,54,54+8*0.46,inner,"Version une couleur, pour les icônes à thème d'Android.")
files['ic_status']=vec(24,0.19,12,12+8*0.19,inner,'La tête du chat, pour la barre de notifications.')
for n,xml in files.items(): (OUT_DIR/f'{n}.xml').write_text(xml,encoding='utf-8')
print(len(files),'dessins écrits dans',OUT_DIR)
