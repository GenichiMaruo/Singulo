"""遺構のアンドロイドのテクスチャ（128×64）。

部品の配置は src/main/java/.../client/AndroidModel.createLayer と同じ。3体で形は共通で、髪・光の色・武器だけが違う。
共通の目印: 白い陶磁の外装、黒いインナー、右のこめかみのセンサーの羽、胸の発光ライン、スカートの裾の発光ライン。
"""
import json
import random

import attire_content

# 名前: (u, v, 幅, 高さ, 奥行き)
ANDROID_PARTS = {
    'head': (0, 0, 8, 8, 7),
    'hair': (30, 0, 8, 8, 7),
    'back_hair': (60, 0, 9, 9, 2),
    'side_lock_l': (82, 0, 1, 8, 2),
    'side_lock_r': (88, 0, 1, 4, 2),
    'ponytail': (94, 0, 2, 7, 2),
    'ahoge': (10, 48, 1, 3, 2),
    'fin': (106, 0, 1, 3, 3),
    'neck': (114, 0, 2, 2, 2),
    'torso': (0, 16, 6, 8, 3),
    'chest': (18, 16, 6, 3, 1),
    'pelvis': (32, 16, 7, 3, 4),
    'skirt_front': (54, 16, 8, 5, 1),
    'skirt_back': (72, 16, 8, 6, 1),
    'skirt_side': (90, 16, 1, 5, 5),
    'skirt_tail': (102, 16, 1, 8, 3),
    'thigh_l': (0, 32, 3, 6, 3),
    'thigh_r': (12, 32, 3, 6, 3),
    'shin_l': (24, 32, 3, 6, 3),
    'shin_r': (36, 32, 3, 6, 3),
    'arm_l': (48, 32, 2, 5, 2),
    'arm_r': (56, 32, 2, 5, 2),
    'forearm_l': (64, 32, 2, 5, 2),
    'gauntlet': (72, 32, 3, 5, 3),
    'pad': (84, 32, 3, 2, 4),
    'blade': (98, 32, 1, 13, 2),
    'blade_tip': (104, 32, 1, 2, 1),
    'thruster': (0, 48, 2, 3, 2),
    'whip_handle': (110, 32, 1, 4, 1),
    'armor_chest': (110, 40, 6, 3, 1),
    'armor_pad': (110, 46, 3, 1, 4),
    'hilt': (114, 32, 1, 4, 1),
    'guard': (118, 32, 3, 1, 1),
    'backpack': (16, 44, 6, 6, 3),
    'pocket': (36, 44, 4, 3, 1),
    'strap': (48, 44, 1, 1, 4),
    'battery': (16, 54, 2, 3, 2),
}

# 型ごとの色。hair: 髪（明・影・深い影）、streak: ひと房（またはインナー）の色、accent: 光の色、iris: 瞳（深・明）
# mirror: 長い房・サイドテール・前髪のひと房が体の右側（鞭型）。inner: 髪の内側（後ろ髪の裏・房の内側）を streak の色に。
VARIANTS = {
    'blade_android': {
        'hair': ((238, 241, 247), (208, 215, 229), (178, 188, 208)),
        'streak': ((126, 216, 244), (84, 182, 222)),
        'accent': (120, 225, 255),
        'iris': ((40, 128, 182), (110, 214, 250)),
        'seed': 31,
    },
    'whip_android': {
        'hair': ((44, 42, 56), (32, 30, 42), (20, 19, 28)),
        'streak': ((236, 92, 178), (184, 58, 140)),
        'accent': (255, 106, 196),
        'iris': ((150, 40, 120), (250, 122, 210)),
        'seed': 37,
        'mirror': True,
        'inner': True,
    },
    'saber_android': {
        'hair': ((226, 230, 238), (192, 198, 212), (160, 166, 182)),
        'streak': ((242, 202, 98), (204, 160, 58)),
        'accent': (255, 196, 90),
        'iris': ((168, 108, 28), (255, 212, 112)),
        'seed': 41,
    },
    # 斧型「アルマ」: 赤銅の髪に朱色のひと房
    'axe_android': {
        'hair': ((186, 102, 70), (150, 76, 50), (112, 54, 36)),
        'streak': ((255, 112, 70), (214, 74, 44)),
        'accent': (255, 110, 64),
        'iris': ((150, 52, 30), (255, 144, 96)),
        'seed': 43,
    },
    # 射撃型「シエル」: 薄い青の髪に、深い青のひと房と、淡い水緑の光（組み立て式のレールガンと片手の小型銃）
    'gunner_android': {
        'hair': ((204, 228, 246), (168, 202, 232), (132, 168, 208)),
        'streak': ((92, 150, 222), (62, 116, 192)),
        'accent': (110, 240, 210),
        'iris': ((30, 118, 140), (120, 236, 222)),
        'seed': 53,
        'inner': True,
    },
    # 刀型「ルージュ」: 黒髪に紅のインナーカラーと、紅の光（背中の鞘に納めた刀）
    'katana_android': {
        'hair': ((44, 38, 46), (30, 26, 32), (18, 15, 20)),
        'streak': ((214, 44, 66), (160, 26, 46)),
        'accent': (255, 58, 84),
        'iris': ((150, 20, 42), (255, 96, 112)),
        'seed': 59,
        'inner': True,
    },
    # 放電型「エクレール」: 濃い鋼灰色の髪に、電光の黄色のインナーカラーと、レモン寄りの白黄の光
    # （腰の機械から両腕の放電籠手へケーブルがつながる。籠手と機械は描画で出す）
    'spark_android': {
        'hair': ((78, 82, 94), (58, 62, 72), (40, 43, 52)),
        'streak': ((240, 226, 72), (198, 182, 40)),
        'accent': (244, 242, 90),
        'iris': ((140, 120, 24), (250, 240, 130)),
        'seed': 61,
        'inner': True,
    },
    # 換装型「ルナール」: 薄緑の髪に白のインナーカラーと、九尾と同じ青白い光（狐の耳のセンサーと、腰の機械の尾は描画で出す）
    'shift_android': {
        'hair': ((198, 234, 200), (164, 210, 170), (128, 180, 140)),
        'streak': ((246, 250, 246), (214, 228, 218)),
        'accent': (150, 230, 255),
        'iris': ((40, 140, 120), (140, 236, 214)),
        'seed': 67,
        'inner': True,
    },
    # 支援型「メリス」（0.26.0）: 淡い桜色の髪に、ミントのインナーカラーとミントの光
    # （救護の背嚢の十字と修理ドローンの巣、右手の癒しの立方体は描画で出す）
    'medic_android': {
        'hair': ((246, 214, 222), (226, 188, 200), (200, 160, 176)),
        'streak': ((140, 232, 190), (98, 196, 156)),
        'accent': (124, 255, 192),
        'iris': ((40, 140, 104), (140, 246, 200)),
        'seed': 71,
        'inner': True,
    },
    # 大鎌型「エクリプス」: 白銀の髪に黒のインナーカラーと、日食の縁の白い光（黒い光輪と大鎌は描画で出す）
    'scythe_android': {
        'hair': ((242, 240, 246), (218, 215, 226), (172, 167, 184)),
        'streak': ((34, 30, 42), (20, 18, 26)),
        'accent': (255, 244, 222),
        'iris': ((112, 78, 22), (246, 196, 92)),
        'seed': 73,
        'inner': True,
    },
    # ビット型「ノクス」: 紺の髪に菫のひと房
    'bit_android': {
        'hair': ((50, 58, 98), (36, 42, 76), (24, 28, 54)),
        'streak': ((176, 128, 255), (136, 92, 220)),
        'accent': (176, 128, 255),
        'iris': ((84, 62, 176), (204, 176, 255)),
        'seed': 47,
        'mirror': True,
    },
}

SKIN = (255, 236, 228)
SKIN_SH = (238, 214, 206)
BLUSH = (246, 186, 194)
CERAMIC = (240, 242, 246)
CERAMIC_SH = (208, 213, 223)
CERAMIC_DEEP = (176, 182, 196)
SUIT = (38, 42, 56)
SUIT_HI = (60, 66, 84)
WHITE = (252, 253, 255)


def faces(u, v, w, h, d):
    """立方体の展開図の各面（x0, y0, x1, y1。右と下は含まない）。side_a は体の右（-X）、side_b は左（+X）、front は正面（-Z）。"""
    return {
        'up': (u + d, v, u + d + w, v + d),
        'down': (u + d + w, v, u + d + 2 * w, v + d),
        'side_a': (u, v + d, u + d, v + d + h),
        'front': (u + d, v + d, u + d + w, v + d + h),
        'side_b': (u + d + w, v + d, u + 2 * d + w, v + d + h),
        'back': (u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h),
    }


def textures(te, save):
    from PIL import Image
    for name, pal in VARIANTS.items():
        base, glow = paint(pal, Image)
        save(base, te / f'{name}.png')
        save(glow, te / f'{name}_glow.png')
        for tag, tint in UPGRADE_TINTS.items():
            up_base, up_glow = upgraded(base, glow, pal, tint)
            save(up_base, te / f'{name}_{tag}.png')
            save(up_glow, te / f'{name}_{tag}_glow.png')
    save(gunner_charge(VARIANTS['gunner_android'], Image), te / 'gunner_android_charge.png')
    for stage in range(len(KATANA_SURGE)):
        save(katana_surge(VARIANTS['katana_android'], stage, Image), te / f'katana_android_surge_{stage}.png')
    for stage in range(len(KATANA_SURGE)):
        save(katana_surge(VARIANTS['spark_android'], stage, Image, node=(255, 255, 220)), te / f'spark_android_surge_{stage}.png')
    save(shield_hex(Image), te / 'android_shield_hex.png')
    save(shield_collapsar(Image), te / 'android_shield_collapsar.png')


# 改良したアンドロイドの光の色（改良台の段数の印と同じ。1〜3段は菫、4〜6段は橙）。Java は AndroidRenderer.Variant.textures
UPGRADE_TINTS = {'improved': (180, 140, 255), 'collapsar': (255, 154, 74)}


def upgraded(base, glow, pal, tint):
    """改良したアンドロイドの絵: 籠手の上の縁と肩当ての下の縁を tint で光らせる。

    服の光の線と目の光は型の色のまま（型ごとの個性を残す）。eyes の描き方は下の絵に光を足すので、下の絵も同じ色に塗る。
    """
    base, glow = base.copy(), glow.copy()

    def lit(x, y):
        base.putpixel((x, y), tint + (255,))
        glow.putpixel((x, y), tint + (255,))

    f = faces(*ANDROID_PARTS['gauntlet'])
    for k in ('front', 'back', 'side_a', 'side_b'):
        x0, y0, x1, _ = f[k]
        for x in range(x0, x1):
            lit(x, y0)
    f = faces(*ANDROID_PARTS['pad'])
    for k in ('front', 'back', 'side_b'):          # 外の面（side_a）は段数の印を描くので空ける
        x0, _, x1, y1 = f[k]
        for x in range(x0, x1):
            lit(x, y1 - 1)
    return base, glow


def shield_hex(Image):
    """装甲板 Mk2 のエネルギーシールドの模様（足し合わせで描くので、黒は透ける）: 六角の格子の細い線と、ところどころ明るい節。
    色は描画でかけるので、白の濃淡で描く。格子の周期を絵の幅・高さに合わせて、上下左右につながる（流れても継ぎ目が出ない）。"""
    import math
    w, h = 64, 28
    cw, ch = 8.0, 7.0                           # 六角の横の間隔と段の間隔（ほぼ正六角形。1段おきに半分ずらす。4段で高さ1つ分）
    centers = [(i * cw + (cw / 2 if j % 2 else 0), j * ch) for j in range(int(h / ch)) for i in range(int(w / cw))]
    im = Image.new('RGB', (w, h), (0, 0, 0))
    px = im.load()

    def wrap(d, size):
        return (d + size / 2) % size - size / 2

    for y in range(h):
        for x in range(w):
            ds = sorted(math.hypot(wrap(x + 0.5 - cx, w), wrap(y + 0.5 - cy, h)) for cx, cy in centers)
            edge = max(0.0, 1 - (ds[1] - ds[0]) / 1.6)      # 2つの中心からの距離が近い所が、六角の辺
            v = int(150 * edge)
            px[x, y] = (v, v, v)
    for (x, y) in ((4, 3), (20, 10), (36, 17), (52, 24), (12, 24), (44, 3)):
        px[x, y] = (230, 230, 230)                  # ところどころ明るい節
    return im


def shield_collapsar(Image):
    """装甲板 Mk3（コラプサー）のエネルギーシールドの模様: 降着円盤のような、斜めに流れる光の筋と、ゆらぐ明るい粒。
    白の濃淡で描き、色は描画でかける。上下左右につながる。"""
    import math
    rng = random.Random(97)
    w, h = 64, 32
    im = Image.new('RGB', (w, h), (0, 0, 0))
    px = im.load()
    for y in range(h):
        for x in range(w):
            t = (x / w * 2 + y / h) * math.tau          # 斜めの筋（つながるよう、周期を絵の幅・高さに合わせる）
            band = 0.5 + 0.5 * math.sin(t * 3)
            fine = 0.5 + 0.5 * math.sin(t * 7 + math.sin(y / h * math.tau * 2) * 1.5)
            v = int(120 * band ** 3 + 50 * fine ** 6)
            px[x, y] = (v, v, v)
    for _ in range(18):
        x, y = rng.randrange(w), rng.randrange(h)
        px[x, y] = (240, 240, 240)
    return im


# 刀型の紅一閃で、体の継ぎ目に浮き出る光の筋。胸の芯から外へ、3段に分けて浮き出る（段ごとに別の部品。重ならない）
KATANA_SURGE = (
    ('torso', 'chest', 'pelvis', 'neck'),
    ('arm_l', 'arm_r', 'thigh_l', 'thigh_r', 'pad', 'skirt_front', 'skirt_back', 'skirt_side'),
    ('forearm_l', 'gauntlet', 'shin_l', 'shin_r', 'skirt_tail', 'fin'),
)


def katana_surge(pal, stage, Image, node=(255, 214, 220)):
    """刀型の紅一閃の間だけ重ねる、体の光の筋（stage 段目の部品だけ）。放電型の天雷の溜めでも、同じ形の電光の筋を使う。

    部品の縦の面に、回路のような細い筋を1本ずつ: 途中で1ドット横へ折れ、端に明るい節がつく。上下の面には、縁を横切る短い筋。
    """
    rng = random.Random(pal['seed'] * 7 + stage)
    im = Image.new('RGBA', (128, 64), (0, 0, 0, 0))
    r, g, b = pal['accent']
    trace = (r, min(255, g + 40), min(255, b + 40))

    def put(x, y, c):
        im.putpixel((x, y), tuple(c) + (255,))

    for name in KATANA_SURGE[stage]:
        f = faces(*ANDROID_PARTS[name])
        for k in ('front', 'back', 'side_a', 'side_b'):
            x0, y0, x1, y1 = f[k]
            w, h = x1 - x0, y1 - y0
            if w <= 0 or h <= 1:
                continue
            col = x0 + (rng.randrange(1, w - 1) if w > 2 else rng.randrange(w))
            turn = y0 + rng.randrange(1, h) if h > 2 else y1
            side = rng.choice((-1, 1))
            for y in range(y0, y1):
                x = col
                if y >= turn and x0 <= col + side < x1:
                    x = col + side
                    if y == turn:
                        put(col, y, trace)       # 折れ目は2ドットでつなぐ
                put(x, y, trace)
            put(col, y0, node)
            end = col + side if turn < y1 and x0 <= col + side < x1 else col
            put(end, y1 - 1, node)
        for k in ('up', 'down'):
            x0, y0, x1, y1 = f[k]
            if x1 - x0 >= 3 and y1 - y0 >= 2:
                cy = y0 + (y1 - y0) // 2
                for x in range(x0, x1):
                    if (x - x0) % 3 != 2:
                        put(x, cy, trace)
    return im


def gunner_charge(pal, Image):
    """射撃型がレールガンを溜めている間だけ重ねる、髪の光（普段は光らない髪の筋の一部と毛先が、水緑に光る）。"""
    im = Image.new('RGBA', (128, 64), (0, 0, 0, 0))
    accent = pal['accent']
    tip = tuple(min(255, c + 90) for c in accent)

    def put(x, y, c):
        im.putpixel((x, y), tuple(c) + (255,))

    def part(name):
        return faces(*ANDROID_PARTS[name])

    def strands(rect, cols, top, tip_rows=1):
        """髪の面の縦の筋 cols（面の左からの列）を、top 段目から毛先まで光らせる（毛先は明るく）。"""
        x0, y0, x1, y1 = rect
        for c in cols:
            for y in range(y0 + top, y1):
                put(x0 + c, y, tip if y >= y1 - tip_rows else accent)

    # 後ろ髪: 背中側の筋3本と、両側面の筋。裏（頭側）の差し色の縁
    f = part('back_hair')
    strands(f['back'], (2, 5, 8), 3, 2)
    strands(f['side_a'], (0,), 4)
    strands(f['side_b'], (1,), 4)
    x0, y0, x1, y1 = f['down']
    for x in range(x0, x1, 2):
        put(x, y0, tip)
    # 髪の殻の後ろ: 下半分の筋
    f = part('hair')
    strands(f['back'], (2, 5), 4)
    # 横の房とサイドテール: 毛先と、筋1本
    for name in ('side_lock_l', 'side_lock_r'):
        f = part(name)
        for k in ('front', 'back', 'side_a', 'side_b'):
            strands(f[k], (0,), max(0, f[k][3] - f[k][1] - 3), 1)
    f = part('ponytail')
    for k in ('back', 'side_a', 'side_b'):
        strands(f[k], (1 if k == 'back' else 0,), 2, 2)
    # アホ毛の先
    f = part('ahoge')
    for k in ('side_a', 'side_b'):
        x0, y0, x1, y1 = f[k]
        put(x0, y0, tip)
        put(x0 + 1, y0, tip)
    return im


def paint(pal, Image):
    rng = random.Random(pal['seed'])
    base = Image.new('RGBA', (128, 64), (0, 0, 0, 0))
    glow = Image.new('RGBA', (128, 64), (0, 0, 0, 0))
    hair, hair_sh, hair_deep = pal['hair']
    streak, streak_sh = pal['streak']
    mirror = pal.get('mirror', False)
    inner = pal.get('inner', False)
    accent = pal['accent']
    iris_deep, iris = pal['iris']

    def mix(c, k):
        return tuple(max(0, min(255, int(x + k))) for x in c)

    def put(x, y, c, a=255, lit=False):
        base.putpixel((x, y), tuple(c) + (a,))
        if lit:
            glow.putpixel((x, y), tuple(c) + (255,))

    def fill(rect, c, noise=3, a=255):
        x0, y0, x1, y1 = rect
        for y in range(y0, y1):
            for x in range(x0, x1):
                put(x, y, mix(c, rng.randint(-noise, noise)), a)

    def part(name):
        return faces(*ANDROID_PARTS[name])

    def hair_face(rect, strands=True):
        """髪の面: 縦の筋（2ドットおきに影）。"""
        x0, y0, x1, y1 = rect
        for y in range(y0, y1):
            for x in range(x0, x1):
                c = hair_sh if strands and (x - x0) % 3 == 2 else hair
                if y == y1 - 1 and strands:
                    c = hair_sh
                put(x, y, mix(c, rng.randint(-2, 2)))

    def line(rect, c, lit=True):
        x0, y0, x1, y1 = rect
        for y in range(y0, y1):
            for x in range(x0, x1):
                put(x, y, c, lit=lit)

    # ---------------------------------------------------------------- 頭（顔）
    f = part('head')
    for k in ('up', 'back'):
        hair_face(f[k])
    fill(f['down'], SKIN_SH, 2)
    # 頭の横は髪（外側の髪の層の角を抜いたところから、1ドット奥の髪として見える）。あごの角だけ肌
    for k, front_left in (('side_a', False), ('side_b', True)):
        x0, y0, x1, y1 = f[k]
        for y in range(y0, y1):
            for x in range(x0, x1):
                col = x - x0
                jaw = y >= y0 + 6 and ((front_left and col <= 2) or (not front_left and col >= 4))
                put(x, y, SKIN_SH if jaw else mix(hair_sh, rng.randint(-2, 2)))
    # 顔（8×8）: 0〜3段目は前髪の下、4段目は眉（髪の色）、すぐ下の5〜6段目が目、7段目の両端に頬。まつげ・口・鼻は描かない
    fx, fy, _, _ = f['front']
    fill(f['front'], SKIN, 1)
    for y in range(3):
        for x in range(8):
            put(fx + x, fy + y, hair if y < 2 else hair_sh)
    for bx in (1, 5):
        put(fx + bx, fy + 4, hair_deep)
        put(fx + bx + 1, fy + 4, hair_deep)
    for ex in (1, 5):
        put(fx + ex, fy + 5, WHITE, lit=True)
        put(fx + ex + 1, fy + 5, iris_deep, lit=True)
        put(fx + ex, fy + 6, iris, lit=True)
        put(fx + ex + 1, fy + 6, iris, lit=True)
    put(fx + 0, fy + 7, BLUSH)
    put(fx + 7, fy + 7, BLUSH)
    # 外側の髪の層で抜いた角の奥（影を濃くして、凹んで見えるように）
    x0, y0, x1, y1 = f['up']
    for cx, cy in ((x0, y0), (x1 - 1, y0), (x0, y1 - 1), (x1 - 1, y1 - 1)):
        put(cx, cy, hair_deep)
    for k in ('front', 'side_a', 'side_b', 'back'):
        x0, y0, x1, y1 = f[k]
        put(x0, y0, hair_deep)
        put(x1 - 1, y0, hair_deep)

    # ---------------------------------------------------------------- 髪の殻（前髪・横・後ろ・上）
    f = part('hair')
    # 前髪: 眉のすぐ上まで。いちばん下の段は毛先がぎざぎざ
    hx, hy, _, _ = f['front']
    for y in range(4):
        for x in range(8):
            put(hx + x, hy + y, hair if (x + y) % 3 else hair_sh)
    for x in (0, 3, 4):
        put(hx + x, hy + 4, hair_sh)
    # ひと房（光刃型は体の左側、鞭型は右側の前髪）
    sc, tc = (1, 0) if mirror else (6, 7)
    for y in range(4):
        put(hx + sc, hy + y, streak)
    put(hx + tc, hy + 4, streak_sh)
    # 顔の両脇に垂れる毛
    for y in range(5, 7):
        put(hx, hy + y, hair_sh)
        put(hx + 7, hy + y, hair_sh if y < 6 else hair_deep)
    for k, near_front_left in (('side_a', False), ('side_b', True)):
        x0, y0, x1, y1 = f[k]
        hair_face(f[k])
        # 顔に近い下の角は抜く（あごの線と耳）
        for y in range(y0 + 6, y1):
            for x in range(x0, x1):
                col = x - x0
                if (near_front_left and col <= 2) or (not near_front_left and col >= 4):
                    put(x, y, (0, 0, 0), 0)
    hair_face(f['back'])
    x0, y0, x1, y1 = f['up']
    hair_face(f['up'], strands=False)
    for i in range(7):
        put(x0 + min(7, 2 + i // 2), y0 + i, hair_sh)  # 分け目
    # ひと房の続き: 前髪と同じ列を、額の縁（上の面は絵の下端が顔の側）から後ろへ伸ばす
    put(x0 + sc, y1 - 1, streak)
    put(x0 + sc, y1 - 2, streak)
    put(x0 + sc, y1 - 3, streak_sh)
    # 上の角を1ドットずつ抜いて、頭の丸みを出す
    clear = (0, 0, 0)
    x0, y0, x1, y1 = f['up']
    for cx, cy in ((x0, y0), (x1 - 1, y0), (x0, y1 - 1), (x1 - 1, y1 - 1)):
        put(cx, cy, clear, 0)
    for k in ('front', 'side_a', 'side_b', 'back'):
        x0, y0, x1, y1 = f[k]
        put(x0, y0, clear, 0)
        put(x1 - 1, y0, clear, 0)

    # ---------------------------------------------------------------- 後ろ髪・横の房・サイドテール・アホ毛
    f = part('back_hair')
    for k in ('back', 'side_a', 'side_b', 'up'):
        hair_face(f[k])
    # 後ろ髪の裏（頭側）。インナーカラーの型は、ここが差し色になる
    fill(f['front'], streak_sh if inner else hair_deep, 2)
    fill(f['down'], streak if inner else hair_sh, 2)
    if inner:
        for k in ('side_a', 'side_b'):
            x0, y0, x1, y1 = f[k]
            for y in range(y0 + 2, y1):
                put(x0 if k == 'side_b' else x1 - 1, y, streak)
    x0, y0, x1, y1 = f['back']
    for x in range(x0, x1):
        if (x - x0) % 2 == 1:
            put(x, y1 - 1, (0, 0, 0), 0)
    x0, y0, x1, y1 = f['front']
    for x in range(x0, x1):
        if (x - x0) % 2 == 1:
            put(x, y1 - 1, (0, 0, 0), 0)

    for name, tip in (('side_lock_l', True), ('side_lock_r', False)):
        f = part(name)
        for k in f:
            hair_face(f[k], strands=False)
        if inner:
            # 房の内側（顔の側）を差し色に。長い房は左にあれば -X 面、右にあれば +X 面が顔の側
            on_left = (name == 'side_lock_l') != mirror
            fill(f['side_a' if on_left else 'side_b'], streak, 2)
        if tip:
            for k in ('front', 'side_a', 'side_b', 'back'):
                x0, y0, x1, y1 = f[k]
                for x in range(x0, x1):
                    put(x, y1 - 2, streak)
                    put(x, y1 - 1, streak_sh)
            line(f['down'], streak_sh, lit=False)              # 毛先の裏まで色を続ける

    f = part('ponytail')
    for k in f:
        hair_face(f[k])
    for k in ('front', 'side_a', 'side_b', 'back'):
        x0, y0, x1, y1 = f[k]
        for x in range(x0, x1):
            put(x, y0, accent, lit=True)  # 髪留め
            put(x, y1 - 2, streak)
            put(x, y1 - 1, streak_sh)
    x0, y0, x1, y1 = f['up']
    line((x0, y0, x1, y1), accent)
    line(f['down'], streak_sh, lit=False)

    # アホ毛: 横から見て縦3・横2のコの字（下の棒が頭に乗り、前で折り返して、上の棒が後ろへ）。縁の細い面は描かない
    f = part('ahoge')
    for k, front in (('side_a', 1), ('side_b', 0)):
        x0, y0, x1, y1 = f[k]
        for cx in range(2):
            put(x0 + cx, y0, hair)
            put(x0 + cx, y0 + 2, hair_sh)
        put(x0 + front, y0 + 1, hair)

    # ---------------------------------------------------------------- センサーの羽（共通の目印）・首
    f = part('fin')
    for k in f:
        fill(f[k], CERAMIC, 2)
    x0, y0, x1, y1 = f['side_a']
    for x in range(x0, x1):
        put(x, y0 + 1, accent, lit=True)
    put(x0, y0, CERAMIC_SH)
    f = part('neck')
    for k in f:
        fill(f[k], SKIN_SH, 2)
    for k in ('front', 'side_a', 'side_b', 'back'):
        x0, y0, x1, y1 = f[k]
        for x in range(x0, x1):
            put(x, y1 - 1, SUIT)
    x0, y0, x1, y1 = f['front']
    put(x0, y1 - 1, accent, lit=True)

    # ---------------------------------------------------------------- 胴（黒いインナー、陶磁の襟と脇、胸の発光ライン）
    f = part('torso')
    for k in f:
        fill(f[k], SUIT, 3)
    x0, y0, x1, y1 = f['front']
    for x in range(x0, x1):
        put(x, y0, CERAMIC)
    for y in range(y0 + 4, y0 + 7):
        put(x0 + 2 if y % 2 == 0 else x0 + 3, y, accent, lit=True)
    for y in range(y0 + 1, y0 + 4):
        for x in range(x0, x1):
            put(x, y, CERAMIC_SH)
    for k in ('side_a', 'side_b'):
        x0, y0, x1, y1 = f[k]
        for y in range(y0 + 3, y1):
            put(x0 + 1, y, CERAMIC_SH)
    x0, y0, x1, y1 = f['back']
    for y in range(y0 + 1, y0 + 4):
        for x in range(x0 + 1, x1 - 1):
            put(x, y, CERAMIC_DEEP)
    f = part('chest')
    for k in f:
        fill(f[k], CERAMIC, 2)
    x0, y0, x1, y1 = f['front']
    for x in range(x0, x1):
        put(x, y1 - 1, CERAMIC_SH)
    put(x0 + 2, y1 - 1, accent, lit=True)
    put(x0 + 3, y1 - 1, accent, lit=True)
    put(x0 + 4, y0, accent, lit=True)  # 左胸の小さな紋（非対称）

    f = part('pelvis')
    for k in f:
        fill(f[k], SUIT, 3)
    for k in ('front', 'side_a', 'side_b', 'back'):
        x0, y0, x1, y1 = f[k]
        for x in range(x0, x1):
            put(x, y0, CERAMIC)
    x0, y0, x1, y1 = f['front']
    put(x0 + 3, y0, accent, lit=True)

    # ---------------------------------------------------------------- スカート（ひだ、裾の発光ライン）
    def skirt(name, faces_out):
        f = part(name)
        for k in f:
            fill(f[k], SUIT_HI, 2)
        for k in faces_out:
            x0, y0, x1, y1 = f[k]
            for y in range(y0, y1):
                for x in range(x0, x1):
                    c = CERAMIC_SH if (x - x0) % 2 == 1 else CERAMIC
                    if y >= y1 - 2:
                        c = mix(c, -8)
                    put(x, y, mix(c, rng.randint(-2, 2)))
            for x in range(x0, x1):
                put(x, y1 - 1, accent, lit=True)
        for k in ('up',):
            fill(f[k], CERAMIC, 2)

    skirt('skirt_front', ('front',))
    skirt('skirt_back', ('back',))
    skirt('skirt_side', ('side_a', 'side_b'))
    f = part('skirt_tail')
    for k in f:
        fill(f[k], CERAMIC_SH, 2)
    for k in ('side_a', 'side_b'):
        x0, y0, x1, y1 = f[k]
        for y in range(y0, y1):
            put(x0 + 1, y, accent if y > y0 + 1 else CERAMIC, lit=y > y0 + 1)
        for x in range(x0, x1):
            put(x, y1 - 1, CERAMIC_DEEP)

    # ---------------------------------------------------------------- 脚（左は黒いニーハイ、右は素肌にガーター。ブーツ）
    f = part('thigh_l')
    for k in f:
        x0, y0, x1, y1 = f[k]
        for y in range(y0, y1):
            row = y - y0
            for x in range(x0, x1):
                if k in ('up', 'down'):
                    c = SUIT
                elif row < 2:
                    c = SKIN if k == 'front' else SKIN_SH
                elif row == 2:
                    c = accent
                else:
                    c = SUIT if (x - x0) != 1 or k != 'front' else SUIT_HI
                put(x, y, c, lit=(row == 2 and k not in ('up', 'down')))
    f = part('thigh_r')
    for k in f:
        x0, y0, x1, y1 = f[k]
        for y in range(y0, y1):
            row = y - y0
            for x in range(x0, x1):
                c = SKIN if k == 'front' else SKIN_SH
                lit = False
                if row == 1 and k in ('front', 'side_a', 'side_b', 'back'):
                    c, lit = accent, True
                put(x, y, c, lit=lit)
    for name, outer in (('shin_l', 'side_b'), ('shin_r', 'side_a')):
        f = part(name)
        for k in f:
            fill(f[k], CERAMIC, 2)
        for k in ('front', 'side_a', 'side_b', 'back'):
            x0, y0, x1, y1 = f[k]
            for x in range(x0, x1):
                put(x, y0, accent, lit=True)
                put(x, y1 - 1, SUIT)
            if k == 'front':
                put(x0 + 1, y0 + 1, CERAMIC_SH)
                put(x0 + 1, y0 + 2, CERAMIC_SH)
        fill(f['down'], SUIT, 2)
        if name == 'shin_l':
            x0, y0, x1, y1 = f[outer]
            for y in range(y0 + 1, y1 - 1):
                put(x0 + 1, y, accent, lit=True)

    # ---------------------------------------------------------------- 腕（左は素肌と長い手袋、右は黒い袖と籠手）
    f = part('arm_l')
    for k in f:
        fill(f[k], SKIN_SH if k != 'front' else SKIN, 2)
    for k in ('front', 'side_a', 'side_b', 'back'):
        x0, y0, x1, y1 = f[k]
        for x in range(x0, x1):
            put(x, y0 + 2, accent, lit=True)
    f = part('arm_r')
    for k in f:
        fill(f[k], SUIT, 3)
    for k in ('side_a',):
        x0, y0, x1, y1 = f[k]
        for y in range(y0, y1):
            put(x0, y, CERAMIC_SH)
    f = part('forearm_l')
    for k in f:
        fill(f[k], CERAMIC, 2)
    for k in ('front', 'side_a', 'side_b', 'back'):
        x0, y0, x1, y1 = f[k]
        for x in range(x0, x1):
            put(x, y0, accent, lit=True)
            put(x, y1 - 2, CERAMIC_SH)
            put(x, y1 - 1, CERAMIC_SH)
    f = part('gauntlet')
    for k in f:
        fill(f[k], CERAMIC, 2)
    for k in ('front', 'side_a', 'side_b', 'back'):
        x0, y0, x1, y1 = f[k]
        for x in range(x0, x1):
            put(x, y0, SUIT)
            put(x, y1 - 1, SUIT_HI)
    x0, y0, x1, y1 = f['side_a']
    for y in range(y0 + 1, y1 - 1):
        put(x0 + 1, y, accent, lit=True)
        put(x0 + 2, y, CERAMIC_DEEP)
    x0, y0, x1, y1 = f['front']
    put(x0 + 1, y0 + 2, CERAMIC_DEEP)
    fill(f['down'], SUIT_HI, 2)
    f = part('pad')
    for k in f:
        fill(f[k], CERAMIC, 2)
    for k in ('side_a', 'front', 'back'):
        x0, y0, x1, y1 = f[k]
        for x in range(x0, x1):
            put(x, y1 - 1, accent if k == 'side_a' else CERAMIC_SH, lit=k == 'side_a')

    # ---------------------------------------------------------------- 光の刃（半透明。縁ほど明るい）
    for name in ('blade', 'blade_tip'):
        f = part(name)
        for k, (x0, y0, x1, y1) in f.items():
            for y in range(y0, y1):
                along = (y - y0) / max(1, (y1 - y0 - 1))
                for x in range(x0, x1):
                    edge = (x == x0) if k in ('side_a', 'side_b') else True
                    if k in ('front', 'back', 'up', 'down') or edge:
                        c, a = mix(WHITE, -10), 235
                    else:
                        c, a = mix(accent, 30 * along), int(120 + 60 * along)
                    put(x, y, c, a)

    # ---------------------------------------------------------------- 背中のスラスター
    f = part('thruster')
    for k in f:
        fill(f[k], SUIT_HI, 3)
    x0, y0, x1, y1 = f['back']
    for y in range(y0, y1):
        put(x0, y, CERAMIC)
    line(f['down'], accent)
    # ---------------------------------------------------------------- 装甲板（積んだときだけ見える。銀の板に型の色の縁）
    silver, silver_sh = (214, 220, 230), (168, 176, 190)
    f = part('armor_chest')
    for k in f:
        fill(f[k], silver_sh, 2)
    x0, y0, x1, y1 = f['front']
    fill(f['front'], silver, 2)
    for x in range(x0, x1):
        put(x, y1 - 1, accent, lit=True)
    put(x0 + 2, y0 + 1, WHITE)
    put(x0 + 3, y0 + 1, mix(accent, 40), lit=True)
    f = part('armor_pad')
    for k in f:
        fill(f[k], silver_sh if k != 'up' else silver, 2)
    x0, y0, x1, y1 = f['side_b']
    for x in range(x0, x1):
        put(x, y0, accent, lit=True)

    # ---------------------------------------------------------------- バックパック（積んだときだけ見える）
    # 白い陶磁の箱に黒い縁取り。下の面に型の色の光るライン（背中のスラスターの代わり）
    f = part('backpack')
    for k in f:
        fill(f[k], CERAMIC if k in ('back', 'up') else CERAMIC_SH, 2)
    for k in ('back', 'side_a', 'side_b'):
        x0, y0, x1, y1 = f[k]
        for x in range(x0, x1):
            put(x, y0, SUIT_HI)
            put(x, y1 - 1, SUIT)
        for y in range(y0, y1):
            put(x0, y, SUIT_HI)
            put(x1 - 1, y, SUIT_HI)
    x0, y0, x1, y1 = f['back']
    for x in range(x0 + 1, x1 - 1):
        put(x, y1 - 2, accent, lit=True)
    line(f['down'], accent)
    f = part('pocket')
    for k in f:
        fill(f[k], SUIT, 3)
    x0, y0, x1, y1 = f['back']
    for x in range(x0, x1):
        put(x, y0, SUIT_HI)
    put(x0 + 1, y0 + 1, accent, lit=True)
    put(x0 + 2, y0 + 1, accent, lit=True)
    f = part('strap')
    for k in f:
        fill(f[k], SUIT, 3)
    # ---------------------------------------------------------------- バッテリーパック（積んだ数だけ）
    # 銀の筒に黒い端子のふた。後ろの面に、型の色の充電ランプ（2つ）
    f = part('battery')
    for k in f:
        fill(f[k], CERAMIC_SH if k != 'up' else SUIT_HI, 2)
    for k in ('back', 'front', 'side_a', 'side_b'):
        x0, y0, x1, y1 = f[k]
        for x in range(x0, x1):
            put(x, y0, SUIT_HI)
    x0, y0, x1, y1 = f['back']
    put(x0, y0 + 1, accent, lit=True)
    put(x0 + 1, y0 + 1, accent, lit=True)
    put(x0, y0 + 2, mix(accent, -40), lit=True)

    # ---------------------------------------------------------------- 鞭の柄（黒い握りに、光る輪）
    f = part('whip_handle')
    for k in f:
        fill(f[k], SUIT_HI, 3)
    for k in ('front', 'side_a', 'side_b', 'back'):
        x0, y0, x1, y1 = f[k]
        for x in range(x0, x1):
            put(x, y0, CERAMIC)
            put(x, y0 + 2, accent, lit=True)
            put(x, y1 - 1, accent, lit=True)
    line(f['down'], accent)

    # ---------------------------------------------------------------- 光剣の柄（白い握りに金の帯）と鍔
    f = part('hilt')
    for k in f:
        fill(f[k], CERAMIC, 2)
    for k in ('front', 'side_a', 'side_b', 'back'):
        x0, y0, x1, y1 = f[k]
        for x in range(x0, x1):
            put(x, y0 + 1, SUIT)
            put(x, y0 + 2, accent, lit=True)
    f = part('guard')
    for k in f:
        fill(f[k], CERAMIC_SH, 2)
    line(f['up'], accent)
    return base, glow


# ---------------------------------------------------------------- アイテムの絵（16×16）

def item_textures(ti, save):
    """小型クリスタルメモリ（3つの型の色）、アンドロイドキット、無線充電器。"""
    from PIL import Image
    for name, pal in VARIANTS.items():
        kind = name.replace('_android', '')
        if kind in ANIMATED_MEMORIES:
            sheet = ANIMATED_MEMORIES[kind](pal['accent'], Image)
            save(sheet, ti / f'android_memory_{kind}.png')
            (ti / f'android_memory_{kind}.png.mcmeta').write_text(
                json.dumps({'animation': {'frametime': 2, 'interpolate': False}}), encoding='utf-8')
            continue
        save(memory_icon(pal['accent'], Image), ti / f'android_memory_{kind}.png')
    save(decor_grain(Image), ti.parent / 'entity' / 'android_decor_grain.png')
    save(decor_strands(Image), ti.parent / 'entity' / 'android_decor_strands.png')
    save(kit_icon(Image), ti / 'android_kit.png')
    save(kit_icon(Image, 2), ti / 'improved_android_kit.png')
    save(kit_icon(Image, 3), ti / 'collapsar_android_kit.png')
    save(charger_icon(Image), ti / 'android_charger.png')
    save(charger_icon(Image, 2), ti / 'android_charger_2.png')
    save(charger_icon(Image, 3), ti / 'android_charger_3.png')
    save(repair_icon(Image), ti / 'android_repair_kit.png')
    save(plate_icon(Image), ti / 'android_armor_plate.png')
    save(plate_icon(Image, 2), ti / 'android_armor_plate_2.png')
    save(plate_icon(Image, 3), ti / 'android_armor_plate_3.png')
    for iid in WEAPON_MODULES:
        save(module_icon(Image, iid), ti / f'{iid}.png')
    save(wear(upgrade_icon(Image), 11), ti / 'android_transfer_upgrade.png')
    save(wear(production_icon(Image), 13), ti / 'android_production_upgrade.png')
    save(wear(battery_icon(Image), 17), ti / 'android_battery_upgrade.png')
    save(wear(print_unit_icon(Image), 37), ti / 'android_factory_print_unit.png')
    save(wear(backpack_icon(Image), 19), ti / 'android_backpack_upgrade.png')
    save(wear(backpack_icon(Image, 2), 23), ti / 'android_reinforced_backpack_upgrade.png')
    save(wear(backpack_icon(Image, 3), 29), ti / 'android_large_backpack_upgrade.png')
    save(wear(tank_icon(Image), 31), ti / 'android_tank_upgrade.png')
    save(droplet_icon(Image), ti / 'fluid_sample.png')
    save(bubble_icon(Image), ti / 'chemical_sample.png')
    save(wear(gas_tank_icon(Image), 33), ti / 'android_gas_tank_upgrade.png')
    save(wear(dual_tank_icon(Image), 35), ti / 'android_dual_tank_upgrade.png')
    for n, (iid, (base, detail)) in enumerate(accessory_icons(Image).items()):
        # 染めない層（layer1）のあるドットは、染める層（layer0）から抜く。手に持ったときの立体では両方の層の
        # 側面が同じ位置に重なり、ちらつく（Zファイティング）ため。上に重なる絵なので見た目は変わらない
        bp, dp = base.load(), detail.load()
        for y in range(16):
            for x in range(16):
                if dp[x, y][3] > 0:
                    bp[x, y] = (0, 0, 0, 0)
        if iid in CENTERED_ACCESSORIES:
            base, detail = _vcenter_pair(Image, base, detail)
        if iid in FABRIC_ACCESSORIES:
            fabric(base, 41 + n)                       # 布の織り目
        save(wear(base, 41 + n), ti / f'{iid}.png')     # 使い込んだ汚し（染める所も、染めない所も）
        save(wear(detail, 59 + n), ti / f'{iid}_detail.png')
    save(wear(mining_icon(Image), 23), ti / 'android_mining_upgrade.png')
    save(wear(felling_icon(Image), 29), ti / 'android_felling_upgrade.png')
    save(wear(fishing_icon(Image), 31), ti / 'android_fishing_upgrade.png')
    save(wear(farming_icon(Image), 37), ti / 'android_farming_upgrade.png')
    save(card_icon(Image, (90, 190, 120), 'pin', recorded=False), ti / 'work_location_card.png')
    save(card_icon(Image, (90, 190, 120), 'pin'), ti / 'work_location_card_recorded.png')
    save(area_card_icon(Image, 0), ti / 'area_card.png')
    save(area_card_icon(Image, 1), ti / 'area_card_first.png')
    save(area_card_icon(Image, 2), ti / 'area_card_recorded.png')
    save(glasses_icon(Image), ti / 'survey_glasses.png')         # レンズを透かすので、汚しを重ねない
    save(glasses_worn_texture(Image), ti / 'survey_glasses_worn.png')
    save(card_icon(Image, (120, 200, 236), 'recipe'), ti / 'recipe_card.png')
    save(card_icon(Image, (236, 178, 92), 'procedure'), ti / 'procedure_card.png')
    save(program_card_icon(Image), ti / 'program_card.png')


# アニメーションつきのメモリ（隠し型だけ）: 型ごとのコマの描き方。表は下の関数の定義のあと
MEMORY_FRAMES = 16


def animated_memory(accent, Image):
    """アニメーションつきの小型クリスタルメモリ（縦に並べた16コマ）。

    結晶を斜めに光の帯が下から上へ流れ、表示灯がゆっくり明滅する。帯が過ぎた後は、結晶の中に小さな光の粒が残って消える。
    """
    base = memory_icon(accent, Image)
    sheet = Image.new('RGBA', (16, 16 * MEMORY_FRAMES), (0, 0, 0, 0))
    for f in range(MEMORY_FRAMES):
        im = base.copy()
        px = im.load()
        band = 14 - f * 22 / MEMORY_FRAMES          # 帯の位置（x + y の値。下から上へ）
        for y in range(2, 10):
            for x in range(5, 11):
                r, g, b, a = px[x, y]
                d = abs((x * 0.6 + y) - band)
                k = max(0.0, 1 - d / 2.0)
                if k > 0:
                    px[x, y] = (min(255, int(r + (255 - r) * 0.95 * k)), min(255, int(g + (255 - g) * 0.95 * k)),
                                min(255, int(b + (255 - b) * 0.95 * k)), min(255, int(a + 105 * k)))
        # 帯が通った後に残る光の粒
        for i, (x, y) in enumerate(((9, 8), (6, 6), (8, 4), (7, 8))):
            if (f - i * 4) % MEMORY_FRAMES in (1, 2):
                px[x, y] = (255, 255, 255, 230)
        # 表示灯の明滅（明るい8コマ・暗い8コマ）
        lamp = 1.0 if (f // 4) % 2 == 0 else 0.45
        px[11, 11] = tuple(int(c * lamp) for c in accent) + (255,)
        sheet.paste(im, (0, 16 * f))
    return sheet


def katana_memory(accent, Image):
    """刀型のアニメーションつきの小型クリスタルメモリ（縦に並べた16コマ）。

    結晶を右上から左下へ、紅の斬線が一瞬で走り抜け、結晶が紅く明るんでから鎮まる。そのあと、斬線の跡から火の粉のような
    光の粒が立ちのぼって消える。表示灯は鼓動のように2回ずつ明滅する。
    """
    base = memory_icon(accent, Image)
    sheet = Image.new('RGBA', (16, 16 * MEMORY_FRAMES), (0, 0, 0, 0))
    hot = tuple(min(255, c + 110) for c in accent)
    # 斬線の点（右上から左下へ）
    line = [(10, 2), (9, 3), (9, 4), (8, 5), (7, 6), (7, 7), (6, 8), (5, 9)]
    embers = ((9, 0), (7, 3), (6, 6))                 # (x, 立ちのぼり始めるコマ)
    for f in range(MEMORY_FRAMES):
        im = base.copy()
        px = im.load()
        # 斬線: 0〜2コマで走り、3〜6コマで細く消える
        if f <= 6:
            reach = len(line) if f >= 2 else (f + 1) * len(line) // 3
            fade = 1.0 if f <= 3 else 1 - (f - 3) / 4
            for i, (x, y) in enumerate(line[:reach]):
                r, g, b, a = px[x, y]
                core = (255, 255, 255) if f <= 3 else hot
                k = fade
                px[x, y] = (int(r + (core[0] - r) * k), int(g + (core[1] - g) * k), int(b + (core[2] - b) * k), max(a, int(230 * k)))
                for dx in (-1, 1):
                    nx = x + dx
                    if 5 <= nx <= 10:
                        r2, g2, b2, a2 = px[nx, y]
                        kk = 0.55 * k
                        px[nx, y] = (int(r2 + (hot[0] - r2) * kk), int(g2 + (hot[1] - g2) * kk), int(b2 + (hot[2] - b2) * kk),
                                     max(a2, int(200 * kk)))
        # 結晶が紅く明るんでから鎮まる（2〜8コマ）
        if 2 <= f <= 8:
            k = (1 - abs(f - 4) / 4) * 0.45
            for y in range(2, 10):
                for x in range(5, 11):
                    r, g, b, a = px[x, y]
                    px[x, y] = (min(255, int(r + (hot[0] - r) * k)), min(255, int(g + (hot[1] - g) * k)),
                                min(255, int(b + (hot[2] - b) * k)), min(255, a + int(60 * k)))
        # 立ちのぼる光の粒（それぞれ5コマかけて、斬線の跡から上へ）
        for x, start in embers:
            age = f - 6 - start
            if 0 <= age < 5:
                y = 8 - age * 2 + (1 if x == 9 else 0)
                if 2 <= y <= 9:
                    px[x - (age // 3), y] = (255, 200, 170, 235) if age < 3 else hot + (200,)
        # 表示灯: 鼓動のように2回ずつ明滅
        lamp = 1.0 if f % 8 in (0, 2) else 0.4
        px[11, 11] = tuple(int(c * lamp) for c in accent) + (255,)
        sheet.paste(im, (0, 16 * f))
    return sheet


def spark_memory(accent, Image):
    """放電型のアニメーションつきの小型クリスタルメモリ（縦に並べた16コマ）。

    結晶の上から下へ、枝分かれした電光が2回続けて走り（2コマずつ）、そのたびに結晶が白黄に瞬く。そのあとは静かで、
    結晶の縁にときおり小さな火花がはじける。表示灯は電光に合わせて2回点き、あとは暗い。
    """
    base = memory_icon(accent, Image)
    sheet = Image.new('RGBA', (16, 16 * MEMORY_FRAMES), (0, 0, 0, 0))
    hot = tuple(min(255, c + 60) for c in accent)
    # 電光の道筋（上から下へジグザグに）と枝
    bolts = ([(8, 2), (7, 3), (8, 4), (9, 5), (8, 6), (7, 7), (8, 8), (7, 9)],
             [(7, 2), (8, 3), (7, 4), (6, 5), (7, 6), (8, 7), (9, 8), (9, 9)])
    branches = ([(9, 5), (10, 6)], [(6, 5), (5, 6)])
    sparks = ((10, 3, 9), (5, 8, 12), (10, 9, 14))     # (x, y, コマ)
    for f in range(MEMORY_FRAMES):
        im = base.copy()
        px = im.load()
        flash = 0 if f in (0, 1) else 1 if f in (3, 4) else -1
        if flash >= 0:
            strong = f in (0, 3)
            for y in range(2, 10):                        # 結晶が瞬く
                for x in range(5, 11):
                    r, g, b, a = px[x, y]
                    k = 0.45 if strong else 0.2
                    px[x, y] = (int(r + (hot[0] - r) * k), int(g + (hot[1] - g) * k), int(b + (hot[2] - b) * k), min(255, a + int(70 * k)))
            for x, y in bolts[flash] + (branches[flash] if strong else []):
                px[x, y] = (255, 255, 240, 250) if strong else hot + (230,)
        for x, y, at in sparks:
            if f == at:
                px[x, y] = (255, 255, 230, 240)
        lamp = 1.0 if f in (0, 1, 3, 4) else 0.35
        px[11, 11] = tuple(int(c * lamp) for c in accent) + (255,)
        sheet.paste(im, (0, 16 * f))
    return sheet


def shift_memory(accent, Image):
    """換装型のアニメーションつきの小型クリスタルメモリ（縦に並べた16コマ）。

    青白い狐火の玉が、結晶の縁を1周する（1コマに1歩。尾を引くように後ろの2歩が薄く残る）。玉が結晶の上を通る間は、
    結晶がほのかに明るむ。表示灯は玉が上にいる間だけ灯る。
    """
    base = memory_icon(accent, Image, crystal=(208, 246, 170), crystal_shading=0.23)
    sheet = Image.new('RGBA', (16, 16 * MEMORY_FRAMES), (0, 0, 0, 0))
    hot = tuple(min(255, c + 70) for c in accent)
    # 結晶（x 5〜10、y 2〜9）の縁を時計回りに16歩
    ring = [(5, 2), (7, 2), (9, 2), (10, 3), (10, 5), (10, 7), (10, 9), (9, 9),
            (8, 9), (7, 9), (6, 9), (5, 9), (5, 7), (5, 6), (5, 5), (5, 3)]
    for f in range(MEMORY_FRAMES):
        im = base.copy()
        px = im.load()
        top = ring[f][1] <= 3
        if top:
            for y in range(2, 10):
                for x in range(5, 11):
                    r, g, b, a = px[x, y]
                    px[x, y] = (int(r + (hot[0] - r) * 0.15), int(g + (hot[1] - g) * 0.15), int(b + (hot[2] - b) * 0.15), a)
        for back, (strength, colour) in enumerate(((1.0, (250, 255, 255)), (0.7, hot), (0.4, hot))):
            x, y = ring[(f - back) % len(ring)]
            r, g, b, a = px[x, y]
            px[x, y] = (int(r + (colour[0] - r) * strength), int(g + (colour[1] - g) * strength),
                        int(b + (colour[2] - b) * strength), max(a, int(255 * strength)))
        lamp = 1.0 if top else 0.35
        px[11, 11] = tuple(int(c * lamp) for c in accent) + (255,)
        sheet.paste(im, (0, 16 * f))
    return sheet


def scythe_memory(accent, Image):
    """大鎌型のアニメーションつきの小型クリスタルメモリ（縦に並べた16コマ）。

    明るい結晶の前を、黒い月が左から右へ横切る。真ん中で4コマ止まり（皆既）、その間だけ月の縁が白く光って、表示灯が灯る。
    """
    base = memory_icon(accent, Image, crystal=(255, 240, 208), crystal_shading=0.3)
    sheet = Image.new('RGBA', (16, 16 * MEMORY_FRAMES), (0, 0, 0, 0))
    path = (-6, -5, -4, -3, -2, -1, 0, 0, 0, 0, 1, 2, 3, 4, 5, 6)
    for f, dx in enumerate(path):
        im = base.copy()
        px = im.load()
        total = dx == 0
        for y in range(2, 10):
            for x in range(5, 11):
                d = ((x - 7.5 - dx) ** 2 + (y - 5.5) ** 2) ** 0.5
                r, g, b, a = px[x, y]
                if d < 2.0:
                    px[x, y] = (18, 15, 24, 255)
                elif total and d < 3.0:
                    k = 1 if f in (7, 8) else 0.7
                    px[x, y] = tuple(int(c + (h - c) * k) for c, h in zip((r, g, b), (255, 252, 240))) + (255,)
                elif total:
                    px[x, y] = (int(r * 0.6), int(g * 0.56), int(b * 0.6), a)     # 皆既の間は空が暗くなる
        lamp = 1.0 if total else 0.35
        px[11, 11] = tuple(int(c * lamp) for c in accent) + (255,)
        sheet.paste(im, (0, 16 * f))
    return sheet


ANIMATED_MEMORIES = {'gunner': animated_memory, 'katana': katana_memory, 'spark': spark_memory, 'shift': shift_memory,
                     'scythe': scythe_memory}


def memory_icon(accent, Image, *, crystal=None, crystal_shading=0.45):
    """読み取り端子つきの小型クリスタルメモリ: 銀の枠に型の色の結晶、下に金の端子、横に小さな表示灯。"""
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()
    frame, frame_sh, frame_hi = (196, 202, 212), (140, 146, 160), (236, 240, 246)
    gold = (226, 186, 92)

    def rect(x0, y0, x1, y1, c):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                px[x, y] = tuple(c) + (255,) if len(c) == 3 else c

    rect(3, 1, 12, 12, frame_sh)
    rect(4, 1, 12, 11, frame)
    rect(4, 1, 11, 1, frame_hi)
    # 使い込んだ枠の汚し（細かな擦れ・角の摩耗・斜めの小傷。汚れではなく使用感）
    rng = random.Random(sum(accent))
    for y in range(1, 13):
        for x in range(3, 13):
            r, g, b, a = px[x, y]
            if a == 0:
                continue
            k = rng.choice((0, 0, 0, -6, -10, 6))
            if (x, y) in ((3, 1), (12, 1), (3, 12), (12, 12), (4, 1), (12, 2)):
                k -= 18
            px[x, y] = (max(0, min(255, r + k)), max(0, min(255, g + k)), max(0, min(255, b + k)), a)
    for (x, y) in ((10, 11), (11, 10), (4, 7), (4, 8)):
        r, g, b, a = px[x, y]
        px[x, y] = (min(255, r + 26), min(255, g + 26), min(255, b + 26), a)
    # 結晶（上ほど明るい、斜めの光。奥の枠が少し透けて見える）
    if crystal is None:
        crystal = accent
    for y in range(2, 10):
        for x in range(5, 11):
            k = (y - 2) / 7
            c = tuple(int(a * (1 - crystal_shading * k) + 255 * 0.25 * (1 - k)) for a in crystal)
            alpha = 150
            if (x + y) % 5 == 0:
                c = tuple(min(255, v + 50) for v in c)
                alpha = 190
            px[x, y] = tuple(min(255, v) for v in c) + (alpha,)
    px[6, 3] = (255, 255, 255, 235)
    px[7, 3] = (240, 250, 255, 210)
    px[6, 4] = (240, 250, 255, 210)
    # 読み取り端子
    rect(4, 12, 11, 12, frame_sh)
    for x in range(4, 12, 2):
        rect(x, 13, x, 14, gold)
    # 表示灯
    px[11, 11] = tuple(accent) + (255,)
    return im


# キットの段ごとの色（0.24.0）: (箱, 箱の陰, 取っ手, 光)。改良型はニホニウムの青い鋼と菫、コラプサーは黒い筐体と橙（装甲板と同じ）
KIT_TIERS = {
    1: ((238, 240, 244), (200, 206, 216), (52, 56, 70), (120, 225, 255)),
    2: ((196, 206, 232), (160, 172, 206), (52, 50, 84), (180, 140, 255)),
    3: ((70, 62, 74), (52, 46, 56), (26, 22, 30), (255, 154, 74)),
}


def kit_icon(Image, tier=1):
    """アンドロイドキット（0.21.0 で描き直した）: 黒い取っ手のついた白い箱。窓には、組み上がる前のアンドロイドの顔
    （前髪とひと房のある白い髪、上が濃い青で下が水色の目、頬の赤み、両脇の髪、水色の髪留め）。箱の下に水色の線。
    輪郭を含めて14×14に収め、上下左右の真ん中に置く。
    改良型（tier 2）とコラプサー（tier 3）は箱と光の色を変え、箱の右上に段の印（光る点が1つ・2つ）を付ける。"""
    from art16 import outlined, rgba, SOFT_EDGE
    white, shade, dark, glow = KIT_TIERS[tier]
    window = (54, 66, 92) if tier < 3 else (34, 28, 40)
    hair, hair2 = (232, 236, 244), (196, 204, 220)
    skin, blush = (252, 226, 214), (246, 178, 184)
    eye, eye_d = (80, 180, 240), (40, 120, 200)

    def f(d):
        def px(pts, c):
            for p in pts:
                d.point(p, fill=rgba(c))
        # 取っ手と箱、顔の窓
        d.rectangle([6, 2, 9, 2], fill=rgba(dark))
        px([(6, 3), (9, 3)], dark)
        d.rectangle([2, 4, 13, 13], fill=rgba(white))
        d.line([(2, 13), (13, 13)], fill=rgba(shade))
        d.rectangle([3, 5, 12, 10], fill=rgba(window))
        # 顔（x 4〜11、y 5〜10）
        d.rectangle([5, 5, 10, 5], fill=rgba(hair))
        d.rectangle([4, 6, 11, 6], fill=rgba(hair))
        px([(4, 6), (11, 6)], hair2)
        d.rectangle([5, 7, 10, 9], fill=rgba(skin))
        px([(7, 7)], hair)
        for x in (6, 9):
            px([(x, 7)], eye_d)
            px([(x, 8)], eye)
        px([(5, 9), (10, 9)], blush)
        d.rectangle([4, 7, 4, 10], fill=rgba(hair2))
        d.rectangle([11, 7, 11, 10], fill=rgba(hair2))
        px([(10, 5)], glow)
        d.line([(4, 12), (11, 12)], fill=rgba(glow))
        for k in range(tier - 1):                                    # 段の印（取っ手の右）
            px([(11 + 2 * k, 3)], glow)
    return _kit_finish(Image, outlined(f, **SOFT_EDGE))


# 無線充電器の段ごとの色: (本体, 外装, 光, 光の芯)。Mk1 は水色、Mk2 は菫、Mk3 は黒いコラプサーの筐体に橙
CHARGER_TIERS = {
    1: ((44, 48, 60), (236, 238, 242), (120, 225, 255), (220, 250, 255)),
    2: ((40, 40, 64), (214, 220, 232), (180, 140, 255), (236, 222, 255)),
    3: ((26, 22, 30), (70, 62, 74), (255, 154, 74), (255, 232, 190)),
}


def charger_icon(Image, tier=1):
    """無線充電器（携帯端末の形）: 縦長の白い本体に、黒い画面と残量の目盛り、下に送電の格子、上にアンテナ。
    段が上がるほど目盛りとアンテナが増える。Mk3 はコラプサーの黒い筐体で、両側面に光の帯が走る。"""
    import art16
    body, shell, glow, hot = CHARGER_TIERS[tier]
    rgba, darken = art16.rgba, art16.darken

    def f(d):
        d.rectangle([4, 4, 11, 14], fill=rgba(shell))
        d.rectangle([5, 5, 10, 9], fill=rgba(body))                     # 画面
        for i in range(tier + 1):                                       # 残量の目盛り（段ごとに増える）
            d.line([(6, 8 - i), (9, 8 - i)], fill=rgba(glow))
        d.rectangle([5, 11, 10, 13], fill=rgba(darken(shell, 0.18)))    # 送電の格子
        for x in (6, 8, 10):
            d.point((x, 12), fill=rgba(glow))
        d.line([(9, 3), (9, 1)], fill=rgba(darken(shell, 0.3)))         # アンテナ
        d.point((9, 0), fill=rgba(glow))
        if tier >= 2:
            d.line([(6, 3), (6, 2)], fill=rgba(darken(shell, 0.3)))
            d.point((6, 1), fill=rgba(glow))
        if tier == 3:
            d.rectangle([3, 6, 3, 12], fill=rgba(glow))                 # 側面の光の帯
            d.rectangle([12, 6, 12, 12], fill=rgba(glow))
        d.point((7, 6), fill=rgba((255, 236, 140) if tier < 3 else hot))
    return art16.grain(art16.outlined(f), seed=110 + tier)


# 武装モジュールの色と記号（0.23.0）。記号は 5×5 の点（'#' が光る所）
WEAPON_MODULES = {
    'android_weapon_module': ((120, 225, 255), 'amp', 1),
    'android_weapon_module_2': ((180, 140, 255), 'amp', 2),
    'android_weapon_module_3': ((255, 154, 74), 'amp', 3),
    'heavy_strike_module': ((255, 90, 90), ('.###.', '.###.', '..#..', '..#..', '..#..'), 0),
    'rapid_strike_module': ((124, 255, 138), ('#..#.', '.#..#', '..#..', '.#..#', '#..#.'), 0),
    'drain_module': ((212, 92, 255), ('.#.#.', '#####', '#####', '.###.', '..#..'), 0),
    'piercing_module': ((255, 210, 74), ('..#..', '.###.', '#.#.#', '..#..', '..#..'), 0),
    'frost_module': ((159, 232, 255), ('#.#.#', '.###.', '##.##', '.###.', '#.#.#'), 0),
    'warden_breaker_module': ((255, 255, 255), ('#.#.#', '#####', '#...#', '#####', '.....'), 0),
}


def module_icon(Image, iid):
    """武装モジュール: 暗い基板の小さな箱に、白い枠と金の端子。真ん中に型の色で光る記号（出力増幅器は段の数だけ山形）。
    Mk3 の出力増幅器はコラプサーの黒い枠。"""
    import art16
    glow, symbol, tier = WEAPON_MODULES[iid]
    rgba = art16.rgba
    frame = (70, 62, 74) if tier == 3 else (226, 230, 236)
    body = (26, 22, 30) if tier == 3 else (40, 44, 56)

    def f(d):
        d.rectangle([3, 3, 12, 12], fill=rgba(frame))
        d.rectangle([4, 4, 11, 11], fill=rgba(body))
        for x in (4, 6, 9, 11):                               # 下の端子
            d.point((x, 13), fill=rgba((214, 176, 80)))
        d.line([(4, 3), (11, 3)], fill=rgba(art16.lighten(frame, 0.2)))
        d.point((12, 4), fill=rgba(glow))                     # 表示灯
        if symbol == 'amp':
            for k in range(tier):                             # 段の数だけ山形
                y = 9 - k * 2
                d.line([(5, y + 1), (7, y - 1)], fill=rgba(glow))
                d.line([(8, y - 1), (10, y + 1)], fill=rgba(glow))
        else:
            for j, row in enumerate(symbol):
                for i, ch in enumerate(row):
                    if ch == '#':
                        d.point((5 + i, 5 + j), fill=rgba(glow))
    return art16.grain(art16.outlined(f), seed=200 + len(iid))


def repair_icon(Image):
    """自己修理キット（0.21.0 で描き直した）: アンドロイドキットと同じ黒い取っ手の白い箱に、桃色の十字と、箱の下の桃色の線。
    輪郭を含めて14×14に収め、上下左右の真ん中に置く。"""
    from art16 import outlined, rgba, SOFT_EDGE
    white, shade, dark = (238, 240, 244), (200, 206, 216), (52, 56, 70)
    pink, pink_hi = (240, 90, 130), (255, 170, 196)

    def f(d):
        d.rectangle([6, 2, 9, 2], fill=rgba(dark))
        d.point((6, 3), fill=rgba(dark))
        d.point((9, 3), fill=rgba(dark))
        d.rectangle([2, 4, 13, 13], fill=rgba(white))
        d.line([(2, 13), (13, 13)], fill=rgba(shade))
        d.rectangle([7, 5, 8, 10], fill=rgba(pink))
        d.rectangle([5, 7, 10, 8], fill=rgba(pink))
        d.point((7, 5), fill=rgba(pink_hi))
        d.line([(4, 12), (11, 12)], fill=rgba(pink))
    return _kit_finish(Image, outlined(f, **SOFT_EDGE))


def _kit_finish(Image, im):
    """取っ手の穴（輪郭で埋まる）を抜き、14×14以内か確かめて真ん中に置く（キットの絵で共通）。"""
    for x in (7, 8):
        im.putpixel((x, 3), (0, 0, 0, 0))
    box = im.getbbox()
    w, h = box[2] - box[0], box[3] - box[1]
    assert w <= 14 and h <= 14, (w, h)
    out = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    out.paste(im.crop(box), ((16 - w) // 2, (16 - h) // 2))
    return out


# 装甲板の段ごとの色: (外装の明, 外装の陰, 発光ラインの明, 発光ラインの陰)。Mk2 はニホニウムの青い鋼と菫、Mk3 はコラプサーの黒と橙
PLATE_TIERS = {
    1: ((238, 240, 244), (210, 214, 224), (120, 225, 255), (90, 190, 230)),
    2: ((196, 206, 232), (160, 172, 206), (180, 140, 255), (140, 100, 220)),
    3: ((82, 74, 90), (58, 52, 66), (255, 154, 74), (220, 110, 50)),
}


def plate_icon(Image, tier=1):
    """アンドロイド用装甲板（0.21.0 で描き直した）: これまでと同じ形の陶磁の胸当て（上が広く、首の左右に切り欠き、下がすぼまる）。
    左が明るく右が陰。真ん中に発光ライン（明・陰の2列）。輪郭を含めて14×14に収め、上下左右の真ん中に置く。
    上位版（0.23.0）は色だけを変え、Mk2 は肩に菫の鋲、Mk3 は肩と裾に橙の筋を足す。"""
    from art16 import outlined, rgba, SOFT_EDGE
    rows = [(4, 11), (2, 13), (2, 13), (2, 13), (3, 12), (3, 12), (3, 12), (4, 11), (4, 11), (5, 10), (6, 9), (7, 8)]
    left, right, line, line_sh = PLATE_TIERS[tier]

    def f(d):
        for i, (x0, x1) in enumerate(rows):
            y = 2 + i
            d.line([(x0, y), (7, y)], fill=rgba(left))
            d.line([(8, y), (x1, y)], fill=rgba(right))
        d.line([(7, 5), (7, 11)], fill=rgba(line))
        d.line([(8, 5), (8, 11)], fill=rgba(line_sh))
        hi = (255, 255, 255, 255) if tier < 3 else rgba((130, 120, 140))
        d.point((3, 4), fill=hi)
        d.point((4, 3), fill=hi)
        if tier >= 2:
            d.point((3, 3), fill=rgba(line))          # 肩の鋲
            d.point((12, 3), fill=rgba(line_sh))
        if tier == 3:
            d.line([(4, 5), (5, 5)], fill=rgba(line))     # 肩の筋
            d.line([(10, 5), (11, 5)], fill=rgba(line_sh))
            d.line([(6, 11), (6, 10)], fill=rgba(line_sh))  # 裾の筋
            d.line([(9, 11), (9, 10)], fill=rgba(line_sh))
        d.point((6, 2), fill=(0, 0, 0, 0))   # 首の左右の切り欠き（輪郭を付ける前にも抜く）
        d.point((9, 2), fill=(0, 0, 0, 0))
    im = outlined(f, **SOFT_EDGE)
    for x in (6, 9):                     # 首の左右の切り欠き
        im.putpixel((x, 2), (0, 0, 0, 0))
    box = im.getbbox()
    w, h = box[2] - box[0], box[3] - box[1]
    assert w <= 14 and h <= 14, (w, h)
    out = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    out.paste(im.crop(box), ((16 - w) // 2, (16 - h) // 2))
    return out


def upgrade_icon(Image):
    """転送アップグレード: 白い基板に、紫の転送の渦と、矢印。端に金の端子。"""
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()
    for y in range(2, 14):
        for x in range(2, 14):
            c = (236, 238, 242) if (x, y) not in ((2, 2), (13, 2), (2, 13), (13, 13)) else (0, 0, 0)
            if (x, y) in ((2, 2), (13, 2), (2, 13), (13, 13)):
                continue
            if x in (2, 13) or y in (2, 13):
                c = (150, 156, 170)
            px[x, y] = c + (255,)
    import math
    for y in range(4, 12):
        for x in range(4, 12):
            d = math.hypot(x - 7.5, y - 7.5)
            if 1.5 < d < 3.6:
                ang = math.atan2(y - 7.5, x - 7.5)
                v = 0.5 + 0.5 * math.sin(ang * 2 + d)
                px[x, y] = (int(120 + 80 * v), int(60 + 40 * v), int(200 + 50 * v), 255)
    px[7, 7] = px[8, 8] = (240, 220, 255, 255)
    px[7, 8] = px[8, 7] = (200, 160, 255, 255)
    for x in (5, 7, 9):
        px[x, 14] = (226, 186, 92, 255)
    return im


def upgrade_board(Image):
    """アップグレードの共通の台: 白い基板と灰色の縁、下に金の端子。"""
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()
    for y in range(2, 14):
        for x in range(2, 14):
            if (x, y) in ((2, 2), (13, 2), (2, 13), (13, 13)):
                continue
            px[x, y] = ((150, 156, 170) if x in (2, 13) or y in (2, 13) else (236, 238, 242)) + (255,)
    for x in (5, 7, 9):
        px[x, 14] = (226, 186, 92, 255)
    return im, px


def decor_grain(Image):
    """アンドロイドの装飾の立体に貼る模様（32×32 の白い濃淡。装飾の色に掛ける）。体の1ピクセルに1ドットの細かさで、
    面の大きさのぶんだけ切り出して貼る。のっぺりさせない汚し: 細かなむら、ところどころ少し暗い擦れの斑、光る小傷。"""
    im = Image.new('RGBA', (32, 32), (255, 255, 255, 255))
    px = im.load()
    rng = random.Random(83)
    for y in range(32):
        for x in range(32):
            k = 246 + rng.choice((0, 0, 0, 3, -4, -6, 5))
            px[x, y] = (k, k, k, 255)
    for _ in range(9):                                # 擦れの斑（少し暗い、ぼんやりした小さな塊）
        cx, cy = rng.randrange(32), rng.randrange(32)
        for dy in (-1, 0, 1):
            for dx in (-1, 0, 1):
                if rng.random() < 0.7:
                    x, y = (cx + dx) % 32, (cy + dy) % 32
                    r = px[x, y][0] - (8 if dx == 0 and dy == 0 else 4)
                    px[x, y] = (r, r, r, 255)
    for _ in range(6):                                # 光る斜めの小傷
        x, y = rng.randrange(31), rng.randrange(1, 32)
        px[x, y] = (255, 255, 255, 255)
        px[x + 1, y - 1] = (252, 252, 252, 255)
    return im


def decor_strands(Image):
    """髪・麦わら・ほうきの穂に貼る、縦の細い筋の模様（32×32 の白い濃淡）。毛先の側（下）ほど少し暗い。"""
    im = Image.new('RGBA', (32, 32), (255, 255, 255, 255))
    px = im.load()
    rng = random.Random(89)
    shades = [rng.choice((255, 246, 236, 226, 250)) for _ in range(32)]
    for x in range(32):
        for y in range(32):
            k = shades[x] - y // 4 - (10 if (x + y // 6) % 5 == 0 else 0)
            if rng.random() < 0.04:
                k += 12
            k = max(150, min(255, k))
            px[x, y] = (k, k, k, 255)
    return im


def wear(im, seed):
    """使い込んだ汚し（汚れではなく使用感）: 面の細かな擦れ、縁の摩耗（角ほど強く）、小さな光る傷。"""
    px = im.load()
    w, h = im.size
    rng = random.Random(seed)

    def opaque(x, y):
        return 0 <= x < w and 0 <= y < h and px[x, y][3] > 0

    for y in range(h):
        for x in range(w):
            if not opaque(x, y):
                continue
            r, g, b, a = px[x, y]
            k = rng.choice((0, 0, 0, 0, -5, -8, 5))
            open_sides = sum(not opaque(x + dx, y + dy) for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)))
            if open_sides >= 2:
                k -= 16                                   # 角の摩耗
            elif open_sides == 1 and rng.random() < 0.3:
                k -= 10                                   # 縁の擦れ
            px[x, y] = (max(0, min(255, r + k)), max(0, min(255, g + k)), max(0, min(255, b + k)), a)
    inner = [(x, y) for y in range(1, h - 1) for x in range(1, w - 1)
             if all(opaque(x + dx, y + dy) for dx in (-1, 0, 1) for dy in (-1, 0, 1))]
    for _ in range(3):
        if not inner:
            break
        x, y = rng.choice(inner)
        for (sx, sy, d) in ((x, y, 26), (x + 1, y - 1, 14)):     # 斜めの小傷
            if opaque(sx, sy):
                r, g, b, a = px[sx, sy]
                px[sx, sy] = (min(255, r + d), min(255, g + d), min(255, b + d), a)
    return im


# 作業のカードの絵柄（5×5。X は絵柄の色、o は光）。カードの右半分に描く
CARD_GLYPHS = {
    'pin': ('.XXX.', 'XXoXX', 'XXXXX', '.XXX.', '..X..'),        # 作業位置: 位置のピン
    'area': ('XX.XX', 'X...X', '.....', 'X...X', 'XX.XX'),       # 範囲: 四隅の角の印
    'recipe': ('X.X.X', '.....', 'X.X.X', '.....', 'XXX.o'),     # レシピ: 作業台のマスと、できる物
    'procedure': ('X.XXX', '.....', 'X.XXX', '.....', 'X.XX.'),  # 手順: 箇条書き
    'program': ('X....', '.X...', 'X....', '.....', '..XXX'),    # プログラム: >_
}
CARD_INK = (30, 33, 44)            # 縁: インベントリの灰色（139）からも、カードの白からも離れる濃い紺
CARD_BLANK = (176, 182, 194)       # 何も記録していないときの帯
CARD_BLANK_GLYPH = (168, 174, 188)


def card_icon(Image, stripe, glyph, recorded=True, lit=None):
    """作業のカード（IC カード）: 白い地に濃い紺の縁、上・左の光と下・右の影、上に型の色の帯、左に金の IC チップ、
    右に用途の絵柄。recorded=False なら帯と絵柄が灰色（未記録）。lit は絵柄のうち型の色にする所（x, y の判定。None なら全部）。"""
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()
    c = stripe if recorded else CARD_BLANK
    x0, y0, x1, y1 = 1, 3, 14, 12                  # 外形はデータカードと同じ 14×10
    for y in range(y0, y1 + 1):
        for x in range(x0, x1 + 1):
            if x in (x0, x1) and y in (y0, y1):
                continue                           # 角を丸める
            edge = x in (x0, x1) or y in (y0, y1)
            px[x, y] = (CARD_INK if edge else (236, 238, 243)) + (255,)
    for x in range(x0 + 1, x1):
        px[x, y1 - 1] = (196, 200, 212, 255)       # 下の影
    for y in range(y0 + 1, y1):
        px[x0 + 1, y] = (255, 255, 255, 255)       # 左の光
        px[x1 - 1, y] = (196, 200, 212, 255)       # 右の影
    for x in range(x0 + 1, x1):
        px[x, 4] = tuple(min(255, v + 30) for v in c) + (255,)
        px[x, 5] = c + (255,)
    for y in range(7, 11):                         # IC チップ（真ん中の筋が明るく、その中に接点の切れ目）
        for x in range(3, 6):
            px[x, y] = (244, 212, 128, 255) if x == 4 else (220, 176, 80, 255)
    px[4, 8] = (170, 128, 52, 255)
    px[4, 9] = (170, 128, 52, 255)
    ink = tuple(int(v * 0.55) for v in c)
    shine = tuple(min(255, v + 80) for v in c)
    for gy, row in enumerate(CARD_GLYPHS[glyph]):
        for gx, ch in enumerate(row):
            if ch == '.':
                continue
            on = recorded and (lit is None or lit(gx, gy))
            colour = (shine if ch == 'o' else ink) if on else CARD_BLANK_GLYPH
            px[8 + gx, 6 + gy] = colour + (255,)
    return im


def program_card_icon(Image):
    """プログラムカード: 紫の帯と「>_」。"""
    return card_icon(Image, (168, 122, 232), 'program')


def area_card_icon(Image, corners):
    """範囲カード: 四隅の角の印。corners: 0 未記録（灰色）、1 1つ目の角だけ（左上の印だけ青）、2 範囲ができた（全部青）。"""
    stripe = (120, 150, 236)
    if corners == 0:
        return card_icon(Image, stripe, 'area', recorded=False)
    if corners == 1:
        return card_icon(Image, stripe, 'area', lit=lambda x, y: x <= 1 and y <= 1)
    return card_icon(Image, stripe, 'area')


def glasses_icon(Image):
    """測量メガネ（持ち物の絵）: 縁なしの四角いレンズ2つ（透けて見える薄い水色。輪郭だけ少し濃く、左上に光）と、
    真ん中の細いブリッジ、両端のつる（濃い金属）。つるの付け根に、小さな水色の表示灯。"""
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()
    metal = (58, 64, 80, 255)
    lens, edge, shine = (170, 226, 246, 80), (150, 214, 240, 170), (240, 252, 255, 210)
    led = (110, 240, 230, 255)
    for x0 in (1, 9):
        x1 = x0 + 5
        for y in range(5, 11):
            for x in range(x0, x1 + 1):
                px[x, y] = edge if x in (x0, x1) or y in (5, 10) else lens
        px[x0 + 1, 6] = shine
        px[x0 + 2, 6] = shine
        px[x0 + 1, 7] = shine
    for x in (7, 8):
        px[x, 6] = metal
    px[0, 6] = metal
    px[15, 6] = metal
    px[1, 6] = metal
    px[14, 6] = metal
    px[14, 5] = led
    return im


def glasses_worn_texture(Image):
    """頭に掛けたときの測量メガネの絵（16×16）: 左上は枠の金属（上の縁が明るい）、右上は透けたレンズ（薄い水色、斜めの光）、
    左下は水色の表示灯。"""
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()
    for y in range(8):
        for x in range(8):
            px[x, y] = (128, 138, 158, 255) if y == 0 else (58, 64, 80, 255)
    for y in range(8):
        for x in range(8, 16):
            px[x, y] = (240, 252, 255, 150) if (x - 8) == y or (x - 7) == y else (170, 226, 246, 70)
    for y in range(8, 12):
        for x in range(0, 4):
            px[x, y] = (110, 240, 230, 255)
    return im


def production_icon(Image):
    """生産アップグレード: 基板の上に、重なった2体の人影（水色と白）。"""
    im, px = upgrade_board(Image)
    back, front = (120, 200, 236), (60, 120, 170)
    for (cx, c) in ((9, back), (6, front)):
        for y in range(4, 7):
            for x in range(cx - 1, cx + 1):
                px[x, y] = c + (255,)
        for y in range(7, 12):
            for x in range(cx - 2, cx + 2):
                px[x, y] = c + (255,)
    px[11, 4] = (255, 255, 255, 255)
    return im


def print_unit_icon(Image):
    """工場式印刷ユニット: 基板の上に、レールを走る印刷ヘッドと、下へ伸びる光の線（橙の警告の縞つき）。"""
    im, px = upgrade_board(Image)
    rail, head, glow, warn = (70, 76, 90), (150, 158, 172), (255, 170, 90), (240, 140, 60)
    for x in range(3, 13):
        px[x, 4] = rail + (255,)
    for y in range(3, 7):
        for x in range(6, 10):
            px[x, y] = (head if y < 6 else (100, 106, 120)) + (255,)
    for x in (6, 8):
        px[x, 3] = warn + (255,)
    for y in range(7, 11):
        px[7, y] = glow + (255,)
        px[8, y] = (255, 230, 200, 255)
    for x in range(4, 12):
        px[x, 11] = ((255, 200, 140) if 6 <= x <= 9 else (200, 206, 216)) + (255,)
    return im


def battery_icon(Image):
    """バッテリーアップグレード: 縦長の電池に、緑の残量の目盛りと稲妻。"""
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()
    for y in range(3, 15):
        for x in range(4, 12):
            px[x, y] = ((90, 96, 110) if x in (4, 11) or y in (3, 14) else (214, 220, 230)) + (255,)
    for x in range(6, 10):
        px[x, 2] = (60, 64, 76, 255)
    for y in range(5, 13):
        for x in range(5, 11):
            if y >= 7:
                px[x, y] = ((90, 214, 140) if y % 2 else (70, 190, 120)) + (255,)
    for (x, y) in ((8, 6), (7, 7), (6, 8), (7, 8), (8, 8), (9, 8), (8, 9), (7, 10)):
        px[x, y] = (255, 236, 120, 255)
    return im


def backpack_icon(Image, tier=1):
    """バックパックアップグレード: 白い箱のバックパックに、黒いふたと肩ひも、光るライン。
    ティアが上がるほど光るラインが増え、色が変わる（1: 水色の1本、2: 紫の2本、3: 金の3本とふたの金具）。"""
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()
    for y in range(4, 14):
        for x in range(3, 13):
            if (x, y) in ((3, 4), (12, 4), (3, 13), (12, 13)):
                continue
            px[x, y] = ((150, 156, 170) if x in (3, 12) or y in (4, 13) else (236, 238, 242)) + (255,)
    for y in range(4, 8):
        for x in range(4, 12):
            px[x, y] = (54, 58, 74, 255)
    for x in range(5, 11):
        px[x, 2] = (54, 58, 74, 255)
    px[5, 3] = px[10, 3] = (54, 58, 74, 255)
    for y in range(9, 12):
        for x in range(6, 10):
            px[x, y] = (200, 206, 216, 255)
    glow = {1: (120, 225, 255, 255), 2: (196, 140, 255, 255), 3: (255, 210, 90, 255)}[tier]
    for x in range(4, 12):
        px[x, 12] = glow
    if tier >= 2:
        for x in range(4, 12):
            px[x, 8] = glow
    if tier >= 3:
        for y in range(9, 12):
            px[4, y] = px[11, y] = glow
        px[7, 6] = px[8, 6] = (255, 236, 160, 255)      # ふたの金具
    return im


def mining_icon(Image):
    """採掘アップグレード: 基板の上に、光るツルハシ（持ち手だけ実体の色、頭は水色に光る）。"""
    im, px = upgrade_board(Image)
    for i in range(7):
        px[5 + i, 11 - i] = (104, 74, 48, 255)        # 持ち手（左下から右上へ）
    head = [(4, 5), (5, 4), (6, 3), (7, 3), (8, 3), (9, 4), (10, 5), (11, 6), (12, 7)]
    for (x, y) in head:
        px[x, y] = (66, 178, 240, 255)
    for (x, y) in ((6, 4), (7, 4), (8, 4), (9, 5), (10, 6)):
        px[x, y] = (128, 208, 250, 255)
    return im


def droplet_icon(Image):
    """流体の見本: 白いしずく（流体の色に染めて使う）。左上に光、右下に影。"""
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()
    # しずくの形（行ごとの左右の端）
    rows = {2: (7, 8), 3: (7, 8), 4: (6, 9), 5: (6, 9), 6: (5, 10), 7: (4, 11), 8: (4, 11), 9: (3, 12), 10: (3, 12),
            11: (3, 12), 12: (4, 11), 13: (5, 10), 14: (6, 9)}
    for y, (x0, x1) in rows.items():
        for x in range(x0, x1 + 1):
            edge = x in (x0, x1) or y in (2, 14)
            shade = 150 if edge else 255 - max(0, (x - 7) + (y - 9)) * 10
            px[x, y] = (shade, shade, shade, 255)
    for (x, y) in ((5, 9), (5, 10), (6, 8)):
        px[x, y] = (255, 255, 255, 255)
    return im


def bubble_icon(Image):
    """化学物質の見本: 白い泡の集まり（化学物質の色に染めて使う）。大きな泡と小さな泡2つ、左上に光。"""
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()
    for cx, cy, r in ((7, 9, 4.6), (11.5, 4.5, 2.4), (3.5, 3.5, 1.6)):
        for y in range(16):
            for x in range(16):
                d = ((x - cx) ** 2 + (y - cy) ** 2) ** 0.5
                if d <= r:
                    shade = 150 if d > r - 1 else 255 - int(max(0, (x - cx) + (y - cy)) * 12)
                    px[x, y] = (shade, shade, shade, 255)
    for (x, y) in ((5, 7), (5, 8), (6, 6), (11, 3)):
        px[x, y] = (255, 255, 255, 255)
    return im


def gas_cylinder(px, x0, band):
    """ガスボンベ（4×10）: 鋼の胴、丸い肩、上にバルブ、真ん中に中身の色の帯。"""
    steel, dark, light = (176, 184, 196, 255), (110, 118, 132, 255), (222, 228, 236, 255)
    for y in range(4, 13):
        for x in range(x0, x0 + 4):
            px[x, y] = dark if x in (x0, x0 + 3) or y == 12 else steel
    for x in range(x0 + 1, x0 + 3):
        px[x, 3] = dark                                  # 肩
        px[x, 2] = (90, 96, 108, 255)                   # バルブ
    px[x0 + 1, 1] = (226, 186, 92, 255)                 # バルブのつまみ（金）
    for x in range(x0 + 1, x0 + 3):
        for y in (7, 8):
            px[x, y] = band + (255,)                     # 中身の色の帯
    px[x0 + 1, 5] = light                                # 光の反射


def gas_tank_icon(Image):
    """ガスタンクアップグレード: 基板の上に、ガスボンベが2本（帯は黄色と水色）。"""
    im, px = upgrade_board(Image)
    gas_cylinder(px, 4, (236, 214, 90))
    gas_cylinder(px, 9, (110, 200, 240))
    return im


def dual_tank_icon(Image):
    """ガス・液体アップグレード: 基板の上に、左はガラスの筒（水色の液体）、右はガスボンベ（黄色の帯）。"""
    im, px = upgrade_board(Image)
    x0, fluid = 4, (90, 170, 240, 255)
    for y in range(3, 13):
        for x in range(x0, x0 + 4):
            edge = x in (x0, x0 + 3) or y in (3, 12)
            px[x, y] = (200, 210, 222, 255) if edge else fluid if y >= 6 else (226, 238, 246, 255)
    px[x0 + 1, 7] = (255, 255, 255, 255)
    for x in range(x0 + 1, x0 + 3):
        px[x, 2] = (120, 126, 136, 255)
    gas_cylinder(px, 9, (236, 214, 90))
    return im


def tank_icon(Image):
    """タンクアップグレード: 基板の上に、ガラスの筒が2本（左は水色、右は黄緑の流体が入っている）。"""
    im, px = upgrade_board(Image)
    for x0, fluid in ((4, (90, 170, 240, 255)), (9, (170, 230, 110, 255))):
        for y in range(3, 13):
            for x in range(x0, x0 + 4):
                edge = x in (x0, x0 + 3) or y in (3, 12)
                if edge:
                    px[x, y] = (200, 210, 222, 255)          # ガラスの縁
                elif y >= 6:
                    px[x, y] = fluid                          # 流体
                else:
                    px[x, y] = (226, 238, 246, 255)          # 空いている所
        px[x0 + 1, 7] = (255, 255, 255, 255)                  # 光の反射
        for x in range(x0 + 1, x0 + 3):
            px[x, 2] = (120, 126, 136, 255)                   # ふた
    return im


def felling_icon(Image):
    """伐採アップグレード: 基板の上に、光る斧（持ち手だけ実体の色、刃は水色に光る）。"""
    im, px = upgrade_board(Image)
    for i in range(7):
        px[5 + i, 11 - i] = (104, 74, 48, 255)        # 持ち手（左下から右上へ）
    blade = [(9, 3), (10, 3), (11, 3), (8, 4), (9, 4), (10, 4), (11, 4), (12, 4), (9, 5), (10, 5), (11, 5), (12, 5), (12, 6), (11, 6)]
    for (x, y) in blade:
        px[x, y] = (66, 178, 240, 255)
    for (x, y) in ((12, 4), (12, 5), (12, 6)):
        px[x, y] = (128, 208, 250, 255)
    return im



def fishing_icon(Image):
    """釣りアップグレード: 基板の上に、光る釣り竿（竿は実体の色、糸と針は水色に光る）。"""
    im, px = upgrade_board(Image)
    for i in range(8):
        px[4 + i, 12 - i] = (104, 74, 48, 255)        # 竿（左下から右上へ）
    for y in range(5, 11):
        px[12, y] = (66, 178, 240, 255)              # 糸
    for (x, y) in ((11, 11), (11, 12), (12, 12)):
        px[x, y] = (128, 208, 250, 255)               # 針
    return im


def farming_icon(Image):
    """農業アップグレード: 基板の上に、光るクワ（持ち手は実体の色、刃は水色に光る）と、芽。"""
    im, px = upgrade_board(Image)
    for i in range(7):
        px[5 + i, 11 - i] = (104, 74, 48, 255)        # 持ち手
    for (x, y) in ((11, 4), (12, 4), (12, 5), (12, 6), (12, 7)):     # 刃: 棒の先から下へ垂れる
        px[x, y] = (66, 178, 240, 255)
    px[12, 4] = (128, 208, 250, 255)              # 刃の付け根の光
    for (x, y) in ((4, 12), (4, 11), (3, 10), (5, 10)):
        px[x, y] = (92, 182, 74, 255)                # 芽
    return im


# ---------------------------------------------------------------- アンドロイドの装飾

ACCESSORY_IDS = ('android_ribbon', 'android_hair_flower', 'android_beret', 'android_headdress', 'android_cape', 'android_scarf',
                 'android_waist_ribbon', 'android_book', 'android_bouquet', 'android_teacup', 'android_umbrella', 'android_glasses',
                 # 0.18.0
                 'android_cat_ears', 'android_witch_hat', 'android_straw_hat', 'android_ponytail', 'android_twin_tails',
                 'android_monocle', 'android_fairy_wings', 'android_apron', 'android_lantern', 'android_broom',
                 'android_necktie', 'android_diamond_necklace', 'android_diamond_earrings', 'android_diamond_tiara', 'android_diamond_brooch',
                 # 0.20.0
                 'android_cat_tail',
                 # 1.0.0
                 'android_headphones', 'android_visor', 'android_mech_wings', 'android_tool_pouch',
                 'android_bunny_ears', 'android_heart_glasses', 'android_bell_choker', 'android_teddy_bear', 'android_bunny_tail',
                 *attire_content.ORDER)


# 2枚の層を合わせた外形で、上下中央に寄せる装飾
CENTERED_ACCESSORIES = ('android_teacup', 'android_umbrella', 'android_lantern')


def _vcenter_pair(Image, base, detail):
    """2枚の層を、合わせた外形の上下の余白がそろうように、同じだけずらす。"""
    boxes = [b for b in (base.getbbox(), detail.getbbox()) if b]
    top, bottom = min(b[1] for b in boxes), 16 - max(b[3] for b in boxes)
    dy = (top - bottom) // 2
    if dy == 0:
        return base, detail
    out = []
    for im in (base, detail):
        moved = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
        moved.paste(im, (0, -dy))
        out.append(moved)
    return out[0], out[1]


FABRIC_ACCESSORIES = ('android_ribbon', 'android_beret', 'android_headdress', 'android_cape', 'android_scarf', 'android_waist_ribbon',
                      'android_witch_hat', 'android_apron', 'android_necktie', *attire_content.FABRIC)


def fabric(im, seed):
    """布の織り目: 縦横の糸が交互に浮き沈みする細かな濃淡と、ところどころの毛羽立ち。"""
    px = im.load()
    w, h = im.size
    rng = random.Random(seed)
    for y in range(h):
        for x in range(w):
            r, g, b, a = px[x, y]
            if a == 0:
                continue
            k = -9 if (x + y) % 2 == 0 else 0           # 織り目
            if (x // 2 + y) % 4 == 0:
                k -= 4                                   # 斜めの綾
            if rng.random() < 0.06:
                k += 10                                  # 毛羽
            px[x, y] = (max(0, min(255, r + k)), max(0, min(255, g + k)), max(0, min(255, b + k)), a)


def teacup_layers(Image):
    """ティーカップの絵（斜め上から見た、受け皿にのったカップ）。返り値は (染める所, 染めない所, 口の中)。
    口は楕円で、奥の内壁が見え、紅茶は縁より低い所に張る。縁は金。右に輪の取っ手（輪の中は抜く）。
    口の中（紅茶の面）は「口の中」として別に返す（未焼成のカップでは、紅茶の代わりに内側の陰で塗る）。"""
    W, S, E = (255, 255, 255, 255), (216, 216, 216, 255), (160, 160, 160, 255)
    base = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    detail = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    b, d = base.load(), detail.load()
    # 受け皿: 上の面（白）、手前の厚み（影）、下の縁
    for x in range(3, 13):
        b[x, 12] = W
    for x in range(1, 15):
        b[x, 13] = S
    for x in range(3, 13):
        b[x, 14] = E
    b[2, 12] = b[13, 12] = E
    b[1, 13] = b[14, 13] = E
    # カップの胴: 下へすぼまる。左は光、右は影、両端は縁
    for y, (x0, x1) in ((7, (3, 11)), (8, (3, 11)), (9, (3, 11)), (10, (4, 10)), (11, (5, 9))):
        for x in range(x0, x1 + 1):
            b[x, y] = E if x in (x0, x1) else S if x >= x1 - 2 else W
    # 口の縁（楕円。染める所にも置いて、金の縁の下地にする）
    rim = [(x, 4) for x in range(5, 10)] + [(3, 5), (4, 5), (10, 5), (11, 5), (3, 6), (11, 6)] + [(x, 7) for x in range(4, 11)]
    for p in rim:
        b[p] = W
        d[p] = (226, 186, 84, 255)
    for p in ((6, 4), (7, 4)):
        d[p] = (250, 222, 140, 255)                       # 縁の光
    # 奥の内壁（口の上半分。陰になって暗い）
    for x in range(5, 10):
        b[x, 5] = E
    # 取っ手: 右に輪（輪の中は抜く）
    for p in ((12, 8), (13, 8), (13, 9), (13, 10), (12, 11)):
        b[p] = S
    b[13, 9] = E
    # 口の中の紅茶（縁より低い所に張る。左に光）
    inner = [(x, 6) for x in range(4, 11)]
    for p in inner:
        d[p] = (130, 82, 52, 255)
    d[5, 6] = (176, 120, 78, 255)
    return base, detail, inner


def accessory_icons(Image):
    """装飾の絵: 染める所（白い濃淡。layer0、染めた色に染める）と、染めない所（layer1）の2枚ずつ。"""
    W, S, E = (255, 255, 255, 255), (214, 214, 214, 255), (150, 150, 150, 255)   # 白・影・縁

    def new():
        return Image.new('RGBA', (16, 16), (0, 0, 0, 0))

    def rect(im, x0, y0, x1, y1, c):
        px = im.load()
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                px[x, y] = c

    def shaded(im, x0, y0, x1, y1):
        rect(im, x0, y0, x1, y1, E)
        if x1 - x0 >= 2 and y1 - y0 >= 2:
            rect(im, x0 + 1, y0 + 1, x1 - 1, y1 - 1, W)
            rect(im, x0 + 1, y1 - 1, x1 - 1, y1 - 1, S)

    out = {}
    # リボン: 左右の輪と結び目、垂れ
    b, d = new(), new()
    shaded(b, 1, 3, 6, 9)
    shaded(b, 9, 3, 14, 9)
    shaded(b, 5, 9, 7, 14)
    shaded(b, 8, 9, 10, 13)
    shaded(b, 6, 5, 9, 8)
    out['android_ribbon'] = (b, d)
    # 髪飾り: 花びら（染める）と黄色い芯、緑の葉
    b, d = new(), new()
    for (x, y) in ((6, 1), (10, 5), (6, 9), (2, 5)):
        shaded(b, x, y, x + 4, y + 4)
    rect(d, 7, 6, 9, 8, (247, 224, 122, 255))
    rect(d, 11, 11, 14, 12, (78, 138, 58, 255))
    out['android_hair_flower'] = (b, d)
    # ベレー帽: 平たい楕円と柄
    b, d = new(), new()
    shaded(b, 1, 6, 14, 11)
    shaded(b, 3, 4, 12, 6)
    rect(d, 7, 2, 8, 3, (60, 60, 70, 255))
    out['android_beret'] = (b, d)
    # ヘッドドレス: 帯とひだ
    b, d = new(), new()
    shaded(b, 1, 7, 14, 10)
    for i in range(7):
        rect(b, 1 + i * 2, 4 + (i % 2), 2 + i * 2, 6, W)
        rect(b, 1 + i * 2, 6, 2 + i * 2, 6, S)
    rect(d, 0, 8, 1, 12, (90, 90, 100, 255))
    rect(d, 14, 8, 15, 12, (90, 90, 100, 255))
    out['android_headdress'] = (b, d)
    # マント: 肩の留め具（金）から広がる布
    b, d = new(), new()
    for y in range(3, 15):
        w = 3 + (y - 3) // 2
        shaded(b, 8 - w, y, 7 + w, y)
    rect(b, 4, 3, 11, 4, S)
    rect(d, 4, 2, 5, 3, (224, 184, 80, 255))
    rect(d, 10, 2, 11, 3, (224, 184, 80, 255))
    out['android_cape'] = (b, d)
    # マフラー: 輪と垂れ、縞
    b, d = new(), new()
    shaded(b, 2, 3, 13, 7)
    shaded(b, 3, 7, 6, 14)
    for x in range(3, 13, 3):
        rect(d, x, 4, x, 6, (255, 255, 255, 120))
    rect(d, 3, 12, 6, 12, (255, 255, 255, 120))
    out['android_scarf'] = (b, d)
    # 腰リボン: 大きな蝶結びと長い垂れ
    b, d = new(), new()
    shaded(b, 0, 2, 6, 8)
    shaded(b, 9, 2, 15, 8)
    shaded(b, 5, 3, 10, 7)
    shaded(b, 4, 8, 6, 15)
    shaded(b, 9, 8, 11, 14)
    out['android_waist_ribbon'] = (b, d)
    # 文庫本: 表紙（染める）と白いページ
    b, d = new(), new()
    shaded(b, 3, 2, 12, 14)
    rect(d, 5, 4, 11, 12, (244, 241, 230, 255))
    for y in (6, 8, 10):
        rect(d, 6, y, 10, y, (180, 176, 166, 255))
    rect(d, 3, 2, 4, 14, (90, 70, 60, 255))
    out['android_book'] = (b, d)
    # 花束: 透明な包装（下ほど細い。透けて茎が見える）と、染めた色のリボンの蝶結び。
    # 上に色とりどりの花（花びらの十字と芯）、葉の茂み、かすみ草
    b, d = new(), new()
    film, edge, clear = (226, 242, 255, 110), (196, 222, 244, 190), (0, 0, 0, 0)
    stem, stem2 = (78, 138, 58, 255), (98, 160, 72, 255)
    for y in range(8, 16):
        w = max(1, (15 - y) * 5 // 7 + 1)
        rect(d, 8 - w, y, 7 + w, y, film)
        rect(d, 8 - w, y, 8 - w, y, edge)
        rect(d, 7 + w, y, 7 + w, y, edge)
    rect(d, 2, 8, 13, 8, edge)                               # 開いた口の縁
    for x, y0 in ((6, 9), (7, 9), (8, 10), (9, 9)):          # 包装ごしの茎
        rect(d, x, y0, x, 14 if x in (7, 8) else 12, stem if x % 2 else stem2)
    leaf, white = (94, 158, 72, 255), (250, 250, 250, 255)
    rect(d, 3, 4, 12, 7, (64, 120, 52, 255))                 # 花の後ろの葉の茂み
    rect(d, 4, 3, 11, 3, (64, 120, 52, 255))
    rect(d, 1, 6, 2, 7, leaf)
    rect(d, 13, 6, 14, 7, leaf)
    rect(d, 7, 0, 8, 0, leaf)

    def flower(cx, cy, petal, core):
        for x, y in ((cx, cy - 1), (cx - 1, cy), (cx + 1, cy), (cx, cy + 1)):
            rect(d, x, y, x, y, petal)
        rect(d, cx, cy, cx, cy, core)

    flower(4, 5, (242, 154, 184, 255), (246, 210, 74, 255))     # 桃
    flower(11, 5, white, (246, 200, 58, 255))                   # 白いデイジー
    flower(9, 2, (246, 210, 74, 255), (232, 138, 42, 255))      # 黄
    rect(d, 6, 3, 9, 6, (216, 51, 74, 255))                     # 中央の赤いバラ
    rect(d, 7, 4, 8, 5, (158, 30, 52, 255))
    rect(d, 6, 3, 6, 3, clear)
    rect(d, 9, 6, 9, 6, clear)
    rect(d, 3, 1, 3, 3, (184, 156, 230, 255))                   # ラベンダー
    rect(d, 4, 2, 4, 2, (166, 138, 216, 255))
    for x, y in ((2, 4), (13, 3), (6, 7), (10, 7), (12, 8)):
        rect(d, x, y, x, y, white)                              # かすみ草
    # リボン（染める）。重なる包装の絵は抜く
    for (x0, y0, x1, y1) in ((6, 11, 9, 11), (5, 10, 6, 11), (9, 10, 10, 11), (6, 12, 6, 12), (9, 12, 9, 12)):
        rect(b, x0, y0, x1, y1, W)
        rect(d, x0, y0, x1, y1, clear)
    rect(b, 5, 11, 6, 11, S)
    rect(b, 9, 11, 10, 11, S)
    rect(b, 7, 11, 8, 11, E)
    out['android_bouquet'] = (b, d)
    # ティーカップ: 受け皿にのったカップ（染める）。口の奥に紅茶、金の縁、輪の取っ手
    b, d, _ = teacup_layers(Image)
    out['android_teacup'] = (b, d)
    # 傘: てっぺんの石突き、骨で区切られた布（1枚おきに陰）、縁は骨の先でとがる波形、
    # まっすぐな柄と、下で曲がった持ち手（J の形）
    b, d = new(), new()
    canopy = {2: (6, 9), 3: (4, 11), 4: (3, 12), 5: (2, 13), 6: (1, 14), 7: (1, 14)}
    ribs = (1, 4, 8, 11, 14)                                  # 縁で骨の先がとがる位置（8 は中心の骨）

    def rib_x(rib, y):
        """骨の線（石突きの下 (7.5, 1) から縁の骨の先へ）の、高さ y での x。"""
        return round(7.5 + (rib - 7.5) * (y - 1) / 7)

    for y, (x0, x1) in canopy.items():
        for x in range(x0, x1 + 1):
            # 布の区画: 骨と骨の間を数え、1枚おきに陰
            k = sum(1 for r in ribs if rib_x(r, y) <= x)
            b.load()[x, y] = S if k % 2 == 0 else W
        b.load()[x0, y] = E
        b.load()[x1, y] = E
    for r in (4, 11):                                          # 骨の線
        for y in range(3, 8):
            b.load()[rib_x(r, y), y] = E
    for r in ribs:                                             # 縁の波: 骨の先だけ1段下がってとがる
        if r != 8:
            b.load()[r, 8] = E
    wood, wood_dark, metal = (110, 82, 58, 255), (78, 58, 42, 255), (200, 204, 212, 255)
    d.load()[7, 1] = metal                                     # 石突き
    d.load()[8, 1] = metal
    for y in range(8, 13):                                     # 柄
        d.load()[8, y] = wood
    for p in ((8, 13), (7, 14), (6, 14), (5, 13)):             # 曲がった持ち手
        d.load()[p] = wood_dark
    d.load()[5, 12] = wood_dark
    out['android_umbrella'] = (b, d)
    # メガネ: 四角い縁2つとブリッジ・つる（染める）、水色に透けるレンズ
    b, d = new(), new()
    for x0 in (1, 9):
        rect(b, x0, 5, x0 + 5, 5, E)
        rect(b, x0, 10, x0 + 5, 10, E)
        rect(b, x0, 5, x0, 10, E)
        rect(b, x0 + 5, 5, x0 + 5, 10, E)
        rect(b, x0 + 1, 6, x0 + 4, 6, W)
        rect(d, x0 + 1, 7, x0 + 4, 9, (190, 226, 250, 150))
        rect(d, x0 + 1, 7, x0 + 1, 7, (250, 254, 255, 220))
    rect(b, 7, 6, 8, 6, W)
    rect(b, 0, 6, 0, 7, E)
    rect(b, 15, 6, 15, 7, E)
    out['android_glasses'] = (b, d)
    # ---- 0.18.0 の装飾（あとに足したので、汚しの種の番号は前のものと変わらない）
    def px(im, pts, c):
        p = im.load()
        for x, y in pts:
            p[x, y] = c

    # 猫耳カチューシャ（着けたときの形に合わせる）: 根元が広く低い三角の耳を左右に離して置く。先は小さく平らで少し外寄り、
    # 縁は濃く、外側の縁に光。内側は桃色（真ん中が濃い）、根元に白い毛の房。下に細い ∩ のカチューシャ（上の縁に光）。
    # 左の耳を1ドットずつ決め、右は左右反転（E: 縁 W: 光 S: 陰 P: 桃色 D: 濃い桃色 F: 白い毛）
    b, d = new(), new()
    left_ear = {
        2: '..E.....',
        3: '..EE....',
        4: '.EWSE...',
        5: '.EWPSE..',
        6: 'EWPPPE..',
        7: 'EWPDPSE.',
        8: 'EWFDFFE.',
        9: '.EEEEEE.',
    }
    tone = {'E': E, 'W': W, 'S': S}
    pinks = {'P': (246, 180, 196, 255), 'D': (226, 136, 160, 255), 'F': (255, 250, 252, 255)}
    for y, row in left_ear.items():
        for x, ch in enumerate(row):
            for xx in (x, 15 - x):
                if ch in tone:
                    b.load()[xx, y] = tone[ch]
                elif ch in pinks:
                    d.load()[xx, y] = pinks[ch]
    band = [(x, 10) for x in range(2, 14)] + [(1, y) for y in range(11, 15)] + [(14, y) for y in range(11, 15)]
    px(b, band, E)
    px(b, [(x, 10) for x in range(6, 10)], W)
    out['android_cat_ears'] = (b, d)
    # 魔女の帽子: 広いつば、上ほど細く先が右へ折れるとんがり、すその金の帯と留め金
    b, d = new(), new()
    shaded(b, 0, 12, 15, 13)
    for y, (x0, x1) in ((11, (4, 11)), (10, (4, 11)), (9, (5, 10)), (8, (5, 10)), (7, (6, 9)), (6, (6, 9)), (5, (7, 8)), (4, (7, 9))):
        for x in range(x0, x1 + 1):
            b.load()[x, y] = E if x in (x0, x1) else (S if x >= x1 - 1 else W)
    px(b, ((10, 3), (11, 3), (12, 2)), E)
    for x in range(4, 12):
        d.load()[x, 11] = (224, 184, 80, 255)
    px(d, ((7, 11), (8, 11)), (250, 222, 140, 255))
    out['android_witch_hat'] = (b, d)
    # 麦わら帽子: 麦わらのつばと山（編み目の濃淡）と、染めた色のリボン
    b, d = new(), new()
    straw, straw_d, straw_e = (232, 200, 120, 255), (201, 164, 88, 255), (168, 132, 64, 255)
    for y, (x0, x1) in ((5, (5, 10)), (6, (4, 11)), (7, (4, 11)), (8, (4, 11)), (9, (4, 11)), (10, (1, 14)), (11, (0, 15)), (12, (1, 14))):
        for x in range(x0, x1 + 1):
            d.load()[x, y] = straw_e if x in (x0, x1) or y == 12 else (straw_d if (x + y) % 3 == 0 else straw)
    for x in range(4, 12):
        for y in (8, 9):
            b.load()[x, y] = W if y == 8 else S
            d.load()[x, y] = (0, 0, 0, 0)
    out['android_straw_hat'] = (b, d)
    # 付け毛: 染めた色の髪留めと、垂れる髪の房（絵では明るい銀髪。着けると、そのアンドロイドの髪の色）
    hair, hair_s, hair_e = (226, 230, 240, 255), (192, 198, 214, 255), (150, 158, 178, 255)
    b, d = new(), new()
    shaded(b, 6, 1, 9, 3)
    for y, (x0, x1) in ((4, (6, 9)), (5, (6, 10)), (6, (7, 10)), (7, (7, 10)), (8, (7, 10)), (9, (8, 10)), (10, (8, 10)), (11, (8, 10)),
                        (12, (8, 9)), (13, (8, 9)), (14, (9, 9))):
        for x in range(x0, x1 + 1):
            d.load()[x, y] = hair_e if x == x1 else (hair_s if (x + y) % 3 == 0 else hair)
    out['android_ponytail'] = (b, d)
    b, d = new(), new()
    for x0 in (2, 10):
        shaded(b, x0, 1, x0 + 3, 3)
        for y, (a0, a1) in ((4, (0, 3)), (5, (0, 3)), (6, (1, 3)), (7, (1, 3)), (8, (1, 3)), (9, (1, 3)), (10, (1, 2)), (11, (1, 2)),
                            (12, (1, 2)), (13, (2, 2))):
            for x in range(x0 + a0, x0 + a1 + 1):
                d.load()[x, y] = hair_e if x == x0 + a1 else (hair_s if (x + y) % 3 == 0 else hair)
    out['android_twin_tails'] = (b, d)
    # モノクル: 丸い縁（染める）と水色に透けるレンズ、右下へ垂れる鎖
    b, d = new(), new()
    ring_pts = [(x, 2) for x in range(5, 9)] + [(x, 9) for x in range(5, 9)] + [(2, y) for y in range(5, 7)] + [(11, y) for y in range(5, 7)] \
        + [(3, 3), (4, 3), (9, 3), (10, 3), (3, 8), (4, 8), (9, 8), (10, 8), (3, 4), (10, 4), (3, 7), (10, 7)]
    px(b, ring_pts, W)
    px(b, ((5, 9), (6, 9), (7, 9), (8, 9), (9, 8), (10, 8), (10, 7)), S)
    for y in range(3, 9):
        for x in range(4, 10):
            if (x, y) not in ring_pts and not (y in (3, 8) and x in (4, 9)):
                d.load()[x, y] = (190, 226, 250, 150)
    px(d, ((5, 4), (6, 4), (5, 5)), (250, 254, 255, 220))
    px(b, ((11, 9), (12, 10), (12, 11), (13, 12), (13, 13), (14, 14)), E)
    out['android_monocle'] = (b, d)
    # 妖精の羽: 上の大きな2枚と下の小さな2枚（染める）、白く光る筋
    b, d = new(), new()
    for (x0, y0, x1, y1) in ((0, 1, 6, 7), (9, 1, 15, 7)):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                edge = x in (x0, x1) or y in (y0, y1)
                if not ((x, y) in ((x0, y0), (x1, y0), (x0, y1), (x1, y1))):
                    b.load()[x, y] = E if edge else W
    for (x0, y0, x1, y1) in ((2, 8, 6, 13), (9, 8, 13, 13)):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                edge = x in (x0, x1) or y in (y0, y1)
                if not ((x, y) in ((x0, y1), (x1, y1))):
                    b.load()[x, y] = E if edge else S
    vein = (255, 255, 255, 200)
    px(d, ((2, 4), (3, 4), (4, 4), (5, 5), (13, 4), (12, 4), (11, 4), (10, 5), (3, 10), (4, 10), (5, 10), (12, 10), (11, 10), (10, 10)), vein)
    px(d, ((7, 5), (8, 5), (7, 6), (8, 6), (7, 7), (8, 7), (7, 8), (8, 8)), (120, 96, 150, 255))
    out['android_fairy_wings'] = (b, d)
    # エプロン: 腰ひも（両わきに垂れ）、前掛け、ポケット、すそのフリル
    b, d = new(), new()
    shaded(b, 1, 2, 14, 3)
    px(b, ((1, 4), (1, 5), (14, 4), (14, 5)), S)
    shaded(b, 3, 4, 12, 12)
    for x in range(5, 11):
        b.load()[x, 7] = E
    for y in range(7, 10):
        b.load()[5, y] = E
        b.load()[10, y] = E
    for x in range(3, 13):
        b.load()[x, 13] = W if x % 2 == 0 else S
        if x % 2 == 0:
            b.load()[x, 14] = E
    out['android_apron'] = (b, d)
    # ランタン: 吊り輪・屋根・柱・台（染める金具）と、ガラスの中に灯る火
    b, d = new(), new()
    px(b, ((7, 0), (8, 0), (6, 1), (9, 1)), E)
    shaded(b, 4, 2, 11, 3)
    for y in range(4, 12):
        b.load()[4, y] = E
        b.load()[11, y] = E
    shaded(b, 4, 12, 11, 13)
    for y in range(4, 12):
        for x in range(5, 11):
            d.load()[x, y] = (255, 210, 122, 255)
    px(d, ((7, 6), (8, 6), (7, 7), (8, 7), (7, 8), (8, 8), (7, 9), (8, 9)), (255, 246, 204, 255))
    px(d, ((5, 4), (6, 4), (5, 5)), (255, 232, 170, 255))
    out['android_lantern'] = (b, d)
    # ほうき: 斜めの木の柄、染めた色の結び目、広がる穂
    b, d = new(), new()
    wood, wood_d = (138, 100, 64, 255), (104, 74, 46, 255)
    for i in range(8):
        d.load()[14 - i, 1 + i] = wood
        d.load()[14 - i, 2 + i] = wood_d
    shaded(b, 5, 8, 8, 10)
    bristle, bristle_d = (217, 184, 96, 255), (184, 149, 74, 255)
    for y, (x0, x1) in ((11, (3, 7)), (12, (2, 7)), (13, (1, 7)), (14, (0, 7)), (15, (0, 6))):
        for x in range(x0, x1 + 1):
            d.load()[x, y] = bristle_d if (x + y) % 2 == 0 else bristle
    out['android_broom'] = (b, d)
    # ネクタイ: 結び目と、下ほど広い剣先（斜めの縞）
    b, d = new(), new()
    shaded(b, 6, 1, 9, 3)
    for y, (x0, x1) in ((4, (6, 9)), (5, (6, 9)), (6, (5, 10)), (7, (5, 10)), (8, (5, 10)), (9, (5, 10)), (10, (5, 10)),
                        (11, (5, 10)), (12, (6, 9)), (13, (7, 8))):
        for x in range(x0, x1 + 1):
            b.load()[x, y] = E if x in (x0, x1) else (S if (x + y) % 4 == 0 else W)
    out['android_necktie'] = (b, d)

    # ダイヤ（染めない層）: 上の段は明るく、下はとがる。左上に光
    dia_l, dia_m, dia_d, shine = (191, 246, 242, 255), (111, 216, 210, 255), (58, 168, 176, 255), (255, 255, 255, 255)

    def gem(cx, top, w):
        """cx は左の列、w は上の段の幅（偶数）。"""
        for x in range(cx, cx + w):
            d.load()[x, top] = dia_l
            d.load()[x, top + 1] = dia_m
        rows = w // 2
        for k in range(rows):
            for x in range(cx + k + 1, cx + w - k - 1):
                d.load()[x, top + 2 + k] = dia_d if x >= cx + w // 2 else dia_m
        d.load()[cx, top] = shine

    # ダイヤのネックレス: Ｖに下がる鎖（1ドットおき）、両わきの真珠、先の小さなダイヤと、きらりの星
    pearl, pink = (246, 240, 230, 255), (244, 166, 198, 255)
    b, d = new(), new()
    for k in range(6):
        for x, y in ((2 + k, 2 + k), (13 - k, 2 + k)):
            b.load()[x, y] = W if k % 2 == 0 else S
    b.load()[7, 8] = E
    b.load()[8, 8] = E
    d.load()[5, 7] = pearl
    d.load()[10, 7] = pearl
    gem(6, 9, 4)
    d.load()[11, 9] = shine
    d.load()[12, 10] = (255, 255, 255, 160)
    d.load()[10, 10] = (255, 255, 255, 160)
    d.load()[11, 11] = (255, 255, 255, 160)
    out['android_diamond_necklace'] = (b, d)
    # ダイヤのイヤリング: 左右の金具と、下がるダイヤ
    b, d = new(), new()
    for x0 in (3, 10):
        b.load()[x0 + 1, 2] = E
        b.load()[x0 + 1, 3] = W
        b.load()[x0 + 1, 4] = S
        gem(x0, 5, 4)
    out['android_diamond_earrings'] = (b, d)
    # ダイヤのティアラ: 帯と5つの小さな山（真ん中が高い）。真ん中にダイヤ、両わきに桃色の石、山の先と帯の両はしに真珠
    b, d = new(), new()
    shaded(b, 2, 11, 13, 12)
    for x0, top in ((6, 6), (3, 8), (11, 8)):
        w = 4 if x0 == 6 else 2
        for y in range(top, 11):
            for x in range(x0, x0 + w):
                b.load()[x, y] = E if x in (x0, x0 + w - 1) else W
    for x, y in ((7, 5), (8, 5), (3, 7), (12, 7), (1, 11), (14, 11)):
        d.load()[x, y] = pearl
    for x in (7, 8):
        d.load()[x, 7] = dia_l
        d.load()[x, 8] = dia_m
        d.load()[x, 9] = dia_d
    d.load()[7, 7] = shine
    for x in (3, 4, 11, 12):
        d.load()[x, 9] = pink
    out['android_diamond_tiara'] = (b, d)
    # ダイヤのブローチ: リボン結び（左右の輪と垂れ）の真ん中にダイヤ、きらりの星
    b, d = new(), new()
    for x0 in (2, 10):
        for y in range(4, 10):
            for x in range(x0, x0 + 4):
                edge = x in (x0, x0 + 3) or y in (4, 9)
                b.load()[x, y] = E if edge else (S if y >= 7 else W)
    for x, y in ((5, 10), (5, 11), (4, 12), (10, 10), (10, 11), (11, 12)):
        b.load()[x, y] = S
    for y in range(5, 10):
        for x in range(6, 10):
            d.load()[x, y] = dia_l if y <= 6 else (dia_m if y <= 8 else dia_d)
    d.load()[6, 5] = shine
    d.load()[12, 2] = shine
    d.load()[12, 1] = (255, 255, 255, 160)
    d.load()[11, 2] = (255, 255, 255, 160)
    d.load()[13, 2] = (255, 255, 255, 160)
    out['android_diamond_brooch'] = (b, d)
    # 猫のしっぽ（0.20.0。絵の並びで模様が決まるので、最後に足す）: J の字の形。上からまっすぐ下り、下で左へ巻いて先が少し上がる（E: 縁 W: 光 S: 陰）
    b, d = new(), new()
    tail = {
        1: '.........EEEE...',
        2: '.........EWSE...',
        3: '.........EWSE...',
        4: '.........EWSE...',
        5: '.........EWSE...',
        6: '.........EWSE...',
        7: '.........EWSE...',
        8: '..EEE....EWSE...',
        9: '..EWSE...EWSE...',
        10: '..EWSE..EWWSE...',
        11: '..EWWSEEWWSE....',
        12: '...EWWWWWSE.....',
        13: '....ESSSSE......',
        14: '.....EEEE.......',
    }
    for y, row in tail.items():
        for x, ch in enumerate(row):
            if ch in tone:
                b.load()[x, y] = tone[ch]
    out['android_cat_tail'] = (b, d)
    # メカ・SF（1.0.0）: E・W・S は染める層、ほかは染めない層（m: 金具 M: 金具の光 c: 灯り h: 映り込み s: 鋼 o: 握り）
    parts = {'m': (58, 65, 80, 255), 'M': (98, 108, 128, 255), 'c': (127, 232, 255, 255), 'h': (255, 255, 255, 230),
             's': (184, 192, 204, 255), 'o': (232, 138, 42, 255)}
    drawings = {
        'android_headphones': (1, (
            '.....EEEEEE.....',
            '...EEWWWWWWEE...',
            '..EWWSSSSSSWWE..',
            '..EWE......EWE..',
            '..EWE......EWE..',
            '..EWE......EWE..',
            '.EEEEm....mEEEE.',
            '.EWWSmm..mmSWWE.',
            '.EccSmm..mmSccE.',
            '.EccSmm..mmSccE.',
            '.EWWSmm..mmSWWE.',
            '.EEEEm....mEEEE.',
            '..m.............',
            '..mmmmcc........')),
        'android_visor': (4, (
            '.mmmmmmmmmmmmmm.',
            '.mMMMMMMMMMMMMm.',
            '.mEWWWWWWSSSSEm.',
            '.mEWWWhWWWSSSEm.',
            '.mEWWhWWWWWSSEm.',
            '.mEWhWWWWWWWSEm.',
            '.mESSSSEESSSSEm.',
            '.mmEEEEmmEEEEmm.',
            '..mm........mm..')),
        'android_mech_wings': (2, (
            '.EE..........EE.',
            '.EWEE......EEWE.',
            '.EWWWEE..EEWWWE.',
            '..EWWWWmmWWWWE..',
            '..cEWWSmmSWWEc..',
            '.EEcEESccSEEcEE.',
            '.EWWEcmccmcEWWE.',
            '..EWWWmmmmWWWE..',
            '..cEWWSmmSWWEc..',
            '...cEES..SEEc...',
            '..EEWE....EWEE..',
            '..EWE......EWE..',
            '..EE........EE..')),
        'android_tool_pouch': (1, (
            '..s..s....oo....',
            '..s..s....oo....',
            '..ssss....oo....',
            '...ss.....ss....',
            '.EEEEEEEEEEEEEE.',
            '.EWWWWWWWWWWWWE.',
            '.ESSSSSSSSSSSSE.',
            '.EEEEEEssEEEEEE.',
            '.EWWWWWssWWWWWE.',
            '.EWWWWWWWWWWWWE.',
            '.EWWWWWWWWWWWWE.',
            '.EWWWWWWWWWWSSE.',
            '.ESSSSSSSSSSSSE.',
            '..EEEEEEEEEEEE..')),
    }
    # 可愛い系（1.0.0）: p 桃色 g/G/f 金と陰と光 k 黒 t 生成り r/R 赤とその陰
    parts.update({'p': (246, 170, 192, 255), 'g': (244, 196, 62, 255), 'G': (186, 132, 32, 255), 'f': (255, 236, 150, 255),
                  'k': (44, 30, 34, 255), 't': (250, 228, 198, 255), 'r': (226, 62, 84, 255), 'R': (168, 34, 58, 255)})
    drawings.update({
        'android_bunny_ears': (1, (
            '...EEE..........',
            '..EWWE..........',
            '..EWpWE..EEEE...',
            '..EWpWE.EWWWWE..',
            '..EWpWE.EWppWSE.',
            '..EWpWE.EWpEWpE.',
            '..EWpWE.EWpEWpE.',
            '..EWpWE.EWpEWSE.',
            '..EWpWE.EWpEEEE.',
            '...EWSEEEWSE....',
            '..EEEEEEEEEEEE..',
            '.EWWWWWWWWWWWWE.',
            '.EWSEEEEEEEESWE.',
            '.EEE........EEE.')),
        'android_heart_glasses': (4, (
            '..EE.EE..EE.EE..',
            '.EWWEWWEEWWEWWE.',
            '.EhWWWWEEhWWWWE.',
            '.EWWWWSEEWWWWSE.',
            '..EWWSE..EWWSE..',
            '...ESE....ESE...',
            '....E......E....')),
        'android_bell_choker': (3, (
            '...EEEEEEEEEE...',
            '.EEWWWWWWWWWWEE.',
            '.EWWEEEEEEEEWWE.',
            '.EWE........EWE.',
            '.EWWE......EWWE.',
            '..EWWEEGGEEWWE..',
            '...ESWGffGWSE...',
            '....EGfgggGE....',
            '.....GggggG.....',
            '.....GGkkGG.....',
            '......GkkG......')),
        'android_teddy_bear': (1, (
            '..EEE......EEE..',
            '..EtWEEEEEEWtE..',
            '..EWWWWWWWWWWE..',
            '...EWWWWWWWWE...',
            '...EWkWWWWkWE...',
            '...EWWtkktWWE...',
            '...EEWttttWEE...',
            '..EErrrRRrrrEE..',
            '.EWWEWttttWEWWE.',
            '.EWSEWttttWESWE.',
            '..EEEWttttWEEE..',
            '..EttEWWWWEttE..',
            '..EttESSSSEttE..',
            '...EE.EEEE.EE...')),
        'android_bunny_tail': (2, (
            '.....EEEEEE.....',
            '...EEWWWWWWEE...',
            '..EWWWhWWWWWWE..',
            '..EWWhWWWWWWSE..',
            '.EWWWWWWWWWWWSE.',
            '.EWWWWWWWWWWWSE.',
            '.EWWWWWWWWWWSSE.',
            '.EWWSWWWWWWSSSE.',
            '..EWWSWWWSSSSE..',
            '..EWWWSSSSSSSE..',
            '...EESSSSSSEE...',
            '.....EEEEEE.....')),
    })
    drawings.update(attire_content.ICONS)
    for iid, (top, rows) in drawings.items():
        if iid in attire_content.ICONS:
            parts = {k: (*c, 255) for k, c in attire_content.PALETTE.items()}
        b, d = new(), new()
        for y, row in enumerate(rows, top):
            for x, ch in enumerate(row):
                if ch in tone:
                    b.load()[x, y] = tone[ch]
                elif ch in parts:
                    d.load()[x, y] = parts[ch]
        out[iid] = (b, d)
    return out


# ---------------------------------------------------------------- アンドロイド用のガラス

# id: (縁の色, 光の色, ガラスの色。RGBA)
GLASSES = {
    'android_barrier_glass': ((190, 140, 80, 170), (255, 190, 100, 220), (255, 206, 150, 46)),
    'android_gate_glass': ((90, 156, 194, 170), (130, 228, 255, 220), (160, 222, 255, 46)),
}


def edge_color(frame, glow, i):
    """縁の1ドット（i は縁に沿った位置）: 明るい所と暗い所の細かな濃淡と、ところどころ光る点。"""
    if i % 6 == 3:
        return glow
    k = (8, -10, 0, 12, -6, 4)[i % 6]
    r, g, b, a = frame
    return (max(0, min(255, r + k)), max(0, min(255, g + k)), max(0, min(255, b + k)), a)
DIRS = {'north': ('z', -1), 'south': ('z', 1), 'west': ('x', -1), 'east': ('x', 1), 'down': ('y', -1), 'up': ('y', 1)}


def glass_textures(tb, save):
    """無地（中身・縁・持ったときの絵）と、模様入り（シンメトリー）のガラス。"""
    from PIL import Image
    for iid, (frame, glow, fill) in GLASSES.items():
        save(glass_fill(fill, Image), tb / f'{iid}.png')
        save(glass_edge(frame, glow, Image), tb / f'{iid}_edge.png')
        item = glass_fill(fill, Image)
        border(item, frame, glow)
        save(item, tb / f'{iid}_item.png')
        save(glass_pattern(iid, frame, glow, fill, Image), tb / f'{iid}_patterned.png')


def glass_fill(fill, Image):
    """ガラスの中身（縁なし）: うすい色と、斜めの光の筋2本。"""
    im = Image.new('RGBA', (16, 16), fill)
    px = im.load()
    for i in range(16):
        for x, y in ((i, 15 - i), (i + 3, 15 - i)):
            if 0 <= x < 16 and 2 <= i <= 12:
                px[x, y] = (255, 255, 255, 70)
    return im


def border(im, frame, glow):
    """外周1ドットの控えめな縁（細かな濃淡と光る点）。"""
    px = im.load()
    for i in range(16):
        c = edge_color(frame, glow, i)
        for a, b in ((i, 0), (i, 15), (0, i), (15, i)):
            px[a, b] = c


def glass_edge(frame, glow, Image):
    """つながっていない向きに描く縁: 上の1行（横の縁）と左の1列（縦の縁）。"""
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()
    for i in range(16):
        c = edge_color(frame, glow, i)
        px[i, 0] = c
        px[0, i] = c
    return im


def glass_pattern(iid, frame, glow, fill, Image):
    """模様入り: 縁と、上下左右対称の模様（遮断はひし形と横の帯、透過はひし形と中央の輪と内向きの山形）。"""
    im = glass_fill(fill, Image)
    border(im, frame, glow)
    px = im.load()
    for i in range(8):
        # ひし形（中心 7.5、半径 6）
        for x, y in ((7 - i, 2 + i), (8 + i, 2 + i), (7 - i, 13 - i), (8 + i, 13 - i)):
            if 2 <= x <= 13 and 2 <= y <= 13 and abs(x - 7.5) + abs(y - 7.5) >= 5:
                px[x, y] = glow
    if 'barrier' in iid:
        for x in range(4, 12):
            px[x, 7] = frame
            px[x, 8] = frame
        for x in (5, 10):
            px[x, 7] = px[x, 8] = glow
    else:
        for x, y in ((6, 6), (7, 6), (8, 6), (9, 6), (6, 9), (7, 9), (8, 9), (9, 9), (6, 7), (6, 8), (9, 7), (9, 8)):
            px[x, y] = glow
        px[7, 7] = px[8, 8] = px[7, 8] = px[8, 7] = (255, 255, 255, 120)
        for x, y in ((3, 4), (4, 3), (12, 4), (11, 3), (3, 11), (4, 12), (12, 11), (11, 12)):
            px[x, y] = frame
    return im


def glass_models(iid, write_json, assets):
    """無地のガラス: 中身の箱と、つながっていない向き（6方向）ごとの縁のモデル。blockstate は multipart。"""
    modid = 'singulo'
    tex = f'{modid}:block/{iid}'
    edge = f'{modid}:block/{iid}_edge'
    faces = ('north', 'south', 'east', 'west', 'up', 'down')
    write_json(assets / 'models' / 'block' / f'{iid}.json', {
        'render_type': 'minecraft:translucent',
        'textures': {'all': tex, 'particle': tex},
        'elements': [{'from': [0, 0, 0], 'to': [16, 16, 16],
                      'faces': {f: {'texture': '#all', 'cullface': f} for f in faces}}],
    })
    vaxis = {'north': 'y', 'south': 'y', 'east': 'y', 'west': 'y', 'up': 'z', 'down': 'z'}
    parts = [{'apply': {'model': f'{modid}:block/{iid}'}}]
    for d, (dax, dsg) in DIRS.items():
        els = []
        for f, (fax, fsg) in DIRS.items():
            if fax == dax:
                continue
            lo, hi = [0, 0, 0], [16, 16, 16]
            i = 'xyz'.index(fax)
            # 横の縁と縦の縁は四隅で重なるので、縦の縁を少しだけ外へずらして、同じ面に重ならないようにする（ちらつき防止）
            horizontal = vaxis[f] == dax
            off = 0.005 if horizontal else 0.012
            plane = -off if fsg < 0 else 16 + off
            lo[i] = hi[i] = plane
            j = 'xyz'.index(dax)
            lo[j], hi[j] = (15, 16) if dsg > 0 else (0, 1)
            uv = [0, 0, 16, 1] if horizontal else [0, 0, 1, 16]
            els.append({'from': lo, 'to': hi, 'faces': {f: {'texture': '#edge', 'uv': uv, 'cullface': f}}})
        write_json(assets / 'models' / 'block' / f'{iid}_edge_{d}.json', {
            'render_type': 'minecraft:translucent', 'textures': {'edge': edge, 'particle': tex}, 'elements': els})
        parts.append({'when': {d: 'false'}, 'apply': {'model': f'{modid}:block/{iid}_edge_{d}'}})
    write_json(assets / 'blockstates' / f'{iid}.json', {'multipart': parts})
    write_json(assets / 'models' / 'item' / f'{iid}.json', {
        'parent': 'minecraft:block/cube_all', 'render_type': 'minecraft:translucent',
        'textures': {'all': f'{modid}:block/{iid}_item'}})
