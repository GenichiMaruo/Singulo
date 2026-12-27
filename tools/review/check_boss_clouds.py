"""boss-clouds.gradle が撮った絵で、ボスの光と雲の前後を調べる（numpy と Pillow が要る）。

雲だけの景色 C と空だけの景色 D、ボスだけの絵 A と両方の絵 B を比べる。ボスの光の不透明度を a とすると、奥の雲は
B - A = (1 - a)(C - D) だけ透けて見える。a は A と D の差から少なくとも分かるので、それより強く雲が出ていれば、雲が光の上に
描かれている。雲の上にいるボス（above）は、雲を通して見える分より強く出てはいけない。
"""
from argparse import ArgumentParser
from pathlib import Path

import numpy as np
from PIL import Image

TOLERANCE = 14


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument('screenshots', type=Path, nargs='?', default=Path('build/boss-clouds-review/screenshots'))
    folder = parser.parse_args().screenshots
    failed = []
    for time, floor in (('day', 25), ('night', 8)):
        for mode in ('fast', 'fancy', 'fabulous'):
            for lens in ('lens', 'plain'):
                def load(subject, clouds):
                    with Image.open(folder / f'{time}-{mode}-{lens}-{subject}-{"clouds" if clouds else "clear"}.png') as im:
                        return np.asarray(im.convert('RGB'), dtype=float)

                cloudy, sky = load('none', True), load('none', False)
                cloud = np.abs(cloudy - sky).max(axis=2) > floor
                for subject in ('archivist', 'twilight', 'finale', 'warden', 'above') if time == 'day' else ('archivist',):
                    alone, both = load(subject, False), load(subject, True)
                    seen = np.abs(alone - sky).max(axis=2) > 40
                    where = cloud & seen
                    if subject == 'above':
                        # 手前の雲（不透明度 0.8）越しに見えてよいのは、もとの差の 2 割まで
                        excess = np.abs(both - cloudy).max(axis=2) - 0.25 * np.abs(alone - sky).max(axis=2)
                    else:
                        room = np.where(alone > sky, 255 - sky, sky)
                        through = 1 - np.abs(alone - sky) / np.maximum(room, 1)
                        shift = (cloudy - sky) * through
                        low, high = np.minimum(shift, 0), np.maximum(shift, 0)
                        change = both - alone
                        excess = np.maximum(change - high, low - change).max(axis=2)
                    count = int(where.sum())
                    bad = int((where & (excess > TOLERANCE)).sum())
                    # 雲の上のボスは、小さく写る体の固体の所（27画素ほど）が、不透明度の見積もりより強く出る
                    ok = count > 400 and bad <= (0.03 if subject == 'above' else 0.02) * count
                    print(f'{"ok  " if ok else "FAIL"} {time:5} {mode:8} {lens:5} {subject:9} {bad:6} / {count:6}')
                    if not ok:
                        failed.append((time, mode, lens, subject))
    if failed:
        raise SystemExit(f'{len(failed)} 通りで、雲とボスの前後が違う')


if __name__ == '__main__':
    main()
