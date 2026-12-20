// Exercise actual offline cup controls and persisted referee records.
const assert=require('node:assert/strict');
module.exports=async function({page,room,tap,points,out}){
  const shot=async n=>{if(out) await page.screenshot({path:require('node:path').join(out,n+'.png')})};
  const paint=label=>page.evaluate(x=>!!(window.painted||{})[x],label);
  const wipe=()=>page.evaluate(()=>{window.painted={}});
  async function scroll(d=1){await wipe();await page.mouse.move(185,d>0?710:220);await page.mouse.down();await page.mouse.move(185,d>0?225:710,{steps:18});await page.mouse.up();await page.waitForTimeout(500)}
  async function find(label,max=12){
    for(let i=0;i<max;i++){
      await page.waitForTimeout(330);
      if(await paint(label))return;
      await scroll(i<7?1:-1);
    }
    throw Error(label+' not rendered: '+await page.evaluate(()=>Object.keys(window.painted)));
  }
  async function click(label){await find(label);await tap(label)}
  async function replaceValue(value){
    await points('ثبت');
    await page.keyboard.press('ControlOrMeta+a');await page.keyboard.insertText(String(value));
    await page.waitForTimeout(230);await tap('ثبت');
  }
  async function setCount(label,old,n) {
    await find(label);const [[,y]]=await points(label);
    const pt=await page.evaluate(([label,y])=>Object.values(window.painted[label]||{}).sort((a,b)=>Math.abs(a[1]-y)-Math.abs(b[1]-y))[0],[old,y]);
    assert.ok(pt,'stepper number '+label);
    await wipe();await page.mouse.click(pt[0],pt[1]-5);await replaceValue(n);
  }
  await click('شروع هزارتایی');
  await click('جام هزارتایی');
  await click('جام تازه');
  await click('حذفی');
  await setCount('شرکت‌کنندگان','۴',2);
  await click('تعداد دور');
  await click('قرعه و شروع جام');
  async function fixture(){
    for(let i=0;i<12;i++){
      await page.waitForTimeout(300);
      const label=await page.evaluate(()=>Object.keys(window.painted).find(x=>x.startsWith('بازیکن ')&&x.includes(' • بازیکن ')));
      if(label)return label;
      await scroll(i<7?1:-1);
    }
    throw Error('fixture not rendered');
  }
  await tap(await fixture());
  await click('داوری حضوری');
  async function playerButton(){
    for(let i=0;i<12;i++){
      await page.waitForTimeout(300);
      const label=await page.evaluate(()=>Object.keys(window.painted).find(x=>x.startsWith('بازیکن ')&&x.includes('وارد نشده')));
      if(label)return label;
      await scroll(i<7?1:-1);
    }
    throw Error('unentered score not rendered');
  }
  // Score valid per-player card totals for a completed real physical hand.
  await tap(await playerButton());await replaceValue(100);
  await tap(await playerButton());await replaceValue(50);
  await click('ثبت دست');await points('تأیید');await tap('تأیید');
  await click('بازگشت به جام');
  await find('نتایج');await tap('نتایج');
  await page.waitForTimeout(600);
  assert.ok(await page.evaluate(()=>Object.keys(window.painted).some(x=>x.startsWith('قهرمان • '))),'completed cup champion');
  await shot('hezar-cup-champion');
  await room();
  await click('شروع هزارتایی');await click('جام هزارتایی');await click('جام دوستان');
  await find('نتایج');await tap('نتایج');await tap(await fixture());
  assert.ok(await page.evaluate(()=>Object.keys(window.painted).some(x=>x.startsWith('داوری حضوری • '))),'persisted physical match result');
  await shot('hezar-cup-restored');
  console.log('PASS Hezartayi offline actual cup draw, referee hand, champion and persisted fixture');
};
