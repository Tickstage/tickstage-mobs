from pathlib import Path
from ruamel.yaml import YAML
import argparse
import shutil

parser = argparse.ArgumentParser(description='将日蚀内容合并到新的输出目录，不写入原服')
parser.add_argument('plugins', type=Path)
parser.add_argument('out', type=Path)
args = parser.parse_args()
src = Path(__file__).resolve().parent / 'plugins'
if not src.exists():
    parser.error('请从解压后的日蚀发行包运行')
yaml = YAML()
yaml.preserve_quotes = True
base = args.plugins.resolve()
target = args.out.resolve()
if target.exists() or base == target or base in target.parents:
    parser.error('输出必须是原 plugins 目录之外的新目录')
def load(root, rel):
    path = root / rel
    if not path.is_file() or not path.resolve().is_relative_to(root):
        parser.error(f'缺少配置或路径越界 {path}')
    return yaml.load(path)
mobs = 'TickstageMobs/mobs.yml'
skill = 'TickstageSkill/config.yml'
pack = 'TickstageSkill/packs/eclipse'
if (base / pack).exists() or (base / 'EclipseCourt.jar').exists():
    parser.error('已存在日蚀内容，请先人工核对版本')
catalog = load(base, mobs)
new = load(src, mobs)
for section in ['mobs','lootTables']:
    current = catalog.setdefault(section,{})
    for key,value in new[section].items():
        if key in current:
            parser.error(f'重复的 {section}.{key}')
        current[key] = value
for f in (base/'TickstageMobs/mobs').glob('*'):
    if f.suffix.lower() in ('.yaml','.yml') and new['mobs'].keys() & load(base,f.relative_to(base))['mobs'].keys():
        parser.error(f'怪物编号冲突 {f}')
config = load(base,skill)
ids = config.setdefault('api-only-skills',[])
for skill_id in load(src,skill)['api-only-skills']:
    if skill_id not in ids:
        ids.append(skill_id)
target.mkdir(parents=True)
out = target/'plugins'
shutil.copytree(src,out)
yaml.dump(catalog, out/mobs)
yaml.dump(config, out/skill)
print(f'请审查 {out} 的差异，插件版本需配套。原目录保持不变。')
