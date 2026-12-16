import {Output,BufferTarget,Mp4OutputFormat,WebMOutputFormat,CanvasSource,AudioBufferSource,canEncodeVideo,canEncodeAudio} from 'mediabunny'
import {registerAacEncoder} from '@mediabunny/aac-encoder'
import {GIFEncoder,quantize,applyPalette} from 'gifenc'
import {canvas,generate,render,clone,id} from './engine'
import {personal,tick} from './storage'
export const templates=Array.from({length:30},(_,i)=>['مدار','درخشش','طلوع','حرکت','موج','صحنه'][i%6]+' • '+['ایرانی','شب','بلور','سلطنتی','رنگین'][Math.floor(i/6)])
export function movie(options={},sec=30,theme=0,seed=Date.now(),base){
 let count=base||options.kind==='لوگوی متحرک'?1:Math.max(1,Math.round(sec/5)),clips=[]
 let groups=[['home','shalam','menfi','panto','spy','hezartaii','dolo','mafia','league','update','pro'],['shalam','menfi','dolo','hezartaii','league'],['panto','spy','mafia','event'],['pro','league','mafia','shalam'],['event','update','home','install','spy','panto']]
 let arr=groups[Math.floor(theme/6)%5]
 for(let i=0;i<count;i++){
 let game=options.game||(i===count-1&&count>1?'install':arr[i%arr.length])
 let scene=base?clone(base):generate({...options,game,layout:(theme+i)%8,style:options.style>=0?options.style:(theme*3+i*5)%24},0,seed+i*17)
 delete scene.clips
 clips.push({project:scene,duration:sec/count,mode:(theme+i)%6})
 }
 return {id:id(),name:'تیزر • '+templates[theme],w:clips[0].project.w,h:clips[0].project.h,layers:[],pal:0,style:0,clips,volume:.7,sound:'original',speed:1,fps:24,loops:0,theme,created:Date.now()}
}
export const duration=m=>m.clips.reduce((s,c)=>s+c.duration,0)/m.speed
export async function frame(m,c,sec){
 let t=sec*m.speed,k=0
 while(t>=m.clips[k].duration&&k<m.clips.length-1){t-=m.clips[k].duration;k++}
 let {project:p,duration:d,mode}=m.clips[k],ctx=c.getContext('2d'),f=Math.min(.99999,t/d),w=c.width,h=c.height
 await render(p,c,{t:f,mode,time:t})
 if(k>0&&t<.45){
 let old=m.clips[k-1],prev=canvas(w,h);await render(old.project,prev,{t:.99,mode:old.mode,time:old.duration-.05})
 let v=Math.min(1,t/.45);v=v*v*(3-2*v);ctx.save()
 if(mode%3===0)ctx.globalAlpha=1-v
 if(mode%3===1){ctx.beginPath();ctx.rect(0,0,w*(1-v),h);ctx.clip()}
 if(mode%3===2){ctx.translate(w*.5,h*.5);ctx.scale(1+v*.17,1+v*.17);ctx.translate(-w*.5,-h*.5);ctx.globalAlpha=1-v}
 ctx.drawImage(prev,0,0);ctx.restore()
 }
 let fade=Math.min(1,sec*4,(duration(m)-sec)*3)
 if(fade<1){ctx.fillStyle='rgba(6,10,23,'+(1-Math.max(0,fade))+')';ctx.fillRect(0,0,w,h)}
}
export async function score(m){
 let secs=duration(m),rate=48000,buf=new AudioBuffer({length:Math.round(secs*rate),numberOfChannels:1,sampleRate:rate}),data=buf.getChannelData(0),ext
 if(personal.has(m.sound)){let ac=new OfflineAudioContext(1,1,rate);ext=(await ac.decodeAudioData(await personal.get(m.sound).blob.arrayBuffer())).getChannelData(0)}
 let notes=[0,7,12,15,14,7,10,12,5,12,17,15,14,10,7,3],pi=Math.PI*2
 for(let i=0;i<data.length;i++){
 let t=i/rate,beat=t*(1.68+m.theme%5*.08),j=Math.floor(beat*2),u=beat*2-j,b=beat%1
 let note=220*2**(notes[(j+m.theme*2)%16]/12),f=pi*note*t
 let melody=(Math.sin(f)+.31*Math.sin(f*2.002)+.09*Math.sin(f*3))*Math.exp(-4*u)*Math.min(1,u*34)
 let bass=Math.sin(pi*[110,82.407,87.307,97.999][Math.floor(beat/2)%4]*t)*Math.sin(Math.PI*b)
 let kick=Math.sin(pi*(44+50*Math.exp(-b*13))*b)*Math.exp(-b*7)
 data[i]=(ext?ext[i%ext.length]:m.sound==='none'?0:.24*melody+.17*bass+.29*kick)*Math.min(1,t*3,secs-t)*m.volume
 }
 return buf
}
export async function encode(m,fmt,progress=async()=>{}){
 let w=m.w,h=m.h,secs=duration(m),fps=m.fps||24,n=Math.round(secs*fps)
 if(!(secs>0&&secs<=600&&fps>=1&&fps<=60))throw Error('زمان یا نرخ فریم نامعتبر است')
 if(fmt==='gif'&&(n*w*h>300e6||n>1500))throw Error('برای گیف ابعاد، مدت یا نرخ فریم را کاهش بده')
 let c=canvas(w,h),ctx=c.getContext('2d',{willReadFrequently:fmt==='gif'})
 if(fmt==='gif'){
 let enc=GIFEncoder()
 for(let i=0;i<n;i++){
 await frame(m,c,(i+.5)/fps);let im=ctx.getImageData(0,0,w,h),pal=quantize(im.data,m.colors||192,{format:'rgb565'})
 enc.writeFrame(applyPalette(im.data,pal),w,h,{palette:pal,delay:10*(Math.round((i+1)*100/fps)-Math.round(i*100/fps)),repeat:m.loops||0})
 await progress((i+1)/n);if(i%2===0)await tick()
 }
 enc.finish();return new Blob([enc.bytes()],{type:'image/gif'})
 }
 const mp4=fmt==='mp4',codec=mp4?'avc':'vp9'
 if(!(await canEncodeVideo(codec,{width:w,height:h}))||w%2||h%2)throw Error('رمزگذار این اندازه یا فرمت فعال نیست. ابعاد زوج، کیفیت پایین‌تر یا مرورگر کروم را امتحان کن.')
 if(mp4&&!await canEncodeAudio('aac'))registerAacEncoder()
 let out=new Output({format:mp4?new Mp4OutputFormat({fastStart:'in-memory'}):new WebMOutputFormat(),target:new BufferTarget()})
 let v=new CanvasSource(c,{codec,bitrate:Math.max(650000,Math.min(18000000,Math.round(w*h*fps*.17))),keyFrameInterval:2})
 let a=new AudioBufferSource({codec:mp4?'aac':'opus',bitrate:96000})
 out.addVideoTrack(v,{frameRate:fps});out.addAudioTrack(a);await out.start()
 try{
 let music=await score(m);await a.add(music);a.close()
 for(let i=0;i<n;i++){await frame(m,c,i/fps);await v.add(i/fps,1/fps);if(i%3===0){await progress((i+1)/n);await tick()}}
 v.close();await out.finalize();return new Blob([out.target.buffer],{type:'video/'+fmt})
 }catch(e){try{await out.cancel()}catch{}throw e}
}

