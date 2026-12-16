from PIL import Image
from zipfile import ZipFile
from io import BytesIO
import zxingcpp
for group in ('Posters','Banners'):
 with ZipFile('../samples/Divan-20-'+group+'.zip') as z:
  good=0
  for n in z.namelist():
   i=Image.open(BytesIO(z.read(n))).convert('RGB')
   codes=zxingcpp.read_barcodes(i,formats=zxingcpp.BarcodeFormat.QRCode)
   if any(x.text=='https://divan-emtiaz.ir/download.html' for x in codes):good+=1
   else:print('Not decoded',n)
  print(group,good,'of',len(z.namelist()))
