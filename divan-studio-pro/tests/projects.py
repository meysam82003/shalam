from pathlib import Path
import base64,os,zipfile,hashlib
from playwright.sync_api import sync_playwright
from PIL import Image
from io import BytesIO
out=Path('../work/editables');out.mkdir(exist_ok=True)
with sync_playwright() as pw:
 b=pw.chromium.launch(executable_path=os.environ.get('CH'),args=['--no-sandbox'])
 p=b.new_page();p.goto('http://127.0.0.1:8411/core.html')
 p.evaluate("""async()=>{await Promise.all([document.fonts.load('900 40px Vazir'),document.fonts.load('600 40px Noto'),E.boot()]); window.previous=[]}""")
 for group in ('Posters','Banners'):
  with zipfile.ZipFile('../samples/Divan-20-'+group+'.zip') as z:
   for i,n in enumerate(z.namelist()):
    meta=p.evaluate("""async ([i,group])=>{let isP=group==='Posters'
    let {p,out,sig}=await E.batchItem({...E.defaults,kind:isP?'پوستر':'بنر'},i,isP?12168:25261,previous);previous.push(sig)
    return [(await E.readData(await E.pack(p))).split(',')[1],await E.uid(out)]
    }""",[i,group])
    assert meta[1][1:]==hashlib.sha256(z.read(n)).hexdigest(),n
    (out/(group+'-'+n[:-4]+'.divan')).write_bytes(base64.b64decode(meta[0]))
  print(group,20,'matched',flush=True)
 bg=Path('../work/patterns');bg.mkdir(exist_ok=True)
 for i in range(120):
  data=p.evaluate("""async i=>{let c=E.canvas(720,900);E.backdrop(c.getContext('2d'),{pal:Math.floor(i/24)*3+i%3,style:i%24,seed:i*911+1});return c.toDataURL('image/webp',.94).split(',')[1]}""",i)
  (bg/('Pattern-%03d.webp'%(i+1))).write_bytes(base64.b64decode(data))
 print('patterns',120,flush=True)
