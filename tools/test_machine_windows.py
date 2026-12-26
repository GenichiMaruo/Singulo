"""装置の窓が透明な領域だけでなく反射も切り出しているか確かめる。"""
import json
from pathlib import Path
import unittest

from PIL import Image

ASSETS = Path(__file__).resolve().parents[1] / 'src/generated/resources/assets/singulo'


class MachineWindowTests(unittest.TestCase):
    def test_laser_cooler_samples_glass_at_native_scale(self):
        for name in ('laser_cooler', 'laser_cooler_on'):
            with self.subTest(model=name):
                model = json.loads((ASSETS / f'models/block/{name}.json').read_text())
                glass = model['textures']['glass'].split(':')[1]
                with Image.open(ASSETS / f'textures/{glass}.png') as texture:
                    pane, = [e for e in model['elements'] if e['faces'].get('north', {}).get('texture') == '#glass']
                    x, y, _ = pane['from']
                    right, top, _ = pane['to']
                    for side, start in (('north', 16 - right), ('south', x)):
                        face = pane['faces'][side]
                        self.assertEqual(face['texture'], '#glass')
                        uv = face.get('uv', [start, 16 - top, start + right - x, 16 - y])
                        crop = texture.crop(tuple(uv))
                        self.assertEqual(crop.size, (right - x, top - y))
                        self.assertEqual(crop.getchannel('A').getextrema(), (0, 255), side)
