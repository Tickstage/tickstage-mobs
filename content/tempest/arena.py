import math
import random
import sys
from zipfile import ZipFile, ZIP_DEFLATED

rng = random.Random(37)
blocks = {}
def put(x,y,z,b):
    blocks[round(x),round(y),round(z)] = b
def column(x,z,a,b,m):
    for h in range(a,b+1):
        put(x,h,z,m)
for x in range(-21,22):
    for z in range(-21,22):
        r = math.hypot(x,z)
        if r>20.4: continue
        a = math.atan2(z,x)
        tile = 'smooth_quartz' if r<5 else 'birch_planks'
        if r>14: tile='stripped_spruce_wood'
        if r>17: tile='polished_deepslate'
        if min(abs(r-d) for d in [5,12,16,19]) < .48: tile='dark_prismarine'
        if abs(r-6)<.42 or abs(r-18)<.48: tile='waxed_cut_copper'
        if abs(r*math.sin(a*4))<1.5 and r>4:tile='waxed_oxidized_cut_copper'
        if abs(r-9-2*math.cos(a*8))<.48:tile='gold_block'
        if abs(r-9)<.7 and abs(math.cos(4*a))<.09:tile='sea_lantern'
        if r<2:tile='sea_lantern' if x*z==0 else 'gold_block'
        put(x,-1,z,tile)
        if r>19.4:
            column(x,z,-5,-2,'deepslate_bricks')
            put(x,-3,z,'waxed_oxidized_copper')
            put(x,0,z,'crimson_fence')
        if r<19 and r>17 and abs(math.sin(4*a))<.11:
            put(x,-1,z,'sea_lantern')
def gate(x,z,side):
    def g(i,y,k,b):put(x+(k if side else i),y,z+(i if side else k),b)
    for s in [-1,1]:
        for y in range(-7,12):
            for d in range(2):
                for k in range(2):
                    g(s*(6+d),y,k,'polished_blackstone_bricks' if y<2 else 'red_concrete')
            if y in [2,9,11]:g(6*s,y,0,'gold_block')
        for i in [4,8]:
            for t in range(2+(i==4)):g(i*s,9-t,0,'iron_chain')
            g(i*s,7-(i==4),0,'shroomlight')
            g(i*s,6-(i==4),0,'crimson_trapdoor')
    for i in range(-10,11):
        if abs(i)<=9:g(i,8,1,'red_concrete')
        y=11+max(0,abs(i)-7)//2
        for k in [-1,0,1,2]:
            g(i,y,k,'red_concrete' if -1<k<2 else 'dark_prismarine')
            g(i,y+1,k,'polished_blackstone')
        if abs(i)<2:
            for h in range(8,12):g(i,h,0,'gold_block' if i or h in [8,11] else 'dark_prismarine')
for s in [-1,1]:
    gate(0,21*s,False)
    gate(21*s,0,True)
def tree(x,y,z):
    for i in range(7):
        put(x+i//4,y+i,z,'cherry_log')
        if i>=3:put(x-(i-3),y+i,z+1,'cherry_log')
    for u,v,w in [(1,7,0),(-3,6,1),(3,6,1),(-1,8,-1)]:
        for i in range(-3,4):
            for j in range(-2,3):
                for k in range(-3,4):
                    if i*i+k*k+2*j*j<rng.randint(6,13):
                        put(x+u+i,y+v+j,z+w+k,'cherry_leaves[persistent=true]')
for i in range(12):
    a=math.pi/6*i+math.pi/12
    r=27 if i%3==1 else 39
    x,z=round(r*math.cos(a)),round(r*math.sin(a))
    h=0 if r==27 else rng.randrange(-5,7)
    for dx in range(-5,6):
        for dz in range(-5,6):
            d=math.hypot(dx,dz)
            if d>4+rng.random():continue
            column(x+dx,z+dz,h-11+int(2*d)-rng.randrange(3),h-1,rng.choice(['stone','tuff','andesite']))
            put(x+dx,h,z+dz,'moss_block')
    if r==27 or i%2:tree(x,h+1,z)
    else:
        for level in range(3):
            y=h+level*5
            for dx in range(-4,5):
                for dz in range(-4,5):
                    edge=max(abs(dx),abs(dz))
                    if edge<=2:column(x+dx,z+dz,y+1,y+4,'red_concrete' if dx*dz else 'shroomlight')
                    put(x+dx,y+5+(abs(dx*dz)>10),z+dz,'dark_prismarine')
        column(x,z,h+16,h+21,'gold_block')
for i in range(16):
    a=math.pi/8*i
    x,z=round(19*math.cos(a)),round(19*math.sin(a))
    column(x,z,0,2,'polished_blackstone_bricks')
    put(x,3,z,'shroomlight')
    put(x,4,z,'dark_prismarine_slab')
commands=[f'setblock ~{x} ~{y} ~{z} minecraft:{b}' for (x,y,z),b in sorted(blocks.items())]
with ZipFile(sys.argv[1],'w',ZIP_DEFLATED) as z:
    z.writestr('pack.mcmeta','{"pack":{"min_format":[94,1],"max_format":[94,1],"description":"Tempest Shrine"}}')
    z.writestr('data/tempest/function/build.mcfunction','\n'.join(commands)+'\n')
