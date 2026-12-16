import {unzipSync,zipSync,strToU8,strFromU8} from 'fflate'
import {files} from './catalog'
let db,fonts=new Map()
export const personal=new Map()
export const tick=(ms=0)=>new Promise(r=>setTimeout(r,ms))
export const readData=b=>new Promise((res,rej)=>{let r=new FileReader();r.onload=()=>res(r.result);r.onerror=rej;r.readAsDataURL(b)})
export async function boot(){
 db=await new Promise((ok,bad)=>{let r=indexedDB.open('divan-studio',1);r.onupgradeneeded=()=>['media','info','scenes','thumb','output','prefs'].forEach(k=>r.result.createObjectStore(k));r.onsuccess=()=>ok(r.result);r.onerror=()=>bad(r.error)})
 for(let k of await keys('media')){let m=await get('media',k);personal.set(m.id,m);if(m.kind==='font')try{await installFont(m)}catch{}}
}
function tx(store,op,key,value){return new Promise((ok,no)=>{const t=db.transaction(store,['put','delete'].includes(op)?'readwrite':'readonly'),s=t.objectStore(store)
 let r=op==='put'?s.put(value,key):op==='getAllKeys'||op==='getAll'?s[op]():s[op](key)
 t.oncomplete=()=>ok(r.result);t.onabort=()=>no(t.error||Error('فضای ذخیره‌سازی کافی نیست'))})}
export const put=(s,k,v)=>tx(s,'put',k,v),get=(s,k)=>tx(s,'get',k),keys=s=>tx(s,'getAllKeys'),all=s=>tx(s,'getAll'),del=(s,k)=>tx(s,'delete',k)
export const uid=async b=>'m'+[...new Uint8Array(await crypto.subtle.digest('SHA-256',await b.arrayBuffer()))].map(x=>x.toString(16).padStart(2,'0')).join('')
async function installFont(m){let f=await new FontFace(m.id,await m.blob.arrayBuffer()).load();document.fonts.add(f);fonts.set(m.id,f)}
export async function removeMedia(k){personal.delete(k);if(fonts.has(k))document.fonts.delete(fonts.get(k));await del('media',k)}
const types={png:'image/png',jpg:'image/jpeg',jpeg:'image/jpeg',webp:'image/webp',gif:'image/gif',avif:'image/avif',mp4:'video/mp4',webm:'video/webm',mov:'video/quicktime',mp3:'audio/mpeg',ogg:'audio/ogg',wav:'audio/wav',m4a:'audio/mp4',aac:'audio/aac',ttf:'font/ttf',otf:'font/otf',woff:'font/woff',woff2:'font/woff2'}
export async function ingest(file,name=file.name){
 if(file.size>128*1024*1024)throw Error('سقف هر فایل ۱۲۸ مگابایت است')
 const ext=name.split('.').pop().toLowerCase(),mime=types[ext]||'application/octet-stream'
 let blob=file.slice(0,file.size,mime),kind=mime.split('/')[0],id=await uid(blob)
 if(personal.has(id))return null
 const m={id,blob,kind,name:name.split('/').pop().slice(-130)}
 if(kind==='font')try{await installFont(m)}catch{m.kind='application'}
 if(kind==='image'){try{let u=URL.createObjectURL(blob),im=new Image();im.src=u;await im.decode();URL.revokeObjectURL(u);if(im.width*im.height>20000000)throw Error();let c=document.createElement('canvas');c.width=c.height=20;let ctx=c.getContext('2d');ctx.drawImage(im,0,0,20,20);let pixels=ctx.getImageData(0,0,20,20).data,freq={}
 for(let i=0;i<pixels.length;i+=4){if(pixels[i+3]<120)continue;let color='#'+[0,1,2].map(n=>(pixels[i+n]&224).toString(16).padStart(2,'0')).join('');freq[color]=(freq[color]||0)+1}
 m.colors=Object.keys(freq).sort((a,b)=>freq[b]-freq[a]).slice(0,5)
 }catch{m.kind='application'}}
 await put('media',id,m);personal.set(id,m);return m
}
export function archive(data){let total=0,n=0;return unzipSync(data,{filter:f=>{if(++n>500||(total+=f.originalSize)>160*1024*1024)throw Error('حجم یا تعداد فایل‌های بسته زیاد است');return !f.name.endsWith('/')&&!f.name.includes('..')&&!f.name.startsWith('__MACOSX')}})}
export function dependencies(p){
 let match=JSON.stringify(p).match(/m[a-f0-9]{64}/g)||[]
 return [...new Set(match)]
}
export async function pack(p){
 let entries={'project.json':strToU8(JSON.stringify({version:1,project:p}))}
 for(let k of dependencies(p)){let m=personal.get(k);if(m)entries['media/'+k+'.'+m.name.split('.').pop().replace(/[^a-zA-Z0-9]/g,'')]=new Uint8Array(await m.blob.arrayBuffer())}
 return new Blob([zipSync(entries,{level:0})],{type:'application/zip'})
}
export function validate(p){
 if(!p||!Number.isInteger(p.w)||!Number.isInteger(p.h)||Math.min(p.w,p.h)<100||p.w*p.h>18000000||!Array.isArray(p.layers)||p.layers.length>200||!Number.isInteger(p.pal)||p.pal<0||p.pal>=18)throw Error('پروژهٔ نامعتبر')
 for(let l of p.layers){
 if(![l.x,l.y,l.w,l.h,l.alpha,l.angle].every(Number.isFinite)||l.w<=0||l.h<=0||l.w>5||l.h>5)throw Error('اندازهٔ لایه معتبر نیست')
 if(l.url&&!/^https:\/\//.test(l.url))throw Error('لینک ناامن')
 if(l.src&&!files.includes(l.src)&&!personal.has(l.src))throw Error('منبع پیدا نشد')
 }
 if(p.clips){if(p.clips.length>120)throw Error('تعداد کلیپ زیاد است');for(let c of p.clips){if(c.project.clips||!(c.duration>=.2&&c.duration<=600))throw Error('کلیپ نامعتبر');validate(c.project)}}
 return p
}
export async function unpack(data){
 let a=archive(data)
 for(let [name,v] of Object.entries(a))if(name.startsWith('media/'))await ingest(new Blob([v]),name)
 let obj=JSON.parse(strFromU8(a['project.json']));return validate(obj.project)
}
const frames=new Map()
export async function localFrame(key,time=0){
 let m=personal.get(key);if(!m)throw Error('فایل شخصی در دسترس نیست')
 if(!frames.has(key)){
 let u=URL.createObjectURL(m.blob),a
 if(m.kind==='video'){a=document.createElement('video');a.muted=true;a.playsInline=true;await new Promise((ok,no)=>{a.onloadeddata=ok;a.onerror=()=>no(Error('ویدیو قابل پخش نیست'));a.src=u});a.width=a.videoWidth;a.height=a.videoHeight}
 else if(m.blob.type==='image/gif'&&window.ImageDecoder){a=new ImageDecoder({data:await m.blob.arrayBuffer(),type:'image/gif'});await a.tracks.ready}
 else{a=new Image();a.src=u;await a.decode()}
 frames.set(key,{a,u})
 if(frames.size>6)clearFrame(frames.keys().next().value)}
 let entry=frames.get(key),a=entry.a
 if(a instanceof HTMLVideoElement){let s=time%a.duration;if(Math.abs(a.currentTime-s)>.005)await new Promise(ok=>{a.onseeked=ok;a.currentTime=s;setTimeout(ok,800)})}
 else if(a.tracks){let f=Math.floor(time*10)%a.tracks.selectedTrack.frameCount
 if(f!==entry.last){let {image}=await a.decode({frameIndex:f});entry.last=f;entry.c=document.createElement('canvas');entry.c.width=image.displayWidth;entry.c.height=image.displayHeight;entry.c.getContext('2d').drawImage(image,0,0);image.close()}return entry.c}
 return a
}
function clearFrame(k){let {a,u}=frames.get(k);URL.revokeObjectURL(u);a.close?.();frames.delete(k)}
export function release(){for(let k of frames.keys())clearFrame(k)}
export async function save(blob,name,share=false){
 let safe=name.replace(/[^\u0600-\u06ffa-zA-Z0-9_. -]/g,'_').slice(-150)
 if(window.Divan){
 if(!Divan.startFile(safe,blob.type||'application/octet-stream',share))throw Error('ذخیرهٔ دیگری در جریان است')
 try{for(let i=0;i<blob.size;i+=196608){let s=await readData(blob.slice(i,i+196608));if(!Divan.chunk(s.split(',')[1]))throw Error('خطای نوشتن فایل')}
 if(!Divan.endFile())throw Error('ذخیره ممکن نشد')}catch(e){Divan.abortFile();throw e}return}
 const file=new File([blob],safe,{type:blob.type})
 if(share&&navigator.canShare?.({files:[file]}))return navigator.share({files:[file],title:safe})
 let a=document.createElement('a');a.href=URL.createObjectURL(blob);a.download=safe;a.click();setTimeout(()=>URL.revokeObjectURL(a.href),30000)
}

