"""配管の側面4方向で窓と補強帯の位置がそろうことを検査する。"""
import json
from pathlib import Path
import unittest

from PIL import Image

ASSETS = Path(__file__).resolve().parents[1] / 'src/generated/resources/assets/singulo'


class PipeWindowTests(unittest.TestCase):
    def test_pipe_sides_follow_the_full_texture_along_the_axis(self):
        for pipe in ('fluid_pipe', 'vacuum_jacketed_pipe', 'superfluid_conduit', 'horizon_duct'):
            with Image.open(ASSETS / f'textures/block/{pipe}_full.png') as full:
                for section in ('arm', 'arm_short', 'straight'):
                    for suffix in ('', '_glass'):
                        name = f'{pipe}_{section}{suffix}'
                        model = json.loads((ASSETS / f'models/block/{name}.json').read_text())
                        tube = model['elements'][-1]
                        start, end = tube['from'][2], tube['to'][2]
                        for side, face in tube['faces'].items():
                            with self.subTest(model=name, side=side):
                                self.assertEqual(face.get('rotation', 0), 90 if side in ('up', 'down') else 0)
                                texture = model['textures'][face['texture'][1:]].split(':')[1]
                                u, v, right, bottom = face['uv']
                                self.assertEqual(right - u, end - start)
                                with Image.open(ASSETS / f'textures/{texture}.png') as layer:
                                    for z in range(start, end):
                                        # FaceInfo + BlockFaceUV: east and rotated down begin at maximum Z.
                                        x = u + (end - 1 - z if side in ('east', 'down') else z - start)
                                        for y in range(v, bottom):
                                            pixel = full.getpixel((z, y))
                                            visible = pixel[3] < 255 if suffix else pixel[3] == 255
                                            expected = pixel if visible else (0, 0, 0, 0)
                                            self.assertEqual(layer.getpixel((x, y)), expected, (z, y))
