import { test } from "node:test";
import assert from "node:assert/strict";
import { execFileSync } from "node:child_process";
import { fileURLToPath } from "node:url";
import { mkdtempSync, readFileSync, rmSync } from "node:fs";
import { tmpdir } from "node:os";
import { join } from "node:path";
import { defineMobs, mobsYaml, type Catalog, type Mob } from "./index.ts";

function rejectMob(fields: Record<string, unknown>, path: string) {
  const mob = { entity: "ZOMBIE", ...fields } as Mob;
  assert.throws(() => mobsYaml({ mobs: { guard: mob } }), (error: unknown) =>
    error instanceof TypeError && error.message.startsWith("mobs.guard." + path + ":"));
}

test("quote namespaced IDs, YAML tokens and literal control characters", () => {
  const source = defineMobs({
    mobs: { on: { entity: "HUSK", name: 'x: "yes"\n# not a comment\u0085' } },
  });
  const yaml = mobsYaml(source);
  assert.equal(yaml, '"mobs":\n  "on":\n    "entity": "HUSK"\n    "name": "x: \\"yes\\"\\n# not a comment\\u0085"\n');
  assert.equal(mobsYaml(source), yaml);
});

test("complete combat, phase and spawn settings can be expressed together", () => {
  const catalog: Catalog = {
    mobs: {
      "ruins:unit.a": {
        entity: "WITHER_SKELETON", name: "守卫", health: 120, speed: 1.25, damage: 0,
        reach: 2, attackTicks: 10, sight: 24, leash: 36, loseSightTicks: 20,
        threatDecay: 0.15, switchRatio: 1.2, faction: "team:one", assistRadius: 128,
        keepDistance: 8, bossBar: true,
        phases: [
          { id: "opening", skill: "one", skillLevel: 2, skillRange: 24, target: "enemy" },
          { id: "middle", skill: "two", target: "point", threshold: 0.65 },
          { id: "final", skill: "three", target: "self", threshold: 0.2, speedMultiplier: 1.5 },
        ],
        drops: [{ material: "IRON_NUGGET", amount: 6, chance: 1e-7 }],
      },
    },
    spawns: {
      gate: { mob: "ruins:unit.a", world: "world", x: 0, y: 80, z: -1, respawnTicks: 300, limit: 3, activationRange: 32 },
    },
  };
  const yaml = mobsYaml(catalog);
  assert.match(yaml, /"target": "point"/);
  assert.match(yaml, /"chance": 1.0e-7/);
  assert.match(yaml, /"mob": "ruins:unit.a"/);
  assert.match(yaml, /"bossBar": true/);
});

test("reject unknown keys, unsupported entities, missing and malformed data", () => {
  rejectMob({ healthh: 10 }, "healthh");
  rejectMob({ entity: "CREEPER" }, "entity");
  rejectMob({ health: NaN }, "health");
  rejectMob({ speed: Infinity }, "speed");
  rejectMob({ damage: null }, "damage");
  rejectMob({ phases: undefined }, "phases");
  rejectMob({ phases: [] }, "phases");
  rejectMob({ drops: [{ material: "AIR" }] }, "drops[0].material");
  rejectMob({ drops: [{ material: "STONE", amount: 1.5 }] }, "drops[0].amount");
  assert.throws(() => defineMobs({ mobs: {} }), /mobs:/);
  assert.throws(() => defineMobs({ mobs: { "Upper": { entity: "ZOMBIE" } } }), /mobs.Upper:/);
});

test("weights preserve zero and partial overrides without filling inherited fields", () => {
  const yaml = mobsYaml({ mobs: { guard: {
    entity: "HUSK",
    weights: { melee: 10, cast: 1.25, approach: 2, retreat: 1, wait: 0 },
    phases: [{ id: "first" }, { id: "last", threshold: 0.5, weights: { melee: 0 } }],
  } } });
  assert.match(yaml, /"wait": 0/);
  assert.match(yaml, /"melee": 10/);
  assert.equal(yaml.match(/"weights":/g)?.length, 2);
  assert.equal(yaml.match(/"cast":/g)?.length, 1);
  assert.match(yaml, /"weights":\s+"melee": 0\s*$/);
});

test("weights reject unknown keys, non-mappings, and invalid values at both levels", () => {
  for (const value of [-0.01, 10.1, "1", true, null, undefined, Infinity, NaN]) {
    rejectMob({ weights: { melee: value } }, "weights.melee");
    rejectMob({ phases: [{ id: "first", weights: { wait: value } }] }, "phases[0].weights.wait");
  }
  for (const value of [[], 1, "cast", null]) {
    rejectMob({ weights: value }, "weights");
    rejectMob({ phases: [{ id: "first", weights: value }] }, "phases[0].weights");
  }
  rejectMob({ weights: { charge: 1 } }, "weights.charge");
  rejectMob({ phases: [{ id: "first", weights: { attack: 1 } }] }, "phases[0].weights.attack");
});

test("reject ambiguous phase order or invalid skill dependencies", () => {
  rejectMob({ phases: [{ id: "a", threshold: 0.9 }] }, "phases[0].threshold");
  rejectMob({ phases: [{ id: "a" }, { id: "b" }] }, "phases[1].threshold");
  rejectMob({ phases: [{ id: "a" }, { id: "a", threshold: 0.25 }] }, "phases[1].id");
  rejectMob({ phases: [{ id: "a", target: "self" }] }, "phases[0].skill");
  rejectMob({ phases: [{ id: "a", skill: "spell", target: "unknown" }] }, "phases[0].target");
  rejectMob({ phases: [{ id: "a", skill: "spell", skillRange: 30 }] }, "phases[0].skillRange");
});

test("reject impossible range, faction, and assist settings", () => {
  rejectMob({ reach: 3, sight: 2 }, "sight");
  rejectMob({ sight: 30, leash: 29 }, "leash");
  rejectMob({ faction: "bad/name" }, "faction");
  rejectMob({ assistRadius: 1.25 }, "assistRadius");
  rejectMob({ keepDistance: 19 }, "keepDistance");
  rejectMob({ bossBar: "true" }, "bossBar");
});

test("spawns require defined templates and complete coordinates", () => {
  const mobs = { guard: { entity: "HUSK" } } as const;
  const point = { mob: "guard", world: "world", x: 1, y: 64, z: -1 };
  assert.throws(() => defineMobs({ mobs, spawns: { gate: { ...point, mob: "constructor" } } }), /spawns.gate.mob:/);
  assert.throws(() => defineMobs({ mobs, spawns: { gate: { ...point, y: 2049 } } }), /spawns.gate.y:/);
  assert.throws(() => defineMobs({ mobs, spawns: { gate: { ...point, limit: 0 } } }), /spawns.gate.limit:/);
});

test("example generates a catalog once and never overwrites the user's file", () => {
  const dir = mkdtempSync(join(tmpdir(), "mobs-sdk-"));
  const run = () => execFileSync(process.execPath, [fileURLToPath(new URL("example.ts", import.meta.url)), dir],
    { stdio: "pipe" });
  try {
    run();
    const path = join(dir, "mobs.yml");
    const before = readFileSync(path, "utf8");
    assert.match(before, /"demo:guard"/);
    assert.throws(run, /EEXIST/);
    assert.equal(readFileSync(path, "utf8"), before);
  } finally {
    rmSync(dir, { force: true, recursive: true });
  }
});
