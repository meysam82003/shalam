// Loaded exclusively by the optional loopback server.
(async function(){
 const q=s=>document.querySelector(s)
 const api=async(action,body={})=>{
 let r=await fetch('/canva',{method:'POST',headers:{'Content-Type':'application/json'},body:JSON.stringify({action,...body})})
 let a=await r.json();if(!r.ok)throw Error(a.error||'خطای ارتباط');return a}
 const show=async()=>{
 let box=q('#canvaConnect');if(!box)return
 let status=await api('status')
 box.replaceChildren()
 let el=(type,s='',parent=box)=>{let b=document.createElement(type);b.textContent=s;parent.append(b);return b}
 let action=(s,fn,parent)=>{let b=el('button',s,parent);b.onclick=async()=>{b.disabled=true;try{await fn()}catch(e){let p=el('p',e.message);p.className='danger'}finally{b.disabled=false}};return b}
 let link=(s,u,p)=>{if(u&&u.startsWith('https://')){let a=el('a',s,p);a.target='_blank';a.rel='noopener noreferrer';a.href=u}}
 el('h2','Canva Connect • نسخهٔ وب محلی')
 if(!status.enabled){el('p','شناسه و کلید برنامه روی میزبان تنظیم نشده است. انتقال دستی در دسترس است.');return}
 if(!status.connected){action('اتصال با مجوز Canva',async()=>{location.assign((await api('login')).url)});return}
 el('p','نشست محلی فعال است. پس از پایان کار اتصال را قطع کنید.')
 action('قطع اتصال',async()=>{let {ok}=await api('logout');await show();if(!ok)alert('اتصال محلی بسته شد. مجوز را از حساب Canva نیز لغو کن.')})
 action('فهرست طرح‌ها',async()=>{
 result.replaceChildren();let {items}=await api('designs')
 for(let d of items){let row=el('div','',result);row.className='actions';link(d.title||d.id,d.url,row)
 let s=el('select','',row);s.style.width='auto';for(let f of ['png','jpg','pdf','gif','mp4'])el('option',f,s)
 action('درخواست خروجی',async()=>{let a=await api('export',{id:d.id,fmt:s.value});a.urls.forEach((url,i)=>link('دریافت '+(i+1),url,row))},row)}
 if(!items.length)el('p','طرح قابل دسترسی یافت نشد.',result)})
 action('دریافت قالب‌های برند',async()=>{
 result.replaceChildren();let {items}=await api('brand-templates')
 el('p','قالب‌هایی با چهار فیلد متنی title، subtitle، game و link انتخاب کن. هر بار یک طرح جدید در حساب ساخته می‌شود.',result)
 let options=items.map(d=>{let l=el('label',d.title,result);l.className='check';let input=el('input','',l);input.type='checkbox';input.value=d.id;return input})
 if(!items.length){el('p','قالبی پیدا نشد.',result);return}
 let choose=el('select','',result);for(let n of [1,10,20,50,100])el('option',String(n),choose)
 let progress=el('p','',result),paused=false,stop=false
 let group=el('div','',result);group.className='actions'
 let start=action('ساخت در Canva',async()=>{
 let ids=options.filter(i=>i.checked).map(i=>i.value),n=Number(choose.value)
 if(!ids.length||!confirm('اجازهٔ ساخت '+n+' طرح در حساب کانوا با داده‌های دیوان را می‌دهی؟'))return
 paused=false;stop=false;pause.textContent='مکث';pause.disabled=cancel.disabled=false
 try{let {rows}=await api('rows');let offset=Math.floor(Math.random()*rows.length)
 for(let i=0;i<n&&!stop;i++){
 while(paused&&!stop)await new Promise(r=>setTimeout(r,300));if(stop)break
 let a=await api('fill',{id:ids[i%ids.length],...rows[(offset+i*41)%rows.length]})
 progress.textContent=(i+1)+' / '+n;link('باز کردن طرح '+(i+1),a.url,result)
 await new Promise(r=>setTimeout(r,6500))}}
 finally{pause.disabled=cancel.disabled=true}},group)
 let pause=action('مکث',()=>{paused=!paused;pause.textContent=paused?'ادامه':'مکث'},group)
 let cancel=action('توقف',()=>{stop=true;paused=false},group);pause.disabled=cancel.disabled=true
 })
 let result=el('div');result.className='stack'
 }
 const observe=()=>{
 if(!q('#service')||q('#canvaConnect'))return
 let box=document.createElement('section');box.id='canvaConnect';box.className='panel stack';q('#app').prepend(box)
 show().catch(e=>{box.textContent=e.message})
 }
 new MutationObserver(observe).observe(q('#app'),{childList:true})
 if(location.hash==='#canva'){let timer=setInterval(()=>{let a=q('[data-v="ai"]');if(a){clearInterval(timer);a.click()}},300)}
})()
