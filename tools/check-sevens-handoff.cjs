const assert=require('node:assert/strict');
module.exports=async function checkSevenHandoff({page,room,tap,points,out}) {
  const shot=async n=>{if(out) await page.screenshot({path:require('node:path').join(out,n+'.png')})};
  const paint=label=>page.evaluate(x=>!!(window.painted||{})[x],label);
  const wipe=()=>page.evaluate(()=>{window.painted={}});
  async function scroll(){
    await wipe();await page.mouse.move(166,710);await page.mouse.down();
    await page.mouse.move(166,230,{steps:16});await page.mouse.up();await page.waitForTimeout(500);
  }
  async function find(label,max=12){
    for(let i=0;i<max;i++){
      await page.waitForTimeout(320);
      if(await paint(label)) return;
      await scroll();
    }
    throw new Error(label+' not rendered '+await page.evaluate(()=>Object.keys(window.painted)));
  }
  const reveal='آماده‌ام • نمایش ورق‌های من';
  async function noHand() {
    await points(reveal);
    const hand=await page.evaluate(()=>Object.keys(window.painted||{}).some(k=>k.startsWith('ورق‌های شما')));
    assert.equal(hand,false,'private hand has not been painted before handoff consent');
  }
  await find('شروع هفت‌خبیث');await tap('شروع هفت‌خبیث');
  await find('ربات');await tap('ربات');
  await tap('شروع');
  await noHand();await shot('sevens-handoff-hidden');
  await tap(reveal);await find('ورق‌های شما • ۷ برگ');await shot('sevens-handoff-revealed');
  await room();await find('شروع هفت‌خبیث');await tap('شروع هفت‌خبیث');
  await find('هفت‌خبیث • بازی آفلاین • ادامه');await tap('هفت‌خبیث • بازی آفلاین • ادامه');
  await noHand();
  console.log('Haft Khabis local handoff: hidden before consent, revealed only after tap, hidden again after restoring the same match.');
}
