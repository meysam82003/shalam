import hashlib,io,zipfile,subprocess,json
from pathlib import Path
from PIL import Image
for z in ['../samples/Divan-20-Posters.zip','../samples/Divan-20-Banners.zip','../work/uizip.zip']:
 with zipfile.ZipFile(z) as f:
  assert not f.testzip() and len(f.namelist())==20
  assert len({hashlib.sha256(f.read(n)).digest() for n in f.namelist()})==20
  sizes={Image.open(io.BytesIO(f.read(n))).size for n in f.namelist()}
  print(z,sizes)
  if 'Banners' in z:assert sizes=={(1080,162)}
  else:assert len(sizes)>=3
i=Image.open('../samples/Divan-4s.gif')
assert i.n_frames==48 and sum((i.seek(n),i.info['duration'])[1] for n in range(i.n_frames))==4000
for duration in [30,90]:
 f='../samples/Divan-%ds.mp4'%duration
 info=json.loads(subprocess.check_output(['ffprobe','-v','error','-show_streams','-of','json',f]))
 v=next(x for x in info['streams'] if x['codec_type']=='video')
 a=next(x for x in info['streams'] if x['codec_type']=='audio')
 assert v['width']==1280 and v['height']==720 and v['codec_name']=='h264' and a['codec_name']=='aac'
 assert float(v['duration'])==duration and abs(float(a['duration'])-duration)<.05
 subprocess.run(['ffmpeg','-v','error','-xerror','-i',f,'-f','null','-'],check=True)
 print(f,'PASS')
for path in ('../work/font.divan','../work/brand.zip'):
 with zipfile.ZipFile(path) as z:assert not z.testzip()
print('PASS')
