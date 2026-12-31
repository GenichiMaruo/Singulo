"""アンドロイド仕立て台で作る物が、Java 側の装飾の一覧と同じかを確かめる。"""
import re
import unittest
from pathlib import Path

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


if __name__ == '__main__':
    unittest.main()
