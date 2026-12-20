import { combatCues, writeEncounter } from "../write.ts"
import { type Mob, type Rule, type SkillOption } from "../../mobs-sdk/index.ts"
import { area, at, call, compare, damage, fx, knockback, projectile, pull, removeStatus, stacks, status,
  telegraph, timeline, zone, type NamedSkillPack, type Skill } from "../../skill-sdk/src/index.ts"

const id = (key: string) => "crucible:" + key
const hit = (amount: number | string) => damage(amount, "magic")
const marked = id("ember")
const debt = id("debt")
const group = { at: "caster", shape: "cylinder", height: 8, radius: 22, limit: 16, target: "mob_players", sight: true } as const
const shot = { type: "mob_player", range: 22 } as const
const pool = { at: "point", target: "mob_players", shape: "cylinder", radius: 4, height: 7, limit: 16, sight: false } as const

function arrow(key: string, name: string, radius: number, delay: number): Skill {
  return {
    id: id(key), name, target: shot, cast: { duration: "16t", interruptible: false },
    fragments: {
      shatter: [
        area({ ...pool, radius, effects: [fx("lightning_arc"), hit(3)] }),
        zone({ ...pool, radius, duration: `${delay}t`, interval: "4t", fx: "tickstage:boundary",
          onExpire: [fx("lightning_arc"), hit(7)] })
      ]
    },
    release: [projectile({ target: "mob_players", speed: 23, range: 26, radius: 0.6, turnRate: 5, onHit: [call("shatter")] })]
  }
}

function undertow(key: string, name: string, reverse: boolean): Skill {
  const close = { at: "caster", shape: "sector", height: 8, radius: 6, angle: 360 } as const
  const refuge = id("refuge")
  const current = reverse ? knockback({distance: 5, duration: "8t"}) : pull({distance: 5, duration: "8t"})
  return {
    id: id(key), name, target: "aim", recovery: { duration: "55t" },
    release: [timeline(
      at("0t", area({...group, effects: [current]})),
      ...[10, 15, 20, 25, 30, 35, 40].map(t => at(`${t}t`, telegraph(close))),
      ...(reverse ? [
        at("44t", area({ ...group, ...close, effects: [status(refuge), fx("tickstage:guard_ring")] })),
        at("44t", area({ ...group, where: compare(stacks(refuge), "==", 0), effects: [fx("lightning_arc"), hit(7)] }))
      ] : [at("44t", area({ ...group, ...close, effects: [fx("lightning_arc"), hit(7)] }))])
    )]
  }
}

const pack: NamedSkillPack = {
  id: "crucible", apiOnly: true,
  statuses: [{ id: id("refuge"), duration: "2t" }, { id: marked, duration: "7s" }, { id: debt, duration: "12s", maxStacks: 3 }],
  skills: [
    arrow("glass", "碎镜箭", 3.5, 38), arrow("prism", "裂晶箭", 5, 26),
    { id: id("brand"), name: "传火", target: "self", release: [
      area({ ...group, sort: "nearest", limit: 1, where: compare(stacks(marked), "==", 0),
        effects: [status(marked), fx("lightning_arc"), hit(2)] })] },
    { id: id("toll"), name: "鸣钟", target: "self", release: [
      area({ ...group, sort: "farthest", limit: 1, where: compare(stacks(marked), ">", 0),
        effects: [removeStatus(marked), fx("lightning_arc"), hit(6)] })] },
    { id: id("quarry"), name: "裂地", target: { type: "point", range: 22 }, cast: {duration: "32t", interruptible: true},
      release: [area({ ...pool, effects: [hit(7), knockback(3)] })] },
    { id: id("forge"), name: "炉心爆裂", target: "aim", cast: {duration: "48t", interruptible: true},
      release: [area({ ...group, shape: "sector", angle: 360, radius: 12, effects: [hit(11)] })] },
    undertow("ebb", "退潮", false), undertow("flood", "涨潮", true),
    { id: id("levy"), name: "血契", target: shot,
      release: [status(debt), fx("lightning_arc"), damage(3, {type: "magic", lifeSteal: 1})] },
    { id: id("reckon"), name: "讨债", target: "self", release: [
      area({ ...group, sort: "lowestHealth", limit: 1, where: compare(stacks(debt), ">", 0),
        effects: [hit(`2 + 2 * ${stacks(debt)}`), removeStatus(debt)] })] }
  ]
}

function base(name: string, hand: string, off_hand: string, first: string, second: string) {
  return {
    name, health: 360, damage: 4, speed: 0.9, sight: 22, leash: 27, attackTicks: 45, bossBar: true,
    boss: { equipment: { hand, off_hand }, knockbackResistance: 1, wipeTicks: 120, enrageTicks: 3000, enrageDamage: 1.5 },
    combat: { cues: combatCues({ phases: { opening: first, frenzy: second } }) },
    phases: [{ id: "opening" }, { id: "frenzy", threshold: 0.5, speedMultiplier: 1.2 }]
  }
}

function pulse(key: string, cooldownTicks: number, phase: number, sort?: "nearest" | "farthest" | "lowestHealth"): Rule {
  return {
    event: "pulse", cooldownTicks, conditions: [{field: "phaseIndex", op: "eq", value: phase}],
    trigger: sort ? {skill: id(key), target: "participant", sort, range: 22} : {skill: id(key), target: "self"}
  }
}
function cast(key: string, target: "aim" | "point", intervalTicks: number): SkillOption {
  return {id: id(key), target, range: target === "aim" ? 16 : 20, intervalTicks}
}

const regent = base("玄铁执印者", "NETHERITE_AXE", "SHIELD", "引开铁卫超过八格，解除护甲", "熔炉爆裂时集火打断")
const tide = base("潮汐祭师", "TRIDENT", "HEART_OF_THE_SEA", "退潮吸入 · 离开六格内圈", "涨潮击退 · 回到六格内圈")
const mobs: Record<string, Mob> = {
  [id("archer")]: {
    ...base("碎镜猎手", "CROSSBOW", "AMETHYST_SHARD", "最远者引箭 · 散开后离开落点", "最近者引箭 · 碎晶更快引爆"),
    entity: "SKELETON", ai: "ranged", keepDistance: 9,
    rules: [pulse("glass", 105, 0, "farthest"), pulse("prism", 82, 1, "nearest")]
  },
  [id("bell")]: {
    ...base("烬钟守夜人", "BELL", "SOUL_LANTERN", "最近的无印者接火 · 换人靠近", "鸣钟加速 · 带印者远离二十二格"),
    entity: "HUSK",
    rules: [pulse("brand", 60, 0), pulse("brand", 36, 1), {
      event: "pulse", cooldownTicks: 100, conditions: [{field: "combatTicks", op: "ge", value: 90}],
      trigger: { skill: id("toll"), target: "self" }
    }]
  },
  [id("regent")]: {
    ...regent, entity: "WITHER_SKELETON", ai: "caster", weights: {cast: 3},
    combat: { ...regent.combat, modifiers: [{event: "incoming", source: "player", multiplier: 0.25,
      conditions: [{field: "summonDistance.crucible:knight", op: "le", value: 8}]}] },
    phases: [
      { ...regent.phases[0], summon: {mob: id("knight"), count: 2, radius: 4}, skills: [cast("quarry", "point", 95)] },
      { ...regent.phases[1], skills: [{ ...cast("forge", "aim", 110), range: 12, priority: 8,
        breakDamage: 14, staggerTicks: 46, breakImmunityTicks: 36 }, cast("quarry", "point", 86)] }
    ]
  },
  [id("knight")]: { name: "铁卫", entity: "ZOMBIE", health: 38, damage: 3, sight: 20, leash: 26 },
  [id("tide")]: {
    ...tide, entity: "VINDICATOR", ai: "caster", weights: {cast: 4},
    phases: [{ ...tide.phases[0], skills: [cast("ebb", "aim", 104)] },
      { ...tide.phases[1], skills: [cast("flood", "aim", 95)] }]
  },
  [id("usurer")]: {
    ...base("血契司库", "GOLDEN_HOE", "GOLD_INGOT", "最虚弱者负债 · 治疗可转移目标", "逼近抢债 · 讨债优先命中低血契主"),
    entity: "ZOMBIE",
    rules: [pulse("levy", 66, 0, "lowestHealth"), pulse("levy", 47, 1, "nearest"), {
      event: "pulse", cooldownTicks: 112, conditions: [{ field: "combatTicks", op: "ge", value: 94 }],
      trigger: { skill: id("reckon"), target: "self" }
    }]
  }
}

writeEncounter(pack, { mobs })
