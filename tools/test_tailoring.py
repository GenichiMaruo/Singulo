"""アンドロイド仕立て台で作る物が、Java 側の装飾の一覧と同じかを確かめる。"""
import itertools
import math
import re
import unittest
from pathlib import Path

import android_outfits
import attire_tables
from ids import MOD
from recipes import RECIPES
from tailoring_content import STATION

ROOT = Path(__file__).resolve().parent.parent


class TailoringTests(unittest.TestCase):
    def test_every_accessory_but_the_fired_teacup_is_tailored(self):
        items = (ROOT / 'src/main/java/io/github/genichimaruo/singulo/registry/SinguloItems.java').read_text(encoding='utf-8')
        accessories = set(re.findall(r'"(\w+)",\s*registryId -> new [\w.]*AndroidAccessoryItem\(', items))
        self.assertGreater(len(accessories), 70)
        tailored = {MOD[name][0] for name, r in RECIPES.items() if r['station'] == STATION}
        self.assertEqual(tailored, accessories - {'android_teacup'})

    def test_layouts_are_distinct(self):
        layouts = {}
        for name, r in RECIPES.items():
            if r['station'] != STATION:
                continue
            rows, key = r['shape']
            layout = tuple(tuple(key.get(ch) for ch in row.ljust(3)) for row in rows)
            self.assertNotIn(layout, layouts, name)
            layouts[layout] = name

    def test_dye_drips_join_at_the_top_edge(self):
        top = attire_tables.face('rgb_dye_station', 'top').load()
        edge = {'front': lambda u: (u, 15), 'left': lambda u: (0, u), 'right': lambda u: (15, 15 - u), 'back': lambda u: (15 - u, 0)}
        for side, at in edge.items():
            face = attire_tables.face('rgb_dye_station', side).load()
            drips = [u for u in range(16) if max(face[u, 1][:3]) - min(face[u, 1][:3]) > 60]
            self.assertEqual(len(drips), 2 * len(attire_tables.DRIPS[side]), side)
            for u in drips:
                self.assertEqual(top[at(u)], face[u, 1], (side, u))

    def test_legs_stay_apart(self):
        """脚の服の内側が厚いと、左右の脚の間の隙間がなくなり、1つの筒に見える。"""
        checked = 0
        for make in android_outfits.OUTFITS:
            outfit = make()
            for p in outfit.pieces:
                if p.part[:-2] not in ('leg', 'shin'):
                    continue
                left = p.part.endswith('_l')
                low, high = p.pivot[0] + p.at[0] - p.grow[0], p.pivot[0] + p.at[0] + p.size[0] + p.grow[0]
                inner = -low + max(0, p.flare[0]) if left else high + max(0, p.flare[1])
                self.assertLessEqual(inner, 1.55, (outfit.style, p.part, p.at))
                checked += 1
        self.assertGreater(checked, 40)

    def test_overlapping_faces_do_not_share_a_plane(self):
        """重なる面が同じ平面にあると、ちらつく。ひじ・ひざは曲げても左右の面の平面が変わらないので、上下の箱どうしも比べる。"""
        def box(at, size, grow):
            return [(at[i] - grow[i], at[i] + size[i] + grow[i]) for i in range(3)]

        def bent(point, angle, height):
            """先の部位の点（y, z）を、根元の部位の中の点に直す。"""
            y, z = point
            return y * math.cos(angle) - z * math.sin(angle) + height, y * math.sin(angle) + z * math.cos(angle)

        checked = 0
        for make in android_outfits.OUTFITS:
            outfit, parts = make(), {}
            for part, shape in android_outfits.BODY.items():
                if not (part.startswith('shin') and 'shins' in outfit.hide):
                    parts.setdefault(part, []).append((box(*shape), (0, 0, 0, 0)))
            for p in outfit.pieces:
                if not any(p.rot) and not any(p.pivot):
                    parts.setdefault(p.part if p.part in android_outfits.BODY else p.part.split('_')[0], []).append((box(p.at, p.size, p.grow), p.flare))
            sloped = lambda flare, axis, end: axis != 1 and flare[(0 if axis == 0 else 2) + end]
            for part, boxes in parts.items():                              # 同じ部位の中
                for (a, fa), (b, fb) in itertools.combinations(boxes, 2):
                    for axis, end in itertools.product(range(3), range(2)):
                        over = [min(a[i][1], b[i][1]) - max(a[i][0], b[i][0]) for i in range(3) if i != axis]
                        if min(over) > 0.02 and not sloped(fa, axis, end) and not sloped(fb, axis, end):
                            self.assertGreater(abs(a[axis][end] - b[axis][end]), 0.015, (outfit.style, part, axis, a, b))
                            checked += 1
            for tip, (base, height) in android_outfits.JOINT.items():       # ひじ・ひざをはさむ箱
                for (a, fa), (b, fb), angle in itertools.product(parts[tip], parts[base], (0.4, 1.0, 1.7, 2.2)):
                    points = [bent((a[1][0] + (a[1][1] - a[1][0]) * i / 8, a[2][0] + (a[2][1] - a[2][0]) * j / 8),
                                   angle if 'shin' in tip else -angle, height) for i in range(9) for j in range(9)]
                    if not any(b[1][0] < y < b[1][1] and b[2][0] < z < b[2][1] for y, z in points):
                        continue
                    for end in range(2):
                        if not sloped(fa, 0, end) and not sloped(fb, 0, end):
                            self.assertGreater(abs(a[0][end] - b[0][end]), 0.015, (outfit.style, tip, angle, a, b))
                            checked += 1
        self.assertGreater(checked, 500)

    def test_only_the_eyes_move(self):
        for iid in attire_tables.TABLES:
            sheet, meta = attire_tables.gaze(iid)
            still, px, frames = attire_tables.face(iid, 'front').load(), sheet.load(), sheet.height // 16
            self.assertEqual({f['index'] for f in meta['animation']['frames']}, set(range(frames)), iid)
            eye, visor = still[4, 6], still[2, 4]
            for n in range(frames):
                for y in range(16):
                    for x in range(16):
                        now = px[x, 16 * n + y]
                        if n == 0:
                            self.assertEqual(now, still[x, y], (iid, x, y))
                        elif now != still[x, y]:                # 変わるのは目だけ。口・染料の垂れ・バイザーの外には触れない
                            self.assertTrue(4 <= y <= 8 and (3 <= x <= 6 or 9 <= x <= 12), (iid, n, x, y))
                            self.assertIn(now, (eye, visor, (255, 255, 255, 255)), (iid, n, x, y))
        loops = [sum(time for _, time in attire_tables.GAZE[iid]) for iid in attire_tables.TABLES]
        self.assertNotEqual(*loops)


if __name__ == '__main__':
    unittest.main()
