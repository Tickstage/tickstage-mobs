import { mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { defineMobs, mobsYaml } from "./index.ts";

const catalog = defineMobs({
  mobs: {
    "demo:guard": {
      name: "守卫",
      entity: "HUSK",
      faction: "demo:ruins",
      health: 60,
      assistRadius: 12,
      keepDistance: 0,
      bossBar: true,
      phases: [
        { id: "opening" },
        { id: "pressure", threshold: 0.4, speedMultiplier: 1.2 },
      ],
      drops: [{ material: "IRON_NUGGET", amount: 1, chance: 0.5 }],
    },
  },
});

const dir = process.argv[2];
if (!dir || process.argv.length !== 3) {
  console.error("Usage: node sdk/example.ts <output-directory>");
  process.exit(2);
}
const output = resolve(dir, "mobs.yml");
const yaml = mobsYaml(catalog);
mkdirSync(dir, { recursive: true });
writeFileSync(output, yaml, { flag: "wx" });
console.log(output);
