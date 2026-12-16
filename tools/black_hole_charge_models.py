"""設置型ブラックホール爆弾の立体モデルと絵。

床に置いた姿で組む。手前は南（+Z）で、斜めの表示器がある。核と輪は描画側（BlackHoleChargeRenderer）が動かして描くので、
ブロックのモデルには台座と腕だけを入れ、アイテムのモデルには止まった核と輪も入れる。
"""
import math

from PIL import Image, ImageDraw

from raid_models import MODID, bevel, box, frames_swirl, model, noise_fill, rgba, shade, tex_glow

CUSTOM_BLOCKS = {'black_hole_charge'}
NAME = 'black_hole_charge'
CORE = (8, 8.4, 6.5)                      # 描画側の CORE と同じ
BLUE = (58, 140, 255)
GUNMETAL, GUNMETAL_DARK, GUNMETAL_LIGHT = (46, 50, 62), (22, 24, 32), (112, 122, 142)
UP_SIDES = ('north', 'east', 'south', 'west', 'up')
# AttachFace と置いた向き → ブロックステートの角度（BlackHoleChargeBlock の tilt と turn と同じ）
YAW = {'south': 0, 'west': 90, 'north': 180, 'east': 270}


def plate():
    """台座の天面。放熱の溝と、中央へ向かう警告の矢じり。"""
    im = bevel(noise_fill(16, GUNMETAL, 211, 5), GUNMETAL_LIGHT, GUNMETAL_DARK)
    d = ImageDraw.Draw(im)
    d.rectangle([3, 3, 12, 12], outline=rgba(GUNMETAL_DARK))
    for x in (4, 6, 9, 11):
        d.line([(x, 13), (x, 14)], fill=rgba(GUNMETAL_DARK))
    for i in range(3):
        d.line([(7 - i, 1 + i), (8 + i, 1 + i)], fill=rgba((214, 168, 52)))
    return im


def shell():
    """腕と輪の金属。斜めの面取りと、鋲。"""
    im = bevel(noise_fill(16, shade(GUNMETAL, 1.35), 212, 6), GUNMETAL_LIGHT, GUNMETAL_DARK)
    d = ImageDraw.Draw(im)
    for y in (4, 11):
        d.line([(1, y), (14, y)], fill=rgba(GUNMETAL_DARK))
        d.line([(1, y + 1), (14, y + 1)], fill=rgba(shade(GUNMETAL_LIGHT, 0.8)))
    for x in (3, 12):
        d.point((x, 7), fill=rgba((176, 188, 206)))
    return im


def stripe():
    """台座の縁。黒地に細い黄色の斜線（3ドットの高さで切れてもつながる）。"""
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            im.putpixel((x, y), rgba((224, 174, 46) if (x + y) % 8 < 3 else (24, 25, 30)))
    return im


def screen():
    """表示器の面。数字は描画側が重ねる。"""
    im = Image.new('RGBA', (16, 16), rgba((5, 8, 16)))
    for y in range(0, 16, 2):
        ImageDraw.Draw(im).line([(0, y), (15, y)], fill=rgba((9, 14, 26)))
    return im


def core_tex():
    """アイテムの核: 黒い球に、ふちだけ青い光。"""
    im = Image.new('RGBA', (16, 16))
    for y in range(16):
        for x in range(16):
            r = math.hypot(x - 7.5, y - 7.5)
            im.putpixel((x, y), rgba(shade(BLUE, max(0, min(1.3, (r - 6.5) / 3)))))
    return im


def spun(el, axis, angle, origin):
    return {**el, 'rotation': {'origin': list(origin), 'axis': axis, 'angle': angle}}


def ring(radius, width, thick, center=(8, 8, 8), axis='y'):
    """八角形の輪。まっすぐな4辺と、45度回した4辺。斜めの辺は、重なる角がちらつかないように少し薄くする。"""
    c, els = center, []
    half = radius * math.tan(math.pi / 8)

    def part(across, depth, t, tex, sides):
        # across: 辺の長さの向き（輪の面の中の2軸のどちらか）
        lo, hi = [0, 0, 0], [0, 0, 0]
        plane = [k for k in range(3) if k != 'xyz'.index(axis)]
        k_long, k_deep = plane[across], plane[1 - across]
        k_flat = 'xyz'.index(axis)
        lo[k_long], hi[k_long] = c[k_long] - half, c[k_long] + half
        near, far = sorted((depth * (radius - width), depth * radius))
        lo[k_deep], hi[k_deep] = c[k_deep] + near, c[k_deep] + far
        lo[k_flat], hi[k_flat] = c[k_flat] - t / 2, c[k_flat] + t / 2
        return box([round(v, 3) for v in lo], [round(v, 3) for v in hi], tex, per_face=sides)

    inner = {(0, 'y'): ('south', 'north'), (1, 'y'): ('east', 'west'), (0, 'z'): ('up', 'down'), (1, 'z'): ('east', 'west')}
    for across in (0, 1):
        for side in (-1, 1):
            facing = inner[across, axis][0 if side < 0 else 1]          # 核へ向いた面を光らせる
            els.append(part(across, side, thick, 'shell', {facing: 'glow'}))
            els.append(spun(part(across, side, thick - 0.06, 'glow' if side < 0 else 'shell', {}), axis, 45, c))
    return els


def base_parts():
    parts = [
        box((1, 0.3, 1), (15, 1.5, 15), 'stripe', per_face={'up': 'plate', 'down': 'shell'}),
        box((1.5, 1.5, 1.5), (14.5, 3, 14.5), 'shell', faces=UP_SIDES, per_face={'up': 'plate'}),
        # 核を浮かせる台
        box((5, 3, 3.5), (11, 3.6, 9.5), 'shell', faces=UP_SIDES),
        box((5.6, 3.6, 4.1), (10.4, 4, 8.9), 'shell', faces=UP_SIDES, per_face={'up': 'swirl'}, glow=True),
        # 手前の斜めの表示器
        spun(box((4, 3, 11.2), (12, 4.2, 14.6), 'shell', faces=UP_SIDES), 'x', 22.5, (8, 3, 14.6)),
        spun(box((4.5, 4.2, 11.45), (11.5, 4.22, 14.35), 'screen', faces=('up',), glow=True), 'x', 22.5, (8, 3, 14.6)),
        # 信号を受けるアンテナ
        box((12.6, 3, 1.9), (13.2, 12.4, 2.5), 'shell', faces=UP_SIDES),
        box((12.5, 12.4, 1.8), (13.3, 13.2, 2.6), 'glow', glow=True),
        # 奥の腕
        box((6.6, 0.5, 0.3), (9.4, 8.6, 1), 'shell'),
        box((7.6, 2, 0.2), (8.4, 8, 0.3), 'glow', faces=('north',), glow=True),
        spun(box((6.9, 8.6, 0.35), (9.1, 12.2, 1.05), 'shell'), 'x', 22.5, (8, 8.6, 0.65)),
        spun(box((7.4, 11.2, 1.05), (8.6, 12, 1.5), 'glow', glow=True), 'x', 22.5, (8, 8.6, 0.65)),
    ]
    # 四隅の留め具
    for x in (0.5, 12.9):
        for z in (0.5, 12.9):
            parts.append(box((x, 0, z), (x + 2.6, 2.4, z + 2.6), 'shell'))
            parts.append(box((x + 0.7, 2.4, z + 0.7), (x + 1.9, 3.3, z + 1.9), 'glow', glow=True))
    # 両脇: 質量セル（上の目盛りは描画側）と、核をはさむ腕
    for right in (False, True):
        def at(x0, x1):
            return (16 - x1, 16 - x0) if right else (x0, x1)
        (a, b), (c, d), (e, f), (g, h) = at(1.6, 3.4), at(0.3, 1), at(0.2, 0.3), at(1.05, 1.5)
        parts.append(box((a, 3, 3.1), (b, 4.5, 10.8), 'cell', per_face={'up': 'screen'}))
        parts.append(box((c, 0.5, 5.1), (d, 8.6, 7.9), 'shell'))
        parts.append(box((e, 2, 6.1), (f, 8, 6.9), 'glow', faces=('east' if right else 'west',), glow=True))
        (c, d), pivot = at(0.35, 1.05), 15.35 if right else 0.65
        lean = 22.5 if right else -22.5
        parts.append(spun(box((c, 8.6, 5.4), (d, 12.2, 7.6), 'shell'), 'z', lean, (pivot, 8.6, 6.5)))
        parts.append(spun(box((g, 11.2, 5.9), (h, 12, 7.1), 'glow', glow=True), 'z', lean, (pivot, 8.6, 6.5)))
    return parts


def textures(on):
    return {'plate': f'{NAME}_plate', 'shell': f'{NAME}_shell', 'stripe': f'{NAME}_stripe', 'screen': f'{NAME}_screen', 'cell': 'raid_vent',
            'swirl': f'{NAME}_swirl', 'core': f'{NAME}_core', 'glow': 'raid_glow_red' if on else f'{NAME}_glow'}


def used(parts, on=False):
    """使う絵だけを付けたモデル。"""
    names = {f['texture'][1:] for e in parts for f in e['faces'].values()}
    return model({k: v for k, v in textures(on).items() if k in names}, parts, f'{NAME}_shell')


def models(write, assets):
    from art16 import save
    tb = assets / 'textures' / 'block'
    for name, im in (('plate', plate()), ('shell', shell()), ('stripe', stripe()), ('screen', screen()), ('core', core_tex()),
                     ('glow', tex_glow(BLUE)), ('swirl', frames_swirl(BLUE))):
        save(im, tb / f'{NAME}_{name}.png')
    write(tb / f'{NAME}_swirl.png.mcmeta', {'animation': {'frametime': 2, 'interpolate': True}})

    block = assets / 'models' / 'block'
    write(block / f'{NAME}.json', used(base_parts()))
    write(block / f'{NAME}_on.json', used(base_parts(), True))
    write(block / f'{NAME}_ring.json', used(ring(4.9, 0.8, 1.1)))
    write(block / f'{NAME}_ring_inner.json', used(ring(3.95, 0.6, 0.8)))
    variants = {}
    for face, tilt in (('floor', 0), ('wall', 270), ('ceiling', 180)):
        for facing, yaw in YAW.items():
            for lit in ('false', 'true'):
                m = {'model': f'{MODID}:block/{NAME}{"_on" if lit == "true" else ""}'}
                turn = yaw if face == 'wall' else (yaw + 180) % 360
                m.update({k: v for k, v in (('x', tilt), ('y', turn)) if v})
                variants[f'face={face},facing={facing},lit={lit}'] = m
    write(assets / 'blockstates' / f'{NAME}.json', {'variants': variants})

    x, y, z = CORE
    r = 1.7
    core = [box((x - r, y - r, z - r), (x + r, y + r, z + r), 'core', glow=True)]
    item = used(base_parts() + core + ring(4.9, 0.8, 1.1, CORE) + ring(3.95, 0.6, 0.8, CORE, 'z'))
    # 表示器のある手前を見せる
    item['display'] = {'gui': {'rotation': [30, 45, 0], 'translation': [0, 1, 0], 'scale': [0.76, 0.76, 0.76]},
                       'fixed': {'rotation': [0, 180, 0], 'scale': [0.6, 0.6, 0.6]},
                       'firstperson_righthand': {'rotation': [0, 215, 0], 'scale': [0.4, 0.4, 0.4]},
                       'firstperson_lefthand': {'rotation': [0, 145, 0], 'scale': [0.4, 0.4, 0.4]}}
    write(assets / 'models' / 'item' / f'{NAME}.json', item)
