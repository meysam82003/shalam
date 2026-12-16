from playwright.sync_api import sync_playwright
import os,json,time
with sync_playwright() as pw:
 b=pw.chromium.launch(executable_path=os.environ.get('CH'),args=['--no-sandbox','--enable-precise-memory-info'])
 p=b.new_page()
 p.on('console',lambda m:print(m.text[:300],flush=True) if m.type!='warning' else None)
 p.goto('http://127.0.0.1:8411/core.html')
 p.evaluate("""async()=>{await Promise.all([document.fonts.load('900 40px Vazir'),document.fonts.load('600 40px Noto'),E.boot()]);await navigator.serviceWorker.register('./sw.js');await navigator.serviceWorker.ready;while(!navigator.serviceWorker.controller)await E.tick(20)}""")
 p.context.set_offline(True)
 p.evaluate("""async()=>{
 let list=[],history=[],seed=33757
 for(let i=0;i<100;i++){
 let {p,out,sig}=await E.batchItem({...E.defaults},i,seed,history);history.push(sig);list.push(await E.record(p,out,'png',sig))
 if(i%10===9)console.log('completed',i+1,Math.round(performance.memory.usedJSHeapSize/1048576),'MiB JS heap')
 }
 let zip=await E.bundle(list)
 console.log('zip',zip.size)
 let unique=new Set(Object.values(E.bank).flat().map(x=>x.title+' '+x.sub))
 console.log('copy combinations',unique.size)
 for(let size of Object.keys(E.sizes).slice(1,-1)){
 let p=E.generate({size},1,1842),{canvas:c,issues}=await E.render(p);console.log(size,p.w,p.h,E.qrOK(p,c),issues.length)
 }
 }""")
