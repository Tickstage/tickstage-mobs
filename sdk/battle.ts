import { mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { defineMobs, mobsYaml, type SpawnPoint } from "./index.ts";

// Isolated flat world. Alternate the roles so early spawn batches also mix both groups.
const spawns: Record<string, SpawnPoint> = {};
for (let i = 0; i < 64; i++) {
  const angle = 2 * Math.PI * i / 64;
  const ranged = i % 2 === 1;
  const radius = ranged ? 18 : 14;
  spawns["battle_" + i] = {
    mob: ranged ? "ranged" : "melee", world: "world",
    x: 0.5 + radius * Math.cos(angle), y: -60, z: 0.5 + radius * Math.sin(angle),
    activationRange: 48, limit: 1, respawnTicks: 72000,
  };
}

const catalog = defineMobs({
  budget: { maxDecisions: 128, maxMicros: 4000 },
  mobs: {
    melee: { entity: "HUSK", health: 60, damage: 1, sight: 24, leash: 36 },
    ranged: {
      entity: "HUSK", health: 60, sight: 24, leash: 36, keepDistance: 6,
      movement: { strafeRadius: 10 },
      phases: [{ id: "opening", skills: [
        { id: "ember_bolt", target: "enemy", range: 20, intervalTicks: 30 },
      ] }],
    },
  },
  spawns,
});

const dir = process.argv[2];
if (!dir || process.argv.length !== 3) {
  console.error("Usage: node sdk/battle.ts <output-directory>");
  process.exit(2);
}
const output = resolve(dir, "mobs.yml");
const yaml = mobsYaml(catalog);
mkdirSync(dir, { recursive: true });
writeFileSync(output, yaml, { flag: "wx" });
console.log(output);
