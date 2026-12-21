// Browser smoke of a locally built PWA (no API calls to production). Run from repo root with Playwright, after build-play.py.
const {chromium}=require('playwright');
const http=require('http'),fs=require('fs'),path=require('path'),assert=require('assert/strict');
const root=path.resolve(process.env.DIVAN_TEST_PLAY_ROOT||'webapp/build/play');
const mime={'.html':'text/html','.js':'text/javascript','.css':'text/css','.json':'application/json','.woff2':'font/woff2','.webp':'image/webp','.png':'image/png','.mp3':'audio/mpeg','.webmanifest':'application/manifest+json'};
const server=http.createServer((req,res)=>{const u=decodeURIComponent(req.url.split('?')[0]);const f=path.resolve(root,'.'+(u==='/'?'/index.html':u));if(!f.startsWith(root+path.sep)||!fs.existsSync(f)||fs.statSync(f).isDirectory()){res.writeHead(404);return res.end()}res.setHeader('Content-Type',mime[path.extname(f)]||'application/octet-stream');fs.createReadStream(f).pipe(res)});
(async()=>{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));const base='http://127.0.0.1:'+server.address().port;
 const browser=await chromium.launch({headless:true,...(process.env.DIVAN_TEST_CHROMIUM?{executablePath:process.env.DIVAN_TEST_CHROMIUM}:{}),args:['--no-sandbox']});
 const context=await browser.newContext({viewport:{width:390,height:844},deviceScaleFactor:1});
 const page=await context.newPage();let errors=[];
 page.on('pageerror',e=>errors.push(String(e)));
 await page.route('**/*',r=>{const url=r.request().url();return url.startsWith(base+'/')?r.continue():r.abort()});
 await page.addInitScript(()=>{
   window.painted={};window.legalCorners={};
   const p=CanvasRenderingContext2D.prototype, fill=p.fillText, stroke=p.stroke;
   p.fillText=function(t,x,y,...a){if(this.canvas.id==='screen'){const q=new DOMPoint(x,y).matrixTransform(this.getTransform());if(q.x>=0&&q.x<innerWidth&&q.y>=0&&q.y<innerHeight){const name=String(t).trim();(window.painted[name] ||= {})[Math.round(q.x)+','+Math.round(q.y)]=[q.x,q.y]}}return fill.call(this,t,x,y,...a)};
   p.stroke=function(...a){if(this.canvas.id==='screen'&&String(this.strokeStyle).toLowerCase().includes('#19d9b5')){const q=new DOMPoint(18,30).matrixTransform(this.getTransform());if(q.x>=0&&q.x<innerWidth&&q.y>=0&&q.y<innerHeight)window.legalCorners[Math.round(q.x)+','+Math.round(q.y)]=[q.x,q.y]}return stroke.apply(this,a)};
 });
 const ready=async()=>{await page.waitForFunction(()=>window.DH&&DH.boot&&DH.boot.assets&&!document.querySelector('#loading')&&!document.querySelector('#crash.on'),{},{timeout:90000});assert.equal(await page.locator('#crash.on').count(),0)};
 const painted=()=>page.evaluate(()=>Object.keys(window.painted));
 const clear=()=>page.evaluate(()=>{window.painted={};window.legalCorners={}});
 async function find(label,timeout=5000){await page.waitForFunction(s=>Object.keys(window.painted).some(t=>t===s||t.includes(s)),label,{timeout});await page.waitForTimeout(300);return page.evaluate(s=>{const key=Object.keys(window.painted).find(t=>t===s)||Object.keys(window.painted).find(t=>t.includes(s));return Object.values(window.painted[key]).at(-1)},label)}
 async function tap(label){const p=await find(label);await clear();await page.mouse.click(p[0]+2,p[1]-3);await page.waitForTimeout(400)}
 async function scrollTap(label){for(let i=0;i<8;i++){if((await painted()).some(x=>x.includes(label))){await tap(label);return}await clear();await page.mouse.move(170,580);await page.mouse.wheel(0,460);await page.waitForTimeout(450)}throw Error('missing '+label+' '+(await painted()).join('|'))}
 try{
   await page.goto(base);await ready();await page.waitForFunction(()=>navigator.serviceWorker.controller!==null,{},{timeout:45000});
   await context.setOffline(true);await page.reload();await ready();assert.equal(await page.evaluate(()=>navigator.onLine),false);
   console.log('offline boot',await painted());
   await page.waitForTimeout(1700);if((await painted()).some(x=>x.includes('نه، ممنون'))){await tap('نه، ممنون');await page.waitForTimeout(700)}
   await tap('بازی‌ها');await scrollTap('شروع دو لو گشنیز');await find('تمرین با ربات');await tap('تمرین با ربات');
   await tap('شروع بازی');await find('نوبت:',15000);await page.screenshot({path:'dolo-web-table.png'});
   console.log('table labels',await painted());
   if((await painted()).some(x=>x.includes('دارندهٔ دو لو گشنیز'))){await tap('گشنیز')}
   await find('همان حداقل',30000);await tap('همان حداقل');
   const ownPlays=()=>page.evaluate(()=>new Promise(resolve=>{
     const q=indexedDB.open('divan-emtiaz',1);q.onsuccess=()=>{const db=q.result;const tx=db.transaction(['prefs']);const req=tx.objectStore('prefs').get('divan_emtiaz_v3');req.onsuccess=()=>{try{const p=JSON.parse(req.result);const id=JSON.parse(p.dolo_digital_ids[1])[0];const m=JSON.parse(p['dolo_digital_'+id][1]);resolve(m.journal.map(JSON.parse).filter(x=>x.kind==='play'&&x.seat===0).length)}catch(_){resolve(0)}};tx.oncomplete=()=>db.close()};q.onerror=()=>resolve(0)
   }));
   let clicks=0;
   for(let i=0;i<45&&clicks<3;i++){
     await page.waitForTimeout(1000);
     const state=await page.evaluate(()=>({labels:Object.keys(painted),corners:Object.values(legalCorners)}));
     if(state.corners.length){
       const corner=state.corners.at(-1);await clear();await page.mouse.click(corner[0],corner[1]);await page.waitForTimeout(700);clicks=await ownPlays();console.log('confirmed own legal moves',clicks,corner);
     }
   }
   assert.ok(clicks>0,'persisted actual legal play by human seat');
   await page.screenshot({path:'dolo-web-play.png'});
   console.log('remaining labels',await painted());
   const before=await ownPlays();await page.reload();await ready();
   assert.equal(await page.evaluate(()=>navigator.onLine),false);
   await page.waitForTimeout(600);await tap('بازی‌ها');await scrollTap('شروع دو لو گشنیز');
   await scrollTap('دو لو گشنیز • تمرین');await find('نوبت:',10000);
   assert.equal(await ownPlays(),before,'resumed same persisted human moves offline');
   await page.screenshot({path:'dolo-web-resume.png'});
   assert.equal(errors.length,0,errors.join('\n'));
   console.log('Dolo offline Web runtime PASS: start practice, bid, legal card interaction and reload/resume',clicks);
 }catch(e){await page.screenshot({path:'dolo-web-failure.png'}).catch(()=>{});console.error('failure labels',await painted().catch(()=>[]));throw e}
 finally{await browser.close();server.close()}
})().catch(e=>{console.error(e);server.close();process.exitCode=1});
