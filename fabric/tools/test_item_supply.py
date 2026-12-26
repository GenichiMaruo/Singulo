"""Static checks for the isolated supply profile. No client, registry or Gradle needed."""
from io import BytesIO
import json
from pathlib import Path
from tempfile import TemporaryDirectory
import sys
import unittest
from zipfile import ZipFile

from check_item_supply import check
from stage_item_supply import materials, stage

FABRIC = Path(__file__).resolve().parents[1]
RESOURCES = FABRIC.parent / 'src/generated/resources'
PROFILE = FABRIC / 'src/itemSupply'
MANIFEST = PROFILE / 'java/io/github/genichimaruo/singulo/dev/ItemSupply.java'
IDS = materials(MANIFEST)
PACKAGE = 'io/github/genichimaruo/singulo/'


def fixture(files):
    data = BytesIO()
    with ZipFile(data, 'w') as jar:
        jar.writestr('fabric.mod.json', '{"id":"singulo"}')
        jar.writestr(PACKAGE + 'fabric/SinguloFabric.class', b'fixture')
        for path, content in files.items():
            jar.writestr(path, content)
    return data.getvalue()


class SupplyTest(unittest.TestCase):
    def test_normal_and_documentary_mentions(self):
        with ZipFile(BytesIO(fixture({
                'assets/singulo/guide/chapters.json': '["singulo:fusion_circuit"]',
                'data/singulo/recipe/example.json': '{"result":{"id":"singulo:fusion_circuit_test"}}'
        }))) as jar:
            check(jar, IDS)

    def test_leaks(self):
        leaks = {
            PACKAGE + 'dev/ItemSupply.class': b'fixture',
            PACKAGE + 'adapter.class': b'io/github/genichimaruo/singulo/dev/ItemSupply$Material',
            'assets/singulo/lang/ja_jp.json': '{"item.singulo.android_memory_scythe":"test"}',
            'assets/singulo/models/item/android_memory_katana.json': '{}',
            'assets/singulo/textures/item/temporal_key.png': b'fixture',
            'assets/singulo/textures/item/stellar_lure_catalyst.png.mcmeta': '{}',
            'data/singulo/recipe/example.json': '{"result":{"id":"singulo:awakening_foundry_core"}}',
            'data/other/loot_table/test.json': '{"name":"singulo:gravity_chapter"}',
            'data/c/tags/item/test.json': '{"values":["singulo:precision_actuator"]}',
            'data/test/function/dev.mcfunction': 'give @s singulo:terminus_record',
            'META-INF/jars/example.jar': fixture({PACKAGE + 'dev/ItemSupply.class': b'fixture'}),
        }
        for path, content in leaks.items():
            with self.subTest(path=path), ZipFile(BytesIO(fixture({path: content}))) as jar:
                with self.assertRaisesRegex(ValueError, 'leaked'):
                    check(jar, IDS)

    def test_assets(self):
        with TemporaryDirectory() as tmp:
            output = Path(tmp)
            stage(RESOURCES, MANIFEST, output, PROFILE / 'rc2')
            assets = output / 'assets/singulo'
            self.assertEqual({p.stem for p in (assets / 'models/item').glob('*.json')}, IDS)
            for locale in ('en_us', 'ja_jp', 'zh_cn', 'zh_tw', 'ko_kr'):
                labels = json.loads((assets / 'lang' / (locale + '.json')).read_bytes())
                self.assertEqual(set(labels), {'item.singulo.' + key for key in IDS})
            self.assertFalse((output / 'data').exists())

    def test_duplicate(self):
        with TemporaryDirectory() as tmp:
            bad = Path(tmp) / 'bad.java'
            bad.write_text(MANIFEST.read_text(encoding='utf-8').replace(
                'TEMPORAL_KEY("temporal_key"', 'TERMINUS_RECORD("terminus_record"'), encoding='utf-8')
            with self.assertRaises(ValueError):
                materials(bad)


if __name__ == '__main__':
    if len(sys.argv) > 1 and sys.argv[1] == '--resources':
        RESOURCES = Path(sys.argv[2])
        del sys.argv[1:3]
    unittest.main()
