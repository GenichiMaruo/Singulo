"""操作卓の筐体が傾いた天板を支え、スイッチを突き抜けないことを確かめる。"""
import json
import math
from pathlib import Path
import unittest

MODEL = Path(__file__).resolve().parents[1] / 'src/generated/resources/assets/singulo/models/block/operator_desk.json'


class OperatorDeskTests(unittest.TestCase):
    def test_cabinet_meets_only_the_underside(self):
        parts = json.loads(MODEL.read_text())['elements']
        deck, = [part for part in parts if part['faces'].get('up', {}).get('texture') == '#switches']
        rotation = deck['rotation']
        self.assertEqual(rotation['axis'], 'x')
        _, y0, z0 = rotation['origin']
        angle = math.radians(rotation['angle'])

        def height(edge, z):
            # 天板を回転した後の面と、筐体の奥行き z での鉛直線の交点。
            return y0 + (deck[edge][1] - y0) / math.cos(angle) - (z - z0) * math.tan(angle)

        # 段差の前後を含め、筐体と天板が接する範囲を調べる。
        cabinet = [part for part in parts if part is not deck and part['faces']['north']['texture'] == '#cabinet']
        for i in range(4 * 16, 14 * 16 + 1):
            z = i / 16
            top = max(p['to'][1] for p in cabinet if p['from'][2] <= z < p['to'][2])
            self.assertLess(top, height('to', z), z)
            self.assertGreaterEqual(top, height('from', z), z)
