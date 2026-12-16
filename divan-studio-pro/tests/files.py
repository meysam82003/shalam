from playwright.sync_api import sync_playwright
import zipfile,os
from pathlib import Path
w=Path('../work')
with zipfile.ZipFile(w/'inputs.zip','w') as z:
 for f in ['noto.woff2','vazir.woff2','art/01_taj_al_dowleh.webp','art/divan.png']:z.write('www/'+f,f)
 z.writestr('b.bin',b'hello')
with sync_playwright() as pw:
 b=pw.chromium.launch(executable_path=os.environ.get('CH'),args=['--no-sandbox'])
 p=b.new_page(viewport={'width':393,'height':845})
 p.on('pageerror',lambda e: print('ERROR',e,flush=True));p.on('console',lambda m:print(m.type,m.text[:260],flush=True) if m.type in ('error','warning') else None)
 p.goto('http://127.0.0.1:8411/');p.wait_for_selector('h1')
 p.set_input_files('#upload',[w/'inputs.zip','www/art/divan.png','../samples/Divan-4s.gif','../samples/Divan-30s.mp4'])
 p.wait_for_selector('#assets');print(p.locator('#toast').inner_text(),p.locator('#assets').inner_text(),flush=True)
 assert p.locator('#assets .card').count()==7
 p.locator('[data-do=go][data-v=new]:visible').first.click();p.locator('[data-do=blank]').click()
 p.locator('[data-do=choose]').click();p.locator('#query').fill('4s.gif');p.locator('#assets .card').first.click()
 p.wait_for_timeout(1200);p.screenshot(path=w/'gifMobile.png')
 p.locator('[data-do=addText]').click();p.fill('#lt','امتیازهای من\nفونت فارسی');p.select_option('#lfont',index=3)
 p.locator('[data-do=save]').click();p.wait_for_timeout(1200);p.reload();p.wait_for_selector('h1');p.locator('#recent .card').first.click();p.locator('[data-do=edit]').click()
 p.locator('#layers .layer button').first.click();print(p.input_value('#lt'),flush=True)
 for fmt in ['jpg','webp','svg','pdf']:
  p.locator('[data-do=export]').click();p.select_option('#exportfmt',fmt)
  with p.expect_download() as save:p.locator('[data-do=exportNow]').click()
  save.value.save_as(w/('test.'+fmt))
 p.locator('[data-do=go][data-v=more]:visible').first.click();p.locator('main [data-v=ai]').click()
 with p.expect_download() as save:p.locator('[data-do=kit]').click()
 save.value.save_as(w/'brand.zip')
