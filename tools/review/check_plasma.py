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
# 小さな文字に要る画素数（画面の高さの2乗に対する割合。カメラの映像は画面より小さい）
MARKS = 5e-5


def load(path):
    return np.asarray(Image.open(path).convert('RGB'), dtype=float)


def slash_tilt(pixels):
    """赤い斬撃の向き（右上がりが正）と、体の上に見えている赤の画素数。"""
    red = pixels[..., 0] - pixels[..., 1:].max(axis=2) > 40
    ys, xs = np.nonzero(red)
    return -np.cov(xs, ys)[0, 1] / max(np.cov(xs, ys)[0, 0], 1e-9) if len(xs) > 20 else 0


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
    # カメラブロックの映像（monitor）も同じ。映像では、名札も本体の描き方のまま読める向きで出る
    for shot, head in (('front', 0.485), ('monitor', 0.57)):
        awake, nap = (load(folder / f'{shot}-{name}.png') for name in ('awake', 'nap'))
        marks = {'sleeping marks': (np.abs(nap - awake).max(axis=2)[:int(awake.shape[0] * head)] > 15).sum()}
        if shot == 'monitor':
            marks['name tag'] = (np.abs(load(folder / 'monitor-name.png') - awake).max(axis=2) > 15).sum()
        need = MARKS * awake.shape[0] ** 2
        for name, count in marks.items():
            print(f'{"ok " if count > need else "BAD"} {shot} {name} {count}px (more than {need:.0f})')
            if count <= need:
                bad.append(f'{shot} {name}')
        tilt = slash_tilt(load(folder / f'{shot}-slash.png'))
        print(f'{"ok " if tilt > 0.3 else "BAD"} {shot} slash rises by {tilt:.2f}')
        if tilt <= 0.3:
            bad.append(f'{shot} slash')
    sway = max(float(r['sway']) for r in places.values())
    print(f'{"ok " if sway < 0.002 else "BAD"} sky panel sway error {sway:.4f}')
    if sway >= 0.002:
        bad.append('sway')
    return bad


if __name__ == '__main__':
    sys.exit(1 if main(sys.argv[1]) else 0)
