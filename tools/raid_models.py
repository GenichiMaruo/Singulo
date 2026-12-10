"""拠点防衛戦（0.25.0）の守りの設備の立体モデルと絵、素材のアイテムの絵、ホログラムの足場の動く絵。

gen_data の一般の生成のあとに models() を呼ぶ（一般の生成が書いた絵とモデルを上書きする）。
立体は、北（z=0）を正面にして組み、ブロックの向き（facing）で y 軸に回す。光る部分は block_light を 15 にする。
"""
import math
import random
from pathlib import Path

from PIL import Image, ImageDraw

MODID = 'singulo'

# 一般の装置のモデルを書かない（ここで書く）ブロック
CUSTOM_BLOCKS = {'beam_turret', 'jammer_tower', 'anti_air_laser_tower', 'regenerating_armor_wall', 'gravity_well_trap'}
# boosted の状態を持つ（装置の）ブロック: 上位装置の恩恵の模様を重ねる
BOOSTABLE = {'beam_turret', 'jammer_tower', 'anti_air_laser_tower'}
FACINGS = (('north', 0), ('east', 90), ('south', 180), ('west', 270))


# ---------------------------------------------------------------- 絵の道具

def rgba(c, a=255):
    return (c[0], c[1], c[2], a)


def shade(c, k):
    return tuple(max(0, min(255, int(v * k))) for v in c[:3])


def noise_fill(size, base, seed, spread=10):
    rnd = random.Random(seed)
    im = Image.new('RGBA', (size, size))
    px = im.load()
    for y in range(size):
        for x in range(size):
            d = rnd.randint(-spread, spread)
            px[x, y] = rgba(tuple(max(0, min(255, v + d)) for v in base))
    return im


def bevel(im, light, dark):
    d = ImageDraw.Draw(im)
    s = im.size[0]
    d.line([(0, 0), (s - 1, 0)], fill=rgba(light))
    d.line([(0, 0), (0, s - 1)], fill=rgba(light))
    d.line([(0, s - 1), (s - 1, s - 1)], fill=rgba(dark))
    d.line([(s - 1, 0), (s - 1, s - 1)], fill=rgba(dark))
    return im


STEEL = (70, 76, 88)
STEEL_DARK = (40, 44, 54)
STEEL_LIGHT = (128, 136, 150)
HAZARD = (232, 176, 48)
CYAN = (110, 230, 255)
VIOLET = (190, 120, 255)
TEAL = (110, 240, 190)
RED = (255, 96, 72)


def tex_panel(seed=1):
    """暗い鋼の板（面取りと継ぎ目、四隅の鋲）。"""
    im = noise_fill(16, STEEL, seed, 6)
    bevel(im, STEEL_LIGHT, STEEL_DARK)
    d = ImageDraw.Draw(im)
    d.line([(1, 8), (14, 8)], fill=rgba(STEEL_DARK))
    for p in ((2, 2), (13, 2), (2, 13), (13, 13)):
        d.point(p, fill=rgba(STEEL_LIGHT))
    return im


def tex_dark(seed=2):
    """影の部分（下地・内側）。"""
    im = noise_fill(16, STEEL_DARK, seed, 5)
    bevel(im, STEEL, (24, 26, 32))
    return im


def tex_hazard():
    """台座の縁: 黄と黒の斜めの縞。"""
    im = Image.new('RGBA', (16, 16))
    px = im.load()
    for y in range(16):
        for x in range(16):
            px[x, y] = rgba(HAZARD if ((x + y) // 3) % 2 == 0 else (30, 30, 34))
    bevel(im, (255, 220, 120), (20, 20, 24))
    return im


def tex_vent():
    """放熱の格子。"""
    im = noise_fill(16, STEEL_DARK, 7, 4)
    d = ImageDraw.Draw(im)
    for y in range(2, 14, 3):
        d.line([(2, y), (13, y)], fill=rgba((14, 16, 20)))
        d.line([(2, y + 1), (13, y + 1)], fill=rgba(STEEL))
    bevel(im, STEEL, (18, 20, 24))
    return im


def tex_glow(color, dim=False):
    """光る面（灯の消えたときは暗い）。中心ほど明るい。"""
    im = Image.new('RGBA', (16, 16))
    px = im.load()
    for y in range(16):
        for x in range(16):
            r = math.hypot(x - 7.5, y - 7.5) / 10.6
            k = (1.15 - 0.55 * r) if not dim else (0.32 - 0.12 * r)
            px[x, y] = rgba(shade(color, k))
    return im


def tex_coil():
    """銅の巻き線。"""
    im = Image.new('RGBA', (16, 16))
    px = im.load()
    for y in range(16):
        for x in range(16):
            band = y % 3
            c = (196, 112, 64) if band == 0 else (150, 80, 46) if band == 1 else (98, 52, 32)
            px[x, y] = rgba(c)
    return im


def tex_armor(seed=3):
    """再生装甲の板: 厚い板の重なりと鋲。"""
    im = noise_fill(16, (86, 96, 92), seed, 6)
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, 15, 15], outline=rgba((44, 52, 50)))
    d.rectangle([1, 1, 14, 14], outline=rgba((126, 138, 132)))
    d.line([(1, 5), (14, 5)], fill=rgba((52, 60, 58)))
    d.line([(1, 10), (14, 10)], fill=rgba((52, 60, 58)))
    for x in (3, 12):
        for y in (3, 8, 13):
            d.point((x, y), fill=rgba((170, 182, 176)))
    return im


def tex_armor_seam(on):
    """装甲板の継ぎ目に走る修復の光（立っている間は明るい）。"""
    im = tex_armor(4)
    d = ImageDraw.Draw(im)
    c = TEAL if on else shade(TEAL, 0.35)
    d.line([(1, 5), (14, 5)], fill=rgba(c))
    d.line([(1, 10), (14, 10)], fill=rgba(c))
    d.line([(8, 1), (8, 4)], fill=rgba(c))
    d.line([(5, 6), (5, 9)], fill=rgba(c))
    d.line([(11, 11), (11, 14)], fill=rgba(c))
    return im


def tex_seam_glow():
    """装甲板の継ぎ目の光だけ（ほかは透明）。装甲板の前に重ね、光らせて描く。"""
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    c = rgba(TEAL)
    d.line([(1, 5), (14, 5)], fill=c)
    d.line([(1, 10), (14, 10)], fill=c)
    d.line([(8, 1), (8, 4)], fill=c)
    d.line([(5, 6), (5, 9)], fill=c)
    d.line([(11, 11), (11, 14)], fill=c)
    return im


def tex_frame():
    """装甲壁の骨組み（崩れたときに残る）。"""
    im = noise_fill(16, (60, 64, 70), 9, 5)
    bevel(im, (120, 126, 134), (30, 32, 36))
    d = ImageDraw.Draw(im)
    d.line([(0, 15), (15, 0)], fill=rgba((40, 42, 48)))
    return im


def tex_lens():
    """砲口のレンズ（水色の同心円）。"""
    im = Image.new('RGBA', (16, 16), rgba((20, 40, 52)))
    px = im.load()
    for y in range(16):
        for x in range(16):
            r = math.hypot(x - 7.5, y - 7.5)
            if r < 7.5:
                k = 1.2 - r / 8
                px[x, y] = rgba(shade(CYAN, k if int(r) % 3 else k * 0.7))
    return im


def frames_band(color, n=16):
    """縦に流れる光の帯（ジャマーの巻き線の発光）: コマを縦に並べた絵。"""
    sheet = Image.new('RGBA', (16, 16 * n))
    for f in range(n):
        im = Image.new('RGBA', (16, 16))
        px = im.load()
        for y in range(16):
            for x in range(16):
                w = 0.5 + 0.5 * math.sin((y + f) * math.pi * 2 / 8 + x * 0.2)
                px[x, y] = rgba(shade(color, 0.45 + 0.75 * w))
        sheet.paste(im, (0, 16 * f))
    return sheet


def frames_swirl(color, n=16):
    """重力井戸の核: 中心へ吸い込まれる渦。"""
    sheet = Image.new('RGBA', (16, 16 * n))
    for f in range(n):
        im = Image.new('RGBA', (16, 16))
        px = im.load()
        for y in range(16):
            for x in range(16):
                dx, dy = x - 7.5, y - 7.5
                r = math.hypot(dx, dy)
                a = math.atan2(dy, dx)
                w = 0.5 + 0.5 * math.sin(a * 3 + r * 0.9 + f * math.pi * 2 / n)
                k = max(0.1, 1.3 - r / 9) * (0.55 + 0.6 * w)
                px[x, y] = rgba(shade(color, k))
        sheet.paste(im, (0, 16 * f))
    return sheet


# ---------------------------------------------------------------- ホログラムの足場

def hologram_frames(size=16, n=32):
    """ホログラムの足場: 半透明の水色の面に、六角の網目・上へ流れる走査線・明滅・角のかぎ括弧・端の色ずれ。"""
    rnd = random.Random(42)
    sparks = [(rnd.randrange(size), rnd.randrange(size), rnd.randrange(n)) for _ in range(size // 2)]
    sheet = Image.new('RGBA', (size, size * n))
    u = size / 16
    for f in range(n):
        im = Image.new('RGBA', (size, size))
        px = im.load()
        flicker = 1.0 - (0.25 if f in (7, 8, 21) else 0.0)
        scan = (n - 1 - f) * size / n                      # 下から上へ流れる
        for y in range(size):
            for x in range(size):
                # 六角形の網目（斜めの格子2組と横線）
                gx, gy = x / u, y / u
                hexline = (abs(((gx + gy * 0.577) % 5.2) - 2.6) < 0.35 / u ** 0.5
                           or abs(((gx - gy * 0.577) % 5.2) - 2.6) < 0.35 / u ** 0.5)
                a = 46
                c = (80, 200, 255)
                if hexline:
                    a, c = 96, (140, 230, 255)
                d = abs(y - scan)
                d = min(d, size - d)
                if d < 1.2 * u:
                    a, c = 170, (210, 250, 255)            # 走査線
                elif d < 3 * u:
                    a += 30
                if y % max(1, int(2 * u)) == 0:
                    a = int(a * 0.8)                       # 細い横縞（ホログラムの走査）
                px[x, y] = (c[0], c[1], c[2], int(a * flicker))
        d = ImageDraw.Draw(im)
        # 端の色ずれ: 左上は水色、右下は桃色
        d.line([(0, 0), (size - 1, 0)], fill=(140, 240, 255, int(200 * flicker)))
        d.line([(0, 0), (0, size - 1)], fill=(140, 240, 255, int(200 * flicker)))
        d.line([(0, size - 1), (size - 1, size - 1)], fill=(255, 120, 230, int(160 * flicker)))
        d.line([(size - 1, 0), (size - 1, size - 1)], fill=(255, 120, 230, int(160 * flicker)))
        # 角のかぎ括弧
        k = max(2, int(4 * u))
        for cx, cy, sx, sy in ((0, 0, 1, 1), (size - 1, 0, -1, 1), (0, size - 1, 1, -1), (size - 1, size - 1, -1, -1)):
            d.line([(cx, cy), (cx + sx * k, cy)], fill=(230, 255, 255, 240))
            d.line([(cx, cy), (cx, cy + sy * k)], fill=(230, 255, 255, 240))
        # ちらつく光の粒
        for sx, sy, sf in sparks:
            if (f - sf) % n < 3:
                px[sx, sy] = (255, 255, 255, 230)
        sheet.paste(im, (0, size * f))
    return sheet


# ---------------------------------------------------------------- 素材のアイテムの絵

def icon_lens():
    """粒子収束レンズ: 真鍮の輪にはまった、切り子の水色のレンズ。"""
    im = Image.new('RGBA', (16, 16))
    d = ImageDraw.Draw(im)
    d.ellipse([1, 1, 14, 14], fill=rgba((150, 112, 44)), outline=rgba((92, 64, 24)))
    d.ellipse([3, 3, 12, 12], fill=rgba((60, 170, 220)))
    d.polygon([(7, 3), (12, 7), (8, 12), (3, 8)], fill=rgba((120, 220, 255)))
    d.polygon([(7, 4), (10, 7), (7, 8)], fill=rgba((210, 250, 255)))
    d.point((5, 5), fill=rgba((255, 255, 255)))
    d.arc([1, 1, 14, 14], 200, 320, fill=rgba((230, 196, 110)))
    return im


def icon_gravity_core():
    """重力井戸の核: 黒い球のまわりに菫色の降着の輪。"""
    im = Image.new('RGBA', (16, 16))
    d = ImageDraw.Draw(im)
    d.ellipse([0, 5, 15, 10], outline=rgba((170, 110, 255)))
    d.ellipse([2, 6, 13, 9], outline=rgba((110, 70, 200)))
    d.ellipse([4, 3, 11, 12], fill=rgba((14, 10, 22)), outline=rgba((90, 60, 150)))
    d.arc([0, 5, 15, 10], 180, 360, fill=rgba((230, 190, 255)))
    d.point((6, 5), fill=rgba((150, 120, 220)))
    return im


def icon_plating():
    """再生装甲材: 重なった装甲の板と、継ぎ目に走る碧の光。"""
    im = Image.new('RGBA', (16, 16))
    d = ImageDraw.Draw(im)
    d.polygon([(2, 3), (13, 1), (14, 12), (3, 14)], fill=rgba((96, 108, 104)), outline=rgba((46, 54, 52)))
    d.line([(3, 6), (13, 4)], fill=rgba(TEAL))
    d.line([(3, 10), (14, 8)], fill=rgba(TEAL))
    d.line([(8, 5), (8, 9)], fill=rgba((80, 200, 160)))
    for p in ((4, 4), (12, 2), (13, 11), (4, 12)):
        d.point(p, fill=rgba((190, 200, 196)))
    return im


def icon_jamming_core():
    """妨害信号核: 小さな基板の芯から、赤紫の電波の輪が広がる。"""
    im = Image.new('RGBA', (16, 16))
    d = ImageDraw.Draw(im)
    d.arc([0, 0, 15, 15], 300, 60, fill=rgba((255, 110, 200)))
    d.arc([0, 0, 15, 15], 120, 240, fill=rgba((255, 110, 200)))
    d.arc([2, 2, 13, 13], 300, 60, fill=rgba((200, 90, 255)))
    d.arc([2, 2, 13, 13], 120, 240, fill=rgba((200, 90, 255)))
    d.rectangle([5, 5, 10, 10], fill=rgba((40, 36, 52)), outline=rgba((120, 110, 140)))
    d.rectangle([7, 7, 8, 8], fill=rgba((255, 160, 230)))
    for p in ((5, 4), (10, 4), (5, 11), (10, 11), (4, 7), (11, 8)):
        d.point(p, fill=rgba((196, 176, 96)))
    return im


def icon_composite():
    """戦術複合材: 炭素の織り目の板を重ねた束に、橙の識別帯。"""
    im = Image.new('RGBA', (16, 16))
    d = ImageDraw.Draw(im)
    for i, y in enumerate((9, 6, 3)):
        d.polygon([(2, y + 2), (10, y), (14, y + 3), (6, y + 5)], fill=rgba((48 + 10 * i, 52 + 10 * i, 60 + 10 * i)),
                  outline=rgba((20, 22, 28)))
    px = im.load()
    for y in range(16):
        for x in range(16):
            r, g, b, a = px[x, y]
            if a and (x + y) % 2 == 0 and r < 90:
                px[x, y] = (r + 14, g + 14, b + 16, a)        # 織り目
    d.line([(4, 6), (11, 3)], fill=rgba((240, 140, 50)))
    d.line([(6, 9), (12, 7)], fill=rgba((200, 110, 40)))
    d.point((12, 4), fill=rgba((255, 220, 150)))
    return im


ITEM_ICONS = {
    'particle_focus_lens': icon_lens,
    'gravity_well_core': icon_gravity_core,
    'regenerative_plating': icon_plating,
    'jamming_signal_core': icon_jamming_core,
    'tactical_composite': icon_composite,
}


# ---------------------------------------------------------------- 立体

def box(frm, to, tex, faces=('north', 'east', 'south', 'west', 'up', 'down'), glow=False, per_face=None):
    el = {'from': list(frm), 'to': list(to), 'faces': {}}
    for f in faces:
        t = (per_face or {}).get(f, tex)
        el['faces'][f] = {'texture': f'#{t}'}
    if glow:
        el['neoforge_data'] = {'block_light': 15, 'sky_light': 15}
    return el


def model(textures, elements, particle):
    t = {k: f'{MODID}:block/{v}' for k, v in textures.items()}
    t['particle'] = f'{MODID}:block/{particle}'
    return {'parent': 'minecraft:block/block', 'ambientocclusion': False, 'textures': t, 'elements': elements}


def turret_parts(on):
    """粒子ビーム砲台（0.27.0 で動くように組み直した）。部品ごとの立体の箱:
    base は台座（縞の縁と台の輪。ブロックの向きで回る）、head は首を振る頭（回転台・放熱板・照準のドーム・後ろの重り。
    (8, *, 8) を軸に y で回る）、barrels は上下に振る2本の砲身（防盾・制退器・光るレンズ。(8, 9.5, 4.5) を軸に x で回る）。"""
    tx = {'panel': 'raid_panel', 'dark': 'raid_dark', 'hazard': 'raid_hazard', 'vent': 'raid_vent',
          'lens': 'raid_lens' if on else 'raid_lens_off', 'glow': 'raid_glow_cyan' if on else 'raid_glow_cyan_off'}
    base = [
        box((1, 0, 1), (15, 3, 15), 'panel', per_face={'north': 'hazard', 'east': 'hazard', 'south': 'hazard', 'west': 'hazard'}),
        box((3, 3, 3), (13, 5, 13), 'dark', faces=UP_SIDES),
    ]
    head = [
        box((4, 5, 4), (12, 6.5, 12), 'panel', faces=UP_SIDES),        # 回転台
        box((3, 6.5, 4), (13, 12, 12), 'panel', per_face={'east': 'vent', 'west': 'vent'}),   # 砲の頭
        box((2, 7.5, 6), (3, 11, 10), 'vent'),                          # 放熱板
        box((13, 7.5, 6), (14, 11, 10), 'vent'),
        box((6, 12, 7), (10, 13.5, 11), 'dark', per_face={'north': 'glow'}, faces=UP_SIDES),   # 照準のドーム
        box((5, 7, 12), (11, 11, 13.5), 'dark'),                        # 後ろの重り
        box((6, 8, 13.5), (10, 10, 13.7), 'glow', faces=('south',), glow=on),
    ]
    barrels = [
        box((4.5, 7.5, 3.5), (11.5, 11.5, 4.5), 'dark'),                # 防盾
        box((4.8, 8.3, 1), (7.2, 10.7, 3.5), 'dark'),                   # 砲身
        box((8.8, 8.3, 1), (11.2, 10.7, 3.5), 'dark'),
        box((4.5, 8, 0.2), (7.5, 11, 1), 'panel'),                      # 制退器
        box((8.5, 8, 0.2), (11.5, 11, 1), 'panel'),
        box((5, 8.5, 0), (7, 10.5, 0.2), 'lens', faces=('north',), glow=on),
        box((9, 8.5, 0), (11, 10.5, 0.2), 'lens', faces=('north',), glow=on),
        box((7.2, 10.2, 1.5), (8.8, 10.7, 3.5), 'glow', faces=('up', 'north'), glow=on),   # 砲身の間の光の導線
    ]
    return tx, {'base': base, 'head': head, 'barrels': barrels}


def turret(on):
    tx, parts = turret_parts(on)
    return model(tx, parts['base'] + parts['head'] + parts['barrels'], 'raid_panel')


def jammer_parts(on):
    """待ち伏せジャマー塔: 台座、細る胴、光る巻き線の帯2本、帆柱、十字の放射腕、てっぺんの発信球（0.27.0 で動くように分けた）。
    base は台座から帆柱まで、cross は (8, *, 8) を軸に y で回る十字の放射腕と先の発信点、orb はてっぺんの発信球（脈打って上下する）。"""
    tx = {'panel': 'raid_panel', 'dark': 'raid_dark', 'hazard': 'raid_hazard', 'coil': 'raid_coil',
          'band': 'raid_band_violet' if on else 'raid_glow_violet_off', 'orb': 'raid_glow_violet' if on else 'raid_glow_violet_off'}
    base = [
        box((2, 0, 2), (14, 2.5, 14), 'panel', per_face={'north': 'hazard', 'east': 'hazard', 'south': 'hazard', 'west': 'hazard'}),
        box((4, 2.5, 4), (12, 9.5, 12), 'dark'),
        box((3, 4, 3), (13, 5.5, 13), 'band', glow=on),
        box((3.5, 5.5, 3.5), (12.5, 6.5, 12.5), 'coil'),
        box((3, 7, 3), (13, 8.5, 13), 'band', glow=on),
        box((5, 9.5, 5), (11, 10.5, 11), 'panel'),
        box((7, 10.5, 7), (9, 15, 9), 'panel'),                        # 帆柱
    ]
    cross = [
        box((6.8, 11.7, 6.8), (9.2, 13.1, 9.2), 'coil', faces=('north', 'east', 'south', 'west', 'up', 'down')),   # 帆柱を抱く軸受け
        box((3.5, 12, 7.5), (6.8, 12.8, 8.5), 'dark'),                # 放射腕（十字。重ならないよう、2本目は中を空ける）
        box((9.2, 12, 7.5), (12.5, 12.8, 8.5), 'dark'),
        box((7.5, 12, 3.5), (8.5, 12.8, 6.8), 'dark'),
        box((7.5, 12, 9.2), (8.5, 12.8, 12.5), 'dark'),
        box((3, 11.6, 7.2), (4, 13.2, 8.8), 'orb', glow=on),           # 腕の先の発信点
        box((12, 11.6, 7.2), (13, 13.2, 8.8), 'orb', glow=on),
        box((7.2, 11.6, 3), (8.8, 13.2, 4), 'orb', glow=on),
        box((7.2, 11.6, 12), (8.8, 13.2, 13), 'orb', glow=on),
    ]
    orb = [box((6.5, 15, 6.5), (9.5, 16, 9.5), 'orb', glow=on)]          # 発信球
    return tx, {'base': base, 'cross': cross, 'orb': orb}


def jammer(on):
    tx, parts = jammer_parts(on)
    return model(tx, parts['base'] + parts['cross'] + parts['orb'], 'raid_panel')


def anti_air_parts(on):
    """対空レーザー塔（0.26.0。0.27.0 で動くように組み直した）。部品ごとの立体の箱:
    base は台座、yoke は首を振る架台（回転台・左右の支柱・後ろの索敵板。(8, *, 8) を軸に y で回る）、
    gun は上下に振る発振器と空を向く2本の砲身（赤く光る帯・冷却の輪・先の赤いレンズ。(8, 8, 8) を軸に x で回る）。"""
    tx = {'panel': 'raid_panel', 'dark': 'raid_dark', 'hazard': 'raid_hazard', 'vent': 'raid_vent',
          'lens': 'raid_glow_red' if on else 'raid_glow_red_off', 'band': 'raid_glow_red' if on else 'raid_glow_red_off'}
    base = [
        box((1, 0, 1), (15, 2.5, 15), 'panel', per_face={'north': 'hazard', 'east': 'hazard', 'south': 'hazard', 'west': 'hazard'}),
        box((3, 2.5, 3), (13, 4, 13), 'dark', faces=UP_SIDES),
    ]
    yoke = [
        box((4, 4, 4), (12, 5, 12), 'panel', faces=UP_SIDES),         # 回転台
        box((3, 5, 6), (5, 11, 10), 'panel', faces=UP_SIDES),         # 支柱
        box((11, 5, 6), (13, 11, 10), 'panel', faces=UP_SIDES),
        box((7, 5, 11.5), (9, 12, 12.5), 'dark', faces=UP_SIDES),     # 索敵板の柱
        box((5.5, 12, 11.4), (10.5, 15, 12), 'dark'),                 # 索敵板
        box((6, 12.5, 11.2), (10, 14.5, 11.4), 'band', faces=('north',), glow=on),
    ]
    gun = [
        box((5.5, 6, 6), (10.5, 10, 10), 'dark', per_face={'north': 'vent', 'south': 'vent'}),   # 発振器
        box((5.5, 7.6, 5.8), (10.5, 8.4, 6), 'band', faces=('north',), glow=on),   # 光る帯（前と後ろ）
        box((5.5, 7.6, 10), (10.5, 8.4, 10.2), 'band', faces=('south',), glow=on),
        box((4.8, 7.4, 7.4), (5.5, 8.6, 8.6), 'panel', faces=('north', 'south', 'up', 'down')),   # 支柱に通る軸
        box((10.5, 7.4, 7.4), (11.2, 8.6, 8.6), 'panel', faces=('north', 'south', 'up', 'down')),
        box((5.5, 10, 7), (7.5, 15.4, 9), 'panel', faces=UP_SIDES),   # 砲身
        box((8.5, 10, 7), (10.5, 15.4, 9), 'panel', faces=UP_SIDES),
        box((5.2, 11.5, 6.7), (7.8, 12.5, 9.3), 'dark'),              # 冷却の輪
        box((8.2, 11.5, 6.7), (10.8, 12.5, 9.3), 'dark'),
        box((5.8, 15.4, 7.3), (7.2, 16, 8.7), 'lens', faces=UP_SIDES, glow=on),
        box((8.8, 15.4, 7.3), (10.2, 16, 8.7), 'lens', faces=UP_SIDES, glow=on),
    ]
    return tx, {'base': base, 'yoke': yoke, 'gun': gun}


def anti_air(on):
    tx, parts = anti_air_parts(on)
    return model(tx, parts['base'] + parts['yoke'] + parts['gun'], 'raid_panel')


# 動く砲台: ブロックの状態の見た目は台座だけにし、動く部品は描画（DefenseDeviceRenderer）が別のモデルとして描く
MOVING = {'beam_turret': turret_parts, 'anti_air_laser_tower': anti_air_parts, 'jammer_tower': jammer_parts}
# ブロックのモデルは全体のまま、描画が重ねて動かす部品
OVERLAY_PARTS = {'gravity_well_trap': lambda armed: trap_parts(armed)}


def wall(standing):
    """自己修復の装甲壁: 立っている間は、骨組みの中に装甲板（継ぎ目に修復の光）。崩れたら骨組みだけ。"""
    tx = {'frame': 'raid_frame', 'armor': 'raid_armor_seam_off', 'seam': 'raid_seam_glow'}
    els = []
    t = 2
    # 骨組み: 四隅の柱と、そのあいだの横の梁（重ならないよう、梁は柱の間だけ）
    for a in (0, 16 - t):
        for b in (0, 16 - t):
            els.append(box((a, 0, b), (a + t, 16, b + t), 'frame'))
            els.append(box((t, a, b), (16 - t, a + t, b + t), 'frame'))
            els.append(box((b, a, t), (b + t, a + t, 16 - t), 'frame'))
    if standing:
        els.append(box((0.5, 0.5, 0.5), (15.5, 15.5, 15.5), 'armor'))
        # 継ぎ目に走る修復の光: 装甲板のすぐ前の薄い層（継ぎ目のほかは透ける）。骨組みの内側に収める
        g = 0.25
        els.append(box((2, 2, g), (14, 14, g), 'seam', faces=('north',), glow=True))
        els.append(box((2, 2, 16 - g), (14, 14, 16 - g), 'seam', faces=('south',), glow=True))
        els.append(box((g, 2, 2), (g, 14, 14), 'seam', faces=('west',), glow=True))
        els.append(box((16 - g, 2, 2), (16 - g, 14, 14), 'seam', faces=('east',), glow=True))
        els.append(box((2, 16 - g, 2), (14, 16 - g, 14), 'seam', faces=('up',), glow=True))
    else:
        els.append(box((2, 7, 2), (14, 9, 14), 'frame'))              # 崩れた: 中ほどの梁だけ
    m = model(tx, els, 'raid_frame')
    if standing:
        m['render_type'] = 'minecraft:cutout'
    return m


def trap(armed):
    """重力井戸の罠: 床に伏せた板、四角い輪、四隅の柱（先が光る）、まん中の渦巻く核。"""
    tx = {'panel': 'raid_panel', 'dark': 'raid_dark', 'hazard': 'raid_hazard',
          'core': 'raid_swirl' if armed else 'raid_glow_violet_off', 'tip': 'raid_glow_violet' if armed else 'raid_glow_violet_off'}
    els = [
        box((0, 0, 0), (16, 2, 16), 'dark', per_face={'north': 'hazard', 'east': 'hazard', 'south': 'hazard', 'west': 'hazard'}),
        box((2, 2, 2), (14, 3, 4), 'panel', faces=UP_SIDES), box((2, 2, 12), (14, 3, 14), 'panel', faces=UP_SIDES),
        box((2, 2, 4), (4, 3, 12), 'panel', faces=UP_SIDES), box((12, 2, 4), (14, 3, 12), 'panel', faces=UP_SIDES),
        box((5.5, 2, 5.5), (10.5, 2.6, 10.5), 'core', faces=UP_SIDES, glow=armed),
    ]
    # 板の上に載る物は、底の面を描かない（板の上面に隠れ、重なってちらつく）
    for x, z in ((0.5, 0.5), (13, 0.5), (0.5, 13), (13, 13)):
        els.append(box((x, 2, z), (x + 2.5, 4.5, z + 2.5), 'panel', faces=UP_SIDES))
        els.append(box((x + 0.5, 4.5, z + 0.5), (x + 2, 5.5, z + 2), 'tip', faces=UP_SIDES, glow=armed))
    return model(tx, els, 'raid_dark')


def trap_parts(armed):
    """重力井戸の罠の渦の羽（0.27.0）。核の上で (8, *, 8) を軸に y で回る、中心の芯と斜めに曲がる4枚の羽。
    ブロックのモデル（trap）はそのままにして、描画（GravityWellTrapRenderer）がこれを重ねて回す。"""
    tx = {'dark': 'raid_dark', 'tip': 'raid_glow_violet' if armed else 'raid_glow_violet_off'}
    vanes = [box((7.2, 2.6, 7.2), (8.8, 3.6, 8.8), 'tip', faces=UP_SIDES, glow=armed)]
    # 羽: 芯から外へ、少しずつずれて渦に見える2段の薄い板
    for (x0, z0, x1, z1), (x2, z2, x3, z3) in (
            ((8.8, 7.6, 10.2, 8.4), (10.2, 8.4, 11.2, 9.2)),
            ((7.6, 5.8, 8.4, 7.2), (6.8, 4.8, 7.6, 5.8)),
            ((5.8, 7.6, 7.2, 8.4), (4.8, 6.8, 5.8, 7.6)),
            ((7.6, 8.8, 8.4, 10.2), (8.4, 10.2, 9.2, 11.2))):
        vanes.append(box((x0, 2.6, z0), (x1, 2.9, z1), 'tip', faces=UP_SIDES, glow=armed))
        vanes.append(box((x2, 2.6, z2), (x3, 2.85, z3), 'tip', faces=UP_SIDES, glow=armed))
    return tx, {'vanes': vanes}


UP_SIDES = ('north', 'east', 'south', 'west', 'up')

BUILDERS = {'beam_turret': turret, 'jammer_tower': jammer, 'anti_air_laser_tower': anti_air, 'regenerating_armor_wall': wall,
            'gravity_well_trap': trap}


def models(ctx):
    import art16
    write = ctx['write_json']
    assets = Path(ctx['ASSETS'])
    tb = assets / 'textures' / 'block'
    ti = assets / 'textures' / 'item'
    hd = Path(ctx['RES']) / 'resourcepacks' / 'singulo_hd' / 'assets' / MODID / 'textures' / 'block'
    textures = {
        'raid_panel': tex_panel(), 'raid_dark': tex_dark(), 'raid_hazard': tex_hazard(), 'raid_vent': tex_vent(),
        'raid_coil': tex_coil(), 'raid_lens': tex_lens(), 'raid_lens_off': tex_glow((40, 70, 90), dim=True),
        'raid_glow_cyan': tex_glow(CYAN), 'raid_glow_cyan_off': tex_glow(CYAN, dim=True),
        'raid_glow_violet': tex_glow(VIOLET), 'raid_glow_violet_off': tex_glow(VIOLET, dim=True),
        'raid_glow_red': tex_glow(RED), 'raid_glow_red_off': tex_glow(RED, dim=True),
        'raid_armor_seam_off': tex_armor_seam(False), 'raid_frame': tex_frame(), 'raid_seam_glow': tex_seam_glow(),
    }
    for name, im in textures.items():
        art16.save(im, tb / f'{name}.png')
    for name, sheet, ticks in (('raid_band_violet', frames_band(VIOLET), 2), ('raid_swirl', frames_swirl(VIOLET), 2)):
        art16.save(sheet, tb / f'{name}.png')
        write(tb / f'{name}.png.mcmeta', {'animation': {'frametime': ticks, 'interpolate': True}})
    # ホログラムの足場（標準と HD の両方。HD に動かない絵が残ると、HD を使う人には動かない）
    art16.save(hologram_frames(16), tb / 'raid_hologram.png')
    write(tb / 'raid_hologram.png.mcmeta', {'animation': {'frametime': 2, 'interpolate': True}})
    hd.mkdir(parents=True, exist_ok=True)
    art16.save(hologram_frames(32), hd / 'raid_hologram.png')
    write(hd / 'raid_hologram.png.mcmeta', {'animation': {'frametime': 2, 'interpolate': True}})
    for iid, make in BUILDERS.items():
        for on in (False, True):
            suffix = "_on" if on else ""
            write(assets / 'models' / 'block' / f'{iid}{suffix}.json', make(on))   # 全体（持ったとき・案内の絵）
            if iid in MOVING or iid in OVERLAY_PARTS:
                tx, parts = (MOVING.get(iid) or OVERLAY_PARTS[iid])(on)
                for part, els in parts.items():
                    write(assets / 'models' / 'block' / f'{iid}_{part}{suffix}.json', model(tx, els, 'raid_panel'))
        multipart = []
        for facing, rot in FACINGS:
            for lit in ('false', 'true'):
                shown = f'{iid}_base' if iid in MOVING else iid
                m = {'model': f'{MODID}:block/{shown}{"_on" if lit == "true" else ""}'}
                if rot:
                    m['y'] = rot
                multipart.append({'when': {'facing': facing, 'lit': lit}, 'apply': m})
        if iid in BOOSTABLE:
            multipart.append({'when': {'boosted': 'true'}, 'apply': {'model': f'{MODID}:block/boost_overlay'}})
        write(assets / 'blockstates' / f'{iid}.json', {'multipart': multipart})
        write(assets / 'models' / 'item' / f'{iid}.json', {'parent': f'{MODID}:block/{iid}_on'})
    for iid, make in ITEM_ICONS.items():
        art16.save(make(), ti / f'{iid}.png')
