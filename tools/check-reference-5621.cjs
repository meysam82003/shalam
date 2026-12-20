// DIVAN_CHECK_REFERENCE=menfi|nard|circle|shalam|family|club|sudoku node tools/check-web-boot.cjs
// Each run starts in its own empty browser profile and works only on the rendered controls.
const assert=require('node:assert/strict');

module.exports=async function checkReference(name,{page,room,tap,points,ready,out}) {
  const snap=async (name,wait=250)=>{
    await page.waitForTimeout(wait);
    if(out) await page.screenshot({path:require('node:path').join(out,name+'.png')});
  };
  if(name==='hezar') return require('./check-hezar-reference.cjs')({page,room,tap,points,ready,out});
  if(name==='hezar-cup') return require('./check-hezar-cup-reference.cjs')({page,room,tap,points,ready,out});
  if(name==='sevens') return require('./check-sevens-reference.cjs')({page,room,tap,points,ready,out});
  if(name==='sevens-manual') return require('./check-sevens-manual.cjs')({page,room,tap,points,ready,out});
  if(name==='sevens-handoff') return require('./check-sevens-handoff.cjs')({page,room,tap,points,ready,out});
  if(name==='club') {
    async function enterClub(first) {
      await page.reload();await ready();
      if(first) await tap('نه، ممنون');
      await points('بازی‌ها');
      await page.evaluate(()=>{window.painted={}});
      await page.mouse.move(160,715);
      await page.mouse.down();
      await page.mouse.move(160,155,{steps:20});
      await page.mouse.up();
      await page.waitForTimeout(700);
      await tap('افراد و تیم‌ها');
      await tap('باشگاه دوستان');
    }
    async function nameDialog(text) {
      await points('ذخیره');
      await page.mouse.click(180,414);
      await page.waitForTimeout(300);
      await page.keyboard.insertText(text);
      await page.waitForTimeout(380);
      await page.keyboard.press('Enter');
      await page.waitForTimeout(360);
      await tap('ذخیره');
    }
    await enterClub(true);
    await tap('ساخت باشگاه');
    await nameDialog('یاران');
    await points('فصل اول');
    await snap('club-home');
    await tap('مدیریت');
    await tap('شروع فصل جدید');
    await nameDialog('زمستان');
    await points('زمستان');
    await enterClub(false);
    await tap('یاران');
    await points('زمستان');
    await points('فصل اول');
    return snap('club-winter');
  }
  if(name==='sudoku') {
    await tap('سودوکو');
    await tap('چهار در چهار');
    await points('یادداشت');
    await snap('sudoku-initial');
    await tap('راهنما');
    await tap('تأیید');
    await points('واگرد');
    await tap('واگرد');
    await points('یادداشت');
    await room();
    await tap('سودوکو');
    await tap('سودوکو • چهار در چهار • ادامه');
    for(let i=0;i<9;i++) {
      await tap('راهنما');
      await tap('تأیید');
    }
    await points('معما حل شد');
    await snap('sudoku-completed');
    await room();
    await tap('سودوکو');
    await points('سودوکو • چهار در چهار • حل شد');
    await tap('چالش');
    await points('یادداشت');
    return snap('sudoku-hard');
  }
  if(name==='family') {
    await tap('اسم فامیل');
    await tap('تمرین فردی');
    await points('حرف تصادفی');
    await tap('ا');
    await points('استپ');
    const [[,y]]=await points('اسم');
    await page.mouse.click(130,y-4);
    await page.waitForTimeout(330);
    await page.keyboard.insertText('امیر');
    await snap('family-input',400);
    await page.keyboard.press('Enter');
    await page.waitForTimeout(450);
    await tap('استپ');
    await points('ثبت نتیجهٔ تمرین');
    await snap('family-judge');
    await tap('ثبت نتیجهٔ تمرین');
    await points('۲۰ امتیاز');
    await room();
    await tap('اسم فامیل');
    await tap('اسم فامیل • تمرین • ادامه');
    await points('۲۰ امتیاز');
    return snap('family-resumed');
  }
  if(name==='shalam') {
    await tap('شروع بازی',2);
    await tap('شروع');
    await points('مزایده • عدد بالاتر یا پاس');
    await snap('auction',900);
    await page.evaluate(()=>{window.painted={};});
    await page.mouse.move(160,750);
    await page.mouse.down();
    await page.mouse.move(160,205,{steps:18});
    await page.mouse.up();
    await points('شلم دوبل');
    await tap('شلم دوبل');
    await points('روی چهار برگ وسط میز بزنید');
    await points('نوبت  •  ۱۲ برگ');
    await snap('kitty');
    const [[x,y]]=await points('برداشتن چهار برگ');
    await page.evaluate(()=>{window.painted={};});
    await page.mouse.click(x,y-50);
    await snap('pickup',110);
    await points('نوبت  •  ۱۶ برگ');
    await points('برای کنار گذاشتن ۴ ورق انتخاب کنید');
    await snap('discard',640);
    await page.evaluate(()=>{window.painted={};});
    await page.mouse.click(x,y-50);
    await page.waitForTimeout(300);
    assert.equal(await page.evaluate(()=>!!window.painted['برداشتن چهار برگ']),false);
    await room();
    await tap('شلم • با ربات • ادامه');
    await points('نوبت  •  ۱۶ برگ');
    await points('برای کنار گذاشتن ۴ ورق انتخاب کنید');
    // Zoom an actual face in the restored fan when available, otherwise a number.
    await page.waitForTimeout(1400);
    const [[,caption]]=await points('برای کنار گذاشتن ۴ ورق انتخاب کنید');
    const card=await page.evaluate(y=>Object.entries(window.painted)
      .filter(([k])=>/^[JQK]$/.test(k))
      .flatMap(([,slots])=>Object.values(slots)).filter(([x,t])=>x>20 && x<360 && t>y+8 && t<y+91)
      .sort((a,b)=>a[1]-b[1])[0],caption);
    await page.mouse.move(card?.[0]??190,card?.[1]??(caption+69));
    await page.mouse.down();
    await page.waitForTimeout(580);
    await page.mouse.up();
    await points('بستن');
    await snap('zoom');
    await tap('بستن');
    // Zoom does not select or play the card. Drag over the fan itself before
    // opening the precise editor. The deal is settled and the board is outside the clip.
    await points('انتخاب ورق');
    const fan=()=>page.screenshot({clip:{x:16,y:Math.round(caption+12),width:358,height:131}});
    for(const hold of [0,525]) {
      const before=await fan();
      await page.mouse.move(36,caption+73);
      await page.mouse.down();
      if(hold) await page.waitForTimeout(hold);
      await page.mouse.move(356,caption+73,{steps:10});
      await page.mouse.up();
      await page.waitForTimeout(450);
      assert.ok(!before.equals(await fan()),hold?'suit drag':'single card drag');
      await points('برای کنار گذاشتن ۴ ورق انتخاب کنید');
    }
    await tap('ورق و میز');
    await tap('چیدن گروهی');
    await points('ثبت چینش');
    // At 390×844 the first three rows of the four-column editor are visible.
    // At most five suit runs after moving one card and then one whole suit.
    const center=i=>[71+(i%4)*82,290+Math.floor(i/4)*131];
    const highlighted=i=>page.evaluate(([x,y])=>{
      const rgba=DH.ctx.getImageData(x-39,y-44,78,88).data;
      let gold=0;
      for(let j=0;j<rgba.length;j+=4)
        if(rgba[j]>246 && Math.abs(rgba[j+1]-188)<7 && Math.abs(rgba[j+2]-52)<7) gold++;
      return gold>62;
    },center(i));
    let pair=-1;
    for(const i of [0,2,4,6,8]) {
      await page.mouse.click(...center(i));
      await page.waitForTimeout(150);
      assert.ok(await highlighted(i),'first card selected');
      await page.mouse.click(...center(i+1));
      await page.waitForTimeout(150);
      if(await highlighted(i+1)) { pair=i; break; }
      await page.mouse.click(...center(i));
    }
    assert.ok(pair>=0,'two same-suit cards selected');
    await tap('به راست');
    await points('ثبت چینش');
    assert.equal(await highlighted(pair),false);
    assert.ok(await highlighted(pair+1) && await highlighted(pair+2),'selection moves together');
    await snap('reorder');
    await tap('ثبت چینش');
    await points('برای کنار گذاشتن ۴ ورق انتخاب کنید');
    console.log('Kitty pickup, reload, zoom and group editor verified');
    return;
  }
  if(name==='nard') return nard();
  if(name==='circle') return circle();
  assert.equal(name,'menfi');

  await tap('شروع بازی',1);
  await points('تعداد دور');
  await snap('menfi-setup');
  const ones=await points('۱',2);
  assert.equal(ones.length,2);
  await page.evaluate(()=>{window.painted={};});
  await page.mouse.click(ones[1][0],ones[1][1]-4);
  await tap('شروع');
  await points('چند دست می‌گیری؟');
  await snap('estimate');
  await tap('۲٫۵');
  const offer=await (await page.waitForFunction(()=>Object.keys(window.painted)
    .find(k=>k.startsWith('تأیید پیشنهاد یار')),null,{timeout:15000})).jsonValue();
  await snap('agreement');
  await tap(offer);
  await points('انتخاب ورق');
  await snap('menfi-start');
  const announcement=await page.evaluate(()=>Object.keys(window.painted));
  assert.ok(announcement.some(k=>k.startsWith('تیم حریف گفته ')));
  assert.ok(announcement.some(k=>k.includes('بازیکن ۲ گفت') && k.includes('بازیکن ۴ گفت')));
  for(const [width,height] of [[844,390],[740,360],[360,740],[390,844]]) {
    await page.evaluate(()=>{window.painted={};});
    await page.setViewportSize({width,height});
    const [[,y]]=await points('انتخاب ورق');
    assert.ok(y+12<height,'confirmation control clipped at '+width);
    await snap('menfi-'+width);
  }
  async function confirmation() {
    return (await page.waitForFunction(() => Object.keys(window.painted)
      .find(k => k.startsWith('تأیید ')), null, {timeout: 5000})).jsonValue();
  }
  let played = 0;
  while (played < 13) {
    const next = await page.waitForFunction(() => Object.keys(window.painted)
      .find(k => k === 'انتخاب ورق' || k === 'دور بعد'), null, {timeout:15000});
    if (await next.jsonValue() === 'دور بعد') break;
    await page.waitForTimeout(350);
    const actionY=await page.evaluate(()=>Object.values(window.painted['انتخاب ورق']).pop()[1]);
    assert.ok(actionY+12<844 && actionY>750,'visible, fixed footer through play '+played);
    const position = await page.evaluate(() => {
      const canvas = document.getElementById('screen');
      const w = canvas.width;
      const data = canvas.getContext('2d').getImageData(0,0,w,canvas.height).data;
      const key = Object.keys(window.painted).find(k => k.startsWith('یک ورق را انتخاب'));
      const label = Object.values(window.painted[key] || {}).pop();
      if (!label) return null;
      // A sloping top edge can disappear under the next (ineligible) card.
      // Choose the leftmost exposed vertical rim inside the hand, away from the action button.
      const rows=[];
      let first=-1;
      for(let y=Math.floor(label[1])+5;y<canvas.height;y++) {
        for(let x=0;x<w;x++) {
          const i=(y*w+x)*4;
          if(data[i]<60 && data[i+1]>195 && data[i+2]>145) {
            if(first<0) first=y;
            rows.push([x,y]);
            break;
          }
        }
        if(first>=0 && y-first>92) break;
      }
      if(rows.length>18) {
        const [x,y]=rows[Math.floor(rows.length*.50)];
        return [x+9,y];
      }
      return null;
    });
    assert.ok(position,'expected a visible playable card');
    await page.evaluate(() => { window.painted = {}; });
    await page.mouse.click(...position);
    await tap(await confirmation());
    played++;
    if(played===1) await snap('menfi-flight',75);
    if(played===4) {
      await points('انتخاب ورق');
      await snap('menfi-play');
      const last=await page.evaluate(()=>Object.keys(window.painted).filter(x=>x.startsWith('مرور ')).pop());
      assert.ok(last);
      await tap(last);
      await points('مرور دست‌های این دور');
      await snap('trick-history');
      await tap('بستن');
      await room();
      await tap('منفی • با ربات • ادامه');
      await points(last);
    }
    console.log('Menfi cards played',played);
  }

  assert.equal(played,13);
  await page.waitForFunction(()=>Object.keys(window.painted).some(s=>s.startsWith('مرور ۱۳ دست')),null,{timeout:15000});
  await snap('menfi-score',1150);
  const score=await page.evaluate(()=>Object.keys(window.painted).filter(k=>k.startsWith('جمع ') && k.includes('از تعهد')));
  assert.ok(score.length>=1);
  console.log('Menfi result',score);
  const end=await page.evaluate(()=>!!window.painted['بازگشت به فهرست']);
  if(end) {
    await tap('بازگشت به فهرست');
    await points('بازی آفلاین');
    await snap('menfi-closed');
    await page.reload();
    await page.waitForFunction(()=>window.DH&&DH.boot&&!document.querySelector('#loading'));
    await tap('تاریخچه');
    await tap('منفی • با ربات • پایان');
    await points('مرور منفی');
    await points('دست ۱ از ۱۳');
    await tap('دست بعد');
    await points('دست ۲ از ۱۳');
    await snap('review');
    await tap('دست قبل');
    await points('دست ۱ از ۱۳');
    console.log('Menfi history replay after reload');
  } else {
    await points('تساوی • ۲ دور اضافه');
    await tap('دور بعد');
    await points('دور ۲  •  بازی آفلاین');
  }

  async function nard() {
    // Reduced motion via the app's persisted general preference, on a fresh disposable origin.
    await page.evaluate(()=>new Promise((resolve,reject)=>{
      const req=indexedDB.open('divan-emtiaz',1);
      req.onerror=()=>reject(req.error);
      req.onsuccess=()=>{
        const tx=req.result.transaction('prefs','readwrite'), kv=tx.objectStore('prefs');
        const current=kv.get('divan_emtiaz_v3');
        current.onsuccess=()=>{
          const o=JSON.parse(current.result||'{}');
          const settings=JSON.parse(o.settings?.[1]||'{}');
          settings.general={...settings.general,animations:false};
          o.settings=['s',JSON.stringify(settings)];
          kv.put(JSON.stringify(o),'divan_emtiaz_v3');
        };
        tx.oncomplete=()=>{req.result.close();resolve();};
        tx.onerror=()=>reject(tx.error);
      };
    }));
    await room();
    await tap('تخته نرد');
    await tap('دو نفره');
    await tap('تاس آغاز');
    let rolls=1,moves=0,games=0;
    await page.evaluate(()=>{window.nardMatch=true});
    while(moves<1900) {
      await page.waitForFunction(()=>Object.keys(window.painted).some(s=>s.includes(' • تاس ')||
        s==='ریختن تاس'||s==='دست بعد'||s.startsWith('قهرمان •')),null,{timeout:8000});
      await page.waitForTimeout(70);
      const labels=await page.evaluate(()=>Object.keys(window.painted));
      const winner=labels.find(s=>s.startsWith('قهرمان •'));
      if(winner) {
        console.log('Nard champion',winner,{rolls,moves,games:games+1});
        assert.ok(moves>=30 && rolls>=15);
        if(out) await page.screenshot({path:require('node:path').join(out,'champion.png')});
        return;
      }
      const legal=labels.filter(s=>s.includes(' • تاس '));
      let key=legal.find(s=>s.includes('خروج'))||legal[0];
      if(labels.includes('دست بعد')){
        games++;
        await tap('دست بعد');
        await tap('تاس آغاز');
        rolls++;
        continue;
      }
      if(!key){key='ریختن تاس';rolls++;} else moves++;
      const [x,y]=await page.evaluate(s=>Object.values(window.painted[s]).pop(),key);
      await page.evaluate(()=>{window.painted={};});
      await page.mouse.click(x+3,y-4);
      if(moves===9 && legal.length) {
        await page.waitForTimeout(550);
        await room();
        await tap('تخته نرد');
        await tap('تخته نرد • دو نفره • ادامه');
        await page.evaluate(()=>{window.nardMatch=true});
      }
      if(moves%25===0 && legal.length) console.log({rolls,moves,games});
    }
    throw Error('Match did not finish');
    }

  async function circle() {
    await tap('جرئت یا حقیقت');
    await tap('افزودن بازیکن');
    await tap('افزودن بازیکن');
    await tap('شروع دورهمی');
    await points('قرعهٔ بازیکن');
    await snap('wheel');
    await tap('قرعهٔ بازیکن');
    await snap('wheel-in-flight',420);
    await snap('wheel-after',1710);
    await tap('جرئت');
    await points('رد کردن');
    await snap('challenge');
    await tap('رد کردن');
    await tap('پایان دورهمی');
    await tap('پایان و نتیجه');
    await points('یک دور دیگر');
  }
};
