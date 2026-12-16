import os,base64,sys,time,json
from pathlib import Path
from playwright.sync_api import sync_playwright
out=Path(os.environ.get("SAMPLES","../samples"));out.mkdir(exist_ok=True)
with sync_playwright() as pw:
 b=pw.chromium.launch(executable_path=os.environ.get('CH'),args=['--no-sandbox','--disable-dev-shm-usage'])
 p=b.new_page();p.on('pageerror',lambda e: print('ERROR',e,flush=True));p.on('console',lambda m:print(m.text[:210],flush=True) if m.type!='warning' else None)
 p.goto('http://127.0.0.1:8411/core.html')
 p.evaluate("""async()=>{await Promise.all([document.fonts.load('900 40px Vazir'),document.fonts.load('600 40px Noto'),E.boot()]); window.saveItem=async(b,n)=>{let r=await E.readData(b);await dump([n,r.split(',')[1]])}}""")
 p.evaluate("""async()=>{await navigator.serviceWorker.register('./sw.js');await navigator.serviceWorker.ready;while(!navigator.serviceWorker.controller)await E.tick(20)}""")
 p.context.set_offline(True)
 p.expose_function('dump',lambda msg:(out/msg[0]).write_bytes(base64.b64decode(msg[1])))
 for kind in sys.argv[1:]:
  print(kind,time.time(),flush=True)
  if kind=='posters':
   p.evaluate("""async()=>{let prev=[]
    for(let kind of ['پوستر','بنر']){
    let items=[]
    for(let i=0;i<20;i++){let {p,out,sig}=await E.batchItem({...E.defaults,kind},i,kind==='پوستر'?12168:25261,prev);prev.push(sig)
    items.push(await E.record(p,out,'png',sig));console.log(i,p.w,p.h,p.game,out.size,performance.memory.usedJSHeapSize)
    if(i===0)await saveItem(await E.pack(p),kind==='پوستر'?'poster.divan':'banner.divan')
    }
    await saveItem(await E.bundle(items),kind==='پوستر'?'Divan-20-Posters.zip':'Divan-20-Banners.zip')
    }
    let p=E.generate({size:'A4',game:'shalam',layout:4,pal:0,style:0},0,84971)
    await saveItem(await E.exportFile(p,'pdf'),'Divan-A4.pdf')
    }""")
  else:
   p.evaluate("""async kind=>{
   let gif=kind==='gif',sec=gif?4:+kind,fmt=gif?'gif':'mp4'
   let m=E.movie({kind:gif?'لوگوی متحرک':'ویدیو',size:'سفارشی',width:gif?480:1280,height:gif?480:720,game:gif?'home':''},sec,sec===30?3:0,4521)
   m.fps=gif?12:24
   let f=await E.encode(m,fmt,async v=>{if(Math.floor(v*1000)%100<3)console.log('progress',v)})
   await saveItem(f,'Divan-'+sec+'s.'+fmt);await saveItem(await E.pack(m),'film-'+sec+'.divan')
   }""",kind)
  print('done',time.time(),flush=True)

