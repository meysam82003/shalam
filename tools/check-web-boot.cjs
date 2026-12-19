/* Executes the TeaVM application against local fixtures for the account and advertising APIs. */
const { chromium } = require('playwright');
const http = require('http'), fs = require('fs'), path = require('path'), assert = require('assert/strict');
const root=path.resolve('webapp/build/play'), out=path.resolve(process.env.DIVAN_CHECK_REFERENCE ? 'web-runtime-results-'+process.env.DIVAN_CHECK_REFERENCE : 'web-runtime-results');
fs.mkdirSync(out,{recursive:true});
let pemRequests=0;
const types={'.html':'text/html','.js':'text/javascript','.css':'text/css','.json':'application/json','.woff2':'font/woff2','.webp':'image/webp','.png':'image/png','.mp3':'audio/mpeg','.webmanifest':'application/manifest+json'};
const video=fs.readFileSync('tools/fixtures/ad-story.webm');
const server=http.createServer((req,res)=>{
 const url=new URL(req.url,'http://127.0.0.1');
 const route=decodeURIComponent(url.pathname);
 if(route==='/preview-test'){res.setHeader('Content-Type','text/html');return res.end('<title>Ad preview test</title>');}
 if(route==='/preview-video.webm'){res.setHeader('Content-Type','video/webm');return res.end(video);}
 if(/\.(pem|sql|log|md|bak)$/.test(route)){pemRequests++;res.writeHead(403);return res.end('Protected by hosting rules');}
 const file=path.resolve(root,'.'+(route==='/'?'/index.html':route));
 if(!file.startsWith(root+path.sep)||!fs.existsSync(file)||fs.statSync(file).isDirectory()){res.writeHead(404);return res.end();}
 res.setHeader('Content-Type',types[path.extname(file)]||'application/octet-stream');
 if(route==='/' && url.searchParams.has('stale-config')){
  // Keep the stale-manifest fixture outside the normal service-worker navigation cache.
  return res.end(fs.readFileSync(file,'utf8').replace(/("assets"\s*:\s*\[)/,'$1"certs/isrg-root-x2.pem",'));
 }
 fs.createReadStream(file).pipe(res);
});
(async()=>{
 await new Promise(r=>server.listen(0,'127.0.0.1',r));
 const base='http://127.0.0.1:'+server.address().port;
 const browser=await chromium.launch({headless:true,...(process.env.DIVAN_TEST_CHROMIUM?{executablePath:process.env.DIVAN_TEST_CHROMIUM}:{}),args:['--no-sandbox']});
 const context=await browser.newContext({viewport:{width:390,height:844},deviceScaleFactor:1});
 const page=await context.newPage(), errors=[];
 page.on('pageerror',e=>errors.push(String(e)));page.on('console',m=>{if(m.type()==='error')errors.push(m.text())});
 await context.route('https://**/*',r=>r.fulfill({status:200,contentType:'application/json',body:JSON.stringify({ok:true,data:{},server_time:Math.floor(Date.now()/1000)})}));
 async function ready(){
  await page.waitForFunction(()=>window.DH&&DH.boot&&DH.boot.assets&& !document.querySelector('#loading')&&!document.querySelector('#crash.on'),{},{timeout:90000});
  assert.equal(await page.locator('#crash.on').count(),0);
  assert.equal(await page.evaluate(()=>{const a=DH.ctx.getImageData(0,0,document.querySelector('#screen').width,document.querySelector('#screen').height).data;return new Set(Array.from(a).filter((_,i)=>i%4===0)).size>4}),true,'Shared-code app really rendered, not just a blank canvas');
 }
 async function goOffline(){
  if(page.url()!==base+'/'){await page.goto(base);await ready();}
  await page.waitForFunction(()=>navigator.serviceWorker.controller!==null,{},{timeout:30000});
  await context.setOffline(true);
  const cachedPage=await page.reload();
  assert.ok(cachedPage?.fromServiceWorker(),'offline navigation comes from the service worker');
  await ready();
  assert.equal(await page.evaluate(()=>fetch('/network-probe.php',{cache:'no-store'}).then(()=>true,()=>false)),
    false,'an uncached request bypassing the service worker fails offline');
  await context.unroute('https://**/*');
 }
 try {
  const reference=process.env.DIVAN_CHECK_REFERENCE;
  if(reference==='connect'){
   await page.goto(base);await ready();await goOffline();
   await require('./check-offline-games.cjs')(page,ready,reference,out);
   assert.deepEqual(errors.filter(e=>!e.includes('ERR_INTERNET_DISCONNECTED')),[],'no game runtime errors');
   console.log('PASS: offline Divan Connect notices and single-device actions');
   return;
  }
  await page.goto(base+'/?stale-config=1');await ready();
  assert.ok(await page.evaluate(()=>DIVAN_CONFIG.assets.includes('certs/isrg-root-x2.pem')));
  const touch = await browser.newContext({viewport:{width:980,height:1600},hasTouch:true,isMobile:true,deviceScaleFactor:2});
  const phone = await touch.newPage();
  await phone.goto(base);
  await phone.waitForFunction(() => window.DH && DH.width > 0);
  const mobileLayout = await phone.evaluate(() => {
    const box = document.querySelector('#app').getBoundingClientRect();
    const canvas = document.querySelector('#screen');
    return { width:box.width, height:box.height, viewportWidth:innerWidth, viewportHeight:innerHeight, scaledWidth:canvas.width, dpr:devicePixelRatio };
  });
  assert.equal(mobileLayout.width,mobileLayout.viewportWidth,'touchscreen with a desktop-sized viewport fills the screen');
  assert.equal(mobileLayout.height,mobileLayout.viewportHeight,'canvas stays inside the viewport height');
  assert.equal(mobileLayout.scaledWidth,Math.round(mobileLayout.width*mobileLayout.dpr),'canvas backs the CSS layout at device pixel scale');
  await touch.close();

  const cfg=await page.evaluate(()=>DIVAN_CONFIG);
  const version = fs.readFileSync('app/build.gradle', 'utf8').match(/versionName\s+'([^']+)'/)[1];
  assert.equal(cfg.versionName,version);assert.equal(pemRequests,0,'no request for protected Android certificate');
  // Persist representative existing game data through the actual host storage, reload it, then boot offline.
  await page.evaluate(()=>{DH.saveFile('/data/data/com.meysam.divanemtiaz.site/files/existing-game.json',new Int8Array([7,11,33,99]),12345);DH.savePrefs('existing-user-settings',JSON.stringify({score11:33,preset:4}));});
  let stored=false;
  for(let attempt=0;attempt<50&&!stored;attempt++){
   stored=await page.evaluate(()=>new Promise(resolve=>{
    const q=indexedDB.open('divan-emtiaz',1);
    q.onsuccess=()=>{const d=q.result,t=d.transaction(['files','prefs']);let file=false,prefs=false;
     const f=t.objectStore('files').get('/data/data/com.meysam.divanemtiaz.site/files/existing-game.json');f.onsuccess=()=>file=!!f.result;
     const p=t.objectStore('prefs').get('existing-user-settings');p.onsuccess=()=>prefs=!!p.result;
     t.oncomplete=()=>{d.close();resolve(file&&prefs)};
    };
   }));
   if(!stored)await new Promise(resolve=>setTimeout(resolve,100));
  }
  assert.equal(stored,true,'both file and preference transactions committed before navigation');
  await page.reload();await ready();
  const savedFile=await page.evaluate(()=>{const f=DH.boot.files.find(x=>x[0].endsWith('existing-game.json'));return f?Array.from(f[1]):null});
  assert.deepEqual(savedFile,[7,11,33,99],'committed existing game bytes are restored at next application boot');
  assert.equal(await page.evaluate(()=>DH.boot.prefs['existing-user-settings']),'{"score11":33,"preset":4}');
  const adContext = await browser.newContext({viewport:{width:390,height:844},deviceScaleFactor:1});
  const adPage = await adContext.newPage();
  const homeSlots = ['home_carousel', 'sticky_top', 'sticky_bottom'];
  const adFormats = ['playlist', 'banner_wide', 'banner_wide'];
  const ads = {
   enabled:true, priority:'direct_first', display:{dual_banners:false},
   placements:homeSlots.map((key,i)=>({
    key, active:true, screens:['home'], excluded_screens:key==='sticky_top'?['menfi']:[], formats:[adFormats[i]]
   })),
   ads:homeSlots.map((key,i)=>({
    id:i+1, format:adFormats[i], title:key, placements:[key],
    media:{url:'https://divan-emtiaz.ir/divan/media/'+key+'.webm',kind:'video'},
   })),
  };
  await adContext.route('https://**/*',route=>{
   const url=new URL(route.request().url());
   const headers={'access-control-allow-origin':'*'};
   if(url.pathname.endsWith('.webm')) return route.fulfill({headers,contentType:'video/webm',body:video});
   const data=url.searchParams.get('r')==='v1/config'?{ads}:{};
   return route.fulfill({headers,contentType:'application/json',json:{ok:true,data,server_time:Math.floor(Date.now()/1000)}});
  });
  await adPage.goto(base);
  await adPage.waitForFunction(
   keys=>keys.every(key=>document.querySelector(`video[src$="/${key}.webm"]`)?.currentTime>0),
   homeSlots,
   {timeout:30000}
  );
  const adPositions=await adPage.evaluate(keys=>keys.map(key=>{
   const video=document.querySelector(`video[src$="/${key}.webm"]`);
   return [parseFloat(video.style.top),parseFloat(video.style.height)];
  }),homeSlots);
  const [[carouselTop,carouselHeight],[top,topHeight],[bottom,bottomHeight]]=adPositions;
  assert.equal(top,0,'top banner runs even when the home carousel is playing');
  assert.ok(top+topHeight<=carouselTop && carouselTop+carouselHeight<=bottom,'both banners leave room for the carousel');
  assert.equal(bottom+bottomHeight,844,'bottom banner reaches the last row of the game viewport');
  for (const game of ['shalam','menfi']) {
   await adPage.evaluate(game=>new Promise((resolve,reject)=>{
    const db=indexedDB.open('divan-emtiaz',1);
    db.onerror=()=>reject(db.error);
    db.onsuccess=()=>{
     const t=db.result.transaction('prefs','readwrite');
     // A returning player already answered the notification prompt. Otherwise it intercepts resume.
     t.objectStore('prefs').put(JSON.stringify({asked:['b',true],offers:['b',false]}),'divan_notices');
     const sample={id:1234,game,finished:false,teamA:'آبی',teamB:'قرمز',rounds:[]};
     t.objectStore('prefs').put(JSON.stringify({
      schema:['s','3'],index:['s','[1234]'],game_1234:['s',JSON.stringify(sample)]
     }),'divan_emtiaz_v3');
     t.oncomplete=()=>{db.result.close();resolve();};
     t.onerror=()=>reject(t.error);
    };
   }),game);
   await adPage.reload();
   await adPage.waitForFunction(()=>!document.querySelector('#loading') &&
    document.querySelector('video[src$="/home_carousel.webm"]')?.currentTime>0);
   const resumeY=await adPage.locator('video[src$="/home_carousel.webm"]').evaluate(video=>
    parseFloat(video.style.top)+parseFloat(video.style.height)+32);
   await adPage.mouse.click(180,resumeY);
   await adPage.waitForFunction(game=>{
    const video=key=>document.querySelector(`video[src$="/${key}.webm"]`);
    return !video('home_carousel') && video('sticky_bottom')?.currentTime>0 &&
      (game==='menfi' ? !video('sticky_top') : video('sticky_top')?.currentTime>0);
   },game);
  }
  await adContext.close();
  const previewTab=await context.newPage();
  await previewTab.goto(base+'/preview-test');
  await previewTab.evaluate(()=>{
   window.addEventListener('message',event=>{
    if(event.origin===location.origin && event.source===document.querySelector('iframe')?.contentWindow &&
       event.data?.type==='divan-preview-size') window.divanTestAdSize=event.data;
   });
  });
  let previewRequests=0;
  previewTab.on('request',r=>{if(r.url().includes('/divan/api/')) previewRequests++;});
  const placements=['home_carousel','sticky_top','sticky_bottom','hub_inline','result_bottom','between_games','rewarded_offer'];
  const playerSizes=[];
  for (const placement of placements) {
   const rendered=await previewTab.evaluate(async placement=>{
    window.divanTestAdSize=null;
    const draft={placement,theme:'midnight',sample:true,format:'card',title:'پیشنهاد آزمایشی',body:'فقط پیش‌نمایش'};
    if(placement==='hub_inline')draft.page='panto_category';
    if(placement==='sticky_top'||placement==='sticky_bottom'){
     draft.page='history';
     draft.media={kind:'video',url:'/preview-video.webm'};
     draft.placement_sizes={[placement]:{width:360,height:54}};
     draft.style={crop_x:50,crop_y:50,corner_radius:0};
    }
    if(placement==='between_games'||placement==='rewarded_offer'){
     draft.format=placement==='rewarded_offer'?'rewarded':'story';
     draft.media={kind:'video',url:'/preview-video.webm'};
    }
    const preview=document.createElement('iframe');
    preview.style.cssText='width:360px;height:740px;border:0';preview.allow='autoplay';
    const state=new Promise((resolve,reject)=>{
     const timeout=setTimeout(()=>{window.removeEventListener('message',receive);reject(new Error('preview timeout: '+placement));},30000);
     function receive(event){
      if(event.origin!==location.origin||event.source!==preview.contentWindow)return;
      if(event.data==='divan-preview-ready'){
       preview.contentWindow.postMessage({type:'divan-preview-draft',payload:{draft}},location.origin);
      }else if(['divan-preview-started','divan-preview-error'].includes(event.data)){
       clearTimeout(timeout);window.removeEventListener('message',receive);resolve(event.data);
      }
     }
     window.addEventListener('message',receive);
    });
    preview.src='/index.html?ad-preview=1';document.body.replaceChildren(preview);
    return await state;
   },placement);
   assert.equal(rendered,'divan-preview-started',placement+' opens the actual app');
   const frame=previewTab.frames().find(f=>f.url().includes('ad-preview=1'));
   assert.equal(await frame.evaluate(()=>Object.keys(DH.boot.prefs).length),0,'preview never loads player preferences');
   assert.equal(await frame.locator('#crash.on').count(),0,placement+' does not crash');
   if(placement==='sticky_top'||placement==='sticky_bottom'){
    await previewTab.waitForFunction(()=>window.divanTestAdSize?.height===54);
    assert.equal(await previewTab.evaluate(()=>divanTestAdSize.width),360,'banner uses the entire viewport width');
    await frame.waitForFunction(()=>document.querySelector('#app video')?.currentTime>0);
    const video = frame.locator('#app video');
    assert.equal(await video.isVisible(),false,'the video uses the canvas so the close control can be drawn on top');
    await previewTab.evaluate(()=>document.querySelector('iframe').contentWindow.postMessage({
     type:'divan-preview-style',style:{crop_x:100,crop_y:0,corner_radius:22}
    },location.origin));
    await frame.waitForFunction(()=>document.querySelector('#app video')?.style.objectPosition==='100% 0%' &&
     document.querySelector('#app video')?.style.borderRadius==='22px');
   }
   if(placement==='between_games'||placement==='rewarded_offer'){
    const player=frame.locator('#app video');
    await player.waitFor({state:'visible',timeout:15000});
    const rect=await player.boundingBox();
    assert.ok(rect.width>=300 && rect.height>=540,'portrait asset uses the large themed player');
    playerSizes.push({width:rect.width,height:rect.height});
   }
  }
  assert.deepEqual(playerSizes[0],playerSizes[1],'both ad types share the same player dimensions');
  await previewTab.close();
  assert.equal(previewRequests,0,'drafts do not fetch account data or send ad events');
  await goOffline();
  assert.equal(pemRequests,0);
  assert.deepEqual(errors.filter(e=>!e.includes('ERR_INTERNET_DISCONNECTED')),[],'no JavaScript or shared-code runtime errors');
  await page.screenshot({path:path.join(out,'web-boot-offline.png')});
  await require('./check-offline-games.cjs')(page,ready,reference,out);
  if(reference) {
    assert.deepEqual(errors.filter(e=>!e.includes('ERR_INTERNET_DISCONNECTED')),[],'no game runtime errors');
    console.log('Finished reference run',reference);
    return;
  }
  if(process.env.DIVAN_CHECK_PALETTES==='1') await require('./check-court-palettes.cjs')(page,ready,out);
  assert.deepEqual(errors.filter(e=>!e.includes('ERR_INTERNET_DISCONNECTED')),[],'no game runtime errors');
  fs.writeFileSync(path.join(out,'results.json'),JSON.stringify({version:cfg.versionName,checks:['actual TeaVM application boot','stale config ignores protected PEM','canvas rendered','touchscreen viewport fits','stored game survives reload','stored preferences survive reload','service worker offline boot','offline board resume and win','offline party skip, spin and current challenge restored','offline Menfi deal and resume','offline referee entry','offline Menfi agreement settings','shared phone handoff, private estimate revision and acceptance','offline Hokm 5 to 13 cards, deck switch, sort, deselect, confirm, finish a deal and start the next deal','offline Shalam auction','local backgammon roll, resume, legal turn and physical scoring','custom grid creation, reload, win, undo, history','game catalog category and routing','offline Connect Four and Othello bot replies','real placement previews and fullscreen video','no JavaScript runtime errors'],pemRequests},null,2));
  console.log('PASS: real PWA boot, home and live scoreboards with both fixed banners and a Menfi exclusion, ad previews, fullscreen and rewarded video, persistent data, offline reload.');
 }catch(e){await page.screenshot({path:path.join(out,'failure.png')}).catch(()=>{});fs.writeFileSync(path.join(out,'failure.txt'),String(e)+'\n'+errors.join('\n'));fs.writeFileSync(path.join(out,'storage-state.json'),JSON.stringify(await page.evaluate(()=>({url:location.href,files:(DH.boot&&DH.boot.files||[]).map(x=>x[0]),prefs:Object.keys(DH.boot&&DH.boot.prefs||{})})).catch(()=>({})),null,2));throw e;}
 finally {await browser.close();server.close();}
})().catch(e=>{console.error(e);server.close();process.exitCode=1;});
