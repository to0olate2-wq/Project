import cairocffi as C, math, random
from PIL import Image,ImageDraw,ImageFont
F='/home/claude/project/app/src/main/res/font/'
def hx(s,a=1): s=s.lstrip('#'); return tuple(int(s[i:i+2],16)/255 for i in(0,2,4))+(a,)
def grad(c,x0,y0,x1,y1,stops):
    g=C.LinearGradient(x0,y0,x1,y1)
    for i,s in enumerate(stops): g.add_color_stop_rgba(i/(len(stops)-1),*hx(s))
    c.set_source(g)
def sky(c,w,h,st): grad(c,0,0,0,h,st); c.paint()
def disc(c,x,y,r,col,a=1): c.set_source_rgba(*hx(col,a)); c.arc(x,y,r,0,7); c.fill()
def ridge(c,w,h,y,amp,seed,col,peaks=5):
    r=random.Random(seed); c.set_source_rgba(*hx(col)); c.move_to(0,h); c.line_to(0,y+r.uniform(-amp,amp)/2)
    for i in range(peaks):
        x0=w*i/peaks; c.line_to(x0+w/peaks*r.uniform(.35,.6),y-amp*r.uniform(.5,1)); c.line_to(x0+w/peaks,y+amp*r.uniform(-.1,.5))
    c.line_to(w,h); c.fill()
def hill(c,w,h,y,amp,ph,col,n=1.3):
    c.set_source_rgba(*hx(col)); c.move_to(0,h)
    for i in range(61): x=w*i/60; c.line_to(x,y+amp*math.sin(ph+n*2*math.pi*i/60))
    c.line_to(w,h); c.fill()
def city(c,w,h,y,seed,col,lit=None,bw=.09):
    r=random.Random(seed); x=0
    while x<w:
        b=w*bw*r.uniform(.6,1.3); t=y-h*r.uniform(.04,.24); c.set_source_rgba(*hx(col)); c.rectangle(x,t,b*.94,h); c.fill()
        if lit:
            u=w*bw/6
            for yy in range(int(t+u),int(y),max(6,int(u*2))):
                for k in range(3):
                    if r.random()<.45: c.set_source_rgba(*hx(lit,.85)); c.rectangle(x+b*(.16+.26*k),yy,b*.14,u*.9); c.fill()
        x+=b
def waves(c,w,h,y,col):
    c.set_line_width(max(2,h/300)); 
    r=random.Random(4)
    for i in range(26):
        yy=y+(h-y)*(i/26)**1.3+4; x=r.uniform(0,w); l=w*r.uniform(.05,.2); c.set_source_rgba(*hx(col,.45)); c.move_to(x,yy); c.line_to(x+l,yy); c.stroke()
def boat(c,x,y,s,hull,sail):
    c.set_source_rgba(*hx(hull)); c.move_to(x-s,y); c.line_to(x+s,y); c.line_to(x+s*.7,y+s*.35); c.line_to(x-s*.7,y+s*.35); c.fill()
    c.set_source_rgba(*hx(sail)); c.move_to(x,y-s*.1); c.line_to(x,y-s*1.8); c.line_to(x+s*.9,y-s*.1); c.fill(); c.move_to(x-s*.1,y-s*.1); c.line_to(x-s*.1,y-s*1.4); c.line_to(x-s*.7,y-s*.1); c.fill()
def tree(c,x,y,s,col,trunk='#6b4a2e'):
    c.set_source_rgba(*hx(trunk)); c.rectangle(x-s*.06,y-s*.6,s*.12,s*.6); c.fill()
    for dx,dy,r in((0,-1,.42),(-.3,-.75,.32),(.3,-.75,.32)): disc(c,x+dx*s,y+dy*s,r*s,col)
def pine(c,x,y,s,col):
    c.set_source_rgba(*hx(col))
    for k in range(3): t=y-s*(.35+.45*k); b=s*(.42-.1*k); c.move_to(x-b,t+s*.35); c.line_to(x+b,t+s*.35); c.line_to(x,t-s*.35); c.fill()
def light(c,x,y,s):
    c.set_source_rgba(*hx('#ffffff')); c.move_to(x-s*.16,y); c.line_to(x-s*.1,y-s); c.line_to(x+s*.1,y-s); c.line_to(x+s*.16,y); c.fill()
    for k in(.2,.55): c.set_source_rgba(*hx('#d9482f')); c.rectangle(x-s*(.16-.06*k),y-s*(k+.17),s*(.32-.12*k),s*.17); c.fill()
    c.set_source_rgba(*hx('#3a3f4a')); c.rectangle(x-s*.12,y-s*1.05,s*.24,s*.05); c.fill(); c.set_source_rgba(*hx('#ffd76a')); c.rectangle(x-s*.07,y-s*1.2,s*.14,s*.15); c.fill()
    c.set_source_rgba(*hx('#d9482f')); c.move_to(x-s*.11,y-s*1.2); c.line_to(x+s*.11,y-s*1.2); c.line_to(x,y-s*1.34); c.fill()
def harbour(c,w,h): m=min(w,h); sky(c,w,h,['#7cc4ea','#cfe9f2','#ffe3b8']); disc(c,w*.7,h*.24,m*.1,'#fff3c4'); ridge(c,w,h,h*.52,h*.1,3,'#8fb3c9'); c.set_source_rgba(*hx('#3f8fb0'));c.rectangle(0,h*.55,w,h);c.fill(); waves(c,w,h,h*.55,'#d6f0f5'); c.set_source_rgba(*hx('#4d7a4f')); c.move_to(0,h*.585); c.curve_to(w*.2,h*.57,w*.38,h*.59,w*.46,h*.66); c.curve_to(w*.52,h*.74,w*.6,h*.86,w*.72,h); c.line_to(0,h); c.fill(); light(c,w*.25,h*.6,m*.36); boat(c,w*.68,h*.68,m*.1,'#8a3b2f','#fff8ea')
def aurora(c,w,h):
    m=min(w,h); sky(c,w,h,['#0f2350','#1f5a78','#6fd0b0','#d8f3d4'])
    for k,col in enumerate(('#7ff0c0','#a9f7d6','#8fd6ff')):
        c.set_source_rgba(*hx(col,.35)); c.move_to(0,h*(.2+.06*k))
        for i in range(41): c.line_to(w*i/40,h*(.2+.06*k+.05*math.sin(i/5+k)))
        for i in range(40,-1,-1): c.line_to(w*i/40,h*(.36+.06*k+.05*math.sin(i/5+k+.5)))
        c.fill()
    ridge(c,w,h,h*.6,h*.14,8,'#dcebf5'); ridge(c,w,h,h*.68,h*.1,2,'#a9c6da')
    for i in range(9): pine(c,w*(i+.5)/9,h*(.84+.04*(i%3)),m*.2,'#1f4a44')
    c.set_source_rgba(*hx('#eef6fa')); c.rectangle(0,h*.84,w,h); c.fill()
def kites(c,w,h):
    m=min(w,h); sky(c,w,h,['#59b8e8','#bfe6f5','#fff1cf']); 
    for x,y,r in((.2,.2,.07),(.28,.18,.09),(.37,.21,.06),(.75,.35,.06),(.82,.33,.08)): disc(c,w*x,h*y,m*r,'#ffffff',.9)
    for x,y,s,a,b in((.62,.2,.13,'#f0553a','#ffc247'),(.3,.38,.1,'#2f8f7a','#f7e3a1'),(.8,.48,.07,'#7a55c0','#ff9db0')):
        X,Y,s=w*x,h*y,m*s
        c.set_source_rgba(*hx(a)); c.move_to(X,Y-s); c.line_to(X+s*.7,Y); c.line_to(X,Y+s*1.2); c.line_to(X-s*.7,Y); c.fill()
        c.set_source_rgba(*hx(b)); c.move_to(X,Y-s); c.line_to(X+s*.7,Y); c.line_to(X,Y); c.fill(); c.move_to(X-s*.7,Y); c.line_to(X,Y); c.line_to(X,Y+s*1.2); c.fill()
        c.set_source_rgba(*hx('#ffffff',.8)); c.set_line_width(max(2,m/300)); c.move_to(X,Y+s*1.2); c.curve_to(X+s,Y+s*2,X-s,Y+s*3,w*.45,h*.8); c.stroke()
    hill(c,w,h,h*.72,h*.03,0,'#9ccf6b'); hill(c,w,h,h*.8,h*.03,2,'#6fb04f')
def orchard(c,w,h):
    m=min(w,h); sky(c,w,h,['#8fd0e6','#e4f3e4','#ffe9b0']); disc(c,w*.25,h*.22,m*.1,'#fff6cf'); hill(c,w,h,h*.55,h*.03,1,'#a8cf7a'); hill(c,w,h,h*.64,h*.02,3,'#83b85a')
    for i in range(5): tree(c,w*(.1+.2*i),h*.68,m*.2,('#4f9a4a','#6cb356')[i%2])
    hill(c,w,h,h*.76,h*.02,2,'#6aa548')
    for i in range(4): 
        x=w*(.14+.25*i); tree(c,x,h*.88,m*.32,'#3f8a43')
        for dx,dy in((-.25,-.8),(.1,-1.1),(.28,-.72),(0,-.85)): disc(c,x+dx*m*.32,h*.88+dy*m*.32,m*.018,'#e5482f')
def ferry(c,w,h):
    m=min(w,h); sky(c,w,h,['#27356b','#7a5aa0','#f29a7a','#ffd9a0']); disc(c,w*.55,h*.45,m*.12,'#ffe9b8'); city(c,w,h,h*.56,5,'#54467f','#ffe08a'); c.set_source_rgba(*hx('#3b4a80')); c.rectangle(0,h*.56,w,h); c.fill(); waves(c,w,h,h*.56,'#ffd9a0')
    X,Y,s=w*.5,h*.7,m*.3
    c.set_source_rgba(*hx('#ffffff')); c.rectangle(X-s*.6,Y-s*.4,s*1.1,s*.2); c.fill(); c.rectangle(X-s*.45,Y-s*.6,s*.8,s*.2); c.fill(); c.set_source_rgba(*hx('#d9482f')); c.rectangle(X-s*.1,Y-s*.9,s*.2,s*.3); c.fill()
    c.set_source_rgba(*hx('#22305c')); c.move_to(X-s,Y-s*.2); c.line_to(X+s,Y-s*.2); c.line_to(X+s*.8,Y+s*.12); c.line_to(X-s*.8,Y+s*.12); c.fill()
    for i in range(7): c.set_source_rgba(*hx('#ffcf6a')); c.rectangle(X-s*.52+i*s*.15,Y-s*.35,s*.08,s*.09); c.fill()
def valley(c,w,h):
    m=min(w,h); sky(c,w,h,['#6fc3e2','#ffe7bf']); disc(c,w*.75,h*.2,m*.09,'#fff4c8')
    for k,(y,col) in enumerate(((.42,'#e0a070'),(.52,'#c97a4a'),(.64,'#a8572f'),(.78,'#7f3d22'))):
        r=random.Random(k+2); c.set_source_rgba(*hx(col)); c.move_to(0,h); x=0; yy=h*y; c.line_to(0,yy)
        while x<w: b=w*r.uniform(.12,.28); t=h*(y+r.uniform(-.07,.05)); c.line_to(x+w*.02,t); c.line_to(x+b,t); x+=b+w*.02
        c.line_to(w,h); c.fill()
def road(c,w,h):
    m=min(w,h); sky(c,w,h,['#58b7e6','#d3eef6']); disc(c,w*.3,h*.2,m*.09,'#fff2b8'); ridge(c,w,h,h*.52,h*.1,11,'#9fb4cf',6); c.set_source_rgba(*hx('#f4ead2')); c.rectangle(0,h*.54,w,h); c.fill(); c.set_source_rgba(*hx('#5b5f6b')); c.move_to(w*.48,h*.54); c.line_to(w*.52,h*.54); c.line_to(w*.85,h); c.line_to(w*.15,h); c.fill()
    for i in range(6): t=(i/6)**1.7; u=((i+.5)/6)**1.7; c.set_source_rgba(*hx('#ffffff')); c.move_to(w*(.5-.012*t),h*(.54+.46*t)); c.line_to(w*(.5+.012*t),h*(.54+.46*t)); c.line_to(w*(.5+.012*u),h*(.54+.46*u)); c.line_to(w*(.5-.012*u),h*(.54+.46*u)); c.fill()
def quiet(c,w,h):
    m=min(w,h); sky(c,w,h,['#bfe0ee','#f7f2e6']); hill(c,w,h,h*.6,h*.03,1,'#cfe0c0'); hill(c,w,h,h*.7,h*.02,3,'#a9cc94'); X,Y,s=w*.62,h*.7,m*.24
    c.set_source_rgba(*hx('#fff9ee')); c.rectangle(X-s*.6,Y-s*.6,s*1.2,s*.65); c.fill(); c.set_source_rgba(*hx('#c2543a')); c.move_to(X-s*.75,Y-s*.58); c.line_to(X,Y-s*1.15); c.line_to(X+s*.75,Y-s*.58); c.fill(); c.set_source_rgba(*hx('#5f87a8')); c.rectangle(X-s*.42,Y-s*.4,s*.25,s*.25); c.fill(); c.set_source_rgba(*hx('#7d5638')); c.rectangle(X+s*.12,Y-s*.42,s*.25,s*.47); c.fill(); tree(c,w*.24,h*.76,m*.45,'#e59a3c'); hill(c,w,h,h*.84,h*.015,0,'#8dbb78')
def signal(c,w,h):
    m=min(w,h); sky(c,w,h,['#5aa9df','#d8edf2']); ridge(c,w,h,h*.62,h*.12,21,'#8bb08a'); ridge(c,w,h,h*.74,h*.08,9,'#5f9067'); X,Y,s=w*.5,h*.66,m*.6
    c.set_source_rgba(*hx('#d9482f')); c.set_line_width(m*.012)
    c.move_to(X-s*.16,Y); c.line_to(X,Y-s); c.line_to(X+s*.16,Y); c.stroke()
    for k in range(5): t=k/5; a=.16*(1-t); b=.16*(1-(k+1)/5); c.move_to(X-s*a,Y-s*t); c.line_to(X+s*b,Y-s*(k+1)/5); c.move_to(X+s*a,Y-s*t); c.line_to(X-s*b,Y-s*(k+1)/5); c.stroke()
    for r in(.12,.2,.28): c.set_source_rgba(*hx('#ffffff',.9)); c.arc(X,Y-s,s*r,-2.4,-.74); c.stroke()
def court(c,w,h):
    m=min(w,h); sky(c,w,h,['#a9cfe8','#eef4f8']); ridge(c,w,h,h*.6,h*.16,31,'#ffffff'); ridge(c,w,h,h*.66,h*.08,5,'#cfdde9'); X,Y,s=w*.5,h*.76,m*.34
    for x,hh in((-1,.9),(1,.9),(-.45,1.25),(.45,1.25)): c.set_source_rgba(*hx('#b8a78f')); c.rectangle(X+x*s-s*.16,Y-s*hh,s*.32,s*hh); c.fill(); c.set_source_rgba(*hx('#4c6b95')); c.move_to(X+x*s-s*.22,Y-s*hh); c.line_to(X+x*s+s*.22,Y-s*hh); c.line_to(X+x*s,Y-s*(hh+.42)); c.fill()
    c.set_source_rgba(*hx('#cbbba2')); c.rectangle(X-s,Y-s*.6,s*2,s*.6); c.fill(); c.set_source_rgba(*hx('#6b4a2e')); c.arc(X,Y-s*.18,s*.16,math.pi,0); c.line_to(X+s*.16,Y); c.line_to(X-s*.16,Y); c.fill(); c.set_source_rgba(*hx('#f7fbfe')); c.rectangle(0,Y,w,h); c.fill()
def pitch(c,w,h):
    sky(c,w,h,['#6fc0ea','#dff1f8']); c.set_source_rgba(*hx('#7d8aa0')); c.rectangle(0,h*.26,w,h*.24); c.fill()
    r=random.Random(1)
    for i in range(2600): disc(c,r.uniform(0,w),h*r.uniform(.28,.49),w*.0035,r.choice(('#f0553a','#ffffff','#ffc247','#3f7fc0','#e8e8e8')),.9)
    c.set_source_rgba(*hx('#26324a')); c.rectangle(0,h*.49,w,h*.05); c.fill()
    for i in range(10): 
        c.set_source_rgba(*hx(('#4faa4c','#5cb958')[i%2])); c.move_to(w*(-.5+.2*i),h); c.line_to(w*(-.3+.2*i),h); c.line_to(w*(.2+.075*(i-1)),h*.54) if 0 else c.line_to(w*(.1+.08*(i+1)),h*.54); c.line_to(w*(.1+.08*i),h*.54); c.fill()
    c.set_source_rgba(*hx('#4faa4c')); c.move_to(0,h*.54); c.line_to(w*.1,h*.54); c.line_to(-w*.5,h); c.fill(); c.move_to(w,h*.54); c.line_to(w*.9,h*.54); c.line_to(w*1.5,h); c.line_to(w,h); c.fill()
    c.set_source_rgba(*hx('#ffffff',.9)); c.set_line_width(w*.003); c.move_to(w*.5,h*.54); c.line_to(w*.5,h); c.stroke(); c.save(); c.translate(w*.5,h*.76); c.scale(1,.42); c.arc(0,0,w*.13,0,7); c.restore(); c.stroke()
    for x,y,s,col in((.3,.72,1.1,'#d9382f'),(.42,.64,.85,'#2f62c0'),(.6,.7,1.05,'#d9382f'),(.7,.62,.8,'#2f62c0'),(.52,.88,1.5,'#2f62c0'),(.18,.62,.8,'#2f62c0'),(.84,.8,1.3,'#d9382f')):
        X,Y,S=w*x,h*y,h*.09*s; c.set_source_rgba(0,.2,0,.25); c.save(); c.translate(X,Y+S*.02); c.scale(1,.25); c.arc(0,0,S*.4,0,7); c.restore(); c.fill()
        c.set_source_rgba(*hx('#f4d2b4')); c.set_line_width(S*.12); c.move_to(X-S*.1,Y-S*.5); c.line_to(X-S*.18,Y); c.move_to(X+S*.1,Y-S*.5); c.line_to(X+S*.22,Y-S*.05); c.stroke(); c.set_source_rgba(*hx('#ffffff')); c.rectangle(X-S*.18,Y-S*.6,S*.36,S*.22); c.fill(); c.set_source_rgba(*hx(col)); c.rectangle(X-S*.2,Y-S*1.05,S*.4,S*.5); c.fill(); disc(c,X,Y-S*1.2,S*.14,'#8a5a3a')
    disc(c,w*.57,h*.9,h*.014,'#ffffff')
def port(c,w,h):
    m=min(w,h); sky(c,w,h,['#68bce8','#cdeaf4','#fdebc8']); disc(c,w*.2,h*.18,m*.08,'#fff4c8'); r=random.Random(12); x=0; Y=h*.6
    cols=('#e8735a','#f2b84b','#6fae8f','#5f97c9','#f0e2c8','#c98ab0'); i=0
    while x<w:
        b=m*r.uniform(.13,.2); t=Y-m*r.uniform(.22,.42); c.set_source_rgba(*hx(cols[i%6])); c.rectangle(x,t,b*.97,Y-t); c.fill(); c.set_source_rgba(*hx('#8a4a38')); c.move_to(x-b*.04,t); c.line_to(x+b*1.01,t); c.line_to(x+b*.5,t-b*.4); c.fill()
        yy=t+b*.18
        while yy<Y-b*.3:
            for k in(.18,.58): c.set_source_rgba(*hx('#fff6d8')); c.rectangle(x+b*k,yy,b*.22,b*.24); c.fill()
            yy+=b*.42
        x+=b; i+=1
    c.set_source_rgba(*hx('#3f8fb0')); c.rectangle(0,Y,w,h); c.fill(); c.set_source_rgba(*hx('#cfc4b2')); c.rectangle(0,Y,w,h*.02); c.fill(); waves(c,w,h,h*.63,'#d6f0f5'); boat(c,w*.3,h*.7,m*.11,'#c2543a','#fff8ea'); boat(c,w*.74,h*.75,m*.14,'#2f5d8a','#ffe9b0')
FILMS=[('The Long Harbour',harbour),('Northern Lights',aurora),('Paper Kites',kites),('Glass Orchard',orchard),('Midnight Ferry',ferry),('Copper Valley',valley),('Salt Road',road),('The Quiet Year',quiet)]
SER=[('Harbour Lights',port),('The Orchard Years',orchard),('Signal Point',signal),('Winter Court',court)]
def draw(fn,w,h):
    s=C.ImageSurface(C.FORMAT_ARGB32,w,h); c=C.Context(s); fn(c,w,h); s.flush(); return Image.frombuffer('RGBA',(w,h),bytes(s.get_data()),'raw','BGRA',s.get_stride(),1).convert('RGB')
def poster(fn,title,out,w=600,h=900):
    im=draw(fn,w,h); ov=Image.new('L',(1,h),0)
    for y in range(h): ov.putpixel((0,y),int(max(0,(y/h-.62)/.38)*170))
    im.paste((14,18,34),(0,0),ov.resize((w,h))); d=ImageDraw.Draw(im); f=ImageFont.truetype(F+'lora_bold.ttf',int(w*.115)); 
    L=[];cur=''
    for q in title.split():
        t=(cur+' '+q).strip()
        if d.textlength(t,font=f)>w*.84: L.append(cur);cur=q
        else: cur=t
    L.append(cur); y=h*.94-len(L)*w*.13
    for l in L: d.text((w*.08,y),l,font=f,fill='white'); y+=w*.13
    im.save(out)
if __name__=='__main__':
    for i,(t,f) in enumerate(FILMS): poster(f,t,f'/tmp/art/poster-{i}.png')
    for i,(t,f) in enumerate(SER): poster(f,t,f'/tmp/art/series-{i}.png')
    for n,f in(('harbour',harbour),('pitch',pitch),('kites',kites),('valley',valley),('port',port),('ferry',ferry),('aurora',aurora),('signal',signal),('court',court),('orchard',orchard)): draw(f,1920,1080).save(f'/tmp/art/wide-{n}.png')
