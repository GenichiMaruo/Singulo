"""plasma.gradle の写真を調べる: 立体のプラズマが、爆弾のある所にだけ出ているか。"""
import csv
from pathlib import Path
import sys

import numpy as np
from PIL import Image

SUBJECTS = ('bomb', 'opening', 'open', 'collapse', 'burst')
VIEWS = ('front', 'corner', 'behind', 'behind_corner')
# 光の中心と本当の位置のずれ（画面の高さに対する割合）、後ろ向きで許す明るさの合計（同じ割合の画素数）
# 大きな光は、画面の端では遠近で外へ伸び、端で切れるので、平均の位置は外へずれる
LIMIT, LIMIT_BOMB, STRAY = 0.06, 0.01, 0.0001
# 正面から見た、開いている間の光の広さ（渦とジェットが出ていなければ、影の縁だけで届かない）
CORONA = 0.035


def load(path):
    return np.asarray(Image.open(path).convert('RGB'), dtype=float)


def main(folder):
    folder, bad = Path(folder), []
    with (folder / 'positions.tsv').open(encoding='utf-8') as f:
        places = {r['file']: r for r in csv.DictReader(f, delimiter='\t')}
    for view in VIEWS:
        plain = load(folder / f'{view}-none.png')
        h, w = plain.shape[:2]
        for subject in SUBJECTS:
            name = f'{view}-{subject}.png'
            light = np.clip(np.abs(load(folder / name) - plain).max(axis=2) - 12, 0, None)
            lit = (light > 0).mean()
            if view.startswith('behind'):
                ok, note = lit <= STRAY, 'nothing expected'
            elif lit <= STRAY:
                ok, note = False, 'no light'
            else:
                ys, xs = np.mgrid[0:h, 0:w]
                x, y = (xs * light).sum() / light.sum(), (ys * light).sum() / light.sum()
                off = np.hypot(x - float(places[name]['x']) * w, y - float(places[name]['y']) * h) / h
                ok, note = off <= (LIMIT_BOMB if subject == 'bomb' else LIMIT), f'off by {off * h:.0f}px'
                if subject == 'open' and lit < CORONA:
                    ok, note = False, 'no plasma'
            print(f'{"ok " if ok else "BAD"} {name:28} lit {lit * 100:6.2f}%  {note}')
            if not ok:
                bad.append(name)
    # 昼寝の Z は頭の上だけに出る（起きている絵との違い）。人工の空は、歩行の揺れをちょうど打ち消す
    awake, nap = (load(folder / f'front-{name}.png') for name in ('awake', 'nap'))
    top = int(awake.shape[0] * 0.485)
    marks = (np.abs(nap - awake).max(axis=2)[:top] > 15).sum()
    print(f'{"ok " if marks > 20 else "BAD"} sleeping marks {marks}px')
    if marks <= 20:
        bad.append('nap')
    sway = max(float(r['sway']) for r in places.values())
    print(f'{"ok " if sway < 0.002 else "BAD"} sky panel sway error {sway:.4f}')
    if sway >= 0.002:
        bad.append('sway')
    return bad


if __name__ == '__main__':
    sys.exit(1 if main(sys.argv[1]) else 0)
