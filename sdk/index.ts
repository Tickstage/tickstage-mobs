const entities = ["ZOMBIE", "HUSK", "VINDICATOR", "SKELETON", "WITHER_SKELETON"] as const;
const targets = ["enemy", "point", "self"] as const;

const weightKeys = ["melee", "cast", "approach", "retreat", "wait"] as const;
export type Weights = Readonly<Partial<Record<typeof weightKeys[number], number>>>;

export interface Phase {
  weights?: Weights;
  id: string;
  threshold?: number;
  speedMultiplier?: number;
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

export interface Mob {
  entity: typeof entities[number];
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
  weights?: Weights;
  phases?: readonly Phase[];
  drops?: readonly Drop[];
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
}

export interface Catalog {
  mobs: Readonly<Record<string, Mob>>;
  spawns?: Readonly<Record<string, SpawnPoint>>;
}

/** All diagnostics use source keys and zero-based list positions. */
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

function validateMob(mob: Mob, path: string) {
  mapping(mob, path, ["name", "entity", "health", "speed", "damage", "reach", "attackTicks",
    "sight", "leash", "loseSightTicks", "threatDecay", "switchRatio", "phases", "drops", "faction",
    "assistRadius", "keepDistance", "bossBar", "weights"]);
  validateWeights(mob.weights, path + ".weights");
  check(entities.includes(mob.entity), path + ".entity", "unsupported entity");
  if (mob.name !== undefined) text(mob.name, path + ".name");
  range(mob.health, path + ".health", 0.1, 1024);
  range(mob.speed, path + ".speed", 0.05, 5);
  range(mob.damage, path + ".damage", 0, 2048);
  range(mob.reach, path + ".reach", 0.1, 16);
  range(mob.attackTicks, path + ".attackTicks", 1, 72000, true);
  range(mob.sight, path + ".sight", mob.reach ?? 2.5, 128);
  const sight = mob.sight ?? 18;
  range(mob.leash, path + ".leash", sight, 256);
  range(mob.loseSightTicks, path + ".loseSightTicks", 0, 72000, true);
  range(mob.threatDecay, path + ".threatDecay", 0, 1);
  range(mob.switchRatio, path + ".switchRatio", 1, 100);
  if (mob.faction !== undefined) id(mob.faction, path + ".faction");
  range(mob.assistRadius, path + ".assistRadius", 0, 128, true);
  range(mob.keepDistance, path + ".keepDistance", 0, sight);
  if (mob.bossBar !== undefined) check(typeof mob.bossBar === "boolean", path + ".bossBar", "expected boolean");

  const phases = list(mob.phases, path + ".phases");
  check(mob.phases === undefined || phases.length > 0, path + ".phases", "empty list");
  const seen = new Set<string>();
  let previous = 1;
  for (const [i, phase] of phases.entries()) {
    const p = path + ".phases[" + i + "]";
    mapping(phase, p, ["id", "threshold", "speedMultiplier", "skill", "target", "skillLevel", "skillRange", "weights"]);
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
    if (phase.skill === undefined) {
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
    text(drop.material, p + ".material");
    check(/^[A-Z][A-Z0-9_]*$/.test(drop.material) && !/^(LEGACY_|(?:AIR|CAVE_AIR|VOID_AIR)$)/.test(drop.material),
      p + ".material", "expected Paper Material name");
    range(drop.amount, p + ".amount", 1, 64, true);
    range(drop.chance, p + ".chance", 0, 1);
  }
}

/** Keep literal IDs and let the server apply defaults for unspecified fields. */
export function defineMobs<const T extends Catalog>(catalog: T): T {
  mapping(catalog, "root", ["mobs", "spawns"]);
  mapping(catalog.mobs, "mobs");
  check(Object.keys(catalog.mobs).length > 0, "mobs", "expected at least one template");
  for (const [key, mob] of Object.entries(catalog.mobs)) {
    id(key, "mobs." + key);
    validateMob(mob, "mobs." + key);
  }
  if (catalog.spawns !== undefined) mapping(catalog.spawns, "spawns");
  for (const [key, point] of Object.entries(catalog.spawns ?? {})) {
    const p = "spawns." + key;
    id(key, p);
    mapping(point, p, ["mob", "world", "x", "y", "z", "respawnTicks", "limit", "activationRange"]);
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
  }
  return catalog;
}

function quote(value: string) {
  return JSON.stringify(value).replace(/[\u007f-\u009f\u2028\u2029]/g, c => "\\u" + c.charCodeAt(0).toString(16).padStart(4, "0"));
}

// YAML block style, with quoted strings even for IDs such as "on", "yes" or "null".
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
