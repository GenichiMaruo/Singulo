"""26.1.2 の描画は、形を自分の足もと（ブロックなら角）を原点に記録してから、あとでカメラの前へ置く。

記録中にカメラの位置を引いた座標を混ぜると、その分だけ形がずれる（1.0.0 の光の鞭と、無線充電器の光の線）。
"""
import re
import unittest
from pathlib import Path

CLIENT = Path(__file__).parents[1] / 'src/main/java/io/github/genichimaruo/singulo/client'
RECORDED = re.compile(r'extends (?:SnapshotEntityRenderer|SnapshotBlockRenderer|ExtractedMobRenderer|ExtractedLayer)\b')
CAMERA = re.compile(r'\b(?:Vec3|var) (\w+) = [^;]*(?:[cC]amera(?:\(\))?\.position\(\)|CameraCapture\.eye\(\));')


def camera_relative(source):
    """ワールドの位置からカメラの位置を引いている行。"""
    names = set(CAMERA.findall(source))
    if not names:
        return []
    wrong = re.compile(r'getPosition\([^;]*\.subtract\((?:%s)\)' % '|'.join(sorted(names)))
    return [line.strip() for line in source.splitlines() if wrong.search(line)]


class RecordedEffectsTest(unittest.TestCase):
    def test_recorded_geometry_is_not_camera_relative(self):
        files = [f for f in CLIENT.glob('*.java') if RECORDED.search(f.read_text(encoding='utf-8'))]
        self.assertGreater(len(files), 40)
        found = {f.name: lines for f in files if (lines := camera_relative(f.read_text(encoding='utf-8')))}
        self.assertEqual({}, found)


if __name__ == '__main__':
    unittest.main()
