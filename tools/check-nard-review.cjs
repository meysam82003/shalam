// Exercise the real standalone TeaVM build through the painted controls in a fresh offline browser.
// node tools/check-nard-review.cjs /path/to/review.html /tmp/screens
const {chromium}=require('playwright'),fs=require('fs'),path=require('path'),assert=require('node:assert/strict');
const {pathToFileURL}=require('node:url');
(async()=>{
 const [file,out]=process.argv.slice(2);
 fs.mkdirSync(out,{recursive:true});
 const browser=await chromium.launch({executablePath:process.env.DIVAN_TEST_CHROMIUM||undefined,args:['--no-sandbox']});
 const context=await browser.newContext({viewport:{width:410,height:860},deviceScaleFactor:1,offline:true});
 const page=await context.newPage(),errors=[];
 page.on('pageerror',e=>errors.push(e.message));
 await page.addInitScript(()=>{
  window.ink={};
  const p=CanvasRenderingContext2D.prototype,write=p.fillText,draw=p.drawImage;
  p.fillText=function(text,x,y,...a){
    if(this.canvas.id==='screen'){
      const dot=new DOMPoint(x,y).matrixTransform(this.getTransform());
      if(dot.x>0&&dot.y>0&&dot.x<innerWidth&&dot.y<innerHeight)window.ink[String(text).trim()]=[dot.x,dot.y]
    }
    return write.call(this,text,x,y,...a)
  };
  p.drawImage=function(img,...a){
    if(this.canvas.id==='screen'&&[1344,672].includes(img.width)&&a.length===8&&a[6]===448){
      const t=this.getTransform();
      window.board={x:t.e,y:t.f,w:t.a,h:t.d}
    }
    return draw.call(this,img,...a)
  };
 });
 const wait=ms=>page.waitForTimeout(ms);
 const reset=()=>page.evaluate(()=>{window.ink={}});
 const labels=()=>page.evaluate(()=>Object.keys(window.ink));
 async function current(pattern){
  await page.waitForFunction(p=>Object.keys(window.ink).some(s=>new RegExp(p).test(s)),pattern.source,{timeout:15000});
  await wait(410);
  return (await labels()).find(s=>pattern.test(s))
 }
 async function tap(s){
  if(typeof s!=='string')s=await current(s);
  await page.waitForFunction(k=>window.ink[k],s,{timeout:16000});
  await wait(430);
  const [x,y]=await page.evaluate(k=>window.ink[k],s);
  console.log('tap',s); await reset(); await page.mouse.click(x+3,y-4)
 }
 async function back(){await reset();await page.keyboard.press('Escape');await wait(630)}
 async function snap(name){
  await wait(450);
  await page.screenshot({path:path.join(out,name+'.png')})
 }
 async function point(n){
  const b=await page.evaluate(()=>window.board);
  assert.ok(b);
  const col=n>12?n-13:12-n;
  return [b.x+(54+col*28+(col>=6?32:0))*b.w,b.y+(n>12?34:282)*b.h]
 }
 async function play(from,to,drag=false,guide=null){
  const a=await point(from),b=await point(to);
  await reset();
  if(drag){
   await page.mouse.move(...a);await page.mouse.down();await page.mouse.move(...b,{steps:17});await wait(90);
   await reset();await page.mouse.up()
  } else {
   await page.mouse.click(...a); await wait(340);
   if(guide)await snap(guide);
   await reset();await page.mouse.click(...b)
  }
  await wait(950)
 }
 async function enter(){
  await page.waitForFunction(()=>window.DH&&DH.boot&&DH.boot.assets&&!document.querySelector('#loading'),null,{timeout:60000});
  await wait(2300);
  assert.equal(await page.evaluate(()=>navigator.onLine),false);
  if((await labels()).includes('نه، ممنون'))await tap('نه، ممنون');
  await tap('بازی‌ها');await tap('تخته نرد')
 }
 try{
  await page.goto(pathToFileURL(path.resolve(file)).href);await enter();
  await tap('جام تخته نرد');await tap('جام تازه');await tap('قرعه و شروع جام');
  await current(/^میزهای باز$/);await snap('cup-draw');
  const first=await current(/^بازیکن .+ • بازیکن .+/);
  await tap(first);await tap('داوری');await tap('مارس اکبر');await tap('تأیید');
  await current(/^قهرمان •/);await snap('referee');
  await back();await tap('نتایج');await current(/برد بازیکن/);await snap('standings');
  await tap('میزهای باز');await tap(/^بازیکن .+ • بازیکن .+/);await tap('بازی روی میز');
  await tap('تاس آغاز');await wait(1300);
  const moves=async()=>{await current(/ • تاس /);return (await labels()).filter(s=>s.includes(' • تاس ')).sort()};
  const original=await moves();assert.ok(original.length>1);await snap('opening-roll');
  await page.reload();await enter();await tap('جام تخته نرد');await tap('جام دوستان');await tap(/^بازیکن .+ • بازیکن .+/);
  await tap('تخته نرد • دو نفره • ادامه');
  assert.deepEqual(await moves(),original);
  function squares(s){return s.replace(/[۰-۹]/g,c=>'۰۱۲۳۴۵۶۷۸۹'.indexOf(c)).match(/\d+/g).map(Number).slice(0,2)}
  await play(...squares(original[0]),false,'guide');
  await play(...squares((await moves())[0]),true);
  await current(/^ریختن تاس$/);
  await tap('تمام‌صفحه');await page.setViewportSize({width:896,height:414});await wait(850);
  await tap('ریختن تاس');await wait(1250);await snap('landscape');
  await page.setViewportSize({width:320,height:590});await wait(850);await snap('compact');
  await page.setViewportSize({width:410,height:860});await page.reload();await enter();
  await tap('تمرین گام‌به‌گام');await current(/^راهنمای این حرکت$/);await snap('training');
  for(const [a,b,d] of [[13,8,7],[8,6,5],[8,6,4]]){
   await current(/^راهنمای این حرکت$/);await play(a,d);await play(b,d,true);
   await current(/^خانه بسته شد$/);
   await tap(d===4?'پایان آموزش':'درس بعدی')
  }
  await tap('طراحی میز');await tap('خاتم شیراز');await snap('inlay');
  await tap('اقتصادی');await snap('economy');await tap('خیره‌کننده');await snap('detailed');await back();
  await tap('بازی با ربات');await tap('تاس آغاز');await wait(4300);await snap('bot');
  assert.deepEqual(errors,[]);
  console.log('PASS offline cup, manual result, digital resume, touch, drag, rotation, lessons, studio and bot start')
 }catch(e){console.error(e.message.slice(0,350),await labels(),errors);await snap('failure');process.exitCode=1}
 finally{await browser.close()}
})()
