import { mkdirSync, writeFileSync } from "node:fs"
import { dirname, join } from "node:path"
import { compilePacks } from "../../skill-sdk/src/index.ts"
import { eclipse } from "../../skill-sdk/examples/eclipse.ts"

const root = process.argv[2]
if (!root) throw Error("Provide an output directory")
for (const [path, text] of Object.entries(compilePacks([eclipse]))) {
  const file = join(root, path)
  mkdirSync(dirname(file), { recursive: true })
  writeFileSync(file, text, { flag: "wx" })
}
