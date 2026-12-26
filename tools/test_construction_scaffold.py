"""仮設足場の上縁が、外周を隙間も重なりもなく覆うことを検査する。"""
from collections import Counter
import itertools
import json
from pathlib import Path
import unittest

ASSETS = Path(__file__).resolve().parents[1] / 'src/generated/resources/assets/singulo'


class ConstructionScaffoldTests(unittest.TestCase):
    def test_rim_covers_exposed_border_exactly_once(self):
        state = json.loads((ASSETS / 'blockstates/construction_scaffold.json').read_text())
        for mask in itertools.product(('false', 'true'), repeat=4):
            adjacent = dict(zip(('north', 'east', 'south', 'west'), mask))
            with self.subTest(**adjacent):
                actual = Counter()
                for entry in state['multipart']:
                    if not entry.get('when', {}).items() <= adjacent.items():
                        continue
                    apply = entry['apply']
                    model = apply['model'].split(':')[1]
                    data = json.loads((ASSETS / f'models/{model}.json').read_text())
                    for part in data['elements']:
                        if 'up' not in part['faces'] or part['to'][1] != 16:
                            continue
                        for x, z in itertools.product(*(range(part['from'][i], part['to'][i]) for i in (0, 2))):
                            for _ in range(apply.get('y', 0) // 90):
                                x, z = 15 - z, x
                            actual[x, z] += 1
                expected = Counter((x, z) for x, z in itertools.product(range(16), repeat=2)
                                   if (z == 0 and adjacent['north'] == 'false')
                                   or (x == 15 and adjacent['east'] == 'false')
                                   or (z == 15 and adjacent['south'] == 'false')
                                   or (x == 0 and adjacent['west'] == 'false'))
                self.assertEqual(actual, expected)
