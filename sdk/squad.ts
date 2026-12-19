import { mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { defineMobs, mobsYaml } from "./index.ts";

const id = "demo:patrol";
const catalog = defineMobs({
  mobs: {
    lead: {
      extends: "rush",
      name: "队长 Lv.{level}",
      squad: { id, role: "leader" },
      growth: { minLevel: 2, healthPerLevel: 10 },
    },
    rush: {
      name: "突击手",
      entity: "HUSK",
      health: 60,
      sight: 24,
      leash: 40,
      speed: 0.5,
      behavior: { action: "wait" },
      squad: { id, role: "assault" },
    },
    wing: { extends: "rush", name: "侧翼", squad: { id, role: "flank" } },
    sentry: { extends: "rush", name: "护卫", squad: { id, role: "guard" } },
  },
});

const dir = process.argv[2];
if (!dir || process.argv.length !== 3) {
  console.error("Usage: node sdk/squad.ts <output-directory>");
  process.exit(2);
}
const output = resolve(dir, "mobs.yml");
const yaml = mobsYaml(catalog);
mkdirSync(dir, { recursive: true });
writeFileSync(output, yaml, { flag: "wx" });
console.log(output);
