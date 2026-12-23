import subprocess,math,os,sys,random
import cairocffi as C
from PIL import Image,ImageDraw,ImageFont,ImageFilter,ImageEnhance
O=sys.argv[1]+'/';E='/tmp/wp/elementary/backgrounds/';P='/tmp/wp/pop-os/original/'
os.makedirs(O,exist_ok=True)
def fp(n): return subprocess.check_output(['fc-match','-f','%{file}',n],text=True)
_f={}
def ft(n,s):
    if n not in _f:_f[n]=fp(n)
    return ImageFont.truetype(_f[n],int(s))
AN,AB,BLK,SB,MD,FB='Anton','Archivo Black','Inter:style=Black','Inter:style=SemiBold','Inter:style=Medium','Fira Sans:style=Black'
Z=1024
def tile(bg,bg2=None,r=170):
    a=Image.new('RGB',(Z,Z),bg)
    if bg2:
        t=Image.new('RGB',(1,Z));c1,c2=[tuple(int(x[i:i+2],16) for i in(1,3,5)) for x in(bg,bg2)]
        for y in range(Z): t.putpixel((0,y),tuple(int(p+(q-p)*y/Z) for p,q in zip(c1,c2)))
        a=t.resize((Z,Z))
    m=Image.new('L',(Z,Z),0);ImageDraw.Draw(m).rounded_rectangle((0,0,Z-1,Z-1),r,fill=255)
    a=a.convert('RGBA');a.putalpha(m);return a,ImageDraw.Draw(a),m
def tx(d,x,y,t,f,s,c,an='mm',w=None):
    F=ft(f,s)
    while w and d.textlength(t,font=F)>w: s-=4;F=ft(f,s)
    d.text((x,y),t,font=F,fill=c,anchor=an)
def slug(s):
    import re;return re.sub('[^a-z0-9]+','.',s.lower()).strip('.')
def sk(im,k=-.18):  # lean
    return im.transform(im.size,Image.AFFINE,(1,-k,k*Z/2,0,1,0),Image.BICUBIC)
def words(t,f,s,c,w=None,lean=0):
    l=Image.new('RGBA',(Z,Z),(0,0,0,0));tx(ImageDraw.Draw(l),Z/2,Z/2,t,f,s,c,w=w);return sk(l) if lean else l
def put(a,l,dy=0,m=None): 
    b=Image.new('RGBA',a.size,(0,0,0,0));b.paste(l,(0,int(dy)));a.alpha_composite(b)
L={}
def done(n,a,m): a.putalpha(m) if 0 else None; L[n]=a
a,d,m=tile('#0b3a75','#06254f');d.ellipse((212,120,812,720),outline='white',width=26);d.ellipse((392,120,632,720),outline='white',width=20);d.line((212,420,812,420),fill='white',width=20);d.arc((150,-170,874,330),40,140,fill='white',width=18);d.arc((150,510,874,1010),220,320,fill='white',width=18);d.rectangle((0,770,Z,Z),fill='#d3222a');tx(d,512,890,'ATLAS',BLK,190,'white',w=820);L['Atlas News HD']=a
a,d,m=tile('#c81e2b','#9c121d');tx(d,512,430,'24',AN,620,'white');d.rectangle((0,770,Z,Z),fill='#15171c');tx(d,512,892,'MERIDIAN',BLK,150,'white',w=840);L['Meridian 24']=a
a,d,m=tile('#ffffff');d.rectangle((0,0,Z,640),fill='#0f6e84');tx(d,512,330,'harbor','Lora:style=Bold' if 0 else 'Gelasio:style=Bold',310,'white',w=880);tx(d,512,830,'NEWS',BLK,290,'#0f6e84',w=860);L['Harbor News HD']=a
a,d,m=tile('#1c2030');tx(d,512,370,'WR',AB,520,'#f3b229',w=860);d.rectangle((90,660,934,684),fill='#f3b229');tx(d,512,822,'WORLD REPORT',SB,120,'white',w=844);L['World Report HD']=a
a,d,m=tile('#0c5b46','#07382b')
for i,h in enumerate((190,300,250,420)): d.rounded_rectangle((210+i*160,620-h,320+i*160,620),16,fill=('#7fd1b0','#a9e3cb','#7fd1b0','#ffffff')[i])
tx(d,512,810,'BUSINESS',BLK,150,'white',w=820);tx(d,512,925,'ONE',MD,96,'#a9e3cb');L['Business One']=a
for k,(c1,c2) in {1:('#e2521c','#b93208'),2:('#1b4fd1','#0d2f8f')}.items():
    a,d,m=tile(c1,c2);l=Image.new('RGBA',(Z,Z),(0,0,0,0));q=ImageDraw.Draw(l);tx(q,512,300,'PULSE',BLK,240,'white',w=800);tx(q,430,560,'SPORTS',MD,130,'white');l=sk(l);a.alpha_composite(l);d.ellipse((600,590,930,920),fill='white');tx(d,765,752,str(k),AN,250,c2);d.line((90,755,240,755,300,640,370,860,430,755,560,755),fill='white',width=28,joint='curve');L[f'Pulse Sports {k} HD']=a
a,d,m=tile('#10131a');l=Image.new('RGBA',(Z,Z),(0,0,0,0));q=ImageDraw.Draw(l);tx(q,512,400,'ARENA',AN,420,'white',w=850);q.rectangle((60,650,964,850),fill='#c6f135');tx(q,512,748,'LIVE',BLK,170,'#10131a');a.alpha_composite(sk(l,-.14));a.putalpha(m);L['Arena Live 4K']=a
a,d,m=tile('#f5f2e8');d.ellipse((-200,640,1224,1500),fill='#2f8f4e');d.line((400,200,400,760),fill='#2b2b2b',width=22);d.polygon([(411,205),(411,430),(690,318)],fill='#d3222a');d.ellipse((560,690,650,780),fill='white');tx(d,512,905,'GOLF PLUS',BLK,130,'white',w=700);a.putalpha(m);L['Golf Plus']=a
a,d,m=tile('#111111')
for y in range(3):
    for x in range(8):
        if (x+y)%2==0: d.rectangle((x*128,y*100,x*128+127,y*100+99),fill='white')
a.putalpha(m);l=words('MOTOR',AN,360,'#ffffff',820,1);put(a,l,20);l=words('RACING',BLK,170,'#ff3b30',800,1);put(a,l,270);L['Motor Racing HD']=a
a,d,m=tile('#ffd23f','#ffb21c')
for t,x,y,c,ang in(('K',200,340,'#e5352b',-8),('I',385,320,'#1f7fd6',6),('D',560,345,'#23a455',-5),('S',790,325,'#8a3fd1',9)):
    l=Image.new('RGBA',(Z,Z),(0,0,0,0));tx(ImageDraw.Draw(l),x,y,t,AB,430,c);a.alpha_composite(l.rotate(ang,Image.BICUBIC,center=(x,y)))
d.rounded_rectangle((150,640,874,860),110,fill='#1f7fd6');tx(d,512,748,'CLUB',AB,170,'white');L['Kids Club']=a
a,d,m=tile('#18b5c9','#0c8fb0');d.ellipse((182,110,842,770),fill='white');tx(d,512,430,'jr',AB,440,'#0c8fb0');tx(d,512,890,'JUNIOR TV',BLK,130,'white',w=800);L['Junior TV']=a
a,d,m=tile('#7a35c9','#5a1fa3');d.rounded_rectangle((110,150,914,680),90,fill='#ffd23f');d.polygon([(420,250),(420,580),(700,415)],fill='#5a1fa3');tx(d,512,845,'TOON TIME',AB,140,'white',w=820);L['Toon Time']=a
a,d,m=tile('#123f2a','#0a2618');d.pieslice((230,90,1030,890),180,270,fill='#7bc67a');d.pieslice((-10,-150,790,650),0,90,fill='#4da35d') if 0 else None;d.line((300,640,560,330),fill='#123f2a',width=20);tx(d,512,790,'WILD',AB,250,'white',w=800);tx(d,512,935,'EARTH',MD,100,'#a9dfa8');L['Wild Earth HD']=a
a,d,m=tile('#0a2a63','#041536')
for i,c in enumerate(('#2f7fe0','#56a8f5','#a8dcff')):
    pts=[(x,250+i*130+48*math.sin(x/Z*2*math.pi*1.5+i*.9)) for x in range(0,Z+1,8)];d.line(pts,fill=c,width=46,joint='curve')
a.putalpha(m);tx(d,512,790,'DEEP BLUE',BLK,160,'white',w=840);L['Deep Blue 4K']=a
a,d,m=tile('#6b4a2b','#452d18');tx(d,512,420,'H',"Gelasio:style=Bold",620,'#f0dcb4');d.rectangle((120,730,904,744),fill='#f0dcb4');tx(d,512,850,'HISTORY NOW',SB,120,'#f0dcb4',w=784);L['History Now']=a
a,d,m=tile('#2a1650','#140a2c')
for ang in(0,60,120):
    l=Image.new('RGBA',(Z,Z),(0,0,0,0));ImageDraw.Draw(l).ellipse((182,280,842,520),outline='#b79bff',width=24);a.alpha_composite(l.rotate(ang,Image.BICUBIC,center=(512,400)))
d.ellipse((447,335,577,465),fill='white');tx(d,512,880,'SCIENCE',BLK,150,'white',w=800);L['Science World']=a
a,d,m=tile('#f0318a','#b3126a');d.ellipse((250,480,470,660),fill='white');d.ellipse((580,420,800,600),fill='white');d.rectangle((430,170,470,570),fill='white');d.rectangle((760,110,800,510),fill='white');d.polygon([(430,170),(800,110),(800,220),(430,280)],fill='white');tx(d,512,840,'HITS TV',AB,190,'white',w=820);L['Music Hits']=a
a,d,m=tile('#15121a');tx(d,512,400,'jazz',"Gelasio:style=Bold Italic",430,'#e8b65a',w=860);tx(d,512,740,'L O U N G E',MD,120,'white',w=800);d.rectangle((362,850,662,862),fill='#e8b65a');L['Jazz Lounge']=a
a,d,m=tile('#f7f3ea');tx(d,512,390,'C',"Cardo:style=Bold",640,'#8c1d2f');tx(d,512,820,'CLASSICA',"Cardo",190,'#8c1d2f',w=860);L['Classica']=a
_m=Image.new('L',(Z,Z),0);ImageDraw.Draw(_m).rounded_rectangle((0,0,Z-1,Z-1),170,fill=255)
for n,i in L.items(): i.putalpha(_m)
for n,i in L.items(): i.resize((360,360),Image.LANCZOS).save(O+f'logo-{slug(n)}.png')
# ---- pictures
def cover(f,w,h,cx=.5,cy=.5,dark=False):
    i=Image.open(f);i.draft('RGB',(w*2,h*2));i=i.convert('RGB');s=max(w/i.width,h/i.height);i=i.resize((round(i.width*s+.5),round(i.height*s+.5)),Image.LANCZOS)
    x=int((i.width-w)*cx);y=int((i.height-h)*cy);return i.crop((x,y,x+w,y+h))
W,H=1920,1080
wide=dict(space=(E+'Photo by SpaceX.jpg',.6,.5),night=(P+'nasa-53884.jpg',.5,.6),pier=(E+'Sunset by the Pier.jpg',.5,.6),city=(E+'Viktor Forgacs.jpg',.5,1),glass=(P+'ferdinand-stohr-149422.jpg',.5,.5),
 alps=(P+'benjamin-voros-250200.jpg',.5,.6),lake=(P+'sean-afnan-244576.jpg',.5,.6),desert=(P+'jared-evans-119758.jpg',.5,1),green=(E+'A Large Body of Water Surrounded By Mountains.jpg',.5,.6),valley=(E+'Photo of Valley.jpg',.5,.6),
 jelly=(P+'ng-32703.jpg',.5,.7),canyon=(P+'jad-limcaco-183877.jpg',.5,.6),nebula=(P+'nasa-89127.jpg',.5,.5),neon=(P+'tony-webster-97532.jpg',.5,1),beach=(E+'Nattu Adnan.jpg',.5,.5),flower=(E+'Tj Holowaychuk.jpg',.5,.5),buttes=(P+'jasper-van-der-meij-97274-edit.jpg',.5,.4))
def save(i,n): i.save(O+n+'.jpg',quality=88)
for n,(f,x,y) in wide.items(): save(cover(f,W,H,x,y),'wide-'+n)
def bug(i,name):
    l=L[name].resize((130,130),Image.LANCZOS);i=i.convert('RGBA');i.alpha_composite(l,(W-190,60));return i.convert('RGB')
def news(pic,name,tag,head,sub,col):
    i=bug(cover(*wide[pic][:1],W,H,*wide[pic][1:]),name).convert('RGBA');o=Image.new('RGBA',i.size,(0,0,0,0));d=ImageDraw.Draw(o)
    d.rectangle((90,770,90+ft(BLK,46).getlength(tag)+60,840),fill=col);d.text((120,805),tag,font=ft(BLK,46),fill='white',anchor='lm')
    d.rectangle((90,840,1830,950),fill=(255,255,255,240));d.text((120,896),head,font=ft('Inter:style=Bold',66),fill='#14161b',anchor='lm')
    d.rectangle((90,950,1830,1010),fill=(18,20,26,235));d.text((120,981),sub,font=ft(MD,38),fill='white',anchor='lm')
    i.alpha_composite(o);return i.convert('RGB')
def sport(pic,name,a,b):
    i=bug(cover(*wide[pic][:1],W,H,*wide[pic][1:]),name).convert('RGBA');o=Image.new('RGBA',i.size,(0,0,0,0));d=ImageDraw.Draw(o);w1=ft(BLK,48).getlength(a)+70;w2=ft(SB,48).getlength(b)+70
    d.rectangle((90,70,90+w1,160),fill=(16,19,26,240));d.text((125,115),a,font=ft(BLK,48),fill='white',anchor='lm');d.rectangle((90+w1,70,90+w1+w2,160),fill=(255,255,255,240));d.text((125+w1,115),b,font=ft(SB,48),fill='#14161b',anchor='lm')
    i.alpha_composite(o);return i.convert('RGB')
live={'Atlas News HD':news('space','Atlas News HD','LIVE','Cargo craft reaches the space station','Supplies and new experiments for the crew on board','#d3222a'),
'Meridian 24':news('night','Meridian 24','NOW','Cities agree on darker night skies','Street lights to be dimmed after midnight from next year','#c81e2b'),
'Harbor News HD':news('pier','Harbor News HD','WEATHER','Calm evening along the coast','Light wind tomorrow, 21 degrees by the afternoon','#0f6e84'),
'World Report HD':news('canyon','World Report HD','REPORT','A river that is running dry','Farmers and towns look for a way to share the water','#1c2030'),
'Business One':news('city','Business One','MARKETS','Office rents fall for a third month','Owners turn empty floors into homes','#0c5b46'),
'Pulse Sports 1 HD':sport('alps','Pulse Sports 1 HD','ALPINE TOUR','Run 2   1:42.36'),'Pulse Sports 2 HD':sport('lake','Pulse Sports 2 HD','TRAIL RUN','Km 18   1:26:05'),
'Arena Live 4K':sport('beach','Arena Live 4K','SURF OPEN','Heat 3   07:40'),'Golf Plus':sport('green','Golf Plus','LAKES OPEN','Hole 14   Par 4'),'Motor Racing HD':sport('desert','Motor Racing HD','DESERT RALLY','Stage 5   212 km')}
for n,p in {'Kids Club':'flower','Junior TV':'beach','Toon Time':'jelly','Wild Earth HD':'valley','Deep Blue 4K':'jelly','History Now':'buttes','Science World':'nebula','Music Hits':'neon','Jazz Lounge':'glass','Classica':'lake'}.items(): live[n]=bug(cover(wide[p][0],W,H,*wide[p][1:]),n)
for n,i in live.items(): save(i.resize((1280,720),Image.LANCZOS),'live-'+slug(n))
# ---- posters
def poster(f,cx,cy,title,sub,font,col,out,up=False,w=600,h=900,size=.135,z=1):
    i=cover(f,int(w*z),int(h*z),cx,cy);i=i.crop((int((i.width-w)*cx),int((i.height-h)*cy),int((i.width-w)*cx)+w,int((i.height-h)*cy)+h));g=Image.new('L',(1,h))
    for y in range(h): g.putpixel((0,y),int(max(0,(y/h-.5)/.5)**1.3*215))
    i.paste((6,8,14),(0,0),g.resize((w,h)));d=ImageDraw.Draw(i);t=title.upper() if up else title;s=int(w*size);F=ft(font,s);ls=[];c=''
    for q in t.split():
        n=(c+' '+q).strip()
        if d.textlength(n,font=F)>w*.86 and c: ls.append(c);c=q
        else: c=n
    ls.append(c)
    while max(d.textlength(l,font=F) for l in ls)>w*.86: s-=2;F=ft(font,s)
    y=h*.915-len(ls)*s*1.08
    for l in ls: d.text((w/2,y),l,font=F,fill=col,anchor='mt');y+=s*1.08
    d.text((w/2,h*.945),sub,font=ft(MD,22),fill=(255,255,255),anchor='mm');i.save(O+out+'.jpg',quality=90)
G='Gelasio:style=Bold'
for k,a in enumerate([(E+'Sunset by the Pier.jpg',.5,.6,'The Long Harbour','A FILM BY E. MARLOWE',G,'#ffe3cf'),(P+'ahmadreza-sajadi-10140-edit.jpg',.5,.8,'Northern Lights','FROM THE MAKERS OF SALT ROAD',AN,'white'),(E+'Martin Adams.jpg',.1,.5,'Paper Kites','A COMEDY FOR LATE SUMMER','Cardo:style=Bold','white'),(P+'ricardo-gomez-angel-180819-blue.jpg',.5,.5,'Glass Orchard','NOTHING GROWS IN SECRET','Inter Display:style=Light','white'),
 (P+'tony-webster-97532.jpg',.5,.9,'Midnight Ferry','THE LAST CROSSING',AN,'#9ff3ff'),(E+'Ashim DSilva.jpg',.6,.5,'Copper Valley','A WESTERN',G,'#ffd9a8'),(E+'A Trail of Footprints In The Sand.jpg',.5,.9,'Salt Road','WALK UNTIL MORNING',AN,'white'),(P+'sean-afnan-244576.jpg',.35,.5,'The Quiet Year','BASED ON THE NOVEL','Cardo:style=Bold','white')]): poster(*a,f'poster-{k}',up=a[5]==AN)
for k,a in enumerate([(E+'Nattu Adnan.jpg',.7,.4,'Harbour Lights','THE COMPLETE SERIES',G,'white'),(E+'Morskie Oko.jpg',.65,.5,'The Orchard Years','SEASON TWO','Cardo:style=Bold','#e4f3da'),(P+'galen-crout-175291.jpg',.5,.5,'Signal Point','SOMEONE IS ANSWERING',AN,'white'),(E+'Snow-Capped Mountain.jpg',.5,.5,'Winter Court','A HISTORICAL DRAMA',G,'white')]): poster(*a,f'series-{k}',up=a[5]==AN)
if len(sys.argv)>2:
    def sheet(fs,c,w,h,out):
        S=Image.new('RGB',(c*(w+6),((len(fs)+c-1)//c)*(h+6)),'#ddd')
        for k,f in enumerate(fs):
            i=Image.open(O+f).convert('RGBA').resize((w,h),Image.LANCZOS);S.paste(i,((k%c)*(w+6),(k//c)*(h+6)),i)
        S.save(out)
    f=sorted(os.listdir(O));sheet([x for x in f if x.startswith('logo')],10,170,170,'/tmp/s1.png');sheet([x for x in f if x.startswith('live')],5,380,214,'/tmp/s2.png');sheet([x for x in f if x.startswith(('poster','series'))],6,300,450,'/tmp/s3.png')
