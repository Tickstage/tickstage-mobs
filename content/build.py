import argparse
from pathlib import Path
import subprocess
import sys
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZIP_DEFLATED


parser = argparse.ArgumentParser()
content = Path(__file__).resolve().parent
parser.add_argument("name", choices=sorted(f.parent.name for f in content.glob("*/pack.ts") if not f.parent.is_symlink()))
parser.add_argument("--arena")
parser.add_argument("out", type=Path)
args = parser.parse_args()
base = content / args.name
out = args.out.resolve()
if out.exists():
    parser.error("请选择新输出目录")
out.parent.mkdir(parents=True, exist_ok=True)
with TemporaryDirectory(dir=out.parent) as tmp:
    root = Path(tmp)
    source = root / "content"
    subprocess.run(["node", base / "pack.ts", source], check=True)
    if not (source / "plugins/TickstageSkill/packs" / args.name / "pack.yml").is_file():
        parser.error("内容包目录与包名不一致，专用构建请使用该包的 build.py")
    bundle = root / "bundle"
    bundle.mkdir()
    with ZipFile(bundle / f"Tickstage-{args.name.title()}.zip", "x", ZIP_DEFLATED) as z:
        for path in sorted(source.rglob("*")):
            if path.is_file():
                z.write(path, path.relative_to(source))
        for name in ["LICENSE-MIT", "LICENSE-APACHE", "NOTICE"]:
            z.write(base.parents[1] / name, f"plugins/TickstageSkill/packs/{args.name}/" + name)
    if args.arena:
        subprocess.run([sys.executable, base / "arena.py", bundle / (Path(args.arena).name + ".zip")], check=True)
    bundle.rename(out)
