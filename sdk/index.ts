const entities = ["ZOMBIE", "HUSK", "VINDICATOR", "SKELETON", "WITHER_SKELETON",
  "BLAZE", "GUARDIAN", "DROWNED"] as const;
const aiPresets = ["melee", "ranged", "caster", "guard"] as const;
export type AiPreset = typeof aiPresets[number];
const movementModes = ["ground", "fly", "swim"] as const;
const targets = ["enemy", "point", "self", "aim"] as const;

const weightKeys = ["melee", "cast", "approach", "retreat", "wait"] as const;
export type Weights = Readonly<Partial<Record<typeof weightKeys[number], number>>>;

const behaviorEvents = ["engage", "damaged", "phaseChange", "targetChange", "released"] as const;
const comparisons = ["lt", "le", "eq", "ne", "ge", "gt"] as const;
const ruleEvents = [...behaviorEvents, "pulse"] as const;
const ruleOperations = ["set", "add", "multiply"] as const;
const variableKey = /^(mob|combat|phase)\.[a-z][a-z0-9_.-]{0,47}$/;
export type VariableKey = `${"mob" | "combat" | "phase"}.${string}`;

export interface BehaviorCondition {
  field: "health" | "distance" | "combatTicks" | VariableKey;
  op: typeof comparisons[number];
  value: number;
}

export interface RuleAction {
  op: typeof ruleOperations[number];
  key: VariableKey;
  value: number;
}

export interface Rule {
  event: typeof ruleEvents[number];
  conditions?: readonly BehaviorCondition[];
  actions: readonly RuleAction[];
  cooldownTicks?: number;
}

export interface RoutineStep {
  action: typeof weightKeys[number];
  delayTicks?: number;
}

export interface RoutineTrack {
  repeat?: number;
  steps: readonly RoutineStep[];
}

export interface Routine {
  interruptOnDamage?: boolean;
  parallel: readonly RoutineTrack[];
}

export type BehaviorGuard = { condition: BehaviorCondition } | { event: typeof behaviorEvents[number] };
export type Behavior =
  | { selector: readonly Behavior[] }
  | { sequence: readonly [...BehaviorGuard[], Behavior] }
  | { action: typeof weightKeys[number] }
  | { routine: Routine };

export interface SkillOption {
  id: string;
  level?: number;
  target?: typeof targets[number];
  minRange?: number;
  range?: number;
  priority?: number;
  intervalTicks?: number;
  minHealth?: number;
  maxHealth?: number;
  after?: string;
  windowTicks?: number;
}

export interface Phase {
  staggerTicks?: number;
  breakDamage?: number;
  breakImmunityTicks?: number;
  guard?: string;
  skills?: readonly SkillOption[];
  weights?: Weights;
  id: string;
  threshold?: number;
  speedMultiplier?: number;
  scale?: number;
  skill?: string;
  target?: typeof targets[number];
  skillLevel?: number;
  skillRange?: number;
}

export interface Drop {
  material: string;
  amount?: number;
  chance?: number;
}

export interface LootEntry extends Drop {
  id: string;
  pity?: number;
}

export interface Rewards {
  table: string;
  minShare?: number;
  radius?: number;
  money?: number;
  customItem?: `${string}:${string}`;
  customAmount?: number;
}

export interface Integrations {
  region?: string;
  attributes?: string;
}

export interface Combat {
  windupTicks?: number;
  recoveryTicks?: number;
  spawnEffect?: boolean;
  deathEffect?: boolean;
}

export interface Movement {
  mode?: typeof movementModes[number];
  hoverHeight?: number;
  strafeRadius?: number;
  switchTicks?: number;
  investigate?: boolean;
  repathTicks?: number;
}

const animationKeys = ["idle", "walk", "melee", "cast", "hurt", "phaseChange", "spawn", "windup"] as const;

export interface Model {
  id: string;
  yawOffset?: number;
  animations?: Readonly<Partial<Record<typeof animationKeys[number], string>>>;
}

const squadRoles = ["leader", "assault", "flank", "guard"] as const;

export interface Squad {
  id: string;
  role?: typeof squadRoles[number];
  radius?: number;
  ttlTicks?: number;
}

export interface PatrolPoint {
  x: number;
  z: number;
}

export interface Awareness {
  players?: boolean;
  enemies?: readonly string[];
  fov?: number;
  hearing?: number;
  patrol?: readonly PatrolPoint[];
  pauseTicks?: number;
}

export interface Cadence {
  idleTicks?: number;
  sleepTicks?: number;
  sleepRadius?: number;
}

export interface Boss {
  pool?: string;
  shield?: number;
  enrageTicks?: number;
  enrageDamage?: number;
  enrageSpeed?: number;
  wipeTicks?: number;
}

export interface Growth {
  minLevel?: number;
  maxLevel?: number;
  healthPerLevel?: number;
  damagePerLevel?: number;
  eliteChance?: number;
  eliteHealth?: number;
  eliteDamage?: number;
}

export type Mob = MobFields & (
  | { extends?: never; entity: typeof entities[number] }
  | { extends: string; entity?: typeof entities[number] }
);

interface MobFields {
  combat?: Combat;
  awareness?: Awareness;
  ai?: AiPreset;
  integrations?: Integrations;
  cadence?: Cadence;
  model?: Model;
  squad?: Squad;
  behavior?: Behavior;
  rules?: readonly Rule[];
  movement?: Movement;
  growth?: Growth;
  name?: string;
  health?: number;
  speed?: number;
  damage?: number;
  reach?: number;
  attackTicks?: number;
  sight?: number;
  leash?: number;
  loseSightTicks?: number;
  threatDecay?: number;
  switchRatio?: number;
  faction?: string;
  assistRadius?: number;
  keepDistance?: number;
  bossBar?: boolean;
  boss?: Boss;
  weights?: Weights;
  phases?: readonly Phase[];
  drops?: readonly Drop[];
  rewards?: Rewards;
}

const spawnTimes = ["any", "day", "night"] as const;
const spawnWeather = ["any", "clear", "rain", "thunder"] as const;

export interface SpawnConditions {
  time?: typeof spawnTimes[number];
  weather?: typeof spawnWeather[number];
  minLight?: number;
  maxLight?: number;
  minPlayers?: number;
  biome?: `${string}:${string}`;
}

export interface SpawnPoint {
  mob: string;
  world: string;
  x: number;
  y: number;
  z: number;
  respawnTicks?: number;
  limit?: number;
  activationRange?: number;
  radius?: number;
  waveSize?: number;
  searchHeight?: number;
  conditions?: SpawnConditions;
}

export interface NaturalRule {
  world: string;
  source: typeof entities[number];
  mob: string;
  chance?: number;
  limit?: number;
}

export interface Budget {
  maxDecisions?: number;
  maxMicros?: number;
}

export interface Catalog {
  budget?: Budget;
  mobs: Readonly<Record<string, Mob>>;
  spawns?: Readonly<Record<string, SpawnPoint>>;
  natural?: Readonly<Record<string, NaturalRule>>;
  lootTables?: Readonly<Record<string, readonly LootEntry[]>>;
}

function check(condition: boolean, path: string, detail: string): asserts condition {
  if (!condition) throw new TypeError(path + ": " + detail);
}

function mapping(value: unknown, path: string, keys?: readonly string[]): void {
  check(value !== null && typeof value === "object" && !Array.isArray(value)
    && [Object.prototype, null].includes(Object.getPrototypeOf(value)), path, "expected a mapping");
  for (const [key, field] of Object.entries(value)) {
    check(!keys || keys.includes(key), path + "." + key, "unknown field");
    check(field !== undefined && field !== null, path + "." + key, "missing value");
  }
}

function list<T>(value: readonly T[] | undefined, path: string): readonly T[] {
  if (value === undefined) return [];
  check(Array.isArray(value), path, "expected a list");
  return value;
}

function text(value: string, path: string): void {
  check(typeof value === "string" && value.trim().length > 0 && value.isWellFormed(), path, "expected nonempty text");
}

function id(value: string, path: string): void {
  text(value, path);
  check(value.length <= 96 && /^[a-z][a-z0-9_.-]*(?::[a-z][a-z0-9_.-]*)?$/.test(value), path, "invalid ID");
}

function range(value: number | undefined, path: string, min: number, max: number, integer = false): void {
  if (value === undefined) return;
  check(Number.isFinite(value) && value >= min && value <= max && (!integer || Number.isInteger(value)),
    path, "expected " + (integer ? "integer " : "") + "in [" + min + ", " + max + "]");
}

function validateWeights(weights: Weights | undefined, path: string) {
  if (weights === undefined) return;
  mapping(weights, path, weightKeys);
  for (const key of weightKeys) range(weights[key], path + "." + key, 0, 10);
}

function validateSkills(skills: readonly SkillOption[], path: string, sight: number) {
  const options = list(skills, path);
  check(options.length >= 1 && options.length <= 16, path, "expected 1 to 16 skills");
  const byId = new Map<string, SkillOption>();
  for (const [i, option] of options.entries()) {
    const p = path + "[" + i + "]";
    mapping(option, p, ["id", "level", "target", "minRange", "range", "priority", "intervalTicks",
      "minHealth", "maxHealth", "after", "windowTicks"]);
    id(option.id, p + ".id");
    check(!byId.has(option.id), p + ".id", "duplicate skill");
    byId.set(option.id, option);
    range(option.level, p + ".level", 1, 1000, true);
    if (option.target !== undefined) check(targets.includes(option.target), p + ".target", "unknown target");
    range(option.range, p + ".range", 0.1, Math.min(64, sight));
    range(option.minRange, p + ".minRange", 0, option.range ?? Math.min(12, sight));
    range(option.priority, p + ".priority", 0, 100, true);
    range(option.intervalTicks, p + ".intervalTicks", 0, 72000, true);
    range(option.minHealth, p + ".minHealth", 0, 1);
    range(option.maxHealth, p + ".maxHealth", option.minHealth ?? 0, 1);
    if (option.after !== undefined) {
      id(option.after, p + ".after");
      check(option.windowTicks !== undefined, p + ".windowTicks", "required by after");
      range(option.windowTicks, p + ".windowTicks", 1, 72000, true);
    } else {
      check(option.windowTicks === undefined, p + ".windowTicks", "requires after");
    }
  }

  for (const [i, option] of options.entries()) {
    const field = path + "[" + i + "].after";
    if (option.after === undefined) continue;
    check(byId.has(option.after), field, "unknown skill in this phase");
    let next: string | undefined = option.after;
    for (let links = 0; next !== undefined && links < options.length; links++) {
      check(next !== option.id, field, "cyclic skill chain");
      next = byId.get(next)?.after;
    }
  }
}

function validateCombat(combat: Combat | undefined, path: string) {
  if (combat === undefined) return;
  mapping(combat, path, ["windupTicks", "recoveryTicks", "spawnEffect", "deathEffect"]);
  range(combat.windupTicks, path + ".windupTicks", 0, 200, true);
  range(combat.recoveryTicks, path + ".recoveryTicks", 0, 200, true);
  for (const key of ["spawnEffect", "deathEffect"] as const) {
    if (combat[key] !== undefined) check(typeof combat[key] === "boolean", path + "." + key, "expected boolean");
  }
}

function validateMovement(movement: Movement, path: string, entity: typeof entities[number],
  sight: number, keepDistance: number) {
  mapping(movement, path, ["mode", "hoverHeight", "strafeRadius", "switchTicks", "investigate", "repathTicks"]);
  const mode = movement.mode ?? "ground";
  check(movementModes.includes(mode), path + ".mode", "unknown movement mode");
  if (entity === "BLAZE") {
    check(mode === "fly", path + ".mode", "BLAZE requires fly");
  } else if (entity === "GUARDIAN" || entity === "DROWNED") {
    check(mode === "swim", path + ".mode", entity + " requires swim");
  } else {
    check(mode !== "swim", path + ".mode", entity + " cannot swim");
  }
  check(mode === "fly" || movement.hoverHeight === undefined, path + ".hoverHeight", "requires fly");
  range(movement.hoverHeight, path + ".hoverHeight", 0, 8);
  if (movement.strafeRadius !== 0)
    range(movement.strafeRadius, path + ".strafeRadius", Math.max(2, keepDistance), sight);
  range(movement.switchTicks, path + ".switchTicks", 10, 1200, true);
  range(movement.repathTicks, path + ".repathTicks", 5, 100, true);
  if (movement.investigate !== undefined)
    check(typeof movement.investigate === "boolean", path + ".investigate", "expected boolean");
}

function validateCondition(condition: BehaviorCondition, path: string) {
  mapping(condition, path, ["field", "op", "value"]);
  text(condition.field, path + ".field");
  check(["health", "distance", "combatTicks"].includes(condition.field)
    || variableKey.test(condition.field), path + ".field", "unknown field");
  check(comparisons.includes(condition.op), path + ".op", "unknown comparison");
  check(Number.isFinite(condition.value), path + ".value", "expected finite number");
}

function validateRules(rules: readonly Rule[], path: string) {
  const entries = list(rules, path);
  check(entries.length >= 1 && entries.length <= 32, path, "expected 1 to 32 rules");
  for (const [i, rule] of entries.entries()) {
    const p = path + "[" + i + "]";
    mapping(rule, p, ["event", "conditions", "actions", "cooldownTicks"]);
    check(ruleEvents.includes(rule.event), p + ".event", "unknown rule event");
    range(rule.cooldownTicks, p + ".cooldownTicks", 0, 72000, true);
    if (rule.conditions !== undefined) {
      const conditions = list(rule.conditions, p + ".conditions");
      check(conditions.length >= 1 && conditions.length <= 8, p + ".conditions", "expected 1 to 8 conditions");
      for (const [j, condition] of conditions.entries())
        validateCondition(condition, p + ".conditions[" + j + "]");
    }
    const actions = list(rule.actions, p + ".actions");
    check(actions.length >= 1 && actions.length <= 8, p + ".actions", "expected 1 to 8 actions");
    for (const [j, action] of actions.entries()) {
      const at = p + ".actions[" + j + "]";
      mapping(action, at, ["op", "key", "value"]);
      check(ruleOperations.includes(action.op), at + ".op", "unknown rule operation");
      text(action.key, at + ".key");
      check(variableKey.test(action.key), at + ".key", "invalid variable key");
      check(Number.isFinite(action.value), at + ".value", "expected finite number");
    }
  }
}

function validateRoutine(routine: Routine, path: string) {
  mapping(routine, path, ["interruptOnDamage", "parallel"]);
  if (routine.interruptOnDamage !== undefined)
    check(typeof routine.interruptOnDamage === "boolean", path + ".interruptOnDamage", "expected boolean");
  const tracks = list(routine.parallel, path + ".parallel");
  check(tracks.length >= 1 && tracks.length <= 4, path + ".parallel", "expected 1 to 4 tracks");
  for (const [i, track] of tracks.entries()) {
    const at = path + ".parallel[" + i + "]";
    mapping(track, at, ["repeat", "steps"]);
    range(track.repeat, at + ".repeat", 1, 16, true);
    const steps = list(track.steps, at + ".steps");
    check(steps.length >= 1 && steps.length <= 16, at + ".steps", "expected 1 to 16 steps");
    for (const [j, step] of steps.entries()) {
      const p = at + ".steps[" + j + "]";
      mapping(step, p, ["action", "delayTicks"]);
      check(weightKeys.includes(step.action), p + ".action", "unknown action");
      range(step.delayTicks, p + ".delayTicks", 0, 1200, true);
    }
  }
}

function validateBehavior(root: Behavior, path: string) {
  let count = 0;
  function visit(node: Behavior | BehaviorGuard, p: string, depth: number, guard: boolean) {
    check(depth <= 8, p, "behavior depth exceeds 8");
    check(++count <= 64, p, "behavior exceeds 64 nodes");
    mapping(node, p);
    check(Object.keys(node).length === 1, p, "expected exactly one behavior node key");
    const key = Object.keys(node)[0];
    check((guard ? ["event", "condition"] : ["selector", "sequence", "action", "routine"]).includes(key), p + "." + key,
      guard ? "expected condition or event" : "expected selector, sequence, action or routine");
    if ("routine" in node) {
      validateRoutine(node.routine, p + ".routine");
    } else if ("action" in node) {
      check(weightKeys.includes(node.action), p + ".action", "unknown action");
    } else if ("event" in node) {
      check(behaviorEvents.includes(node.event), p + ".event", "unknown event");
    } else if ("condition" in node) {
      validateCondition(node.condition, p + ".condition");
    } else {
      const sequence = "sequence" in node;
      const at = p + (sequence ? ".sequence" : ".selector");
      const children = list<Behavior | BehaviorGuard>(sequence ? node.sequence : node.selector, at);
      check(children.length > 0, at, "empty behavior group");
      for (const [i, child] of children.entries()) {
        const childPath = at + "[" + i + "]";
        visit(child, childPath, depth + 1, sequence && i < children.length - 1);
      }
    }
  }
  visit(root, path, 1, false);
}

function validateGrowth(growth: Growth | undefined, path: string) {
  if (growth === undefined) return;
  mapping(growth, path, ["minLevel", "maxLevel", "healthPerLevel", "damagePerLevel",
    "eliteChance", "eliteHealth", "eliteDamage"]);
  range(growth.minLevel, path + ".minLevel", 1, 1000, true);
  range(growth.maxLevel, path + ".maxLevel", growth.minLevel ?? 1, 1000, true);
  range(growth.healthPerLevel, path + ".healthPerLevel", 0, 100);
  range(growth.damagePerLevel, path + ".damagePerLevel", 0, 100);
  range(growth.eliteChance, path + ".eliteChance", 0, 1);
  range(growth.eliteHealth, path + ".eliteHealth", 1, 10);
  range(growth.eliteDamage, path + ".eliteDamage", 1, 10);
}

function validateAwareness(senses: Awareness | undefined, path: string, faction: string, sight: number, leash: number) {
  if (senses === undefined) return;
  mapping(senses, path, ["players", "enemies", "fov", "hearing", "patrol", "pauseTicks"]);
  if (senses.players !== undefined)
    check(typeof senses.players === "boolean", path + ".players", "expected boolean");
  range(senses.fov, path + ".fov", 1, 360);
  range(senses.hearing, path + ".hearing", 0, sight);
  range(senses.pauseTicks, path + ".pauseTicks", 0, 1200, true);
  if (senses.enemies !== undefined) {
    const enemies = list(senses.enemies, path + ".enemies");
    check(enemies.length >= 1 && enemies.length <= 16, path + ".enemies", "expected 1 to 16 factions");
    const seen = new Set<string>();
    for (const [i, enemy] of enemies.entries()) {
      const at = path + ".enemies[" + i + "]";
      id(enemy, at);
      check(enemy !== faction, at, "cannot target own faction");
      check(!seen.has(enemy), at, "duplicate enemy faction");
      seen.add(enemy);
    }
  }
  if (senses.patrol !== undefined) {
    const patrol = list(senses.patrol, path + ".patrol");
    check(patrol.length >= 1 && patrol.length <= 16, path + ".patrol", "expected 1 to 16 patrol points");
    for (const [i, point] of patrol.entries()) {
      const at = path + ".patrol[" + i + "]";
      mapping(point, at, ["x", "z"]);
      for (const axis of ["x", "z"] as const) {
        check(point[axis] !== undefined, at + "." + axis, "missing offset");
        range(point[axis], at + "." + axis, -128, 128);
      }
      check(Math.hypot(point.x, point.z) <= leash, at, "patrol point outside leash");
    }
  }
}

function validateCadence(cadence: Cadence | undefined, path: string, sight: number) {
  if (cadence === undefined) return;
  mapping(cadence, path, ["idleTicks", "sleepTicks", "sleepRadius"]);
  range(cadence.idleTicks, path + ".idleTicks", 5, 100, true);
  range(cadence.sleepTicks, path + ".sleepTicks", cadence.idleTicks ?? 15, 400, true);
  range(cadence.sleepRadius, path + ".sleepRadius", sight, 256);
}

function validateBoss(boss: Boss | undefined, path: string) {
  if (boss === undefined) return;
  mapping(boss, path, ["pool", "shield", "enrageTicks", "enrageDamage", "enrageSpeed", "wipeTicks"]);
  if (boss.pool !== undefined) id(boss.pool, path + ".pool");
  range(boss.shield, path + ".shield", 0, 1024);
  range(boss.enrageTicks, path + ".enrageTicks", 0, 72000, true);
  range(boss.enrageDamage, path + ".enrageDamage", 1, 10);
  range(boss.enrageSpeed, path + ".enrageSpeed", 1, 3);
  range(boss.wipeTicks, path + ".wipeTicks", 5, 72000, true);
}

function validateModel(model: Model | undefined, path: string) {
  if (model === undefined) return;
  mapping(model, path, ["id", "animations", "yawOffset"]);
  text(model.id, path + ".id");
  check(/^[a-z0-9_][a-z0-9_.-]{0,95}$/.test(model.id), path + ".id", "invalid model ID");
  range(model.yawOffset, path + ".yawOffset", -180, 180);
  if (model.animations === undefined) return;
  mapping(model.animations, path + ".animations", animationKeys);
  for (const [key, name] of Object.entries(model.animations)) {
    const field = path + ".animations." + key;
    text(name, field);
    check(/^[a-zA-Z0-9_.-]{1,96}$/.test(name), field, "invalid animation name");
  }
}

function validateSquad(squad: Squad | undefined, path: string) {
  if (squad === undefined) return;
  mapping(squad, path, ["id", "role", "radius", "ttlTicks"]);
  id(squad.id, path + ".id");
  if (squad.role !== undefined) check(squadRoles.includes(squad.role), path + ".role", "unknown squad role");
  range(squad.radius, path + ".radius", 1, 128);
  range(squad.ttlTicks, path + ".ttlTicks", 5, 200, true);
}

function validateDrop(drop: Drop, path: string) {
  text(drop.material, path + ".material");
  check(/^[A-Z][A-Z0-9_]*$/.test(drop.material) && !/^(LEGACY_|(?:AIR|CAVE_AIR|VOID_AIR)$)/.test(drop.material),
    path + ".material", "expected Paper Material name");
  range(drop.amount, path + ".amount", 1, 64, true);
  range(drop.chance, path + ".chance", 0, 1);
}

function validateLootTables(tables: Catalog["lootTables"]) {
  if (tables === undefined) return;
  mapping(tables, "lootTables");
  for (const [name, items] of Object.entries(tables)) {
    const path = "lootTables." + name;
    id(name, path);
    const entries = list(items, path);
    check(entries.length > 0 && entries.length <= 64, path, "expected 1 to 64 loot entries");
    const seen = new Set<string>();
    for (const [i, item] of entries.entries()) {
      const p = path + "[" + i + "]";
      mapping(item, p, ["id", "material", "amount", "chance", "pity"]);
      id(item.id, p + ".id");
      check(!seen.has(item.id), p + ".id", "duplicate loot entry");
      seen.add(item.id);
      validateDrop(item, p);
      range(item.pity, p + ".pity", 0, 10000, true);
    }
  }
}

function validateMob(mob: Mob, path: string, tables: Catalog["lootTables"]) {
  mapping(mob, path, ["extends", "growth", "name", "entity", "health", "speed", "damage", "reach", "attackTicks",
    "sight", "leash", "loseSightTicks", "threatDecay", "switchRatio", "phases", "drops", "rewards", "faction",
    "assistRadius", "keepDistance", "bossBar", "weights", "movement", "behavior", "squad", "model", "rules", "boss", "cadence",
    "integrations", "ai", "awareness", "combat"]);
  validateCombat(mob.combat, path + ".combat");
  if (mob.ai !== undefined) check(aiPresets.includes(mob.ai), path + ".ai", "unknown AI preset");
  if (mob.integrations !== undefined) {
    const p = path + ".integrations";
    mapping(mob.integrations, p, ["region", "attributes"]);
    if (mob.integrations.region !== undefined) id(mob.integrations.region, p + ".region");
    if (mob.integrations.attributes !== undefined) id(mob.integrations.attributes, p + ".attributes");
  }
  if (mob.rules !== undefined) validateRules(mob.rules, path + ".rules");
  if (mob.behavior !== undefined) validateBehavior(mob.behavior, path + ".behavior");
  validateWeights(mob.weights, path + ".weights");
  validateGrowth(mob.growth, path + ".growth");
  validateSquad(mob.squad, path + ".squad");
  validateModel(mob.model, path + ".model");
  validateBoss(mob.boss, path + ".boss");
  check(mob.entity !== undefined && entities.includes(mob.entity), path + ".entity", "unsupported entity");
  if (mob.name !== undefined) text(mob.name, path + ".name");
  range(mob.health, path + ".health", 0.1, 1024);
  range(mob.speed, path + ".speed", 0.05, 5);
  range(mob.damage, path + ".damage", 0, 2048);
  range(mob.reach, path + ".reach", 0.1, 16);
  range(mob.attackTicks, path + ".attackTicks", 1, 72000, true);
  range(mob.sight, path + ".sight", mob.reach ?? 2.5, 128);
  const sight = mob.sight ?? 18;
  range(mob.leash, path + ".leash", sight, 256);
  validateCadence(mob.cadence, path + ".cadence", sight);
  range(mob.loseSightTicks, path + ".loseSightTicks", 0, 72000, true);
  range(mob.threatDecay, path + ".threatDecay", 0, 1);
  range(mob.switchRatio, path + ".switchRatio", 1, 100);
  if (mob.faction !== undefined) id(mob.faction, path + ".faction");
  validateAwareness(mob.awareness, path + ".awareness", mob.faction ?? "neutral", sight, mob.leash ?? Math.max(32, sight));
  range(mob.assistRadius, path + ".assistRadius", 0, 128, true);
  range(mob.keepDistance, path + ".keepDistance", 0, sight);
  const presetDistance = mob.ai === "ranged" ? 6 : mob.ai === "caster" ? 4 : 0;
  validateMovement(mob.movement ?? {}, path + ".movement", mob.entity, sight,
    mob.keepDistance ?? Math.min(sight, presetDistance));
  if (mob.bossBar !== undefined) check(typeof mob.bossBar === "boolean", path + ".bossBar", "expected boolean");

  const phases = list(mob.phases, path + ".phases");
  check(mob.phases === undefined || phases.length > 0, path + ".phases", "empty list");
  const seen = new Set<string>();
  let previous = 1;
  for (const [i, phase] of phases.entries()) {
    const p = path + ".phases[" + i + "]";
    mapping(phase, p, ["id", "threshold", "speedMultiplier", "scale", "guard", "staggerTicks", "breakDamage", "breakImmunityTicks", "skill", "target", "skillLevel", "skillRange", "weights", "skills"]);
    validateWeights(phase.weights, p + ".weights");
    id(phase.id, p + ".id");
    check(!seen.has(phase.id), p + ".id", "duplicate phase");
    seen.add(phase.id);
    const threshold = phase.threshold ?? 1;
    range(threshold, p + ".threshold", 0, 1);
    check(i === 0 ? threshold === 1 : threshold > 0 && threshold < previous,
      p + ".threshold", "start at 1 and strictly decrease above 0");
    previous = threshold;
    range(phase.speedMultiplier, p + ".speedMultiplier", 0.05, 5);
    range(phase.staggerTicks, p + ".staggerTicks", 1, 1200, true);
    range(phase.breakDamage, p + ".breakDamage", Number.MIN_VALUE, Number.MAX_VALUE);
    range(phase.breakImmunityTicks, p + ".breakImmunityTicks", 0, 1200, true);
    if (phase.breakDamage !== undefined || phase.breakImmunityTicks !== undefined)
      check(phase.staggerTicks !== undefined, p + ".staggerTicks", "required by break settings");
    if (phase.staggerTicks !== undefined) check(!!phase.skill || !!phase.skills?.length, p + ".staggerTicks", "requires skill");
    if (phase.guard !== undefined) id(phase.guard, p + ".guard");
    range(phase.scale, p + ".scale", 0.25, 4);
    if (phase.skills !== undefined) {
      check(phase.skill === undefined && phase.skillLevel === undefined && phase.skillRange === undefined
        && phase.target === undefined, p + ".skills", "cannot combine skills with single-skill fields");
      validateSkills(phase.skills, p + ".skills", sight);
    } else if (phase.skill === undefined) {
      check(phase.target === undefined && phase.skillLevel === undefined && phase.skillRange === undefined,
        p + ".skill", "required by target, skillLevel or skillRange");
    } else {
      id(phase.skill, p + ".skill");
      if (phase.target !== undefined) check(targets.includes(phase.target), p + ".target", "unknown target");
      range(phase.skillLevel, p + ".skillLevel", 1, 1000, true);
      range(phase.skillRange, p + ".skillRange", 0.1, Math.min(64, sight));
    }
  }
  for (const [i, drop] of list(mob.drops, path + ".drops").entries()) {
    const p = path + ".drops[" + i + "]";
    mapping(drop, p, ["material", "amount", "chance"]);
    validateDrop(drop, p);
  }
  if (mob.rewards !== undefined) {
    const p = path + ".rewards";
    mapping(mob.rewards, p, ["table", "minShare", "radius", "money", "customItem", "customAmount"]);
    id(mob.rewards.table, p + ".table");
    check(tables !== undefined && Object.hasOwn(tables, mob.rewards.table), p + ".table", "unknown loot table");
    range(mob.rewards.minShare, p + ".minShare", 0, 1);
    range(mob.rewards.radius, p + ".radius", 1, 256);
    if (mob.rewards.money !== undefined) {
      const money = mob.rewards.money;
      check(Number.isFinite(money) && money > 0 && money <= 1e9, p + ".money", "expected amount in (0, 1e9]");
    }
    if (mob.rewards.customItem !== undefined) {
      id(mob.rewards.customItem, p + ".customItem");
      check(mob.rewards.customItem.includes(":"), p + ".customItem", "expected namespaced ID");
      range(mob.rewards.customAmount, p + ".customAmount", 1, 64, true);
    } else {
      check(mob.rewards.customAmount === undefined, p + ".customAmount", "requires customItem");
    }
  }
}

function validateTemplates(mobs: Catalog["mobs"], tables: Catalog["lootTables"]) {
  for (const [name, mob] of Object.entries(mobs)) {
    const path = "mobs." + name;
    id(name, path);
    mapping(mob, path);
    if (mob.extends !== undefined) {
      id(mob.extends, path + ".extends");
      check(Object.hasOwn(mobs, mob.extends), path + ".extends", "unknown parent");
    }
  }
  for (const [name, mob] of Object.entries(mobs)) {
    const path = "mobs." + name;
    let merged = mob;
    const seen = new Set([name]);
    for (let parent = mob.extends; parent !== undefined; parent = mobs[parent].extends) {
      check(!seen.has(parent), path + ".extends", "cyclic inheritance");
      check(seen.size < 16, path + ".extends", "inheritance depth exceeds 16");
      seen.add(parent);
      merged = { ...mobs[parent], ...merged };
    }
    validateMob(merged, path, tables);
    for (const phase of merged.phases ?? []) {
      if (!phase.guard) continue;
      check(Object.hasOwn(mobs, phase.guard), path + ".phases", "unknown guard");
      let guard = mobs[phase.guard];
      for (let i = 0; i < 16 && guard.phases === undefined && guard.extends; i++) guard = mobs[guard.extends];
      check(!guard.phases?.some(item => item.guard), path + ".phases", "nested guard");
    }
  }
}

function validateSpawnConditions(conditions: SpawnConditions | undefined, path: string) {
  if (conditions === undefined) return;
  mapping(conditions, path, ["time", "weather", "minLight", "maxLight", "minPlayers", "biome"]);
  if (conditions.time !== undefined)
    check(spawnTimes.includes(conditions.time), path + ".time", "expected any, day or night");
  if (conditions.weather !== undefined)
    check(spawnWeather.includes(conditions.weather), path + ".weather", "expected any, clear, rain or thunder");
  range(conditions.minLight, path + ".minLight", 0, 15, true);
  range(conditions.maxLight, path + ".maxLight", conditions.minLight ?? 0, 15, true);
  range(conditions.minPlayers, path + ".minPlayers", 1, 128, true);
  if (conditions.biome !== undefined) {
    id(conditions.biome, path + ".biome");
    check(conditions.biome.includes(":"), path + ".biome", "expected namespace:id");
  }
}

export function defineMobs<const T extends Catalog>(catalog: T): T {
  mapping(catalog, "root", ["mobs", "spawns", "natural", "lootTables", "budget"]);
  if (catalog.budget !== undefined) {
    mapping(catalog.budget, "budget", ["maxDecisions", "maxMicros"]);
    range(catalog.budget.maxDecisions, "budget.maxDecisions", 1, 512, true);
    range(catalog.budget.maxMicros, "budget.maxMicros", 0, 50000, true);
  }
  mapping(catalog.mobs, "mobs");
  check(Object.keys(catalog.mobs).length > 0, "mobs", "expected at least one template");
  validateLootTables(catalog.lootTables);
  validateTemplates(catalog.mobs, catalog.lootTables);
  if (catalog.spawns !== undefined) mapping(catalog.spawns, "spawns");
  for (const [key, point] of Object.entries(catalog.spawns ?? {})) {
    const p = "spawns." + key;
    id(key, p);
    mapping(point, p, ["mob", "world", "x", "y", "z", "respawnTicks", "limit", "activationRange",
      "radius", "waveSize", "searchHeight", "conditions"]);
    id(point.mob, p + ".mob");
    check(Object.hasOwn(catalog.mobs, point.mob), p + ".mob", "unknown template");
    text(point.world, p + ".world");
    for (const axis of ["x", "y", "z"] as const) {
      const limit = axis === "y" ? 2048 : 29999984;
      check(point[axis] !== undefined, p + "." + axis, "missing coordinate");
      range(point[axis], p + "." + axis, -limit, limit);
    }
    range(point.respawnTicks, p + ".respawnTicks", 1, 1728000, true);
    range(point.limit, p + ".limit", 1, 128, true);
    range(point.activationRange, p + ".activationRange", 1, 128);
    range(point.radius, p + ".radius", 0, 64);
    range(point.waveSize, p + ".waveSize", 1, point.limit ?? 1, true);
    range(point.searchHeight, p + ".searchHeight", 0, 8, true);
    validateSpawnConditions(point.conditions, p + ".conditions");
  }
  if (catalog.natural !== undefined) mapping(catalog.natural, "natural");
  const matches = new Map<string, string>();
  for (const [key, rule] of Object.entries(catalog.natural ?? {})) {
    const p = "natural." + key;
    id(key, p);
    mapping(rule, p, ["world", "source", "mob", "chance", "limit"]);
    text(rule.world, p + ".world");
    check(entities.includes(rule.source), p + ".source", "unsupported source");
    id(rule.mob, p + ".mob");
    check(Object.hasOwn(catalog.mobs, rule.mob), p + ".mob", "unknown template");
    range(rule.chance, p + ".chance", 0, 1);
    range(rule.limit, p + ".limit", 1, 128, true);
    const match = JSON.stringify([rule.world, rule.source]);
    check(!matches.has(match), p + ".source", "duplicate world and source with natural." + matches.get(match));
    matches.set(match, key);
  }
  return catalog;
}

function quote(value: string) {
  return JSON.stringify(value).replace(/[\u007f-\u009f\u2028\u2029]/g, c => "\\u" + c.charCodeAt(0).toString(16).padStart(4, "0"));
}

function emit(value: unknown, depth: number): string {
  if (typeof value === "string") return " " + quote(value);
  if (typeof value === "number") return " " + String(value).replace(/^(-?\d+)e/, "$1.0e");
  if (typeof value === "boolean") return " " + String(value);
  const array = Array.isArray(value);
  const entries = Object.entries(value as object);
  if (!entries.length) return array ? " []" : " {}";
  return entries.map(([key, v]) => "\n" + "  ".repeat(depth)
    + (array ? "-" : quote(key) + ":") + emit(v, depth + 1)).join("");
}

export function mobsYaml(catalog: Catalog): string {
  return emit(defineMobs(catalog), 0).slice(1) + "\n";
}
