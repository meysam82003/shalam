import fs from 'node:fs'
import crypto from 'node:crypto'
let paths=fs.readdirSync('www',{recursive:true}).filter(x=>fs.statSync('www/'+x).isFile()&&!['sw.js','engine.js','core.html'].includes(x))
let key='ds-'+crypto.createHash('sha256').update(paths.map(x=>crypto.createHash('sha256').update(fs.readFileSync('www/'+x)).digest('hex')).join()).digest('hex').slice(0,14)
fs.writeFileSync('www/sw.js',`const key='${key}',files=${JSON.stringify(paths)}
self.addEventListener('install',e=>e.waitUntil((async()=>{let c=await caches.open(key);for(let i=0;i<files.length;i+=8)await c.addAll(files.slice(i,i+8));await self.skipWaiting()})()))
self.addEventListener('activate',e=>e.waitUntil((async()=>{for(let k of await caches.keys())if(k.startsWith('ds-')&&k!==key)await caches.delete(k);await self.clients.claim()})()))
self.addEventListener('fetch',e=>{let u=new URL(e.request.url);if(e.request.method==='GET'&&u.origin===location.origin)e.respondWith(caches.open(key).then(async c=>await c.match(u.pathname.endsWith('/')?'index.html':e.request,{ignoreSearch:true})||fetch(e.request)))})`)
