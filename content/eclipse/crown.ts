import { mkdirSync, writeFileSync } from "node:fs"
import { join } from "node:path"

const output = process.argv[2]
mkdirSync(output, {recursive: true})
const gold = "minecraft:gold_block"
const black = "minecraft:gilded_blackstone"
const duration = 3600
const step = 10
const entities = Array.from({length: 27}, (_, i) => ({
  id: "ray_" + i, brightness: 15, billboard: "fixed", viewRange: 0.65
}))
const rounded = (n: number) => +n.toFixed(6)
function pose(x: number, y: number, z: number, width: number, height: number, angle: number) {
  return {
    translation: [x, y, z].map(rounded),
    rotation: [0, 0, Math.sin(angle / 2), Math.cos(angle / 2)].map(rounded),
    scale: [width, height, width].map(rounded)
  }
}

function crown(phase: string, scale: number, block: string, spin: number) {
  const id = "eclipse_crown_" + phase
  const gem = "minecraft:" + block
  const top = 2.4 * scale
  function transform(i: number, tick: number) {
    if (i < 16) {
      const a = i * Math.PI / 8 + tick * spin
      const major = i % 4 === 0
      const radius = 1.45 + 0.09 * Math.sin(tick * Math.PI / 40)
      return pose(Math.cos(a) * radius, top * 0.71 + radius * Math.sin(a), -0.61,
        major ? 0.30 : 0.17, major ? 0.54 : 0.22, Math.PI / 4)
    }
    if (i < 22) {
      const tier = Math.floor((i - 16) / 2)
      const side = i % 2 ? -1 : 1
      return pose(side * (0.58 + tier * 0.29), top * 0.68 + tier * 0.08, -0.12,
        0.26, 0.66 + tier * 0.16, -side * 0.6)
    }
    return pose((i - 24) * 0.2, top + 0.17 + 0.12 * (i % 2), 0,
      0.13, i === 24 ? 0.78 : 0.46, (24 - i) * 0.21)
  }
  const spawn = entities.map(({id: entity}, i) => ({
    op: "spawn", entity, transform: transform(i, 0),
    model: i < 16 ? (i % 2 ? gold : gem) : i < 18 ? black : i === 20 || i === 21 || i === 24 ? gem : gold
  }))
  const frames = Array.from({length: duration / step}, (_, k) => ({
    tick: 1 + k * step,
    ops: entities.slice(0, 16).map(({id: entity}, i) => ({
      op: "transform", entity, duration: step, transform: transform(i, (k + 1) * step)
    }))
  }))
  const effect = {
    format: "studio-fx-playback", formatVersion: 1,
    effect: {namespace: "eclipse", id, version: "1.0.0"},
    target: {minecraft: "1.21.11", resourcePackFormat: 75},
    resourcePack: {sha1: "0".repeat(40), sha256: "0".repeat(64)},
    durationTicks: duration + 1, timeoutTicks: 48000,
    anchor: {mode: "caster", followYaw: true},
    notes: {omitted: [], approximated: []},
    models: [gold, black, gem], entities, timeline: [{tick: 0, ops: spawn}, ...frames]
  }
  writeFileSync(join(output, id + ".fxp.json"), JSON.stringify(effect))
}

crown("dawn", 1.32, "ochre_froglight", 0.029)
crown("transit", 1.38, "sea_lantern", -0.033)
crown("totality", 1.46, "amethyst_block", 0.044)
