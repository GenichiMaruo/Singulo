"""Verify the first workshop shopping list from generated, pre-electric recipes."""
import json
import math
import unittest
from pathlib import Path

from balance_audit import Bill, Model


DATA = Path(__file__).resolve().parents[1] / 'src/generated/resources/data/singulo'


def starter_bill(ceramic_recipe):
    # Use the audit's parser and integer stock ledger without a vanilla JAR.
    # Stop at ingots and one blast furnace, which is reused in the kiln recipe.
    model = Model.__new__(Model)
    model.routes = {}
    model.tags = {
        'singulo:ceramic_flux': json.loads((DATA / 'tags/items/ceramic_flux.json').read_bytes())['values'],
    }
    for recipe in (
        'crafting/thermoelectric_generator', 'crafting/kiln', 'crafting/copper_wire',
        'crafting/basic_frame', 'crafting/basic_circuit', 'crafting/thermocouple_module',
        'crafting/steel_blend', 'blasting/steel_ingot',
        'smelting/white_ceramic_composite', f'crafting/{ceramic_recipe}',
    ):
        row = model.parse(json.loads((DATA / 'recipes' / f'{recipe}.json').read_bytes()), recipe)
        model.routes[row['output']] = row

    bill = Bill(model, integer=True)
    bill.need('singulo:thermoelectric_generator', 1)
    bill.need('singulo:kiln', 1)
    bill.need('singulo:copper_wire', 8)
    return bill


class StarterProgressionTests(unittest.TestCase):
    def test_first_generator_kiln_and_batch_of_wire(self):
        for recipe, abrasive in (('unfired_ceramic_from_flint', 'flint'), ('unfired_ceramic', 'quartz')):
            with self.subTest(recipe=recipe):
                bill = starter_bill(recipe)
                self.assertDictEqual(dict(bill.raw), {
                    'minecraft:iron_ingot': 16,
                    'minecraft:copper_ingot': 13,
                    'minecraft:redstone': 8,
                    'minecraft:coal': 16,
                    'minecraft:blast_furnace': 1,
                    'minecraft:clay_ball': 18,
                    'minecraft:sand': 9,
                    'minecraft:bone_meal': 9,
                    f'minecraft:{abrasive}': 9,
                })
                self.assertEqual(bill.operations['crafting/copper_wire'], 1)
                self.assertEqual(bill.operations['blasting/steel_ingot'], 8)
                self.assertEqual(bill.operations['smelting/white_ceramic_composite'], 17)
                self.assertEqual(bill.operations[f'crafting/{recipe}'], 9)
                self.assertEqual(+bill.stock, {'singulo:unfired_ceramic': 1})
                # Furnace and blast furnace burn separate fuel stacks. Coal for steel is additional.
                self.assertEqual(math.ceil(bill.work['minecraft:smelting'] / 1600), 3)
                self.assertEqual(math.ceil(bill.work['minecraft:blasting'] / 800), 1)


if __name__ == '__main__':
    unittest.main()
