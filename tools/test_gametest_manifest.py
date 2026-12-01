"""Guard explicit GameTest coverage against an unnoticed same-count swap."""
import tempfile
import unittest
from pathlib import Path
from check_gametests import MANIFEST, manifest_text, require_manifest


class GameTestManifestTests(unittest.TestCase):
    def test_stable_order_and_file_move(self):
        first = {'namespace': 'singulo', 'name': 'alpha', 'source': 'x.java'}
        second = {'namespace': 'singulo_mekanism', 'name': 'beta', 'source': 'y.java'}
        self.assertEqual(manifest_text([second, first]),
                         manifest_text([dict(first, source='moved.java'), second]))

    def test_missing_and_same_count_replacement_fail_closed(self):
        first = {'namespace': 'singulo', 'name': 'alpha'}
        second = {'namespace': 'singulo_mekanism', 'name': 'beta'}
        with tempfile.TemporaryDirectory() as temp:
            root = Path(temp)
            with self.assertRaisesRegex(RuntimeError, 'manifest differs'):
                require_manifest(root, [first, second])
            filename = root / MANIFEST
            filename.parent.mkdir()
            filename.write_text(manifest_text([first, second]), encoding='utf-8')
            require_manifest(root, [second, first])
            with self.assertRaisesRegex(RuntimeError, r"added=\['singulo_mekanism:gamma'\].*removed=\['singulo_mekanism:beta'\]"):
                require_manifest(root, [first, dict(second, name='gamma')])
