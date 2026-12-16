from playwright.sync_api import sync_playwright
from pathlib import Path
import os
with sync_playwright() as pw:
 b=pw.chromium.launch(executable_path=os.environ.get('CH'),args=['--no-sandbox'])
 c=b.new_context(offline=True)
 p=c.new_page();p.set_default_timeout(12000)
 p.on('pageerror',lambda e: print(e,flush=True));p.on('console',lambda m:print(m.type,m.text[:180],flush=True) if m.type=='error' else None)
 p.goto(Path('build/Divan-Studio-Offline.html').resolve().as_uri())
 p.wait_for_selector('h1');p.wait_for_timeout(1200)
 print(p.locator('h1').inner_text(),flush=True)
 p.locator('[data-do=go][data-v=auto]:visible').first.click()
 p.locator('#count').fill('1');p.locator('[data-do=start]').click()
 p.wait_for_selector('#list .card')
 p.locator('#list .card').first.click()
 with p.expect_download() as save:p.locator('[data-do=download]').click()
 save.value.save_as('../work/portable.png')
 print('offline desktop PASS',flush=True)
