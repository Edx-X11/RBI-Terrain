import urllib.request as u, urllib.parse as q, re, struct, time
H={'User-Agent':'RBI-Terrain/dev (+https://github.com/Edx-X11/RBI-Terrain)'}
def get(url):
    time.sleep(2); t=time.time()
    try:
        with u.urlopen(u.Request(url,headers=H),timeout=120) as f: b=f.read(60000000); return f.status,b,f.headers.get('Content-Type'),time.time()-t
    except Exception as e: return getattr(e,'code',0),(e.read()[:900] if hasattr(e,'read') else str(e).encode()),'',time.time()-t
W='https://environment.data.gov.uk/spatialdata/lidar-composite-digital-terrain-model-dtm-1m/wcs?service=WCS&version=2.0.1&request=GetCoverage&format=image/tiff&coverageId=13787b9a-26a4-4775-8523-806d13af58fc__Lidar_Composite_Elevation_DTM_1m'
for name,x in (('1km','&subset=E(326000,327000)&subset=N(507000,508000)'),('scaled','&subset=E(326000,327000)&subset=N(507000,508000)&scaleFactor=0.25'),('Scotland','&subset=E(239000,240000)&subset=N(679000,680000)')):
    if True:
        if True:
            s,b,c,t=get(W+x); print('COV',name,s,len(b),c,'%.1fs'%t,b[:60] if b[:2] in (b'II',b'MM') else b[:700])
            if b[:2] in (b'II',b'MM'):
                e='<' if b[:2]==b'II' else '>'; magic=struct.unpack(e+'H',b[2:4])[0]; at=struct.unpack(e+'I',b[4:8])[0]
                while at and magic==42:
                    n=struct.unpack(e+'H',b[at:at+2])[0]; o={}
                    for k in range(n):
                        r=b[at+2+k*12:at+14+k*12]; g,ty,ct=struct.unpack(e+'HHI',r[:8]); z={1:1,2:1,3:2,4:4,11:4,12:8}.get(ty,1); v=r[8:] if z*ct<=4 else b[struct.unpack(e+'I',r[8:])[0]:][:z*min(ct,12)]
                        o[g]=(ct,v[:ct].decode('latin1') if ty==2 else struct.unpack(e+str(min(ct,12,len(v)//z))+{1:'B',3:'H',4:'I',11:'f',12:'d'}.get(ty,'B'),v[:z*min(ct,12,len(v)//z)])[:6])
                    print('   ',o); at=struct.unpack(e+'I',b[at+2+n*12:at+6+n*12])[0]
    time.sleep(150)
