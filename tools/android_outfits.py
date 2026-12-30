"""アンドロイドの服（装飾の「服」の枠）の形と絵。

服は、体（client/AndroidModel）の部位に重ねる少し大きい箱と、腰から垂れる布（client/AndroidDrape が脚の動きに合わせて
頂点を決める）でできている。箱の寸法と絵の場所はここだけで決め、Java へは GeneratedAndroidOutfits として書き出す。

絵は1枚（128×192）に3つの層を縦に並べる: 上から、染める層（灰色。染めた色を掛ける）、染めない層、型の光の色の層。
同じドットは1つの層にだけ置く（同じ面を3回描くので、重なるとちらつく）。
"""
import random

WIDTH, LAYER = 128, 64
SKIN, SKIN_SH = (255, 236, 228), (238, 214, 206)


class Dye(int):
    """染める所の明るさ（0〜255）。"""


class Lit(int):
    """型の光の色の明るさ（0〜255）。"""


def faces(u, v, w, h, d):
    """箱の展開図の各面（androids.faces と同じ。side_a は体の右 -X、side_b は左 +X、front は正面 -Z）。"""
    return {
        'up': (u + d, v, u + d + w, v + d),
        'down': (u + d + w, v, u + d + 2 * w, v + d),
        'side_a': (u, v + d, u + d, v + d + h),
        'front': (u + d, v + d, u + d + w, v + d + h),
        'side_b': (u + d + w, v + d, u + 2 * d + w, v + d + h),
        'back': (u + 2 * d + w, v + d, u + 2 * d + 2 * w, v + d + h),
    }


AROUND = ('side_a', 'front', 'side_b', 'back')


class Piece:
    """1つの箱。面の中の座標（左上が 0,0）で塗る。"""

    def __init__(self, outfit, part, at, size, grow, pivot, rot, uv, flare):
        self.outfit, self.part, self.at, self.size, self.grow, self.pivot, self.rot, self.uv, self.flare = \
            outfit, part, at, size, grow, pivot, rot, uv, flare
        self.faces = faces(*uv, *size)

    def span(self, face):
        x0, y0, x1, y1 = self.faces[face]
        return x1 - x0, y1 - y0

    def put(self, face, x, y, c):
        x0, y0, x1, y1 = self.faces[face]
        if 0 <= x < x1 - x0 and 0 <= y < y1 - y0:
            self.outfit.put(x0 + x, y0 + y, c)

    def fill(self, c, only=None, noise=3):
        for face in only or self.faces:
            w, h = self.span(face)
            for y in range(h):
                for x in range(w):
                    self.put(face, x, y, self.outfit.vary(c, noise))
        return self

    def rows(self, y, c, only=AROUND, noise=0):
        """面のまわりをぐるりと回る1段（y は上から。負なら下から）。"""
        for face in only:
            w, h = self.span(face)
            for x in range(w):
                self.put(face, x, y if y >= 0 else h + y, self.outfit.vary(c, noise))
        return self

    def dots(self, face, points, c):
        for x, y in points:
            self.put(face, x, y, c)
        return self

    def art(self, face, rows, colors, x=0, y=0):
        """文字の絵を面に置く（空白と . は塗らない）。"""
        for j, row in enumerate(rows):
            for i, ch in enumerate(row):
                if ch in colors:
                    self.put(face, x + i, y + j, colors[ch])
        return self


class Cloth:
    """腰から垂れる布の絵: 前の真ん中から体の左（+X）へ回る横長の帯。列 0 と最後の列が、前の真ん中で合わさる。"""

    def __init__(self, outfit, uv, columns, length):
        self.outfit, self.uv, self.columns, self.length = outfit, uv, columns, length

    def put(self, x, y, c):
        if 0 <= y < self.length:
            self.outfit.put(self.uv[0] + x % self.columns, self.uv[1] + y, c)

    def fill(self, c, noise=3):
        for y in range(self.length):
            for x in range(self.columns):
                self.put(x, y, self.outfit.vary(c, noise))
        return self

    def rows(self, y, c, noise=0):
        for x in range(self.columns):
            self.put(x, y if y >= 0 else self.length + y, self.outfit.vary(c, noise))
        return self


class Outfit:
    def __init__(self, style, seed, hide=()):
        self.style, self.hide, self.pieces, self.cloths = style, set(hide), [], []
        self.rng = random.Random(seed)
        self.pixels = {}
        self.shelf = [0, 0, 0]              # 次に置く x、棚の上、棚の高さ

    def vary(self, c, noise):
        if noise <= 0:
            return c
        k = self.rng.randint(-noise, noise)
        if isinstance(c, (Dye, Lit)):
            return type(c)(max(0, min(255, c + k)))
        return tuple(max(0, min(255, v + k)) for v in c)

    def put(self, x, y, c):
        self.pixels[x, y] = c

    def room(self, w, h):
        x, y, tall = self.shelf
        if x + w > WIDTH:
            x, y, tall = 0, y + tall, 0
        assert y + h <= LAYER, f'{self.style}: 絵の場所が足りない'
        self.shelf = [x + w, y, max(tall, h)]
        return x, y

    def box(self, part, at, size, grow=0.0, pivot=(0, 0, 0), rot=(0, 0, 0), mirror_of=None, flare=(0, 0, 0, 0)):
        """part は体の部位の名前（AndroidOutfit.ATTACH）。at・size・pivot はピクセル、grow は各面を広げる量（数か x, y, z）。

        flare は、下の端を外へ広げる量（体の右 -X、左 +X、前 -Z、後ろ +Z。負ならすぼめる）で、側面が斜めになる。
        """
        grow = grow if isinstance(grow, tuple) else (grow, grow, grow)
        w, h, d = size
        uv = mirror_of.uv if mirror_of else self.room(2 * (w + d), h + d)
        piece = Piece(self, part, at, size, grow, pivot, rot, uv, flare)
        self.pieces.append(piece)
        return piece

    def cloth(self, length, top=-2.3, half=(3.62, 2.12), flare=0.26, settle=0.5, pleat=0.0, columns=40, open_front=0.0, swing=1.0,
              over=0.0, stars=0, texels=None):
        """腰から垂れる布。

        top: 腰の部位の中の上の端、half: 腰まわりの半分の大きさ（x, z）、flare: 広がる角度（ラジアン）、
        settle: 裾へ行くほど広がりを抑える割合、pleat: ひだの深さ、open_front: 前の真ん中から片側へ開ける角度（ラジアン。0 なら
        閉じた筒。負なら、前ではなく後ろを開ける: エプロン）、swing: 体の動き（制服のスカートの揺れ）を受ける強さ、
        over: 体や脚から離す隙間。2枚目からの布は、1枚目の布の表に沿わせ、そこから離す隙間（負なら内側）になる、
        stars: 裾でまたたく星の数（0 でなければ、染めた色は裾へ向かって夜空の色に変わる）。

        絵の列 0 は、前の真ん中（前を開ける布では体の左の前の端、後ろを開ける布では体の右の後ろの端）で、体の左へ回る。
        """
        rows = texels or length
        cloth = Cloth(self, self.room(columns, rows), columns, rows)
        cloth.shape = (top, length, half, flare, settle, pleat, open_front, swing, over, stars)
        self.cloths.append(cloth)
        return cloth

    def image(self, Image):
        im = Image.new('RGBA', (WIDTH, LAYER * 3), (0, 0, 0, 0))
        for (x, y), c in self.pixels.items():
            if isinstance(c, Dye):
                im.putpixel((x, y), (c, c, c, 255))
            elif isinstance(c, Lit):
                im.putpixel((x, y + 2 * LAYER), (c, c, c, 255))
            else:
                im.putpixel((x, y + LAYER), tuple(c) + (255,))
        return im


# ---------------------------------------------------------------- 服

def pleats(cloth, light, shade, top=0, period=4, bottom=None):
    """ひだ: period 列ごとに、明るい山と暗い谷。"""
    for y in range(top, bottom if bottom is not None else cloth.length):
        for x in range(cloth.columns):
            k = x % period
            level = light if k < period - 2 else light - 10 if k == period - 2 else shade
            cloth.put(x, y, cloth.outfit.vary(Dye(level), 2))


# 腰の箱の上の端（-3）より1ピクセル高い腰。胴が短く、脚が長く見える（装飾は AndroidOutfit.Room の lift で合わせる）
HIGH = -3.3


def long_skirt():
    """ロングスカート: 制服の上着はそのまま、同じひだと裾の発光ラインを、足首の近くまで伸ばす。"""
    o = Outfit('long_skirt', 301, hide=('skirt',))
    s = o.cloth(12, top=HIGH, flare=0.25, settle=0.55, pleat=0.16)
    pleats(s, 250, 214)
    s.rows(0, Dye(232), 2)
    for x in range(s.columns):
        s.put(x, 9, Dye(196))
        s.put(x, 10, Dye(236 if x % 4 < 2 else 206))
        s.put(x, 11, Lit(255))
    # 右前の1本の光る筋（制服の右の長い垂れのなごり）
    for y in range(1, 9):
        s.put(34, y, Lit(255) if y > 1 else Dye(196))
        s.put(35, y, Dye(200))
        s.put(33, y, Dye(200))
    # 高い腰の帯
    o.box('hips', (-3.5, -4, -2), (7, 1, 4), (0.24, 0.12, 0.24)).fill(Dye(236))
    return o


WHITE, WHITE_SH = (250, 248, 246), (222, 218, 220)
RED, RED_SH = (206, 52, 62), (164, 34, 48)
GOLD, GOLD_SH = (232, 190, 92), (176, 130, 52)


def shade(c, k):
    """明るさを k だけずらした色（染める所・光る所は、明るさの値をずらす）。"""
    if isinstance(c, (Dye, Lit)):
        return type(c)(max(0, min(255, c + k)))
    return tuple(max(0, min(255, v + k)) for v in c)


def body(o, c, grow, folds=True, **kw):
    """胴の服: 体の胴に重ねる箱。わきと下を少し暗くして、丸みを見せる。"""
    t = o.box('torso', (-3, -8, -1.5), (6, 8, 3), grow, **kw).fill(c)
    if folds:
        for face in ('front', 'back'):
            for y in range(8):
                t.put(face, 0, y, o.vary(shade(c, -14), 2))
                t.put(face, 5, y, o.vary(shade(c, -14), 2))
        for face in ('side_a', 'side_b'):
            for y in range(8):
                t.put(face, 1, y, o.vary(shade(c, -20), 2))
    return t


def sleeve(o, side, c, grow, length=5, at_y=-0.5):
    """上腕の袖。"""
    s = o.box(f'arm_{side}', (-1, at_y, -1), (2, length, 2), grow).fill(c)
    s.rows(-1, shade(c, -16), noise=2)
    return s


def cuff(o, c, grow, length=5, y=0.0):
    """左の前腕の袖（右の前腕は籠手がそのまま見える）。"""
    return o.box('forearm_l', (-1, y, -1), (2, length, 2), grow).fill(c)


def elbow(o, c):
    """右のひじ: 籠手の付け根を、袖と同じ布で覆う（ひじを曲げると、籠手の角が袖から突き出るため）。"""
    return o.box('forearm_r', (-1.5, 0, -1.5), (3, 1, 3), (0.02, 0.06, 0.02)).fill(c)


def maid_dress():
    """クラシックメイド服: 長いワンピース（染まる）に、胸当てと肩のフリルの付いた白いエプロン。肩のふくらんだ長袖。"""
    o = Outfit('maid_dress', 302, hide=('skirt', 'chest'))
    dress, deep = Dye(244), Dye(214)
    s = o.cloth(13.4, flare=0.23, settle=0.6, pleat=0.14, half=(3.7, 2.2), texels=14)
    pleats(s, 246, 206)
    s.rows(12, Dye(190), 2)
    for x in range(s.columns):                      # 裾のペチコートのフリル
        s.put(x, 13, o.vary(WHITE if x % 4 < 2 else WHITE_SH, 2))
    a = o.cloth(9.6, flare=0.23, settle=0.6, half=(3.7, 2.2), open_front=-1.15, over=0.34, texels=10)
    for y in range(10):
        for x in range(a.columns):
            edge = x < 3 or x >= a.columns - 3
            a.put(x, y, o.vary(WHITE_SH if edge and (y + x) % 2 else WHITE, 2))
    for x in range(a.columns):
        a.put(x, 8, o.vary((206, 202, 208), 2))
        a.put(x, 9, o.vary(WHITE if x % 4 < 2 else WHITE_SH, 2))
    for x in (13, 14, 15, 24, 25, 26):              # ポケットの口
        a.put(x, 2, (196, 192, 200))
    t = body(o, dress, (0.24, 0.08, 0.24))
    t.dots('front', [(2, 1), (3, 1), (2, 0), (3, 0)], deep)
    # 白い襟と、型の光の色のブローチ
    c = o.box('torso', (-3, -8, -1.5), (6, 2, 3), (0.36, 0.2, 0.36))
    c.art('front', ['wwwwww', 'ww..ww'], {'w': WHITE})
    c.art('back', ['wwwwww'], {'w': WHITE})
    c.art('side_a', ['www'], {'w': WHITE_SH}).art('side_b', ['www'], {'w': WHITE_SH})
    o.box('torso', (-0.5, -7.3, -2.35), (1, 1, 1), (-0.05, -0.05, -0.2)).fill(Lit(255), noise=0)
    # 胸当て（縁は細かいフリル）と肩ひも
    b = o.box('torso', (-2, -5.6, -2.3), (4, 5, 1), (0.1, 0, -0.32)).fill(WHITE)
    b.rows(0, WHITE_SH)
    b.dots('front', [(1, 0), (2, 0)], WHITE)
    b.dots('front', [(0, 2), (3, 2), (0, 4), (3, 4)], WHITE_SH)
    for x, side in ((1.95, 1), (-1.95, -1)):
        strap = o.box('torso', (x - 0.5, -8, -1.5), (1, 8, 3), (-0.05, 0.2, 0.46)).fill(WHITE)
        for face in ('front', 'back'):
            for y in range(1, 8, 2):
                strap.put(face, 0, y, WHITE_SH)
        # 肩のフリル（外へ広がる）
        f = o.box('torso', (0 if side > 0 else -2, -0.5, -1.5), (2, 1, 3), (0, -0.25, 0.25), pivot=(x + side * 0.3, -8.0, 0), rot=(0, 0, side * 0.35))
        f.fill(WHITE)
        for face in ('front', 'back', 'up'):
            w, h = f.span(face)
            for i in range(w):
                for j in range(h):
                    if (i + j) % 2:
                        f.put(face, i, j, WHITE_SH)
    # エプロンの帯と、後ろの蝶結び
    w = o.box('hips', (-3.5, -3, -2), (7, 1, 4), (0.42, 0.12, 0.42)).fill(WHITE)
    w.rows(0, WHITE)
    for side in (1, -1):
        loop = o.box('hips', (0 if side > 0 else -3, -1, -0.5), (3, 2, 1), (0, 0, -0.1), pivot=(0, -2.2, 2.75), rot=(0.1, side * -0.25, side * -0.18))
        loop.fill(WHITE)
        loop.dots('back', [(1, 0), (1, 1)], WHITE_SH)
        tail = o.box('hips', (-0.5, 0, -0.5), (1, 5, 1), (0.15, 0, -0.3), pivot=(side * 0.7, -1.8, 2.9), rot=(0.34, 0, side * -0.2)).fill(WHITE)
        tail.rows(-1, WHITE_SH)
    o.box('hips', (-0.5, -2.9, 2.5), (1, 1, 1), (0.12, 0.25, 0.05)).fill(WHITE_SH)
    # ふくらんだ肩と、長い袖。左の手首に白いカフス
    for side in 'lr':
        puff = o.box(f'arm_{side}', (-1.5, -0.9, -1.5), (3, 3, 3), (0.28, 0.1, 0.28)).fill(dress)
        for face in AROUND:
            for y in range(3):
                puff.put(face, 1, y, o.vary(Dye(218), 2))
        puff.rows(-1, deep)
        sleeve(o, side, Dye(236), (0.16, 0.05, 0.16))
    k = cuff(o, Dye(238), (0.12, 0.02, 0.12))
    k.rows(3, WHITE).rows(4, WHITE_SH)
    k.dots('front', [(0, 3)], Lit(255))
    elbow(o, Dye(236))
    return o


def sailor_uniform():
    """セーラー服: 白い上着に、染まる大きな襟（白い線2本）と赤いスカーフ、細かいひだのスカート。"""
    o = Outfit('sailor_uniform', 303, hide=('skirt', 'chest'))
    s = o.cloth(6.6, flare=0.36, settle=0.25, pleat=0.26, half=(3.66, 2.16), texels=7)
    for y in range(7):
        for x in range(s.columns):
            s.put(x, y, o.vary(Dye(248 if x % 4 < 2 else 200), 2))
    for x in range(s.columns):
        s.put(x, 4, WHITE if x % 4 < 2 else WHITE_SH)
        s.put(x, 6, Lit(255))
    t = body(o, WHITE, (0.3, 0.05, 0.3))
    t.rows(7, WHITE_SH).rows(6, WHITE)
    h = o.box('hips', (-3.5, -3, -2), (7, 1, 4), (0.34, 0.1, 0.34)).fill(WHITE)
    h.rows(0, WHITE_SH)
    # 大きな襟: 前は V に開き、後ろは四角く垂れる
    # 前後の面は肩当て（z ±2.05）の外へ出す（同じ平面に重なるとちらつく）
    c = o.box('torso', (-3, -8, -1.5), (6, 5, 3), (0.62, 0.22, 0.66))
    # 前: 白い線で縁を取った V。中は胸元の布
    c.art('front', ['DDssDD', 'DDttDD', 'wDDDDw', '.wDDw.', '..ww..'], {'D': Dye(250), 't': WHITE_SH, 's': SKIN, 'w': WHITE})
    c.art('back', ['DDDDDD', 'DDDDDD', 'DDDDDD', 'wwwwww', 'DDDDDD'], {'D': Dye(246), 'w': WHITE})
    for face in ('side_a', 'side_b'):
        c.art(face, ['DDD', 'DDD', 'www'], {'D': Dye(236), 'w': WHITE})
    c.fill(Dye(250), only=('up',))
    # スカーフ: 結び目と、左右に分かれて垂れる2枚
    o.box('torso', (-1, -4.5, -2.7), (2, 2, 1), (0, -0.15, 0)).fill(RED).rows(1, RED_SH)
    for side in (1, -1):
        f = o.box('torso', (-1, 0, -0.5), (2, 3, 1), (0, 0, -0.22), pivot=(side * 0.8, -3.2, -2.25), rot=(-0.12, 0, side * -0.38)).fill(RED)
        f.rows(2, RED_SH)
        f.dots('front', [(0 if side > 0 else 1, 1)], RED_SH)
    # 袖口に線の入った袖
    for side in 'lr':
        a = sleeve(o, side, WHITE, (0.34, 0.1, 0.34))
        a.dots('up', [(0, 0), (1, 0), (0, 1), (1, 1)], WHITE)
    k = cuff(o, WHITE, (0.26, 0.02, 0.26))
    k.rows(3, Dye(250)).rows(4, Dye(214))
    k.dots('front', [(0, 3), (1, 3)], WHITE).dots('side_b', [(0, 3), (1, 3)], WHITE).dots('back', [(0, 3), (1, 3)], WHITE).dots('side_a', [(0, 3), (1, 3)], WHITE)
    elbow(o, WHITE)
    return o


ARROW = ['LLPPLL', 'PLLLLP', 'PPLLPP', 'LPPPPL']


def yagasuri(piece, faces_, light, dark, shift=0):
    """矢絣: 矢羽根の形を、縦の列ごとに半分ずつずらして並べる。"""
    for face in faces_:
        w, h = piece.span(face)
        for y in range(h):
            for x in range(w):
                column = (x + shift) // 3
                k = (x + shift) % 3
                slope = k if column % 2 == 0 else 2 - k
                on = (y + slope + 2 * column) % 4 < 2
                piece.put(face, x, y, piece.outfit.vary(light if on else dark, 2))
    return piece


def hakama():
    """袴: 矢絣の着物（たもとの長い袖）と、胸の下まである長い袴（染まる）、編み上げブーツ。"""
    o = Outfit('hakama', 304, hide=('skirt', 'chest'))
    light, dark = (246, 236, 240), (168, 128, 176)
    s = o.cloth(11.6, flare=0.24, settle=0.45, pleat=0.34, half=(3.3, 1.8), over=0.5, texels=12)
    for y in range(12):
        for x in range(s.columns):
            k = x % 4
            s.put(x, y, o.vary(Dye((250, 236, 204, 176)[k]), 2))
    s.rows(10, Dye(196), 2)
    s.rows(11, Lit(255))
    t = body(o, light, (0.32, 0.06, 0.32), folds=False)
    yagasuri(t, ('front', 'back', 'side_a', 'side_b'), light, dark)
    t.fill(light, only=('up',))
    # 重ねた襟（右前: 体の左が上）
    e = o.box('torso', (-3, -8, -1.5), (6, 5, 3), (0.42, 0.14, 0.44))
    e.art('front', ['wwaaww', 'CwwawC', '.CwwC.', '..CC..'], {'w': WHITE, 'C': Dye(240), 'a': SKIN})
    e.art('back', ['wwwwww'], {'w': WHITE})
    e.art('side_a', ['www'], {'w': WHITE_SH}).art('side_b', ['www'], {'w': WHITE_SH})
    # 袴の腰: 胸の下まで巻いた帯と、前の結び
    w = o.box('torso', (-3, -3, -1.5), (6, 3, 3), (0.52, 0.1, 0.52)).fill(Dye(236))
    w.rows(0, Dye(255)).rows(1, Dye(206))
    h = o.box('hips', (-3.5, -3, -2), (7, 1, 4), (0.4, 0.15, 0.36)).fill(Dye(244))
    o.box('torso', (-1, -2.6, -2.83), (2, 2, 1), (0, -0.2, -0.1)).fill(Dye(255)).rows(1, Dye(210))
    for side in (1, -1):
        o.box('torso', (0 if side > 0 else -2, -1, -0.5), (2, 1, 1), (0, 0.05, -0.15), pivot=(side * 0.6, -1.4, -2.3), rot=(0, 0, side * 0.3)).fill(Dye(250))
        o.box('hips', (-0.5, 0, -0.5), (1, 5, 1), (0, 0, -0.3), pivot=(side * 0.6, -3.4, -2.85), rot=(-0.24, 0, side * -0.1)).fill(Dye(250)).rows(-1, Dye(206))
    # 着物の袖: 腕に沿う筒と、下へ垂れるたもと
    for side in 'lr':
        a = sleeve(o, side, light, (0.42, 0.1, 0.42))
        yagasuri(a, AROUND, light, dark, 1)
    k = cuff(o, light, (0.42, 0.02, 0.42), length=4)
    yagasuri(k, AROUND, light, dark, 1)
    m = o.box('forearm_l', (-1, -1.0, 1), (2, 5, 3), (0.34, 0, 0.1)).fill(light)
    yagasuri(m, ('side_a', 'side_b', 'front', 'back'), light, dark)
    m.rows(-1, Dye(240), only=('side_a', 'side_b'))
    m = o.box('arm_r', (-1, 1.6, 1), (2, 4, 3), (0.34, 0, 0.1)).fill(light)
    yagasuri(m, ('side_a', 'side_b', 'front', 'back'), light, dark)
    m.rows(-1, Dye(240), only=('side_a', 'side_b'))
    boots(o, (98, 62, 48), (66, 40, 34))
    return o


def boots(o, leather, dark):
    """編み上げブーツ（すねに重ねる）。"""
    left = None
    for side in 'lr':
        # 左右の太さを少し変える（足をそろえると同じ平面に重なってちらつく）
        b = o.box(f'shin_{side}', (-1.5, 1, -1.5), (3, 5, 3), (0.12, 0, 0.12 if side == 'l' else 0.145), mirror_of=left)
        left = left or b
        b.fill(leather)
        b.rows(0, dark).rows(-1, dark)
        b.dots('front', [(1, 1), (1, 3)], (232, 214, 184)).dots('front', [(0, 2), (2, 2)], dark)
        toe = o.box(f'shin_{side}', (-1.5, 4, -2.5), (3, 2, 1), (0.08, 0, 0), mirror_of=getattr(o, 'toe', None))
        o.toe = toe
        toe.fill(leather).rows(-1, dark)


def lab_coat():
    """白衣: 制服の上に、前を開けて羽織る。膝までの裾が歩くとなびき、染めた裏地がのぞく。"""
    o = Outfit('lab_coat', 305, hide=('skirt_tail',))   # 腰の飾り板は、羽織った布の後ろへ突き抜けるので描かない
    common = dict(flare=0.27, settle=0.2, half=(3.72, 2.4), open_front=0.42, swing=1.25)
    s = o.cloth(9.6, top=-2.5, over=0.62, texels=10, **common)
    for y in range(10):
        for x in range(s.columns):
            s.put(x, y, o.vary(WHITE if x % 10 < 8 else WHITE_SH, 2))
        for x in (0, s.columns - 1):
            s.put(x, y, Dye(236))
    for x in range(s.columns):
        s.put(x, 9, WHITE_SH)
    for x0 in (4, 31):                              # 腰のポケット
        for x in range(x0, x0 + 5):
            s.put(x, 1, (196, 196, 206))
            for y in range(2, 5):
                s.put(x, y, WHITE_SH if x in (x0, x0 + 4) or y == 4 else WHITE)
    for y in range(5, 10):                         # 後ろの切れ込み（留めの横線と、縦の合わせ目）
        s.put(19, y, (206, 206, 214))
    for x in range(18, 21):
        s.put(x, 5, (206, 206, 214))
    lining = o.cloth(9.2, over=-0.16, texels=10, **common)
    lining.fill(Dye(214))
    for x in range(0, lining.columns, 4):
        for y in range(10):
            lining.put(x, y, Dye(196))
    # 身ごろ: 前の真ん中は開いて、制服が見える
    t = o.box('torso', (-3, -8, -1.7), (6, 8, 3), (0.56, 0.12, 0.72))
    t.fill(WHITE, only=('side_a', 'side_b', 'back', 'up'))
    for face in ('side_a', 'side_b'):
        for y in range(8):
            t.put(face, 1, y, WHITE_SH)
    for y in range(8):
        t.put('back', 2, y, WHITE_SH)
        for x in (0, 5):
            t.put('front', x, y, o.vary(WHITE, 2))
    for y in range(4, 8):
        t.put('front', 1, y, WHITE_SH)
        t.put('front', 4, y, WHITE_SH)
    # 後ろのベルト: 裾の布は腰から離れて始まるので、横と後ろのすき間をふさぐ（前の面は体の中に隠れる）
    w = o.box('torso', (-4, -1, -1), (8, 2, 4), (0.2, 0.1, -0.16)).fill(WHITE)
    for x in range(8):
        w.put('back', x, 1, WHITE_SH)
    for x in (1, 6):
        w.put('back', x, 0, (196, 196, 206))
    # 折り返した襟（染まる縁）
    e = o.box('torso', (-3, -8, -1.7), (6, 5, 3), (0.62, 0.24, 0.84))
    e.art('front', ['wD..Dw', 'wD..Dw', 'wD..Dw', 'D....D'], {'w': WHITE, 'D': Dye(244)})
    e.art('back', ['wwwwww', 'DDDDDD'], {'w': WHITE, 'D': Dye(244)})
    e.art('side_a', ['www', 'DDD'], {'w': WHITE, 'D': Dye(232)}).art('side_b', ['www', 'DDD'], {'w': WHITE, 'D': Dye(232)})
    # 胸のポケットの名札とペン（型の光の色）
    p = o.box('torso', (1.7, -3.6, -2.7), (2, 2, 1), (-0.1, 0, -0.3)).fill(WHITE_SH)
    p.dots('front', [(0, 0)], Lit(255)).dots('front', [(1, 0)], (90, 96, 112))
    for side in 'lr':
        sleeve(o, side, WHITE, (0.4, 0.18, 0.4))
    k = cuff(o, WHITE, (0.32, 0.02, 0.32))
    k.rows(4, Dye(236))
    elbow(o, WHITE)
    return o


def mechanic_overalls():
    """整備士のつなぎ: 上半身をぬいで袖を腰で結んだ、だぼっとした作業着（染まる）と、ゆるい白いタンクトップ。すそは靴の上でたるむ。"""
    o = Outfit('mechanic_overalls', 306, hide=('skirt', 'chest', 'shins'))    # すそのすき間から、下の靴下をのぞかせない
    cloth, fold, dark = Dye(238), Dye(210), Dye(180)
    # タンクトップ: 下へ広がって、腰の結び目の上へかぶさる
    t = o.box('torso', (-3, -8, -1.5), (6, 8, 3), (0.24, 0.04, 0.24), flare=(0.55, 0.55, 0.65, 0.6))
    tank, tank_sh = (244, 242, 236), (216, 214, 212)
    t.fill(tank)
    t.art('front', ['tsssst', 'ttsstt'], {'t': tank, 's': SKIN})
    t.art('back', ['tsssst', 'ttsstt'], {'t': tank, 's': SKIN_SH})
    t.fill(SKIN, only=('up',))
    for y in range(3, 8):
        t.put('front', 0, y, tank_sh)
        t.put('front', 5, y, tank_sh)
        for face in ('side_a', 'side_b'):
            t.put(face, 1, y, tank_sh)
    t.rows(-1, (204, 202, 204))
    t.dots('front', [(1, 5), (2, 6), (4, 6), (3, 5)], (206, 204, 204)).dots('back', [(2, 5), (3, 6), (1, 6)], (206, 204, 204))
    t.dots('front', [(4, 3)], Lit(255))
    o.box('arm_r', (-1, -0.5, -1), (2, 5, 2), (0.06, 0.02, 0.06)).fill(SKIN)      # 右腕も、制服の袖をぬいだ姿に
    # 腰: ぬいだ上半身が厚い帯のように丸まり（上は斜めにふくらみ、下はすぼまる）、前で袖を結ぶ
    h = o.box('hips', (-3.5, -3, -2), (7, 3, 4), (0.42, 0.05, 0.5), flare=(0.35, 0.35, 0.25, 0.3)).fill(cloth)
    h.dots('front', [(1, 2), (5, 2)], fold).dots('back', [(1, 2), (5, 2), (3, 2)], fold)
    upper = o.box('hips', (-3.5, -3.3, -2), (7, 1, 4), (0.55, 0.05, 0.75), flare=(0.4, 0.4, 0.45, 0.5)).fill(cloth)
    lower = o.box('hips', (-3.5, -2.2, -2), (7, 1, 4), (0.95, 0.05, 1.2), flare=(-0.3, -0.3, -0.35, -0.35)).fill(fold)
    for face in AROUND:
        w, _ = upper.span(face)
        for x in range(1, w, 3):
            upper.put(face, x, 0, dark)
            lower.put(face, (x + 1) % w, 0, dark)
    b = o.box('hips', (-2.5, -1.5, 2.6), (5, 4, 1), (0.1, 0, 0.1), flare=(0.45, 0.45, 0, 0.45)).fill(cloth)      # 後ろに垂れた襟と背
    b.rows(-1, dark)
    b.dots('back', [(1, 1), (2, 1), (3, 1)], Lit(255)).dots('back', [(0, 2), (4, 2)], fold)
    o.box('hips', (-1, -3.2, -3.9), (2, 2, 1), (0.25, 0.1, 0.1)).fill(cloth).dots('front', [(0, 1), (1, 0)], dark)
    for side in (1, -1):
        a = o.box('hips', (-1, 0, -0.5), (2, 5, 1), (-0.05, 0, 0.1), pivot=(side * 1.0, -1.7, -3.45), rot=(-0.12, 0, side * -0.32),
                  flare=(0.4, 0.4, 0.12, 0.12)).fill(cloth)
        a.rows(3, dark).rows(4, Dye(255)).rows(0, dark)
        for y in range(1, 3):
            a.put('front', 0 if side > 0 else 1, y, Dye(208))
    # ズボン: ももからひざへ広がり、すねでたるんで、足首の折り返しへ絞る。ひざまでは両脚の内側がふれ合い、下はすき間が開く
    for side in 'lr':
        s = 1 if side == 'l' else -1
        outer, inner = ('side_b', 'side_a') if side == 'l' else ('side_a', 'side_b')

        def tube(part, y, h, out, inn, dz, more_out, more_in, front, back):
            """ズボンの筒（out は外へ、inn は内へ、dz は前後へ広げる量。more_*・front・back は下の端の広がり）。"""
            g = (out + inn) / 2
            # 下の端は少し伸ばす（すわると、ももの箱の端と同じ平面に重なってちらつく）
            return o.box(part, (-1.5 + s * (out - g), y, -1.5), (3, h, 3), (g, 0.06, dz),
                         flare=((more_in, more_out) if s > 0 else (more_out, more_in)) + (front, back)).fill(cloth)

        leg = tube(f'leg_{side}', 0, 6, 0.85, 0.12, 0.6, 0.85, 0, 0.5, 0.45)
        knee = tube(f'shin_{side}', -0.3, 3, 1.62, 0.11, 1.0, 0.1, -0.2, 0.1, 0.2)
        shin = tube(f'shin_{side}', 2.5, 2, 1.85, -0.08, 1.25, -1.05, -0.35, -0.75, -0.8)
        hem = tube(f'shin_{side}', 4.2, 1, 0.72, -0.35, 0.45, 0.1, 0.05, 0.1, 0.1).fill(Dye(255))      # 折り返し
        near, far = (0, 2) if side == 'l' else (2, 0)       # 前の面の、内側の列と外側の列
        for piece in (leg, knee, shin):
            piece.fill(Dye(186), only=(inner,))
            for y in range(piece.size[1]):
                piece.put('front', near, y, Dye(206))
                piece.put('back', far, y, Dye(206))
        leg.art(outer, ['ppp', 'pdp', 'ppp'], {'p': Dye(255), 'd': dark}, y=1)
        leg.dots('front', [(1, 0), (far, 1), (1, 4), (far, 5)], fold).dots('back', [(1, 2), (near, 3), (1, 5)], fold).dots(outer, [(0, 5), (2, 4)], fold)
        knee.art('front', ['kkk', 'kkk'], {'k': Dye(182)})
        knee.rows(2, Lit(255))
        knee.dots('back', [(0, 0), (1, 1), (2, 0)], fold)
        shin.dots('front', [(1, 0), (far, 1)], fold).dots('back', [(1, 1), (0, 0)], fold).dots(outer, [(0, 0), (1, 1)], fold)
        shin.rows(1, Dye(196))
        hem.fill(Dye(222), only=(inner,))
        shoe = o.box(f'shin_{side}', (-1.5, 4, -2.8), (3, 2, 4), (0, 0, 0.1), flare=(0.05, 0.05, 0.15, 0.1)).fill((74, 62, 56))
        shoe.rows(-1, (42, 36, 36))
        shoe.rows(0, (92, 78, 70), only=('front',))
    glove = o.box('forearm_l', (-1, 3, -1), (2, 2, 2), (0.3, 0.05, 0.3)).fill((206, 158, 84))
    glove.rows(0, (160, 116, 58))
    return o


def hoodie_outfit():
    """パーカーとショートパンツ: 袖の余る大きめのパーカー（染まる）。フードは首の後ろに小さくまとめる。"""
    o = Outfit('hoodie_outfit', 307, hide=('skirt', 'chest'))
    c, sh, rib = Dye(244), Dye(214), Dye(196)
    t = body(o, c, (0.62, 0.1, 0.7))
    t.dots('front', [(2, 1), (3, 1), (2, 2), (3, 2)], sh)
    h = o.box('hips', (-3.5, -3, -2), (7, 3, 4), (0.44, 0.05, 0.5)).fill(c)
    h.rows(-1, rib)
    for face in AROUND:
        w, _ = h.span(face)
        for x in range(0, w, 2):
            h.put(face, x, 2, Dye(176))
    # お腹のポケット
    p = o.box('torso', (-2, -2.6, -2.8), (4, 3, 1), (0.1, 0, -0.1)).fill(Dye(236))
    p.art('front', ['.pppp.'.strip('.'), 'spps', 'dppd'], {'p': Dye(248), 's': rib, 'd': rib})
    # 首まわりに折りたたんだフード（前は開き、後ろは小さくふくらむ）と、ひも
    for side in (1, -1):
        o.box('torso', (-0.5, -0.8, -2), (1, 2, 4), (0.15, 0, 0.15), pivot=(side * 2.7, -8.0, -0.2), rot=(0, side * -0.16, side * 0.3)).fill(Dye(250)).rows(-1, sh)
        o.box('torso', (-0.5, 0, -0.5), (1, 3, 1), (-0.3, 0, -0.3), pivot=(side * 1.0, -6.9, -2.5), rot=(0, 0, side * -0.06)).fill(WHITE).rows(-1, Lit(255))
    b = o.box('torso', (-2.5, -8.6, 1.3), (5, 3, 1), (0.3, 0.1, 0.35)).fill(Dye(250))
    b.rows(-1, sh)
    b.dots('back', [(1, 1), (2, 1), (3, 1)], sh)
    f = o.box('torso', (-2, -7.9, -2.6), (4, 1, 1), (0.15, 0.1, -0.1)).fill(Dye(250))
    f.rows(0, Dye(236))
    # 胸の小さな印（型の光の色の星）
    o.box('torso', (1.1, -5.6, -2.55), (1, 1, 1), (0.05, 0.05, -0.25)).fill(Lit(255), noise=0)
    for side in 'lr':
        a = sleeve(o, side, c, (0.55, 0.1, 0.55))
        a.dots('side_b' if side == 'l' else 'side_a', [(0, 1), (1, 1)], WHITE)
    k = cuff(o, c, (0.5, 0.0, 0.5))
    k.rows(4, sh)
    k = o.box('forearm_l', (-1, 4.6, -1), (2, 1, 2), (0.3, 0.1, 0.3)).fill(rib)
    # ショートパンツ
    jean, jean_sh, seam = (70, 88, 126), (52, 66, 100), (214, 176, 108)
    left = None
    for side in 'lr':
        s = o.box(f'leg_{side}', (-1.5, 0, -1.5), (3, 3, 3), (0.26, 0.1, 0.26) if side == 'l' else (0.26, 0.115, 0.285), mirror_of=left)
        left = left or s
        s.fill(jean)
        s.rows(0, jean_sh).rows(-1, (150, 168, 200))
        s.dots('side_a', [(1, 1)], seam).dots('side_b', [(1, 1)], seam)
    return o


def starry_dress():
    """星空のドレス: 上は染めた色、裾へ向かって夜空になる長いドレス。裾で星がまたたく。"""
    o = Outfit('starry_dress', 308, hide=('skirt', 'chest'))
    s = o.cloth(14, top=HIGH, flare=0.31, settle=0.4, pleat=0.2, half=(3.68, 2.2), texels=16, stars=26)
    for y in range(16):
        for x in range(s.columns):
            s.put(x, y, o.vary(Dye(250 if x % 4 < 2 else 224), 2))
            if y > 8 and o.rng.random() < 0.05 + 0.012 * (y - 8):       # 天の川の、かすかな星の雲
                s.put(x, y, o.vary(((52, 58, 120), (70, 62, 132), (44, 66, 128))[(x + y) % 3], 6))
    s.rows(15, GOLD)
    for x in range(0, s.columns, 4):
        s.put(x, 15, GOLD_SH)
    t = body(o, Dye(246), (0.24, 0.06, 0.24))
    # 胸元の金の縁と、真ん中の星
    e = o.box('torso', (-3, -8, -1.5), (6, 4, 3), (0.34, 0.16, 0.34))
    e.art('front', ['gGGGGg', '.gGGg.', '..gg..'], {'g': GOLD, 'G': Dye(255)})
    e.art('back', ['gggggg'], {'g': GOLD}).art('side_a', ['ggg'], {'g': GOLD_SH}).art('side_b', ['ggg'], {'g': GOLD_SH})
    o.box('torso', (-0.5, -5.9, -2.35), (1, 1, 1), (0.1, 0.1, -0.25)).fill(Lit(255), noise=0)
    # 夜空の帯と、金の縁
    w = o.box('torso', (-3, -3, -1.5), (6, 2, 3), (0.4, 0.1, 0.4)).fill((36, 42, 98))
    w.rows(0, GOLD)
    h = o.box('hips', (-3.5, -4, -2), (7, 1, 4), (0.36, 0.12, 0.36)).fill(Dye(250))
    # 短く重なる袖（夜空の色の縁）と、左の手首の輪
    for side in 'lr':
        a = o.box(f'arm_{side}', (-1.5, -0.9, -1.5), (3, 2, 3), (0.2, 0.1, 0.2)).fill(Dye(250))
        a.rows(1, Dye(206))
        d = o.box(f'arm_{side}', (-1, -0.5, -1), (2, 3, 2), (0.28, 0, 0.28)).fill((36, 42, 98))
        d.rows(2, GOLD)
    o.box('arm_r', (-1, 1.5, -1), (2, 3, 2), (0.06, 0.02, 0.06)).fill(SKIN)
    o.box('forearm_l', (-1, 3, -1), (2, 1, 2), (0.14, 0, 0.14)).fill(GOLD)
    return o


OUTFITS = (long_skirt, maid_dress, sailor_uniform, hakama, lab_coat, mechanic_overalls, hoodie_outfit, starry_dress)



def textures(te, save):
    from PIL import Image
    for make in OUTFITS:
        o = make()
        save(o.image(Image), te / f'android_outfit_{o.style}.png')


def java(pkg):
    """GeneratedAndroidOutfits.java の中身。"""
    def f(*values):
        return ', '.join(f'{v:g}F' for v in values)

    rows = []
    for make in OUTFITS:
        o = make()
        boxes = ',\n'.join(
            f'                    new Box("{p.part}", {p.uv[0]}, {p.uv[1]}, {f(*p.at)}, {f(*p.size)}, {f(*p.grow)}, {f(*p.pivot)}, {f(*p.rot)}, {f(*p.flare)})'
            for p in o.pieces)
        cloths = ',\n'.join(
            f'                    new Cloth({c.uv[0]}, {c.uv[1]}, {c.columns}, {c.length}, {f(c.shape[0], c.shape[1], *c.shape[2], *c.shape[3:-1])}, {c.shape[-1]})'
            for c in o.cloths)
        hide = ', '.join(f'"{h}"' for h in sorted(o.hide))
        rows.append(f'            Map.entry("{o.style}", new Outfit(\n                    List.of(' + (f'\n{boxes}' if boxes else '')
                    + '),\n                    List.of(' + (f'\n{cloths}' if cloths else '') + f'),\n                    Set.of({hide})))')
    body = ',\n'.join(rows)
    return (f'package {pkg}.generated;\n\n'
            'import java.util.List;\nimport java.util.Map;\nimport java.util.Set;\n\n'
            '/** Generated from tools/android_outfits.py. */\n'
            'public final class GeneratedAndroidOutfits {\n'
            '    /** 体の部位 part に重ねる箱: 絵の場所、位置、大きさ、各面を広げる量、支点、回転（ラジアン）、下の端を外へ広げる量（右・左・前・後ろ）。 */\n'
            '    public record Box(String part, int u, int v, float x, float y, float z, float w, float h, float d,\n'
            '                      float growX, float growY, float growZ, float pivotX, float pivotY, float pivotZ,\n'
            '                      float rotX, float rotY, float rotZ, float flareRight, float flareLeft, float flareFront, float flareBack) {}\n\n'
            '    /** 腰から垂れる布（tools/android_outfits.py の Outfit.cloth）。columns・rows は絵のドット。 */\n'
            '    public record Cloth(int u, int v, int columns, int rows, float top, float length, float halfX, float halfZ,\n'
            '                        float flare, float settle, float pleat, float openFront, float swing, float over, int stars) {}\n\n'
            '    /** hide: 隠す制服の部品（skirt・chest・shins など）。 */\n'
            '    public record Outfit(List<Box> boxes, List<Cloth> cloths, Set<String> hide) {}\n\n'
            f'    public static final int WIDTH = {WIDTH}, LAYER = {LAYER};\n\n'
            '    /** 服の見た目の種類（AndroidAccessoryItem.style）→ 形。 */\n'
            f'    public static final Map<String, Outfit> BY_STYLE = Map.ofEntries(\n{body}\n    );\n\n'
            '    private GeneratedAndroidOutfits() {}\n'
            '}\n')
