import { mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { defineMobs, mobsYaml } from "./index.ts";

const catalog = defineMobs({
  mobs: {
    "demo:tactics": {
      name: "战术守卫",
      entity: "HUSK",
      health: 60,
      sight: 18,
      leash: 32,
      keepDistance: 1.5,
      loseSightTicks: 80,
      movement: { strafeRadius: 8, switchTicks: 60, investigate: true, repathTicks: 10 },
      weights: { melee: 0, cast: 1.5, approach: 1 },
      bossBar: true,
      phases: [
        {
          id: "opening",
          skills: [
            { id: "ember_bolt", target: "enemy", range: 14, intervalTicks: 180 },
            { id: "frost_circle", target: "point", range: 14, priority: 10,
              after: "ember_bolt", windowTicks: 60 },
          ],
        },
        { id: "pressure", threshold: 0.4, speedMultiplier: 1.2, weights: { melee: 2, cast: 0 } },
      ],
    },
  },
});

const dir = process.argv[2];
if (!dir || process.argv.length !== 3) {
  console.error("Usage: node sdk/tactics.ts <output-directory>");
  process.exit(2);
}
const output = resolve(dir, "mobs.yml");
const yaml = mobsYaml(catalog);
mkdirSync(dir, { recursive: true });
writeFileSync(output, yaml, { flag: "wx" });
console.log(output);
