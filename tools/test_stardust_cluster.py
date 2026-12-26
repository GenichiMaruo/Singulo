"""壁の結晶を成長方向から見ても根元が消えないことを確かめる。"""
import itertools
import json
import math
from pathlib import Path
import unittest

from PIL import Image

ASSETS = Path(__file__).resolve().parents[1] / 'src/generated/resources/assets/singulo'


class StardustClusterTests(unittest.TestCase):
    def test_cross_and_root_face_the_same_direction(self):
        state = json.loads((ASSETS / 'blockstates/stardust_cluster.json').read_text())
        self.assertIn('multipart', state)
        for direction in ('up', 'down', 'north', 'south', 'west', 'east'):
            parts = [entry['apply'] for entry in state['multipart'] if entry['when'] == {'facing': direction}]
            self.assertCountEqual([part['model'] for part in parts],
                                  ['singulo:block/stardust_cluster', 'singulo:block/stardust_cluster_root'])
            self.assertEqual(len({(part.get('x', 0), part.get('y', 0)) for part in parts}), 1, direction)

    def test_root_fits_hitbox_and_uses_opaque_texels(self):
        path = ASSETS / 'models/block/stardust_cluster_root.json'
        self.assertTrue(path.is_file(), 'The crossed planes alone disappear along the growth axis')
        root = json.loads(path.read_text())
        with Image.open(ASSETS / 'textures/block/stardust_cluster.png') as sprite:
            for part in root['elements']:
                a, b = part['from'], part['to']
                # AmethystClusterBlock(7, 3) の高さ7、縁から3の範囲に回転後の角も収める。
                self.assertTrue(0 <= a[1] < b[1] <= 7)
                rotation = part['rotation']
                self.assertEqual(rotation['axis'], 'y')
                angle = math.radians(rotation['angle'])
                ox, _, oz = rotation['origin']
                for x, z in itertools.product((a[0], b[0]), (a[2], b[2])):
                    px = ox + (x - ox) * math.cos(angle) + (z - oz) * math.sin(angle)
                    pz = oz - (x - ox) * math.sin(angle) + (z - oz) * math.cos(angle)
                    self.assertTrue(3 <= px <= 13 and 3 <= pz <= 13, (px, pz))
                self.assertIn('up', part['faces'])
                for face in part['faces'].values():
                    self.assertEqual(root['textures'][face['texture'][1:]], 'singulo:block/stardust_cluster')
                    self.assertEqual(sprite.crop(tuple(face['uv'])).getchannel('A').getextrema(), (255, 255))
