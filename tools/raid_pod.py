"""防衛戦の降下ポッド「装甲柩」（0.27.0）の素材の絵。

ポッドの形はクライアントの描画（DropPodRenderer）が箱を並べて作り、ここでは繰り返して貼る 16x16 の素材だけを作る。
1ブロック = 1枚（16 画素 = 16 分の 1 ブロック）で貼るので、板の継ぎ目や鋲は 16 画素ごとに繰り返す。
色は遺構の部隊（raid_models）と同じ鋼・警告の黄・青緑の光にそろえる。
"""
from pathlib import Path

from PIL import ImageDraw

from raid_models import HAZARD, STEEL, STEEL_DARK, STEEL_LIGHT, TEAL, bevel, noise_fill, rgba, shade

NAMES = ('hull', 'frame', 'stripe', 'shield', 'glow', 'interior', 'vent')


def tex_hull():
    """外殻: 厚い鋼の板。横の継ぎ目と、四隅の鋲、下へ流れた焦げ。"""
    im = noise_fill(16, shade(STEEL, 1.08), 31, 5)
    bevel(im, STEEL_LIGHT, STEEL_DARK)
    d = ImageDraw.Draw(im)
    d.line([(1, 7), (14, 7)], fill=rgba(STEEL_DARK))
    d.line([(1, 8), (14, 8)], fill=rgba(shade(STEEL_LIGHT, 0.9)))
    for p in ((2, 2), (13, 2), (2, 13), (13, 13), (2, 10), (13, 10)):
        d.point(p, fill=rgba(STEEL_LIGHT))
    px = im.load()
    for x in range(1, 15):
        for y in range(11, 15):
            if (x * 7 + y * 3) % 5 == 0:
                r, g, b, a = px[x, y]
                px[x, y] = (int(r * 0.8), int(g * 0.78), int(b * 0.76), a)
    return im


def tex_frame():
    """骨組み・蝶番・脚: 暗い鋼の太い枠。"""
    im = noise_fill(16, STEEL_DARK, 32, 4)
    bevel(im, STEEL, (20, 22, 28))
    d = ImageDraw.Draw(im)
    d.rectangle([3, 3, 12, 12], outline=rgba(shade(STEEL_DARK, 0.7)))
    for p in ((5, 5), (10, 5), (5, 10), (10, 10)):
        d.point(p, fill=rgba(STEEL))
    return im


def tex_stripe():
    """警告の縞（黄と黒の斜め）。"""
    from PIL import Image
    im = Image.new('RGBA', (16, 16))
    px = im.load()
    for y in range(16):
        for x in range(16):
            px[x, y] = rgba(HAZARD if ((x + y) // 4) % 2 == 0 else (30, 30, 34))
    bevel(im, (255, 220, 120), (20, 20, 24))
    return im


def tex_shield():
    """耐熱の殻: 焼けた陶器の四角いタイル（目地は黒く、ところどころ焦げて赤茶）。"""
    im = noise_fill(16, (52, 48, 46), 33, 6)
    d = ImageDraw.Draw(im)
    for k in range(0, 16, 4):
        d.line([(0, k), (15, k)], fill=rgba((20, 18, 18)))
        d.line([(k, 0), (k, 15)], fill=rgba((20, 18, 18)))
    px = im.load()
    for y in range(16):
        for x in range(16):
            if x % 4 and y % 4 and (x * 5 + y * 11) % 13 < 3:
                px[x, y] = rgba((110, 62, 40))
    return im


def tex_glow():
    """青緑の光の筋（中ほどが明るい）。暗いところでも光って見えるよう、明るく描く。"""
    im = noise_fill(16, TEAL, 34, 3)
    px = im.load()
    for y in range(16):
        for x in range(16):
            k = 1.15 - 0.35 * abs(x - 7.5) / 7.5
            r, g, b, a = px[x, y]
            px[x, y] = rgba(shade((r, g, b), k))
    return im


def tex_interior():
    """中: 暗い壁と、横の肋（アンドロイドを支える揺りかご）。"""
    im = noise_fill(16, (26, 28, 34), 35, 3)
    d = ImageDraw.Draw(im)
    for y in (3, 11):
        d.line([(0, y), (15, y)], fill=rgba((54, 58, 68)))
        d.line([(0, y + 1), (15, y + 1)], fill=rgba((14, 15, 18)))
    return im


def tex_vent():
    """噴射口・放熱の格子。"""
    im = noise_fill(16, STEEL_DARK, 36, 4)
    d = ImageDraw.Draw(im)
    for y in range(2, 14, 3):
        d.line([(2, y), (13, y)], fill=rgba((14, 16, 20)))
        d.line([(2, y + 1), (13, y + 1)], fill=rgba(STEEL))
    bevel(im, STEEL, (18, 20, 24))
    return im


def models(ctx):
    import art16
    out = Path(ctx['ASSETS']) / 'textures' / 'entity' / 'raid_pod'
    makers = {'hull': tex_hull, 'frame': tex_frame, 'stripe': tex_stripe, 'shield': tex_shield, 'glow': tex_glow,
              'interior': tex_interior, 'vent': tex_vent}
    for name in NAMES:
        art16.save(makers[name](), out / f'{name}.png')
