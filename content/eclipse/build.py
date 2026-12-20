import argparse
from pathlib import Path
import subprocess
import sys
import tempfile
from zipfile import ZipFile, ZIP_DEFLATED

base = Path(__file__).resolve().parent
parser = argparse.ArgumentParser()
parser.add_argument("skill_pack", type=Path, nargs="?")
parser.add_argument("out", type=Path)
args = parser.parse_args()
pack = args.skill_pack.resolve() if args.skill_pack else None
out = args.out.resolve()
if pack and (not (pack / "pack.yml").is_file() or not (pack / "skills").is_dir()):
    parser.error("请传入已编译的 eclipse 技能包目录，包含 pack.yml 和 skills")
if out.exists():
    parser.error("请选择新输出目录")
out.parent.mkdir(parents=True, exist_ok=True)
with tempfile.TemporaryDirectory(dir=out.parent) as tmp:
    work = Path(tmp)
    if pack is None:
        subprocess.run(["node", base / "pack.ts", work], check=True)
        pack = work / "packs/eclipse"
    effects = work / "effects"
    subprocess.run(["node", base / "crown.ts", effects], check=True)
    bundle = work / "bundle"
    bundle.mkdir()
    root = "plugins/TickstageSkill/packs/eclipse/"
    with ZipFile(bundle / "Tickstage-Eclipse.zip", "x", ZIP_DEFLATED) as archive:
        archive.write(base / "mobs.yml", "plugins/TickstageMobs/mobs/eclipse.yml")
        for name in ("LICENSE-MIT", "LICENSE-APACHE", "NOTICE"):
            archive.write(base.parents[1] / name, root + name)
        for path in sorted(pack.rglob("*")):
            if not path.is_file() or not path.name.endswith((".yml", ".yaml", ".fxp.json")):
                continue
            rel = path.relative_to(pack)
            if not path.resolve().is_relative_to(pack) or rel == Path("config.yml"):
                parser.error(f"拒绝打包 {path}")
            archive.write(path, root + rel.as_posix())
        for path in sorted(effects.iterdir()):
            name = root + "effects/" + path.name
            if name in archive.namelist():
                parser.error(f"重复特效 {name}")
            archive.write(path, name)
    subprocess.run([sys.executable, base / "arena.py", bundle / "EclipseCourt-Arena.zip"], check=True)
    bundle.rename(out)
