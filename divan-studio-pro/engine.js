import {personal,localFrame} from './storage'
import {games,bank,styles,palettes,logo,screen,avatar,sizes,defaults,files,links} from './catalog'
import QR from 'qrcode'
import jsQR from 'jsqr'
export const id=()=>Date.now().toString(36)+Math.random().toString(36).slice(2,9)
export const clone=x=>JSON.parse(JSON.stringify(x))
export function rng(n){return ()=>((n=(Math.imul(n,1664525)+1013904223)>>>0)/4294967296)}
export function canvas(w,h){let c=document.createElement('canvas');c.width=Math.round(w);c.height=Math.round(h);return c}
export const fa=n=>String(n).replace(/\d/g,d=>'۰۱۲۳۴۵۶۷۸۹'[d])
export function dimensions(cfg,i){
 let size=sizes[cfg.size]||({'بنر':'1080x162','تراکت':sizes.A4,'بروشور':sizes.A5,'استوری':'1080x1920','پست':'1080x1080','فروشگاه':'1280x720','لوگوی متحرک':'720x720','ویدیو':'1280x720','گیف':'540x540'}[cfg.kind]||['1080x1350','1080x1080','1080x1920','1280x720','1080x1440'][i%5])
 let [w,h]=size==='custom'?[+cfg.width,+cfg.height]:size.split('x').map(Number)
 if(!(w>=100&&h>=100&&w<=6000&&h<=6000&&w*h<=18000000))throw Error('ابعاد باید بین ۱۰۰ و ۶۰۰۰ و حداکثر ۱۸ مگاپیکسل باشد')
 return [Math.floor(w),Math.floor(h)]
}
export function generate(opts={},i=0,seed=Date.now(),attempt=0){
 let o={...defaults,...opts},[w,h]=dimensions(o,i),r=rng(seed+i*3823+attempt*1493),pick=a=>a[Math.floor(r()*a.length)],keys=Object.keys(games),game=o.game||keys[(seed%13+i*5+attempt)%13],num=keys.indexOf(game),[name]=games[game]
 let layout=o.layout??((i+seed+attempt)%8), bg=o.bg>=0?o.bg:-1, pal=o.pal>=0?o.pal:bg>=0?Math.floor(bg/24)*3+bg%3:pick([[0,1,5,12],[7,4,0],[11,1,12],[0,10,14],[2,8,16],[5,7,9],[5,1,12]][num]||[Math.floor(r()*18),3,6,17])
 let style=o.style>=0?o.style:bg>=0?bg%24:(i*7+seed+attempt*5)%24
 let [pn,base,light,ink,muted,accent,edge]=palettes[pal],copy=bank[game][(seed+i*7+attempt*3)%40], ratio=w/h, wide=ratio>=3, horizontal=ratio>1.17, slim=ratio<.68
 let layers=[], add=(type,role,x,y,b,d,opt={})=>layers.push({type,role,x,y,w:b,h:d,angle:0,alpha:1,...opt})
 let T=(role,t,x,y,b,d,sz,color=ink,weight=900,align='center')=>add('text',role,x,y,b,d,{t,sz,color,weight,align,font:o.font&&layout%3===2?'Noto':'Vazir',leading:1.28})
 let title=o.title||copy.title, sub=o.sub||copy.sub
 if(sub.includes('اسکن')&&!o.qr)sub='دیوان امتیاز را از سایت رسمی بگیر'
 let img=(role,src,x,y,b,d,angle=0)=>add('image',role,x,y,b,d,{src,angle,shadow:role==='نشان'?0:15,radius:src==='divan.png'?21:0})
 let phone=(x,y,b,d,a=0)=>{if(o.phone) add('phone','محیط برنامه',x,y,b,d,{src:screen(game),angle:a,frame:pick(['#111827','#e0b777','#12241e','#b7c9db']),shadow:20})}
 let badge=(x,y,b,d)=>{if(o.logo)img('نشان','divan.png',x,y,b,d)}
 let emblem=(x,y,b,d,a=0)=>{if(o.logo)img('بازی',logo(game),x,y,b,d,a)}
 let qr=(x,y,b,d)=>{if(o.qr)add('qr','کد دانلود',x,y,b,d,{url:o.url})}
 let chip=(x,y,b,d,t)=>{add('rect','زمینهٔ برچسب',x,y,b,d,{color:accent,radius:50});T('برچسب',t,x+b*.03,y,b*.94,d,d*.54,base,800)}
 let link=Object.entries(links).find(v=>v[1]===o.url)?.[0]
 let cta=!link||link==='سایت دانلود'?'دریافت از سایت':link==='نسخهٔ وب'?'اجرای نسخهٔ وب':'دریافت از '+link
 let url=link?'divan-emtiaz.ir':new URL(o.url).hostname
 let label=name+(game==='league'||game==='mafia'?'  •  حرفه‌ای':'')
 let side=layout%2===1,tilt=(r()-.5)*12
 if(o.kind==='لوگوی متحرک'){
  emblem(.21,.16,.58,.54);T('تیتر',label,.1,.76,.8,.13,.09)
 }else if(wide){
  let x=side?.293:.315
  let L=side?.76:.04
  if(layout%4<2){emblem(L,.09,.13,.82,-4);phone(L+.13,.055,.084,.89,5)}
  else{phone(L,.055,.08,.89,-5);emblem(L+.085,.08,.135,.84,3)}
  if(o.copy){T('تیتر',title,x,.14,.38,.42,.335);T('توضیح',label+(game==='home'?'':'  •  دیوان امتیاز'),x,.59,.38,.25,.19,accent,700)}
  let q=side?.02:.87
  qr(q,.11,.115,.78)
  if(o.qr){T('پیوند',url,side?.134:.735,.55,.13,.24,.14,ink,700);chip(side?.14:.742,.2,.117,.30,cta)}
 }else if(horizontal){
  let mx=side?.57:.035,tx=side?.05:.455,tw=.495
  if(layout<2){phone(mx+.01,.095,.23,.8,-5);emblem(mx+.20,.23,.183,.47,7)}
  else if(layout<4){img('شخصیت',avatar(seed+i),mx-.015,.13,.259,.72,-3);phone(mx+.212,.095,.184,.81,4);emblem(mx+.154,.585,.114,.23)}
  else if(layout<6){phone(mx+.078,.061,.274,.878,tilt);emblem(mx,.68,.131,.236,-7)}
  else{phone(mx+.017,.12,.19,.76,5);emblem(mx+.187,.16,.192,.4,-6);if(o.logo)img('نشان همراه','divan.png',mx+.231,.61,.138,.26,6)}
  badge(tx+tw-.092,.078,.092,.146);T('نام','دیوان امتیاز',tx+.1,.079,tw-.205,.14,.055,ink,800,'right')
  T('موضوع',label,tx,.247,tw,.078,.052,accent,800,'right')
  if(o.copy){T('تیتر',title,tx,.335,tw,.16,.112,ink,950,'right');T('توضیح',sub,tx,.51,tw,.119,.06,muted,600,'right')}
  if(o.qr){qr(tx,.672,.145,.255);chip(tx+.20,.68,.29,.118,cta);T('پیوند',url,tx+.20,.819,.29,.085,.047,ink,700)}
 }else{
  let top=layout===2||layout===5||layout===7, n=slim?.048:.06
  let cy=top?.56:.159, vy=top?.067:(slim?.344:.36),vh=top?.392:(slim?.428:.415)
  if(!top){badge(.815,.044,.126,.092);T('نام','دیوان امتیاز',.385,.045,.41,.09,n*.79,ink,800,'right');chip(.062,.063,.286,.054,label)}
  else{chip(.3,.474,.4,.052,label)}
  if(o.copy){T('تیتر',title,.057,cy,.886,.096,slim?.063:.078);T('توضیح',sub,.076,cy+.103,.848,.072,slim?.032:.041,muted,600)}
  let px=layout%2?.127:.491,ex=layout%2?.515:.106
  switch(layout){
   case 0:case 1:phone(px,vy,.37,vh,side?-6:6);emblem(ex,vy+vh*.15,.35,vh*.70,side?7:-7);break
   case 2:case 3:phone(.29,vy,.42,vh,tilt);emblem(.135,vy+vh*.48,.237,vh*.48,-9);img('شخصیت',avatar(seed+i),.63,vy+.03,.225,vh*.67,8);break
   case 4:case 5:img('شخصیت',avatar(seed+i+11),ex-.046,vy-.014,.42,vh*.95);phone(px,vy,.39,vh,side?-4:4);emblem(.378,vy+vh*.55,.21,vh*.44,4);break
   default:phone(.321,vy,.358,vh,tilt);emblem(.068,vy+.035,.237,vh*.54,-6);if(o.logo)img('نشان همراه',num<7?'divan.png':avatar(seed+i+6),.7,vy+vh*.34,.223,vh*.55,6)
  }
  if(o.qr){let qx=side?.688:.074,dx=side?.076:.331
   qr(qx,.8,.234,.161);chip(dx,.811,.58,.069,cta);T('پیوند',url,dx,.894,.58,.052,.035,ink,700)}
 }
 return {id:id(),name:name+' • '+o.kind,game,w,h,layout,style,pal,seed:bg>=0?bg*911+1:Math.floor(r()*2147483647),layers,bgSrc:o.bgSrc||'',options:{...o,game},created:Date.now()}
}
export function resize(p,w,h){
 let fresh=generate({...p.options,layout:p.layout,pal:p.pal,style:p.style,size:'سفارشی',width:w,height:h})
 const old=p.layers,used=new Set()
 let list=[]
 for(let a of fresh.layers){
 let b=old.find(l=>l.role===a.role&&!used.has(l))
 if(b){used.add(b);list.push({...b,x:a.x,y:a.y,w:a.w,h:a.h,sz:a.sz??b.sz,align:a.align??b.align})}
 }
 p.layers=list.concat(old.filter(l=>!used.has(l)&&l.manual));p.w=w;p.h=h;p.options.size='سفارشی';p.options.width=w;p.options.height=h
}
export function backdrop(c,p){
 const W=c.canvas.width,H=c.canvas.height,[_,b,g,ink,m,a,e]=palettes[p.pal],s=p.style,r=rng(p.seed),tau=2*Math.PI
 c.save();c.scale(W/1000,W/1000);let h=H/W*1000,y=h*(.2+.55*r()),x=100+800*r()
 let grad=c.createLinearGradient(0,0,850,h)
 grad.addColorStop(0,g);grad.addColorStop(.58,b);grad.addColorStop(1,g);c.fillStyle=grad;c.fillRect(0,0,1000,h)
 function glow(X,Y,R,A,k){let u=c.createRadialGradient(X,Y,0,X,Y,R);u.addColorStop(0,A);u.addColorStop(1,A+'00');c.globalAlpha=k;c.fillStyle=u;c.fillRect(X-R,Y-R,2*R,2*R)}
 glow(x,y,550,a,.24);glow(980-x,h-y,430,e,.3)
 c.strokeStyle=a;c.fillStyle=a;c.globalAlpha=.16;c.lineWidth=2
 const circle=(X,Y,R)=>{c.beginPath();c.arc(X,Y,R,0,tau);c.stroke()}
 const shape=(X,Y,N,R,spin,star)=>{c.beginPath();for(let j=0;j<N;j++){let v=j*tau/N+spin,d=star&&j%2?R*.53:R;c.lineTo(X+Math.cos(v)*d,Y+Math.sin(v)*d)}c.closePath();c.stroke()}
 if([0,11,17,20,23].includes(s)){
 let gap=[0,20].includes(s)?170:s===17?49:90
 for(let j=0;j<h+gap;j+=gap)for(let k=0;k<=1000+gap;k+=gap){c.globalAlpha=.095
 if(s===23)circle(k,j,gap*.61)
 else if(s===20)for(let v=0;v<8;v++)circle(k+Math.cos(v*tau/8)*35,j+Math.sin(v*tau/8)*35,33)
 else shape(k,j,s===0?16:s===11?6:4,gap*.69,0,s===0)}
 }else if([1,4,10,13,16].includes(s)){
 let f=[1,4,13].includes(s),n=s===16?240:s===13?100:38
 for(let j=0;j<n;j++){let shift=j/n*(f?h:1000);c.lineWidth=s===10?22:r()*3;c.globalAlpha=s===10?.055:.025+r()*.118;c.beginPath()
 for(let k=0;k<=(f?1000:h)+10;k+=10){let z=shift+(s===16?0:Math.sin(k/143+j*.05)*62+Math.sin(k/83)*26+(s===4?r()*19:0));c.lineTo(f?k:z,f?z:k)}
 c.stroke()}
 }else if([2,5,7,14,15,19].includes(s)){
 for(let i=0;i<(s===15?160:26);i++){
 let X=r()*1000,Y=r()*h,R=r()*94+14;c.save();c.translate(X,Y);c.rotate(r()*3);c.globalAlpha=.05+r()*.11
 if(s===2){c.font=R+'px serif';c.fillText('♠♥♣♦'[i%4],0,0)}
 if(s===5)shape(0,0,3,R,0,false)
 if(s===7||s===19){glow(0,0,R,a,.21);circle(0,0,R*.8)}
 if(s===14){c.beginPath();c.roundRect(-R,-R,2*R,2*R,23);c.stroke()}
 if(s===15)shape(0,0,8,R*.065,0,true)
 c.restore()}
 }else if(s===6||s===9||s===22){
 for(let j=0;j<(s===6?3:12);j++){let z=18+j*(s===6?8:28);if(z*2>h)break
 c.strokeStyle=s===6?'#e7b864':a;c.globalAlpha=s===6?.54:.17;c.beginPath();c.roundRect(z,z,1000-z*2,h-z*2,s===9?[475,475,3,3]:s===22?0:26);c.stroke()}
 }else if(s===21){for(let j=0;j<12;j++){c.globalAlpha=.028;c.beginPath();c.moveTo(850,-70);c.lineTo(j*85-20,h);c.lineTo(j*85+38,h);c.fill()}}
 else if(s===18){for(let j=0;j<9;j++){c.beginPath();c.ellipse(500,h*.71+j*6,371,64,0,0,tau);c.stroke()}}
 else if(s!==12){for(let j=0;j<11;j++){c.lineWidth=s===8?6:2;c.globalAlpha=.19;circle(x,y,125+j*39)}}
 if(s!==12){c.globalAlpha=.46;c.fillStyle=a;for(let j=0;j<36;j++){let X=r()*1000,Y=r()*h,d=r()*3+.6;c.fillRect(X,Y,d,d)}}
 c.restore()
}
const cache=new Map()
export async function picture(src,time=0){
 if(personal.has(src))return localFrame(src,time)
 if(cache.has(src))return cache.get(src)
 if(!files.includes(src)&&!/^data:image\/(png|webp|jpeg|gif);base64,/.test(src))throw Error('تصویر ناشناخته')
 let a=new Image();a.src=src.startsWith('data:')?src:'art/'+src;await a.decode()
 if(cache.size>=14)cache.delete(cache.keys().next().value)
 cache.set(src,a);return a
}
const bgCache=new Map(), codes=new Map()
export function flush(){bgCache.clear();cache.clear();codes.clear()}
function box(c,x,y,w,h,r=0){c.beginPath();c.roundRect(x,y,w,h,Math.max(0,Math.min(w/2,h/2,r)))}
function text(c,l,w,h,H){
 let size=Math.max(2,H*l.sz),lines=l.t.split('\n'),line=l.leading||1.28
 c.direction=/^[a-z0-9:/.-]+$/i.test(l.t)?'ltr':'rtl'
 c.font=(l.weight||800)+' '+size+'px '+l.font+',Arial,sans-serif'
 let longest=Math.max(1,...lines.map(t=>c.measureText(t).width))
 size*=Math.min(1,w*.985/longest,h/(lines.length*line*1.12*size))
 c.font=(l.weight||800)+' '+size+'px '+l.font+',Arial,sans-serif'
 c.textAlign=l.align||'center';c.textBaseline='middle'
 let x=l.align==='right'?w*.495:l.align==='left'?-w*.495:0
 lines.forEach((v,i)=>{let y=(i-(lines.length-1)/2)*size*line+.04*size
 if(l.stroke){c.lineWidth=l.stroke*H/1000;c.strokeStyle=l.strokeColor||'#000000';c.strokeText(v,x,y,w)}
 c.fillText(v,x,y,w)})
 return size
}
export async function render(p,C=canvas(p.w,p.h),motion=null,clear=false){
 let c=C.getContext('2d'),W=C.width,H=C.height,S=Math.min(W,H),q=motion||{},issues=[]
 let key=[W,H,p.style,p.seed,p.pal].join('|')
 if(clear)c.clearRect(0,0,W,H);else if(p.bgSrc){let a=await picture(p.bgSrc,q.time||0),sc=Math.max(W/a.width,H/a.height);c.drawImage(a,(W-a.width*sc)/2,(H-a.height*sc)/2,a.width*sc,a.height*sc)}
 else if(S>1450)backdrop(c,p)
 else{if(!bgCache.has(key)){if(bgCache.size>=3)bgCache.delete(bgCache.keys().next().value);let b=canvas(W,H);backdrop(b.getContext('2d'),p);bgCache.set(key,b)}
 c.drawImage(bgCache.get(key),0,0)}
 let n=0
 for(let l of p.layers){
 if(l.hidden)continue
 let w=l.w*W,h=l.h*H,x=l.x*W+w/2,y=l.y*H+h/2,d=Math.min(w,h)
 if(l.x<-.001||l.y<-.001||l.x+l.w>1.001||l.y+l.h>1.001)issues.push('بیرون کادر • '+l.role)
 c.save();c.translate(x,y);c.rotate(l.angle*Math.PI/180);c.globalAlpha=l.alpha
 let art=l.type==='image'||l.type==='phone'
 if(motion&&l.type!=='qr'){
 let t=q.t,enter=Math.max(0,1-t*6+n*.026)**3
 if(art){let v=Math.sin(Math.PI*2*t+n),scale=1+.025*v+.06*enter
 c.translate(0,H*(enter*.09+v*.011));c.scale(scale*(1-(q.mode%2)*.077*v*v),scale);c.rotate(v*(q.mode+1)*.008)}
 else if(l.type==='text'){c.translate((q.mode%2?W*.1:0)*enter,H*enter*.036);c.globalAlpha*=Math.max(0,1-enter)}
 }
 n++
 if(l.shadow){c.shadowColor=l.glow||'#00000079';c.shadowBlur=l.shadow*S/700;c.shadowOffsetY=l.glow?0:l.shadow*S/1400}
 if(l.bright!=null||l.contrast!=null||l.gray)c.filter='brightness('+(l.bright??100)+'%) contrast('+(l.contrast??100)+'%) grayscale('+(l.gray||0)+'%)'
 c.fillStyle=l.color||'#ffffff'
 if(l.type==='text'){
 let actual=text(c,l,w,h,H);if(actual<Math.min(11,S/45))issues.push('متن ریز • '+l.role)
 }else if(l.type==='qr'){
 let data=codes.get(l.url)||QR.create(l.url,{errorCorrectionLevel:'M'}).modules;codes.set(l.url,data)
 let m=data.size,z=Math.max(1,Math.floor(d/(m+8))),size=(m+8)*z
 c.translate(Math.round(x-size/2)-x,Math.round(y-size/2)-y)
 c.fillStyle='#fff';box(c,0,0,size,size,z*2);c.fill();c.fillStyle='#071424'
 for(let i=0;i<m;i++)for(let j=0;j<m;j++)if(data.get(j,i))c.fillRect((i+4)*z,(j+4)*z,z,z)
 }else if(art){
 let a=await picture(l.src,q.time||0),ph=l.type==='phone',pad=ph?Math.min(h*.021,w*.04):0
 let crop=1-(l.crop||0)/100,aw=a.width*crop,ah=a.height*crop,k=Math.min((w-2*pad)/aw,(h-2*pad)/ah),u=aw*k,v=ah*k
 if(ph){c.fillStyle=l.frame||'#181b20';box(c,-u/2-pad,-v/2-pad,u+2*pad,v+2*pad,u*.13);c.fill();c.shadowColor='transparent';c.lineWidth=Math.max(.6,pad*.42);c.strokeStyle='#ffffff91';c.stroke()}
 if(l.radius||ph){box(c,-u/2,-v/2,u,v,ph?u*.1:Math.min(u,v)*l.radius/100);if(l.shadow&&!ph){c.fillStyle='#161927';c.fill();c.shadowColor='transparent'}c.clip()}
 c.drawImage(a,(a.width-aw)/2,(a.height-ah)/2,aw,ah,-u/2,-v/2,u,v)
 }else{
 if(l.end){let g=c.createLinearGradient(-w/2,-h/2,w/2,h/2);g.addColorStop(0,l.color);g.addColorStop(1,l.end);c.fillStyle=g}
 if(l.type==='circle'){c.beginPath();c.ellipse(0,0,w/2,h/2,0,0,2*Math.PI)}else box(c,-w/2,-h/2,w,h,d*(l.radius||0)/100)
 c.fill();if(l.stroke){c.strokeStyle=l.strokeColor||'#ffffff';c.lineWidth=l.stroke*S/1000;c.stroke()}
 }
 c.restore()
 }
 return {canvas:C,issues}
}
export function qrOK(p,C){
 const W=C.width,H=C.height
 return p.layers.filter(l=>l.type==='qr'&&!l.hidden).every(l=>{
 let x=Math.max(0,Math.floor(l.x*W)),y=Math.max(0,Math.floor(l.y*H)),w=Math.min(Math.ceil(l.w*W)+1,W-x),h=Math.min(Math.ceil(l.h*H)+1,H-y)
 if(w<30||h<30)return false
 let img=C.getContext('2d').getImageData(x,y,w,h)
 return jsQR(img.data,w,h,{inversionAttempts:'dontInvert'})?.data===l.url
 })
}
export function signature(C){
 let c=canvas(17,12).getContext('2d',{willReadFrequently:true});c.drawImage(C,0,0,17,12)
 let d=c.getImageData(0,0,17,12).data,a=[]
 for(let i=0;i<204;i++){if(i%17<16)a.push(Number(d[4*i]+d[4*i+1]*2+d[4*i+2]>d[4*i+4]+d[4*i+5]*2+d[4*i+6]))}
 return a.join('')
}
export function similar(a,b){let n=0;for(let i=0;i<a.length;i++){if(a[i]!==b[i]&&++n>21)return false}return true}
export const blob=(c,fmt='png',q=.95)=>new Promise((yes,no)=>c.toBlob(b=>b&&b.size?yes(b):no(Error('رندر ناموفق')),fmt==='jpg'?'image/jpeg':'image/'+fmt,q))

