"""Prepare the extreme assembly stock check without editing the GameTest world."""
from pathlib import Path
import subprocess
import sys
import tempfile
import tomllib
import unittest


class PrepareJeiTests(unittest.TestCase):
    def test_only_the_review_world_starts_with_the_extreme_limit(self):
        script = Path(__file__).resolve().parent / 'review/prepare_jei.py'
        for loader in ('forge', 'neoforge'):
            with self.subTest(loader=loader), tempfile.TemporaryDirectory() as temp:
                root = Path(temp) / 'build' / loader
                source = root / 'gametest/world'
                config = Path('serverconfig/singulo-server.toml')
                (source / config).parent.mkdir(parents=True)
                (source / 'level.dat').write_bytes(b'test')
                settings = '[machines]\n\tstockUpgradeLimit = 1\n\textraStacksPerUpgrade = 3\n'
                (source / config).write_text(settings, encoding='utf-8')
                subprocess.run([sys.executable, str(script), '--loader', loader], cwd=temp, check=True)
                self.assertEqual((source / config).read_text(encoding='utf-8'), settings)
                review = root / 'jei-review/saves/Review' / config
                machines = tomllib.loads(review.read_text(encoding='utf-8'))['machines']
                self.assertEqual(machines, {'stockUpgradeLimit': 2**31 - 1, 'extraStacksPerUpgrade': 3})


if __name__ == '__main__':
    unittest.main()
