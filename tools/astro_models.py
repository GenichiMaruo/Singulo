"""0.26.0 Phase 4 の立体モデルと絵（銀河ホロ投影台・天文観測所）。

拠点防衛戦の設備（raid_models）と同じ鋼の板と光る面の道具で組む。gen_data の一般の生成のあとに models() を呼ぶ。
"""
import math
from pathlib import Path

from PIL import Image, ImageDraw

from raid_models import FACINGS, MODID, STEEL, STEEL_DARK, STEEL_LIGHT, UP_SIDES, bevel, box, model, noise_fill, rgba, shade

HOLO = (150, 225, 255)
VIOLET = (176, 140, 255)

CUSTOM_BLOCKS = {'galaxy_projector', 'grand_galaxy_projector', 'observatory_core', 'observatory_deck', 'interferometer_arm',
                 'telescope_mount', 'telescope_tube', 'telescope_objective'}
WHITE = (214, 218, 226)
NAVY = (34, 40, 58)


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


# ---------------------------------------------------------------- 天文観測所

def tex_deck():
    """床板: 紺の鋼に、継ぎ目の格子と小さな鋲。"""
    im = noise_fill(16, NAVY, 71, 4)
    d = ImageDraw.Draw(im)
    d.line([(0, 7), (15, 7)], fill=rgba(shade(NAVY, 0.7)))
    d.line([(7, 0), (7, 15)], fill=rgba(shade(NAVY, 0.7)))
    for p in ((2, 2), (12, 2), (2, 12), (12, 12)):
        d.point(p, fill=rgba(STEEL_LIGHT))
    bevel(im, shade(NAVY, 1.5), shade(NAVY, 0.55))
    return im


def tex_arm():
    """干渉計の腕: 鋼の地に、縦に走る水色の光路と、上の小さな鏡。"""
    im = noise_fill(16, STEEL, 73, 4)
    d = ImageDraw.Draw(im)
    d.rectangle([6, 0, 9, 15], fill=rgba((20, 24, 32)))
    d.line([(7, 3), (7, 15)], fill=rgba(shade(HOLO, 1.0)))
    d.line([(8, 3), (8, 15)], fill=rgba(shade(HOLO, 0.6)))
    d.rectangle([5, 1, 10, 3], fill=rgba((200, 220, 236)))
    bevel(im, STEEL_LIGHT, STEEL_DARK)
    return im


def tex_body():
    """望遠鏡の筒: 白い塗装の鋼に、継ぎ目の帯。"""
    im = noise_fill(16, WHITE, 75, 3)
    d = ImageDraw.Draw(im)
    d.line([(0, 4), (15, 4)], fill=rgba(shade(WHITE, 0.78)))
    d.line([(0, 12), (15, 12)], fill=rgba(shade(WHITE, 0.78)))
    d.line([(0, 13), (15, 13)], fill=rgba(shade(WHITE, 1.06)))
    return im


def tex_lens():
    """対物鏡: 深い青のレンズに、斜めの映り込み。"""
    im = Image.new('RGBA', (16, 16), rgba((14, 20, 40)))
    px = im.load()
    for y in range(16):
        for x in range(16):
            r = math.hypot(x - 7.5, y - 7.5)
            if r < 7.6:
                px[x, y] = rgba(shade((60, 90, 170), 0.55 + 0.45 * (1 - r / 7.6)))
    d = ImageDraw.Draw(im)
    d.line([(4, 9), (9, 4)], fill=rgba((190, 220, 255)))
    d.point((5, 7), fill=rgba((230, 245, 255)))
    return im


def tex_core_front(on):
    """コアの正面: 紺の枠に、星図の画面（動いているあいだは星座の線が光る）。"""
    im = tex_deck()
    d = ImageDraw.Draw(im)
    d.rectangle([2, 2, 13, 11], fill=rgba((8, 12, 22) if on else (16, 18, 26)))
    stars = [(4, 4), (8, 3), (11, 5), (6, 8), (10, 9), (3, 10)]
    if on:
        for a, b in ((0, 1), (1, 2), (1, 3), (3, 4)):
            d.line([stars[a], stars[b]], fill=rgba(shade(HOLO, 0.5)))
    for p in stars:
        d.point(p, fill=rgba(shade(HOLO, 1.0) if on else (70, 78, 92)))
    d.rectangle([3, 13, 12, 14], fill=rgba(shade(VIOLET, 0.9) if on else (48, 44, 62)))
    return im


def observatory_core(on):
    tx = {'side': 'observatory_deck', 'front': 'observatory_core_front_on' if on else 'observatory_core_front'}
    els = [box((0, 0, 0), (16, 16, 16), 'side', faces=('east', 'south', 'west', 'up', 'down')),
           box((0, 0, 0), (16, 16, 16), 'front', faces=('north',), glow=on)]
    return model(tx, els, 'observatory_deck')


def cube(texture):
    return {'parent': 'minecraft:block/cube_all', 'textures': {'all': f'{MODID}:block/{texture}'}}


def arm():
    tx = {'side': 'interferometer_arm', 'end': 'observatory_deck'}
    return model(tx, [box((0, 0, 0), (16, 16, 16), 'side', per_face={'up': 'end', 'down': 'end'})], 'interferometer_arm')


def mount():
    tx = {'deck': 'observatory_deck', 'body': 'telescope_body'}
    return model(tx, [box((2, 0, 2), (14, 5, 14), 'deck'), box((4, 5, 4), (12, 16, 12), 'body', faces=UP_SIDES)], 'telescope_body')


def tube():
    tx = {'body': 'telescope_body'}
    return model(tx, [box((4, 0, 4), (12, 16, 12), 'body')], 'telescope_body')


def objective():
    tx = {'body': 'telescope_body', 'lens': 'telescope_lens'}
    return model(tx, [box((3, 0, 3), (13, 12, 13), 'body', per_face={'up': 'lens'})], 'telescope_body')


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
    # 天文観測所
    for name, im in {'observatory_deck': tex_deck(), 'interferometer_arm': tex_arm(), 'telescope_body': tex_body(),
                     'telescope_lens': tex_lens(), 'observatory_core_front': tex_core_front(False),
                     'observatory_core_front_on': tex_core_front(True)}.items():
        art16.save(im, tb / f'{name}.png')
    parts = {'observatory_deck': cube('observatory_deck'), 'interferometer_arm': arm(), 'telescope_mount': mount(),
             'telescope_tube': tube(), 'telescope_objective': objective()}
    for iid, m in parts.items():
        write(assets / 'models' / 'block' / f'{iid}.json', m)
        write(assets / 'blockstates' / f'{iid}.json', {'variants': {'': {'model': f'{MODID}:block/{iid}'}}})
        write(assets / 'models' / 'item' / f'{iid}.json', {'parent': f'{MODID}:block/{iid}'})
    for on in (False, True):
        write(assets / 'models' / 'block' / f'observatory_core{"_on" if on else ""}.json', observatory_core(on))
    write(assets / 'blockstates' / 'observatory_core.json', {'multipart': [
        {'when': {'facing': facing, 'lit': lit}, 'apply': {'model': f'{MODID}:block/observatory_core{"_on" if lit == "true" else ""}',
                                                            **({'y': rot} if rot else {})}}
        for facing, rot in FACINGS for lit in ('false', 'true')]})
    write(assets / 'models' / 'item' / 'observatory_core.json', {'parent': f'{MODID}:block/observatory_core_on'})
