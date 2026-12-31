"""効果音の登録、字幕、同梱ファイルの対応を追加ライブラリなしで検査する。"""
import ast
import json
from pathlib import Path
import re
import struct
import unittest

ROOT = Path(__file__).resolve().parents[1]
ASSETS = ROOT / 'src/generated/resources/assets/singulo'
SOUNDS = ROOT / 'src/main/resources/assets/singulo/sounds'
REGISTRY = ROOT / 'src/generated/java/io/github/genichimaruo/singulo/generated/GeneratedSoundEvents.java'


class SoundTests(unittest.TestCase):
    @classmethod
    def setUpClass(cls):
        cls.events = json.loads((ASSETS / 'sounds.json').read_text(encoding='utf-8'))
        tree = ast.parse((ROOT / 'tools/gen_data.py').read_text(encoding='utf-8'))
        cls.sources = next(ast.literal_eval(n.value) for n in tree.body if isinstance(n, ast.Assign)
                           and any(isinstance(t, ast.Name) and t.id == 'SOUNDS' for t in n.targets))

    def test_registry_and_subtitles(self):
        java = REGISTRY.read_text(encoding='utf-8')
        self.assertEqual(re.findall(r'"([^"]+)"', java), list(self.sources))
        self.assertEqual([int(n) for n in re.findall(r'^ +(\d+),?$', java, re.M)], [s[3] for s in self.sources.values()])
        self.assertEqual(set(self.events), set(self.sources))
        for lang in ('ja_jp', 'en_us', 'ko_kr', 'zh_cn', 'zh_tw'):
            strings = json.loads((ASSETS / f'lang/{lang}.json').read_text(encoding='utf-8'))
            for name, (_, ja, en, _) in self.sources.items():
                key = self.events[name].get('subtitle')
                if ja is None:
                    self.assertIsNone(key, name)
                    continue
                self.assertEqual(key, f'subtitles.singulo.{name}')
                self.assertTrue(strings.get(key, '').strip(), (lang, key))
                if lang in ('ja_jp', 'en_us'):
                    self.assertEqual(strings[key], ja if lang == 'ja_jp' else en)

    def test_unique_vorbis_files(self):
        used = {}
        for name, entry in self.events.items():
            source, _, _, distance = self.sources[name]
            self.assertTrue(entry['sounds'], name)
            for sound in entry['sounds']:
                self.assertEqual(sound['attenuation_distance'], distance, name)
                self.assertRegex(sound['name'], rf'^singulo:{re.escape(source)}(?:_\d+)?$')
                path = SOUNDS / (sound['name'].removeprefix('singulo:') + '.ogg')
                # 同じ音源を別の距離で使う音は、SOUNDS に同じ source を書く。それ以外で同じファイルを使わない。
                self.assertEqual(used.setdefault(path, source), source, name)
                with path.open('rb') as f:
                    header = f.read(128)
                self.assertEqual(header[:4], b'OggS', path)
                start = header.find(b'\x01vorbis')
                self.assertGreaterEqual(start, 0, path)
                # 識別ヘッダーのバージョン、チャンネル数、サンプルレート。
                self.assertEqual(struct.unpack_from('<IBI', header, start + 7), (0, 1, 22050), path)
        self.assertEqual(set(used), set(SOUNDS.rglob('*.ogg')))
