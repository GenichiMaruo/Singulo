"""生成済みモデルがない場合と、重なる面を判定する境界の検証。"""
import io
import json
import tempfile
import unittest
from contextlib import redirect_stdout
from pathlib import Path
from unittest.mock import patch

import check_models


class ModelCheckTests(unittest.TestCase):
    def check(self, elements=None):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            if elements is not None:
                (root / 'sample.json').write_text(json.dumps({'elements': elements}), encoding='utf-8')
            output = io.StringIO()
            # 実物の生成データを前提にする検査は外し、面の判定だけを見る。
            with patch.object(check_models, 'ROOT', root), redirect_stdout(output), \
                    patch.object(check_models, 'check_lure_beacon_textures', return_value=[]), \
                    patch.object(check_models, 'check_item_colors', return_value=[]), \
                    self.assertRaises(SystemExit) as exit_:
                check_models.main()
            return exit_.exception.code, output.getvalue()

    def test_empty_directory_cannot_pass(self):
        self.assertNotEqual(self.check()[0], 0)

    def test_coplanar_faces_preserve_tolerance_rotation_and_order(self):
        def cube(z, direction='north', x=0, rotation=None):
            return dict(rotation=rotation, faces={direction: {}}, **{'from': [x, 0, z], 'to': [x + 2, 3, z + 1]})

        eps = check_models.EPS
        rot = dict(angle=45, axis='x')
        code, output = self.check([
            cube(0), cube(0.75 * eps), cube(1.5 * eps), cube(0, x=2), cube(-1, 'south'),
            cube(0, rotation=rot), cube(0, rotation=dict(reversed(list(rot.items())))),
            cube(-eps),
        ])
        self.assertEqual(code, 1)
        pairs = [line.split('の north')[0].split('要素', 1)[1] for line in output.splitlines() if line.startswith('x ')]
        self.assertEqual(pairs, ['0と要素1', '1と要素2', '5と要素6'])
