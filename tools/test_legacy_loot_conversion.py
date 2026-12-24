"""Keep the legacy expedition workaround out of authored raid rewards."""
import unittest
from pathlib import Path
from legacy_data import convert


class LegacyLootConversionTest(unittest.TestCase):
    def test_sand_and_sandstone_tags_keep_their_own_names(self):
        path = Path('data/singulo/mass_values/default.json')
        for modern, legacy in {'c:sands': 'forge:sand', 'c:sands/red': 'forge:sand/red', 'c:sandstone/blocks': 'forge:sandstone',
                               '#c:sandstone/blocks': '#forge:sandstone', 'forge:sandstone': 'forge:sandstone'}.items():
            with self.subTest(tag=modern):
                self.assertEqual(convert(path, {'tag': modern})[1], {'tag': legacy})

    def test_stellar_raid_keeps_one_chance_with_a_variable_size_stack(self):
        count = {'type': 'minecraft:uniform', 'min': 1, 'max': 3}
        loot = {'pools': [{'rolls': 1, 'conditions': [
            {'condition': 'minecraft:random_chance', 'chance': 0.35}
        ], 'entries': [{'type': 'minecraft:item', 'name': 'singulo:stardust',
                       'functions': [{'function': 'minecraft:set_count', 'count': count}]}]}]}
        path, actual = convert(Path('data/singulo/loot_table/raid/stellar.json'), loot)
        self.assertEqual(path, Path('data/singulo/loot_tables/raid/stellar.json'))
        self.assertEqual(actual, loot)

    def test_expedition_keeps_the_legacy_unstackable_item_workaround(self):
        rewards = {'pools': [{'rolls': 1, 'entries': [
            {'type': 'minecraft:item', 'name': 'singulo:crystal_memory',
             'functions': [{'function': 'minecraft:set_count', 'count': 3}]}
        ]}]}
        _, actual = convert(Path('data/singulo/loot_table/ruins/orbital_drop_pod.json'), rewards)
        self.assertEqual(actual['pools'][0]['rolls'], 3)
        self.assertEqual(actual['pools'][0]['entries'][0]['functions'], [])
