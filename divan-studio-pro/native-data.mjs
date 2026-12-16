import QR from 'qrcode'
import {bank,links,games,palettes,characters,logo,screen} from './catalog.js'
import {writeFileSync,mkdirSync} from 'node:fs'
mkdirSync('android/offline',{recursive:true})
let keys=Object.keys(games)
let data={palettes,keys,avatars:characters.map(a=>a.id+'.webp'),topics:keys.map(k=>({name:games[k][0],logo:logo(k),shot:screen(k),texts:bank[k]}))}
writeFileSync('android/offline/catalog.json',JSON.stringify(data))
await QR.toFile('android/offline/download.png',links['سایت دانلود'],{width:492,margin:4,errorCorrectionLevel:'M'})
