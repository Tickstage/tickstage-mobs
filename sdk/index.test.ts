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
          { id: "opening", skills: [{ id: "one", level: 2, range: 24, target: "enemy" }] },
          { id: "middle", skills: [{ id: "two", target: "point" }], threshold: 0.65 },
          { id: "final", skills: [{ id: "three", target: "self" }], threshold: 0.2, speedMultiplier: 1.5 },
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
  rejectMob({ phases: [{ id: "a", target: "self" }] }, "phases[0].target");
  rejectMob({ phases: [{ id: "a", skills: [{id: "spell", target: "unknown"}] }] }, "phases[0].skills[0].target");
  rejectMob({ phases: [{ id: "a", skills: [{id: "spell", range: 30}] }] }, "phases[0].skills[0].range");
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

test("multi-skill stages support forward references, equal bounds and phase-local reuse", () => {
  const yaml = mobsYaml({ mobs: { guard: { entity: "HUSK", sight: 64, phases: [
    { id: "first", skills: [
      { id: "mod:follow", level: 1000, target: "point", minRange: 64, range: 64, priority: 100,
        intervalTicks: 72000, minHealth: 0.4, maxHealth: 0.4, after: "opener", windowTicks: 72000 },
      { id: "opener", target: "self", minRange: 0, range: 0.1, priority: 0, intervalTicks: 0 },
    ] },
    { id: "second", threshold: 0.5, skills: [{ id: "opener" }] },
    { id: "last", threshold: 0.25, skills: [{ id: "opener", target: "enemy" }] },
  ] } } });
  assert.match(yaml, /"after": "opener"/);
  assert.match(yaml, /"windowTicks": 72000/);
  assert.match(yaml, /"id": "opener"/);
  assert.equal(yaml.match(/"skills":/g)?.length, 3);
  const skills = Array.from({ length: 16 }, (_, i) => i === 15 ? { id: "s15" }
    : { id: "s" + i, after: "s" + (i + 1), windowTicks: 1 });
  defineMobs({ mobs: { guard: { entity: "HUSK", phases: [{ id: "first", skills }] } } });
});

test("multi-skill lists reject malformed, duplicate and conflicting definitions", () => {
  for (const skills of [true, {}, [], Array.from({ length: 17 }, (_, i) => ({ id: "s" + i }))]) {
    rejectMob({ phases: [{ id: "first", skills }] }, "phases[0].skills");
  }
  for (const legacy of [{ skill: "a" }, { skillLevel: 1 }, { skillRange: 12 }, { target: "self" }]) {
    rejectMob({ phases: [{ id: "first", skills: [{ id: "a" }], ...legacy }] }, "phases[0]." + Object.keys(legacy)[0]);
  }
  rejectMob({ phases: [{ id: "first", skills: [{}] }] }, "phases[0].skills[0].id");
  rejectMob({ phases: [{ id: "first", skills: [{ id: "a" }, { id: "a" }] }] }, "phases[0].skills[1].id");
  rejectMob({ phases: [{ id: "first", skills: [{ id: "a", skillLevel: 2 }] }] }, "phases[0].skills[0].skillLevel");
});

test("skill field bounds and prerequisites are validated with precise paths", () => {
  for (const [key, invalid] of Object.entries({
    level: [0, 1.1, 1001], target: ["ground"], minRange: [-1, 12.1], range: [0, 19, NaN],
    priority: [-1, 1.1, 101], intervalTicks: [-1, 1.5, 72001], minHealth: [-1, 1.1],
    maxHealth: [-1, 1.1], windowTicks: [1], after: ["BAD"],
  })) {
    for (const value of invalid) rejectMob({ phases: [{ id: "x", skills: [{ id: "a", [key]: value }] }] },
      "phases[0].skills[0]." + key);
  }
  rejectMob({ sight: 4, phases: [{ id: "x", skills: [{ id: "a", minRange: 5 }] }] }, "phases[0].skills[0].minRange");
  rejectMob({ phases: [{ id: "x", skills: [{ id: "a", minHealth: 0.5, maxHealth: 0.4 }] }] },
    "phases[0].skills[0].maxHealth");
  for (const window of [{}, { windowTicks: 0 }, { windowTicks: 1.5 }, { windowTicks: 72001 }]) {
    rejectMob({ phases: [{ id: "x", skills: [{ id: "a" }, { id: "b", after: "a", ...window }] }] },
      "phases[0].skills[1].windowTicks");
  }
});

test("after cannot reference another phase or form a cycle", () => {
  const follow = (id: string, after: string) => ({ id, after, windowTicks: 10 });
  rejectMob({ phases: [{ id: "first", skills: [{ id: "a" }] },
    { id: "second", threshold: 0.5, skills: [follow("b", "a")] }] }, "phases[1].skills[0].after");
  rejectMob({ phases: [{ id: "x", skills: [follow("a", "a")] }] }, "phases[0].skills[0].after");
  rejectMob({ phases: [{ id: "x", skills: [follow("c", "a"), follow("a", "b"), follow("b", "a")] }] },
    "phases[0].skills[1].after");
});

test("movement honors sight, keepDistance, explicit zero, and timing limits", () => {
  const yaml = mobsYaml({ mobs: {
    passive: { entity: "HUSK", keepDistance: 6, movement: { strafeRadius: 0, investigate: false } },
    close: { entity: "HUSK", movement: { strafeRadius: 2, switchTicks: 10, repathTicks: 5 } },
    far: { entity: "HUSK", sight: 20, keepDistance: 20,
      movement: { strafeRadius: 20, investigate: true, switchTicks: 1200, repathTicks: 100 } },
  } });
  assert.match(yaml, /"strafeRadius": 0/);
  assert.match(yaml, /"investigate": false/);
  assert.equal(yaml.match(/"switchTicks":/g)?.length, 2);
});

test("movement rejects non-mappings, unknown settings, and unsafe ranges", () => {
  for (const movement of [null, false, [], 1]) rejectMob({ movement }, "movement");
  for (const [field, invalid] of Object.entries({
    strafeRadius: [-1, 1.99, 18.1, "0", NaN],
    switchTicks: [9, 10.5, 1201],
    investigate: [1, "true", null],
    repathTicks: [4, 5.5, 101],
    unknown: [0],
  })) {
    for (const value of invalid) rejectMob({ movement: { [field]: value } }, "movement." + field);
  }
  rejectMob({ keepDistance: 8, movement: { strafeRadius: 7 } }, "movement.strafeRadius");
  rejectMob({ sight: 5, movement: { strafeRadius: 6 } }, "movement.strafeRadius");
  rejectMob({ phases: [{ id: "x", movement: {} }] }, "phases[0].movement");
});

test("tactics exports an opening chain and a melee phase without overwriting", () => {
  const dir = mkdtempSync(join(tmpdir(), "mobs-tactics-"));
  const run = () => execFileSync(process.execPath, [fileURLToPath(new URL("tactics.ts", import.meta.url)), dir],
    { stdio: "pipe" });
  try {
    run();
    const path = join(dir, "mobs.yml");
    const yaml = readFileSync(path, "utf8");
    assert.match(yaml, /"demo:tactics"/);
    assert.match(yaml, /"strafeRadius": 8/);
    assert.match(yaml, /"investigate": true/);
    const [opening, pressure] = yaml.split('"id": "pressure"');
    assert.match(opening, /"id": "ember_bolt".*"id": "frost_circle".*"after": "ember_bolt"/s);
    assert.match(opening, /"intervalTicks": 180/);
    assert.match(opening, /"windowTicks": 60/);
    assert.match(pressure, /"melee": 2/);
    assert.match(pressure, /"cast": 0/);
    assert.doesNotMatch(pressure, /"skills?":/);
    assert.throws(run, /EEXIST/);
    assert.equal(readFileSync(path, "utf8"), yaml);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test("reactive behavior emits nested choices, scoped variables, all actions and events", () => {
  const yaml = mobsYaml({ mobs: { guard: { entity: "HUSK", behavior: { selector: [
    { sequence: [{ event: "damaged" }, { condition: { field: "health", op: "le", value: 0.25 } }, { action: "retreat" }] },
    { sequence: [{ event: "engage" }, { condition: { field: "distance", op: "lt", value: 8 } }, { action: "cast" }] },
    { sequence: [{ event: "phaseChange" }, { condition: { field: "combatTicks", op: "ge", value: 10 } }, { action: "approach" }] },
    { sequence: [{ event: "released" }, { condition: { field: "phase.chain-2", op: "ne", value: -1 } }, { action: "melee" }] },
    { sequence: [{ event: "targetChange" }, { condition: { field: "combat.score.a", op: "gt", value: 2 } },
      { condition: { field: "mob.last_hit", op: "eq", value: 0 } }, { action: "wait" }] },
  ] } } } });
  assert.match(yaml, /"behavior":\s+"selector":\s+-\s+"sequence":/);
  assert.match(yaml, /"field": "phase.chain-2"/);
  assert.match(yaml, /"event": "targetChange"/);
  assert.equal(yaml.match(/"action":/g)?.length, 5);
});

test("behavior rejects malformed nodes and nonterminal direct sequence actions", () => {
  for (const behavior of [1, [], null, {}, { event: "engage", action: "wait" }])
    rejectMob({ behavior }, "behavior");
  rejectMob({ behavior: { foo: "melee" } }, "behavior.foo");
  rejectMob({ behavior: { sequence: [] } }, "behavior.sequence");
  rejectMob({ behavior: { selector: "melee" } }, "behavior.selector");
  rejectMob({ behavior: { event: "damage" } }, "behavior.event");
  rejectMob({ behavior: { action: "return_home" } }, "behavior.action");
  rejectMob({ behavior: { sequence: [{ action: "cast" }, { action: "wait" }] } }, "behavior.sequence[0].action");
  rejectMob({ behavior: { sequence: [{ event: "engage" }] } }, "behavior.sequence[0].event");
  rejectMob({ behavior: { selector: [{ event: "engage" }] } }, "behavior.selector[0].event");
  rejectMob({ behavior: { sequence: [{ event: "bad" }, { action: "wait" }] } }, "behavior.sequence[0].event");
  rejectMob({ behavior: { sequence: [{ selector: [{ action: "cast" }] }, { action: "wait" }] } },
    "behavior.sequence[0].selector");
  rejectMob({ behavior: { selector: [null] } }, "behavior.selector[0]");
  rejectMob({ phases: [{ id: "first", behavior: { action: "wait" } }] }, "phases[0].behavior");
});

test("behavior condition fields follow Memory key rules and require finite values", () => {
  const max = `mob.${"a".repeat(48)}` as const;
  const condition = { field: "health", op: "lt", value: 1 } as const;
  defineMobs({ mobs: { guard: { entity: "HUSK", behavior: { sequence: [
    { condition: { ...condition, field: max } }, { selector: [{ action: "melee" }, { action: "wait" }] },
  ] } } } });
  const reject = (condition: unknown, key: string) => rejectMob(
    { behavior: { sequence: [{ condition }, { action: "wait" }] } }, "behavior.sequence[0].condition." + key);
  for (const field of ["hp", "world.x", "combat.", "mob.1", "phase.X", max + "x", 3])
    reject({ ...condition, field }, "field");
  for (const value of [Infinity, NaN, "1", false, null]) reject({ ...condition, value }, "value");
  reject({ ...condition, op: ">=" }, "op");
  reject({ field: "health", op: "lt" }, "value");
  reject({ ...condition, extra: 1 }, "extra");
});

test("behavior caps total occurrences and depth including root independently per mob", () => {
  const action = { action: "wait" } as const;
  const group = { selector: Array.from({ length: 63 }, () => action) };
  const mob = { entity: "HUSK", behavior: group } as const;
  defineMobs({ mobs: { one: mob, two: mob } });
  rejectMob({ behavior: { selector: [...group.selector, action] } }, "behavior.selector[63]");
  let behavior: NonNullable<Mob["behavior"]> = action;
  for (let i = 1; i < 8; i++) behavior = { selector: [behavior] };
  defineMobs({ mobs: { deep: { entity: "HUSK", behavior } } });
  rejectMob({ behavior: { selector: [behavior] } }, "behavior" + ".selector[0]".repeat(8));
  const cycle: { selector: unknown[] } = { selector: [] };
  cycle.selector.push(cycle);
  rejectMob({ behavior: cycle }, "behavior" + ".selector[0]".repeat(8));
});

test("inheritance preserves forward references and only exports authored fields", () => {
  const catalog = defineMobs({ mobs: {
    child: { extends: "pack:base", growth: { minLevel: 8 }, movement: { investigate: true }, sight: 8 },
    elite: { extends: "child", entity: "VINDICATOR", growth: { eliteChance: 1, eliteDamage: 10 } },
    "pack:base": { entity: "HUSK", sight: 14, movement: { strafeRadius: 12 }, growth: { minLevel: 2, maxLevel: 4 } },
  }, spawns: { gate: { mob: "child", world: "world", x: 0, y: 60, z: 0 } } });
  const yaml = mobsYaml(catalog);
  assert.match(yaml, /"child":\s+"extends": "pack:base"/);
  assert.equal(yaml.match(/"entity":/g)?.length, 2);
  assert.equal(yaml.match(/"strafeRadius":/g)?.length, 1);
  assert.equal(yaml.match(/"maxLevel":/g)?.length, 1);
  assert.equal(Object.hasOwn(catalog.mobs.child, "entity"), false);
});

test("inheritance validates merged fields and rejects invalid references", () => {
  for (const parent of ["unknown", "constructor", "bad/name", ["one", "two"], null])
    rejectMob({ extends: parent }, "extends");
  assert.throws(() => defineMobs({ mobs: { one: { extends: "two" }, two: { extends: "one" } } }),
    /mobs.one.extends: cyclic/);
  assert.throws(() => defineMobs({ mobs: {
    child: { extends: "base", sight: 8 },
    base: { entity: "HUSK", movement: { strafeRadius: 12 } },
  } }), /mobs.child.movement.strafeRadius:/);
  assert.throws(() => defineMobs({ mobs: {
    base: { entity: "HUSK", sight: 8 },
    child: { extends: "base", phases: [{ id: "x", skills: [{ id: "one", range: 9 }] }] },
  } }), /mobs.child.phases\[0\].skills\[0\].range:/);
  assert.throws(() => defineMobs({ mobs: { broken: {} } } as unknown as Catalog), /mobs.broken.entity:/);
});

test("depth is bounded even when parent definitions precede children", () => {
  const mobs: Record<string, Mob> = { m1: { entity: "HUSK" } };
  for (let i = 2; i <= 16; i++) mobs["m" + i] = { extends: "m" + (i - 1) };
  defineMobs({ mobs });
  mobs.m17 = { extends: "m16" };
  assert.throws(() => defineMobs({ mobs }), /mobs.m17.extends: inheritance depth/);
  assert.throws(() => defineMobs({ mobs: Object.fromEntries(Object.entries(mobs).reverse()) }),
    /mobs.m17.extends: inheritance depth/);
});

test("growth supports fixed levels, capped attributes and inclusive bounds", () => {
  const yaml = mobsYaml({ mobs: {
    fixed: { entity: "HUSK", growth: { minLevel: 1000, healthPerLevel: 100, damagePerLevel: 100,
      eliteChance: 1, eliteHealth: 10, eliteDamage: 10 } },
    ranged: { extends: "fixed", growth: { minLevel: 1, maxLevel: 1000, healthPerLevel: 0,
      damagePerLevel: 0.125, eliteChance: 0, eliteHealth: 1, eliteDamage: 1 } },
  } });
  assert.equal(yaml.match(/"maxLevel":/g)?.length, 1);
  assert.match(yaml, /"damagePerLevel": 0.125/);
  for (const [field, invalid] of Object.entries({
    minLevel: [0, 1001, 1.5], maxLevel: [0, 1.5, 1001],
    healthPerLevel: [-1, 100.01, NaN], damagePerLevel: [-1, 101, Infinity],
    eliteChance: [-1, 1.1, false], eliteHealth: [0, 10.1, "1"], eliteDamage: [0.5, 11, null],
    unknown: [1],
  })) for (const value of invalid) rejectMob({ growth: { [field]: value } }, "growth." + field);
  rejectMob({ growth: { minLevel: 2, maxLevel: 1 } }, "growth.maxLevel");
  rejectMob({ growth: true }, "growth");
});

test("squads allow neutral members, defaults, and inclusive limits", () => {
  const yaml = mobsYaml({ mobs: {
    a: { entity: "HUSK", squad: { id: "demo:unit.a", radius: 1, ttlTicks: 5, role: "leader" } },
    b: { extends: "a", squad: { id: "demo:unit.a", radius: 128, ttlTicks: 200, role: "flank" } },
    c: { extends: "a", squad: { id: "demo:unit.a" } },
    d: { extends: "c", faction: "other", squad: { id: "demo:unit.a", radius: 3.5, role: "guard" } },
  } });
  assert.equal(yaml.match(/"id": "demo:unit.a"/g)?.length, 4);
  assert.equal(yaml.match(/"ttlTicks":/g)?.length, 2);
  assert.equal(yaml.match(/"role":/g)?.length, 3);
});

test("squad validation checks ID, role, duration, radius and complete overrides", () => {
  rejectMob({ squad: false }, "squad");
  rejectMob({ squad: {} }, "squad.id");
  for (const [key, invalid] of Object.entries({
    id: ["", "Bad", "unit/a", "x".repeat(97), null],
    role: ["Leader", "medic", 1], radius: [0.99, 128.01, Infinity, "2"], ttlTicks: [4, 200.01, 5.5, NaN],
    extra: [true],
  })) for (const value of invalid) rejectMob({ squad: { id: "s", [key]: value } }, "squad." + key);
  assert.throws(() => defineMobs({ mobs: {
    base: { entity: "HUSK", squad: { id: "team" } },
    child: { extends: "base", squad: { role: "leader" } },
  } } as unknown as Catalog), /mobs.child.squad.id:/);
});

test("squad fixture emits four stationary roles and a levelled leader without overwriting", () => {
  const dir = mkdtempSync(join(tmpdir(), "mobs-squad-"));
  const run = () => execFileSync(process.execPath, [fileURLToPath(new URL("squad.ts", import.meta.url)), dir],
    { stdio: "pipe" });
  try {
    run();
    const path = join(dir, "mobs.yml");
    const yaml = readFileSync(path, "utf8");
    assert.deepEqual([...yaml.matchAll(/^  "([a-z]+)":$/gm)].map(match => match[1]),
      ["lead", "rush", "wing", "sentry"]);
    assert.deepEqual([...yaml.matchAll(/"role": "([a-z]+)"/g)].map(match => match[1]),
      ["leader", "assault", "flank", "guard"]);
    assert.equal(yaml.match(/"extends": "rush"/g)?.length, 3);
    assert.equal(yaml.match(/"id": "demo:patrol"/g)?.length, 4);
    assert.match(yaml, /"name": ".*\{level\}"/);
    assert.match(yaml, /"minLevel": 2\s+"healthPerLevel": 10/);
    assert.match(yaml, /"entity": "HUSK"\s+"health": 60\s+"sight": 24\s+"leash": 40\s+"speed": 0.5/);
    assert.match(yaml, /"behavior":\s+"action": "wait"/);
    assert.doesNotMatch(yaml, /"faction":/);
    assert.throws(run, /EEXIST/);
    assert.equal(readFileSync(path, "utf8"), yaml);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test("area spawns bound wave size by the explicit or default spawn limit", () => {
  const mobs = { guard: { entity: "HUSK" } } as const;
  const point = { mob: "guard", world: "world", x: 1, y: 64, z: -1 };
  const yaml = mobsYaml({ mobs, spawns: {
    old: point,
    fixed: { ...point, radius: 0, waveSize: 1 },
    ring: { ...point, radius: 6.5, waveSize: 3, limit: 5 },
    large: { ...point, radius: 64, waveSize: 128, limit: 128 },
  } });
  assert.equal(yaml.match(/"waveSize":/g)?.length, 3);
  assert.match(yaml, /"radius": 6.5/);
  assert.match(yaml, /"waveSize": 128/);
  for (const radius of [-0.1, 64.1, NaN, Infinity, "2", null])
    assert.throws(() => mobsYaml({ mobs, spawns: { gate: { ...point, radius } } } as Catalog), /spawns.gate.radius:/);
  for (const waveSize of [0, 1.5, 3, NaN, Infinity])
    assert.throws(() => mobsYaml({ mobs, spawns: { gate: { ...point, limit: 2, waveSize } } }), /spawns.gate.waveSize:/);
  assert.throws(() => mobsYaml({ mobs, spawns: { gate: { ...point, waveSize: 2 } } }), /spawns.gate.waveSize:/);
});

test("natural rules resolve templates and isolate exact world and source pairs", () => {
  const mobs = { guard: { entity: "HUSK" }, veteran: { extends: "guard" } } as const;
  const rule = { world: "world", source: "ZOMBIE", mob: "veteran" } as const;
  const yaml = mobsYaml({ mobs, natural: {
    "demo:gate": rule,
    second: { ...rule, world: "World", chance: 0, limit: 1 },
    third: { ...rule, source: "VINDICATOR", chance: 1, limit: 128 },
    fourth: { ...rule, source: "SKELETON", chance: 0.125 },
    fifth: { ...rule, source: "WITHER_SKELETON" },
    sixth: { ...rule, source: "HUSK" },
  } });
  assert.match(yaml, /"natural":\s+"demo:gate":/);
  assert.equal(yaml.match(/"source":/g)?.length, 6);
  assert.equal(yaml.match(/"limit":/g)?.length, 2);
  assert.equal(yaml.match(/"chance":/g)?.length, 3);
  assert.throws(() => defineMobs({ mobs, natural: { a: rule, b: { ...rule, mob: "guard", chance: 0 } } }),
    /natural.b.source:.*natural.a/);
});

test("natural rule diagnostics cover invalid maps, IDs, missing fields, references and numeric bounds", () => {
  const mobs = { guard: { entity: "HUSK" } } as const;
  const rule = { world: "world", source: "HUSK", mob: "guard" } as const;
  const validate = (natural: unknown) => mobsYaml({ mobs, natural } as Catalog);
  assert.throws(() => validate([]), /natural:/);
  assert.throws(() => validate({ "bad/name": rule }), /natural.bad\/name:/);
  assert.throws(() => validate({ test: {} }), /natural.test.world:/);
  assert.throws(() => validate({ test: { world: "world" } }), /natural.test.source:/);
  assert.throws(() => validate({ test: { world: "world", source: "HUSK" } }), /natural.test.mob:/);
  for (const [field, values] of Object.entries({
    source: ["CREEPER", "husk", false], world: [" ", "", null, 3],
    mob: ["unknown", "constructor", "bad/id"], limit: [0, 1.5, 129, NaN],
    chance: [-0.01, 1.01, Infinity, "1"], radius: [2],
  })) for (const value of values)
    assert.throws(() => validate({ test: { ...rule, [field]: value } }), (error: unknown) =>
      error instanceof TypeError && error.message.startsWith("natural.test." + field + ":"));
});

test("loot tables coexist with ordinary drops and inherited rewards", () => {
  const entries = Array.from({ length: 64 }, (_, i) => ({ id: "i" + i, material: "STONE", amount: 64, pity: 10000 }));
  const yaml = mobsYaml({ mobs: {
    basic: { entity: "HUSK", drops: [{ material: "DIRT" }], rewards: { table: "demo:prize", minShare: 0, radius: 1 } },
    child: { extends: "basic" },
    elite: { extends: "child", rewards: { table: "elite", minShare: 1, radius: 256 } },
  }, lootTables: {
    "demo:prize": entries,
    elite: [{ id: "i0", material: "IRON_INGOT", amount: 1, chance: 0, pity: 0 }],
  } });
  assert.equal(yaml.match(/"rewards":/g)?.length, 2);
  assert.equal(yaml.match(/"pity": 10000/g)?.length, 64);
  assert.match(yaml, /"material": "DIRT"/);
  assert.match(yaml, /"pity": 0/);
  assert.throws(() => defineMobs({ mobs: { basic: { entity: "HUSK" } },
    lootTables: { full: [...entries, { id: "extra", material: "STONE" }] } }), /lootTables.full:/);
  rejectMob({ drops: [{ material: "DIRT", pity: 1 }] }, "drops[0].pity");
});

test("loot entries require unique IDs and validate material, amount, chance and pity", () => {
  const mobs = { base: { entity: "HUSK" } } as const;
  const entry = { id: "first", material: "STONE" };
  const validate = (lootTables: unknown) => defineMobs({ mobs, lootTables } as Catalog);
  assert.throws(() => validate([]), /lootTables:/);
  assert.throws(() => validate({ "bad/id": [entry] }), /lootTables.bad\/id:/);
  assert.throws(() => validate({ box: {} }), /lootTables.box:/);
  assert.throws(() => validate({ box: [] }), /lootTables.box:/);
  assert.throws(() => validate({ box: [{ material: "STONE" }] }), /lootTables.box\[0\].id:/);
  assert.throws(() => validate({ box: [entry, entry] }), /lootTables.box\[1\].id:/);
  for (const [field, values] of Object.entries({
    id: ["Bad", "a/b", 3], material: ["AIR", "LEGACY_STONE", "stone"], amount: [0, 1.5, 65],
    chance: [-0.01, 1.1, NaN], pity: [-1, 10001, 1.5, Infinity, "1"], extra: [0],
  })) for (const value of values)
    assert.throws(() => validate({ box: [{ ...entry, [field]: value }] }), (error: unknown) =>
      error instanceof TypeError && error.message.startsWith("lootTables.box[0]." + field + ":"));
});

test("reward table references and eligibility are checked after inheritance", () => {
  rejectMob({ rewards: { table: "missing" } }, "rewards.table");
  const validate = (rewards: unknown) => defineMobs({ mobs: {
    base: { entity: "HUSK", rewards: { table: "box" } },
    child: { extends: "base", rewards },
  }, lootTables: { box: [{ id: "drop", material: "STONE" }] } } as Catalog);
  assert.throws(() => validate([]), /mobs.child.rewards:/);
  assert.throws(() => validate({ minShare: 0.1 }), /mobs.child.rewards.table:/);
  for (const [field, values] of Object.entries({
    table: ["unknown", "constructor", "bad/id"], minShare: [-0.01, 1.01, false],
    radius: [0, 256.1, Infinity, null], chance: [1],
  })) for (const value of values)
    assert.throws(() => validate({ table: "box", [field]: value }), (error: unknown) =>
      error instanceof TypeError && error.message.startsWith("mobs.child.rewards." + field + ":"));
});

test("reward fixture separates guaranteed and pity-only loot and refuses overwrites", () => {
  const dir = mkdtempSync(join(tmpdir(), "mobs-rewards-"));
  const run = () => execFileSync(process.execPath, [fileURLToPath(new URL("rewards.ts", import.meta.url)), dir],
    { stdio: "pipe" });
  try {
    run();
    const path = join(dir, "mobs.yml");
    const yaml = readFileSync(path, "utf8");
    assert.match(yaml, /"prize":\s+"entity": "HUSK"\s+"health": 20\s+"behavior":\s+"action": "wait"/);
    assert.match(yaml, /"table": "patrol"\s+"minShare": 0.2/);
    assert.match(yaml, /"material": "EMERALD"\s+"amount": 1\s+"chance": 1/);
    assert.match(yaml, /"material": "DIAMOND"\s+"amount": 1\s+"chance": 0\s+"pity": 2/);
    assert.throws(run, /EEXIST/);
    assert.equal(readFileSync(path, "utf8"), yaml);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test("movement modes cover every supported entity and keep legacy defaults", () => {
  for (const entity of ["ZOMBIE", "HUSK", "VINDICATOR", "SKELETON", "WITHER_SKELETON"] as const) {
    const yaml = mobsYaml({ mobs: {
      legacy: { entity },
      ground: { entity, movement: { mode: "ground" } },
      flyer: { entity, movement: { mode: "fly", hoverHeight: 8 } },
    } });
    assert.equal(yaml.match(/"mode":/g)?.length, 2);
    rejectMob({ entity, movement: { mode: "swim" } }, "movement.mode");
  }
  for (const entity of ["BLAZE", "GUARDIAN", "DROWNED"] as const) {
    const mode = entity === "BLAZE" ? "fly" : "swim";
    defineMobs({ mobs: { guard: { entity, movement: { mode } } } });
    rejectMob({ entity }, "movement.mode");
    rejectMob({ entity, movement: {} }, "movement.mode");
    rejectMob({ entity, movement: { mode: "ground" } }, "movement.mode");
    rejectMob({ entity, movement: { mode: mode === "fly" ? "swim" : "fly" } }, "movement.mode");
  }
  rejectMob({ movement: { mode: "FLY" } }, "movement.mode");
});

test("hover height is fly-only and final entity/mode checks follow template inheritance", () => {
  const yaml = mobsYaml({ mobs: {
    blaze: { entity: "BLAZE", movement: { mode: "fly", hoverHeight: 0 } },
    high: { extends: "blaze", movement: { mode: "fly", hoverHeight: 7.5 } },
    fish: { entity: "GUARDIAN", movement: { mode: "swim" } },
    diver: { extends: "fish", entity: "DROWNED" },
  }, natural: {
    sky: { world: "world", source: "BLAZE", mob: "high" },
    lake: { world: "world", source: "GUARDIAN", mob: "diver" },
    river: { world: "world", source: "DROWNED", mob: "fish" },
  } });
  assert.match(yaml, /"hoverHeight": 0/);
  assert.match(yaml, /"hoverHeight": 7.5/);
  assert.equal(yaml.match(/"source":/g)?.length, 3);
  for (const hoverHeight of [-1, 8.01, Infinity, NaN, "0", null])
    rejectMob({ movement: { mode: "fly", hoverHeight } }, "movement.hoverHeight");
  rejectMob({ movement: { hoverHeight: 0 } }, "movement.hoverHeight");
  rejectMob({ entity: "DROWNED", movement: { mode: "swim", hoverHeight: 0 } }, "movement.hoverHeight");
  assert.throws(() => defineMobs({ mobs: {
    base: { entity: "BLAZE", movement: { mode: "fly" } },
    child: { extends: "base", movement: { investigate: true } },
  } }), /mobs.child.movement.mode:/);
  assert.throws(() => defineMobs({ mobs: {
    base: { entity: "GUARDIAN", movement: { mode: "swim" } },
    child: { extends: "base", entity: "HUSK" },
  } }), /mobs.child.movement.mode:/);
});

test("optional models export all animation hooks and preserve model-specific naming rules", () => {
  const yaml = mobsYaml({ mobs: {
    base: { entity: "HUSK", model: { id: "0", animations: {
      idle: "Idle", walk: "walk_2", melee: "attack.A", cast: "Cast-2", hurt: "3", phaseChange: "X".repeat(96),
    } } },
    child: { extends: "base" },
    replacement: { extends: "base", model: { id: "_" + "a".repeat(95) } },
    empty: { extends: "base", model: { id: "guard.v2-alt", animations: {} } },
  } });
  assert.equal(yaml.match(/"model":/g)?.length, 3);
  assert.match(yaml, /"animations": \{\}/);
  assert.match(yaml, /"melee": "attack\.A"/);
  assert.match(yaml, /"phaseChange": "X{96}"/);
});

test("models reject malformed fields, unknown hooks and partial overrides missing the model ID", () => {
  for (const model of [true, "guard", []]) rejectMob({ model }, "model");
  rejectMob({ model: {} }, "model.id");
  for (const id of ["", "Upper", ".guard", "-guard", "pack:guard", "bad/a", "a".repeat(97), 1])
    rejectMob({ model: { id } }, "model.id");
  rejectMob({ model: { id: "guard", name: "x" } }, "model.name");
  rejectMob({ model: { id: "guard", animations: [] } }, "model.animations");
  rejectMob({ model: { id: "guard", animations: { attack: "hit" } } }, "model.animations.attack");
  for (const name of ["", "idle 1", "walk/a", "file:key", "x".repeat(97), false, 12, null])
    rejectMob({ model: { id: "guard", animations: { idle: name } } }, "model.animations.idle");
  assert.throws(() => defineMobs({ mobs: {
    base: { entity: "HUSK", model: { id: "guard" } },
    child: { extends: "base", model: { animations: { idle: "standing" } } },
  } } as unknown as Catalog), /mobs.child.model.id:/);
});

test("model yaw offset preserves native orientation and accepts finite signed degrees", () => {
  const yaml = mobsYaml({ mobs: {
    native: { entity: "HUSK", model: { id: "guard" } },
    zero: { extends: "native", model: { id: "guard", yawOffset: 0 } },
    left: { extends: "native", model: { id: "guard", yawOffset: -180 } },
    right: { extends: "native", model: { id: "guard", yawOffset: 180 } },
    tilted: { extends: "native", model: { id: "guard", yawOffset: -12.5, animations: { idle: "Idle" } } },
  } });
  assert.deepEqual([...yaml.matchAll(/"yawOffset": (-?[\d.]+)/g)].map(match => Number(match[1])),
    [0, -180, 180, -12.5]);
  for (const yawOffset of [-180.1, 180.1, Infinity, NaN, "90", true, null])
    rejectMob({ model: { id: "guard", yawOffset } }, "model.yawOffset");
});

test("rules preserve ordered events, conditions and variable updates, including pulse", () => {
  const yaml = mobsYaml({ mobs: {
    guard: { entity: "HUSK", rules: [
      { event: "engage", actions: [{ op: "set", key: "combat.hits", value: 0 }] },
      { event: "damaged", actions: [{ op: "add", key: "combat.hits", value: 1 }] },
      { event: "targetChange", actions: [{ op: "set", key: "mob.target-2", value: -1 }] },
      { event: "released", actions: [{ op: "multiply", key: "phase.power", value: 1.25 }] },
      { event: "phaseChange", cooldownTicks: 72000, actions: [{ op: "set", key: "phase.power", value: 2 }] },
      { event: "pulse", cooldownTicks: 0, conditions: [
        { field: "combat.hits", op: "ge", value: 1 }, { field: "health", op: "le", value: 0.5 },
      ], actions: [{ op: "add", key: "mob.score.1", value: 3 }, { op: "set", key: "combat.hits", value: 0 }] },
    ] },
    child: { extends: "guard" },
  } });
  assert.equal(yaml.match(/"event":/g)?.length, 6);
  assert.equal(yaml.match(/"cooldownTicks":/g)?.length, 2);
  assert.match(yaml, /"event": "pulse"[\s\S]*"field": "combat.hits"[\s\S]*"key": "mob.score.1"[\s\S]*"key": "combat.hits"/);
  rejectMob({ behavior: { sequence: [{ event: "pulse" }, { action: "wait" }] } }, "behavior.sequence[0].event");
});

test("rule and child limits are inclusive, with omitted conditions allowed", () => {
  const condition = { field: "combatTicks", op: "gt", value: 0 } as const;
  const action = { key: "phase.x", op: "add", value: 1 } as const;
  const rule = { event: "pulse", actions: Array.from({ length: 8 }, () => action),
    conditions: Array.from({ length: 8 }, () => condition) } as const;
  const rules = Array.from({ length: 32 }, () => rule);
  defineMobs({ mobs: { guard: { entity: "HUSK", rules } } });
  for (const invalid of [[], [...rules, rule], {}, null]) rejectMob({ rules: invalid }, "rules");
  for (const conditions of [[], [...rule.conditions, condition], {}, null])
    rejectMob({ rules: [{ ...rule, conditions }] }, "rules[0].conditions");
  for (const actions of [[], [...rule.actions, action], {}, null])
    rejectMob({ rules: [{ ...rule, actions }] }, "rules[0].actions");
  rejectMob({ rules: [{ event: "engage" }] }, "rules[0].actions");
  rejectMob({ rules: [{ actions: [action] }] }, "rules[0].event");
  rejectMob({ phases: [{ id: "one", rules }] }, "phases[0].rules");
  rejectMob({ rules: [{ ...rule, event: "tick" }] }, "rules[0].event");
  rejectMob({ rules: [{ ...rule, priority: 1 }] }, "rules[0].priority");
  for (const cooldownTicks of [-1, 1.5, 72001, NaN, "1"])
    rejectMob({ rules: [{ ...rule, cooldownTicks }] }, "rules[0].cooldownTicks");
});

test("rule conditions share behavior comparisons but actions only write scoped variables", () => {
  const action = { key: "mob.x", op: "set", value: 1 };
  const condition = { field: "distance", op: "lt", value: 4 };
  const rule = { event: "damaged", actions: [action] };
  for (const [field, invalid] of Object.entries({
    field: ["hp", "mob.", "combat.Bad", "world.x"], op: ["<", "set"], value: [NaN, Infinity, "2"], unknown: [1],
  })) for (const value of invalid)
    rejectMob({ rules: [{ ...rule, conditions: [{ ...condition, [field]: value }] }] }, "rules[0].conditions[0]." + field);
  for (const [field, invalid] of Object.entries({
    key: ["health", "combatTicks", "distance", "target.x", "mob.X", "combat.", "phase." + "a".repeat(49)],
    op: ["divide", "eq"], value: [NaN, -Infinity, true, "1"], unknown: [1],
  })) for (const value of invalid)
    rejectMob({ rules: [{ ...rule, actions: [{ ...action, [field]: value }] }] }, "rules[0].actions[0]." + field);
  rejectMob({ rules: [{ ...rule, actions: [{ key: "phase.x", op: "set" }] }] }, "rules[0].actions[0].value");
  rejectMob({ rules: [{ ...rule, actions: [{ op: "add", value: 0 }] }] }, "rules[0].actions[0].key");
  rejectMob({ rules: [{ ...rule, actions: [{ key: "combat.x", value: 0 }] }] }, "rules[0].actions[0].op");
});

test("boss settings support independent health and inclusive timing and multiplier bounds", () => {
  const yaml = mobsYaml({ mobs: {
    shared: { entity: "HUSK", boss: { pool: "demo:twins", shield: 1024, enrageTicks: 72000,
      enrageDamage: 10, enrageSpeed: 3, wipeTicks: 72000 } },
    sibling: { extends: "shared" },
    solo: { extends: "shared", boss: { shield: 0, enrageTicks: 0, enrageDamage: 1, enrageSpeed: 1, wipeTicks: 5 } },
    defaults: { extends: "shared", boss: {} },
    partial: { entity: "HUSK", boss: { shield: 0.25, enrageDamage: 1.5, enrageSpeed: 1.2 } },
  } });
  assert.equal(yaml.match(/"pool":/g)?.length, 1);
  assert.equal(yaml.match(/"boss":/g)?.length, 4);
  assert.match(yaml, /"boss": \{\}/);
  assert.match(yaml, /"shield": 0.25/);
  assert.match(yaml, /"enrageTicks": 0/);
});

test("boss settings reject invalid groups, non-finite numbers and fractional tick counts", () => {
  for (const boss of [null, false, "boss", []]) rejectMob({ boss }, "boss");
  for (const [key, invalid] of Object.entries({
    pool: ["", "team/A", "Boss", "a".repeat(97), true],
    shield: [-1, 1024.01, NaN, "0"], enrageTicks: [-1, 72001, 1.1],
    enrageDamage: [0.99, 10.01, Infinity], enrageSpeed: [0, 3.1, false],
    wipeTicks: [4, 5.1, 72001, null], undeclared: [1],
  })) for (const value of invalid) rejectMob({ boss: { [key]: value } }, "boss." + key);
  rejectMob({ phases: [{ id: "first", boss: {} }] }, "phases[0].boss");
});

test("boss fixture exports a stationary twin with shared health and never overwrites", () => {
  const dir = mkdtempSync(join(tmpdir(), "mobs-boss-"));
  const run = () => execFileSync(process.execPath, [fileURLToPath(new URL("boss.ts", import.meta.url)), dir],
    { stdio: "pipe" });
  try {
    run();
    const path = join(dir, "mobs.yml");
    const yaml = readFileSync(path, "utf8");
    assert.match(yaml, /"twin":\s+"entity": "HUSK"\s+"health": 100\s+"behavior":\s+"action": "wait"/);
    assert.match(yaml, /"bossBar": true\s+"boss":\s+"pool": "twins"\s+"shield": 10/);
    assert.match(yaml, /"enrageTicks": 30\s+"wipeTicks": 40/);
    assert.throws(run, /EEXIST/);
    assert.equal(readFileSync(path, "utf8"), yaml);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test("cadence accepts inclusive ranges and leaves dynamic defaults for the server", () => {
  const yaml = mobsYaml({ mobs: {
    base: { entity: "HUSK", sight: 20, cadence: { idleTicks: 5, sleepTicks: 5, sleepRadius: 20 } },
    slow: { extends: "base", cadence: { idleTicks: 100, sleepTicks: 400, sleepRadius: 256 } },
    custom: { extends: "base", cadence: { idleTicks: 85 } },
    fractional: { extends: "base", cadence: { sleepRadius: 24.5 } },
    inherited: { extends: "base" },
  } });
  assert.equal(yaml.match(/"cadence":/g)?.length, 4);
  assert.equal(yaml.match(/"sleepTicks":/g)?.length, 2);
  assert.equal(yaml.match(/"sleepRadius":/g)?.length, 3);
  assert.match(yaml, /"sleepRadius": 24.5/);
});

test("cadence validates default and inherited sight and idle dependencies", () => {
  for (const cadence of [null, [], "fast"]) rejectMob({ cadence }, "cadence");
  for (const [field, values] of Object.entries({
    idleTicks: [4, 100.1, 6.5, NaN], sleepTicks: [14, 401, 20.5, "60"],
    sleepRadius: [17.9, 257, Infinity, false], other: [1],
  })) for (const value of values) rejectMob({ cadence: { [field]: value } }, "cadence." + field);
  rejectMob({ cadence: { idleTicks: 80, sleepTicks: 79 } }, "cadence.sleepTicks");
  assert.throws(() => defineMobs({ mobs: {
    base: { entity: "HUSK", cadence: { sleepRadius: 20 } },
    child: { extends: "base", sight: 21 },
  } }), /mobs.child.cadence.sleepRadius:/);
});

test("load fixture emits 128 distinct single-mob points on four rings without overwriting", () => {
  const dir = mkdtempSync(join(tmpdir(), "mobs-load-"));
  const run = () => execFileSync(process.execPath, [fileURLToPath(new URL("load.ts", import.meta.url)), dir],
    { stdio: "pipe" });
  try {
    run();
    const path = join(dir, "mobs.yml");
    const yaml = readFileSync(path, "utf8");
    assert.match(yaml, /"probe":\s+"entity": "HUSK"\s+"health": 60\s+"sight": 22\s+"leash": 32/);
    assert.match(yaml, /"behavior":\s+"action": "wait"/);
    assert.match(yaml, /"cadence":\s+"idleTicks": 15\s+"sleepTicks": 60\s+"sleepRadius": 30/);
    const points = yaml.split(/^  "spawn\d+":$/m).slice(1);
    assert.equal(points.length, 128);
    const cells = new Set<string>();
    const counts = new Map<number, number>();
    for (const point of points) {
      assert.match(point, /"mob": "probe"\s+"world": "world"/);
      assert.match(point, /"activationRange": 48\s+"limit": 1\s+"respawnTicks": 72000/);
      const coordinates = point.match(/"x": (\S+)\s+"y": -60\s+"z": (\S+)/);
      assert.ok(coordinates);
      const x = Number(coordinates[1]), z = Number(coordinates[2]);
      cells.add(Math.floor(x) + "," + Math.floor(z));
      const radius = Math.hypot(x - 0.5, z - 0.5);
      assert.ok(Math.abs(radius - Math.round(radius)) < 1e-8);
      counts.set(Math.round(radius), (counts.get(Math.round(radius)) ?? 0) + 1);
    }
    assert.equal(cells.size, 128);
    assert.deepEqual([...counts.entries()], [[13, 32], [15, 32], [17, 32], [19, 32]]);
    assert.throws(run, /EEXIST/);
    assert.equal(readFileSync(path, "utf8"), yaml);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test("global decision budget keeps server defaults and accepts zero only for the time limit", () => {
  const mobs = { guard: { entity: "HUSK" } } as const;
  assert.doesNotMatch(mobsYaml({ mobs }), /"budget"/);
  assert.match(mobsYaml({ mobs, budget: {} }), /"budget": \{\}/);
  assert.match(mobsYaml({ mobs, budget: { maxDecisions: 1, maxMicros: 0 } }), /"maxMicros": 0/);
  assert.doesNotMatch(mobsYaml({ mobs, budget: { maxMicros: 4000 } }), /"maxDecisions"/);
  defineMobs({ mobs, budget: { maxDecisions: 512, maxMicros: 50000 } });
  const validate = (budget: unknown) => mobsYaml({ mobs, budget } as Catalog);
  for (const invalid of [false, [], "fast", null]) assert.throws(() => validate(invalid), /budget:/);
  for (const [field, values] of Object.entries({
    maxDecisions: [0, 513, 1.5, NaN, "1"], maxMicros: [-1, 50001, 0.1, Infinity, true], unknown: [0],
  })) for (const value of values)
    assert.throws(() => validate({ [field]: value }), (error: unknown) =>
      error instanceof TypeError && error.message.startsWith("budget." + field + ":"));
  rejectMob({ budget: { maxDecisions: 10 } }, "budget");
});

test("battle fixture mixes 32 melee and 32 ranged mobs on separate rings with distinct spawn IDs", () => {
  const dir = mkdtempSync(join(tmpdir(), "mobs-battle-"));
  const run = () => execFileSync(process.execPath, [fileURLToPath(new URL("battle.ts", import.meta.url)), dir],
    { stdio: "pipe" });
  try {
    run();
    const path = join(dir, "mobs.yml");
    const yaml = readFileSync(path, "utf8");
    assert.match(yaml, /"budget":\s+"maxDecisions": 128\s+"maxMicros": 4000/);
    assert.match(yaml, /"melee":\s+"entity": "HUSK"\s+"health": 60\s+"damage": 1/);
    assert.equal(yaml.match(/"sight": 24\s+"leash": 36/g)?.length, 2);
    assert.match(yaml, /"keepDistance": 6\s+"movement":\s+"strafeRadius": 10/);
    assert.match(yaml, /"id": "ember_bolt"\s+"target": "enemy"\s+"range": 20\s+"intervalTicks": 30/);
    const ids = [...yaml.matchAll(/^  "(battle_\d+)":$/gm)].map(match => match[1]);
    assert.equal(new Set(ids).size, 64);
    const cells = new Set<string>();
    const points = yaml.split(/^  "battle_\d+":$/m).slice(1);
    assert.equal(points.length, 64);
    for (const [i, point] of points.entries()) {
      const melee = i % 2 === 0;
      assert.match(point, melee ? /"mob": "melee"/ : /"mob": "ranged"/);
      assert.match(point, /"activationRange": 48\s+"limit": 1\s+"respawnTicks": 72000/);
      const coords = point.match(/"world": "world"\s+"x": (\S+)\s+"y": -60\s+"z": (\S+)/);
      assert.ok(coords);
      const x = Number(coords[1]), z = Number(coords[2]);
      cells.add(Math.floor(x) + "," + Math.floor(z));
      const radius = melee ? 14 : 18;
      const angle: number = i * 2 * Math.PI / points.length;
      assert.ok(Math.abs(x - 0.5 - radius * Math.cos(angle)) < 1e-8);
      assert.ok(Math.abs(z - 0.5 - radius * Math.sin(angle)) < 1e-8);
    }
    assert.equal(cells.size, 64);
    assert.throws(run, /EEXIST/);
    assert.equal(readFileSync(path, "utf8"), yaml);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test("routine runs in action positions and preserves independent track settings", () => {
  const steps = Array.from({ length: 16 }, () => ({ action: "wait" as const, delayTicks: 1200 }));
  const routine = { interruptOnDamage: false, parallel: [
    { repeat: 16, steps },
    { repeat: 1, steps: [{ delayTicks: 0, action: "approach" }] },
    { steps: [{ action: "melee" }, { action: "cast" }] },
    { steps: [{ action: "retreat" }] },
  ] } as const;
  const yaml = mobsYaml({ mobs: {
    root: { entity: "HUSK", behavior: { routine } },
    nested: { extends: "root", behavior: { selector: [
      { sequence: [{ event: "damaged" }, { routine }] },
      { routine: { parallel: [{ steps: [{ action: "wait" }] }] } },
    ] } },
  } });
  assert.equal(yaml.match(/"routine":/g)?.length, 3);
  assert.equal(yaml.match(/"interruptOnDamage": false/g)?.length, 2);
  assert.equal(yaml.match(/"delayTicks": 1200/g)?.length, 32);
  assert.match(yaml, /"delayTicks": 0/);
  rejectMob({ behavior: { sequence: [{ routine }, { action: "wait" }] } }, "behavior.sequence[0].routine");
  rejectMob({ behavior: { action: "wait", routine } }, "behavior");
});

test("routine rejects missing lists, excessive tracks or steps, and malformed actions", () => {
  const step = { delayTicks: 5, action: "wait" };
  const track = { steps: [step] };
  const reject = (routine: unknown, path: string) =>
    rejectMob({ behavior: { routine } }, "behavior.routine" + path);
  reject([], "");
  reject({}, ".parallel");
  for (const parallel of [[], false, Array(5).fill(track)]) reject({ parallel }, ".parallel");
  reject({ parallel: [track], interruptOnDamage: "true" }, ".interruptOnDamage");
  reject({ parallel: [track], other: 1 }, ".other");
  reject({ parallel: [{}] }, ".parallel[0].steps");
  for (const steps of [[], 1, Array(17).fill(step)]) reject({ parallel: [{ steps }] }, ".parallel[0].steps");
  for (const repeat of [0, 17, 1.5, Infinity, "2"]) reject({ parallel: [{ ...track, repeat }] }, ".parallel[0].repeat");
  reject({ parallel: [{ ...track, extra: true }] }, ".parallel[0].extra");
  for (const delayTicks of [-1, 1201, NaN, "20", 0.5])
    reject({ parallel: [{ steps: [{ ...step, delayTicks }] }] }, ".parallel[0].steps[0].delayTicks");
  for (const action of ["attack", {}, 1, undefined])
    reject({ parallel: [{ steps: [{ action }] }] }, ".parallel[0].steps[0].action");
  reject({ parallel: [{ steps: [{}] }] }, ".parallel[0].steps[0].action");
  reject({ parallel: [{ steps: [{ ...step, event: "pulse" }] }] }, ".parallel[0].steps[0].event");
});

test("patrol fixture starts two timed tracks on engagement without overwriting", () => {
  const dir = mkdtempSync(join(tmpdir(), "mobs-routine-"));
  const run = () => execFileSync(process.execPath, [fileURLToPath(new URL("routine.ts", import.meta.url)), dir],
    { stdio: "pipe" });
  try {
    run();
    const path = join(dir, "mobs.yml");
    const yaml = readFileSync(path, "utf8");
    assert.match(yaml, /"patrol":\s+"entity": "HUSK"\s+"health": 80/);
    assert.match(yaml, /"sequence":\s+-\s+"event": "engage"\s+-\s+"routine":\s+"interruptOnDamage": true/);
    assert.match(yaml, /"parallel":\s+-\s+"repeat": 2\s+"steps":\s+-\s+"delayTicks": 20\s+"action": "approach"/);
    assert.match(yaml, /"steps":\s+-\s+"delayTicks": 30\s+"action": "wait"/);
    assert.throws(run, /EEXIST/);
    assert.equal(readFileSync(path, "utf8"), yaml);
  } finally {
    rmSync(dir, { recursive: true, force: true });
  }
});

test("integrations preserve service IDs and support template overrides", () => {
  const yaml = mobsYaml({ mobs: {
    guard: { entity: "HUSK", integrations: { region: "worldguard", attributes: "rpg:stats.v2" } },
    child: { extends: "guard", integrations: { region: "demo:area" } },
    solo: { extends: "child", integrations: {} },
  } });
  assert.match(yaml, /"region": "worldguard"/);
  assert.match(yaml, /"region": "demo:area"/);
  assert.equal(yaml.match(/"attributes": "rpg:stats.v2"/g)?.length, 1);
  assert.match(yaml, /"integrations": \{\}/);
  for (const integrations of [[], false, null, "worldguard"]) rejectMob({ integrations }, "integrations");
  for (const key of ["region", "attributes"]) {
    for (const value of ["", "bad/id", "Bad", "a".repeat(97), "scope:", "a:b:c", 2])
      rejectMob({ integrations: { [key]: value } }, "integrations." + key);
  }
  rejectMob({ integrations: { extra: "ok" } }, "integrations.extra");
});

test("personal rewards accept positive money and bounded namespaced item counts", () => {
  const lootTables = { box: [{ id: "first", material: "EMERALD" }] };
  const yaml = mobsYaml({ lootTables, mobs: {
    base: { entity: "HUSK", rewards: { table: "box", money: 0.05, customItem: "custom:token" } },
    rich: { extends: "base", rewards: { table: "box", money: 1e9, customItem: "rpg:coin.v2", customAmount: 64 } },
    single: { extends: "base", rewards: { table: "box", customItem: `a:${"b".repeat(94)}`, customAmount: 1 } },
  } });
  assert.match(yaml, /"money": 0.05/);
  assert.match(yaml, /"money": 1000000000/);
  assert.match(yaml, /"customItem": "custom:token"/);
  assert.equal(yaml.match(/"customAmount":/g)?.length, 2);
  const validate = (rewards: unknown) => mobsYaml({ lootTables, mobs: {
    base: { entity: "HUSK", rewards: { table: "box", customItem: "custom:token" } },
    child: { extends: "base", rewards },
  } } as Catalog);
  assert.throws(() => validate({ money: 1 }), /mobs.child.rewards.table:/);
  assert.throws(() => validate({ table: "invalid", customItem: "a:b" }), /mobs.child.rewards.table:/);
  assert.throws(() => validate({ table: "box", customAmount: 1 }), /mobs.child.rewards.customAmount:/);
  for (const [field, values] of Object.entries({
    money: [0, -1, NaN, 1000000001, Infinity, "1", null],
    customItem: ["token", "item:", ":token", "Bad:item", "a:B", "a:b:c", "a:" + "b".repeat(95), false],
    customAmount: [0, 65, 1.1, Infinity, "5"],
  })) for (const value of values)
    assert.throws(() => validate({ table: "box", customItem: "custom:token", [field]: value }), (error: unknown) =>
      error instanceof TypeError && error.message.startsWith("mobs.child.rewards." + field + ":"));
});

test("AI presets export only explicit fields and preserve zero-valued overrides", () => {
  const source = defineMobs({ mobs: {
    legacy: { entity: "HUSK" },
    fighter: { extends: "legacy", ai: "melee" },
    archer: { extends: "legacy", ai: "ranged", keepDistance: 0, weights: { melee: 0 },
      movement: { strafeRadius: 2 } },
    mage: { extends: "legacy", ai: "caster" },
    sentry: { extends: "legacy", ai: "guard" },
    variant: { extends: "archer", health: 40 },
  } });
  const yaml = mobsYaml(source);
  assert.deepEqual([...yaml.matchAll(/"ai": "([a-z]+)"/g)].map(m => m[1]), ["melee", "ranged", "caster", "guard"]);
  assert.equal(yaml.match(/"keepDistance":/g)?.length, 1);
  assert.match(yaml, /"keepDistance": 0/);
  assert.match(yaml, /"melee": 0/);
  assert.equal(Object.hasOwn(source.mobs.variant, "ai"), false);
  assert.doesNotMatch(mobsYaml({ mobs: { legacy: source.mobs.legacy } }), /"ai":/);
});

test("AI preset validation checks inherited and sight-clamped movement defaults", () => {
  for (const ai of ["", "RANGED", "archer", true, null, 2, {}]) rejectMob({ ai }, "ai");
  rejectMob({ phases: [{ id: "first", ai: "guard" }] }, "phases[0].ai");
  rejectMob({ ai: "ranged", movement: { strafeRadius: 5.9 } }, "movement.strafeRadius");
  rejectMob({ ai: "caster", movement: { strafeRadius: 3.9 } }, "movement.strafeRadius");
  defineMobs({ mobs: {
    archer: { entity: "HUSK", ai: "ranged", sight: 3, movement: { strafeRadius: 3 } },
    mage: { entity: "HUSK", ai: "caster", movement: { strafeRadius: 4 } },
    child: { extends: "mage", ai: "ranged", keepDistance: 3 },
  } });
  assert.throws(() => defineMobs({ mobs: {
    mage: { entity: "HUSK", ai: "caster", movement: { strafeRadius: 4 } },
    child: { extends: "mage", ai: "ranged" },
  } }), /mobs.child.movement.strafeRadius:/);
});

test("awareness exports explicit player targeting and relative patrol points without defaults", () => {
  const yaml = mobsYaml({ mobs: {
    scout: { entity: "HUSK", faction: "red", awareness: {
      players: false, enemies: ["blue"], fov: 120, hearing: 3, pauseTicks: 20,
      patrol: [{ x: 5, z: 0 }, { x: 0, z: 0 }],
    } },
    neutral: { entity: "HUSK", faction: "red", awareness: { players: false } },
    rival: { entity: "HUSK", faction: "blue", health: 80, awareness: { players: false } },
    legacy: { entity: "ZOMBIE" },
  } });
  assert.equal(yaml.match(/"players": false/g)?.length, 3);
  assert.equal(yaml.match(/"awareness":/g)?.length, 3);
  assert.match(yaml, /"enemies":\s+- "blue"/);
  assert.match(yaml, /"patrol":\s+-\s+"x": 5\s+"z": 0\s+-\s+"x": 0\s+"z": 0/);
  assert.equal(yaml.match(/"fov":/g)?.length, 1);
});

test("awareness enforces faction and sensory constraints after inheritance", () => {
  const enemies = Array.from({ length: 16 }, (_, i) => "pack:unit." + i);
  defineMobs({ mobs: {
    a: { entity: "HUSK", awareness: { players: true, enemies, fov: 1, hearing: 0, pauseTicks: 0 } },
    b: { extends: "a", sight: 32, awareness: { fov: 360, hearing: 32, pauseTicks: 1200 } },
    c: { extends: "a", faction: enemies[0], awareness: { players: false } },
  } });
  for (const awareness of [[], false, "yes", null]) rejectMob({ awareness }, "awareness");
  for (const [field, invalid] of Object.entries({
    players: ["true", 1], fov: [0.9, 361, NaN], hearing: [-1, 18.01, Infinity],
    enemies: [[], [...enemies, "extra"], "foe"], pauseTicks: [-1, 1201, 1.5], unknown: [1],
  })) for (const value of invalid) rejectMob({ awareness: { [field]: value } }, "awareness." + field);
  rejectMob({ awareness: { enemies: ["red", "red"] } }, "awareness.enemies[1]");
  for (const bad of ["neutral", "FOE", "bad/id", null]) rejectMob({ awareness: { enemies: [bad] } }, "awareness.enemies[0]");
  const base = { entity: "HUSK", awareness: { enemies: ["red"], hearing: 12 } } as const;
  assert.throws(() => defineMobs({ mobs: { base, child: { extends: "base", faction: "red" } } }),
    /mobs.child.awareness.enemies\[0\]:/);
  assert.throws(() => defineMobs({ mobs: { base, child: { extends: "base", sight: 10 } } }),
    /mobs.child.awareness.hearing:/);
});

test("patrol checks both offsets and radial leash, including the implicit leash", () => {
  const patrol = Array.from({ length: 16 }, (_, i) => ({ x: i, z: 0 }));
  defineMobs({ mobs: {
    max: { entity: "HUSK", leash: 256, awareness: { patrol: [{ x: -128, z: 128 }] } },
    edge: { entity: "HUSK", sight: 50, awareness: { patrol: [{ x: 30, z: 40 }] } },
    full: { entity: "HUSK", awareness: { patrol } },
  } });
  for (const invalid of [[], [...patrol, { x: 0, z: 0 }], {}]) rejectMob({ awareness: { patrol: invalid } }, "awareness.patrol");
  for (const [axis, invalid] of Object.entries({ x: [-128.1, NaN, "0"], z: [128.1, -Infinity], y: [0] }))
    for (const value of invalid)
      rejectMob({ leash: 256, awareness: { patrol: [{ x: 0, z: 0, [axis]: value }] } }, "awareness.patrol[0]." + axis);
  rejectMob({ awareness: { patrol: [{ z: 1 }] } }, "awareness.patrol[0].x");
  rejectMob({ awareness: { patrol: [{ x: 1 }] } }, "awareness.patrol[0].z");
  rejectMob({ awareness: { patrol: [{ x: 24, z: 24 }] } }, "awareness.patrol[0]");
  assert.throws(() => defineMobs({ mobs: {
    base: { entity: "HUSK", leash: 40, awareness: { patrol: [{ x: 30, z: 0 }] } },
    child: { extends: "base", leash: 24 },
  } }), /mobs.child.awareness.patrol\[0\]:/);
});

test("combat timing, phase scale and optional animation hooks preserve explicit values", () => {
  const yaml = mobsYaml({ mobs: {
    base: {
      entity: "HUSK",
      combat: { windupTicks: 0, recoveryTicks: 200, spawnEffect: true, deathEffect: false },
      model: { id: "guardian", animations: { spawn: "Wake.Up", windup: "Aim-1" } },
      phases: [{ id: "small", scale: 0.25 }, { id: "big", threshold: 0.5, scale: 4 }],
    },
    heavy: { extends: "base", combat: { windupTicks: 200, recoveryTicks: 0, deathEffect: true } },
    original: { entity: "ZOMBIE", phases: [{ id: "base" }] },
  } });
  assert.equal(yaml.match(/"combat":/g)?.length, 2);
  assert.equal(yaml.match(/"spawnEffect":/g)?.length, 1);
  assert.match(yaml, /"windupTicks": 0/);
  assert.match(yaml, /"deathEffect": false/);
  assert.match(yaml, /"spawn": "Wake.Up"\s+"windup": "Aim-1"/);
  assert.deepEqual([...yaml.matchAll(/"scale": (\S+)/g)].map(m => m[1]), ["0.25", "4"]);
});

test("combat fields, scale and animation hooks reject wrong types and out-of-range values", () => {
  for (const combat of [false, [], null]) rejectMob({ combat }, "combat");
  for (const [field, invalid] of Object.entries({
    windupTicks: [-1, 201, 1.5, Infinity], recoveryTicks: [-1, 201, NaN, "5"],
    spawnEffect: [1, "true"], deathEffect: [0, "false", null], extra: [1],
  })) for (const value of invalid) rejectMob({ combat: { [field]: value } }, "combat." + field);
  for (const scale of [0.249, 4.01, Infinity, false, "1"])
    rejectMob({ phases: [{ id: "x", scale }] }, "phases[0].scale");
  rejectMob({ scale: 2 }, "scale");
  rejectMob({ phases: [{ id: "x", combat: {} }] }, "phases[0].combat");
  for (const key of ["spawn", "windup"])
    rejectMob({ model: { id: "guard", animations: { [key]: "bad name" } } }, "model.animations." + key);
});

test("spawn search and center conditions preserve omissions and accept boundary values", () => {
  const point = { mob: "guard", world: "world", x: 0, y: 64, z: 1 };
  const yaml = mobsYaml({ mobs: { guard: { entity: "HUSK" } }, spawns: {
    legacy: point,
    free: { ...point, conditions: { time: "any", weather: "any" } },
    bright: { ...point, searchHeight: 8, conditions: {
      time: "day", weather: "clear", minLight: 15, maxLight: 15, minPlayers: 128, biome: "minecraft:plains",
    } },
    dark: { ...point, searchHeight: 0, conditions: {
      time: "night", weather: "rain", minLight: 0, maxLight: 0, minPlayers: 1,
    } },
    storm: { ...point, conditions: { weather: "thunder", biome: "pack:cold_forest" } },
  } });
  assert.equal(yaml.match(/"searchHeight":/g)?.length, 2);
  assert.equal(yaml.match(/"conditions":/g)?.length, 4);
  assert.match(yaml, /"minLight": 0\s+"maxLight": 0/);
  assert.match(yaml, /"biome": "minecraft:plains"/);
  assert.match(yaml, /"weather": "thunder"/);
});

test("spawn conditions reject unknown filters, inverted light bounds and invalid biome references", () => {
  const point = { mob: "guard", world: "world", x: 0, y: 64, z: 1 };
  const validate = (fields: Record<string, unknown>) => defineMobs({
    mobs: { guard: { entity: "HUSK" } }, spawns: { gate: { ...point, ...fields } },
  });
  for (const searchHeight of [-1, 9, 2.5, NaN, true, null])
    assert.throws(() => validate({ searchHeight }), /spawns.gate.searchHeight:/);
  for (const conditions of [[], false, null, "day"])
    assert.throws(() => validate({ conditions }), /spawns.gate.conditions:/);
  assert.throws(() => validate({ conditions: { minLight: 7, maxLight: 6 } }), /spawns.gate.conditions.maxLight:/);
  for (const [field, values] of Object.entries({
    time: ["dawn", "Day", 1], weather: ["storm", "Rain", true], minLight: [-1, 16, 0.5],
    maxLight: [16, -1, 14.5, Infinity], minPlayers: [0, 129, 2.1, "2"],
    biome: ["plains", "Bad:name", "minecraft:", "mod:a:b", "m:" + "x".repeat(95)],
    unknown: [1],
  })) for (const value of values)
    assert.throws(() => validate({ conditions: { [field]: value } }), (error: unknown) =>
      error instanceof TypeError && error.message.startsWith("spawns.gate.conditions." + field + ":"));
  rejectMob({ conditions: {} }, "conditions");
});

test("phase summons require bounded count and a concrete template", () => {
  const phase = { id: "sunder", skills: [{id: "warden:sunder_cone", target: "aim", range: 16,
    staggerTicks: 40}], summon: {mob: "escort", count: 2, radius: 4} } as const;
  assert.match(mobsYaml({mobs:{boss:{entity:"HUSK", phases:[phase]},escort:{entity:"HUSK"}}}), /"aim"/);
  assert.throws(() => mobsYaml({mobs:{boss:{entity:"HUSK", phases:[phase]}}}), /unknown summon/);
  rejectMob({phases:[{id:"broken",staggerTicks:40}]}, "phases[0].staggerTicks");
  rejectMob({phases:[{id:"broken",summon:{mob:"x",count:9}}]}, "phases[0].summon.count");
  rejectMob({phases:[{id:"broken",summon:{mob:"x",radius:0}}]}, "phases[0].summon.radius");
});

test("only the selected skill opts into a break window", () => {
  const skill = {id:"warden:sunder_cone", target:"aim", range:7,
    staggerTicks:40, breakDamage:5, breakImmunityTicks:20} as const;
  const source = (entry: typeof skill | Record<string, unknown>) => ({phases:[{id:"strike",skills:[entry,{id:"wait"}]}]});
  assert.match(mobsYaml({mobs:{boss:{entity:"HUSK",phases:[{id:"strike",skills:[skill]}]}}}), /"breakDamage": 5/);
  for (const breakDamage of [0, -1, NaN, Infinity])
    rejectMob(source({...skill, breakDamage}), "phases[0].skills[0].breakDamage");
  rejectMob(source({id:"slash",breakDamage:5}), "phases[0].skills[0].staggerTicks");
  rejectMob(source({...skill,breakImmunityTicks:1201}), "phases[0].skills[0].breakImmunityTicks");
});

test("event facts, writes and casts compose, but attacker facts require a damage event", () => {
  const trigger = {skill:"test:counter",target:"attacker"} as const;
  const yaml = mobsYaml({mobs:{a:{entity:"HUSK",rules:[
    {event:"damaged",conditions:[{field:"damage",op:"gt",value:0},{field:"attackerDistance",op:"le",value:16}],
      trigger,actions:[{op:"set",key:"combat.hits",value:0}]},
    {event:"phaseChange",conditions:[{field:"phaseIndex",op:"eq",value:1}],trigger:{skill:"a",target:"target"}}
  ],phases:[{id:"opening",skills:[{id:"bolt",conditions:[{field:"targetStacks.a:burn",op:"ge",value:2}]}]}]}}});
  assert.match(yaml,/attackerDistance/);
  rejectMob({rules:[{event:"released",trigger}]}, "rules[0].trigger.target");
  rejectMob({rules:[{event:"damaged",trigger:{...trigger,x:1}}]}, "rules[0].trigger");
  for (const field of ["damage","attackerDistance","targetStacks.bad/"]) {
    rejectMob({phases:[{id:"strike",skills:[{id:"hit",conditions:[{field,op:"ge",value:1}]}]}]}, "phases[0].skills[0].conditions[0].field");
  }
});

test("encounter cues and damage modifiers compose independently", () => {
  const cues = [
    {event:"idle",text:"等待"}, {event:"phase",id:"start",text:"开始"},
    {event:"cast",id:"test:hit",text:"闪避",progress:true}, {event:"release",id:"test:hit",sound:"entity.generic.explode"},
    {event:"victory",text:"获胜"}, {event:"break",text:"破招"}
  ] as const;
  const yaml = mobsYaml({mobs:{a:{entity:"HUSK", boss:{equipment:{hand:"GOLDEN_AXE"},knockbackResistance:.76},
    combat:{cues:[...cues,{event:"link",id:"test:ally",range:10,color:0x69f4ff},{event:"stacks",id:"test:mark",text:"印"}],
      modifiers:[{event:"incoming",source:"player",conditions:[{field:"summonDistance.test:ally",op:"le",value:10}],multiplier:.35},
                 {event:"melee",stacks:"test:mark",perStack:.5,cap:3}]},
    phases:[{id:"start",fx:"crown_a"}],rules:[
      {event:"engage",trigger:{skill:"test:well",target:"home",x:11}},
      {event:"pulse",cooldownTicks:2,trigger:{skill:"test:pulse",target:"self"}}]}}});
  assert.match(yaml,/test:well/);
  assert.match(yaml,/闪避/);
  rejectMob({rules:[{event:"pulse",trigger:{skill:"test:pulse",target:"self"}}]}, "rules[0].cooldownTicks");
  rejectMob({boss:{meleePerStack:.5}}, "boss.meleePerStack");
  rejectMob({phases:[{id:"open",fx:"bad:id"}]}, "phases[0].fx");
});

test("participant selection supports rank, range and per-candidate conditions", () => {
  const trigger = {target:"participant",skill:"trial:bolt",sort:"threat",rank:2,minRange:2,range:14,
    filters:[{field:"targetStacks.trial:mark",op:"ge",value:1},{field:"targetHealth",op:"le",value:.4}]} as const;
  const yaml = mobsYaml({mobs:{trial:{entity:"HUSK",rules:[{event:"engage",trigger}]}}});
  assert.match(yaml,/"rank": 2/);
  for (const [key,value] of Object.entries({rank:17,sort:"other",minRange:15,range:65,filters:[],x:5}))
    rejectMob({rules:[{event:"engage",trigger:{...trigger,[key]:value}}]}, "rules[0].trigger." + key);
});

test("cue validation and damage caps reject invalid or context-free fields", () => {
  for (const [cue,key] of [
    [{event:"link"},"id"],[{event:"cast",text:"ok",range:2},"event"],[{event:"phase",text:"x",progress:true},"progress"],
    [{event:"break",text:"x",subtitle:"x"},"subtitle"],[{event:"idle",sound:"BAD"},"sound"],
    [{event:"link",id:"x",color:0x1000000},"color"],[{event:"victory",text:"x",pitch:0},"pitch"]
  ] as const) rejectMob({combat:{cues:[cue]}}, "combat.cues[0]." + key);
  for (const [modifier,key] of [
    [{multiplier:-1},"multiplier"],[{multiplier:17},"multiplier"],[{stacks:"burn"},"perStack"],
    [{perStack:1},"stacks"],[{multiplier:1,source:"foo"},"source"],[{stacks:"burn",perStack:.1,cap:101},"cap"]
  ] as const) rejectMob({combat:{modifiers:[{event:"incoming",...modifier}]}}, "combat.modifiers[0]." + key);
});

test("boss room requires an explicit pool", () => {
  rejectMob({ boss: { room: "east" } }, "boss.room");
  rejectMob({ boss: { pool: "twins", room: "bad/" } }, "boss.room");
  assert.match(mobsYaml({ mobs: { a: { entity: "HUSK", boss: { pool: "twins", room: "east" } } } }), /"room": "east"/);
});
