import { combatCues, writeEncounter } from "../write.ts"
import { type SkillOption } from "../../mobs-sdk/index.ts"
import { area, at, timeline, telegraph, damage, fx, inZone, when, zone, type NamedSkillPack, type Skill, type Immediate } from "../../skill-sdk/src/index.ts"
import { plumage, beacon } from "./plumage.ts"

const rod = "tempest:conductor"
const hit = (n: number) => damage(n, {type: "magic"})
function sweep(key: string, name: string, ticks: number, angle: number, radius: number, effects: Immediate[]): Skill {
  return { id: "tempest:" + key, name, target: "aim", cast: {duration: `${ticks}t`, interruptible: false},
    recovery: {duration: "8t"}, release: [area({at: "caster", target: "mob_players", shape: "sector",
      radius, angle, height: 24, limit: 20, sight: true, effects})] }
}
const wing = { at: "caster", shape: "sector", radius: 24, height: 24, angle: 95 } as const
const blast = { ...wing, radius: 12, angle: 360 }
function warning(shape: typeof wing | typeof blast, from: number, until: number) {
  return Array.from({length: Math.ceil((until - from) / 4)}, (_, i) =>
    at(`${from + 4 * i}t`, telegraph(shape)))
}
const pack: NamedSkillPack = {
  id: "tempest", apiOnly: true, skills: [
    { id: rod, name: "引雷针", target: {type: "point", range: 32},
      cast: {duration: "25t", interruptible: false, fx: {id: "lightning_arc", at: "point"}},
      release: [zone({at: "point", target: "mob_players", shape: "cylinder", radius: 4, height: 9, limit: 20,
        duration: "106t", interval: "2t", sight: false, fx: "tempest_beacon",
        onEnter: [fx("tickstage:chime")], onExpire: [fx("lightning_arc"),hit(14)]})] },
    sweep("thunder","万雷齐落",57,360,32,[when(inZone(rod),[fx("tickstage:guard_ring")],[fx("lightning_arc"),hit(18)])]),
    sweep("gust","断空翼",24,74,25,[hit(5)]),
    sweep("needle","穿云电矛",21,18,30,[fx("lightning_arc"),hit(9)]),
    { id: "tempest:crosswind", name: "横风斩 · 碎羽风暴", target: "aim",
      recovery: {duration: "72t"},
      release: [timeline(
        ...warning(wing, 0, 29),
        at("29t", area({...wing, target: "mob_players", sight: true, limit: 20, effects: [fx("lightning_arc"), hit(8)]})),
        ...warning(blast, 30, 64),
        at("64t", area({...blast, target: "mob_players", sight: true, limit: 20, effects: [hit(10)]}))
      )] },
    { id: "tempest:wake", name: "风痕", target:{type:"point",range:32},cast:{duration:"26t", interruptible:false},
      release:[zone({at:"point",target:"mob_players",shape:"cylinder",radius:3.2,height:7,limit:20,
        duration:"100t",interval:"12t",fx:"tickstage:boundary",onPulse:[hit(4)]})] }
  ]
}
function pattern(charged: boolean): SkillOption[] {
  const pair: SkillOption[] = [
    {id:rod,target:"point",range:14,priority:9,intervalTicks:charged?250:254},
    {id:"tempest:thunder",target:"aim",range:16,priority:16,after:rod,windowTicks:32},
    {id:"tempest:gust",target:"aim",range:16,priority:5,intervalTicks:171},
    {id:"tempest:needle",target:"aim",range:16,priority:4,intervalTicks:156}
  ]
  if (charged) pair.push(
    {id:"tempest:crosswind",target:"aim",range:16,priority:7,intervalTicks:186},
    {id:"tempest:wake",target:"point",range:29,priority:6,intervalTicks:170})
  return pair
}
writeEncounter(pack, {
  lootTables:{"tempest:nest":[{id:"wind",material:"WIND_CHARGE",amount:8,chance:1},{id:"feather",material:"PHANTOM_MEMBRANE",amount:2,chance:1}]},
  mobs:{"tempest:roc":{
    entity:"BLAZE",name:"岚隼 · 逐电",health:280,damage:3,ai:"caster",speed:1.14,sight:32,leash:38,
    reach:2,keepDistance:9,movement:{mode:"fly",hoverHeight:4,strafeRadius:11,switchTicks:86},
    weights:{cast:3,melee:0},bossBar:true,
    rewards:{table:"tempest:nest",minShare:0.01,radius:34},
    boss:{knockbackResistance:1,wipeTicks:100,enrageTicks:3000,enrageDamage:1.5,enrageSpeed:1.35},
    combat:{spawnEffect:true,deathEffect:true,cues:combatCues({
      phases:{soar:"迎风  ·  拉弓射击，雷落后立刻离开光圈",surge:"烈风  ·  横风斩后远离雷鸟，风痕会封路"},
      idle:"瞄准金色核心  ◆  蓝圈避雷，红圈撤离",victory:"风息云开 · 鸣雷社",
      casts:{[rod]:"引雷针  ·  把落点留在空地","tempest:thunder":"万雷齐落  ·  立刻进入青色光圈",
        "tempest:gust":"断空翼  ·  侧移避风","tempest:needle":"穿云电矛  ·  横向疾跑",
        "tempest:crosswind":"横风斩  ·  先躲开正面，再退到十二格外",
        "tempest:wake":"风痕  ·  持续移动，远离落点"}})},
    phases:[
      {id:"soar",fx:"tempest_sky",scale:1.65,skills:pattern(false)},
      {id:"surge",fx:"tempest_fire",scale:1.85,threshold:0.55,speedMultiplier:1.3,skills:pattern(true)}
    ]
  }}
}, [beacon(), plumage(false), plumage(true)])
