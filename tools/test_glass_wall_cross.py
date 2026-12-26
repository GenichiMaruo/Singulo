"""十字のガラス塀の表裏を、4本の腕を合成した外形と照らし合わせる。"""
from functools import lru_cache
from itertools import product
import json
from pathlib import Path
import unittest

MODELS = Path(__file__).resolve().parents[1] / 'src/generated/resources/assets/singulo/models/block'
WALLS = ('white_glass_panel_wall', 'black_reinforced_glass_wall', 'collapsar_reinforced_glass_wall',
         'android_barrier_glass_wall', 'android_gate_glass_wall')
NORMALS = {'west': (0, -1), 'east': (0, 1), 'down': (1, -1), 'up': (1, 1), 'north': (2, -1), 'south': (2, 1)}


def shell(heights):
    """半透明の壁の外周には1ドットにつき表と裏が1面ずつ必要。"""
    n, e, s, w = heights
    blocks = {(x, y, z) for x, y, z in product(range(16), repeat=3)
              if (5 <= x < 11 and y < (n if z < 8 else s)) or (5 <= z < 11 and y < (w if x < 8 else e))}
    exposed = set()
    for cell in blocks:
        for axis, sign in NORMALS.values():
            neighbor = list(cell)
            neighbor[axis] += sign
            if tuple(neighbor) not in blocks:
                edge = neighbor if sign > 0 else cell
                exposed.update((axis, normal, *edge) for normal in (-1, 1))
    return exposed


@lru_cache(maxsize=None)
def arm_faces(model, turns, half):
    """北向きの面を回転する。左右別々の高さが必要なら回転前に片側だけ選ぶ。"""
    faces = []
    for part in json.loads((MODELS / f'{model}.json').read_text())['elements']:
        low, high = part['from'], part['to']
        if low[0] < 8 < high[0]:
            raise AssertionError(f'{model} crosses the split at x=8')
        if half and (low[0] + high[0] - 16) * half < 0:
            continue
        for side in part['faces']:
            axis, sign = NORMALS[side]
            coords = [range(a, b) for a, b in zip(low, high)]
            coords[axis] = [(high if sign > 0 else low)[axis]]
            for x, y, z in product(*coords):
                a, normal = axis, sign
                for _ in range(turns):
                    # 面の座標は X = 16-Z、幅1の区間の始点は X = 15-Z。
                    x, z = (16 if a == 2 else 15) - z, x
                    if a == 2:
                        normal = -normal
                    a = 2 - a
                faces.append((a, normal, x, y, z))
    return faces


def cross_faces(wall, heights, caps):
    # 板ガラスの下での軸選択はGameTestで、使用する面の組み合わせはここで検証する。
    n, e, s, w = heights
    span = 1 if min(e, w) > min(n, s) else 0
    for i, h in enumerate(heights):
        part = 'xspan' if i % 2 == span else 'xbranch'
        cap = '_cap' if caps & (1 << i) else ''
        left, right = heights[i - 1], heights[(i + 1) % 4]
        for other, half in ([(left, -1), (right, 1)] if left != right else [(right, 0)]):
            name = f"{wall}_{part}_{'tall' if h == 16 else 'low'}_{'tall' if other == 16 else 'low'}{cap}"
            yield from arm_faces(name, i, half)


class GlassWallCrossTests(unittest.TestCase):
    def test_cross_has_no_missing_duplicate_or_internal_faces(self):
        for heights in product((14, 16), repeat=4):
            n, e, s, w = heights
            # 高い腕があって向かい合う高い対がない場合は、バニラの判定で柱が立つ。
            if max(heights) == 16 and max(min(n, s), min(e, w)) < 16:
                continue
            expected = shell(heights)
            for wall, caps in product(WALLS, range(16)):
                with self.subTest(wall=wall, heights=heights, caps=caps):
                    actual = list(cross_faces(wall, heights, caps))
                    self.assertEqual(len(actual), len(expected))
                    self.assertEqual(set(actual), expected)
