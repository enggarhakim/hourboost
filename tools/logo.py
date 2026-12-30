"""Draws the HourBoost logo once and writes it as SVG and as Android vector drawables."""
import sys
import re
def tidy(t): return re.sub(r'-?\d+\.\d+',lambda m:f'{round(float(m.group()),2):g}',t)
def circle(cx,cy,r): return f"M{cx-r},{cy} a{r},{r} 0 1,0 {2*r},0 a{r},{r} 0 1,0 {-2*r},0 Z"
def cross(cx,cy,a,w):
    h=w/2
    return f"M{cx-h},{cy-a} H{cx+h} V{cy-h} H{cx+a} V{cy+h} H{cx+h} V{cy+a} H{cx-h} V{cy+h} H{cx-a} V{cy-h} H{cx-h} Z"
PAD=("M38,37.5 C41,37.5 42.5,40 46,40 H62 C65.5,40 67,37.5 70,37.5 C79,37.5 83.5,46 85.5,57 "
     "C87.3,67 86,76 79.5,76 C73.5,76 71.5,66.5 66.5,66.5 H41.5 C36.5,66.5 34.5,76 28.5,76 C22,76 20.7,67 22.5,57 C24.5,46 29,37.5 38,37.5 Z")
DPAD=cross(30.9,52,3.9,2.7)
BTN=[circle(77.1,48.9,1.6),circle(77.1,55.1,1.6),circle(74,52,1.6),circle(80.2,52,1.6)]
CX,CY=54,54
def ticks():
    out=[]
    for x,y,w,h in((-.8,-12.2,1.6,3),(-.8,9.2,1.6,3),(-12.2,-.8,3,1.6),(9.2,-.8,3,1.6)):
        out.append(f"M{CX+x:g},{CY+y:g} h{w} v{h} h{-w} Z")
    return " ".join(out)
RED,DARK,INK,FACE,PADC='#C8102E','#8E0B20','#2A0A10','#FFFFFF','#FFD9DD'
HANDS=f"M{CX},{CY} V{CY-8.8} M{CX},{CY} L{CX+6.2},{CY+3.6}"
PX,PY=66.5,40.5
SCALE=.92 # Keeps the pad inside the round icons of some launchers.
# (kind, path, colour, stroke width)
FG=[('f',PAD,PADC),*[('f',p,RED) for p in [DPAD,*BTN]],
    ('f',circle(CX,CY,18),RED),('f',circle(CX,CY,16.2),INK),('f',circle(CX,CY,13.8),FACE),
    ('f',ticks(),INK),('s',HANDS,INK,2.6),('f',circle(CX,CY,2.1),RED),
    ('f',circle(PX,PY,8.6),RED),('f',circle(PX,PY,7.2),FACE),('f',cross(PX,PY,4.6,2.7),RED)]
def svg(size=512):
    b=''.join(f'  <path fill="{s[2]}" d="{s[1]}"/>\n' if s[0]=='f' else f'  <path fill="none" stroke="{s[2]}" stroke-width="{s[3]}" stroke-linecap="round" d="{s[1]}"/>\n' for s in FG)
    return f'<svg xmlns="http://www.w3.org/2000/svg" viewBox="18 18 72 72" width="{size}" height="{size}">\n  <title>HourBoost</title>\n  <rect x="18" y="18" width="72" height="72" rx="16" fill="{RED}"/>\n  <g transform="translate(54 54) scale({SCALE}) translate(-54 -54)">\n{b}  </g>\n</svg>\n'
def vec(shapes,dp,vp):
    b=''
    for s in shapes:
        ft='\n        android:fillType="evenOdd"' if len(s)>4 or (s[0]=='e') else ''
        c='#FF'+s[2][1:]
        if s[0] in'fe': b+=f'    <path\n        android:fillColor="{c}"{ft}\n        android:pathData="{s[1]}" />\n'
        else: b+=f'    <path\n        android:strokeColor="{c}"\n        android:strokeWidth="{s[3]}"\n        android:strokeLineCap="round"\n        android:pathData="{s[1]}" />\n'
    if vp==108: b=f'    <group\n        android:pivotX="54"\n        android:pivotY="54"\n        android:scaleX="{SCALE}"\n        android:scaleY="{SCALE}">\n{b}    </group>\n'
    return f'<vector xmlns:android="http://schemas.android.com/apk/res/android"\n    android:width="{dp}dp"\n    android:height="{dp}dp"\n    android:viewportWidth="{vp}"\n    android:viewportHeight="{vp}">\n{b}</vector>\n'
W='#FFFFFF'
# One colour: the clock is cut out of the pad.
MONO=[('e',circle(CX,CY,16.5)+' '+circle(CX,CY,13.7),W),('s',HANDS,W,2.6),
      ('f',"M38,37.5 C29,37.5 24.5,46 22.5,57 C20.7,67 22,76 28.5,76 C34,76 36,67.9 40.2,66.7 A19,19 0 0,1 40.3,40.8 C39.4,38.6 38.8,37.5 38,37.5 Z",W),
      ('f',"M85.5,57 C87.3,67 86,76 79.5,76 C74,76 72,67.9 67.8,66.7 A19,19 0 0,0 72.6,50.4 A11.5,11.5 0 0,0 79.6,43 C82.6,46.8 84.4,51.6 85.5,57 Z",W),
      ('f',cross(PX+4.6,PY-3,5.6,3.2),W)]
NOTE=[('e',circle(10.5,13.5,8.5)+' '+circle(10.5,13.5,6.5),W),('s',"M10.5,13.5 V8.9 M10.5,13.5 L13.6,15.3",W,1.8),('f',cross(19.2,4.8,3.8,2.2),W)]
if __name__=='__main__':
    R=sys.argv[1]
    open(f'{R}/docs/logo.svg','w').write(tidy(svg()))
    D=f'{R}/app/src/main/res/drawable/'
    open(D+'ic_launcher_foreground.xml','w').write(tidy(vec(FG,108,108)))
    open(D+'ic_launcher_monochrome.xml','w').write(tidy(vec(MONO,108,108)))
    open(D+'ic_notification.xml','w').write(tidy(vec(NOTE,24,24)))
