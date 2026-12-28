// Exercise the real TeaVM canvas with the service worker in control and networking disabled.
// Read painted labels rather than reaching into the Kotlin game models.
const assert = require('assert/strict');
const androidRoomsNotice = 'دیوان کانکت ویژهٔ اپ اندروید است';

module.exports = async function checkOfflineGames(page, ready, reference, output) {
  await page.addInitScript(() => {
    const original = CanvasRenderingContext2D.prototype.fillText;
    window.painted = {};
    CanvasRenderingContext2D.prototype.fillText = function (text, x, y, ...rest) {
      if (this.canvas.id === 'screen') {
        const p = new DOMPoint(x, y).matrixTransform(this.getTransform());
        if (p.y > 0 && p.y < innerHeight && p.x >= 0 && p.x < innerWidth) {
          const key = String(text).trim();
          // Pointer-down can repaint the old list before the move lands. Keep only the current board frame.
          if (key === 'تخته نرد' && window.nardMatch) window.painted = {};
          // Animations may redraw the previous player's hand between mouse down
          // and mouse up. Check every frame showing the handoff, starting at its header.
          if (window.watchHandoff && key === 'منفی') window.menfiFrame = [];
          if (window.watchHandoff && window.menfiFrame) {
            window.menfiFrame.push(key);
            if (window.menfiFrame.includes('آماده‌ام • نمایش ورق‌های من') &&
                window.menfiFrame.some(k => k.startsWith('یارت گفته') || k === 'ورق و میز' || /^(?:[2-9]|10|[JQKA])$/.test(k))) {
              window.exposedAtHandoff = true;
            }
          }
          const entry = window.painted[key] ||= {};
          const id = Math.round(p.y) + ',' + Math.round(p.x);
          delete entry[id];
          entry[id] = [p.x, p.y];
        }
      }
      return original.call(this, text, x, y, ...rest);
    };
  });

  async function points(label, count = 1) {
    await page.waitForFunction(key => window.painted[key], label, {timeout: 10000})
      .catch(async e => { throw Error(label + ' missing. Painted ' + await page.evaluate(() => Object.keys(window.painted)) + ' ' + e); });
    await page.waitForTimeout(360); // settle the page slide before measuring the hit area
    return page.evaluate(([key, n]) => Object.values(window.painted[key]).slice(-n)
      .sort((a,b) => a[1]-b[1] || a[0]-b[0]), [label, count]);
  }
  async function tap(label, index = 0) {
    const [x,y] = (await points(label, label === 'شروع بازی' ? 3 : 1))[index];
    await page.evaluate(() => { window.painted = {}; });
    await page.mouse.click(x + 4, y - 4);
  }
  async function room(first = false) {
    await page.reload();
    await ready();
    if (first) {
      await tap('نه، ممنون');
      await tap('ثبت امتیاز');
      await points('داوری بازی حضوری');
      await points('داوری حکم');
      await page.reload();
      await ready();
    }
    await tap('بازی‌ها');
    await points('میز ورق');
  }
  if (reference === 'connect') {
    await room(true);
    for (const [label, localAction, index] of [
      ['اسم فامیل', 'تمرین فردی'],
      ['شروع بازی', 'شروع', 0],
      ['شروع بازی', 'شروع', 1],
      ['شروع بازی', 'شروع', 2],
    ]) {
      await tap(label, index);
      await points(androidRoomsNotice);
      await points(localAction);
      await room();
    }
    return;
  }
  if (reference) {
    if(reference!=='club') await room(true);
    return require('./check-reference-5621.cjs')(reference,{page,room,tap,points,ready,out:output});
  }
  // Current home opens a per-game choice rather than two separate catalogs.
  if(process.env.DIVAN_ARCHIVED_CATALOG!=='1'){
    for(const name of ['شلم','منفی','هزارتایی','دو لو گشنیز','حکم']){
      await page.reload();
      await ready();
      await points(name);
      if(await page.evaluate(()=>!!window.painted['نه، ممنون'])) await tap('نه، ممنون');
      await tap(name);
      await points('داوری و ثبت امتیاز');
      await tap('بازی');
      await points(androidRoomsNotice);
      await page.screenshot({path:require('node:path').join(output,name+'.png')});
    }
    await page.reload();
    await ready();
    await tap('حکم');
    await tap('داوری و ثبت امتیاز');
    await tap('چیدمان و انتخاب حاکم');
    await points('تأیید و شروع داوری');
    return;
  }
  await room(true);
  await tap('اسم فامیل');
  await points(androidRoomsNotice);
  await points('تمرین فردی');
  await points('بازی کاغذی');
  await room();
  await tap('دوز');
  await points(androidRoomsNotice);
  await tap('دو نفر روی یک گوشی');
  await points('نوبت دایره');
  await page.waitForTimeout(500);
  // Keep the nine original hit points. Repainting an old frame during transition
  // can leave stale dots at the positions of already occupied cells.
  const cells = await points('·',9);
  assert.equal(cells.length,9);
  async function place(i) {
    await page.waitForTimeout(350);
    await page.evaluate(() => { window.painted = {}; });
    await page.mouse.click(cells[i][0]+4,cells[i][1]-4);
  }
  await place(0);
  await points('نوبت ضربدر');
  await points('●');
  await room();
  await tap('دوز');
  await tap('ادامه • دو نفر روی یک گوشی');
  await points('نوبت ضربدر');
  await points('●');
  // Continue the saved match. Take two cells in row two and complete row one.
  for (const [index, next] of [[3,'نوبت دایره'], [1,'نوبت ضربدر'], [4,'نوبت دایره'], [2,'دایره برنده شد']]) {
    await place(index);
    await points(next);
  }
  await points('بازی دوباره');
  await room();
  for (const board of ['چهار در خط','اتللو']) {
    await tap(board);
    await tap('بازی با ربات');
    await points('نوبت دایره');
    await tap('·');
    await points('نوبت ضربدر');
    await points('نوبت دایره');
    await points('×');
    await points('●');
    await room();
  }
  await tap('جرئت یا حقیقت');
  await tap('شروع دورهمی');
  await tap('حقیقت');
  await tap('رد کردن');
  await points('کدام را انتخاب می‌کنی؟');
  await tap('قرعهٔ بازیکن');
  await page.waitForTimeout(2500);
  await points('بازیکن ۲');
  await tap('جرئت');
  await points('رد کردن');
  const beforeResume = await page.evaluate(()=>Object.keys(window.painted)
    .filter(s=>s.length>16 && !s.includes('رد کردن کارت') && !s.includes('انتخاب می‌کنی')));
  assert.ok(beforeResume.length>0,'expected a visible challenge');
  await page.waitForTimeout(500);
  await room();
  await tap('جرئت یا حقیقت');
  await tap('ادامهٔ دورهمی');
  await points('رد کردن');
  assert.ok(await page.evaluate(cards=>cards.some(c=>window.painted[c]),beforeResume),
    'same challenge restored');
  await tap('رد کردن');
  await points('۲ کارت بازی شد');
  await room();
  await tap('شروع بازی', 2);
  await points(androidRoomsNotice);
  await tap('شروع');
  await points('مزایده • عدد بالاتر یا پاس');
  await points('پاس');
  await room();
  await tap('شروع بازی', 0);
  await points(androidRoomsNotice);
  await points('حاکم اول');
  await tap('انتخاب حاکم');
  await tap('شروع');
  await points('خال حکم را انتخاب کنید');
  await points('نوبت  •  ۵ برگ');
  await tap('♠');
  await points('یک ورق را انتخاب و تأیید کنید');
  await points('نوبت  •  ۱۳ برگ');
  await tap('ورق و میز');
  await tap('کلاسیک');
  await tap('سریع');
  await tap('ذخیره');
  await tap('چینش خال');
  await points('چینش عددی');
  // Before the first trick every card is legal. Locate the top-left rank by
  // its rendered position so the test does not depend on shuffle order.
  const [x,y] = await page.evaluate(() => Object.entries(window.painted)
    .filter(([label]) => /^(?:[2-9]|10|[JQKA])$/.test(label))
    .flatMap(([,positions]) => Object.values(positions))
    .sort((a,b) => a[1]-b[1] || a[0]-b[0])[0]);
  async function firstCard() {
    await page.evaluate(() => { window.painted = {}; });
    await page.mouse.click(x+10,y+12);
  }
  async function confirmation() {
    return (await page.waitForFunction(() => Object.keys(window.painted)
      .find(k => k.startsWith('تأیید ')), null, {timeout: 5000})).jsonValue();
  }
  await firstCard();
  const selected = await confirmation();
  await firstCard();
  await points('انتخاب ورق');
  await firstCard();
  assert.equal(await confirmation(),selected);
  await tap(selected);
  await points('دست قبل');
  await points('نوبت  •  ۱۲ برگ');
  // Finish the deal through the rendered UI. Only click a visible turquoise
  // border below the instruction, never read a hidden hand or call the engine.
  let played = 1;
  while (played < 13) {
    const next = await page.waitForFunction(() => Object.keys(window.painted)
      .find(k => k === 'انتخاب ورق' || k === 'دور بعد'), null, {timeout:15000});
    if (await next.jsonValue() === 'دور بعد') break;
    await page.waitForTimeout(350);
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
  }
  await points('دور بعد');
  assert.ok(played >= 7 && played <= 13);
  await points('دست ۷');
  await tap('دور بعد');
  await points('دور ۲  •  بازی آفلاین');
  await points('دست ۰');
  await room();
  await tap('شروع بازی', 1);
  await points(androidRoomsNotice);
  await points('توافق دوطرفه');
  await page.evaluate(() => { window.painted = {}; });
  await page.mouse.move(190, 500);
  await page.mouse.wheel(0, 320);
  await tap('تنظیمات توافق');
  await points('بستن تنظیمات');
  await tap('شروع');
  await points('چند دست می‌گیری؟');
  await points('شاید ۱');
  assert.equal(await page.evaluate(() => !!window.painted['۰٫۵']),false);
  await room();
  await points('ادامهٔ بازی');
  await tap('منفی • با ربات • ادامه');
  await points('چند دست می‌گیری؟');
  // Pass a single phone to the opposite seat. An estimate correction must
  // invalidate the outstanding offer before either teammate can commit.
  await room();
  await tap('شروع بازی',1);
  const seats = await points('ربات',3);
  assert.equal(seats.length,3);
  await page.evaluate(() => { window.painted = {}; });
  await page.mouse.click(seats[1][0]+4,seats[1][1]-4);
  await tap('شروع');
  const reveal = 'آماده‌ام • نمایش ورق‌های من';
  await page.evaluate(() => { window.watchHandoff=true; });
  await tap(reveal);
  await tap('۲٫۵');
  await points(reveal);
  assert.ok(await page.evaluate(label => window.menfiFrame.includes(label),reveal));
  assert.equal(await page.evaluate(() => !!window.exposedAtHandoff),false);
  await tap(reveal);
  await points('یارت گفته ۲٫۵ دست. تو چند دست می‌گیری؟');
  await tap('۲');
  await points('تعهد خودکار ۴  •  رو به پایین');
  await tap('۷');
  await tap(reveal);
  await points('تأیید پیشنهاد یار • ۷');
  await tap('اصلاح تخمین خودم');
  await tap('۳٫۵');
  await points('تعهد خودکار ۵  •  رو به پایین');
  assert.equal(await page.evaluate(() => !!window.painted['تأیید پیشنهاد یار • ۷']),false);
  await tap('۶');
  await tap(reveal);
  await tap('تأیید پیشنهاد یار • ۶');
  await points('دست ۰ از ۶');
  await points(reveal);
  assert.equal(await page.evaluate(() => !!window.exposedAtHandoff),false);
  // Pick legal moves from the painted Persian captions, then resume the same roll.
  await room();
  await tap('تخته نرد');
  await points(androidRoomsNotice);
  await tap('دو نفره');
  await points('پیپ ۱۶۷ • بار ۰');
  await tap('تاس آغاز');
  async function legalNard() {
    await page.waitForFunction(() => Object.keys(window.painted).some(s => s.includes(' • تاس ')),null,{timeout:10000});
    await page.waitForTimeout(550);
    return page.evaluate(() => Object.keys(window.painted).filter(s => s.includes(' • تاس ')).sort());
  }
  const firstRoll = await legalNard();
  assert.ok(firstRoll.length > 1);
  await room();
  await tap('تخته نرد');
  await tap('تخته نرد • دو نفره • ادامه');
  assert.deepEqual(await legalNard(),firstRoll);
  await tap(firstRoll[0]);
  const remaining = await legalNard();
  await tap(remaining[0]);
  await points('ریختن تاس');
  await room();
  await tap('تخته نرد');
  await tap('داوری تختهٔ واقعی');
  await points('برد سفید');
  await tap('مارس اکبر');
  await tap('تأیید');
  await page.waitForFunction(() => Object.keys(window.painted).some(s=>s.startsWith('قهرمان •') && s.includes('۳ امتیاز')),null,{timeout:10000});
  // Build a playable grid offline, reload partway through, then finish from its snapshot.
  async function openBuilder() {
    await page.reload();
    await ready();
    assert.equal(await page.evaluate(() => fetch('/network-probe.php', {cache:'no-store'}).then(()=>true,()=>false)), false);
    await tap('بازی‌ساز');
  }
  await openBuilder();
  await tap('بازی تازه');
  await tap('بازی خانه‌ها');
  await points('اجرای آزمایشی');
  await tap('ذخیرهٔ بازی');
  await tap('بازی کن');
  await tap('شروع مسابقه');
  await points('نوبت بازیکن ۱');
  const grid = await points('·',9);
  assert.equal(grid.length,9);
  async function customMove(n, expected) {
    await page.evaluate(() => { window.painted = {}; });
    await page.mouse.click(grid[n][0]+3,grid[n][1]-4);
    await points(expected);
  }
  await customMove(0,'نوبت بازیکن ۲');
  await openBuilder();
  await tap('بازی خانه‌ها • ادامه');
  await points('نوبت بازیکن ۲');
  await points('●');
  for (const [i,label] of [[3,'نوبت بازیکن ۱'], [1,'نوبت بازیکن ۲'], [4,'نوبت بازیکن ۱'], [2,'قهرمان مسابقه']])
    await customMove(i,label);
  await tap('برگشت حرکت');
  await points('نوبت بازیکن ۱');
  await customMove(2,'قهرمان مسابقه');
  await openBuilder();
  await tap('بازی خانه‌ها • نتیجه');
  await points('قهرمان مسابقه');
  await page.reload();
  await ready();
  await tap('جست‌وجوی بازی');
  await points('محبوب‌ها');
  // The top chip and every board row subtitle share this label.
  await points('فکری');
  const [categoryX, categoryY] = await page.evaluate(() => {
    const labels = Object.values(window.painted['فکری']);
    const top = Math.min(...labels.map(([, y]) => y));
    return labels.filter(([, y]) => y <= top + 4).at(-1);
  });
  await page.evaluate(() => { window.painted = {}; });
  await page.mouse.click(categoryX + 4, categoryY - 4);
  await tap('اتللو');
  await points('بازی با ربات');
  assert.equal(await page.locator('#crash.on').count(),0);
};
