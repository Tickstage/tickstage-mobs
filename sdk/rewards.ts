import { mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { defineMobs, mobsYaml } from "./index.ts";

const catalog = defineMobs({
  mobs: {
    prize: {
      entity: "HUSK",
      health: 20,
      behavior: { action: "wait" },
      rewards: { table: "patrol", minShare: 0.2 },
    },
  },
  lootTables: {
    patrol: [
      { id: "emerald", material: "EMERALD", amount: 1, chance: 1 },
      { id: "diamond", material: "DIAMOND", amount: 1, chance: 0, pity: 2 },
    ],
  },
});

const dir = process.argv[2];
if (!dir || process.argv.length !== 3) {
  console.error("Usage: node sdk/rewards.ts <output-directory>");
  process.exit(2);
}
const output = resolve(dir, "mobs.yml");
const yaml = mobsYaml(catalog);
mkdirSync(dir, { recursive: true });
writeFileSync(output, yaml, { flag: "wx" });
console.log(output);
