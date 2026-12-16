// Optional, single-user loopback server. Credentials and grant live only in server memory.
import {bank,games,links} from './catalog.js'
import http from 'node:http'
import fs from 'node:fs/promises'
import path from 'node:path'
import {fileURLToPath} from 'node:url'
import {randomBytes,createHash} from 'node:crypto'
const root=fileURLToPath(new URL('./www/',import.meta.url))
const host='127.0.0.1:4821',origin='http://'+host,redirect=origin+'/callback'
const client=process.env.CANVA_CLIENT_ID,secret=process.env.CANVA_CLIENT_SECRET
const base='https://api.canva.com/rest/v1/'
const states=new Map(),rand=()=>randomBytes(48).toString('base64url')
const scope='design:meta:read design:content:read design:content:write brandtemplate:meta:read'
const basic='Basic '+Buffer.from(client+':'+secret).toString('base64')
const sleep=n=>new Promise(r=>setTimeout(r,n))
async function request(endpoint,token,body){
 const res=await fetch(base+endpoint,{method:body?'POST':'GET',signal:AbortSignal.timeout(24000),redirect:'error',headers:{Authorization:token?'Bearer '+token:basic,'Content-Type':token?'application/json':'application/x-www-form-urlencoded'},body:body&&(token?JSON.stringify(body):new URLSearchParams(body))})
 if(!res.ok)throw Error('Canva HTTP '+res.status+(res.status===429?' • '+(res.headers.get('retry-after')||60)+'s':''))
 return res.status===204?{}:await res.json()
}
async function auth(session){
 if(!session.token)throw Error('ابتدا وارد حساب شوید')
 if(Date.now()>session.until){let grant=await request('oauth/token',null,{grant_type:'refresh_token',refresh_token:session.token.refresh_token})
 session.token=grant;session.until=Date.now()+1000*(grant.expires_in-60)}
 return session.token.access_token
}
async function job(type,token,payload){
 let {job}=await request(type,token,payload)
 for(let i=0;i<60&&job.status==='in_progress';i++){await sleep(2500);job=(await request(type+'/'+encodeURIComponent(job.id),token)).job}
 if(job.status!=='success')throw Error('Canva • '+(job.error?.code||job.status))
 return job
}
function safeID(v){if(!/^[a-zA-Z0-9_-]{2,130}$/.test(v||''))throw Error('شناسهٔ نامعتبر');return v}
function safeURL(s){if(!s)return null;let u=new URL(s);return u.protocol==='https:'?s:null}
const types={html:'text/html',js:'application/javascript',css:'text/css',json:'application/json',png:'image/png',woff2:'font/woff2',webmanifest:'application/manifest+json',svg:'image/svg+xml',webp:'image/webp'}
const server=http.createServer(async(req,res)=>{
 res.setHeader('Cache-Control','no-store');res.setHeader('Referrer-Policy','no-referrer');res.setHeader('X-Content-Type-Options','nosniff');res.setHeader('X-Frame-Options','DENY')
 function json(data,code=200){res.writeHead(code,{'Content-Type':'application/json;charset=utf-8'});res.end(JSON.stringify(data))}
 function go(loc){res.writeHead(303,{Location:loc});res.end()}
 try{
 if(req.headers.host!==host||req.headers.origin&&req.headers.origin!==origin&&req.method!=='GET')return json({},403)
 let u=new URL(req.url,origin),route=u.pathname
 for(let [k,s] of states)if(s.expires<Date.now())states.delete(k)
 let key=req.headers.cookie?.match(/(?:^|; )divan=([a-z0-9_-]+)/i)?.[1],session=states.get(key)
 if(route==='/canva.js'){res.writeHead(200,{'Content-Type':'application/javascript'});res.end(await fs.readFile(new URL('./canva.js',import.meta.url)));return}
 if(route==='/callback'){
 if(!session?.state||session.state!==u.searchParams.get('state')||session.deadline<Date.now()||!u.searchParams.get('code'))return json({error:'Invalid or expired OAuth state'},400)
 delete session.state
 let grant=await request('oauth/token',null,{grant_type:'authorization_code',code:u.searchParams.get('code'),code_verifier:session.verifier,redirect_uri:redirect})
 delete session.verifier;session.token=grant;session.until=Date.now()+1000*(grant.expires_in-60)
 return go('/#canva')
 }
 if(route==='/canva'){
 if(req.method!=='POST'||req.headers.origin!==origin||req.headers['content-type']!=='application/json')return json({},403)
 let raw='';for await(let c of req){raw+=c;if(raw.length>16000)return json({},413)}
 const b=JSON.parse(raw)
 if(b.action==='status')return json({enabled:!!(client&&secret),connected:!!session?.token})
 if(!client||!secret)return json({error:'Canva is not configured'},503)
 if(b.action==='login'){
 const k=rand(),v=rand(),state=rand(),challenge=createHash('sha256').update(v).digest('base64url')
 states.set(k,{verifier:v,state,expires:Date.now()+6*3600000,deadline:Date.now()+600000})
 res.setHeader('Set-Cookie','divan='+k+'; HttpOnly; SameSite=Lax; Path=/; Max-Age=21600')
 return json({url:'https://www.canva.com/api/oauth/authorize?'+new URLSearchParams({response_type:'code',client_id:client,scope,state,redirect_uri:redirect,code_challenge:challenge,code_challenge_method:'S256'})})
 }
 if(!session?.token)return json({error:'اتصال فعال نیست'},401)
 if(b.action==='logout'){
 let ok=true;try{await request('oauth/revoke',null,{token:session.token.refresh_token||session.token.access_token})}catch{ok=false}
 states.delete(key);res.setHeader('Set-Cookie','divan=; HttpOnly; Path=/; Max-Age=0');return json({ok})
 }
 if(b.action==='rows')return json({rows:Object.entries(bank).flatMap(([k,arr])=>arr.map(t=>({title:t.title,subtitle:t.sub,game:games[k][0],link:links['سایت دانلود']})))})
 let token=await auth(session)
 if(['designs','brand-templates'].includes(b.action)){
 let list=await request(b.action,token)
 return json({items:list.items.map(a=>({title:a.title,id:a.id,url:safeURL(a.urls?.edit_url||a.view_url)}))})
 }
 if(b.action==='fill'){
 let obj={};for(let k of ['title','subtitle','game','link'])obj[k]={type:'text',text:String(b[k]||'').slice(0,200)}
 let j=await job('autofills',token,{type:'create_from_brand_template',brand_template_id:safeID(b.id),title:obj.title.text,data:obj})
 let des=j.result.design;return json({id:des.id,url:safeURL(des.urls?.edit_url)})
 }
 if(b.action==='export'){
 if(!['jpg','png','pdf','gif','mp4'].includes(b.fmt))return json({},400)
 let format={type:b.fmt};if(b.fmt==='jpg')format.quality=93;if(b.fmt==='mp4')format.quality='horizontal_1080p'
 let j=await job('exports',token,{design_id:safeID(b.id),format})
 return json({urls:j.urls.map(safeURL)})
 }
 return json({},400)
 }
 if(req.method!=='GET'||!/^\/(art\/)?[a-zA-Z0-9_.-]*$/.test(route)||route.includes('..'))return json({},404)
 let f=route==='/'?'index.html':route.substring(1),content=await fs.readFile(path.join(root,f))
 if(f==='index.html')content=content.toString().replace('</body>','<script src="/canva.js"></script></body>')
 res.writeHead(200,{'Content-Type':types[f.split('.').pop()]||'text/plain'});res.end(content)
 }catch(e){if(e.code==='ENOENT')return json({},404);json({error:/^(Canva|شناسه)/.test(e.message)?e.message:'درخواست کامل نشد. مجوز و اتصال شبکه را بررسی کنید.'},502)}
})
server.listen(4821,'127.0.0.1',()=>console.log(origin))
