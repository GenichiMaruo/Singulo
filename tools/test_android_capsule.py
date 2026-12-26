"""カプセルを上下に組んだとき、中の素体がひと続きになることを確かめる。"""
import json
from pathlib import Path
import unittest

MODELS = Path(__file__).resolve().parents[1] / 'src/generated/resources/assets/singulo/models'


def body(path, offset=0):
    model = json.loads((MODELS / path).read_text())
    for part in model['children']['solid']['elements']:
        if part['faces']['north']['texture'] == '#body':
            yield [(lo + shift, hi + shift) for lo, hi, shift in zip(part['from'], part['to'], (0, offset, 0))]


def touch(a, b):
    overlap = [min(hi, top) - max(lo, bottom) for (lo, hi), (bottom, top) in zip(a, b)]
    return min(overlap) == 0 and overlap.count(0) == 1


class AndroidCapsuleTests(unittest.TestCase):
    def test_no_floating_body_parts(self):
        placed = [*body('block/android_capsule_lower.json'), *body('block/android_capsule_upper.json', 16)]
        held = list(body('item/android_capsule.json'))
        self.assertEqual(len(placed), len(held))
        for name, parts in (('placed', placed), ('held', held)):
            with self.subTest(model=name):
                remaining = list(parts)
                stack = [remaining.pop()]
                while stack:
                    part = stack.pop()
                    for other in remaining.copy():
                        if touch(part, other):
                            remaining.remove(other)
                            stack.append(other)
                self.assertEqual(remaining, [])
