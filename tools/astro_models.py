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
    """干渉計の腕（皿の四隅の脚の根もと）: 暗い鋼の枠に、明るい鋼の X の筋かい、下に干渉計の水色の検出器。"""
    im = noise_fill(16, STEEL_DARK, 73, 3)
    d = ImageDraw.Draw(im)
    d.rectangle([1, 1, 14, 14], outline=rgba(STEEL))
    for k in range(2, 14):
        _put(im, k, k, STEEL_LIGHT)
        _put(im, 15 - k, k, STEEL_LIGHT)
    d.rectangle([6, 12, 9, 14], fill=rgba((18, 24, 34)))
    _row(im, 13, 7, 8, shade(HOLO, 1.0))
    bevel(im, STEEL_LIGHT, STEEL_DARK)
    return im


def tex_arm_end():
    """干渉計の腕の上と下: 鋼の板に、脚を受ける四角い受け金と4つの鋲。"""
    im = noise_fill(16, STEEL, 74, 3)
    d = ImageDraw.Draw(im)
    d.rectangle([4, 4, 11, 11], fill=rgba(STEEL_DARK), outline=rgba(STEEL_LIGHT))
    d.rectangle([6, 6, 9, 9], fill=rgba((26, 30, 40)))
    for p in ((2, 2), (13, 2), (2, 13), (13, 13)):
        _put(im, p[0], p[1], STEEL_LIGHT)
    bevel(im, STEEL_LIGHT, STEEL_DARK)
    return im


# 架台（アンテナの架台）。横の絵は立面（行 = 高さ。v = 16 - y）で、各段の部品の行に、その部品の見た目を描く
MOUNT_BASE, MOUNT_COLUMN, MOUNT_TABLE, MOUNT_YOKE = (1, 0, 1, 15, 3, 15), (5, 3, 5, 11, 9, 11), (2, 9, 2, 14, 12, 14), 12


def tex_mount_side():
    """架台の横: 下から、ボルトの並ぶ暗い台（行13〜15）、柱（行7〜12。点検の窓）、明るい回転台（行4〜6）、皿を抱える腕（行0〜3）。"""
    im = Image.new('RGBA', (16, 16), rgba(STEEL))
    for y in range(13, 16):
        _row(im, y, 0, 15, STEEL_DARK)
    _row(im, 13, 0, 15, STEEL)
    for x in (2, 5, 10, 13):
        _put(im, x, 14, STEEL_LIGHT)
    for y in range(7, 13):
        _row(im, y, 0, 15, STEEL)
        _put(im, 5, y, STEEL_LIGHT)
        _put(im, 10, y, STEEL_DARK)
    for y in (8, 9, 10):
        _row(im, y, 7, 8, (26, 30, 40))
    _put(im, 7, 9, shade(HOLO, 0.9))
    for y in range(4, 7):
        _row(im, y, 0, 15, STEEL_LIGHT)
    _row(im, 4, 0, 15, shade(STEEL_LIGHT, 1.15))
    _row(im, 6, 0, 15, STEEL)
    for y in range(0, 4):
        _row(im, y, 0, 15, WHITE)
    _row(im, 0, 0, 15, shade(WHITE, 1.08))
    for x in range(16):
        _put(im, x, 3, shade(WHITE, 0.8))
    for x in (2, 3, 12, 13, 7, 8):
        _put(im, x, 1, shade(WHITE, 0.86))
    return im


def tex_mount_top():
    """架台の上: 回転台の明るい輪と、軸受けの暗い輪、まわりの鋲。腕の上（白）は四隅の外に出ないので、絵の左右の端の帯に描く。"""
    im = noise_fill(16, STEEL_LIGHT, 76, 3)
    px = im.load()
    for y in range(16):
        for x in range(16):
            r = math.hypot(x + 0.5 - 8, y + 0.5 - 8)
            if 3.0 <= r < 4.2:
                px[x, y] = rgba(STEEL_DARK)
            elif r < 3.0:
                px[x, y] = rgba(STEEL)
            elif r >= 6.2:
                px[x, y] = rgba(STEEL)
    for a in range(8):
        t = a * math.pi / 4
        _put(im, int(8 + math.cos(t) * 5.2), int(8 + math.sin(t) * 5.2), STEEL_DARK)
    for y in range(6, 10):
        for x in (2, 3, 12, 13):
            _put(im, x, y, WHITE)
    _put(im, 7, 7, shade(HOLO, 0.8))
    return im


def tex_mast_side():
    """支柱の横: 上下の首輪（行0〜1・14〜15）、あいだの白い柱に、銅色の信号の線と、点検の足掛け。"""
    im = Image.new('RGBA', (16, 16), rgba(WHITE))
    for y in (0, 1, 14, 15):
        _row(im, y, 0, 15, STEEL)
    _row(im, 0, 0, 15, STEEL_LIGHT)
    _row(im, 14, 0, 15, STEEL_LIGHT)
    for y in range(2, 14):
        _put(im, 6, y, shade(WHITE, 1.06))
        _put(im, 9, y, shade(WHITE, 0.82))
        _put(im, 8, y, (190, 112, 60))
    for y in (4, 7, 10):
        _row(im, y, 6, 7, shade(WHITE, 0.72))
    return im


def tex_mast_top():
    """支柱の上と下: 首輪の板と、信号の線の通る穴。"""
    im = noise_fill(16, STEEL, 77, 3)
    d = ImageDraw.Draw(im)
    d.rectangle([5, 5, 10, 10], outline=rgba(STEEL_LIGHT))
    d.rectangle([7, 7, 8, 8], fill=rgba((24, 28, 38)))
    _put(im, 8, 8, (190, 112, 60))
    return im


def tex_receiver_side():
    """電波受信機の横: 上から、アンテナの突起（行0〜1）、ふた（行2〜3）、増幅器の箱（行4〜9。水色の灯）、受ける口の朝顔（行10〜13）、
    先の給電部（行14〜15）。"""
    im = Image.new('RGBA', (16, 16), rgba(WHITE))
    _row(im, 0, 0, 15, STEEL_LIGHT)
    _row(im, 1, 0, 15, STEEL)
    for y in (2, 3):
        _row(im, y, 0, 15, STEEL_LIGHT if y == 2 else STEEL)
    for y in range(4, 10):
        _row(im, y, 0, 15, WHITE)
        _put(im, 5, y, shade(WHITE, 1.05))
        _put(im, 10, y, shade(WHITE, 0.8))
    _row(im, 6, 7, 8, (26, 30, 40))
    _put(im, 7, 6, shade(HOLO, 1.0))
    _row(im, 8, 6, 9, shade(WHITE, 0.78))
    for y in range(10, 14):
        _row(im, y, 0, 15, STEEL_LIGHT if y == 10 else STEEL)
    for x in range(4, 12, 2):
        _put(im, x, 12, STEEL_DARK)
    for y in (14, 15):
        _row(im, y, 0, 15, STEEL_DARK)
    _row(im, 14, 6, 9, STEEL)
    return im


def tex_receiver_top():
    """電波受信機の上（空を向くふた）: 白いふたに、まん中のアンテナの根もとと、空を見張る水色の窓。"""
    im = noise_fill(16, WHITE, 78, 3)
    d = ImageDraw.Draw(im)
    d.rectangle([3, 3, 12, 12], outline=rgba(shade(WHITE, 0.8)))
    d.rectangle([6, 6, 9, 9], fill=rgba(STEEL))
    d.rectangle([7, 7, 8, 8], fill=rgba(STEEL_LIGHT))
    for p in ((4, 4), (11, 4), (4, 11), (11, 11)):
        _put(im, p[0], p[1], shade(HOLO, 0.9))
    return im


def tex_receiver_bottom():
    """電波受信機の下（皿を向く朝顔の口）: 暗い口の奥に、水色の検波器の輪。"""
    im = Image.new('RGBA', (16, 16), rgba(STEEL))
    px = im.load()
    for y in range(16):
        for x in range(16):
            r = math.hypot(x + 0.5 - 8, y + 0.5 - 8)
            if r < 3.6:
                px[x, y] = rgba(shade(HOLO, 0.45 + 0.5 * (1 - r / 3.6)))
            elif r < 6.4:
                px[x, y] = rgba((18, 22, 32))
    _put(im, 7, 7, (235, 250, 255))
    return im


# ---------------------------------------------------------------- 組み上がった電波望遠鏡の絵（ObservatoryRenderer）
# 描き手は、1ブロックに絵1枚（16ドット）を当てて、長さのぶんだけ縦にくり返して貼る（絵はくり返しの貼り方で読まれる）。
# 棒の面の幅は絵のまん中に寄せる（幅 w ドットの面は、横 8 - w/2 〜 8 + w/2 を使う）ので、模様はまん中から左右へ対称に描く。
SCOPE_WHITE = (238, 241, 245)
SCOPE_STEEL = (122, 131, 148)
SCOPE_STEEL_LIGHT = (164, 173, 188)
SCOPE_DARK = (58, 64, 76)
COPPER = (190, 112, 60)


def _noise(base, seed, spread=3):
    return noise_fill(16, base, seed, spread)


def tex_scope_column():
    """柱と中心の軸受け（面の幅 8 ドット = 横 4..11）: 鋼の板。1ブロックごとの継ぎ目（行15の陰と行0の光）、上下の鋲、まん中の溝、
    面の両端の明暗の縁。軸受けの円柱では横に回して貼るので、16 ドットごとに縁の線が板の継ぎ目になる。"""
    im = _noise(SCOPE_STEEL, 401)
    _row(im, 0, 0, 15, SCOPE_STEEL_LIGHT)
    _row(im, 15, 0, 15, shade(SCOPE_STEEL, 0.72))
    for y in range(1, 15):
        _put(im, 4, y, shade(SCOPE_STEEL, 1.18))
        _put(im, 11, y, shade(SCOPE_STEEL, 0.8))
        if 3 <= y <= 12:
            _put(im, 7, y, shade(SCOPE_STEEL, 0.78))
            _put(im, 8, y, shade(SCOPE_STEEL, 0.9))
    for y in (2, 13):
        for x in (5, 10):
            _put(im, x, y, SCOPE_STEEL_LIGHT)
            _put(im, x, y + 1 if y == 2 else y - 1, shade(SCOPE_STEEL, 0.7))
    return im


def tex_scope_mast():
    """受信機の支柱（面の幅 4 ドット = 横 6..9）: 白い柱に銅色の信号の線（横 8）、半ブロックごとの首輪（行0〜1・8〜9）と足掛け。"""
    im = Image.new('RGBA', (16, 16), rgba(SCOPE_WHITE))
    for y in range(16):
        _put(im, 6, y, shade(SCOPE_WHITE, 1.04))
        _put(im, 8, y, COPPER)
        _put(im, 9, y, shade(SCOPE_WHITE, 0.82))
    for y in (0, 8):
        _row(im, y, 0, 15, SCOPE_STEEL_LIGHT)
        _row(im, y + 1, 0, 15, SCOPE_STEEL)
    for y in (4, 12):
        _row(im, y, 6, 7, shade(SCOPE_WHITE, 0.7))
    return im


def tex_scope_dark():
    """台・受信機のふた・受け金・裏の肋（暗い鋼）: 4 ドットおきの鋲の並びと、1ブロックごとの継ぎ目。"""
    im = _noise(SCOPE_DARK, 402)
    _row(im, 15, 0, 15, shade(SCOPE_DARK, 0.7))
    _row(im, 0, 0, 15, shade(SCOPE_DARK, 1.2))
    for y in (3, 11):
        for x in range(1, 16, 4):
            _put(im, x, y, SCOPE_STEEL)
            _put(im, x, y + 1, shade(SCOPE_DARK, 0.65))
    return im


def tex_scope_turntable():
    """回転台（面の幅 12 ドット）: 明るい鋼の歯車の歯（2 ドットおきの縦の陰）と、4 行ごとの光の筋。"""
    im = _noise(SCOPE_STEEL_LIGHT, 403, 2)
    for y in range(16):
        for x in range(0, 16, 2):
            if y % 4 != 0:
                _put(im, x, y, shade(SCOPE_STEEL_LIGHT, 0.82))
        if y % 4 == 0:
            _row(im, y, 0, 15, shade(SCOPE_STEEL_LIGHT, 1.12))
        if y % 4 == 3:
            _row(im, y, 0, 15, shade(SCOPE_STEEL_LIGHT, 0.7))
    return im


def tex_scope_receiver():
    """受信機の箱（面の幅 6 ドット = 横 5..10。高さは 10 ドットほどで、上の端が行0）: 首輪（行0〜1）、白い箱に水色の灯（行4〜5）、
    下の帯（行10〜11）、面の両端の明暗の縁。"""
    im = Image.new('RGBA', (16, 16), rgba(SCOPE_WHITE))
    for y in range(16):
        _put(im, 5, y, shade(SCOPE_WHITE, 1.04))
        _put(im, 10, y, shade(SCOPE_WHITE, 0.8))
    _row(im, 0, 0, 15, SCOPE_STEEL_LIGHT)
    _row(im, 1, 0, 15, SCOPE_STEEL)
    _row(im, 4, 7, 8, shade(HOLO, 1.0))
    _row(im, 5, 7, 8, shade(HOLO, 0.7))
    _row(im, 7, 6, 9, shade(SCOPE_WHITE, 0.78))
    _row(im, 10, 0, 15, SCOPE_STEEL_LIGHT)
    _row(im, 11, 0, 15, SCOPE_STEEL)
    return im


def tex_scope_leg():
    """受信機を支える脚（面の幅 1 ドット = 横 7〜8 の半分ずつ。どちらも同じ色にする）: 6 行ごとの継ぎ手（明るい行と暗い行）。"""
    im = _noise(SCOPE_STEEL, 404, 2)
    for y in range(16):
        if y % 6 == 4:
            _row(im, y, 0, 15, SCOPE_STEEL_LIGHT)
        elif y % 6 == 5:
            _row(im, y, 0, 15, SCOPE_DARK)
        else:
            _row(im, y, 7, 8, im.getpixel((7, y))[:3])
    return im


def tex_scope_rim():
    """皿の縁の輪（横に回して貼る。面の高さは 2 ドットほどで、行 7〜8 あたりを使う）: 8 ドットごとの継ぎ目と鋲。"""
    im = _noise(SCOPE_STEEL_LIGHT, 405, 2)
    for x in range(16):
        for y in range(16):
            if x % 8 == 0:
                _put(im, x, y, SCOPE_DARK)
            elif x % 8 == 1:
                _put(im, x, y, shade(SCOPE_STEEL_LIGHT, 1.14))
    for x in (4, 12):
        _put(im, x, 7, shade(SCOPE_STEEL_LIGHT, 0.6))
        _put(im, x, 8, shade(SCOPE_STEEL_LIGHT, 0.75))
    return im


SCOPE_TEXTURES = {'column': tex_scope_column, 'mast': tex_scope_mast, 'dark': tex_scope_dark, 'turntable': tex_scope_turntable,
                  'receiver': tex_scope_receiver, 'leg': tex_scope_leg, 'rim': tex_scope_rim}


def tex_core_side():
    """コアの横: 白い外装の機械室に、放熱の細い溝と、水色の動作の帯。"""
    im = noise_fill(16, WHITE, 79, 3)
    for y in (3, 5, 7):
        _row(im, y, 3, 12, shade(WHITE, 0.72))
    _row(im, 11, 2, 13, (26, 30, 40))
    _row(im, 11, 5, 10, shade(HOLO, 0.75))
    bevel(im, shade(WHITE, 1.08), shade(WHITE, 0.7))
    return im


def tex_core_top():
    """コアの上: 架台の台を受ける、鋲の並ぶ受け座。"""
    im = noise_fill(16, WHITE, 80, 3)
    d = ImageDraw.Draw(im)
    d.rectangle([1, 1, 14, 14], outline=rgba(STEEL))
    d.rectangle([3, 3, 12, 12], fill=rgba(STEEL_DARK))
    for p in ((2, 2), (13, 2), (2, 13), (13, 13)):
        _put(im, p[0], p[1], STEEL_LIGHT)
    return im


def tex_core_bottom():
    """コアの下: 電力を受ける差し込み口（銅の端子と黄色の縁）。"""
    im = noise_fill(16, STEEL, 81, 3)
    d = ImageDraw.Draw(im)
    d.rectangle([4, 4, 11, 11], fill=rgba(STEEL_DARK), outline=rgba((232, 176, 48)))
    for p in ((6, 6), (9, 6), (6, 9), (9, 9)):
        _put(im, p[0], p[1], (210, 130, 70))
    bevel(im, STEEL_LIGHT, STEEL_DARK)
    return im


def tex_core_front(on):
    """コアの正面: 白い外装に、電波の強さの画面（動いているあいだは水色の山と、流れる滝の模様）。"""
    im = tex_core_side()
    d = ImageDraw.Draw(im)
    d.rectangle([2, 2, 13, 11], fill=rgba((8, 12, 22) if on else (16, 18, 26)))
    peaks = [1, 2, 1, 3, 6, 3, 2, 1, 2, 4, 2, 1]
    for k, h in enumerate(peaks):
        x = 2 + k
        for y in range(11 - h, 11):
            _put(im, x, y, shade(HOLO, 0.55 + 0.08 * (y - (11 - h))) if on else (52, 58, 72))
    if on:
        for y in (3, 5):
            for x in range(2, 14):
                if (x * 7 + y * 3) % 5 < 2:
                    _put(im, x, y, shade(VIOLET, 0.6))
    d.rectangle([3, 13, 12, 14], fill=rgba(shade(HOLO, 0.9) if on else (44, 50, 62)))
    return im


def observatory_core(on):
    tx = {'side': 'observatory_core_side', 'top': 'observatory_core_top', 'bottom': 'observatory_core_bottom',
          'front': 'observatory_core_front_on' if on else 'observatory_core_front'}
    els = [box((0, 0, 0), (16, 16, 16), 'side', faces=('east', 'south', 'west', 'up', 'down'), per_face={'up': 'top', 'down': 'bottom'}),
           box((0, 0, 0), (16, 16, 16), 'front', faces=('north',), glow=on)]
    return model(tx, els, 'observatory_core_side')


def cube(texture):
    return {'parent': 'minecraft:block/cube_all', 'textures': {'all': f'{MODID}:block/{texture}'}}


def arm():
    tx = {'side': 'interferometer_arm', 'end': 'interferometer_arm_end'}
    return model(tx, [box((0, 0, 0), (16, 16, 16), 'side', per_face={'up': 'end', 'down': 'end'})], 'interferometer_arm')


SIDES = ('north', 'east', 'south', 'west')


def mount():
    """台・柱・回転台・皿を抱える2本の腕（触れ合う面どうしは描かない）。"""
    tx = {'side': 'telescope_mount_side', 'top': 'telescope_mount_top', 'dark': 'telescope_mast_top'}
    bx0, by0, bz0, bx1, by1, bz1 = MOUNT_BASE
    cx0, cy0, cz0, cx1, cy1, cz1 = MOUNT_COLUMN
    tx0, ty0, tz0, tx1, ty1, tz1 = MOUNT_TABLE
    els = [box((bx0, by0, bz0), (bx1, by1, bz1), 'side', per_face={'up': 'top', 'down': 'dark'}),
           box((cx0, cy0, cz0), (cx1, cy1, cz1), 'side', faces=SIDES),
           box((tx0, ty0, tz0), (tx1, ty1, tz1), 'side', per_face={'up': 'top', 'down': 'dark'})]
    for x in (2, 12):
        els.append(box((x, MOUNT_YOKE, 6), (x + 2, 16, 10), 'side', faces=UP_SIDES, per_face={'up': 'top'}))
    return model(tx, els, 'telescope_mount_side')


def tube():
    """アンテナの支柱: 下の首輪・柱・上の首輪（柱の上下の面は首輪に触れるので描かない）。"""
    tx = {'side': 'telescope_mast_side', 'top': 'telescope_mast_top'}
    return model(tx, [box((5, 0, 5), (11, 2, 11), 'side', per_face={'up': 'top', 'down': 'top'}),
                      box((6, 2, 6), (10, 14, 10), 'side', faces=SIDES),
                      box((5, 14, 5), (11, 16, 11), 'side', per_face={'up': 'top', 'down': 'top'})], 'telescope_mast_side')


def objective():
    """電波受信機: 先の給電部・朝顔の口・増幅器の箱・ふた・アンテナの突起（下から）。"""
    tx = {'side': 'telescope_receiver_side', 'top': 'telescope_receiver_top', 'bottom': 'telescope_receiver_bottom'}
    return model(tx, [
        box((6, 0, 6), (10, 2, 10), 'side', faces=SIDES + ('down',), per_face={'down': 'bottom'}),
        box((4, 2, 4), (12, 6, 12), 'side', per_face={'up': 'top', 'down': 'bottom'}),
        box((5, 6, 5), (11, 12, 11), 'side', faces=SIDES),
        box((3, 12, 3), (13, 14, 13), 'side', per_face={'up': 'top', 'down': 'top'}),
        box((7, 14, 7), (9, 16, 9), 'side', faces=UP_SIDES, per_face={'up': 'top'}),
    ], 'telescope_receiver_side')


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
    for name, im in {'observatory_deck': tex_deck(), 'interferometer_arm': tex_arm(), 'interferometer_arm_end': tex_arm_end(),
                     'telescope_mount_side': tex_mount_side(), 'telescope_mount_top': tex_mount_top(),
                     'telescope_mast_side': tex_mast_side(), 'telescope_mast_top': tex_mast_top(),
                     'telescope_receiver_side': tex_receiver_side(), 'telescope_receiver_top': tex_receiver_top(),
                     'telescope_receiver_bottom': tex_receiver_bottom(), 'observatory_core_side': tex_core_side(),
                     'observatory_core_top': tex_core_top(), 'observatory_core_bottom': tex_core_bottom(),
                     'observatory_core_front': tex_core_front(False), 'observatory_core_front_on': tex_core_front(True)}.items():
        art16.save(im, tb / f'{name}.png')
    for name, make in SCOPE_TEXTURES.items():
        art16.save(make(), assets / 'textures' / 'entity' / 'telescope' / f'{name}.png')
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
