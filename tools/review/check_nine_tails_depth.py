"""Check real Minecraft color buffers from nine-tails-depth.gradle (requires Pillow)."""
from argparse import ArgumentParser
from pathlib import Path

from PIL import Image, ImageChops, ImageStat


def mean(image, box):
    return ImageStat.Stat(image.crop(box)).mean


def verify(folder, mode):
    def load(scene, enabled=True):
        variant = 'fx' if enabled else 'empty'
        with Image.open(folder / f'{mode}-{scene}-{variant}.png') as im:
            assert im.size == (800, 600)
            return im.convert('RGB')

    clear, empty = load('clear'), load('clear', False)
    core = (397, 296, 404, 304)
    # Single-layer and overlapping sections of the same lance, safely inside their silhouettes.
    outer_band, overlapping = (312, 125, 340, 138), (315, 160, 343, 175)
    white = mean(clear, core)
    assert min(white) > 215, (mode, 'missing foxfire', white)
    assert max(ImageStat.Stat(clear.crop(outer_band)).stddev) < 8, (mode, 'stippled halo')
    assert max(ImageStat.Stat(clear.crop(overlapping)).stddev) < 10, (mode, 'stippled overlap')

    for material in ('glass', 'entity', 'particle', 'water'):
        back, back_empty = load(material + '_back'), load(material + '_back', False)
        front, front_empty = load(material + '_front'), load(material + '_front', False)
        rear_core, front_core, scenery = mean(back, core), mean(front, core), mean(front_empty, core)
        assert max(abs(x - y) for x, y in zip(rear_core, white)) < 3, (mode, material, 'rear covered core', rear_core)
        assert max(abs(x - y) for x, y in zip(front_core, white)) > 15, (mode, material, 'front missing', front_core)
        assert max(abs(x - y) for x, y in zip(front_core, scenery)) > 12, (mode, material, 'lost light through front', front_core)
        # At the soft rim, both the background surface and the flame must contribute.
        rim = (425, 299, 429, 303)
        a, b, c = mean(back, rim), mean(back_empty, rim), mean(clear, rim)
        assert max(abs(x - y) for x, y in zip(a, b)) > 14, (mode, material, 'missing halo', a, b)
        assert max(abs(x - y) for x, y in zip(a, c)) > 3, (mode, material, 'opaque halo', a, c)
        print(f'{mode:9} {material:8}  core behind/above surface {list(map(round, front_core))} / {list(map(round, rear_core))}')

    wall_difference = ImageChops.difference(load('wall'), load('wall', False)).crop((180, 108, 620, 365))
    assert max(maximum for _, maximum in wall_difference.getextrema()) <= 2, (mode, 'solid wall leak')
    for shape in ('wall_edge', 'entity_edge'):
        # Identify the foreground quartz by its own image, including the last opaque silhouette pixel.
        covered = load(shape, False)
        drawn = load(shape)
        count, peak = 0, 0
        for y in range(112, 356):
            for x in range(183, 614):
                rgb = covered.getpixel((x, y))
                if min(rgb) < 105 or max(abs(a - b) for a, b in zip(clear.getpixel((x, y)), empty.getpixel((x, y)))) <= 20:
                    continue
                count += 1
                peak = max(peak, max(abs(a - b) for a, b in zip(rgb, drawn.getpixel((x, y)))))
        assert count > 500 and peak <= 2, (mode, shape, 'opaque edge', count, peak)


if __name__ == '__main__':
    parser = ArgumentParser(description=__doc__)
    parser.add_argument('screenshots', type=Path, nargs='?', default=Path('build/nine-tails-depth-review/screenshots'))
    args = parser.parse_args()
    for graphics in ('fast', 'fancy', 'fabulous'):
        verify(args.screenshots, graphics)
