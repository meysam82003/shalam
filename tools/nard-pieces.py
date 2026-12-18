"""Generate original counter sprites and damped impact samples. Requires numpy, Pillow and ffmpeg."""
import subprocess
from pathlib import Path
import numpy as np
from PIL import Image

rng = np.random.default_rng(20261218)
y,x = (np.indices((128,128),dtype='f')-63.5)/57
r = np.hypot(x,y)
angle = np.arctan2(y,x)
sheet = Image.new('RGBA',(5*128,4*128))
palettes = ('ffedc9 161b24 9f4f2c 4b211c ede3d8 13987c b91639 2087a3 334cb2 c2c8ce '
            'efb242 99d1f6 b67857 6a407f 65ae52 a71c12 dcb485 0d3940 e0a9b5 383247')
for i,col in enumerate(palettes.split()):
    base = np.array(list(bytes.fromhex(col)))
    metal = i in (9,10,12,18)
    glass = i in (5,6,7,8,11,13,14)
    rough = rng.normal(0,.015,r.shape)
    light = .85-.10*x-.16*y+rough
    if i in (2,3,16):
        light += .076*np.cos(x*75+np.sin(y*6)*2)+.052*np.cos(130*x+y*22)
    if i in (4,7,17,19):
        light -= .20*np.exp(-np.abs(np.sin(x*5+y*7+.35*np.sin(x*16)+rough*6))*15)
    if metal:
        light += .23*np.sin(3*angle)+.13*np.cos(6*angle)+.08*np.cos(r*112)
    if glass:
        light += .43*y+.15*np.sin(14*angle)*(r>.6)
    light += .24*np.exp(-((r-.865)/.047)**2)-.32*np.exp(-((r-.719)/.028)**2)
    light -= .45*(r>.958)
    light += .16*np.cos(angle-.8)*(r<.69)
    a = light[...,None]*base
    highlight = np.exp(-((x+.28)**2+(y+.45)**2)*7)*(.48 if glass else .26)
    highlight += .57*np.exp(-((r-.83)/.039)**2)*np.maximum(0,-x-y)
    highlight += .54*np.exp(-((r-.68)/.021)**2)*np.maximum(0,x+y)
    highlight += .38*np.exp(-((r-.953)/.018)**2)
    highlight += .38*np.exp(-((x+.21)**2*18+(y+.52-.52*x*x)**2*180))
    if glass or metal:
        highlight += .61*np.exp(-((x-.29)**2+(y-.45)**2)*42)
    a += highlight[...,None]*(255-a)
    if i in (1,8,10,13,15,19):
        a[np.abs(r-.765)<.015] = [231,183,101]
    alpha = np.clip((1-r)*65,0,1)*255
    if i==11:
        alpha[r<.63] *= .79
    rgba = np.dstack((a,alpha)).clip(0,255).astype('uint8')
    sheet.paste(Image.fromarray(rgba),(i%5*128,i//5*128))
sheet.save('app/src/main/assets/nard/pieces.webp',quality=97,method=6)

# Resonant modes with independent attack, surface noise and high frequency decay.
for name, hits in {
    'roll':[(.0,363),(.044,698),(.129,475),(.21,623),(.269,380),(.37,465),(.397,804),(.46,613),(.542,594)],
    'land':[(0,315),(.017,589)],'hit':[(0,540),(.042,373),(.105,320)],
    'off':[(0,298),(.033,333),(.067,454)],'turn':[(0,659),(.073,988)],
    'win':[(0,523),(.13,659),(.26,784),(.39,1046)]
}.items():
    music = name in ('turn','win')
    t = np.arange(int((hits[-1][0]+(.55 if music else .17))*44100))/44100
    wave = np.zeros_like(t)
    for start,freq in hits:
        z = np.maximum(0,t-start)
        k = .225 if music else .035
        w = np.sin(z*freq*2*np.pi)*np.exp(-z/k)
        for j in (2,3,5,8,11):
            w += np.sin(z*freq*(j if music else j**1.08)*2*np.pi)*np.exp(-z*j/(k*2))/j**.6
        if not music:
            w += rng.normal(0,.77,len(t))*np.exp(-z*430)
        wave += (1-np.exp(-z*3600))*w*(1-start if not music else .58)
    pcm = (wave*27000/np.abs(wave).max()).astype('<i2')
    subprocess.run(['ffmpeg','-loglevel','error','-y','-f','s16le','-ar','44100','-ac','1','-i','-',
        '-b:a','112k',str(Path('app/src/main/res/raw')/f'nard_{name}.mp3')],input=pcm.tobytes(),check=True)
