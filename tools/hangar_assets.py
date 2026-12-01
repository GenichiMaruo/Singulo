# -*- coding: utf-8 -*-
"""機体格納庫と九尾（0.24.0）の絵。gen_data.py から呼ぶ。

九尾の尾・耳・面・裾の装甲などの絵は、材料ごとの色の区画（32×32 を4列2段、128×64）。模型の箱は区画の左上から展開するので、
区画の中はどこも同じ材料に見える（NineTailsRenderer の ARMOR・SHADE などの区画と同じ並び）。素体は光刃型の絵を使う。
光る所（尾の光の筋・毛先の狐火・推進器・耳の先・面から見える片目・道具の芯）は別の画像（光の区画だけが不透明）。
"""
import random

W, H, T = 128, 64, 32
# 区画の左上と材料: 白い装甲・その影・黒い骨組み・水色の光・狐面・面の赤い隈取り・青白い芯・鋼
TILES = {
    'armor': (0, 0), 'shade': (32, 0), 'dark': (64, 0), 'glow': (96, 0),
    'mask': (0, 32), 'red': (32, 32), 'core': (64, 32), 'metal': (96, 32),
}
COLOURS = {
    'armor': (236, 236, 230), 'shade': (204, 207, 212), 'dark': (46, 48, 58), 'glow': (120, 210, 255),
    'mask': (244, 242, 236), 'red': (200, 72, 72), 'core': (236, 250, 255), 'metal': (138, 144, 156),
}
GLOWING = ('glow', 'core')


def _mix(c, k):
    return tuple(max(0, min(255, int(v + k))) for v in c)


def nine_tails_textures(te, save):
    from PIL import Image
    rng = random.Random(9)
    base = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    glow = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    px, gx = base.load(), glow.load()
    for name, (x0, y0) in TILES.items():
        c = COLOURS[name]
        for y in range(T):
            for x in range(T):
                if name in GLOWING:
                    v = _mix(c, 20 if (x + y) % 3 == 0 else 0)
                    gx[x0 + x, y0 + y] = v + (255,)
                elif name in ('armor', 'shade', 'mask'):
                    # 陶磁の装甲: かすかなむらと、細い毛並みの筋
                    k = rng.randint(-5, 5) + (-10 if x % 4 == 0 and rng.random() < 0.6 else 0)
                    v = _mix(c, k)
                else:
                    v = _mix(c, rng.randint(-6, 6))
                px[x0 + x, y0 + y] = v + (255,)
    # The bell uses the spare lower-right quarters of the mask, red and steel tiles.
    # An irregular horizontal grain follows the cast metal around the eight faces.
    for x0, colour in ((16, (206, 155, 77)), (48, (142, 94, 56)), (112, (42, 39, 55))):
        for y in range(16):
            for x in range(16):
                grain = rng.randint(-4, 4) + (4 if (y + x // 5) % 6 == 0 else 0)
                px[x0 + x, 48 + y] = _mix(colour, grain) + (255,)
    save(base, te / 'nine_tails.png')
    save(glow, te / 'nine_tails_glow.png')

