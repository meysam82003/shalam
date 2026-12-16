// Run against a new disposable Chromium context only. No account or production endpoints.
// The holder supplies a local origin with an installed offline worker.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');

module.exports = async function checkCourtPalettes(page, ready, output) {
  const source = fs.readFileSync(path.join(__dirname,
    '../app/src/main/java/com/meysam/divanemtiaz/RoyalTheme.kt'), 'utf8');
  const palettes = Array.from(source.matchAll(/palette\("([a-z0-9_]+)","[^"]+","[^"]+",\w+,"\w+","\w+","(\w+)"/g),
    ([,id,ink]) => ({id,ink: '#' + ink.toLowerCase()}));
  assert.equal(palettes.length,24);
  assert.equal(await page.evaluate(()=>navigator.onLine),false);
  assert.equal(new URL(page.url()).hostname,'127.0.0.1');
  await page.addInitScript(() => {
    const fill = CanvasRenderingContext2D.prototype.fillText;
    window.labels = {};
    CanvasRenderingContext2D.prototype.fillText = function (s,x,y,...args) {
      if (this.canvas.id==='screen') {
        const p=new DOMPoint(x,y).matrixTransform(this.getTransform());
        if(p.y>0 && p.y<innerHeight && p.x>=0 && p.x<innerWidth) {
          const items=window.labels[String(s).trim()] ||= {};
          items[Math.round(p.y)]=[p.x,p.y,this.fillStyle];
        }
      }
      return fill.call(this,s,x,y,...args);
    };
  });
  async function locate(s) {
    await page.waitForFunction(s => window.labels[s],s,{timeout:10000})
      .catch(async e=> {throw Error(s+' missing '+await page.evaluate(()=>Object.keys(window.labels))+' '+e);});
    await page.waitForTimeout(480);
    return page.evaluate(s=>Object.values(window.labels[s]).sort((a,b)=>a[1]-b[1]),s);
  }
  async function tap(s) {
    const [[x,y]]=await locate(s);
    await page.evaluate(()=>{ window.labels={}; });
    await page.mouse.click(x+3,y-4);
  }
  const seen=new Set();
  for(const {id,ink} of palettes) {
    await page.evaluate(id=>new Promise((resolve,reject)=>{
      const req=indexedDB.open('divan-emtiaz',1);
      req.onerror=()=>reject(req.error);
      req.onsuccess=()=>{
        const tx=req.result.transaction('prefs','readwrite'), prefs=tx.objectStore('prefs');
        const general={theme:id,paletteGeometry:'emerald',animations:false};
        const features={teams:{mode:'pro'},themes:{mode:'free',palette_count:24,items:[]}};
        prefs.put(JSON.stringify({asked:['b',true],offers:['b',false]}),'divan_notices');
        prefs.put(JSON.stringify({config:['s',JSON.stringify({features})]}),'divan_pro');
        prefs.put(JSON.stringify({schema:['s','3'],settings:['s',JSON.stringify({general})]}),'divan_emtiaz_v3');
        prefs.delete('divan_tables_v1');
        tx.oncomplete=()=>{req.result.close();resolve();};
        tx.onerror=()=>reject(tx.error);
      };
    }),id);
    await page.reload();
    await ready();
    await tap('بازی‌ها');
    const title=await locate('بازی آفلاین');
    assert.equal(title.at(-1)[2],ink,id+' must not silently fall back to a different theme');
    await tap('شروع بازی');
    await tap('شروع');
    await locate('حکم پیک');
    await locate('نوبت  •  ۱۳ برگ');
    await locate('انتخاب ورق');
    assert.equal(await page.locator('#crash.on').count(),0);
    if(output) await page.screenshot({path:path.join(output,'court-'+id+'.png')});
    seen.add(id);
    console.log('Hokm',id,ink);
  }
  assert.equal(seen.size,24);
};
