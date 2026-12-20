// Play actual offline Hezartayi via the rendered controls, not fixture state or direct engine calls.
const assert=require('node:assert/strict');
module.exports=async function({page,room,tap,points,out}){
  const shot=async n=>{if(out) await page.screenshot({path:require('node:path').join(out,n+'.png')})};
  const paint=label=>page.evaluate(x=>!!(window.painted||{})[x],label);
  const wipe=()=>page.evaluate(()=>{window.painted={}});
  async function scroll(d=1){await wipe();await page.mouse.move(185,d>0?710:220);await page.mouse.down();await page.mouse.move(185,d>0?225:710,{steps:18});await page.mouse.up();await page.waitForTimeout(500)}
  async function find(label,max=10){
    for(let i=0;i<max;i++){
      await page.waitForTimeout(350);
      if(await paint(label))return;
      await scroll(i<6?1:-1);
    }
    throw Error(label+' not rendered '+await page.evaluate(()=>Object.keys(window.painted)));
  }
  async function click(label){await find(label);await tap(label)}
  async function setCount(label,old,n) {
    await find(label);const [[,y]]=await points(label);
    const pt=await page.evaluate(([label,y])=>Object.values(window.painted[label]||{}).sort((a,b)=>Math.abs(a[1]-y)-Math.abs(b[1]-y))[0],[old,y]);
    assert.ok(pt,'stepper number '+label);
    await wipe();await page.mouse.click(pt[0],pt[1]-5);await points('ثبت');
    await page.keyboard.press('ControlOrMeta+a');await page.keyboard.insertText(String(n));await page.waitForTimeout(350);await tap('ثبت');
  }
  await click('شروع هزارتایی');
  await click('تمرین با ربات');
  await setCount('بازیکنان','۴',2);
  await setCount('جوکر','۰',1);
  await find('پخش بعد از دست اول');
  // The stepper and the packet choices can both display ۲: choose the label below the packet heading.
  const [[,py]]=await points('پخش بعد از دست اول');
  const packet=await page.evaluate(y=>Object.values(window.painted['۲']||{}).filter(p=>p[1]>y&&p[1]<y+85).sort((a,b)=>a[1]-b[1])[0],py);
  assert.ok(packet,'2-card packet control');
  await wipe();await page.mouse.click(packet[0],packet[1]-4);
  await click('تعداد دور');
  await setCount('دور','۳',1);
  await points('شروع بازی');await tap('شروع بازی');
  await page.waitForTimeout(1100);
  await page.evaluate(()=>{
    const previous=CanvasRenderingContext2D.prototype.fillText;
    CanvasRenderingContext2D.prototype.fillText=function(t,x,y,...rest){
      if(this.canvas.id==='screen'&&['هزارتایی','مرور هزارتایی'].includes(String(t).trim()))window.painted={};
      return previous.call(this,t,x,y,...rest);
    };
  });
  let moves=0;let ended=false;let resumed=false;
  for(let i=0;i<110;i++){
    await page.waitForTimeout(450);
    if(await paint('بازگشت')&&await page.evaluate(()=>Object.keys(window.painted).some(k=>k.startsWith('برنده:')))){ended=true;break;}
    if(await paint('برندگان مشترک')){await tap('برندگان مشترک');await points('تأیید');await tap('تأیید');continue;}
    if(!await paint('پیشنهاد حرکت')){await scroll(i%6<4?1:-1);continue;}
    await tap('پیشنهاد حرکت');
    // A real selected legal card gives an explicit capture/drop destination.
    if(await paint('گرفتن همهٔ هم‌رتبه‌های روباز'))await tap('گرفتن همهٔ هم‌رتبه‌های روباز');
    else if(await paint('انداختن قطعی وسط')){await tap('انداختن قطعی وسط');await points('تأیید');await tap('تأیید');}
    else {
      for(let j=0;j<4;j++){
        const entries=await page.evaluate(()=>Object.values(window.painted['انداختن وسط']||{}));
        if(entries.length>=2){const [x,y]=entries.sort((a,b)=>a[1]-b[1]).at(-1);await wipe();await page.mouse.click(x+3,y-4);break;}
        await scroll();
        if(j>=1&&await paint('انداختن وسط')){await tap('انداختن وسط');break;}
      }
      await points('تأیید');await tap('تأیید');
    }
    moves++;
    if(!resumed&&moves>=2){
      await shot('hezar-active');await room();await click('شروع هزارتایی');await click('هزارتایی • ادامه');
      resumed=true;
    }
  }
  assert.equal(ended,true,'game reaches genuine completed result');assert.ok(resumed&&moves>=20,'human acted and restored');
  await shot('hezar-result');
  await room();await click('شروع هزارتایی');await click('هزارتایی • پایان');
  await click('مرور حرکت‌ها');await points('مرور هزارتایی');
  assert.equal(await page.evaluate(()=>Object.keys(window.painted).some(k=>k.startsWith('ورق‌های '))),false,'review must not render a private hand');
  await shot('hezar-review');console.log('PASS Hezartayi actual local human/AI play, resume, archived score and public replay; human moves '+moves);
}
