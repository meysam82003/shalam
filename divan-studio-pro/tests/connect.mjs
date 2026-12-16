// No network requests to the provider. This test checks the protocol boundary.
import {strict as assert} from 'node:assert'
import {createHash} from 'node:crypto'
const host='http://127.0.0.1:4821'
const native=globalThis.fetch
process.env.CANVA_CLIENT_ID='local-test'
process.env.CANVA_CLIENT_SECRET='fixture'
let challenge
globalThis.fetch=async (url,options)=>{
 assert.ok(url.startsWith('https://api.canva.com/rest/v1/'))
 let data={}
 if(url.endsWith('/oauth/token')){
  assert.equal(createHash('sha256').update(options.body.get('code_verifier')).digest('base64url'),challenge)
  data={access_token:'access',refresh_token:'refresh',expires_in:3600}
 }else if(url.endsWith('autofills')){
  assert.equal(JSON.parse(options.body).data.game.text,'شلم')
  data={job:{status:'success',result:{design:{id:'abcd',urls:{edit_url:'https://www.canva.com/'}}}}}
 }else if(url.endsWith('/exports'))data={job:{status:'success',urls:['https://www.canva.com/']}}
 else if(!url.endsWith('revoke'))data={items:[{id:'xyz',title:'test'}]}
 return Response.json(data)
}
await import('../connect.mjs')
let cookie=''
async function call(action,params={}){
 let response=await native(host+'/canva',{method:'POST',headers:{Origin:host,'Content-Type':'application/json',Cookie:cookie},body:JSON.stringify({action,...params})})
 assert.ok(response.ok)
 if(response.headers.get('set-cookie'))cookie=response.headers.get('set-cookie').split(';')[0]
 return response.json()
}
assert.equal((await call('status')).connected,false)
let login=new URL((await call('login')).url)
challenge=login.searchParams.get('code_challenge')
let callback=state=>native(host+'/callback?code=stub&state='+state,{headers:{Cookie:cookie},redirect:'manual'})
assert.equal((await callback('invalid')).status,400)
assert.equal((await callback(login.searchParams.get('state'))).status,303)
assert.equal((await call('status')).connected,true)
assert.equal((await call('designs')).items[0].id,'xyz')
assert.equal((await call('brand-templates')).items[0].id,'xyz')
assert.equal((await call('fill',{id:'xyz',game:'شلم'})).id,'abcd')
assert.equal((await call('export',{id:'abcd',fmt:'png'})).urls.length,1)
assert.ok((await call('logout')).ok)
assert.equal((await call('status')).connected,false)
console.log('PASS mock OAuth, PKCE, bad state, list, fill, export, disconnect')
process.exit(0)
