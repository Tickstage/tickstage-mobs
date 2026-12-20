import argparse
import hashlib
import json
import shutil
import subprocess
import tempfile
import xml.etree.ElementTree as ET
from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

root = Path(__file__).resolve().parents[1]
target = root / "target"
dest = target / "beta-rc"
parser = argparse.ArgumentParser()
parser.add_argument("--offline", action="store_true")
args = parser.parse_args()
target.mkdir(exist_ok=True)


def check(valid, message):
    if not valid:
        raise ValueError(message)


def build(work):
    for directory in ("src", "examples", "sdk", "studio"):
        shutil.copytree(root / directory, work / directory, ignore=shutil.ignore_patterns("node_modules", ".DS_Store"))
    shutil.copyfile(root / "pom.xml", work / "pom.xml")
    eclipse = work / "content/eclipse/mobs.yml"
    eclipse.parent.mkdir(parents=True)
    shutil.copyfile(root / "content/eclipse/mobs.yml", eclipse)
    version = ET.parse(work / "pom.xml").findtext("{*}version")
    sdk = work / "sdk"
    package = json.loads((sdk / "package.json").read_bytes())
    lock = json.loads((sdk / "package-lock.json").read_bytes())
    check(version == package["version"] == lock["version"] == lock["packages"][""]["version"], "SDK version mismatch")
    mvn = shutil.which("mvn")
    check(mvn, "Maven required")
    subprocess.run([mvn, "-B", "-ntp", *(["-o"] if args.offline else []), "package"], cwd=work, check=True)
    subprocess.run(["node", "--test", "index.test.ts"], cwd=sdk, check=True)
    subprocess.run(["node", "studio/build.mjs"], cwd=work, check=True)
    out = work / "dist"
    out.mkdir()
    jar = out / "TickstageMobs.jar"
    shutil.copyfile(work / "target" / jar.name, jar)
    with ZipFile(jar) as z:
        check(z.testzip() is None and "dev/tickstage/mobs/MobsPlugin.class" in z.namelist(), "Invalid Mobs jar")
        check("version: " + version in z.read("plugin.yml").decode().splitlines(), "Plugin version mismatch")
        check(z.read("mobs.yml") == (work / "src/main/resources/mobs.yml").read_bytes(), "Default catalog mismatch")
    studio = out / "Mobs-Studio.html"
    shutil.copyfile(work / "target" / studio.name, studio)
    html = studio.read_text(encoding="utf-8")
    check(version in html and "function mobsYaml" in html and "/*COMPONENTS*/" not in html, "Studio build failed")
    for name, source in [("Warden", work / "examples/warden/mobs/warden.yml"), ("Eclipse", eclipse)]:
        archive = out / f"TickstageMobs-{name}.zip"
        entry = f"plugins/TickstageMobs/mobs/{name.lower()}.yml"
        with ZipFile(archive, "w", ZIP_DEFLATED) as z:
            z.write(source, entry)
        with ZipFile(archive) as z:
            check(z.namelist() == [entry] and z.read(entry) == source.read_bytes(), name)
    archive = out / "TickstageMobs-SDK.zip"
    with ZipFile(archive, "w", ZIP_DEFLATED) as z:
        for source in sorted(sdk.glob("*.ts")) + [sdk / "package.json", sdk / "package-lock.json",
                                                   root / "LICENSE-MIT", root / "LICENSE-APACHE", root / "NOTICE"]:
            z.write(source, "mobs-sdk/" + source.name)
    with ZipFile(archive) as z:
        check(all(f.startswith("mobs-sdk/") for f in z.namelist()), "Invalid SDK layout")
        z.extractall(work / "offline")
    subprocess.run(["node", "--input-type=module", "-e",
                    'import {mobsYaml} from "./mobs-sdk/index.ts"; if (!mobsYaml({mobs:{a:{entity:"HUSK"}}}).includes("HUSK")) process.exit(1)'],
                   cwd=work / "offline", check=True)
    return out


with tempfile.TemporaryDirectory(dir=target) as folder:
    stage = Path(folder)
    artifacts = build(stage)
    if dest.exists():
        dest.rename(stage / "previous")
    try:
        artifacts.rename(dest)
    except OSError:
        if (stage / "previous").exists():
            (stage / "previous").rename(dest)
        raise
    for artifact in sorted(dest.iterdir()):
        print(hashlib.sha256(artifact.read_bytes()).hexdigest(), artifact)
