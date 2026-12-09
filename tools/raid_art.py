# -*- coding: utf-8 -*-
"""0.25.0: 誘引触媒の絵。縦長のひし形の結晶（段階の色）で、まん中に封じた遺構の信号が白く光る。

高圧結晶（左右に括弧のある淡い紫の八面体）と見分けがつくよう、縦に長く、縁を暗い金属の枠で囲み、芯を光らせる。
16 と 32 の両方を同じ形から描く（座標は 16 ドットの単位で決め、各画素の中心で塗り分ける）。
"""
from PIL import Image

from raid_content import CATALYST_COLORS


def _saturate(c, k):
    """c の彩度を k 倍にする（明るさの平均は保つ）。"""
    m = sum(c) / 3
    return tuple(max(0, min(255, round(m + (v - m) * k))) for v in c)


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


# 高脅威の誘引触媒の動き（コマ数と1コマの tick 数。art16.ANIMATED_ITEMS に登録する）
THREAT_FRAMES, THREAT_TICKS = 16, 2


def lure_catalyst_threat(stage, t, aura_color=None):
    """高脅威の誘引触媒の1コマ（16 ドット、t は 0〜1）: ふつうの誘引触媒の絵はそのままに、まわりへ段階の色の半透明のオーラが
    ゆらめき、明るい波が結晶のまわりを一周する。封じた信号は脈打ち、オーラの中を光の粒が2つ回る。"""
    import math
    size = 16
    im = lure_catalyst(stage, size)
    px = im.load()
    base = CATALYST_COLORS[stage]
    aura = aura_color or _saturate(base, 1.25)           # 本体と同じ色相で、少し鮮やかに（星界は星明かりの色）
    bright = _mix(aura, (255, 255, 255), 0.55)
    solid = {(x, y) for y in range(size) for x in range(size) if px[x, y][3]}
    phase = 2 * math.pi * t
    pulse = 0.5 + 0.5 * math.sin(phase * 2)              # 1周で2回脈打つ

    def dist(x, y):
        best = 9.0
        for sx, sy in solid:
            d = math.hypot(sx - x, sy - y)
            if d < best:
                best = d
        return best

    # オーラ: 結晶から1〜2画素の外側。角度で回る明るい波と、全体の脈で濃さが変わる（半透明）
    for y in range(size):
        for x in range(size):
            if (x, y) in solid:
                continue
            d = dist(x, y)
            if d > 2.9:
                continue
            ang = math.atan2(y - 7.5, x - 7.5)
            wave = max(0.0, math.cos(ang - phase)) ** 2       # 結晶のまわりを1周する明るい所
            fall = max(0.0, (2.9 - d) / 1.9)                  # 結晶に近いほど濃い（1画素目で1、外へなめらかに薄く）
            alpha = fall * (55 + 110 * wave + 45 * pulse)
            if alpha < 16:
                continue
            c = _mix(aura, bright, wave * fall)
            px[x, y] = c + (min(210, round(alpha)),)
    # 封じた信号の脈打ち（芯とにじみを明るくする）
    core, glow = (255, 252, 240), _mix(base, (255, 255, 255), 0.7)
    for x, y in solid:
        c = px[x, y][:3]
        if c == glow:
            px[x, y] = _mix(glow, (255, 255, 255), 0.55 * pulse) + (255,)
        elif c == core and pulse < 0.35:
            px[x, y] = _mix(core, bright, 0.5) + (255,)
    # オーラの中を回る光の粒（2つ、向かい合わせ）
    for k in range(2):
        ang = phase + math.pi * k
        x, y = round(7.5 + 6.2 * math.cos(ang)), round(7.5 + 7.2 * math.sin(ang))
        if 0 <= x < size and 0 <= y < size and (x, y) not in solid:
            px[x, y] = bright + (230,)
    return im


def lure_catalyst_stellar(t):
    """星界の誘引触媒の1コマ（16 ドット）: 段階5の高脅威の絵を星明かりの青白いオーラにし、まわりで4つの星が順にまたたく。"""
    import math
    im = lure_catalyst_threat(5, t, aura_color=(176, 214, 255))
    px = im.load()
    star = (240, 248, 255)
    for k, (x, y) in enumerate(((1, 2), (14, 4), (2, 13), (13, 14))):
        glow = max(0.0, math.sin(2 * math.pi * (t + k / 4)))
        if glow < 0.25 or px[x, y][3] == 255:
            continue
        px[x, y] = star + (round(120 + 135 * glow),)
        if glow > 0.7:
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                nx, ny = x + dx, y + dy
                if 0 <= nx < 16 and 0 <= ny < 16 and px[nx, ny][3] < 120:
                    px[nx, ny] = star + (round(90 * glow),)
    return im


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
