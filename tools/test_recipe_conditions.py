import unittest
from unittest.mock import patch

import gen_data as gen


class RecipeConditionTests(unittest.TestCase):
    def test_optional_recipe_at_end_only_gates_its_own_output(self):
        optional = 'ガスタンクアップグレード'
        required_mod = gen.RECIPES[optional]['mod']
        order = [name for name in gen.ORDER if name != optional] + [optional]
        with patch.object(gen, 'ORDER', order):
            recipes, _ = gen.recipe_files(write=False)
        upgrade = recipes['precision_assembler/android_gas_tank_upgrade']
        self.assertEqual(upgrade['neoforge:conditions'], [{'type': 'neoforge:mod_loaded', 'modid': required_mod}])
        always_loaded = ['crafting/steel_plate_by_hand', 'kiln/steel_ingot', 'kiln/white_ceramic_composite']
        always_loaded.extend(key for key in recipes if '/restore_' in key)
        for key in always_loaded:
            with self.subTest(key=key):
                self.assertNotIn('neoforge:conditions', recipes[key])
