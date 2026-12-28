"""梱包箱の奥の光を遮るため、3段階とも不透明な面を固体の描画で出す。"""
import unittest
from pathlib import Path

import drones


class PackingCrateModelTests(unittest.TestCase):
    def test_crates_write_depth_before_hologram_lights(self):
        models = {}

        def collect(path, model):
            models[path.stem] = model

        drones.models(collect, Path())
        for tier, name in enumerate(drones.CRATES, 1):
            with self.subTest(crate=name):
                model = models[name]
                self.assertEqual(model.get('render_type'), 'minecraft:solid')
                textures = {'#side': drones.crate_side(tier), '#top': drones.crate_top(tier)}
                for face in model['elements'][0]['faces'].values():
                    pixels = textures[face['texture']].crop(face['uv'])
                    self.assertEqual(pixels.getchannel('A').getextrema(), (255, 255))
