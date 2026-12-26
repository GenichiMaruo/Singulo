"""mob-motion.gradle のメリスが障壁を張る瞬間に、光線が立方体から伸びているかを確認する（Pillow）。"""
from argparse import ArgumentParser
from pathlib import Path

from PIL import Image


def lit_columns(folder, view, area):
    with Image.open(folder / 'medic_android.support' / view / '14.png') as image:
        if image.size != (640, 480):
            raise ValueError(f'想定外の撮影サイズ {image.size}')
        band = image.crop(area).convert('RGB')
        return sum(any(min(band.getpixel((x, y))) > 225 for y in range(band.height)) for x in range(band.width))


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument('folder', nargs='?', type=Path, default=Path('build/mob-motion-review/screenshots'))
    args = parser.parse_args()
    # 42 tick の立方体と対象の胸を結ぶ線分上。ドローンからの修理光と腰からの水平な誤射は含めない。
    views = {'front': (285, 212, 315, 247), 'side': (300, 210, 330, 241), 'high': (285, 230, 315, 261)}
    failures = []
    for view, area in views.items():
        width = lit_columns(args.folder, view, area)
        print(f'{view} beam={width}/30')
        if width < 26:
            failures.append(view)
    if failures:
        raise SystemExit('メリスの立方体から障壁の光線が伸びていません ' + ', '.join(failures))


if __name__ == '__main__':
    main()
