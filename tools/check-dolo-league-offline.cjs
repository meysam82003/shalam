// Browser smoke of a locally built PWA (no API calls to production). Run from repo root with Playwright, after build-play.py.
const {chromium}=require('playwright');
const http=require('http'),fs=require('fs'),path=require('path'),assert=require('assert/strict');
const cup=process.env.DIVAN_TEST_FORMAT==='CUP';
const tableTitle=cup?'جدول نتایج جام':'جدول لیگ';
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

 const rawPrefs=()=>page.evaluate(()=>new Promise((resolve,reject)=>{
    const q=indexedDB.open('divan-emtiaz',1);q.onsuccess=()=>{const db=q.result;const tx=db.transaction(['prefs']);const req=tx.objectStore('prefs').get('divan_emtiaz_v3');req.onsuccess=()=>resolve(JSON.parse(req.result||'{}'));tx.oncomplete=()=>db.close()};q.onerror=reject
 }));
 const saved=async()=>{const p=await rawPrefs();const ids=JSON.parse(p.dolo_digital_ids?.[1]||'[]');const leagues=JSON.parse(p.dolo_league_ids?.[1]||'[]');return {ids,leagues,competition:leagues.length?JSON.parse(p['dolo_league_'+leagues[0]][1]):null,
   checkpoint:ids.length&&p['dolo_digital_'+ids[0]]?JSON.parse(p['dolo_digital_'+ids[0]][1]):null,
   result:ids.length&&p['dolo_result_'+ids[0]]?JSON.parse(p['dolo_result_'+ids[0]][1]):null}};
 const scroll=async(delta)=>{await clear();await page.mouse.move(170,580);await page.mouse.wheel(0,delta);await page.waitForTimeout(380)};
 async function locate(label){for(let i=0;i<12;i++){if((await painted()).some(x=>x.includes(label)))return find(label);await scroll(300)}throw Error("missing "+label+" "+(await painted()).join("|"))}
 async function numeric(label,value){
   const labelPoint=await locate(label);
   const nums=await page.evaluate(y=>Object.entries(window.painted).filter(([t])=>/^[۰-۹0-9]+$/.test(t)).flatMap(([t,v])=>Object.values(v).map(p=>({t,p}))).filter(o=>Math.abs(o.p[1]-y)<28),labelPoint[1]);
   assert.ok(nums.length,label+" value not painted");
   nums.sort((a,b)=>Math.abs(a.p[1]-labelPoint[1])-Math.abs(b.p[1]-labelPoint[1]));
   const p=nums[0].p;await clear();await page.mouse.click(p[0],p[1]-5);await find("ثبت");
   await page.locator('input:visible').last().fill(String(value));await tap("ثبت");
 }
 async function enterLeague(){await tap('بازی‌ها');await scrollTap('شروع دو لو گشنیز');await scrollTap('لیگ و جام دولو')}
 const journalLength=s=>s.checkpoint?.journal.length||0;
 try{
   await page.goto(base);await ready();await page.waitForFunction(()=>navigator.serviceWorker.controller!==null,{},{timeout:45000});
   await context.setOffline(true);await page.reload();await ready();assert.equal(await page.evaluate(()=>navigator.onLine),false);
   await page.waitForTimeout(1700);if((await painted()).some(x=>x.includes('نه، ممنون'))){await tap('نه، ممنون');await page.waitForTimeout(700)}
   await enterLeague();await find('مسابقه تازه');await tap('مسابقه تازه');
   if(cup)await tap('جام حذفی');
   await tap('ربات در صندلی‌های دیگر');
   await numeric('دست ثابت هر دور',1);
   await numeric('تعداد حذف',2);
   await tap('ساخت مسابقه');
   await find(tableTitle);await tap('شروع مسابقه');
   await find('نوبت:',15000);
   let state=await saved();assert.equal(state.competition.format,cup?'CUP':'LEAGUE');assert.equal(state.competition.rules.handsPerRound,1);assert.equal(state.competition.rules.eliminateCount,2);assert.equal(state.competition.bots,true);
   const game=state.ids[0];assert.equal(state.competition.games[cup?'final':'r1'],game);
   let resumed=false, last=0, stalled=0, shot=false;
   for(let i=0;i<1500;i++){
      await page.waitForTimeout(300);
      state=await saved();if(state.result)break;
      assert.equal(state.ids[0],game);assert.equal(state.ids.length,1);
      const n=journalLength(state);
      if(n>last){last=n;stalled=0;if(n%10===0)console.log('journal',n)}else stalled++;
      if(stalled>36){
         await scroll(410);stalled=0;
      }
      const visible=await page.evaluate(()=>({labels:Object.keys(painted),corners:Object.values(legalCorners)}));
      const has=s=>visible.labels.some(t=>t.includes(s));
      if(has('دارندهٔ دو لو گشنیز')){await tap('گشنیز');continue}
      if(has('همان حداقل')){await tap('همان حداقل');continue}
      if(has('تعیین صریح حداقل')){
        await tap('تعیین صریح حداقل');await page.locator('input:visible').last().fill('1');await tap('ذخیره');console.log('Explicit referee value 1 for test only');continue
      }
      if(has('تأیید حذف')){await tap('تأیید حذف');continue}
      if(has('دست اضافه')){await tap('دست اضافه');continue}
      if(has('دست بعدی')){await tap('دست بعدی');continue}
      if(visible.corners.length){
        if(!shot&&n>8){await page.screenshot({path:'dolo-league-web-table.png'});shot=true}
        const p=visible.corners.at(-1);await clear();await page.mouse.click(p[0],p[1]);await page.waitForTimeout(200);
      }
      if(!resumed&&n>10){
        const before=await saved();await page.reload();await ready();await page.waitForTimeout(700);
        await enterLeague();await scrollTap('مسابقه دولو');await find('ادامه مسابقه');await tap('ادامه مسابقه');await find('نوبت:',15000);
        const after=await saved();assert.equal(after.ids[0],game);assert.ok(journalLength(after)>=journalLength(before));resumed=true;
        console.log('Resumed same league fixture',game,journalLength(before),journalLength(after));
        await page.screenshot({path:'dolo-league-web-resume.png'});
      }
   }
   state=await saved();assert.ok(resumed,'checkpoint reloaded');assert.ok(state.result,'completed public result');assert.equal(state.checkpoint,null);assert.equal(state.ids.length,1);
   const report=JSON.stringify(state.result);console.log('Completed',game,'winner',state.result.winners,'rounds',state.result.rounds.length);
   await scrollTap('بازگشت');await find(tableTitle);await find('۱ مسابقه ثبت شده');
   await find('قهرمان:');await find('نتیجه:');
   await page.screenshot({path:'dolo-league-web-standings.png'});
   await tap('نتیجه:');await find('برنده:');
   await page.reload();await ready();await page.waitForTimeout(650);
   await enterLeague();await scrollTap('مسابقه دولو');await find(tableTitle);await find('۱ مسابقه ثبت شده');
   assert.equal(JSON.stringify((await saved()).result),report);assert.equal((await saved()).ids.length,1);
   // History through actual home navigation.
   await page.reload();await ready();await page.waitForTimeout(650);await tap('تاریخچه');await scrollTap('دو لو گشنیز • پایان');await find('برنده:');
   assert.equal(JSON.stringify((await saved()).result),report);await page.screenshot({path:'dolo-league-web-history.png'});
   assert.equal(errors.length,0,errors.join('\n'));console.log('PASS offline real '+(cup?'cup':'league')+', save/resume, standings, history, no duplicate record');
 }catch(e){await page.screenshot({path:'dolo-league-web-failure.png'}).catch(()=>{});console.error('failure labels',await painted().catch(()=>[]));throw e}
 finally{await browser.close();server.close()}
})().catch(e=>{console.error(e);server.close();process.exitCode=1});
