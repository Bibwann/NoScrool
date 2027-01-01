#!/usr/bin/env python3
"""Écrit les dessins de l'appli à partir de formes.py.

    python3 tools/dessins/generer.py

Ne pas modifier les fichiers XML produits à la main : changer formes.py et relancer.
"""
from pathlib import Path
from formes import *

OUT_DIR=Path(__file__).resolve().parents[2]/'app/src/main/res/drawable'
names={P:'paper',PS:'paper_shadow',PL:'paper_light',PD:'paper_deep',K:'kraft',KS:'kraft_shadow',KL:'kraft_light',KD:'kraft_hole',
       N:'cat',NL:'cat_light',W:'eye',I:'pupil',M:'metal',ML:'metal_light',B:'wall',BS:'wall_shadow'}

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
# Une couleur : la tête seule, yeux percés (un trou dans la tête, une pupille dans le trou).
holes=[x[2] for x in flat(eyes(0,0))]
h=head(0,0)[0][0][2]+''.join(holes[:4])
inner=f'        <path\n            android:fillColor="#FFFFFF"\n            android:fillType="evenOdd"\n            android:pathData="{h}" />'

FACES=('cat_face_good','cat_face_watch','cat_face_high')
files={n:avd(xs) for n,xs in ART.items() if n not in FACES}
files|={n:still(150,128,flat(ART[n])) for n in FACES}
# La tête de l'en-tête est en deux morceaux : CatHead fait cligner les yeux et bouge les pupilles.
skull,look,snout=head(75,76)
files['cat_head']=still(150,128,skull+snout)
files['cat_eyes']=still(150,128,look[:2])
files['cat_face_calm']=still(150,128,flat(face(75,76)))
files|={k:still(64,64,xs) for k,xs in STICKERS.items()}
files|={k:still(24,24,[f(W,d)]) for k,d in TABS.items()}
files['ic_mark']=vec(108,ICON_SCALE,ICON_X,ICON_Y,body(ICON),"Le chat derrière son rouleau. Couleurs fixes : l'icône ne change pas la nuit.")
files['ic_mono']=vec(108,0.46,54,54+8*0.46,inner,"Version une couleur, pour les icônes à thème d'Android.")
files['ic_status']=vec(24,0.19,12,12+8*0.19,inner,'La tête du chat, pour la barre de notifications.')
for n,xml in files.items(): (OUT_DIR/f'{n}.xml').write_text(xml,encoding='utf-8')
print(len(files),'dessins écrits dans',OUT_DIR)
