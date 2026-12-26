"""Audit a normal Fabric jar against the isolated item-supply manifest (no Minecraft launch)."""
from io import BytesIO
import json
from pathlib import Path
import re
import sys
from zipfile import ZipFile

from stage_item_supply import materials


def check(jar, ids):
    root = 'io/github/genichimaruo/singulo/'
    owner = root + 'dev/ItemSupply'
    names = set(jar.namelist())
    if root + 'fabric/SinguloFabric.class' not in names or json.loads(jar.read('fabric.mod.json'))['id'] != 'singulo':
        raise ValueError('Expected a normal Singulo Fabric JAR')
    keys = {'item.singulo.' + key for key in ids}
    assets = {'assets/singulo/' + folder + key + suffix for key in ids for folder, suffix in (
        ('models/item/', '.json'), ('textures/item/', '.png'), ('textures/item/', '.png.mcmeta'))}
    item = re.compile(r'(?<![a-z0-9_./:-])singulo:(?:' + '|'.join(sorted(ids)) + r')(?![a-z0-9_./-])')
    leaks = set()

    def scan(archive, prefix):
        for entry in archive.infolist():
            name = entry.filename
            if name.startswith(owner) or name in assets or name.endswith('/stage_item_supply.py'):
                leaks.add(prefix + name)
            if name.endswith('.jar'):
                with ZipFile(BytesIO(archive.read(entry))) as nested:
                    scan(nested, prefix + name + '!')
            elif name.endswith('.class') or name == 'fabric.mod.json':
                data = archive.read(entry)
                if any(marker in data for marker in (owner.encode(), owner.replace('/', '.').encode(),
                                                     b'singulo-item-supply', b'singulo.dev.itemSupply')):
                    leaks.add(prefix + name)
            elif name.startswith('assets/') and '/lang/' in name and name.endswith('.json'):
                if keys.intersection(json.loads(archive.read(entry))):
                    leaks.add(prefix + name)
            elif name.startswith('data/') and name.endswith(('.json', '.mcfunction')):
                text = archive.read(entry).decode('utf-8')
                if name.endswith('.json'):
                    text = json.dumps(json.loads(text), ensure_ascii=False)
                if item.search(text):
                    leaks.add(prefix + name)

    scan(jar, '')
    if leaks:
        raise ValueError('Development supply leaked into normal content: ' + ', '.join(sorted(leaks)))


if __name__ == '__main__':
    manifest = Path(__file__).resolve().parents[1] / 'src/itemSupply/java/io/github/genichimaruo/singulo/dev/ItemSupply.java'
    ids = materials(manifest)
    with ZipFile(sys.argv[1]) as archive:
        check(archive, ids)
    print(f'No development supply assets, classes or data references for {len(ids)} IDs in {sys.argv[1]}')
