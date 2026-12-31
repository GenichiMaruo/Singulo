"""アンドロイド仕立て台で作る物が、Java 側の装飾の一覧と同じかを確かめる。"""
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
        accessories = set(re.findall(r'"(\w+)",\s*\(\) -> new [\w.]*AndroidAccessoryItem\(', items))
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
