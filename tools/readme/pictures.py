import os,sys
from PIL import Image,ImageDraw,ImageFont,ImageFilter
R='/home/claude/project/';OUT=sys.argv[1]+'/';F=R+'app/src/main/res/font/';SRC='/tmp/light3/'
BG=(244,239,230);INK=(34,30,26);SUB=(118,108,96)
os.makedirs(OUT,exist_ok=True)
font=lambda n,s:ImageFont.truetype(F+n,s)
def shot(n,w,crop=None):
    im=Image.open(SRC+n+'.png').convert('RGB')
    if crop: im=im.crop((0,0,im.width,crop))
    return im.resize((w,round(im.height*w/im.width)),Image.LANCZOS)
def framed(S,im,x,y,rad,bez):
    w,h=im.size;k=3
    sh=Image.new('L',S.size,0);ImageDraw.Draw(sh).rounded_rectangle((x-bez,y+4,x+w+bez,y+h+bez+12),rad+bez,fill=70)
    S.paste((90,72,50),(0,0),sh.filter(ImageFilter.GaussianBlur(16)))
    def m(w,h,r):
        a=Image.new('L',(w*k,h*k),0);ImageDraw.Draw(a).rounded_rectangle((0,0,w*k-1,h*k-1),r*k,fill=255);return a.resize((w,h),Image.LANCZOS)
    S.paste((38,35,32),(x-bez,y-bez),m(w+2*bez,h+2*bez,rad+bez)); S.paste(im,(x,y),m(w,h,rad))
def grid(name,items,cols,w,gap,rad,bez,fnt,centre=False,crop=None):
    ims=[(shot(n,w,crop),c) for n,c in items];h=ims[0][0].height;cap=int(fnt.size*2.5);M=48
    rows=(len(ims)+cols-1)//cols
    S=Image.new('RGB',(2*M+cols*w+(cols-1)*gap,M+rows*(h+cap)+(rows-1)*24+18),BG)
    for i,(im,c) in enumerate(ims):
        assert im.height==h,(name,c,im.size,h)
        x=M+(i%cols)*(w+gap);y=M+(i//cols)*(h+cap+24);framed(S,im,x,y,rad,bez)
        ImageDraw.Draw(S).text((x+w/2 if centre else x,y+h+int(fnt.size*.85)),c,font=fnt,fill=INK,anchor='ma' if centre else 'la')
    S.save(OUT+name,quality=88,optimize=True,progressive=True);print(name,S.size,os.path.getsize(OUT+name)//1024)
def hero():
    H=Image.new('RGB',(1600,820),BG);d=ImageDraw.Draw(H)
    ic=Image.open(R+'branding/play-icon-512.png').convert('RGB').resize((96,96),Image.LANCZOS);m=Image.new('L',(288,288),0);ImageDraw.Draw(m).rounded_rectangle((0,0,287,287),66,fill=255);H.paste(ic,(90,110),m.resize((96,96),Image.LANCZOS))
    li=font('lora_italic.ttf',72);lb=font('lora_bold.ttf',104)
    d.text((90,318),'The',font=li,fill=SUB,anchor='ls');x=90+d.textlength('The ',font=li);d.text((x,318),'Player',font=lb,fill=INK,anchor='ls');x+=d.textlength('Player',font=lb)
    d.ellipse((x+10,298,x+30,318),fill=(233,74,44));d.rectangle((92,372,172,377),fill=(233,74,44))
    f=font('inter_regular.otf',35);d.text((90,402),'Live TV, films and series\nfrom your own playlists.',font=f,fill=INK,spacing=14)
    f=font('inter_medium.otf',24);d.text((90,528),'Android TV  ·  phones  ·  tablets\nXtream, M3U and MAC portals\nFree, no ads, no account',font=f,fill=SUB,spacing=13)
    framed(H,shot(T['hero_tv'],860),648,158,4,7);framed(H,shot(T['hero_phone'],232),1308,250,26,7)
    H.save(OUT+'hero.jpg',quality=90,optimize=True,progressive=True)
T=dict(hero_tv='tv-cinema-2-film',hero_phone='bar-2-seven')
hero()
cf=font('inter_medium.otf',28);pf=font('inter_medium.otf',26)
tv=lambda n,i:grid(n,i,2,880,44,6,7,cf)
ph=lambda n,i:grid(n,i,5,304,54,26,7,pf,True,2673)
grid('looks.jpg',[('tv-cinema-2-film','Cinema'),('tv-classic-2-live','Classic'),('tv-grid-1-live','Grid')],3,620,36,5,6,font('lora_semibold.ttf',36))
tv('live.jpg',[('tv-live-1b-list-peek','Look at a channel before you switch'),('tv-04-guide','TV guide'),('tv-hold-up-channel-list','The channel list while you watch'),('tv-35b-four-screens','Up to four channels at once')])
tv('player.jpg',[('tv-pl-5-live-controls','Every button on one line'),('tv-pl-3-subtitles','Lists open at the side'),('tv-23-up-next','The next episode'),('tv-player-skip-credits','Skip the intro and the credits'),('tv-pl-6-live-paused','Pause live TV'),('tv-46-auto-captions','Automatic captions')])
tv('films.jpg',[('tv-03-films','Films, with a Top 10 of what is new'),('tv-title-2-series','A series and its episodes'),('tv-person-2-page','An actor, and what your playlist has'),('tv-29-search-home','Search everything')])
tv('record.jpg',[('tv-62-recordings','Recordings'),('tv-41-start-over','Joined late? Watch from the start')])
tv('playlists.jpg',[('tv-pl-5-manage','All your playlists'),('tv-pl-2-switcher','Switch playlist from any page'),('tv-live-3-finder','Find a group'),('tv-59-arrange-channels','Your own order')])
tv('family.jpg',[('tv-24-profiles-more','A profile for everyone'),('tv-14-kids-groups','Choose what the kids see')])
tv('settings.jpg',[('ten5-1-tiles','Settings on one page'),('tv-look-2-setting','Theme, colour and look'),('tv-look-5-arrange','Arrange the menu'),('t7-tv-1-buttons','Choose the player\'s buttons')])
tv('addons.jpg',[('tv-91-addons','Add-ons have pages of their own'),('tv-92-addon-film','Sources and subtitles together')])
ph('phone.jpg',[('bar-1-five','Home'),('phone-live-2-group','Live TV'),('phone-title-2-series','A series'),('phone-classic-4-home','Classic look'),('phone-08-guide-light','TV guide')])
ph('phone-more.jpg',[('phone-48-downloads','Downloads'),('phone-64-recordings','Recordings'),('phone-28-mini-player','Mini player'),('phone-second-screen','Remote for the TV'),('phone-98e-live-films','Sports and films on now')])
ph('phone-tools.jpg',[('t7-set-1-hub','Settings'),('phone-accent-3-colour','Another colour'),('phone-35-settings-kids-time','Time limits for kids'),('phone-21-prayer-times','Prayer times'),('phone-18-devices-linked','Linked devices')])
grid('phone-side.jpg',[('phone-42-home-landscape','On its side'),('phone-player-controls','The player')],2,880,44,24,7,cf)
