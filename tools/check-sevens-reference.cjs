// Interact only with the rendered shared TeaVM UI. No fixture hands or engine calls.
const assert=require('node:assert/strict');
module.exports=async function checkSevens({page,room,tap,points,ready,out}) {
  const shot=async n=>{if(out) await page.screenshot({path:require('node:path').join(out,n+'.png')})};
  const paint=label=>page.evaluate(x=>!!(window.painted||{})[x],label);
  const wipe=()=>page.evaluate(()=>{window.painted={}});
  async function scroll(){
    await wipe();
    await page.mouse.move(166,710);
    await page.mouse.down();
    await page.mouse.move(166,230,{steps:16});
    await page.mouse.up();
    await page.waitForTimeout(500);
  }
  async function find(label,max=12){
    for(let i=0;i<max;i++){
      await page.waitForTimeout(320);
      if(await paint(label)) return;
      await scroll();
    }
    throw new Error(label+' not rendered after scrolling: '+await page.evaluate(()=>Object.keys(window.painted)));
  }
  async function watchFrames(){
    await page.evaluate(()=>{
      if(window.sevenFrameHook) return;
      window.sevenFrameHook=true;
      const previous=CanvasRenderingContext2D.prototype.fillText;
      CanvasRenderingContext2D.prototype.fillText=function(text,x,y,...rest){
        // During the game, do not retain labels painted by a previous state.
        if(this.canvas.id==='screen' && ['هفت‌خبیث','مرور هفت‌خبیث'].includes(String(text).trim())) window.painted={};
        return previous.call(this,text,x,y,...rest);
      };
    });
  }
  await find('شروع هفت‌خبیث');
  await tap('شروع هفت‌خبیث');
  await points('بازی نوبتی');
  await tap('تمرین با ربات');
  await find('قوانین بازی');
  await tap('قوانین بازی');
  await find('تک‌دور');
  await tap('تک‌دور');
  // The actual start button is fixed at the bottom, regardless of setup scroll.
  await points('شروع');
  await tap('شروع');
  await watchFrames();
  await points('پیشنهاد حرکت');
  await tap('پیشنهاد حرکت');
  await points('اجرای پیشنهاد');
  await shot('sevens-practice-advice');
  await tap('اجرای پیشنهاد');
  // Check a real persisted game after the first legal move, not a reconstruction.
  await page.waitForTimeout(1000);
  await room();
  await find('شروع هفت‌خبیث');
  await tap('شروع هفت‌خبیث');
  await find('هفت‌خبیث • تمرین • ادامه');
  await tap('هفت‌خبیث • تمرین • ادامه');
  await watchFrames();
  let ended=false, moves=1;
  for(let i=0;i<80;i++){
    const control=await page.waitForFunction(()=>['بازگشت به فهرست','پیشنهاد حرکت'].find(x=>window.painted?.[x]),null,{timeout:30000});
    if(await control.jsonValue()==='بازگشت به فهرست'){ended=true;break;}
    if(!await paint('پیشنهاد حرکت')) continue;
    await tap('پیشنهاد حرکت');
    await points('اجرای پیشنهاد');
    await tap('اجرای پیشنهاد');
    await page.waitForTimeout(500);
    moves++;
  }
  assert.equal(ended,true,'a single-round game reached a result via genuine UI actions');
  await shot('sevens-practice-finished');
  // Confirm completion was persisted across an independent offline boot.
  await room();
  await find('شروع هفت‌خبیث');
  await tap('شروع هفت‌خبیث');
  await find('هفت‌خبیث • تمرین • پایان');
  await tap('هفت‌خبیث • تمرین • پایان');
  await points('بازگشت به فهرست');
  await find('مرور حرکت‌ها');
  await tap('مرور حرکت‌ها');
  await points('مرور هفت‌خبیث');
  await points('پخش اولیه');
  await tap('حرکت بعد');
  await page.waitForFunction(()=>!!window.painted?.['حرکت قبل'] && !window.painted?.['پخش اولیه']);
  assert.equal(await page.evaluate(()=>Object.keys(window.painted).some(k=>k.startsWith('ورق‌های شما'))),false,'public replay does not render private cards');
  await tap('حرکت قبل');
  await points('پخش اولیه');
  await tap('پایان');
  await page.waitForFunction(()=>!!window.painted?.['برندهٔ مسابقه'] || !!window.painted?.['برندگان مشترک']);
  await shot('sevens-public-replay-end');
  console.log('Haft Khabis practice: persisted, played to completion with hints, restored finished result and navigated public replay without the private hand. Human legal moves: '+moves);
}
