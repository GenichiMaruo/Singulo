import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / 'src/main/java/io/github/genichimaruo/singulo'
# 拠点に置いて長く動かし、離れた人にも届く装置。
FILES = ('genesis/GenesisCoreBlockEntity.java', 'nature/KeraunosTowerBlockEntity.java',
         'wormhole/WormholeGeneratorBlockEntity.java')
CALL = re.compile(r'SinguloSounds\.get\("([\w.]+)"\),\s*SoundSource\.BLOCKS,\s*([^,]+),'
                  r'|SinguloSounds\.playAt\([^"]*"([\w.]+)",\s*([^,]+),')


class MachineSoundsTest(unittest.TestCase):
    def test_machine_sounds_fade_out_at_their_set_distance(self):
        """音量は1を超えても大きくならず、弱まりきる距離だけが伸びる。遠さは gen_data.py の SOUNDS で決める。"""
        for name in FILES:
            calls = CALL.findall((ROOT / name).read_text(encoding='utf-8'))
            self.assertTrue(calls, name)
            for sound, volume, played, at in calls:
                with self.subTest(file=name, sound=sound or played):
                    self.assertRegex(volume or at, r'^\s*(0?\.\d+|1(\.0+)?)F\s*$')


if __name__ == '__main__':
    unittest.main()
