"""Cross-check player instructions and the optional, manual-only RC test pack."""

import json
from pathlib import Path
import unittest

from ids import MOD
from vanilla_catalog import ITEM_NAMES
from rc_power_balance import REACTOR, first_harvest_pellet
from test_rc_progression import starter_bill

ROOT = Path(__file__).resolve().parents[1]
LANG = ROOT / 'src/generated/resources/assets/singulo/lang'
PACK = ROOT / 'tools/review/rc1-pack'
FUNCTIONS = PACK / 'data/singulo_check/function'


class RcHandbookTest(unittest.TestCase):
    def test_every_registered_catalog_item_has_a_description(self):
        for path in LANG.glob('*.json'):
            catalog = json.loads(path.read_bytes())
            missing = [iid for iid, _, kind in MOD.values() if kind not in ('structure', 'fluid')
                       and not catalog.get('desc.singulo.' + iid, '').strip()]
            self.assertEqual(missing, [], path.name)

    def test_harvest_mode_and_power_mode_are_distinguished(self):
        self.assertEqual(first_harvest_pellet(), 3288)
        mass = REACTOR['HARVEST_CEILING'] - REACTOR['PELLET_MASS'] * REACTOR['GROWTH_FRACTION']
        for path in LANG.glob('*.json'):
            catalog = json.loads(path.read_bytes())
            guide = catalog['guide.singulo.factory_expansion.limits.body']
            self.assertIn(f'{mass:g}', guide)
            self.assertIn('28.6 MFE/t', guide)

    def test_exploration_advancement_uses_the_right_compass(self):
        path = ROOT / 'src/generated/resources/data/singulo/advancement/compass.json'
        advancement = json.loads(path.read_bytes())
        self.assertEqual(advancement['display']['icon']['id'], 'singulo:explorer_compass')
        criterion, = advancement['criteria'].values()
        self.assertEqual(criterion['conditions']['items'], [{'items': 'singulo:explorer_compass'}])

    def test_test_pack_only_gives_existing_items_on_demand(self):
        pack = json.loads((PACK / 'pack.mcmeta').read_bytes())['pack']
        self.assertEqual((pack['min_format'], pack['max_format']), (101, [101, 1]))
        files = {PACK / 'pack.mcmeta'} | {FUNCTIONS / f'{name}.mcfunction'
                                        for name in ('starter', 'thermal', 'camera', 'genesis')}
        self.assertEqual({p for p in PACK.rglob('*') if p.is_file()}, files)
        items = set(ITEM_NAMES) | {'singulo:' + iid for iid, _, kind in MOD.values()
                                   if kind not in ('structure', 'fluid')}
        for path in FUNCTIONS.glob('*.mcfunction'):
            amounts = {}
            for line in path.read_text(encoding='utf-8').splitlines():
                if line.startswith('#') or not line:
                    continue
                self.assertRegex(line, r'^give @s [a-z_]+:[a-z0-9_]+( [1-9][0-9]?)?$')
                _, _, iid, *count = line.split()
                self.assertIn(iid, items)
                self.assertNotIn(iid, amounts)
                amounts[iid] = int(count[0]) if count else 1
            if path.stem == 'starter':
                expected = dict(starter_bill('unfired_ceramic_from_flint').raw)
                expected['minecraft:coal'] += 4
                for iid, n in expected.items():
                    self.assertEqual(amounts[iid], n, iid)


if __name__ == '__main__':
    unittest.main()
