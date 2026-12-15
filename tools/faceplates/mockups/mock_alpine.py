import sys
sys.path.insert(0,'/home/claude/90s-wjol/tools/faceplates')
from fpkit import *
W,H=2172,724; UNIT=(60,60,2112,664)
c=Canvas(W,H,ss=2)
unit_body(c,UNIT,radius=30,face=(0.045,0.048,0.054),face_tex='g',face_tex_amt=0.45,trim=(0.58,0.60,0.64),trim_w=10,face_grad=(1.2,0.85))
tex=c.grain(0.8)
LIGHT=(0.60,0.62,0.61); INK=(0.10,0.10,0.10)
# knob left, eject above
knob(c,240,420,128,mark=-60,knurl=48,ring=(0.04,0.04,0.045),cap=(0.30,0.31,0.33))
f,b=backlit_cap(c,240,176,140,64,(0.16,0.16,0.18),None,kind='eject',icon_s=20,ink=(0.60,0.62,0.66),r=10,cap_glow=0.0,ks=0.5)
c.text('EJECT',240,232,'chakra-petch-600.ttf',18,(0.62,0.64,0.68),anchor='cm',tracking=3)
for gx in (440,1370):
    groove(c,gx,96,gx,632)
# display
lcd=(500,120,1300,310)
c.solid(sd_box(*lcd,10),(lcd[0]-8,lcd[1]-8,lcd[2]+8,lcd[3]+8),(0.02,0.03,0.025),bevel=6,height=-0.5,ks=0.0,kd=0.9,inner_dark=0.6)
inner=(lcd[0]+10,lcd[1]+10,lcd[2]-10,lcd[3]-10)
c.fill(sd_box(*inner,6),inner,(0.01,0.045,0.03))
G=(0.30,1.0,0.55)
for lay in ('rgb','lit'):
    kw=dict(layer='lit',gain=0.9,halo=4) if lay=='lit' else {}
    col=G if lay=='rgb' else (1,1,1)
    c.text('93.3',700,225,'orbitron-700.ttf',112,col,anchor='cm',tracking=6,**kw)
    c.text('MHz',950,262,'chakra-petch-700.ttf',30,col,anchor='lm',tracking=3,**kw)
    c.text('FM1   ST   LOUD',560,160,'chakra-petch-700.ttf',24,col,anchor='lm',tracking=4,**kw)
    c.text('R&B  WJAM',1260,160,'chakra-petch-700.ttf',24,col,anchor='rm',tracking=4,**kw)
# cassette slot + door
door=(500,360,1300,470)
c.solid(sd_box(*door,12),door,(0.09,0.095,0.105),bevel=6,height=0.8,ks=0.4,shadow=(0,3,6,0.6),tex=c.brush('h'),tex_amt=0.12,metal=0.3)
slot=(530,398,1270,432)
c.fill(sd_box(*slot,4),slot,(0.004,0.004,0.006))
c.text('CASSETTE',900,452,'chakra-petch-600.ttf',16,(0.55,0.57,0.62),anchor='cm',tracking=5)
# small function row
for i,t in enumerate(('BAND','LOUD','DISP','EQ','MUTE')):
    backlit_cap(c,540+i*150,552,126,60,(0.14,0.145,0.16),t,ink=(0.66,0.68,0.72),size=21,r=8,cap_glow=0.0,ks=0.4,fnt='chakra-petch-700.ttf',tracking=1)
# brand
c.text('ALTIVO',1740,106,'audiowide-400.ttf',42,(0.84,0.86,0.90),anchor='cm',tracking=4,skew=0.12)
c.text('AX-7290',1740,150,'rajdhani-600.ttf',26,(0.58,0.60,0.64),anchor='cm',tracking=3)
# seek keys (light)
backlit_cap(c,1540,262,150,74,LIGHT,None,kind='seek_l',icon_s=24,ink=INK,r=10,tex=tex,tex_amt=0.05,cap_glow=0.0,ks=0.4)
backlit_cap(c,1720,262,150,74,LIGHT,None,kind='seek_r',icon_s=24,ink=INK,r=10,tex=tex,tex_amt=0.05,cap_glow=0.0,ks=0.4)
c.text('SEEK / SCAN',1630,322,'chakra-petch-600.ttf',16,(0.55,0.57,0.62),anchor='cm',tracking=4)
# 6 presets, light
for i in range(6):
    backlit_cap(c,1470+i*104,470,92,92,LIGHT,str(i+1),ink=INK,size=40,r=10,tex=tex,tex_amt=0.05,cap_glow=0.0,ks=0.4,fnt='chakra-petch-700.ttf')
c.text('PRESET',1470+2.5*104,540,'chakra-petch-600.ttf',16,(0.55,0.57,0.62),anchor='cm',tracking=5)
wjol_badge(c,1730,600,156,34,body=(0.05,0.05,0.06),edge=(0.55,0.57,0.62),c1=(0.40,1.0,0.60))
c.preview('alpine_mock.png',lit_gain=1.0,tint=(0.30,1.0,0.55))
