from pathlib import Path
from zipfile import ZIP_DEFLATED, ZipFile

root = Path(__file__).resolve().parents[1]
target = root / "target"
target.mkdir(exist_ok=True)
output = target / "TickstageMobs-Warden.zip"
with ZipFile(output, "w", compression=ZIP_DEFLATED) as archive:
    archive.write(root / "examples/warden/mobs/warden.yml", "plugins/TickstageMobs/mobs/warden.yml")
print(output)
