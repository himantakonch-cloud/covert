"""Draws the AC Scanner launcher icon (glass style). Run from app/src/main/res."""
from PIL import Image, ImageDraw, ImageFilter
import sys
def lerp(a,b,t): return tuple(int(a[i]+(b[i]-a[i])*t) for i in range(len(a)))
def layer(S,rgb): return Image.new('RGBA',(S,S),rgb+(0,))
def background(S):
    im=Image.new('RGBA',(S,S)); d=ImageDraw.Draw(im)
    for y in range(S): d.line([(0,y),(S,y)],fill=lerp((255,128,72,255),(206,52,40,255),y/S))
    k=S/108
    for box,col in [([-20,-25,60,45],(255,214,120,200)),([60,55,135,130],(255,80,140,170)),([70,-10,120,35],(255,170,110,150))]:
        b=layer(S,col[:3]); ImageDraw.Draw(b).ellipse([v*k for v in box],fill=col)
        im.alpha_composite(b.filter(ImageFilter.GaussianBlur(14*k)))
    return im
def foreground(S):
    k=S/108; im=Image.new('RGBA',(S,S),(0,0,0,0))
    box=[34*k,29*k,74*k,78*k]
    sh=layer(S,(110,20,10)); ImageDraw.Draw(sh).rounded_rectangle([box[0]+1*k,box[1]+4*k,box[2]+1*k,box[3]+4*k],radius=7*k,fill=(110,20,10,90))
    im.alpha_composite(sh.filter(ImageFilter.GaussianBlur(4*k)))
    card=layer(S,(255,255,255)); cd=ImageDraw.Draw(card)
    cd.rounded_rectangle(box,radius=7*k,fill=(255,255,255,96))
    shine=layer(S,(255,255,255)); sd=ImageDraw.Draw(shine)
    for i in range(int(26*k)): sd.line([(box[0],box[1]+i),(box[2],box[1]+i)],fill=(255,255,255,int(120*(1-i/(26*k)))))
    mask=Image.new('L',(S,S),0); ImageDraw.Draw(mask).rounded_rectangle(box,radius=7*k,fill=255)
    shine.putalpha(Image.composite(shine.getchannel('A'),Image.new('L',(S,S),0),mask))
    card.alpha_composite(shine); cd=ImageDraw.Draw(card)
    cd.rounded_rectangle(box,radius=7*k,outline=(255,255,255,240),width=max(1,int(1.6*k)))
    for yy,ww in [(40,32),(46,32),(52,32),(58,22),(66,28)]:
        cd.rounded_rectangle([40*k,yy*k,(40+ww*0.84)*k,(yy+2.6)*k],radius=1.3*k,fill=(255,255,255,240))
    im.alpha_composite(card); d=ImageDraw.Draw(im)
    t=3.6*k; L=10*k
    for (cx,cy,sx,sy) in [(26,21,1,1),(82,21,-1,1),(26,87,1,-1),(82,87,-1,-1)]:
        cx*=k; cy*=k
        d.rounded_rectangle([min(cx,cx+sx*L),min(cy,cy+sy*t),max(cx,cx+sx*L),max(cy,cy+sy*t)],radius=t/2,fill=(255,255,255,255))
        d.rounded_rectangle([min(cx,cx+sx*t),min(cy,cy+sy*L),max(cx,cx+sx*t),max(cy,cy+sy*L)],radius=t/2,fill=(255,255,255,255))
    glow=layer(S,(255,236,190)); ImageDraw.Draw(glow).rounded_rectangle([26*k,51.5*k,82*k,56.5*k],radius=2.5*k,fill=(255,236,190,230))
    im.alpha_composite(glow.filter(ImageFilter.GaussianBlur(2.4*k)))
    ImageDraw.Draw(im).rounded_rectangle([28*k,53.3*k,80*k,54.8*k],radius=0.8*k,fill=(255,255,255,255))
    return im
preview=sys.argv[1] if len(sys.argv)>1 else None
for n,m in {'mdpi':1,'hdpi':1.5,'xhdpi':2,'xxhdpi':3,'xxxhdpi':4}.items():
    S=int(108*m); B=S*4
    foreground(B).resize((S,S),Image.LANCZOS).save(f'mipmap-{n}/ic_launcher_foreground.png')
    background(B).resize((S,S),Image.LANCZOS).save(f'mipmap-{n}/ic_launcher_background.png')
    L=int(48*m); LB=L*4; F=int(LB*108/72)
    full=background(F); full.alpha_composite(foreground(F)); off=(F-LB)//2; full=full.crop((off,off,off+LB,off+LB))
    for nm,shape in [('ic_launcher','sq'),('ic_launcher_round','c')]:
        mask=Image.new('L',(LB,LB),0); md=ImageDraw.Draw(mask)
        md.rounded_rectangle([0,0,LB-1,LB-1],radius=LB*0.23,fill=255) if shape=='sq' else md.ellipse([0,0,LB-1,LB-1],fill=255)
        o=Image.new('RGBA',(LB,LB),(0,0,0,0)); o.paste(full,(0,0),mask); o.resize((L,L),Image.LANCZOS).save(f'mipmap-{n}/{nm}.png')
        if preview and n=='xxxhdpi' and shape=='sq': o.resize((512,512),Image.LANCZOS).save(preview)
