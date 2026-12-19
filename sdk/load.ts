import { mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { defineMobs, mobsYaml, type SpawnPoint } from "./index.ts";

// Isolated flat-world fixture. Stagger neighboring rings to separate the 128 spawn positions.
const spawns: Record<string, SpawnPoint> = {};
const perRing = 32;
for (const [ring, radius] of [13, 15, 17, 19].entries()) {
  for (let i = 0; i < perRing; i++) {
    const angle = 2 * Math.PI * (i + (ring % 2) / 2) / perRing;
    spawns["spawn" + (ring * perRing + i)] = {
      mob: "probe", world: "world",
      x: 0.5 + radius * Math.cos(angle), y: -60, z: 0.5 + radius * Math.sin(angle),
      activationRange: 48, limit: 1, respawnTicks: 72000,
    };
  }
}

const catalog = defineMobs({
  mobs: {
    probe: {
      entity: "HUSK", health: 60, sight: 22, leash: 32,
      behavior: { action: "wait" },
      cadence: { idleTicks: 15, sleepTicks: 60, sleepRadius: 30 },
    },
  },
  spawns,
});

const dir = process.argv[2];
if (!dir || process.argv.length !== 3) {
  console.error("Usage: node sdk/load.ts <output-directory>");
  process.exit(2);
}
const output = resolve(dir, "mobs.yml");
const yaml = mobsYaml(catalog);
mkdirSync(dir, { recursive: true });
writeFileSync(output, yaml, { flag: "wx" });
console.log(output);
