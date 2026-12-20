import argparse
import hashlib
import json
import re
import shutil
import subprocess
import sys
import tempfile
from pathlib import Path
from zipfile import ZipFile, ZIP_DEFLATED

root = Path(__file__).resolve().parents[1]
parser = argparse.ArgumentParser(description="用两份独立构建生成配套插件、示例与离线创作包")
parser.add_argument("mobs", type=Path)
parser.add_argument("skill", type=Path)
parser.add_argument("out", type=Path)
args = parser.parse_args()
out = args.out.resolve()
if out.exists():
    parser.error("请选择新输出目录")
out.parent.mkdir(parents=True, exist_ok=True)
version = json.loads((root / "sdk/package.json").read_text())["version"]
if not re.fullmatch(r"[0-9]+\.[0-9]+\.[0-9]+(?:-[a-z0-9.-]+)?", version):
    parser.error("无效版本号")


def archive(folder, dest):
    with ZipFile(dest, "x", ZIP_DEFLATED) as z:
        for f in sorted(folder.rglob("*")):
            if f.is_file():
                z.write(f, f.relative_to(folder))


with tempfile.TemporaryDirectory(dir=out.parent) as tmp:
    work = Path(tmp)
    kit = work / "kit"
    result = work / "result"
    result.mkdir()
    jars = work / "base/plugins"
    jars.mkdir(parents=True)
    for name, dist in [("Mobs", args.mobs), ("Skill", args.skill)]:
        plugin = "Tickstage" + name
        jar = dist / (plugin + ".jar")
        with ZipFile(jar) as z:
            text = z.read("plugin.yml").decode()
            for key, value in [("name", plugin), ("version", version)]:
                if not re.search(rf"""^{key}:[ \t]*['"]?{re.escape(value)}['"]?[ \t]*$""", text, re.M):
                    parser.error(f"{jar} 的 {key} 不匹配 {value}")
        shutil.copyfile(jar, jars / jar.name)
        sdk = name.lower() + "-sdk"
        with ZipFile(dist / (plugin + "-SDK.zip")) as z:
            if any(not n.startswith(sdk + "/") or ".." in Path(n).parts for n in z.namelist()):
                parser.error(f"{sdk} 目录结构错误")
            z.extractall(kit)
        if json.loads((kit / sdk / "package.json").read_text())["version"] != version:
            parser.error(f"{sdk} 版本不一致")
    for f in ["LICENSE-APACHE", "LICENSE-MIT", "NOTICE"]:
        shutil.copyfile(root / f, kit / f)
    with ZipFile(args.skill / "TickstageSkill-Tools.zip") as z:
        z.extract("skill-check.jar", kit)
    archive(work / "base", result / f"Tickstage-Plugins-{version}.zip")
    (kit / "content").mkdir()
    for source in ["write.ts", "build.py"]:
        shutil.copyfile(root / "content" / source, kit / "content" / source)
    for entry in sorted((root / "content").glob("*/pack.ts")):
        folder = entry.parent
        if folder.is_symlink() or entry.is_symlink() or not re.fullmatch("[a-z][a-z0-9_]*", folder.name):
            parser.error(f"无效内容目录 {folder}")
        boss = folder.name.title()
        example = kit / "content" / folder.name
        shutil.copytree(folder, example,
                        ignore=lambda _, names: [n for n in names if not n.endswith((".py", ".ts", ".yml"))])
        dest = work / boss
        build = example / "build.py"
        command = [build] if build.exists() else [kit / "content/build.py", example.name]
        subprocess.run([sys.executable, *command, dest], check=True, cwd=kit)
        content = dest / f"Tickstage-{boss}.zip"
        with ZipFile(content) as z:
            if any(n.endswith((".jar", "/config.yml", "/mobs.yml")) for n in z.namelist()):
                parser.error("内容包不得包含插件或全局配置")
            z.extractall(work / "combined")
            z.extractall(dest / "server")
        shutil.copytree(jars, dest / "server/plugins", dirs_exist_ok=True)
        archive(dest / "server", result / f"Tickstage-{boss}-Install-{version}.zip")
        for file in dest.glob("*.zip"):
            shutil.copyfile(file, result / f"{file.stem}-{version}.zip")
    subprocess.run(["java", "-jar", kit / "skill-check.jar", "--packs",
                    work / "combined/plugins/TickstageSkill"], check=True)
    archive(kit, result / f"Tickstage-Authoring-{version}.zip")
    (result / "SHA256SUMS").write_text("".join(
        f"{hashlib.sha256(f.read_bytes()).hexdigest()}  {f.name}\n" for f in sorted(result.glob("*.zip"))))
    result.rename(out)
