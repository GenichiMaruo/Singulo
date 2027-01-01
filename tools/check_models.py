"""生成したモデルを確かめる。

1. 装置・ケーブルのブロックモデルの要素が1マス（0〜16）に収まっているか（恩恵の模様の重ね絵は除く。アンドロイド用ガラスの縁は、
   厚さのない面を外へ EDGE_OFFSET までずらしてよい）
2. 同じ向きの面が同じ平面で重なっていないか（重なるとちらつく）。回転のある要素どうしは、回転が同じものだけ比べる
3. ケーブル・液体パイプ・誘引ビーコンの UV の長さが、面の寸法と一致するか
4. 染色可能な装飾とスポーンエッグのアイテム定義に色が指定されているか

使い方: uv run --no-project --python 3.12 tools/check_models.py
"""
import json
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / 'src' / 'generated' / 'resources' / 'assets' / 'singulo' / 'models'
EPS = 1e-6
# アンドロイド用ガラスの縁（厚さのない面）を、ちらつかないように1マスの外へずらしてよい幅
EDGE_OFFSET = 0.02
CABLES = ('copper_wire', 'superconducting_cable', 'topological_wire', 'horizon_bus', 'sky_panel_cable', 'video_cable')
# 液体パイプ（継ぎ手のつばは12ドットまで。tools/logistics_content.py）
PIPES = ('fluid_pipe', 'vacuum_jacketed_pipe', 'superfluid_conduit', 'horizon_duct')

# 面 → (固定する軸, 値は from/to のどちら, 面の2つの軸)
FACES = {'north': (2, 0, (0, 1)), 'south': (2, 1, (0, 1)), 'west': (0, 0, (1, 2)), 'east': (0, 1, (1, 2)),
         'down': (1, 0, (0, 2)), 'up': (1, 1, (0, 2))}


def faces_of(e):
    f, t = e['from'], e['to']
    rotation = json.dumps(e['rotation'], sort_keys=True) if e.get('rotation') is not None else None
    for name in e.get('faces', {}):
        axis, side, (a, b) = FACES[name]
        plane = (f if side == 0 else t)[axis]
        rect = (min(f[a], t[a]), min(f[b], t[b]), max(f[a], t[a]), max(f[b], t[b]))
        if rect[2] - rect[0] < EPS or rect[3] - rect[1] < EPS:
            continue
        yield name, plane, rect, rotation


def edge_overlay_ok(e):
    """ガラスの縁: 厚さのない面で、はみ出しはその面の軸だけ、EDGE_OFFSET 以内か。"""
    f, t = e['from'], e['to']
    flat = [k for k in range(3) if abs(t[k] - f[k]) < EPS]
    if len(flat) != 1:
        return False
    for k in range(3):
        lo, hi = min(f[k], t[k]), max(f[k], t[k])
        margin = EDGE_OFFSET if k == flat[0] else 0
        if lo < -margin - EPS or hi > 16 + margin + EPS:
            return False
    return True


def overlap(r1, r2):
    return min(r1[2], r2[2]) - max(r1[0], r2[0]) > EPS and min(r1[3], r2[3]) - max(r1[1], r2[1]) > EPS


def check_lure_beacon_textures(model_root):
    """The same generated beacon models are used by the standard and HD packs."""
    models = ('block/lure_beacon', 'block/lure_beacon_on', 'block/lure_beacon_core',
              *(f'block/lure_beacon_core_{tier}' for tier in range(2, 6)), 'item/lure_beacon')
    textures = set()
    for name in models:
        model = json.loads((model_root / f'{name}.json').read_text(encoding='utf-8'))
        for value in model.get('textures', {}).values():
            if value.startswith('singulo:block/lure_beacon_'):
                textures.add(value.removeprefix('singulo:'))
    pack_roots = {
        'standard': model_root.parent,
        'HD': model_root.parents[2] / 'resourcepacks' / 'singulo_hd' / 'assets' / 'singulo',
    }
    return [f'誘引ビーコン: {quality} のテクスチャがない textures/{path}.png'
            for quality, root in pack_roots.items()
            for path in sorted(textures)
            if not (root / 'textures' / f'{path}.png').is_file()]


def check_item_colors(model_root):
    """染色できる装飾とスポーンエッグには、26.1 のアイテム定義にも色が要る。"""
    items = model_root.parent / 'items'
    tag = Path(__file__).resolve().parents[1] / 'src/main/resources/data/minecraft/tags/item/dyeable.json'
    problems = []
    for key in json.loads(tag.read_text(encoding='utf-8'))['values']:
        if not key.startswith('singulo:android_'):
            continue
        path = items / (key.removeprefix('singulo:') + '.json')
        model = json.loads(path.read_text(encoding='utf-8'))['model']
        # 傘などは表示場所ごとにモデルが変わる。
        variants = [model]
        if model.get('type') == 'minecraft:select':
            variants = [model['fallback'], *(case['model'] for case in model['cases'])]
        if any(v.get('tints') != [{'type': 'singulo:dynamic', 'kind': 'accessory'}] for v in variants):
            problems.append(f'{key}: アイテムに装飾の染色が反映されない')
    for path in sorted((model_root / 'item').glob('*_spawn_egg.json')):
        name = 'singulo:item/' + path.stem
        model = json.loads((items / path.name).read_text(encoding='utf-8'))['model']
        layers = json.loads(path.read_text(encoding='utf-8')).get('textures')
        if model != {'type': 'minecraft:model', 'model': name} or layers != {'layer0': name}:
            problems.append(f'{path.stem}: スポーンエッグが自分の絵を使っていない')
    return problems


def overlapping_faces(elements):
    """向きと回転で分け、平面の位置は丸めず許容差の内側か判定する。"""
    groups = {}
    hits = []
    for j, element in enumerate(elements):
        for order, (name, plane, rect, rotation) in enumerate(faces_of(element)):
            previous = groups.setdefault((name, rotation), [])
            for i, face_order, other_plane, other_rect in previous:
                if abs(plane - other_plane) < EPS and overlap(rect, other_rect):
                    hits.append((i, face_order, j, name, other_plane))
            previous.append((j, order, plane, rect))
    # 診断の並びは元の要素と面の順を保つ。
    for i, _, j, name, plane in sorted(hits):
        yield i, j, name, plane


def main():
    problems = check_lure_beacon_textures(ROOT)
    problems.extend(check_item_colors(ROOT))
    paths = sorted(ROOT.rglob('*.json'))
    if not paths:
        sys.exit(f'生成したモデルが見つかりません。tools/gen_data.py を実行してください（{ROOT}）')
    for path in paths:
        model = json.loads(path.read_text(encoding='utf-8'))
        els = model.get('elements')
        if not els:
            continue
        rel = path.relative_to(ROOT).as_posix()
        if rel.startswith('block/') and 'boost_overlay' not in rel:
            for e in els:
                if '_glass_edge_' in rel and edge_overlay_ok(e):
                    continue
                if min(e['from'] + e['to']) < -EPS or max(e['from'] + e['to']) > 16 + EPS:
                    problems.append(f'{rel}: 1マスからはみ出している {e["from"]} → {e["to"]}')
        pipe = any(rel.startswith(f'block/{c}') or rel == f'item/{c}.json' for c in PIPES)
        if pipe:
            # パイプ: 座標は整数、断面（継ぎ手のつばを含む）は12ドットまで
            for e in els:
                for v in e['from'] + e['to']:
                    if abs(v - round(v)) > EPS:
                        problems.append(f'{rel}: 整数でない座標 {e["from"]} → {e["to"]}')
                        break
                f, t = e['from'], e['to']
                long = max(range(3), key=lambda k: t[k] - f[k]) if rel.startswith('item/') else None
                for k in range(3):
                    if k != long and t[k] - f[k] > 12 + EPS:
                        problems.append(f'{rel}: 幅が12ドットを超える {f} → {t}')
        if any(rel.startswith(f'block/{c}') or rel == f'item/{c}.json' for c in CABLES):
            # ケーブル: 座標は整数（1ドットの幅は1ドットだけ）、断面の幅は8ドットまで
            for e in els:
                for v in e['from'] + e['to']:
                    if abs(v - round(v)) > EPS:
                        problems.append(f'{rel}: 整数でない座標 {e["from"]} → {e["to"]}')
                        break
            for e in els:
                f, t = e['from'], e['to']
                long = max(range(3), key=lambda k: t[k] - f[k]) if rel.startswith('item/') else None
                for k in range(3):
                    if k != long and t[k] - f[k] > 8 + EPS and 'core' not in rel:
                        problems.append(f'{rel}: 幅が8ドットを超える {f} → {t}')
        beacon = rel.startswith('block/lure_beacon')
        if beacon or pipe or any(rel.startswith(f'block/{c}') or rel == f'item/{c}.json' for c in CABLES):
            # 1ドットを1ドットのまま貼っているか（UV の大きさ＝面の大きさ。90°・270°回すときは縦横を入れ替える）
            for e in els:
                for name, spec in e.get('faces', {}).items():
                    _, _, (a, b) = FACES[name]
                    if name in ('east', 'west'):
                        a, b = b, a  # UV の横は z、縦は y
                    size = (abs(e['to'][a] - e['from'][a]), abs(e['to'][b] - e['from'][b]))
                    uv = spec.get('uv')
                    if uv is None:
                        continue
                    uvs = (abs(uv[2] - uv[0]), abs(uv[3] - uv[1]))
                    if spec.get('rotation', 0) in (90, 270):
                        uvs = (uvs[1], uvs[0])
                    if not beacon:
                        # ケーブルとパイプは面の縦横のどちらに長手を割り当ててもよい。
                        uvs, size = sorted(uvs), sorted(size)
                    if any(abs(actual - expected) > EPS for actual, expected in zip(uvs, size)):
                        problems.append(f'{rel}: {name} 面のテクスチャが引き伸ばされている（面 {size}、UV {uvs}）')
        for i, j, name, plane in overlapping_faces(els):
            problems.append(f'{rel}: 要素{i}と要素{j}の {name} 面が重なる（平面 {plane}）')
    for p in problems:
        print('x', p)
    print(f'確認したモデルの問題: {len(problems)} 件')
    sys.exit(1 if problems else 0)


if __name__ == '__main__':
    main()
