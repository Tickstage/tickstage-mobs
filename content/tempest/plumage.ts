type Piece = [string,number,number,number,number,number,number,number]
const round = (v: number) => +v.toFixed(5)
function pose([,x,y,z,w,h,d,a]:Piece) {
  return {translation:[x,y,z].map(round),rotation:[0,0,Math.sin(a/2),Math.cos(a/2)].map(round),scale:[w,h,d].map(round)}
}
const sound = (name:string,pitch:number) => ({op:"sound",sound:"minecraft:"+name,category:"hostile",volume:1.8,pitch,offset:[0,0,0]})
function effect(id:string, duration:number, parts:Piece[], timeline: {tick:number,ops:object[]}[], follow=true) {
  const entities = parts.map((_,i)=>({id:"p"+i,brightness:15,billboard:"fixed",viewRange:0.75}))
  return {format:"studio-fx-playback",formatVersion:1,effect:{id,namespace:"tempest",version:"1.0.0"},
    target:{minecraft:"1.21.11",resourcePackFormat:75},resourcePack:{sha1:"0".repeat(40),sha256:"0".repeat(64)},
    durationTicks:duration,timeoutTicks:follow?48000:duration+10,anchor:{mode:follow?"caster":"fixed",followYaw:follow},
    models:[...new Set(parts.map(p=>"minecraft:"+p[0]))],entities,notes:{omitted:[],approximated:[]},
    timeline:[{tick:0,ops:parts.map((p,i)=>({op:"spawn",entity:"p"+i,model:"minecraft:"+p[0],transform:pose(p)}))},...timeline]}
}
const glow="sea_lantern",gold="gold_block",ink="blue_terracotta"
export function plumage(hot:boolean) {
  const base=hot?"red_nether_bricks":"dark_prismarine"
  const light=hot?"shroomlight":glow
  const tip=hot?"orange_concrete":"cyan_concrete"
  function wings(t:number) {
    const p:Piece[]=[]
    const beat=Math.sin(t*Math.PI/20)
    for(const s of [-1,1]){
      for(let i=0;i<7;i++) {
        const u=i/6, x=1.04+u*3.65, dy=beat*u*1.08
        const y=2.08+Math.sin(u*2.25)*1.24+dy
        const a=s*(0.32+u*0.74+beat*0.21)
        p.push([i%3===0?gold:tip,s*x,y-0.72,-0.5-u*0.64,0.5,1.7+u*0.8,0.30,a])
        p.push([i===6?gold:base,s*x,y,-0.22-u*0.64,0.78,0.85,0.45,a])
        p.push([light,s*x,y+0.30,-0.01-u*0.64,0.55,0.19,0.23,s*(0.7-0.92*u+beat*0.28)])
      }
    }
    return p
  }
  const parts=wings(0)
  parts.push([base,0,2.1,0.28,1.85,1.27,1.14,0],[gold,0,1.91,1.04,0.52,0.52,0.66,0.785],
    [light,0,1.12,0.65,0.56,0.56,0.33,0.785])
  for(const s of [-1,1]){
    parts.push([ink,s*.50,2.22,.88,.74,.38,.20,s*.27],[light,s*.47,2.21,1.02,.34,.15,.16,s*.27],
      [gold,s*.62,2.51,.99,1.13,.23,.28,s*.35],[tip,s*.85,2.86,.07,.42,1.45,.39,-s*.61],
      [gold,s*1.19,3.34,.08,.22,.61,.28,-s*.61],[base,s*.61,1.31,.36,.55,1.40,.45,s*.39],
      [tip,s*.39,.5,-.75,.42,1.9,.4,s*.23],[gold,s*.62,-.27,-.73,.26,.6,.33,s*.23])
  }
  const timeline=[]
  for(let t=1;t<2401;t+=5){
    const ops:object[]=wings(t+4).map((p,i)=>({op:"transform",entity:"p"+i,duration:5,transform:pose(p)}))
    if(t===1)ops.push(sound("entity.ender_dragon.growl",hot?1.5:1.1))
    else if(t%80===1)ops.push(sound("entity.ender_dragon.flap",1.5))
    timeline.push({tick:t,ops})
  }
  return effect(hot?"tempest_fire":"tempest_sky",2406,parts,timeline)
}
export function beacon() {
  const parts:Piece[]=[]
  for(let i=0;i<32;i++){
    const a=i*Math.PI/16
    parts.push([i%4===0?glow:"cyan_concrete",4*Math.sin(a),.10,4*Math.cos(a),.48,i%4===0?.68:.17,.48,0])
  }
  for(let i=0;i<4;i++)parts.push([glow,0,.26+i*.42,0,.42-i*.07,.42-i*.07,.36,Math.PI/4])
  const timeline=[{tick:1,ops:[sound("block.beacon.activate",1.6)] as object[]}]
  for(const t of [21,41,58,74,84,94,104]){
    const ops:object[]=[]
    if(t===74 || t===94)for(let i=0;i<36;i++)ops.push({op:"model",entity:"p"+i,model:"minecraft:"+(t===74?"orange_concrete":"redstone_block")})
    parts.forEach((p,i)=>{
      const q:Piece=[...p]
      if(i<32)q[5]=i%4===0?(t===94?2.4:1):.19
      else q[2]+=t%2?.7:.1
      ops.push({op:"transform",entity:"p"+i,duration:5,transform:pose(q)})
    })
    ops.push(sound(t===104?"entity.lightning_bolt.impact":"block.note_block.bell",.7+t*.011))
    timeline.push({tick:t,ops})
  }
  const data=effect("tempest_beacon",106,parts,timeline,false)
  data.models.push("minecraft:orange_concrete","minecraft:redstone_block")
  return data
}
