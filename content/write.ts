import { mkdirSync, writeFileSync } from "node:fs"
import { dirname, join } from "node:path"
import { mobsYaml, type Catalog, type CombatCue } from "../mobs-sdk/index.ts"
import { compilePacks, type NamedSkillPack } from "../skill-sdk/src/index.ts"

export function combatCues(options: {
  idle?: string; victory?: string;
  casts?: Readonly<Record<string, string>>; phases?: Readonly<Record<string, string>>;
}): CombatCue[] {
  const result: CombatCue[] = [];
  if (options.idle) result.push({event:"idle", text: options.idle});
  if (options.victory) result.push({event:"victory", text: options.victory, sound:"ui.toast.challenge_complete"});
  for (const [id, text] of Object.entries(options.phases ?? {}))
    result.push({event:"phase", id, text, sound:"block.end_portal.spawn", pitch: 1.45});
  for (const [id, text] of Object.entries(options.casts ?? {})) {
    result.push({event:"cast", id, text, progress:true, sound:"block.beacon.power_select", pitch: .85});
    result.push({event:"release", id, sound:"entity.generic.explode", pitch: 1.32});
  }
  return result;
}

export function writeEncounter(pack: NamedSkillPack, catalog: Catalog, effects: {effect:{id:string}}[] = []) {
  const root = process.argv[2]
  if (!root) throw Error("Provide a new output directory")
  const skills = compilePacks([pack])
  const mobs = mobsYaml(catalog)
  mkdirSync(root)
  function file(path: string, data: string) {
    const target = join(root, "plugins", path)
    mkdirSync(dirname(target), { recursive: true })
    writeFileSync(target, data, { flag: "wx" })
  }
  file("TickstageMobs/mobs/" + pack.id + ".yml", mobs)
  for (const [path, text] of Object.entries(skills)) file("TickstageSkill/" + path, text)
  for (const data of effects) file("TickstageSkill/packs/" + pack.id + "/effects/" + data.effect.id + ".fxp.json", JSON.stringify(data))
}
