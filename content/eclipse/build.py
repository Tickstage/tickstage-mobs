import argparse
import os
from pathlib import Path
import shutil
import subprocess
import tempfile
import zipfile
import sys

parser = argparse.ArgumentParser()
parser.add_argument("server", type=Path)
parser.add_argument("out", type=Path)
args = parser.parse_args()
base = Path(__file__).resolve().parent
server = args.server.resolve()
out = args.out.resolve()
if out.exists():
    parser.error("请选择新输出目录")
jars = [server / "plugins" / f"Tickstage{name}.jar" for name in ["Mobs","Skill"]]
libraries = sorted((server/"libraries").rglob("*.jar"))
if not libraries or not all(p.is_file() for p in jars):
    parser.error("需要 Paper 1.21.11 的 libraries 及两个 Tickstage 插件")
out.mkdir(parents=True)
with tempfile.TemporaryDirectory(dir=out) as tmp:
    work = Path(tmp)
    classes = work/"classes"
    classes.mkdir()
    shutil.copy(base/"plugin.yml",classes)
    subprocess.run(["javac","--release","21","-encoding","UTF-8","-proc:none","-cp",os.pathsep.join(map(str,jars+libraries)),"-d",classes,base/"EclipseCourt.java"],check=True)
    bundle = work/"bundle"
    plugins = bundle/"plugins"
    mobs = plugins/"TickstageMobs"
    skill = plugins/"TickstageSkill"
    pack = skill/"packs/eclipse"
    mobs.mkdir(parents=True)
    pack.mkdir(parents=True)
    subprocess.run(["jar","cf",plugins/"EclipseCourt.jar","-C",classes,"."],check=True)
    for jar in jars:
        shutil.copy(jar,plugins)
    shutil.copy(base/"mobs.yml",mobs)
    shutil.copy(base/"config.yml",skill)
    shutil.copy(base/"pack.yml",pack)
    shutil.copytree(base/"skills",pack/"skills")
    shutil.copy(base/"merge.py",bundle)
    for name in ["LICENSE-APACHE","LICENSE-MIT","NOTICE"]:
        shutil.copy(base.parents[1]/name,bundle)
    with zipfile.ZipFile(out/"EclipseCourt-1.21.11.zip","x",zipfile.ZIP_DEFLATED) as z:
        for f in sorted(bundle.rglob("*")):
            if f.is_file():
                z.write(f,f.relative_to(bundle))
    subprocess.run([sys.executable,base/"arena.py",out/"EclipseCourt-Arena.zip"],check=True)
