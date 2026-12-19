import math
import sys
import zipfile

blocks = {}
def put(x, y, z, name):
    blocks[round(x), round(y), round(z)] = name

def column(x, z, start, end, name):
    for y in range(start, end+1):
        put(x,y,z,name)

for x in range(-23,24):
    for z in range(-23,24):
        r = math.hypot(x,z)
        angle = math.atan2(x,z)
        if r > 23.5:
            continue
        floor = 'deepslate_tiles' if r > 15 else 'polished_deepslate'
        if r < 6:
            floor = 'polished_blackstone_bricks'
        if min(abs(r-j) for j in (5,12,18,22)) < .45:
            floor = 'chiseled_tuff_bricks'
        if min(abs(r-j) for j in (6,13,20)) < .38:
            floor = 'waxed_cut_copper'
        if 5 < r < 20 and abs(math.sin(angle*6))*r < 1.65:
            floor = 'waxed_oxidized_cut_copper'
        if 10 < r < 12.6 and abs(math.sin(angle*12)) < .44:
            floor = 'gold_block'
        if abs(r - 17) < .49 and abs(math.sin(angle*12)) < .69:
            floor = 'pearlescent_froglight'
        if 2 < r < 4.4 and abs(math.sin(angle*4)) < .63:
            floor = 'gold_block'
        if r < 1.5 or (abs(r-6)<.6 and abs(math.sin(angle*4))<.4):
            floor = 'ochre_froglight'
        put(x,-1,z,floor)
        if r > 22.3:
            column(x,z,-6,1,'deepslate_bricks')
            put(x,2,z,'polished_blackstone_brick_slab')
for i in range(16):
    a = i * math.pi/8
    x,z = round(22*math.sin(a)),round(22*math.cos(a))
    h = 8 if i%2 else 12
    if i==0:
        h=3
    for dx in range(-1,2):
        for dz in range(-1,2):
            k = abs(dx)+abs(dz)
            column(x+dx,z+dz,0,h-1-k,'polished_blackstone_bricks' if k<2 else 'polished_basalt')
            for y in (1,h-3):
                put(x+dx,y,z+dz,'waxed_cut_copper')
            if k==1:
                column(x+dx,z+dz,3,h-4,'ochre_froglight' if i%2==0 else 'sea_lantern')
                put(x+dx,h-2,z+dz,'gold_block')
                put(x+dx,h-1,z+dz,'polished_blackstone_wall')
    column(x,z,h,h+1,'gilded_blackstone')
    put(x,h+2,z,'soul_lantern' if i%2 else 'lantern')
    if i not in (0,15):
        for j in range(1,10):
            b=a+j*math.pi/80
            put(22*math.sin(b),h+(4 if i%2 else -4)*j/10-2*math.sin(j*math.pi/10),22*math.cos(b),'iron_chain[axis=x]')
            if j==5:
                put(22*math.sin(b),h+(2 if i%2 else -2)-3,22*math.cos(b),'soul_lantern[hanging=true]')
for x in range(-15,16):
    for y in range(-14,15):
        r=math.hypot(x,y)
        ray=abs(math.sin(math.atan2(x,y)*8))
        if 8.5<r<9.3 or (r<13.5 and ray*r<1.3):
            put(x,14+y,29,'gold_block' if r<11 else 'ochre_froglight')
        if r<7.8:
            put(x,14+y,28,'shroomlight' if r<7.1 else 'ochre_froglight')
        if math.hypot(x+1,y-.6)<6.3:
            put(x,14+y,27,'black_concrete')
for s in (-1,1):
    for i in range(5):
        x=s*(9+3*i)
        column(x,26,2,15+i*2,'polished_basalt')
        column(x+s,26,2,13+i*2,'deepslate_tiles')
        column(x,26,16+i*2,17+i*2,'ochre_froglight')
        put(x,18+i*2,26,'lightning_rod')
rows=[]
for (x,y,z),name in sorted(blocks.items()):
    rows.append(f'setblock ~{x} ~{y} ~{z} minecraft:{name}')
with zipfile.ZipFile(sys.argv[1],'w',zipfile.ZIP_DEFLATED) as out:
    out.writestr('pack.mcmeta','{"pack":{"min_format":[94,1],"max_format":[94,1],"description":"Eclipse Court · 天衡台"}}')
    out.writestr('data/eclipse/function/build.mcfunction','\n'.join(rows)+'\n')
print(len(rows))
