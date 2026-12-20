const assert=require('node:assert/strict');
module.exports=async function checkSevenManual({page,room,tap,points,ready,out}) {
  const shot=async n=>{if(out) await page.screenshot({path:require('node:path').join(out,n+'.png')})};
  const paint=label=>page.evaluate(x=>!!(window.painted||{})[x],label);
  const wipe=()=>page.evaluate(()=>{window.painted={}});
  async function scroll(){
    await wipe();
    await page.mouse.move(166,710);await page.mouse.down();
    await page.mouse.move(166,230,{steps:16});await page.mouse.up();
    await page.waitForTimeout(500);
  }
  async function find(label,max=12){
    for(let i=0;i<max;i++){
      await page.waitForTimeout(320);
      if(await paint(label)) return;
      await scroll();
    }
    throw new Error(label+' not rendered '+await page.evaluate(()=>Object.keys(window.painted)));
  }
  await find('شروع هفت‌خبیث');await tap('شروع هفت‌خبیث');
  await tap('ثبت امتیاز');
  for(let attempt=0;attempt<3;attempt++){
    await find('قوانین بازی');await tap('قوانین بازی');
    await page.waitForTimeout(500);
    if(await paint('تک‌دور') || await paint('پایان مسابقه')) break;
    await scroll();
  }
  await find('تک‌دور');await tap('تک‌دور');
  const begin=await points('ثبت امتیاز',2);
  const [bx,by]=begin[begin.length-1];
  await wipe();await page.mouse.click(bx+4,by-4);
  await points('امتیاز منفی این دور');
  const zeros=await points('۰',4);
  assert.ok(zeros.length>=2,'manual score rows rendered');
  const [zx,zy]=zeros[1];
  await wipe();await page.mouse.click(zx+2,zy-4);
  await points('ثبت');
  await page.keyboard.press('Control+a');await page.keyboard.insertText('12');
  await page.waitForTimeout(400);await page.keyboard.press('Enter');
  await page.waitForTimeout(400);await tap('ثبت');
  await points('۱۲');
  await find('ثبت امتیاز');await tap('ثبت امتیاز');
  await points('ثبت این دور');await tap('تأیید');
  await points('بازگشت به فهرست');await shot('sevens-manual-finished');
  await room();await find('شروع هفت‌خبیث');await tap('شروع هفت‌خبیث');
  await find('هفت‌خبیث • داوری حضوری • پایان');await tap('هفت‌خبیث • داوری حضوری • پایان');
  await points('بازگشت به فهرست');
  console.log('Haft Khabis referee: 12 penalty points, one round completed, result restored offline.');
}
