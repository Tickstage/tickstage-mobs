import { mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { defineMobs, mobsYaml } from "./index.ts";

const catalog = defineMobs({
  mobs: {
    twin: {
      entity: "HUSK",
      health: 100,
      behavior: { action: "wait" },
      bossBar: true,
      boss: { pool: "twins", shield: 10, enrageTicks: 30, wipeTicks: 40 },
    },
  },
});

const dir = process.argv[2];
if (!dir || process.argv.length !== 3) {
  console.error("Usage: node sdk/boss.ts <output-directory>");
  process.exit(2);
}
const output = resolve(dir, "mobs.yml");
const yaml = mobsYaml(catalog);
mkdirSync(dir, { recursive: true });
writeFileSync(output, yaml, { flag: "wx" });
console.log(output);
