"""Create an isolated legacy client world for JEI transfer and capacity-slot review."""
import argparse
from pathlib import Path
import re
import shutil
import tomllib

parser = argparse.ArgumentParser(description=__doc__)
parser.add_argument('--loader', choices=('forge', 'neoforge'), default='forge')
args = parser.parse_args()
root = Path('build') / args.loader
source = root / 'gametest/world'
if not (source / 'level.dat').is_file():
    raise SystemExit('Run GameTests first to create the disposable world metadata')
review = root / 'jei-review'
world = review / 'saves/Review'
for path in (world, review / 'screenshots'):
    if path.exists(): shutil.rmtree(path)
world.mkdir(parents=True)
shutil.copy2(source / 'level.dat', world / 'level.dat')
if (source / 'serverconfig').is_dir():
    shutil.copytree(source / 'serverconfig', world / 'serverconfig')
# 実行中の設定ファイル再読み込みと競合しないように、検証用のコピーだけ起動前に変更する。
config = world / 'serverconfig/singulo-server.toml'
config.parent.mkdir(exist_ok=True)
settings = config.read_text(encoding='utf-8') if config.exists() else '[machines]\nstockUpgradeLimit = 1\n'
settings, count = re.subn(r'(?m)^([ \t]*stockUpgradeLimit[ \t]*=[ \t]*)[0-9_]+', r'\g<1>2147483647', settings)
if count != 1 or tomllib.loads(settings).get('machines', {}).get('stockUpgradeLimit') != 2147483647:
    raise SystemExit('Cannot set machines.stockUpgradeLimit in the JEI review world')
config.write_text(settings, encoding='utf-8')
(review / 'options.txt').write_text('lang:ja_jp\nguiScale:2\nmaxFps:30\nrenderDistance:2\nsimulationDistance:5\npauseOnLostFocus:false\nsoundCategory_music:0.0\nonboardAccessibility:false\n')
(review / 'config').mkdir(exist_ok=True)
(review / 'config/fml.toml').write_text('earlyWindowControl = false\n')
