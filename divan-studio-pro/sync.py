"""Download a pinned, version-checked media archive without changing app data."""
import argparse,io,zipfile,hashlib,urllib.request,re,json
from pathlib import Path
COMMIT="1a6992db6aba81555627411975c02fcffd522d9c"
p=argparse.ArgumentParser()
p.add_argument('--commit',default=COMMIT)
p.add_argument('--archive',type=Path)
p.add_argument('--output',type=Path,default=Path('Divan-5620-resources.zip'))
args=p.parse_args()
assert re.fullmatch('[a-f0-9]{40}',args.commit)
if args.archive:
 raw=args.archive.read_bytes()
else:
 with urllib.request.urlopen('https://codeload.github.com/meysam82003/shalam/zip/'+args.commit,timeout=100) as response:
  raw=response.read(160000001)
if len(raw)>160000000: raise ValueError('Unexpected archive size')
with zipfile.ZipFile(io.BytesIO(raw)) as z:
 if z.comment.decode()!=args.commit: raise ValueError('Commit mismatch')
 prefix=z.namelist()[0].split('/')[0]+'/'
 gradle=z.read(prefix+'app/build.gradle').decode()
 if "versionName '5.6.20'" not in gradle or not re.search(r'versionCode\s+47\b',gradle): raise ValueError('Only 5.6.20 (47) is permitted')
 items={}; known=Path(__file__).parent/'www'/'art'
 for f in z.infolist():
  if not f.filename.startswith(prefix):continue
  name=f.filename[len(prefix):]
  if not re.fullmatch(r'(?:app/src/main/(?:assets/(?:fonts|game-logos|avatars)|res/(?:mipmap-xxxhdpi|drawable-nodpi))|site/site-assets/img/platforms)/[a-zA-Z0-9_-]+\.(?:png|webp|jpg|ttf)',name):continue
  if f.file_size>8000000:raise ValueError(name)
  data=z.read(f)
  if '/avatars/' in name or '/game-logos/' in name:
   if data!=(known/Path(name).name).read_bytes():raise ValueError('Changed original requires manual review: '+name)
  items[name]=data
 if len([k for k in items if 'game-logos' in k])!=7 or len([k for k in items if 'avatars' in k])!=74:raise ValueError('Missing originals')
 with zipfile.ZipFile(args.output,'x',zipfile.ZIP_DEFLATED) as out:
  for k,v in items.items():out.writestr(k,v)
 args.output.with_suffix('.sha256').write_text(''.join(hashlib.sha256(v).hexdigest()+'  '+k+'\n' for k,v in items.items()))
 print('Verified 5.6.20 (47) •',len(items),'resources. No files replaced.')
