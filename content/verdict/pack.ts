import { combatCues, writeEncounter } from "../write.ts"
import { damage, fx, status, zone, type NamedSkillPack } from "../../skill-sdk/src/index.ts"

const tower = "verdict:balance"
const counter = "verdict:riposte"
const mark = "verdict:seal"
const pack: NamedSkillPack = {
  id: "verdict", apiOnly: true,
  statuses: [{ id: mark, duration: "9s", maxStacks: 2 }],
  skills: [
    {
      id: tower, name: "同命之印", target: { type: "point", range: 32 },
      release: [zone({
        at: "point", target: "mob_players", shape: "cylinder", radius: 3.5, height: 6,
        limit: 16, duration: "80t", interval: "4t", sight: false, fx: "tickstage:boundary",
        onEnter: [fx("tickstage:chime")],
        onResolve: {
          min: 2,
          members: [damage("12 / zone.count", "magic"), status(mark)],
          otherwise: {
            at: "point", target: "mob_players", shape: "cylinder", radius: 24, height: 12,
            limit: 16, sight: false, effects: [fx("lightning_arc"), damage(10, "magic")]
          }
        }
      })]
    },
    {
      id: counter, name: "三击还刃", target: { type: "mob_player", range: 18 },
      release: [fx("lightning_arc"), damage("4 - target.stacks(verdict:seal)", "magic")]
    }
  ]
}

writeEncounter(pack, {
  mobs: {
    "verdict:judge": {
      name: "衡狱 · 裁决者", entity: "VINDICATOR", health: 320, damage: 4,
      sight: 20, leash: 24, bossBar: true, speed: 0.8, attackTicks: 48,
      boss: { knockbackResistance: 1, wipeTicks: 100 },
      combat: { cues: combatCues({ idle: "双人入圈分摊  ◆  每第三击反伤攻击者",
        phases: { trial: "同命印可减免反伤  ·  四秒后结算" } }) },
      phases: [{ id: "trial" }],
      rules: [
        { event: "pulse", cooldownTicks: 200, trigger: { skill: tower, target: "home", z: -6 } },
        { event: "damaged", conditions: [{ field: "attackerDistance", op: "le", value: 18 }],
          actions: [{ op: "add", key: "combat.hits", value: 1 }] },
        { event: "damaged", conditions: [{ field: "combat.hits", op: "ge", value: 3 },
            { field: "attackerDistance", op: "le", value: 18 }],
          trigger: { skill: counter, target: "attacker" },
          actions: [{ op: "set", key: "combat.hits", value: 0 }] }
      ]
    }
  }
})
