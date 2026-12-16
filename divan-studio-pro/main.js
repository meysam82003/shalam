import {createElement,AlignCenterHorizontal,Archive,ArrowDown,ArrowLeft,ArrowRight,ArrowUp,Blend,Brush,Cable,Check,CheckCheck,Circle,Clapperboard,Columns2,Copy,Download,ExternalLink,Eye,EyeOff,FileText,Film,Folders,Group,Heart,House,Image,ImagePlus,Images,Import,Languages,Layers,LayoutTemplate,ListChecks,Lock,LockOpen,Maximize,Menu,Package,PackageOpen,Palette,PanelsTopLeft,Pause,Pencil,PencilRuler,Play,Plus,QrCode,Ratio,Redo2,RotateCcw,Save,Scan,Settings2,Share2,Shuffle,SlidersHorizontal,Smartphone,Sparkles,Square,Star,Trash2,Type,Undo2,Ungroup,Wallpaper,WandSparkles,ZoomIn,ZoomOut} from "lucide"
const icons={AlignCenterHorizontal,Archive,ArrowDown,ArrowLeft,ArrowRight,ArrowUp,Blend,Brush,Cable,Check,CheckCheck,Circle,Clapperboard,Columns2,Copy,Download,ExternalLink,Eye,EyeOff,FileText,Film,Folders,Group,Heart,House,Image,ImagePlus,Images,Import,Languages,Layers,LayoutTemplate,ListChecks,Lock,LockOpen,Maximize,Menu,Package,PackageOpen,Palette,PanelsTopLeft,Pause,Pencil,PencilRuler,Play,Plus,QrCode,Ratio,Redo2,RotateCcw,Save,Scan,Settings2,Share2,Shuffle,SlidersHorizontal,Smartphone,Sparkles,Square,Star,Trash2,Type,Undo2,Ungroup,Wallpaper,WandSparkles,ZoomIn,ZoomOut}
import {files,characters,palettes,styles,games,sizes,defaults,bank,links,logo} from './catalog'
import {canvas,generate,resize,render,fa,id,clone,backdrop,blob,qrOK,flush} from './engine'
import {personal,boot,save,get,put,all,keys,del,pack,unpack,archive,ingest,release,removeMedia,tick,dependencies,validate} from './storage'
import {batchItem,record,exportFile,bundle,thumbnail} from './outputs'
import {movie,duration,templates,frame,score} from './motion'
import {zipSync,strToU8} from 'fflate'
const $=q=>document.querySelector(q), $$=q=>[...document.querySelectorAll(q)],app=$('#app'),modal=$('#modal')
const esc=x=>String(x??'').replace(/[<>&"']/g,s=>({'<':'&lt;','>':'&gt;','&':'&amp;','"':'&quot;',"'":'&#39;'}[s]))
const icon=i=>i?createElement(icons[i]||icons.Circle,{class:'ico'}).outerHTML:''
const btn=(a,t,i='',cls='',v='')=>`<button type="button" class="${cls} ${t?'':'square'}" data-do="${a}" data-v="${esc(v)}" aria-label="${esc(t||i)}">${icon(i)}${esc(t)}</button>`
const sel=(name,label,opts,val)=>`<label>${label}<select id="${name}">${(Array.isArray(opts)?opts.map(o=>[o,o]):Object.entries(opts)).map(([k,t])=>`<option value="${esc(k)}" ${String(val)===String(k)?'selected':''}>${esc(t)}</option>`).join('')}</select></label>`
const input=(name,label,v,type='number',attrs='')=>`<label>${label}<input id="${name}" type="${type}" value="${esc(v)}" ${attrs}></label>`
const check=(name,label,val)=>`<label class="check"><input id="${name}" type="checkbox" ${val?'checked':''}>${label}</label>`
const row=s=>'<div class="actions">'+s+'</div>',title=(t,right='')=>`<div class="between section-title"><h2>${esc(t)}</h2>${right}</div>`
const val=k=>$('#'+k)?.value, num=k=>+val(k),show=(s)=>{app.innerHTML=s}
const tabs={home:['خانه','House'],auto:['تولید خودکار','Sparkles'],new:['طراحی دستی','PencilRuler'],film:['ویدیو و گیف','Clapperboard'],gallery:['گالری','Images'],projects:['پروژه‌ها','Folders'],library:['منابع','PackageOpen'],patterns:['پس‌زمینه‌ها','Wallpaper'],templates:['قالب‌ها','LayoutTemplate'],ai:['اتصال‌ها','Cable'],settings:['تنظیمات','Settings2'],editor:['ویرایشگر','Pencil'],more:['بیشتر','Menu']}
const brand=`<div class="brand"><img src="art/small.png"><div><strong>استودیو دیوان</strong><small>DIVAN STUDIO PRO</small></div></div>`
let page='',info=[],cfg={...defaults},draft,doc,current,idx=0,scene=0,prev=[],redo=[],urlMap=new Map(),select=new Set(),favorites=[],job=null,paused=false,stop=false,running=false,zoom=1,category='همه',savetimer,timer,toasttimer,edVersion=0,ts=0,playing=false,player,backPage='',editScene=false,quality='normal',guides=true,query='',activeBank=false
const actions={},urlFor=(k,b)=>{if(!urlMap.has(k))urlMap.set(k,URL.createObjectURL(b));return urlMap.get(k)}
function notify(t){let n=$('#toast');n.hidden=false;n.textContent=t;clearTimeout(toasttimer);toasttimer=setTimeout(()=>n.hidden=true,4200)}
const error=e=>{console.error(e);if(e.name!=='AbortError'){if(modal.open)modal.close();notify(e.message||String(e))}}
const dialog=(heading,html)=>{modal.innerHTML=title(heading,btn('close','','X','plain'))+html;modal.showModal()}
const jump=(k,caption,extra='plain')=>btn('go',caption||tabs[k][0],tabs[k][1],extra+(page===k?' active':''),k)
function shell(){
 $('#rail').innerHTML=brand+Object.keys(tabs).slice(0,11).map(k=>jump(k)).join('')+'<div style="margin-top:auto" class="pill"><span class="dot"></span>موتور محلی • ۵.۶.۲۰</div>'
 $('#dock').innerHTML=['home','auto','new','gallery','more'].map((k,i)=>jump(k,['خانه','تولید','طراحی','گالری','بیشتر'][i])).join('')
 $('#head').innerHTML=brand+'<h2>'+tabs[page][0]+'</h2><div class="row"><span class="pill desktop"><span class="dot"></span>آمادهٔ کار آفلاین</span>'+btn('upload','ورود فایل','Import','desktop')+btn('upload','','Plus')+btn('go','','Settings2','plain','settings')+'</div>'
}
async function refresh(){info=(await all('info')).sort((a,b)=>b.created-a.created)}
async function go(k,keep=false){
 if(!tabs[k])return
 if(page==='editor'&&k!=='editor'&&doc){await persist();stopPlay();doc=null}
 if(modal.open)modal.close()
 page=k;clearTimeout(timer);document.body.classList.remove('focus');shell();if(!keep)scrollTo(0,0)
 if(k==='home')home()
 if(k==='more')show(title('ابزارهای استودیو')+'<div class="tiles">'+Object.keys(tabs).slice(0,11).map(k=>jump(k,null,'tile')).join('')+'</div>')
 if(k==='auto'||k==='new'||k==='film')form(k)
 if(k==='patterns')patterns()
 if(k==='templates')templatePage()
 if(k==='projects'||k==='gallery'){await refresh();gallery()}
 if(k==='library'){activeBank=false;library()}
 if(k==='ai')connections()
 if(k==='settings')settings()
 if(k==='editor')editor()
}
function home(){
 let cards=[['new','طراحی دستی','PencilRuler','#ad99ff'],['auto','بنر','PanelsTopLeft','#6debc5'],['film','ویدیو','Clapperboard','#ffa2b8'],['film','گیف','Blend','#8acaff'],['auto','تراکت','FileText','#ffcd88'],['auto','استوری','Smartphone','#c69bfa']]
 show(`<section class="hero"><div><div class="eyebrow">${icon('Sparkles')} استودیوی اختصاصی دیوان امتیاز</div><h1>برای دورهمی‌ها طرح بساز</h1><p>پوستر، بنر و تیزر با تصاویر واقعی بازی‌ها. هر طرح را بعد از ساخت می‌توانی ویرایش کنی.</p><div class="sp"></div>${row(btn('quick','۲۰ طرح جدید بساز','WandSparkles','primary')+btn('go','تنظیم تولید','SlidersHorizontal','plain','auto'))}</div><div class="art"><canvas></canvas><canvas></canvas><canvas></canvas></div></section>`+title('شروع طراحی',jump('templates','همهٔ قالب‌ها'))+'<div class="tiles">'+cards.map(([k,t,i,c])=>`<button class="tile" data-do="mode" data-v="${k},${t}"><span style="background:${c}21;color:${c}">${icon(i)}</span>${t}</button>`).join('')+'</div>'+title(info.length?'کارهای اخیر':'طرح‌های آمادهٔ ویرایش',jump(info.length?'projects':'patterns',info.length?'همهٔ پروژه‌ها':'پس‌زمینه‌ها'))+'<div class="grid" id="recent"></div>')
 $$('.art canvas').forEach((c,i)=>{c.width=360;c.height=450;render(example([3,5,0][i]),c).catch(error)})
 if(info.length)cardsFor(info.slice(0,5),$('#recent'))
 else examples(5,$('#recent'))
}
function example(i){return generate({game:['shalam','panto','menfi','spy','dolo','hezartaii','home','mafia'][i%8],size:'پست عمودی',layout:[4,1,2,5,6,0,3,7][i%8],style:i*5%24,pal:[0,3,8,5,10,11,1,12][i%8]},0,12168+i)}
function examples(n,target){target.innerHTML=Array.from({length:n},(_,i)=>`<button class="card" data-do="example" data-v="${i}"><canvas width="360" height="450"></canvas><h3>${example(i).name}</h3></button>`).join('');target.querySelectorAll('canvas').forEach((c,i)=>render(example(i),c).catch(error))}
function templatePage(){
 show(title('قالب‌های شخصی')+'<div class="grid" id="mine"></div>'+title('پوسترهای لایه‌باز')+'<div class="grid" id="examples"></div>'+title('۳۰ الگوی حرکت')+row(templates.map((t,i)=>btn('motionTemplate',t,'Play','',i)).join('')))
 let mine=info.filter(a=>a.isTemplate)
 if(mine.length)cardsFor(mine,$('#mine'));else $('#mine').innerHTML='<p class="hint">از داخل ویرایشگر قالب ذخیره کن.</p>'
 examples(8,$('#examples'))
}
const object=(a,fn=x=>x)=>Object.fromEntries(a.map((x,i)=>[i,fn(x,i)]))
const gamesList={'':'همهٔ موضوع‌ها',...Object.fromEntries(Object.entries(games).map(([k,g])=>[k,g[0]]))}
const styleOpt={'-1':'ترکیبی و هوشمند',...object(styles)},palOpt={'-1':'انتخاب هوشمند',...object(palettes,x=>x[0])}
const kindList=['پوستر','بنر','پست','استوری','تراکت','بروشور','فروشگاه']
let modeKind='',presetTheme=0
function form(k){
 let manual=k==='new',film=k==='film',o={...cfg}
 if(modeKind){o.kind=modeKind;o.size='خودکار';modeKind=''}
 if(film){o.kind=['گیف','لوگوی متحرک'].includes(o.kind)?o.kind:'ویدیو';o.fmt=o.kind==='گیف'?'gif':'mp4';o.size='خودکار'}
 if(manual)o.count=1
 let video=film?sel('theme','قالب حرکت',object(templates),presetTheme)+input('secs','مدت به ثانیه',o.kind==='گیف'?4:30,'number','min="1" max="600" list="seconds"')+'<datalist id="seconds">'+[5,10,15,30,45,60,90,120].map(v=>'<option>'+v+'</option>').join('')+'</datalist>'+sel('fps','فریم در ثانیه',[6,10,12,15,24,25,30],o.kind==='گیف'?10:24):''
 let counts=[1,5,10,20,30,50,100]
 show(`<div class="split"><div class="panel stack"><h2>${manual?'بوم جدید':film?'ساخت تیزر و گیف':'تولید خودکار'}</h2><div class="form" id="options">${sel('kind','نوع محتوا',film?['ویدیو','گیف','لوگوی متحرک']:kindList,o.kind)}${sel('game','موضوع',gamesList,o.game)}${sel('size','ابعاد',Object.fromEntries(Object.entries(sizes).map(([n,s])=>[n,n+(s&&s!=='custom'?' • '+s:'')])),o.size)}${sel('fmt','خروجی',film?['mp4','gif','webm']:['png','jpg','webp','pdf'],o.fmt)}
 <div class="form full" id="dims" hidden>${input('width','عرض',o.width)}${input('height','ارتفاع',o.height)}</div>
 ${video}${sel('pal','رنگ ثابت',palOpt,o.pal)}${sel('style','سبک ثابت',styleOpt,o.style)}
 ${sel('bg','پس‌زمینهٔ ثابت',{'-1':'خودکار',...object(Array.from({length:120},(_,i)=>styles[i%24]+' '+fa(i+1)))},o.bg)}
 ${sel('url','مقصد QR',Object.fromEntries(Object.entries(links).map(([n,u])=>[u,n])),o.url)}
 ${Object.entries({logo:'لوگوهای اصلی',phone:'تصویر واقعی برنامه',copy:'متن خودکار',qr:'لینک و QR',unique:'جلوگیری از تکرار',font:'انتخاب قلم'}).map(([id,t])=>check(id,t,o[id])).join('')}
 </div>${manual?'':input('count','تعداد خروجی',film?1:o.count,'number','min="1" max="500"')+row(counts.map(x=>btn('count',fa(x),'','mini',x)).join(''))}
 ${row(btn('start',manual?'باز کردن بوم':film?'ساخت در تایم‌لاین':'شروع تولید','Sparkles','primary')+(manual?btn('blank','بوم خالی','Plus'):film?btn('startBatch','رندر گروهی','Layers'):btn('saveconfig','ثبت تنظیمات','Save')))}
 <p class="hint">${film?'هر صحنه لایه‌های جدا دارد. برای ساخت گیف کوتاه، ابعاد کوچک و نرخ ۱۰ فریم را انتخاب کن.':'اندازه‌های بازار و مایکت پیشنهادی‌اند. برای چاپ، خروجی PDF را انتخاب کن.'}</p></div>
 <div class="preview panel stack"><div class="between"><strong>پیش‌نمایش</strong>${btn('again','تازه‌سازی','Shuffle','mini')}</div><canvas id="sample"></canvas><small id="sampleNote"></small>${o.bgSrc?btn('clearbg','برداشتن تصویر ثابت','X'):''}</div></div>`)
 let seed=Date.now()
 function update(){
 $('#dims').hidden=val('size')!=='سفارشی'
 try{let opts=options();draft=generate(opts,0,seed);let c=$('#sample'),t=Math.min(1,720/Math.max(draft.w,draft.h));c.width=t*draft.w;c.height=t*draft.h;render(draft,c).catch(error);$('#sampleNote').textContent=draft.w+' × '+draft.h+' px'}catch(e){$('#sampleNote').textContent=e.message}
 }
 $('#options').onchange=e=>{if(e.target.id==='kind'){if(film){$('#fmt').value=val('kind')==='گیف'?'gif':'mp4';$('#secs').value=val('kind')==='گیف'?4:30;$('#fps').value=val('kind')==='گیف'?10:24}else $('#fmt').value=['تراکت','بروشور'].includes(val('kind'))?'pdf':'png'}update()}
 actions.again=()=>{seed=Date.now();update()};update()
}
function options(){let o={...cfg,count:$('#count')?num('count'):1}
 for(let k of ['size','kind','game','fmt','url'])o[k]=val(k)
 for(let k of ['pal','bg','style','width','height'])o[k]=num(k)
 for(let k of ['copy','logo','phone','qr','font','unique'])o[k]=$('#'+k).checked
 if(!Number.isInteger(o.count)||o.count<1||o.count>500)throw Error('تعداد باید بین ۱ و ۵۰۰ باشد')
 if(page==='film'){Object.assign(o,{movie:true,theme:num('theme'),fps:num('fps'),sec:num('secs')});if(!(o.sec>=1&&o.sec<=600))throw Error('زمان را بین ۱ و ۶۰۰ ثانیه بگذار')}
 return o
}
async function startBatch(o){if(job)throw Error('ابتدا صف قبلی را به پایان برسان');job={o,seed:Date.now(),i:0,ids:[]};await put('prefs','queue',job);return run()}
function progress(percent,text){
 let bar=$('#progress');bar.hidden=false
 bar.innerHTML=`<div class="between"><b>${esc(text)}</b><b>${fa(Math.floor(percent*100))}٪</b></div><progress max="1" value="${percent}"></progress>`+row(btn('pause',paused?'ادامه':'مکث',paused?'Play':'Pause','mini')+btn('cancel','لغو','X','mini danger'))
}
async function guard(){while(paused&&!stop)await tick(160);if(stop)throw Error('صف لغو شد. خروجی‌های آماده حفظ شدند.')}
async function run(){
 if(running||!job)return;running=true;paused=false;stop=false
 let {o,seed}=job,history=info.map(x=>x.sig).filter(Boolean).slice(0,330)
 try{
 while(job.i<o.count){
 let i=job.i,txt=fa(i)+' از '+fa(o.count)+' آماده'
 progress(i/o.count,txt);await tick(quality==='light'?180:30);await guard()
 let p,out,sig
 if(o.movie){p=movie(o,o.sec,(o.theme+i)%30,seed+i);p.fps=o.fps;out=await exportFile(p,o.fmt,async f=>{progress((i+f)/o.count,txt);await guard()})}
 else{({p,out,sig}=await batchItem(o,i,seed,history));history.push(sig)}
 await guard();let meta=await record(p,out,o.fmt,sig);info.unshift(meta);job.i++;job.ids.push(p.id);await put('prefs','queue',job)
 if(quality==='light'){flush();release()}
 }
 select=new Set(job.ids);notify('خروجی‌ها آماده‌اند');if(page!=='editor')await go('gallery')
 }catch(e){error(e)}
 finally{job=null;running=false;paused=false;stop=false;$('#progress').hidden=true;await del('prefs','queue')}
}
function cardsFor(list,target){
 target.innerHTML=list.map(a=>`<button class="card ${select.has(a.id)?'selected':''}" data-do="view" data-v="${esc(a.id)}"><img loading="lazy" data-thumb="${esc(a.id)}"><h3>${esc(a.name)}</h3><small dir="ltr">${a.w} × ${a.h} · ${esc((a.fmt||'پروژه').toUpperCase())}</small></button>`).join('')
 loadThumbs(target)
}
function loadThumbs(t){let obs=new IntersectionObserver(entries=>entries.forEach(async e=>{if(e.isIntersecting){let im=e.target,k=im.dataset.thumb;obs.unobserve(im);let b=await get('thumb',k);if(b)im.src=urlFor(k,b)}}),{rootMargin:'380px'});t.querySelectorAll('[data-thumb]').forEach(x=>obs.observe(x))}
let picking=false
function gallery(){
 let list=info.filter(a=>page==='projects'||a.fmt)
 show(title(page==='gallery'?'گالری خروجی‌ها':'پروژه‌های من','<span class="pill">'+fa(list.length)+' مورد</span>')+row(btn('select',picking?'پایان انتخاب':'انتخاب','CheckCheck',picking?'active':'')+btn('all','همه','ListChecks')+btn('unselect','پاک کردن انتخاب','X')+btn('zip','ZIP • '+fa(select.size),'Archive','primary')+btn('compare','مقایسه','Columns2')+btn('drop','حذف','Trash2','danger'))+'<div class="sp"></div><div id="list" class="grid gallery"></div>')
 if(list.length)cardsFor(list,$('#list'));else $('#list').innerHTML='<div class="panel empty full">هنوز چیزی اینجا نیست.<br>'+jump('auto','ساخت اولین طرح','primary')+'</div>'
}
const byId=k=>info.find(x=>x.id===k),selItems=()=>info.filter(x=>select.has(x.id))
async function view(k){
 if(picking&&['gallery','projects'].includes(page)){select.has(k)?select.delete(k):select.add(k);gallery();return}
 let a=byId(k),b=await get(a.fmt?'output':'thumb',k),u=b?urlFor('o'+k,b):''
 let media=a.movie&&['mp4','webm'].includes(a.fmt)?`<video controls playsinline src="${u}"></video>`:a.fmt==='pdf'?'':`<img class="large" src="${u}">`
 dialog(a.name,media+row(btn('edit','ویرایش','Pencil','primary',k)+(a.fmt?btn('download','ذخیره','Download','',k)+btn('share','اشتراک','Share2','',k):'')+btn('pack','فایل پروژه','Package','',k)+btn('duplicate','کپی','Copy','',k)+(!a.movie?btn('variation','طرح مشابه','Shuffle','',k):'')+btn('delete','حذف','Trash2','danger',k)))
}
async function drop(list){if(!list.length||!confirm('پروژه‌ها و فایل‌های انتخابی حذف شوند؟'))return
 for(let a of list){for(let store of ['info','scenes','thumb','output'])await del(store,a.id);select.delete(a.id);for(let n of [a.id,'o'+a.id]){URL.revokeObjectURL(urlMap.get(n));urlMap.delete(n)}}
 await refresh();await go(page)
}

async function openDoc(p){
 if(modal.open)modal.close();if(page==='editor'&&doc)await persist()
 doc=p;current=p.clips?p.clips[0].project:p;editScene=false;idx=0;scene=0;prev=[];redo=[];zoom=1;ts=.5;await go('editor');autosave()
}
function remember(){prev.push(clone(doc));if(prev.length>40)prev.shift();redo=[]}
function autosave(){clearTimeout(savetimer);savetimer=setTimeout(()=>persist().catch(error),650)}
let pending=Promise.resolve()
async function persist(){
 clearTimeout(savetimer);if(!doc)return
 const p=clone(doc)
 pending=pending.catch(()=>{}).then(async()=>{
 let old=byId(p.id),sig=old?.sig||''
 await put('scenes',p.id,p)
 let preview=await thumbnail(p);await put('thumb',p.id,preview)
 let a={id:p.id,name:p.name,w:p.w,h:p.h,movie:!!p.clips,fmt:old?.fmt||'',sig,isTemplate:old?.isTemplate,created:Date.now()}
 await put('info',a.id,a);info=[a,...info.filter(x=>x.id!==p.id)];URL.revokeObjectURL(urlMap.get(p.id));urlMap.delete(p.id)
 })
 await pending
}
function editCopy(p){p.id=id();p.name+=' • ویرایش';return openDoc(p)}
function editor(){
 if(!doc)return
 stopPlay();current=doc.clips?doc.clips[scene].project:doc
 if(doc.clips&&!editScene)return timeline()
 let p=current
 idx=Math.max(0,Math.min(idx,p.layers.length-1))
 show(`<div class="between"><div class="row">${btn('go','','ArrowRight','', 'projects')}<h3>${esc(doc.name)}</h3></div>${doc.clips?btn('returnScene','تایم‌لاین','Film','primary'):btn('export','خروجی','Download','primary')}</div><div class="sp"></div>
 <div class="scroll tools">${btn('undo','واگرد','Undo2')+btn('redo','انجام مجدد','Redo2')+btn('addText','متن','Type')+btn('choose','رسانه','ImagePlus')+btn('upload','ورود فایل','Import')+btn('addQR','QR','QrCode')+btn('rect','مستطیل','Square')+btn('circle','دایره','Circle')+btn('bg','پس‌زمینه','Palette')+btn('rescale','ابعاد','Ratio')+btn('focus','تمام‌صفحه','Maximize')}</div>
 <div class="split"><div class="stagebox"><div class="stage"><canvas id="design"></canvas></div>
 <div class="between"><small dir="ltr">${p.w} × ${p.h} px</small><div class="row">${btn('zoom','','ZoomOut','plain',-.25)}<small>${fa(zoom*100)}٪</small>${btn('zoom','','ZoomIn','plain',.25)}${btn('guides','','Scan',guides?'active':'')}</div></div>
 <div class="hint" id="warnings"></div>
 ${row(btn('rename','نام‌گذاری','Pencil','mini')+btn('save','ذخیره','Save','mini')+btn('project','فایل پروژه','Package','mini')+btn('template','ذخیرهٔ قالب','LayoutTemplate','mini')+(!doc.clips?btn('animate','متحرک کردن','Clapperboard','mini'):''))}</div>
 <div class="stack"><div id="props" class="panel"></div><div class="panel"><div class="between"><h3>لایه‌ها • ${fa(p.layers.length)}</h3>${btn('group','گروه‌بندی','Group','mini')}</div><div id="layers"></div></div></div></div>`)
 props();interact();paint()
}
function props(){
 let l=current.layers[idx],panel=$('#props');if(!panel)return
 $('#layers').innerHTML=current.layers.map((a,i)=>`<div class="layer">${btn('layer',(a.group?'◈ ':'')+(a.t||a.role).slice(0,22),a.type==='text'?'Type':'Layers',i===idx?'active':'',i)+btn('hide','',a.hidden?'EyeOff':'Eye','',i)+btn('lock','',a.locked?'Lock':'LockOpen','',i)}</div>`).reverse().join('')
 if(!l){panel.innerHTML='<p>با دکمهٔ متن یا رسانه، یک لایه اضافه کن.</p>';return}
 let text=l.type==='text',art=['phone','image'].includes(l.type)
 let fonts={Vazir:'وزیرمتن',Noto:'نوتو عربی',Arial:'Arial',...Object.fromEntries([...personal.values()].filter(m=>m.kind==='font').map(m=>[m.id,m.name]))}
 panel.innerHTML=`<div class="between"><h3>${esc(l.role)}</h3>${row(btn('up','','ArrowUp','mini')+btn('down','','ArrowDown','mini')+btn('copy','','Copy','mini')+btn('remove','','Trash2','danger mini'))}</div><div class="sp"></div>`+(l.locked?btn('lock','باز کردن قفل','LockOpen','',idx):`<div class="form" id="properties">
 ${text?`<textarea rows="3" class="full" id="lt">${esc(l.t)}</textarea>${sel('lfont','فونت',fonts,l.font)}${input('lsz','اندازه به پیکسل',Math.round(l.sz*current.h))}${sel('lweight','وزن',[300,400,500,600,700,800,900],l.weight)}${sel('lalign','چینش',{right:'راست',center:'وسط',left:'چپ'},l.align)}${input('lleading','فاصلهٔ سطر',l.leading||1.28,'number','step=".1"')}${btn('upload','افزودن قلم','Import')}`:''}
 ${l.type==='qr'?input('lurl','نشانی HTTPS',l.url,'url'):''}
 ${l.color?input('lcolor','رنگ',l.color,'color'):''}
 ${['rect','circle'].includes(l.type)?input('lend','انتهای گرادیان',l.end||l.color,'color'):''}
 ${['x','y','w','h'].map((k,i)=>input('l'+k,['افقی ٪','عمودی ٪','عرض ٪','ارتفاع ٪'][i],+(l[k]*100).toFixed(2),'number','step=".5"')).join('')}
 ${input('langle','چرخش',l.angle,'range','min="-180" max="180"')}${input('lalpha','شفافیت',l.alpha,'range','min="0" max="1" step=".01"')}
 ${art?input('lcrop','برش از مرکز',l.crop||0,'range','max="89"')+input('lbright','روشنایی',l.bright??100,'range','max="200"')+input('lcontrast','کنتراست',l.contrast??100,'range','max="200"')+input('lgray','سیاه و سفید',l.gray||0,'range'):''}
 ${!text&&l.type!=='qr'?input('lradius','گردی',l.radius||0,'range','max="50"'):''}
 ${l.type!=='qr'?input('lshadow','سایه یا نور',l.shadow||0,'range','max="65"')+input('lglow','رنگ نور',l.glow||'#000000','color'):''}
 ${l.color?input('lstroke','حاشیه',l.stroke||0,'range','max="15"')+input('lstrokeColor','رنگ حاشیه',l.strokeColor||'#000000','color'):''}
 </div><div class="sp"></div>${row(btn('center','وسط‌چین','AlignCenterHorizontal','mini')+(text?btn('digits','تبدیل اعداد','Languages','mini'):'')+btn('ungroup','خروج از گروه','Ungroup','mini'))}`)
 if(l.locked)return
 let before=false
 $('#properties').oninput=e=>{
 let a=e.target,k=a.id.slice(1),v=a.value
 if(!before){remember();before=true}
 if(k==='url'&&!/^https:\/\/[^ ]+$/.test(v))return
 if(['number','range'].includes(a.type)){if(!v)return;v=+v
 if(['x','y','w','h'].includes(k))v=Math.max(['w','h'].includes(k)?.01:-1,Math.min(2,v/100))
 if(k==='sz')v=Math.max(.001,v/current.h);if(k==='leading')v=Math.max(.6,v)}
 l[k]=v;paint();autosave()
 }
 $('#properties').onchange=()=>before=false
}
async function paint(){
 let c=$('#design'),p=current,version=++edVersion;if(!c||!p)return
 let k=Math.min(1,(quality==='light'?720:1200)/Math.max(p.w,p.h)),temp=canvas(p.w*k,p.h*k)
 let {issues}=await render(p,temp);if(version!==edVersion||!c.isConnected)return
 c.width=temp.width;c.height=temp.height;let ctx=c.getContext('2d');ctx.drawImage(temp,0,0)
 let w=c.width,h=c.height,l=p.layers[idx];c.style.maxWidth=zoom*100+'%';c.style.maxHeight=(matchMedia('(max-width:660px)').matches?41:58)*zoom+'vh'
 if(guides){ctx.lineWidth=1.5;ctx.strokeStyle='#ffffff91';ctx.setLineDash([6,7]);ctx.strokeRect(w*.04,h*.04,w*.92,h*.92);ctx.setLineDash([])}
 if(l&&!l.hidden){ctx.translate((l.x+l.w/2)*w,(l.y+l.h/2)*h);ctx.rotate(l.angle*Math.PI/180);ctx.strokeStyle='#7bf4da';ctx.lineWidth=3;ctx.strokeRect(-l.w*w/2,-l.h*h/2,l.w*w,l.h*h);ctx.fillStyle='#7bf4da';ctx.fillRect(l.w*w/2-9,l.h*h/2-9,18,18)}
 let texts=p.layers.filter(a=>a.type==='text'&&!a.hidden)
 if(texts.some((a,i)=>texts.slice(i+1).some(b=>Math.min(a.x+a.w,b.x+b.w)-Math.max(a.x,b.x)>.01&&Math.min(a.y+a.h,b.y+b.h)-Math.max(a.y,b.y)>.01)))issues.push('هم‌پوشانی متن‌ها')
 $('#warnings').textContent=issues.join(' • ')
}
function interact(){
 let c=$('#design'),drag=null
 function pt(e){let r=c.getBoundingClientRect();return [(e.clientX-r.left)/r.width,(e.clientY-r.top)/r.height]}
 c.onpointerdown=e=>{
 let [x,y]=pt(e),a=current.layers,l=a[idx],size=l&&!l.locked&&!l.hidden&&Math.abs(l.x+l.w-x)<.035&&Math.abs(l.y+l.h-y)<.035
 if(!size){let z=a.length-1;while(z>=0){let l=a[z];if(!l.hidden&&!l.locked&&x>=l.x&&x<=l.x+l.w&&y>=l.y&&y<=l.y+l.h)break;z--}if(z<0)return;idx=z;l=a[idx]}
 remember();drag={x,y,old:clone(a),size};c.setPointerCapture(e.pointerId);props();paint()
 }
 c.onpointermove=e=>{if(!drag)return
 let [x,y]=pt(e),dx=x-drag.x,dy=y-drag.y,l=current.layers[idx],old=drag.old[idx]
 if(drag.size){l.w=Math.max(.03,old.w+dx);l.h=Math.max(.03,old.h+dy)}
 else{if(guides){if(Math.abs(old.x+dx+l.w/2-.5)<.013)dx=.5-l.w/2-old.x;if(Math.abs(old.y+dy+l.h/2-.5)<.013)dy=.5-l.h/2-old.y}
 current.layers.forEach((v,i)=>{if(!v.locked&&(i===idx||v.group&&v.group===l.group)){v.x=drag.old[i].x+dx;v.y=drag.old[i].y+dy}})}
 paint()}
 c.onpointerup=c.onpointercancel=()=>{drag=null;props();autosave()}
}
function change(fn){let a=current.layers,l=a[idx];if(l?.locked)throw Error('لایه قفل است');remember();fn(l,a);idx=Math.max(0,Math.min(idx,a.length-1));props();paint();autosave()}
function addLayer(d){remember();current.layers.push({type:'image',role:'رسانه',x:.25,y:.3,w:.5,h:.4,alpha:1,angle:0,manual:true,...d});idx=current.layers.length-1;if(modal.open)modal.close();editor();autosave()}
function historyStep(a,b){if(!a.length)return;b.push(clone(doc));doc=a.pop();scene=Math.min(scene,(doc.clips?.length||1)-1);editor();autosave()}
let mediaSound
function stopPlay(){playing=false;try{player?.stop()}catch{}}
function timeline(){
 let m=doc,c=m.clips[scene]
 show(`<div class="between">${btn('go','پروژه‌ها','ArrowRight','','projects')}${btn('export','رندر نهایی','Download','primary')}</div><div class="sp"></div><div class="split"><div class="stagebox"><div class="stage"><canvas id="movie"></canvas></div><input id="playhead" type="range" min="0" max="${duration(m)}" step=".02" value="${ts}"><div class="between">${btn('play','پخش / مکث','Play')}<small id="clock" dir="ltr"></small>${btn('sceneEdit','ویرایش لایه‌ها','Layers')}</div><div class="timeline" id="strip"></div><div class="hint">زمان هر کلیپ با انتخاب آن قابل تغییر است. برای جابه‌جایی از فلش‌ها استفاده کن.</div></div>
 <div class="panel stack"><h3>کلیپ ${fa(scene+1)} از ${fa(m.clips.length)}</h3>
 ${row(btn('sceneAdd','صحنه','Plus')+btn('sceneCopy','کپی','Copy')+btn('sceneLeft','','ArrowLeft')+btn('sceneRight','','ArrowRight')+btn('sceneDrop','','Trash2','danger')+btn('undo','','Undo2')+btn('redo','','Redo2'))}
 <div class="form" id="timing">${input('dur','زمان کلیپ',+c.duration.toFixed(2),'number','min=".25" step=".25"')+sel('mode','نوع حرکت',object(['محو نرم','عبور افقی','زوم','محو و چرخش','عبور و چرخش','زوم عمیق']),c.mode)+sel('speed','سرعت کل',[.5,.75,1,1.25,1.5,2],m.speed)+sel('fps','فریم در ثانیه',[6,10,12,15,24,25,30],m.fps)+sel('sound','ترک موسیقی',{original:'ملودی استودیو',none:'بی‌صدا',...Object.fromEntries([...personal.values()].filter(x=>x.kind==='audio').map(x=>[x.id,x.name]))},m.sound)+input('volume','بلندی صدا',m.volume,'range','step=".05" min="0" max="1"')+input('loops','تکرار GIF • صفر دائمی',m.loops)+sel('colors','رنگ‌های GIF',[64,128,192,256],m.colors||192)}</div>
 ${row(btn('upload','افزودن فایل','Import')+btn('save','ذخیره','Save')+btn('project','فایل پروژه','Package')+btn('rescale','ابعاد','Ratio'))}</div></div>`)
 let strip=$('#strip')
 m.clips.forEach((v,i)=>{let b=document.createElement('button');b.dataset.do='scene';b.dataset.v=i;b.className=i===scene?'active':'';b.style.width=Math.max(88,Math.min(200,v.duration*24))+'px';b.innerHTML='<img><small>'+Math.round(v.duration*100)/100+' s</small>';strip.append(b);thumbnail(v.project).then(blob=>{let u=URL.createObjectURL(blob),im=b.firstChild;im.onload=()=>URL.revokeObjectURL(u);im.src=u}).catch(error)})
 strip.scrollLeft=Math.max(0,strip.children[scene].offsetLeft-strip.offsetLeft-30)
 $('#timing').onchange=()=>{remember();c.duration=Math.min(600,Math.max(.25,num('dur')));c.mode=num('mode');m.speed=num('speed');m.volume=num('volume');m.sound=val('sound');m.fps=num('fps');m.loops=Math.max(0,num('loops'));m.colors=num('colors');seekScene();autosave()}
 $('#playhead').oninput=()=>{stopPlay();ts=num('playhead');paintMovie()};paintMovie()
}
function seekScene(){ts=(doc.clips.slice(0,scene).reduce((a,c)=>a+c.duration,0)+Math.min(.7,doc.clips[scene].duration/2))/doc.speed;editor()}
async function paintMovie(){let c=$('#movie');if(!c)return;let r=Math.min(1,780/Math.max(doc.w,doc.h));c.width=doc.w*r;c.height=doc.h*r;$('#clock').textContent=ts.toFixed(1)+' / '+duration(doc).toFixed(1)+' s';$('#playhead').value=ts;await frame(doc,c,ts)}
async function play(){if(playing)return stopPlay()
 if(ts>=duration(doc)-.1)ts=0
 mediaSound=mediaSound||new AudioContext();await mediaSound.resume();player=mediaSound.createBufferSource();player.buffer=await score(doc);player.connect(mediaSound.destination);let start=performance.now()/1000-ts;player.start(0,ts);playing=true
 while(playing&&$('#movie')){ts=Math.min(duration(doc),performance.now()/1000-start);await paintMovie();if(ts>=duration(doc))break;await tick(18)}
 stopPlay()
}
async function exportNow(){
 let fmt=val('exportfmt'),p=clone(doc),b=+val('bleed')||0
 if(running)throw Error('صف در حال اجراست')
 if(!p.clips){
 let c=(await render(p)).canvas
 if(!qrOK(p,c)&&!confirm('کد در این اندازه قابل خواندن نیست. با همین وضعیت ذخیره شود؟'))return
 }
 modal.close();running=true;paused=stop=false;stopPlay();progress(0,'در حال رندر')
 try{
 let out=await exportFile(p,fmt,async f=>{progress(f,'در حال رندر');await guard()},Math.min(15,Math.max(0,b)))
 await guard();await persist();p.id=id();let a=await record(p,out,fmt);info.unshift(a);await save(out,'Divan-'+a.id+'.'+fmt);notify('خروجی به گالری اضافه شد')
 }finally{running=false;$('#progress').hidden=true}
}

function patterns(){
 show(title('۱۲۰ پس‌زمینه در ۲۴ خانواده',btn('unlockbg','انتخاب خودکار','Shuffle'))+'<div class="grid bank">'+Array.from({length:120},(_,i)=>`<button class="card" data-do="pattern" data-v="${i}"><canvas width="216" height="216"></canvas><h3>${styles[i%24]} ${fa(i+1)}</h3></button>`).join('')+'</div>')
 $$('.bank canvas').forEach((c,i)=>backdrop(c.getContext('2d'),{pal:Math.floor(i/24)*3+i%3,style:i%24,seed:i*911+1}))
}
const typeNames={image:'تصویر',video:'ویدیو',audio:'صدا',font:'قلم',application:'سایر'}
function resources(){
 return [...personal.values()].map(m=>({k:m.id,n:m.name,cat:typeNames[m.kind],kind:m.kind})).concat(files.filter(k=>k!=='small.png').map(k=>{
 let char=characters.find(v=>k===v.id+'.webp'),g=games[k.split('.')[0]],cat=char?'آواتار':k.endsWith('.svg')?'آیکون':k.endsWith('.png')&&k!=='divan.png'?'محیط':k==='backdrop.webp'?'تصویر':'لوگو'
 return {k,n:char?.name_fa||g?.[0]||({home:'خانه',games:'بازی‌ها',divan:'دیوان امتیاز',settings:'تنظیمات'})[k.split('.')[0]]||k.replace('panto_topic_','موضوع ').split('.')[0],cat,kind:'image'}
 }))
}
function library(){
 let cats=['همه','شخصی','محبوب','لوگو','آواتار','محیط','آیکون','تصویر','قلم','ویدیو','صدا','سایر']
 let html=`<div class="stack"><div class="between"><strong>${fa(personal.size)} فایل شخصی</strong>${btn('upload','افزودن فایل','Import','primary')}</div><input id="query" placeholder="جست‌وجو در منابع…" value="${esc(query)}"><div class="scroll">${cats.map(c=>btn('category',c,'',category===c?'active':'',c)).join('')}</div><div id="assets" class="grid bank"></div></div>`
 if(activeBank)dialog('منابع و فایل‌ها',html);else show(html)
 $('#query').oninput=e=>{query=e.target.value;assetGrid()};assetGrid()
}
function assetGrid(){
 let list=resources().filter(({k,n,cat})=>(category==='همه'||category===cat||category==='شخصی'&&personal.has(k)||category==='محبوب'&&favorites.includes(k))&&(n+k).toLowerCase().includes(query.toLowerCase()))
 $('#assets').innerHTML=list.map(({k,n,cat,kind})=>`<div class="card" data-do="asset" data-v="${esc(k)}">${kind==='image'?`<img loading="lazy" src="${personal.has(k)?urlFor(k,personal.get(k).blob):'art/'+k}" style="${cat==='آیکون'?'background:#e8e5f6;padding:14px':''}">`:`<div class="empty" style="font-family:${kind==='font'?k:'Vazir'}">${kind==='font'?'دیوان Aa':cat}</div>`}<h3>${esc(n)}</h3>${btn('fav','',favorites.includes(k)?'Star':'Heart',favorites.includes(k)?'active':'',k)}</div>`).join('')||'<p class="full">فایلی پیدا نشد.</p>'
}
async function asset(k){
 let m=personal.get(k),{n,kind}=resources().find(a=>a.k===k)
 if(activeBank&&['image','video'].includes(kind))return addLayer({src:k,role:n})
 if(activeBank&&kind==='font'){let l=current.layers[idx];if(l?.type==='text'){modal.close();change(l=>l.font=k)}else addLayer({...textLayer(),font:k});return}
 let u=m?urlFor(k,m.blob):'art/'+k
 let media=kind==='image'?`<img class="large" src="${u}">`:kind==='audio'?`<audio class="wide" controls src="${u}"></audio>`:kind==='video'?`<video controls src="${u}"></video>`:kind==='font'?`<h2 style="font-family:${k}">دیوان امتیاز • ۱۲۳ • Studio Pro</h2>`:'<p>فایل نگهداری شده است. پیش‌نمایش ندارد.</p>'
 dialog(n,media+row((m?.colors||[]).map(c=>`<button class="swatch" style="background:${c}" data-do="swatch" data-v="${c}"></button>`).join(''))+row((kind==='image'?btn('usebg','پس‌زمینهٔ ثابت','Wallpaper','',k)+btn('useimage','طرح جدید','Image','',k):'')+btn('saveAsset','دریافت فایل','Download','',k)+(m?btn('removeMedia','حذف','Trash2','danger',k):'')))
}
let importBusy=false
async function importFiles(list){
 if(importBusy)return;importBusy=true
 let n=0,skip=0,last,failed=0
 try{
 for(let file of list){
 try{
 if(file.size>134217728)throw Error('فایل بیش از ۱۲۸ مگابایت است')
 if(/\.divan$/i.test(file.name)){let p=await unpack(new Uint8Array(await file.arrayBuffer()));await editCopy(p);return}
 if(/\.zip$/i.test(file.name)){let entries=archive(new Uint8Array(await file.arrayBuffer()))
 for(let [name,v] of Object.entries(entries)){let m=await ingest(new Blob([v]),name);if(m){n++;last=m}else skip++;if(n%5===0)await tick()}}
 else{let m=await ingest(file);if(m){n++;last=m}else skip++}
 }catch(e){console.warn(e);failed++}
 }
 if(modal.open)modal.close();activeBank=false;query='';category='شخصی'
 if(page==='editor'){
 if(!doc.clips||editScene){if(n===1&&['image','video'].includes(last.kind))addLayer({src:last.id,role:last.name})
 else if(n===1&&last.kind==='font'&&current.layers[idx]?.type==='text')change(l=>l.font=last.id)
 else editor()}
 else{if(n===1&&last.kind==='audio'){remember();doc.sound=last.id;autosave()}editor()}
 }else if(page!=='ai')await go('library')
 notify(fa(n)+' اضافه شد • '+fa(skip)+' تکراری • '+fa(failed)+' ناموفق')
 }finally{importBusy=false}
}
function connections(){
 show(title('تولید هوشمند ترکیبی')+`<div class="split"><div class="panel stack"><h3>موتور داخلی + انتقال دستی</h3><p>تولید محلی فعال است. اتصال مستقیم حساب فعال نیست. متن را کپی کن، منابع را با انتخاب خودت به سرویس بفرست و نتیجه را وارد کن.</p>${sel('service','سرویس',{chat:'ChatGPT',gem:'Gemini',canva:'Canva Pro'},'chat')+sel('subject','موضوع',gamesList,'home')}<textarea id="prompt" rows="7"></textarea>${row(btn('copyPrompt','کپی متن','Copy','primary')+btn('external','باز کردن سرویس','ExternalLink')+btn('kit','بستهٔ برند و CSV','Archive'))}</div><div class="panel stack"><h3>برگرداندن نتیجه</h3>${btn('upload','وارد کردن فایل','Import')}<textarea id="reply" rows="6" placeholder="تیتر در سطر اول و توضیح در سطر دوم"></textarea>${btn('combine','ساخت طرح با متن','Sparkles','primary')}<p class="hint">هیچ اطلاعاتی به‌صورت خودکار ارسال نمی‌شود. نتیجهٔ سرویس بیرونی را پیش از انتشار بازبینی کن.</p></div></div>`)
 let prompt=()=>{let k=val('subject')||'home',t=bank[k][Math.floor(Math.random()*40)]
 $('#prompt').value='برای دیوان امتیاز ۵.۶.۲۰ و موضوع «'+games[k][0]+'» '+(val('service')==='canva'?'یک پوستر فارسی با فضای خالی کافی برای لوگو و تصویر اصلی و کد دانلود بساز.':'یک تیتر طبیعی زیر ۲۸ حرف و یک زیرتیتر زیر ۴۸ حرف در دو سطر بنویس.')+' از این نمونه ایده بگیر و قابلیت تازه‌ای اختراع نکن.\n'+t.title+'\n'+t.sub+'\n'+cfg.url}
 $('#subject').onchange=$('#service').onchange=prompt;prompt()
}
async function kit(){
 let data={},rows=['title,subtitle,game,link']
 for(let [k,texts] of Object.entries(bank))for(let t of texts)rows.push([t.title,t.sub,games[k][0],cfg.url].map(s=>'"'+s+'"').join(','))
 data['brand.csv']=strToU8('\ufeff'+rows.join('\r\n'));data['colors.json']=strToU8(JSON.stringify(palettes))
 for(let path of ['noto.woff2','vazir.woff2','noto-license.txt','vazir-license.txt',...files.filter(s=>s.endsWith('.png')||Object.keys(games).includes(s.split('.')[0])).map(k=>'art/'+k)])data[path]=new Uint8Array(await (await fetch(path)).arrayBuffer())
 await save(new Blob([zipSync(data,{level:0})],{type:'application/zip'}),'Divan-Brand.zip')
}
function settings(){
 show(title('تنظیمات استودیو')+`<section class="panel stack">${sel('appearance','پوسته',{dark:'تیره',light:'روشن',royal:'سلطنتی',green:'جنگل زمرد'},document.body.dataset.theme)+sel('quality','حافظه و پیش‌نمایش',{light:'سبک • پیش‌نمایش ۷۲۰',normal:'معمولی • پیش‌نمایش ۱۲۰۰'},quality)}<p class="hint">ابعاد خروجی با حالت سبک تغییر نمی‌کند. حافظهٔ اعلام‌شدهٔ دستگاه • ${navigator.deviceMemory?fa(navigator.deviceMemory)+' گیگابایت':'نامشخص'}<br>پروژه‌ها روی همین دستگاه ذخیره می‌شوند. قبل از پاک کردن برنامه یا داده‌های مرورگر، فایل پروژه را بگیر.</p>
 ${row((window.Divan?btn('light','ساخت سریع اندروید','Smartphone'):'')+btn('cache','پاک کردن کش رندر','Brush')+btn('reset','بازنشانی تنظیمات تولید','RotateCcw')+jump('ai','اتصال به سرویس‌ها'))}</section><section class="panel stack"><h3>دربارهٔ نسخهٔ ۰.۱.۰</h3><p>منابع رسمی دیوان امتیاز ۵.۶.۲۰ • ساخت ۴۷</p><p>برای وارد کردن فونت، عکس، آواتار، ویدیو، صدا، GIF یا بستهٔ ZIP از دکمهٔ + استفاده کن. فایل‌های ناشناخته در «سایر» بایگانی می‌شوند.</p><p id="caps" class="hint"></p></section>`)
 $('#caps').textContent='رمزگذار مرورگر '+(window.VideoEncoder?'شناسایی شد. پشتیبانی از هر فرمت هنگام رندر بررسی می‌شود.':'در دسترس نیست. از نسخهٔ وب روی کروم جدید استفاده کن.')+' • '+(window.ImageDecoder?'رمزگشایی فریم GIF در دسترس است.':'زمان‌بندی GIF به مرورگر وابسته است.')
 $('#appearance').onchange=()=>{document.body.dataset.theme=val('appearance');localStorage.theme=val('appearance')}
 $('#quality').onchange=()=>{quality=localStorage.quality=val('quality')}
}
function textLayer(){return {type:'text',role:'متن',t:'متن دلخواه',x:.1,y:.42,w:.8,h:.12,sz:.068,color:palettes[current.pal][3],font:'Vazir',weight:800,align:'center',leading:1.28}}
function shape(type){addLayer({type,role:'شکل',color:palettes[current.pal][5],radius:7})}
const settingsSave=async()=>put('prefs','config',cfg)
async function setBackground(src){cfg.bgSrc=src;cfg.bg=-1;await settingsSave();await go('auto')}
function openURL(u){if(window.Divan)Divan.openWeb(u);else window.open(u,'_blank','noopener,noreferrer')}
async function copyTo(s){if(window.Divan)Divan.copyText(s);else await navigator.clipboard.writeText(s);notify('کپی شد')}
function sceneAction(fn){remember();fn(doc.clips);seekScene();autosave()}
Object.assign(actions,{
 go,close:()=>modal.close(),mode:s=>{let [k,t]=s.split(',');modeKind=t==='طراحی دستی'?'پوستر':t;return go(k)},example:i=>openDoc(example(+i)),motionTemplate:i=>{presetTheme=+i;return go('film')},
 quick:()=>startBatch({...defaults}),count:i=>$('#count').value=i,saveconfig:async()=>{cfg=options();await settingsSave();notify('تنظیمات ذخیره شد')},
 start:()=>{let o=options()
 if(page==='new')return openDoc(clone(draft))
 if(page==='film'){let m=movie(o,o.sec,o.theme);m.fps=o.fps;m.fmt=o.fmt;return openDoc(m)}
 return startBatch(o)},
 startBatch:()=>startBatch(options()),blank:()=>{let p=generate(options());p.layers=[];p.name='بوم جدید';return openDoc(p)},
 pause:()=>{paused=!paused;if(!running&&job){paused=false;run().catch(error)}else $('[data-do=pause]').textContent=paused?'ادامه':'مکث'},
 cancel:async()=>{stop=true;paused=false;if(!running){job=null;await del('prefs','queue');$('#progress').hidden=true}},
 view,select:()=>{picking=!picking;gallery()},all:()=>{select=new Set(info.filter(a=>page==='projects'||a.fmt).map(a=>a.id));picking=true;gallery()},unselect:()=>{select.clear();picking=false;gallery()},
 zip:async()=>{notify('در حال بسته‌بندی…');await save(await bundle(select.size?selItems():info.filter(a=>a.fmt)),'Divan-'+Date.now()+'.zip')},
 compare:async()=>{let items=selItems();if(items.length<2||items.length>6)throw Error('بین دو تا شش طرح انتخاب کن');dialog('مقایسه','<div class="grid" id="compare"></div>');cardsFor(items,$('#compare'))},
 drop:()=>drop(selItems()),delete:k=>drop([byId(k)]),edit:async k=>{let p=await get('scenes',k);return byId(k).fmt||byId(k).isTemplate?editCopy(p):openDoc(p)},
 duplicate:async k=>editCopy(await get('scenes',k)),variation:async k=>{let p=await get('scenes',k);return openDoc(generate({...p.options,game:p.game,size:'سفارشی',width:p.w,height:p.h,pal:p.pal,layout:p.layout},0,Date.now()))},
 download:async k=>save(await get('output',k),'Divan-'+k+'.'+byId(k).fmt),share:async k=>save(await get('output',k),'Divan-'+k+'.'+byId(k).fmt,true),pack:async k=>save(await pack(await get('scenes',k)),'Divan-'+k+'.divan'),
 addText:()=>addLayer(textLayer()),rect:()=>shape('rect'),circle:()=>shape('circle'),addQR:()=>addLayer({type:'qr',role:'کد دانلود',url:cfg.url,w:.3,h:.3}),
 choose:()=>{activeBank=true;category='همه';query='';library()},
 layer:i=>{idx=+i;props();paint()},lock:i=>{remember();let l=current.layers[i];l.locked=!l.locked;props();autosave()},hide:i=>{remember();let l=current.layers[i];l.hidden=!l.hidden;props();paint();autosave()},
 up:()=>change((l,a)=>{if(idx<a.length-1){a.splice(idx,1);a.splice(++idx,0,l)}}),down:()=>change((l,a)=>{if(idx>0){a.splice(idx,1);a.splice(--idx,0,l)}}),
 copy:()=>change((l,a)=>{a.push({...l,manual:true,x:l.x+.02,y:l.y+.02});idx=a.length-1}),remove:()=>change((l,a)=>a.splice(idx,1)),
 center:()=>change(l=>l.x=(1-l.w)/2),digits:()=>change(l=>l.t=/[۰-۹]/.test(l.t)?l.t.replace(/[۰-۹]/g,d=>'۰۱۲۳۴۵۶۷۸۹'.indexOf(d)):fa(l.t)),
 group:()=>dialog('انتخاب لایه‌ها',current.layers.map((l,i)=>check('group'+i,esc(l.t||l.role),i===idx)).join('')+btn('makeGroup','گروه‌بندی','Group','primary')),
 makeGroup:()=>{let g=id();remember();current.layers.forEach((l,i)=>{if($('#group'+i).checked&&!l.locked)l.group=g});modal.close();props();autosave()},ungroup:()=>change(l=>delete l.group),
 undo:()=>historyStep(prev,redo),redo:()=>historyStep(redo,prev),zoom:v=>{zoom=Math.min(3,Math.max(.5,zoom+Number(v)));editor()},guides:()=>{guides=!guides;editor()},focus:()=>document.body.classList.toggle('focus'),
 rename:()=>dialog('نام پروژه',input('newname','نام',doc.name,'text')+btn('named','ثبت','Save')),named:()=>{remember();doc.name=val('newname').slice(0,100);modal.close();editor();autosave()},
 save:async()=>{await persist();notify('پروژه ذخیره شد')},project:async()=>save(await pack(doc),'Divan-'+doc.id+'.divan'),
 template:async()=>{let p=clone(doc);p.id=id();let a=await record(p,null,'','',true);info.unshift(a);notify('قالب ذخیره شد')},
 animate:()=>openDoc(movie({},5,0,Date.now(),doc)),
 bg:()=>dialog('پس‌زمینه','<div class="form">'+sel('bgPal','پوسته',object(palettes,x=>x[0]),current.pal)+sel('bgStyle','سبک',object(styles),current.style)+sel('bgImage','تصویر شخصی',{'':'پارامتریک',...Object.fromEntries([...personal.values()].filter(m=>m.kind==='image').map(m=>[m.id,m.name]))},current.bgSrc)+btn('setbg','اعمال','Check','primary')+'</div>'),
 setbg:()=>{remember();current.pal=num('bgPal');current.style=num('bgStyle');current.bgSrc=val('bgImage');modal.close();editor();autosave()},
 rescale:()=>{dialog('تغییر ابعاد',sel('news','پیش‌تنظیم',Object.keys(sizes).slice(1),'سفارشی')+'<div class="form">'+input('neww','عرض',doc.w)+input('newh','ارتفاع',doc.h)+'</div>'+row(btn('sizeApply','بازچینی','Ratio','primary')));$('#news').onchange=()=>{let s=sizes[val('news')];if(s!=='custom'){let [w,h]=s.split('x');$('#neww').value=w;$('#newh').value=h}}},
 sizeApply:()=>{let w=num('neww'),h=num('newh');remember();if(doc.clips){for(let c of doc.clips)resize(c.project,w,h);doc.w=w;doc.h=h}else resize(doc,w,h);modal.close();editor();autosave()},
 export:()=>dialog('خروجی بدون واترمارک',sel('exportfmt','نوع فایل',doc.clips?['mp4','gif','webm']:['png','jpg','webp','pdf','svg'],doc.fmt||doc.options?.fmt||'mp4')+(!doc.clips?input('bleed','حاشیهٔ برش PDF به میلی‌متر',3)+'<p class="hint">برای A4 از ابعاد ۲۴۸۰ × ۳۵۰۸ استفاده کن. شکل‌های ساده در SVG برداری می‌مانند.</p>':'')+row(btn('exportNow','رندر و ذخیره','Download','primary'))),exportNow,
 scene:i=>{scene=+i;seekScene()},sceneEdit:()=>{editScene=true;editor()},returnScene:()=>{editScene=false;editor()},sceneAdd:()=>sceneAction(a=>a.splice(++scene,0,{duration:5,mode:0,project:generate({size:'سفارشی',width:doc.w,height:doc.h})})),
 sceneCopy:()=>sceneAction(a=>{let c=clone(a[scene]);a.splice(++scene,0,c)}),sceneDrop:()=>sceneAction(a=>{if(a.length>1){a.splice(scene,1);scene=Math.min(scene,a.length-1)}}),
 sceneLeft:()=>sceneAction(a=>{if(scene>0){let c=a.splice(scene,1)[0];a.splice(--scene,0,c)}}),sceneRight:()=>sceneAction(a=>{if(scene<a.length-1){let c=a.splice(scene,1)[0];a.splice(++scene,0,c)}}),play,
 upload:()=>$('#upload').click(),category:t=>{category=t;library()},fav:async k=>{favorites=favorites.includes(k)?favorites.filter(x=>x!==k):[...favorites,k];await put('prefs','favorites',favorites);assetGrid()},asset,
 saveAsset:async k=>{let m=personal.get(k);await save(m?m.blob:await (await fetch('art/'+k)).blob(),m?.name||k)},removeMedia:async k=>{for(let a of info)if(dependencies(await get('scenes',a.id)).includes(k))throw Error('این فایل در پروژهٔ '+a.name+' استفاده شده است');if(confirm('فایل شخصی حذف شود؟')){await removeMedia(k);if(cfg.bgSrc===k){cfg.bgSrc='';await settingsSave()}release();modal.close();library()}},
 usebg:setBackground,clearbg:()=>setBackground(''),useimage:async k=>{let p=generate();p.layers=[];await openDoc(p);addLayer({src:k})},swatch:c=>copyTo(c),
 pattern:async i=>{Object.assign(cfg,{bg:+i,pal:-1,style:-1,bgSrc:''});await settingsSave();go('auto')},unlockbg:async()=>{Object.assign(cfg,{bg:-1,pal:-1,style:-1,bgSrc:''});await settingsSave();go('auto')},
 copyPrompt:()=>copyTo(val('prompt')),external:()=>openURL({chat:'https://chatgpt.com/',gem:'https://gemini.google.com/',canva:'https://www.canva.com/'}[val('service')]),kit,
 combine:()=>{let [title,sub]=val('reply').trim().split('\n');if(!title)throw Error('تیتر را وارد کن');return openDoc(generate({...defaults,title,sub,game:val('subject')}))},
 light:()=>Divan.openLight(),cache:()=>{flush();release();notify('کش رندر پاک شد')},reset:async()=>{cfg={...defaults};await settingsSave();notify('تنظیمات تولید به حالت اول برگشت')}
})
document.addEventListener('click',e=>{let b=e.target.closest('[data-do]');if(!b)return;let fn=actions[b.dataset.do];if(fn)Promise.resolve().then(()=>fn(b.dataset.v)).catch(error)})
$('#upload').onchange=e=>{let f=[...e.target.files];e.target.value='';importFiles(f).catch(error)}
window.addEventListener('unhandledrejection',e=>error(e.reason||Error('خطای پردازش')))
window.studioBack=()=>{if(modal.open)modal.close();else if(editScene&&page==='editor')actions.returnScene();else if(page!=='home')go('home');else return false;return true}
window.addEventListener('pagehide',()=>{if(doc)persist()})
if(!CanvasRenderingContext2D.prototype.roundRect)CanvasRenderingContext2D.prototype.roundRect=function(x,y,w,h,r){r=Math.min(Array.isArray(r)?r[0]:r,w/2,h/2);this.moveTo(x+r,y);this.arcTo(x+w,y,x+w,y+h,r);this.arcTo(x+w,y+h,x,y+h,r);this.arcTo(x,y+h,x,y,r);this.arcTo(x,y,x+w,y,r);this.closePath()}
async function init(){
 document.body.dataset.theme=localStorage.theme||'dark';quality=localStorage.quality||(navigator.deviceMemory<=4?'light':'normal')
 if(!window.Divan&&'serviceWorker'in navigator)navigator.serviceWorker.register('./sw.js').catch(console.warn)
 await Promise.all([boot(),document.fonts.load('900 30px Vazir'),document.fonts.load('700 30px Noto')])
 cfg={...cfg,...await get('prefs','config')};favorites=await get('prefs','favorites')||[];await refresh();await go('home')
 job=await get('prefs','queue');if(job){paused=true;progress(job.i/job.o.count,'صف ذخیره‌شده • '+fa(job.i)+' آماده')}
}
init().catch(e=>{app.textContent='راه‌اندازی انجام نشد. '+e.message;console.error(e)})
