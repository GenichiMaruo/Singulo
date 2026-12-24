"""mob-motion.gradle の画像で、残響の番人の胸の記録結晶が前にあるかを確認する（Pillow）。"""
from argparse import ArgumentParser
from pathlib import Path

from PIL import Image


def crystal_pixels(folder, view, frame):
    with Image.open(folder / 'echo_sentinel' / view / f'{frame:02}.png') as image:
        if image.size != (640, 480):
            raise ValueError(f'想定外の撮影サイズ {image.size}')
        # 正面と背面は同じ画角。ベルト・腕を外し、胸板の上で白く光る結晶だけを数える。
        chest = image.crop((298, 190, 342, 236)).convert('RGB')
        return sum(min(chest.getpixel((x, y))) > 218 for x in range(chest.width) for y in range(chest.height))


def main():
    parser = ArgumentParser(description=__doc__)
    parser.add_argument('folder', nargs='?', type=Path, default=Path('build/mob-motion-review/screenshots'))
    args = parser.parse_args()
    for frame in (2, 9, 18):
        front = crystal_pixels(args.folder, 'front', frame)
        back = crystal_pixels(args.folder, 'back', frame)
        print(f'frame={frame} front={front} back={back}')
        if front < 80 or front <= back + 60:
            raise SystemExit('残響の番人の胸の結晶が前を向いていません')


if __name__ == '__main__':
    main()
