"""Only original item assets for the disposable development profile."""
import json
from pathlib import Path
import re
import sys
import struct


def materials(manifest):
    rows = re.findall(r'^ +([A-Z0-9_]+)\("([a-z0-9_]+)", ([1-5]), Rarity\.(COMMON|RARE|EPIC)\)[,;]$',
                      manifest.read_text(encoding='utf-8'), re.M)
    ids = {row[1] for row in rows}
    if not rows or len(rows) != len(ids) or any(symbol != key.upper() for symbol, key, _, _ in rows):
        raise ValueError('Missing, duplicated or mismatched development IDs')
    return ids


def stage(root, manifest, output, supplement):
    source = root / 'assets/singulo'
    scythe = 'android_memory_scythe'
    ids = materials(manifest)
    files = {}
    for key in sorted(ids):
        model = Path(f'models/item/{key}.json')
        texture = Path(f'textures/item/{key}.png')
        if key == scythe and ((source / model).exists() or (source / texture).exists()):
            raise ValueError('Review duplicate scythe assets before merging')
        origin = supplement if key == scythe else source
        files[model] = (origin / model).read_bytes()
        if key == 'dormant_singularity_seed':
            model_data = json.loads(files[model])
            bindings = {'particle': 'singulo:block/bh_grey', 's': 'singulo:block/bh_grey',
                        'r': 'singulo:block/bh_ring_dull'}
            if (model_data.get('parent') != 'minecraft:block/block' or model_data.get('textures') != bindings
                    or not model_data.get('elements') or 'overrides' in model_data):
                raise ValueError('Review dormant seed model')
            for element in model_data['elements']:
                for face in element['faces'].values():
                    if face['texture'] not in ('#s', '#r'):
                        raise ValueError('Unknown dormant seed face')
            for name in ('bh_grey', 'bh_ring_dull'):
                image = Path(f'textures/block/{name}.png')
                files[image] = (source / image).read_bytes()
                if not files[image].startswith(b'\x89PNG\r\n\x1a\n') or (source / image).with_suffix('.png.mcmeta').exists():
                    raise ValueError(f'Review dormant seed texture {name}')
            continue
        files[texture] = (origin / texture).read_bytes()
        expected = {'parent': 'minecraft:item/generated', 'textures': {'layer0': 'singulo:item/' + key}}
        if json.loads(files[model]) != expected or not files[texture].startswith(b'\x89PNG\r\n\x1a\n'):
            raise ValueError(f'Review the model and texture for {key}')
        width, height = struct.unpack('>II', files[texture][16:24])
        meta = texture.with_suffix('.png.mcmeta')
        if not width or height < width or height % width:
            raise ValueError(f'Unexpected frame size for {key}')
        if (origin / meta).exists():
            files[meta] = (origin / meta).read_bytes()
            ticks = 4 if key == 'degraded_anomaly_sample' else 2
            if json.loads(files[meta]) != {'animation': {'frametime': ticks, 'interpolate': False}}:
                raise ValueError(f'Review animation for {key}')
        elif height != width:
            raise ValueError(f'Missing animation for {key}')
    for locale in ('en_us', 'ja_jp', 'ko_kr', 'zh_cn', 'zh_tw'):
        path = Path(f'lang/{locale}.json')
        original = json.loads((source / path).read_bytes())
        if scythe in ids:
            name = 'item.singulo.' + scythe
            extra = json.loads((supplement / path).read_bytes())
            if extra.keys() != {name} or name in original:
                raise ValueError(f'Review scythe label in {locale}')
            original.update(extra)
        labels = {'item.singulo.' + key: original['item.singulo.' + key] for key in sorted(ids)}
        if not all(isinstance(label, str) and label.strip() for label in labels.values()):
            raise ValueError(f'Missing name in {locale}')
        files[path] = (json.dumps(labels, ensure_ascii=False, indent=2) + '\n').encode()
    for path, data in files.items():
        dest = output / 'assets/singulo' / path
        dest.parent.mkdir(parents=True, exist_ok=True)
        dest.write_bytes(data)


if __name__ == '__main__':
    stage(*map(Path, sys.argv[1:]))
