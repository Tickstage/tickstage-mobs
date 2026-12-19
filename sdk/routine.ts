import { mkdirSync, writeFileSync } from "node:fs";
import { resolve } from "node:path";
import { defineMobs, mobsYaml } from "./index.ts";

const catalog = defineMobs({
  mobs: {
    patrol: {
      entity: "HUSK",
      health: 80,
      behavior: { sequence: [
        { event: "engage" },
        { routine: {
          interruptOnDamage: true,
          parallel: [
            { repeat: 2, steps: [{ delayTicks: 20, action: "approach" }] },
            { steps: [{ delayTicks: 30, action: "wait" }] },
          ],
        } },
      ] },
    },
  },
});

const dir = process.argv[2];
if (!dir || process.argv.length !== 3) {
  console.error("Usage: node sdk/routine.ts <output-directory>");
  process.exit(2);
}
const output = resolve(dir, "mobs.yml");
const yaml = mobsYaml(catalog);
mkdirSync(dir, { recursive: true });
writeFileSync(output, yaml, { flag: "wx" });
console.log(output);
