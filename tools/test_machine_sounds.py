import re
import unittest
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent / 'src/main/java/io/github/genichimaruo/singulo'
# 戦いの音は、狙った大きさのまま残す。
COMBAT = ('ruin/', 'android/')
# 32ブロックまでしか届かず、弱めると気づきにくい。
KEPT = {('reactor/ChargeBlackHole.java', 'black_hole.open'), ('reactor/BlackHoleBomb.java', 'black_hole.open')}
CALL = re.compile(r'\b(?:playSound|playAt)\(')
NAME = re.compile(r'^"([\w.]+)"$|SinguloSounds\.(?:get\("([\w.]+)"\)|([A-Z_]+)\.get\(\))')


def arguments(code, start):
    """開き括弧の次から、いちばん外側の引数を分ける。"""
    depth, quoted, current, out = 0, False, '', []
    for c in code[start:]:
        if c == '"':
            quoted = not quoted
        elif not quoted:
            if c == ')' and depth == 0:
                return out + [current.strip()]
            depth += (c == '(') - (c == ')')
            if c == ',' and depth == 0:
                out.append(current.strip())
                current = ''
                continue
        current += c
    raise ValueError('unclosed call')


class MachineSoundsTest(unittest.TestCase):
    def test_machine_sounds_fade_out_at_their_set_distance(self):
        """音量は1を超えても大きくならず、弱まりきる距離だけが伸びる。遠さは gen_data.py の SOUNDS で決める。"""
        checked = set()
        for path in sorted(ROOT.rglob('*.java')):
            file = path.relative_to(ROOT).as_posix()
            if file.startswith(COMBAT) or path.name.endswith('GameTests.java'):
                continue
            code = path.read_text(encoding='utf-8')
            for call in CALL.finditer(code):
                args = arguments(code, call.end())
                sound = next((next(filter(None, m.groups())) for m in map(NAME.search, args) if m), None)
                if sound is None or len(args) < 3 or (file, sound) in KEPT:
                    continue
                checked.add(sound)
                with self.subTest(file=file, sound=sound):
                    loud = [n for n in re.findall(r'(?<![\w.])\d+(?:\.\d+)?', args[-2]) if float(n) > 1]
                    self.assertFalse(loud, args[-2])
        # 読み落としの見張り: 書き方の違う音が、どれも対象に入っている。
        self.assertLessEqual({'genesis.alarm', 'genesis.slam', 'BLACK_HOLE_FORMATION', 'multiblock_formed',
                              'penrose_reactor_ignition', 'graviton_manipulator_throw'}, checked)


if __name__ == '__main__':
    unittest.main()
