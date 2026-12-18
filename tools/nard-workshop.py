"""Generate Divan's offline marquetry and polished counters from procedural fields.
Run from repository root with Python, numpy and Pillow. No source artwork required.
"""
from pathlib import Path
import math
import numpy as np
from PIL import Image, ImageDraw

out = Path('app/src/main/assets/nard')
out.mkdir(exist_ok=True)
S = 3
W, H = 448*S, 320*S
y, x = np.indices((H, W), dtype='f')/S
rng = np.random.default_rng(5621)


def noise(w, h):
    a = rng.normal(size=(h, w)).astype('f')
    return np.asarray(Image.fromarray(a).resize((W, H), Image.Resampling.BICUBIC))


def rgb(color):
    return np.array(list(bytes.fromhex(color)), 'f')


def paint(color, light):
    return rgb(color)*light[..., None]


def grain(x,y):
    ripple = noise(10,6)*1.5+noise(37,8)*.45
    ring = x*.65+ripple+np.sin(.12*x+.022*y)
    return 1+.08*noise(64,5)+.058*noise(360,12)+.035*noise(W,64)+.052*np.sin(ring*4)+.034*np.sin(ring*11)


def board(i, frame, base, dark, pale, metal):
    silk = i in (5,6)
    wood = i in (0,1,2,10)
    gilt = rgb(metal)
    v = np.minimum(x,448-x)
    h = np.minimum(y,316-y)
    u = (v-40)%28-14
    light = .72+.47*np.exp(-((x-176)**2+(y-78)**2)/42500)
    fleck = noise(W,H)
    oak = grain(x,y)
    rail = np.where(h<v,grain(y,x),oak) if wood or silk else 1+.06*noise(6,5)+.02*fleck
    a = paint(frame,rail*light)
    if wood:
        mat = oak+.055*noise(12,5)
    elif silk:
        mat = 1+.12*fleck+.05*noise(120,80)+.045*np.sin(y*4+x*6)+.14*noise(6,3)
    elif i in (3,4,7,8):
        cloud = noise(7,4)+.39*noise(23,14)+.13*noise(77,51)+.038*noise(233,145)
        seam = np.abs(cloud+x/170-y/240-1)
        mat = 1+.16*cloud+.05*noise(84,58)+.035*fleck
        if i==4:
            mat = .98+.043*cloud-.18*np.exp(-seam*13)
    elif i==9:
        mat = 1+.16*np.sin(x*.04+y*.025)+.17*noise(4,4)+.28*((x+y*.6)%140<18)
    else:
        mat = .92+.06*np.cos(x*.023+y*.013)
    # Recessed playing fields and independently cut contrasting veneers
    inset = np.minimum(np.minimum(v-40,208-v),h-14)
    b = paint(base,mat)
    if i in (3,7,8):
        b += (np.exp(-seam*37)*.68+np.exp(-seam*4)*.1)[...,None]*gilt
        if i==7:
            b += (fleck>2.42)[...,None]*gilt*.66
    t = np.clip((h-14)/112,0,1)
    width = 13*(1-t)
    if i in (0,2,5,6):
        width = 12.95*(1-t)**1.11 + 1.65*np.sin(10*t)*(1-t)
    if i==9:
        width = 11*(1-t)**.74
    edge = width-np.abs(u)
    odd = ((v-40)//28%2==0) ^ (x>224) ^ (y>158)
    points = np.where(odd[...,None],rgb(dark),rgb(pale))*(1+.36*(oak-1))[...,None]
    points *= (1-.18*u/14+.10*np.cos(u*.35))[...,None]
    b = np.where((edge>0)[...,None],points,b)
    if i!=11:
        b[(abs(edge)<.44)&(t<1)] = gilt*.89
        b[(abs(edge-1.6)<.25)&(t<.84)] = gilt*.67
        # tiny pointed marquetry inset
        b[(abs(u)/3.2+abs(h-25)/6.7<1)] = gilt*.8
        b[(abs(u)/2+abs(h-25)/4<1)] = rgb(frame)
    if i==1:
        for j in (0,1):
            q = ((x+4*j)%8)-4
            r = ((y+4*j)%8)-4
            dist = np.hypot(q,r)
            rays = np.cos(8*np.arctan2(r,q))
            tile = (dist<2.8+.77*rays) & (edge<-.9)
            b[tile] = rgb('592627' if j else '114444')
            b[tile & (dist<1.84+.51*rays)] = gilt
            b[tile & (dist<.87)] = rgb('241622')
    if i in (2,5,6,7,8):
        # interlocking palmettes cut into exposed spaces
        wave = np.cos(x*.2244)*np.cos(y*.15)+np.cos(y*.3)*.33
        b *= (1+(np.abs(wave)<.13)*(edge<-.8)*(.19 if i==2 else .072)*np.sign(wave))[...,None]
    shade = (1-.57*np.exp(-np.maximum(inset,0)/3.1))*(1-.18*np.exp(-np.maximum(h-14,0)/16))
    b *= (light*shade)[...,None]
    a[inset>=0] = b[inset>=0]
    for d, br in ((inset,1),(np.minimum(v,h)-2,.8),(209-v,.5)):
        a[abs(d+1)<.47] = br*gilt
        a[(d>=-2.8)&(d< -1.5)] *= .41
    # Deep gutters for borne-off counters. Fluted centre spine and brass hinge plates.
    d = np.minimum(12.8-abs(v-20),h-15)
    a[abs(d)<1.2] = gilt
    a[d>0] *= (.20+.29*(1-np.exp(-d[d>0]/6)))[:,None]
    a[abs(x-224)<1.24] *= .26
    a[abs(abs(x-224)-2.15)<.42] = gilt*.84
    line = np.where((v<6)|(v>=210),y,x)
    band = np.where(h<12,h,np.minimum(abs(x-216),abs(x-232))+7)
    if i!=11:
        diamond = abs((line%11)-5.5)/4+abs(band-7)/3
        trim = ((v>209)|(h<12))&(band<11)&(h>2)
        a[trim & (diamond<1)] = gilt*.97
        a[trim & (diamond<.68)] = rgb('15454a' if i in (0,1,8) else frame)
        if i==2:
            a[trim] *= (1+.3*np.sin(line[trim]*.95+band[trim]))[:,None]
    a[h<0] *= .34
    a[abs(h)<.65] = gilt*.63
    img = Image.fromarray(a.clip(0,255).astype('uint8'))
    pen = ImageDraw.Draw(img,'RGBA')

    def box(coords):
        return [round(d*S) for d in coords]

    def metal_color(k):
        return tuple((gilt*k).clip(0,255).astype(int))

    for cy in [33,283]:
        pen.rounded_rectangle(box([211,cy-9,238,cy+11]),S,fill='#190e0c')
        for n in range(18*S):
            yy = cy-9+n/S
            pen.line(box([211,yy,237,yy]),metal_color(.85+.28*math.cos(n*.155)+.08*math.sin(n*2)))
        pen.rectangle(box([211,cy-9,237,cy+9]),outline='#563019',width=2)
        for n in range(7*S):
            xx = 220.5+n/S
            pen.line(box([xx,cy-11,xx,cy+11]),metal_color(.4+1.18*math.sin(n/7)**2))
        for yy in (-6,0,6):
            pen.line(box([220,cy+yy,228,cy+yy]),'#412210',2)
        for xx in (215.5,232.5):
            for yy in (cy-4,cy+4):
                pen.ellipse(box([xx-1.75,yy-1.75,xx+1.75,yy+1.75]),metal_color(1.3),'#502813',2)
                pen.line(box([xx-1,yy+1,xx+1,yy-1]),'#442615',2)
    if i!=11:
        for cx in (124,324):
            for radius in (26,21,15):
                pts=[]
                for j in range(361):
                    angle = j*math.pi/180
                    r = radius*(1+.19*math.cos(12*angle))
                    pts.append(tuple(box([cx+r*math.cos(angle),158+r*math.sin(angle)])))
                pen.line(pts,(*metal_color(1.3),80),2)
                pen.line([(m,n+2) for m,n in pts],(0,0,0,70),2)
    img.save(out/f'board{i}.webp', quality=89, method=5)


for i, palette in enumerate([
    '602713 bd7042 5d2118 f4c583 f5c06d','492117 e7bf7b 193f39 9e4023 fcd997',
    '773d20 c28c56 632e1c f0c281 e1a05a','191925 292637 0b0e19 bd8430 f4c868',
    '697785 ede8e2 385572 9fabb7 f7fbff','4c2016 12614c 0c232a e0b672 f4cd87',
    '42162a 88223f 2b172d ecb379 f5b773','122345 194483 0b1939 5fb8ba f8cf80',
    '644731 359c99 073f50 f2dfb5 f8d894','4c6c89 7297b5 16395b c2eaf5 e3ffff',
    '502517 d29764 44261e f6d79d eba761','172636 223341 4d667a 0ca997 85ddd5'
]):
    board(i,*palette.split())
