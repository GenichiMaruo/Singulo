"""0.26.0 Phase 5 の立体モデルと絵（重力リフトほか）。

拠点防衛戦の設備（raid_models）と同じ鋼の板と光る面の道具で組む。gen_data の一般の生成のあとに models() を呼ぶ。
"""
import math
from pathlib import Path

from PIL import Image, ImageDraw

from raid_models import MODID, STEEL, STEEL_DARK, STEEL_LIGHT, bevel, box, model, noise_fill, rgba, shade

LIFT = (150, 210, 255)

CUSTOM_BLOCKS = {'gravity_lift', 'standby_dock'}

# 上向きのモデルを、向きごとに回す（エンドロッドと同じ）
UPRIGHT_FACINGS = (('up', {}), ('down', {'x': 180}), ('north', {'x': 90}), ('south', {'x': 90, 'y': 180}),
                   ('east', {'x': 90, 'y': 90}), ('west', {'x': 90, 'y': 270}))


def tex_lift_top(lit):
    """重力リフトの光の口: 暗い地に、四角い同心の輪（点くと明るい水色）。"""
    im = Image.new('RGBA', (16, 16), rgba((14, 18, 28)))
    px = im.load()
    for y in range(16):
        for x in range(16):
            r = max(abs(x - 7.5), abs(y - 7.5))
            if r > 7:
                continue
            ring = 0.5 + 0.5 * math.cos(r * 2.2)
            k = (0.25 + 0.75 * ring) * (1.0 if lit else 0.35)
            px[x, y] = rgba(shade(LIFT, 0.2 + 0.8 * k))
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, 15, 15], outline=rgba(STEEL_LIGHT))
    d.rectangle([6, 6, 9, 9], fill=rgba((235, 248, 255) if lit else shade(LIFT, 0.5)))
    return im


def tex_lift_side(lit):
    """重力リフトの側面: 鋼の地に、光の帯と、向きを示す矢じり。"""
    im = noise_fill(16, STEEL, 71, 4)
    d = ImageDraw.Draw(im)
    band = shade(LIFT, 0.95 if lit else 0.35)
    d.rectangle([0, 1, 15, 3], fill=rgba(shade(band, 0.7)))
    d.line([(0, 2), (15, 2)], fill=rgba(band))
    for x in (3, 8, 13):
        d.polygon([(x - 2, 8), (x, 6), (x + 2, 8)], fill=rgba(band))
    bevel(im, STEEL_LIGHT, STEEL_DARK)
    return im


def lift(lit):
    """重力リフト: 床の板（高さ5）。上に光の口、四隅に低い柱。"""
    suffix = '_on' if lit else ''
    tx = {'top': f'gravity_lift_top{suffix}', 'side': f'gravity_lift_side{suffix}', 'panel': 'raid_panel', 'dark': 'raid_dark'}
    els = [
        box((0, 0, 0), (16, 3, 16), 'panel', per_face={'north': 'side', 'east': 'side', 'south': 'side', 'west': 'side'}),
        box((1, 3, 1), (15, 4.5, 15), 'top', faces=('up',), glow=lit),
        box((1, 3, 1), (15, 4.5, 15), 'dark', faces=('north', 'east', 'south', 'west')),
    ]
    for x, z in ((0, 0), (13, 0), (0, 13), (13, 13)):
        els.append(box((x, 3, z), (x + 3, 5, z + 3), 'panel', faces=('north', 'east', 'south', 'west', 'up')))
    return model(tx, els, 'raid_panel')


DOCK = (168, 232, 255)


def tex_dock_top():
    """待機ドックの上板: 白い板に、足もとの丸い光の輪と、前を示す小さな矢じり。"""
    im = noise_fill(16, (222, 226, 232), 83, 3)
    px = im.load()
    for y in range(16):
        for x in range(16):
            r = math.hypot(x - 7.5, y - 7.5)
            if 5.2 < r < 6.6:
                px[x, y] = rgba(shade(DOCK, 0.85))
            elif 4.6 < r <= 5.2:
                px[x, y] = rgba(shade(DOCK, 0.55))
    d = ImageDraw.Draw(im)
    d.polygon([(6, 1), (8, 0), (10, 1)], fill=rgba(shade(DOCK, 1.0)))
    bevel(im, (245, 247, 250), (170, 176, 186))
    return im


def tex_dock_side():
    """待機ドックの側面: 白い板に、細い光の帯と、暗い縁取り。"""
    im = noise_fill(16, (214, 218, 226), 89, 3)
    d = ImageDraw.Draw(im)
    d.rectangle([0, 11, 15, 15], fill=rgba((60, 66, 78)))
    d.line([(1, 12), (14, 12)], fill=rgba(shade(DOCK, 0.95)))
    bevel(im, (240, 243, 248), (150, 156, 168))
    return im


def dock():
    """待機ドック: 低い白い台（高さ6）。下に暗い縁、上に光の輪の板。"""
    tx = {'top': 'standby_dock_top', 'side': 'standby_dock_side', 'dark': 'raid_dark'}
    els = [
        box((0, 0, 0), (16, 2, 16), 'dark'),
        box((0.5, 2, 0.5), (15.5, 6, 15.5), 'side', per_face={'up': 'top', 'down': 'dark'}),
    ]
    return model(tx, els, 'standby_dock_side')


def models(ctx):
    import art16
    write = ctx['write_json']
    assets = Path(ctx['ASSETS'])
    tb = assets / 'textures' / 'block'
    for lit in (False, True):
        suffix = '_on' if lit else ''
        art16.save(tex_lift_top(lit), tb / f'gravity_lift_top{suffix}.png')
        art16.save(tex_lift_side(lit), tb / f'gravity_lift_side{suffix}.png')
        write(assets / 'models' / 'block' / f'gravity_lift{suffix}.json', lift(lit))
    write(assets / 'blockstates' / 'gravity_lift.json', {'multipart': [
        {'when': {'facing': facing, 'lit': lit}, 'apply': {'model': f'{MODID}:block/gravity_lift{"_on" if lit == "true" else ""}', **rot}}
        for facing, rot in UPRIGHT_FACINGS for lit in ('false', 'true')]})
    write(assets / 'models' / 'item' / 'gravity_lift.json', {'parent': f'{MODID}:block/gravity_lift_on'})
    # 待機ドック（上板の矢じりが前。向きで回す）
    art16.save(tex_dock_top(), tb / 'standby_dock_top.png')
    art16.save(tex_dock_side(), tb / 'standby_dock_side.png')
    write(assets / 'models' / 'block' / 'standby_dock.json', dock())
    write(assets / 'blockstates' / 'standby_dock.json', {'variants': {
        f'facing={f}': {'model': f'{MODID}:block/standby_dock', **({'y': r} if r else {})}
        for f, r in (('north', 0), ('east', 90), ('south', 180), ('west', 270))}})
    write(assets / 'models' / 'item' / 'standby_dock.json', {'parent': f'{MODID}:block/standby_dock'})
