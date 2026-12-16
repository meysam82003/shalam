import {jsPDF} from 'jspdf'
import {canvas,blob,render,qrOK,signature,similar,generate} from './engine'
import {get,put,all,tick} from './storage'
import {frame,encode} from './motion'
import {zipSync,strToU8} from 'fflate'
export async function thumbnail(p){
 let k=Math.min(1,520/Math.max(p.w,p.h)),c=canvas(p.w*k,p.h*k)
 if(p.clips)await frame(p,c,.85);else await render(p,c)
 return blob(c,'jpg',.87)
}
export async function record(p,out,fmt,sig='',isTemplate=false){
 let preview=await thumbnail(p)
 await put('scenes',p.id,p);await put('thumb',p.id,preview)
 if(out)await put('output',p.id,out)
 let meta={id:p.id,name:p.name,w:p.w,h:p.h,movie:!!p.clips,fmt,sig,isTemplate,created:Date.now()}
 await put('info',p.id,meta);return meta
}
export function printPdf(c,bleed=3){
 let w=c.width*25.4/300,h=c.height*25.4/300,b=bleed
 let pdf=new jsPDF({orientation:w>=h?'l':'p',unit:'mm',format:[w+b*2,h+b*2],compress:true})
 let img=c.toDataURL('image/jpeg',.98)
 pdf.addImage(img,'JPEG',0,0,w+b*2,h+b*2,'A')
 pdf.addImage(img,'JPEG',b,b,w,h,'A')
 let page=pdf.internal.getCurrentPageInfo().pageContext,pt=72/25.4
 page.trimBox={bottomLeftX:b*pt,bottomLeftY:b*pt,topRightX:(w+b)*pt,topRightY:(h+b)*pt}
 page.bleedBox={bottomLeftX:0,bottomLeftY:0,topRightX:(w+2*b)*pt,topRightY:(h+2*b)*pt}
 return pdf.output('blob')
}
export async function svg(p){
 let parts=['<svg xmlns="http://www.w3.org/2000/svg" width="'+p.w+'" height="'+p.h+'" viewBox="0 0 '+p.w+' '+p.h+'">']
 let c=(await render({...p,layers:[]})).canvas
 const png=()=>parts.push('<image width="'+p.w+'" height="'+p.h+'" href="'+c.toDataURL()+'"/>')
 png()
 for(let l of p.layers){
 if(l.hidden)continue
 if(['rect','circle'].includes(l.type)&&!l.end&&!l.shadow&&!l.stroke){
 let x=l.x*p.w,y=l.y*p.h,w=l.w*p.w,h=l.h*p.h,X=x+w/2,Y=y+h/2
 let fill=/^#[0-9a-f]{6}$/i.test(l.color)?l.color:'#888888'
 parts.push('<'+(l.type==='rect'?'rect x="'+x+'" y="'+y+'" width="'+w+'" height="'+h+'" rx="'+Math.min(w,h)*(l.radius||0)/100:'ellipse cx="'+X+'" cy="'+Y+'" rx="'+w/2+'" ry="'+h/2)+'" fill="'+fill+'" opacity="'+(+l.alpha)+'" transform="rotate('+(+l.angle)+' '+X+' '+Y+')"/>')
 }else{await render({...p,layers:[l]},c,null,true);png()}
 }
 return new Blob([...parts,'</svg>'],{type:'image/svg+xml'})
}
export async function exportFile(p,fmt,progress,bleed=3){
 if(p.clips)return encode(p,fmt,progress)
 if(fmt==='svg')return svg(p)
 let {canvas:c}=await render(p)
 return fmt==='pdf'?printPdf(c,bleed):blob(c,fmt)
}
export async function batchItem(o,i,seed,previous=[]){
 for(let attempt=0;attempt<15;attempt++){
 let p=generate(o,i,seed,attempt),{canvas:c,issues}=await render(p),sig=signature(c)
 if(issues.some(t=>t.includes('بیرون')))continue
 if(o.unique&&previous.some(a=>a&&similar(sig,a)))continue
 if(!qrOK(p,c)){if(attempt===3)throw Error('کد در این ابعاد خوانا نیست. ابعاد را بیشتر یا کد را خاموش کن.');continue}
 let out=o.fmt==='pdf'?printPdf(c):await blob(c,o.fmt)
 if(!out.size)throw Error('فایل خالی')
 return {p,out,sig}
 }
 throw Error('طرح کافی با این محدودیت‌ها پیدا نشد. یک قفل را بردار یا ابعاد را تغییر بده.')
}
// STORE mode lets the browser splice file blobs without doubling their size in RAM.
const crcTable=Uint32Array.from({length:256},(_,i)=>{let c=i;for(let j=0;j<8;j++)c=c&1?(c>>>1)^0xedb88320:c>>>1;return c})
async function checksum(b){let c=-1;for(let i=0;i<b.size;i+=262144){let a=new Uint8Array(await b.slice(i,i+262144).arrayBuffer());for(let n=0;n<a.length;n++)c=(c>>>8)^crcTable[(c^a[n])&255]}return (c^-1)>>>0}
function binary(...vals){let parts=[];for(let v of vals){let x=Array.isArray(v)?v[0]:v,n=Array.isArray(v)?4:2;for(let i=0;i<n;i++)parts.push(x>>>(i*8)&255)}return Uint8Array.from(parts)}
export async function bundle(items,progress=()=>{}){
 let data=[],entries=[],n=0,total=0,dir=0
 for(let item of items){
 let b=await get('output',item.id);if(!b)continue
 if(total+b.size>3900000000)throw Error('بسته را به چند بخش کمتر از ۳٫۹ گیگابایت تقسیم کن')
 let name=strToU8('Divan-'+String(++n).padStart(3,'0')+'-'+item.w+'x'+item.h+'.'+item.fmt)
 let fields=binary(20,0,0,0,0x5D8F,[await checksum(b)],[b.size],[b.size],name.length,0)
 data.push(binary([0x04034b50]),fields,name,b)
 entries.push(binary([0x02014b50],20),fields,binary(0,0,0,[0],[total]),name)
 total+=30+name.length+b.size;dir+=46+name.length;progress(n/items.length);await tick()
 }
 if(!n)throw Error('خروجی ذخیره نشده است')
 return new Blob([...data,...entries,binary([0x06054b50],0,0,n,n,[dir],[total],0)],{type:'application/zip'})
}
