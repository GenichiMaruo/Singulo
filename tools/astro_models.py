"""0.26.0 Phase 4 の立体モデルと絵（銀河ホロ投影台）。

拠点防衛戦の設備（raid_models）と同じ鋼の板と光る面の道具で組む。gen_data の一般の生成のあとに models() を呼ぶ。
"""
import math
from pathlib import Path

from PIL import Image, ImageDraw

from raid_models import MODID, STEEL, STEEL_DARK, STEEL_LIGHT, UP_SIDES, bevel, box, model, noise_fill, rgba, shade

HOLO = (150, 225, 255)
VIOLET = (176, 140, 255)

CUSTOM_BLOCKS = {'galaxy_projector', 'grand_galaxy_projector'}


def tex_emitter():
    """光の口（上の面）: 暗い地に、水色の同心の輪と、まん中の明るい点。"""
    im = Image.new('RGBA', (16, 16), rgba((12, 16, 26)))
    px = im.load()
    for y in range(16):
        for x in range(16):
            r = math.hypot(x - 7.5, y - 7.5)
            if r > 7.8:
                continue
            ring = 0.5 + 0.5 * math.cos(r * 1.9)
            k = max(0.0, 1.05 - r / 8.5) * (0.45 + 0.55 * ring)
            px[x, y] = rgba(shade(HOLO, 0.25 + k))
    d = ImageDraw.Draw(im)
    d.rectangle([7, 7, 8, 8], fill=rgba((235, 250, 255)))
    return im


def tex_emitter_side():
    """光の口の側面: 鋼の地に、水色の光の帯と、紫の小さな灯。"""
    im = noise_fill(16, STEEL, 61, 4)
    d = ImageDraw.Draw(im)
    d.rectangle([0, 6, 15, 9], fill=rgba(shade(HOLO, 0.55)))
    d.line([(0, 7), (15, 7)], fill=rgba(shade(HOLO, 1.0)))
    for x in (2, 7, 12):
        d.point((x, 12), fill=rgba(VIOLET))
    bevel(im, STEEL_LIGHT, STEEL_DARK)
    return im


def tex_star_plate():
    """台の上板: 暗い鋼に、星図のような小さな点と線。"""
    im = noise_fill(16, STEEL_DARK, 67, 4)
    d = ImageDraw.Draw(im)
    stars = [(3, 3), (12, 2), (6, 9), (13, 12), (2, 13), (9, 5)]
    for a, b in ((0, 5), (5, 2), (2, 3), (2, 4)):
        d.line([stars[a], stars[b]], fill=rgba(shade(HOLO, 0.32)))
    for p in stars:
        d.point(p, fill=rgba(shade(HOLO, 0.9)))
    bevel(im, STEEL, (22, 24, 30))
    return im


def projector():
    """卓上型: 丸みのある台座、細い胴、上に光の口。"""
    tx = {'panel': 'raid_panel', 'plate': 'galaxy_star_plate', 'dark': 'raid_dark', 'side': 'galaxy_emitter_side',
          'emit': 'galaxy_emitter'}
    els = [
        box((2, 0, 2), (14, 1.5, 14), 'panel', per_face={'up': 'plate'}),                         # 台座
        box((3.5, 1.5, 3.5), (12.5, 2.5, 12.5), 'dark', faces=UP_SIDES),
        box((5.5, 2.5, 5.5), (10.5, 4.5, 10.5), 'panel', faces=UP_SIDES),                          # 胴
        box((4, 4.5, 4), (12, 6, 12), 'side', faces=('north', 'east', 'south', 'west'), glow=True),  # 光の口の側面
        box((4, 4.5, 4), (12, 6, 12), 'emit', faces=('up',), glow=True),                           # 光の口
    ]
    return model(tx, els, 'raid_panel')


def grand_projector():
    """大型: 1ブロックの台、四隅の短い柱、まん中の大きな光の口。"""
    tx = {'panel': 'raid_panel', 'plate': 'galaxy_star_plate', 'dark': 'raid_dark', 'side': 'galaxy_emitter_side',
          'emit': 'galaxy_emitter'}
    els = [
        box((0, 0, 0), (16, 3, 16), 'panel', per_face={'up': 'plate'}),                           # 台
        box((1, 3, 1), (4, 8, 4), 'dark', faces=UP_SIDES),                                         # 四隅の柱
        box((12, 3, 1), (15, 8, 4), 'dark', faces=UP_SIDES),
        box((1, 3, 12), (4, 8, 15), 'dark', faces=UP_SIDES),
        box((12, 3, 12), (15, 8, 15), 'dark', faces=UP_SIDES),
        box((4, 3, 4), (12, 6, 12), 'panel', faces=UP_SIDES),                                      # 胴
        box((2.5, 6, 2.5), (13.5, 9, 13.5), 'side', faces=('north', 'east', 'south', 'west'), glow=True),
        box((2.5, 6, 2.5), (13.5, 9, 13.5), 'emit', faces=('up',), glow=True),
    ]
    return model(tx, els, 'raid_panel')


BUILDERS = {'galaxy_projector': projector, 'grand_galaxy_projector': grand_projector}


def models(ctx):
    import art16
    write = ctx['write_json']
    assets = Path(ctx['ASSETS'])
    tb = assets / 'textures' / 'block'
    for name, im in {'galaxy_emitter': tex_emitter(), 'galaxy_emitter_side': tex_emitter_side(),
                     'galaxy_star_plate': tex_star_plate()}.items():
        art16.save(im, tb / f'{name}.png')
    for iid, make in BUILDERS.items():
        write(assets / 'models' / 'block' / f'{iid}.json', make())
        write(assets / 'blockstates' / f'{iid}.json', {'variants': {'': {'model': f'{MODID}:block/{iid}'}}})
        write(assets / 'models' / 'item' / f'{iid}.json', {'parent': f'{MODID}:block/{iid}'})
