"""26.1.2では、梱包箱の各面が使う画素の透過度が手すりとの描画順を決める。"""
import json
import unittest
from pathlib import Path
from unittest.mock import patch

from PIL import Image

import drones

ASSETS = Path(__file__).resolve().parents[1] / 'src/generated/resources/assets/singulo'


class PackingCrateModelTests(unittest.TestCase):
    def test_crates_write_depth_before_hologram_lights(self):
        for name in drones.CRATES:
            with self.subTest(crate=name):
                path = ASSETS / 'models' / 'item' / f'{name}.json'
                model = json.loads(path.read_text(encoding='utf-8'))
                faces = model['elements'][0]['faces']
                self.assertEqual(len(faces), 6)
                for face in faces.values():
                    sprite = model['textures'][face['texture'].removeprefix('#')]
                    if isinstance(sprite, dict):
                        self.assertFalse(sprite.get('force_translucent', False))
                        sprite = sprite['sprite']
                    with Image.open(ASSETS / 'textures' / (sprite.removeprefix('singulo:') + '.png')) as image:
                        pixels = image.convert('RGBA').crop(face['uv'])
                        self.assertEqual(pixels.getchannel('A').getextrema(), (255, 255))

    def test_translucent_crate_face_is_rejected_before_saving(self):
        side = drones.crate_side(1)
        side.putpixel((8, 8), (120, 225, 255, 128))
        with patch.object(drones, 'crate_side', return_value=side):
            with self.assertRaisesRegex(ValueError, 'packing_crate_side'):
                drones.textures(Path(), Path(), lambda *_: None, lambda *_: None)
