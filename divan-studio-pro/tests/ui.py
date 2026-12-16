import os,time
from playwright.sync_api import sync_playwright
from pathlib import Path
out=Path('../work')
with sync_playwright() as pw:
 b=pw.chromium.launch(executable_path=os.environ.get('CH'),args=['--no-sandbox'])
 p=b.new_page(viewport={'width':393,'height':845},accept_downloads=True)
 p.set_default_timeout(12000)
 p.on('pageerror',lambda e: print('ERROR',e,flush=True));p.on('console',lambda m:print(m.type,m.text[:260],flush=True) if m.type in ('error','warning') else None)
 p.goto('http://127.0.0.1:8411/');p.wait_for_timeout(2200)
 def shot(n):p.screenshot(path=out/(n+'.png'))
 def click(k,v=None):
  q='[data-do="'+k+'"]'+('' if v==None else '[data-v="'+v+'"]')
  p.locator(q+':visible').first.click();p.wait_for_timeout(400)
 shot('mobile');print(p.locator('body').inner_text()[:320],flush=True)
 p.set_viewport_size({'width':1400,'height':920});p.wait_for_timeout(480);shot('desktop')
 click('go','new');shot('manual');click('start');shot('editor')
 click('addText');p.fill('#lt','متن آزمایش ۱۲۳');p.wait_for_timeout(700)
 p.set_input_files('#upload',['www/vazir.woff2','www/noto.woff2']);p.wait_for_timeout(1300)
 print('fonts',p.locator('#lfont').inner_text(),flush=True)
 p.select_option('#lfont',index=3);click('save')
 with p.expect_download() as save:
  click('project')
 save.value.save_as(out/'font.divan')
 click('go','projects');p.set_input_files('#upload',out/'font.divan');p.wait_for_timeout(1200)
 click('layer',str(p.locator('#layers .layer').count()-1))
 print('imported',p.input_value('#lt'),p.input_value('#lfont'),flush=True)
 click('export')
 with p.expect_download() as save:click('exportNow')
 save.value.save_as(out/'edited.png')
 click('go','film');click('start');shot('timeline');click('sceneAdd');click('sceneEdit');click('returnScene')
 click('go','home');click('quick');click('pause');p.wait_for_timeout(800);shot('queue')
 p.reload();p.wait_for_timeout(1800);click('pause')
 p.wait_for_function("document.querySelectorAll('#list .card').length>=20",timeout=120000)
 shot('gallery');print('gallery',p.locator('#list .card').count(),flush=True)
 with p.expect_download(timeout=60000) as f:click('zip')
 f.value.save_as(out/'uizip.zip')
 p.context.set_offline(True);p.reload();p.wait_for_timeout(1000);print('offline',p.locator('h1').inner_text(),flush=True)

