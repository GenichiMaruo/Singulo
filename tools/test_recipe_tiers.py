"""終盤の装置を、手軽な作業台や早すぎる段階で作れないことを確かめる。"""
import unittest

from recipes import CONTROLLER_PARTS, RECIPES


class RecipeTierTests(unittest.TestCase):
    # セルにためた電力を引き継ぐ専用レシピは、作業台でしか動かない。
    CARRIES_CONTENTS = {'SMESモジュール（セルから）'}

    def test_late_machines_need_a_machine_to_build(self):
        structural = {part for parts in CONTROLLER_PARTS.values() for part in parts}
        by_hand = [name for name, r in RECIPES.items()
                   if r['station'] == '作業台' and r['stage'] >= 3
                   and (name in structural or r['cat'] in ('machine', 'generator', 'storage', 'multiblock'))
                   and name not in self.CARRIES_CONTENTS]
        self.assertEqual(by_hand, [])

    def test_panels_and_their_receiver_share_a_stage(self):
        for name in ('パネル受電器', '低重力パネル', '高重力パネル', '無重力ブロック', '無重力コントロールボックス'):
            self.assertEqual(RECIPES[name]['stage'], 2, name)


if __name__ == '__main__':
    unittest.main()
