# -*- coding: utf-8 -*-
"""0.25.0: 誘引触媒の絵。縦長のひし形の結晶（段階の色）で、まん中に封じた遺構の信号が白く光る。

高圧結晶（左右に括弧のある淡い紫の八面体）と見分けがつくよう、縦に長く、縁を暗い金属の枠で囲み、芯を光らせる。
16 と 32 の両方を同じ形から描く（座標は 16 ドットの単位で決め、各画素の中心で塗り分ける）。
"""
from PIL import Image

from raid_content import CATALYST_COLORS


def _mix(a, b, t):
    return tuple(round(a[i] + (b[i] - a[i]) * t) for i in range(3))


# 16 ドットの絵（縦長のひし形）。#: 金属の枠、L/M/D/E: 明るい面〜暗い面、G: 信号のにじみ、C: 信号の芯、W: 光の点
PIXELS16 = [
    ".......##.......",
    "......#WM#......",
    "......#LM#......",
    ".....#LWMM#.....",
    ".....#LLMM#.....",
    "....#LLLMMM#....",
    "....#LLGGMM#....",
    "...#LLGCCGMM#...",
    "...#MMGCCGDD#...",
    "....#MMGGDD#....",
    "....#MMMDDE#....",
    ".....#MMDE#.....",
    ".....#MDDE#.....",
    "......#DE#......",
    "......#DE#......",
    ".......##.......",
]


def _palette(stage):
    base = CATALYST_COLORS[stage]
    return {'L': _mix(base, (255, 255, 255), 0.45), 'M': base, 'D': _mix(base, (0, 0, 0), 0.38),
            'E': _mix(base, (0, 0, 0), 0.6), '#': _mix((52, 58, 68), base, 0.18),
            'C': (255, 252, 240), 'G': _mix(base, (255, 255, 255), 0.7), 'W': (255, 255, 255)}


def lure_catalyst(stage, size=16):
    if size == 16:
        pal = _palette(stage)
        im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
        for y, row in enumerate(PIXELS16):
            for x, ch in enumerate(row):
                if ch != '.':
                    im.putpixel((x, y), pal[ch] + (255,))
        return im
    base = CATALYST_COLORS[stage]
    light, mid, dark = _mix(base, (255, 255, 255), 0.45), base, _mix(base, (0, 0, 0), 0.38)
    deep = _mix(base, (0, 0, 0), 0.6)
    rim = _mix((52, 58, 68), base, 0.18)
    core, glow = (255, 252, 240), _mix(base, (255, 255, 255), 0.7)
    cx, cy, hw, hh = 8.0, 8.0, 5.6, 7.6               # ひし形の中心と、横・縦の半分の長さ
    k = size / 16
    im = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    px = im.load()
    edge = 1.0 / k * 0.95                              # 縁の太さ（16 ドットで約1画素）
    for y in range(size):
        for x in range(size):
            u, v = (x + 0.5) / k - cx, (y + 0.5) / k - cy
            r = abs(u) / hw + abs(v) / hh
            if r > 1:
                continue
            if r > 1 - edge / min(hw, hh) * 1.3:
                c = rim                                  # 金属の枠
            elif abs(u) / 1.6 + abs(v) / 2.4 <= 1:
                c = core if abs(u) / 0.9 + abs(v) / 1.4 <= 1 else glow   # 封じた信号
            else:
                # 面ごとの明暗（左上が明るく、右下が暗い）。中心を通る縦の稜線で左右を分ける
                if v < 0:
                    c = light if u < 0 else mid
                else:
                    c = mid if u < 0 else dark
                if abs(u) / hw + abs(v) / hh > 0.72 and v > 0 and u > 0:
                    c = deep
            px[x, y] = c + (255,)
    # 光の当たる点（左上の面）
    for sx, sy in ((5.5, 4.5), (6.5, 3.5)):
        x, y = int(sx * k), int(sy * k)
        for dy in range(max(1, int(k))):
            for dx in range(max(1, int(k))):
                if px[x + dx, y + dy][3]:
                    px[x + dx, y + dy] = (255, 255, 255, 255)
    return im
