import fs from 'node:fs'
import {build} from 'esbuild'
const inline=path=>{
 let type=({png:'image/png',webp:'image/webp',svg:'image/svg+xml',woff2:'font/woff2',txt:'text/plain'})[path.split('.').pop()]
 return 'data:'+type+';base64,'+fs.readFileSync('www/'+path).toString('base64')
}
const paths=fs.readdirSync('www/art').filter(n=>/\.(webp|png|svg)$/.test(n)).map(n=>'art/'+n).concat(['vazir.woff2','noto.woff2','vazir-license.txt','noto-license.txt'])
const table=Object.fromEntries(paths.map(f=>[f,inline(f)]))
const css=fs.readFileSync('www/style.css','utf8').replace('url(vazir.woff2)','url('+table['vazir.woff2']+')').replace('url(noto.woff2)','url('+table['noto.woff2']+')')
let html=fs.readFileSync('www/index.html','utf8').replace('<link rel="manifest" href="manifest.webmanifest">','').replace('href="art/small.png"','href="'+table['art/small.png']+'"').replace('<link rel="stylesheet" href="style.css">','<style>'+css+'</style>')
const src=await build({entryPoints:['main.js'],bundle:true,write:false,minify:true,target:'chrome100',plugins:[{name:'portable',setup(b){
 b.onLoad({filter:/[/\\](main|engine)\.js$/},a=>{
 let code=fs.readFileSync(a.path,'utf8').replace("a.src=src.startsWith('data:')?src:'art/'+src","a.src=src.startsWith('data:')?src:embedded['art/'+src]").replaceAll("'art/'+k","embedded['art/'+k]").replace('src="art/small.png"','src="'+table['art/small.png']+'"').replaceAll("fetch(path)","fetch(embedded[path])").replace("if(!window.Divan&&'serviceWorker'in navigator)","if(false)")
 return {contents:code,loader:'js'}
 })
}}]})
let content='const embedded='+JSON.stringify(table)+';'+src.outputFiles[0].text.replace(/<\/script/gi,'<\\/script')
html=html.replace('<script src="studio.js"></script>',()=>'<script>'+content+'</script>')
fs.mkdirSync('build',{recursive:true})
fs.writeFileSync('build/Divan-Studio-Offline.html',html)
