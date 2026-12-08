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


def _put(im, x, y, c):
    if 0 <= x < im.size[0] and 0 <= y < im.size[1]:
        im.load()[x, y] = rgba(c)


def _row(im, y, x0, x1, c):
    for x in range(x0, x1 + 1):
        _put(im, x, y, c)


def _disc(im, x0, x1, lip):
    """光の口の上面（正方形の窓 x0..x1 にちょうど収まる）: 縁の鋼、暗い地に水色の同心の輪、まん中の明るい点。"""
    px = im.load()
    c = (x0 + x1 + 1) / 2
    half = (x1 - x0 + 1) / 2
    for y in range(x0, x1 + 1):
        for x in range(x0, x1 + 1):
            r = math.hypot(x + 0.5 - c, y + 0.5 - c) / half       # 0（中心）〜1（辺のまん中）
            if x in (x0, x1) or y in (x0, x1):
                px[x, y] = rgba(lip if x == x0 or y == x0 else shade(lip, 0.6))
            elif r > 0.92:
                px[x, y] = rgba((18, 22, 32))
            else:
                ring = 0.5 + 0.5 * math.cos(r * half * 2.1)
                k = max(0.0, 1.05 - r) * (0.45 + 0.55 * ring)
                px[x, y] = rgba(shade(HOLO, 0.22 + k))
    m = int(c)
    for x, y in ((m - 1, m - 1), (m, m - 1), (m - 1, m), (m, m)):
        px[x, y] = rgba((235, 250, 255))


def tex_projector_top():
    """卓上型の上から見た絵（各段の上面が同じ絵を分ける）: 台座の縁 2..13、光の口 4..11。"""
    im = Image.new('RGBA', (16, 16), rgba(STEEL_DARK))
    for y in range(2, 14):
        _row(im, y, 2, 13, STEEL_DARK)
    _row(im, 2, 2, 13, STEEL)
    for y in range(2, 14):
        _put(im, 2, y, STEEL)
        _put(im, 13, y, (26, 28, 36))
    _row(im, 13, 3, 13, (26, 28, 36))
    for p in ((3, 3), (12, 3), (3, 12), (12, 12)):                   # 台座の四隅の星
        _put(im, *p, shade(HOLO, 0.9))
    for p in ((7, 3), (3, 8), (12, 7), (8, 12)):
        _put(im, *p, shade(HOLO, 0.4))
    _disc(im, 4, 11, STEEL_LIGHT)
    return im


def tex_projector_side():
    """卓上型の横から見た絵（各段の側面が同じ絵の自分の高さを使う。1画素＝1/16ブロック）。
    行 9..11 光の口（幅8）、12 首（幅4）、13 受け皿（幅8）、14..15 台座（幅12）。"""
    im = noise_fill(16, STEEL, 61, 4)
    # 光の口: 上の縁が光り、中段に水色の帯と紫の灯、下は暗い縁
    _row(im, 9, 4, 11, shade(HOLO, 1.0))
    _row(im, 10, 4, 11, shade(HOLO, 0.5))
    for x in (5, 10):
        _put(im, x, 10, VIOLET)
    _row(im, 11, 4, 11, STEEL_DARK)
    _put(im, 4, 10, shade(HOLO, 0.35))
    _put(im, 11, 10, shade(HOLO, 0.35))
    # 首: 暗い鋼に、上へ光を送る2画素の光路
    _row(im, 12, 6, 9, (22, 26, 34))
    _row(im, 12, 7, 8, shade(HOLO, 0.7))
    # 受け皿
    _row(im, 13, 4, 11, STEEL_DARK)
    _put(im, 4, 13, STEEL)
    _row(im, 13, 7, 8, shade(HOLO, 0.35))
    # 台座: 明るい上の縁、下に暗い帯と、両端の小さな灯
    _row(im, 14, 2, 13, STEEL_LIGHT)
    _row(im, 15, 2, 13, STEEL_DARK)
    for x in (3, 12):
        _put(im, x, 15, shade(HOLO, 0.9))
    return im


def tex_grand_top():
    """大型の上から見た絵: 星図の台 0..15、四隅の柱 1..3、光の口 2..13。"""
    im = noise_fill(16, STEEL_DARK, 67, 4)
    stars = [(0, 6), (1, 1), (6, 0), (14, 1), (15, 9), (9, 15), (1, 14), (14, 14)]
    d = ImageDraw.Draw(im)
    for a, b in ((0, 1), (1, 2), (3, 4), (5, 6), (6, 0)):
        d.line([stars[a], stars[b]], fill=rgba(shade(HOLO, 0.3)))
    for p in stars:
        _put(im, *p, shade(HOLO, 0.9))
    for x0, y0 in ((1, 1), (12, 1), (1, 12), (12, 12)):              # 柱の頭
        for y in range(y0, y0 + 3):
            _row(im, y, x0, x0 + 2, (30, 34, 42))
    _disc(im, 2, 13, STEEL_LIGHT)
    return im


def tex_grand_side():
    """大型の横から見た絵。行 7..9 光の口（幅12）、10..12 柱（両端の幅3）と胴（幅8）、13..15 台（幅16）。"""
    im = noise_fill(16, STEEL, 63, 4)
    # 光の口
    _row(im, 7, 2, 13, shade(HOLO, 1.0))
    _row(im, 8, 2, 13, shade(HOLO, 0.5))
    _row(im, 8, 7, 8, shade(HOLO, 0.85))
    for x in (4, 11):
        _put(im, x, 8, VIOLET)
    _row(im, 9, 2, 13, STEEL_DARK)
    # 柱: 暗い鋼に明るい左の縁と、まん中の紫の灯
    for y in (10, 11, 12):
        for x0 in (1, 12):
            _row(im, y, x0, x0 + 2, (30, 34, 42))
            _put(im, x0, y, (52, 58, 70))
    for x in (2, 13):
        _put(im, x, 11, shade(VIOLET, 0.85))
    # 胴: 鋼に、上へ明るくなる光路
    for y, k in ((10, 0.9), (11, 0.65), (12, 0.4)):
        _row(im, y, 4, 11, STEEL)
        _row(im, y, 7, 8, shade(HOLO, k))
    _row(im, 12, 4, 11, STEEL_DARK)
    _row(im, 12, 7, 8, shade(HOLO, 0.4))
    # 台
    _row(im, 13, 0, 15, STEEL_LIGHT)
    _row(im, 14, 0, 15, STEEL)
    for x in (2, 5, 10, 13):
        _put(im, x, 14, shade(HOLO, 0.85))
    _row(im, 15, 0, 15, STEEL_DARK)
    return im


def projector():
    """卓上型（高さ7）: 台座、受け皿、細い首、上に光の口。どの面も1画素＝1/16ブロックで、絵はその面の大きさに合わせて描く。"""
    tx = {'side': 'galaxy_emitter_side', 'top': 'galaxy_emitter', 'dark': 'raid_dark'}
    els = [
        box((2, 0, 2), (14, 2, 14), 'side', per_face={'up': 'top', 'down': 'dark'}),           # 台座
        box((4, 2, 4), (12, 3, 12), 'side', faces=UP_SIDES, per_face={'up': 'top'}),            # 受け皿
        box((6, 3, 6), (10, 4, 10), 'side', faces=('north', 'east', 'south', 'west')),           # 首
        box((4, 4, 4), (12, 7, 12), 'side', per_face={'up': 'top', 'down': 'dark'}, glow=True),  # 光の口
    ]
    return model(tx, els, 'galaxy_emitter_side')


def grand_projector():
    """大型（高さ9）: 星図の台、四隅の短い柱、まん中の胴、上に大きな光の口。"""
    tx = {'side': 'galaxy_emitter_side_grand', 'top': 'galaxy_emitter_grand', 'dark': 'raid_dark'}
    els = [box((0, 0, 0), (16, 3, 16), 'side', per_face={'up': 'top', 'down': 'dark'})]          # 台
    for x, z in ((1, 1), (12, 1), (1, 12), (12, 12)):                                            # 四隅の柱
        els.append(box((x, 3, z), (x + 3, 6, z + 3), 'side', faces=UP_SIDES, per_face={'up': 'top'}))
    els += [
        box((4, 3, 4), (12, 6, 12), 'side', faces=('north', 'east', 'south', 'west')),           # 胴
        box((2, 6, 2), (14, 9, 14), 'side', per_face={'up': 'top', 'down': 'dark'}, glow=True),  # 光の口
    ]
    return model(tx, els, 'galaxy_emitter_side_grand')


BUILDERS = {'galaxy_projector': projector, 'grand_galaxy_projector': grand_projector}


# ---------------------------------------------------------------- 天文観測所

def tex_deck():
    """反射鏡のパネル: 白い塗装の鋼に、パネルの継ぎ目と、裏の骨組みを留める小さな鋲（組み上がった皿と同じ白）。"""
    im = noise_fill(16, (232, 236, 242), 71, 3)
    d = ImageDraw.Draw(im)
    for y in (5, 10):
        d.line([(0, y), (15, y)], fill=rgba((196, 202, 212)))
    d.line([(7, 0), (7, 15)], fill=rgba((204, 210, 220)))
    for p in ((2, 2), (12, 2), (2, 13), (12, 13)):
        d.point(p, fill=rgba((150, 158, 172)))
    bevel(im, (250, 251, 253), (160, 168, 182))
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
    for name, im in {'galaxy_emitter': tex_projector_top(), 'galaxy_emitter_side': tex_projector_side(),
                     'galaxy_emitter_grand': tex_grand_top(), 'galaxy_emitter_side_grand': tex_grand_side()}.items():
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
        # 形ができると（formed=true）部品は見えなくなり、コアの描き手がアンテナを描く（DishPartBlock）。モデルは同じものを指しておく
        write(assets / 'models' / 'block' / f'{iid}.json', m)
        write(assets / 'blockstates' / f'{iid}.json', {'variants': {
            f'formed={v}': {'model': f'{MODID}:block/{iid}'} for v in ('false', 'true')}})
        write(assets / 'models' / 'item' / f'{iid}.json', {'parent': f'{MODID}:block/{iid}'})
    for on in (False, True):
        write(assets / 'models' / 'block' / f'observatory_core{"_on" if on else ""}.json', observatory_core(on))
    write(assets / 'blockstates' / 'observatory_core.json', {'multipart': [
        {'when': {'facing': facing, 'lit': lit}, 'apply': {'model': f'{MODID}:block/observatory_core{"_on" if lit == "true" else ""}',
                                                            **({'y': rot} if rot else {})}}
        for facing, rot in FACINGS for lit in ('false', 'true')]})
    write(assets / 'models' / 'item' / 'observatory_core.json', {'parent': f'{MODID}:block/observatory_core_on'})
