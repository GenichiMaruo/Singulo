"""アンドロイドの服（装飾の「服」の枠）の形と絵。

服は、体（client/AndroidModel）の部位に重ねる少し大きい箱と、腰から垂れる布（client/AndroidDrape が脚の動きに合わせて
頂点を決める）でできている。箱の寸法と絵の場所はここだけで決め、Java へは GeneratedAndroidOutfits として書き出す。

絵は1枚（128×192）に3つの層を縦に並べる: 上から、染める層（灰色。染めた色を掛ける）、染めない層、型の光の色の層。
同じドットは1つの層にだけ置く（同じ面を3回描くので、重なるとちらつく）。
"""
import functools
import math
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
        self.bells = []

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

    def bell(self, x, y):
        """列 x・段 y の下の端に、小さな金の鈴を下げる（client/AndroidDrape.bells）。絵は服ごとに1つ。"""
        self.bells.append((x, y))
        if self.outfit.bell_uv is None:
            u, v = self.outfit.bell_uv = self.outfit.room(8, 4)
            for j in range(4):
                for i in range(8):
                    self.outfit.put(u + i, v + j, (250, 220, 132) if j < 2 else GOLD if j == 2 else (92, 62, 30) if i % 2 else GOLD_SH)


# 脚の箱の、内側の面の位置（体の脚の面のすぐ外。脚の中心からの距離）
LEG_INNER = {'leg': 1.42, 'shin': 1.47}


def apart(part, at, w, grow, flare):
    """脚の服の厚みを、外側だけに付ける。内側にも付けると、左右の脚の間の隙間がなくなって、1つの筒に見える。

    内側へ出た分は1割だけ残す（重ねた布どうしが同じ平面に来て、ちらつかないように）。
    """
    side = 1 if part.endswith('_l') else -1
    low, high = at[0] - grow[0], at[0] + w + grow[0]
    edge = LEG_INNER[part[:-2]]
    inner = -low if side > 0 else high
    if inner > edge:
        inner = edge + (inner - edge) * 0.1
        low, high = (-inner, high) if side > 0 else (low, inner)
    wide = (high - low - w) / 2
    right, left, front, back = flare
    if side > 0:
        right = min(right, 0)
    else:
        left = min(left, 0)
    return (round(low + wide, 4), at[1], at[2]), (round(wide, 4), grow[1], grow[2]), (right, left, front, back)


# 体（client/AndroidModel.createLayer）の箱: 位置・大きさ・広げる量
BODY = {
    'torso': ((-3, -8, -1.5), (6, 8, 3), (0, 0, 0)), 'hips': ((-3.5, -3, -2), (7, 3, 4), (0, 0, 0)),
    'arm_l': ((-1, -0.5, -1), (2, 5, 2), (-0.05,) * 3), 'forearm_l': ((-1, 0, -1), (2, 5, 2), (-0.1,) * 3),
    'arm_r': ((-1, -0.5, -1), (2, 5, 2), (-0.05,) * 3), 'forearm_r': ((-1.5, 0, -1.5), (3, 5, 3), (-0.1,) * 3),
    'leg_l': ((-1.5, 0, -1.5), (3, 6, 3), (-0.1, 0, -0.1)), 'shin_l': ((-1.5, 0, -1.5), (3, 6, 3), (-0.05,) * 3),
    'leg_r': ((-1.5, 0, -1.5), (3, 6, 3), (-0.1, 0, -0.1)), 'shin_r': ((-1.5, 0, -1.5), (3, 6, 3), (-0.05,) * 3)}
# 曲がる所（ひじ・ひざ）: 先の部位 → 根元の部位と、根元の部位の中での高さ
JOINT = {'forearm_l': ('arm_l', 4.5), 'forearm_r': ('arm_r', 4.5), 'shin_l': ('leg_l', 6), 'shin_r': ('leg_r', 6)}
# 重なる面どうしを、少なくともこれだけ離す（ピクセル。近いと、離れて見たときにちらつく）
APART = 0.02


class Solid:
    """面の重なりを調べる箱。piece がなければ体（動かさない）。"""

    def __init__(self, part, at, size, grow, flare=(0, 0, 0, 0), piece=None):
        self.part, self.piece = part if part in BODY else part.split('_')[0], piece
        self.low = [at[i] - grow[i] for i in range(3)]
        self.high = [at[i] + size[i] + grow[i] for i in range(3)]
        self.flat = {(1, -1), (1, 1)} | {side for side, f in zip(((0, -1), (0, 1), (2, -1), (2, 1)), flare) if not f}

    def plane(self, axis, sign):
        return self.high[axis] if sign > 0 else self.low[axis]

    def move(self, axis, sign, to):
        """axis の sign の側の面を to へ動かす（反対の面と絵はそのまま）。"""
        (self.high if sign > 0 else self.low)[axis] = to
        p, middle, half = self.piece, (self.low[axis] + self.high[axis]) / 2, (self.high[axis] - self.low[axis]) / 2
        p.at = tuple(round(middle - p.size[i] / 2, 4) if i == axis else v for i, v in enumerate(p.at))
        p.grow = tuple(round(half - p.size[i] / 2, 4) if i == axis else v for i, v in enumerate(p.grow))

    def reach(self, height):
        """曲がる所（高さ height）から、横（x）に見たときの、いちばん近い所と遠い所までの距離。"""
        y, z = (self.low[1] - height, self.high[1] - height), (self.low[2], self.high[2])
        near = [0 if a <= 0 <= b else min(abs(a), abs(b)) for a, b in (y, z)]
        return math.hypot(*near), math.hypot(max(map(abs, y)), max(map(abs, z)))

    def meets(self, other, axis):
        """axis を向く面どうしが、同じ平面に来たら重なるか（曲がる所をはさむ箱は、曲げたときも）。"""
        if self.part == other.part:
            return all(min(self.high[i], other.high[i]) - max(self.low[i], other.low[i]) > 0.01 for i in range(3) if i != axis)
        for tip, base in ((self, other), (other, self)):
            joint = JOINT.get(tip.part)
            if joint and joint[0] == base.part and axis == 0:       # 曲げても、左右の面の平面は変わらない
                a, b = tip.reach(0), base.reach(joint[1])
                return min(a[1], b[1]) > max(a[0], b[0]) and max(a[0], b[0]) < 3.6
            if joint and joint[0] == base.part and axis == 2:       # まっすぐ伸ばしたときの、前後の面
                return base.high[1] - joint[1] - tip.low[1] > 0.01
        return False


class Outfit:
    def __init__(self, style, seed, hide=()):
        self.style, self.hide, self.pieces, self.cloths = style, set(hide), [], []
        self.rng = random.Random(seed)
        self.pixels = {}
        self.shelf = [0, 0, 0]              # 次に置く x、棚の上、棚の高さ
        self.bell_uv = None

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
        if part[:-2] in LEG_INNER and w >= 3 and not any(pivot) and not any(rot):
            at, grow, flare = apart(part, at, w, grow, flare)
        uv = mirror_of.uv if mirror_of else self.room(2 * (w + d), h + d)
        piece = Piece(self, part, at, size, grow, pivot, rot, uv, flare)
        self.pieces.append(piece)
        return piece

    def cloth(self, length, top=-2.3, half=(3.62, 2.12), flare=0.26, settle=0.5, pleat=0.0, columns=40, open_front=0.0, swing=1.0,
              over=0.0, stars=0, texels=None, hem=0.0):
        """腰から垂れる布。

        top: 腰の部位の中の上の端、half: 腰まわりの半分の大きさ（x, z）、flare: 広がる角度（ラジアン）、
        settle: 裾へ行くほど広がりを抑える割合、pleat: ひだの深さ、
        hem: 裾へ行くほど外へふわりと反る角度（ひだも裾へ向けて深くなる）、open_front: 前の真ん中から片側へ開ける角度（ラジアン。0 なら
        閉じた筒。負なら、前ではなく後ろを開ける: エプロン）、swing: 体の動き（制服のスカートの揺れ）を受ける強さ、
        over: 体や脚から離す隙間。2枚目からの布は、1枚目の布の表に沿わせ、そこから離す隙間（負なら内側）になる、
        stars: 裾でまたたく星の数（0 でなければ、染めた色は裾へ向かって夜空の色に変わる）。

        絵の列 0 は、前の真ん中（前を開ける布では体の左の前の端、後ろを開ける布では体の右の後ろの端）で、体の左へ回る。
        """
        rows = texels or length
        cloth = Cloth(self, self.room(columns, rows), columns, rows)
        cloth.shape = (top, length, half, flare, settle, hem, pleat, open_front, swing, over, stars)
        self.cloths.append(cloth)
        return cloth

    def settle(self):
        """同じ平面に来た面を離す。外側の面（同じなら、あとに作った箱の面）を少し外へ動かす。

        ひじやひざを曲げると、上下の箱の横の面どうしが同じ平面で重なる。袖の太さが上腕と前腕で同じだと、そこがちらつく。
        """
        solids = [Solid(part, *box) for part, box in BODY.items() if not (part.startswith('shin') and 'shins' in self.hide)]
        solids += [Solid(p.part, p.at, p.size, p.grow, p.flare, p) for p in self.pieces if not any(p.rot)
                   and not any(p.pivot)]
        for _ in range(60):
            moved = False
            for i, b in enumerate(solids):
                for a in solids[:i]:
                    for axis, sign in a.flat & b.flat:
                        gap = (b.plane(axis, sign) - a.plane(axis, sign)) * sign
                        if abs(gap) > APART - 1e-3 or not a.meets(b, axis):
                            continue
                        inner, outer = (a, b) if gap >= 0 or not a.piece else (b, a)
                        if outer.piece:
                            outer.move(axis, sign, inner.plane(axis, sign) + sign * APART)
                            moved = True
            if not moved:
                return self
        raise ValueError(f'{self.style}: 重なる面を離せない')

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
    s = o.cloth(12, top=HIGH, flare=0.24, settle=0.42, pleat=0.18, hem=0.4)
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


def bodice(o, base, z, out=0.75, end=None, inset=0.12, ys=(-6.7, -5.3, -3.9), art=None, colors=None):
    """身ごろの前の厚み: 制服の胸当て（服では隠す）の代わりに、なだらかに前へ出て、腰へ戻る（装甲板があるときは描かない）。

    base: 柄を写す胴の箱、z: 始まる深さ（下の服の前の面）、out: 前へ出る量、end: 腰へ戻ったときの深さ（なければ z）、
    inset: 左右を服の横の面より内側へ入れる幅、ys: 始まり・いちばん前・終わりの高さ（制服の胸当ては -7〜-4 なので、中心をそろえる。ゆるい服では、終わりを下げて垂らす）、art: 写した柄の上に置く絵（上の箱が2段、残りが下の箱）。
    """
    end = z if end is None else end
    top = int(ys[0] + 8)
    pieces = []
    for (y0, y1), h, first, z0, z1 in ((ys[:2], 2, 0, z, z + out), (ys[1:], round(ys[2] - ys[1] - 0.1), 2, z + out, end)):
        p = o.box('torso_bodice', (-3, (y0 + y1 - h) / 2, -2), (6, h, 1), (-inset, (y1 - y0 - h) / 2, z0 - 2), flare=(0, 0, z1 - z0, 0))
        u, v = base.faces['front'][:2]
        for y in range(h):
            row = top + first + y
            for x in range(6):
                c = o.pixels.get((u + x, v + row))
                if c is not None:
                    p.put('front', x, y, shade(c, -8) if first else c)
            for face, x in (('side_a', 0), ('side_b', 5)):
                c = o.pixels.get((u + x, v + row))
                if c is not None:
                    p.put(face, 0, y, shade(c, -8))
            if art and first + y < len(art):
                p.art('front', [art[first + y]], colors, y=y)
        if not first:
            for x in range(6):
                c = p.outfit.pixels.get((p.faces['front'][0] + x, p.faces['front'][1]))
                if c is not None:
                    p.put('up', x, 0, c)
        pieces.append(p)
    return pieces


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
    o.box('torso', (-0.5, -7.4, -2.45), (1, 1, 1), (-0.05, -0.05, -0.2)).fill(Lit(255), noise=0)
    # 胸当て（縁は細かいフリル）と肩ひも
    b = o.box('torso', (-2, -5.6, -2.3), (4, 5, 1), (0.1, 0, -0.32)).fill(WHITE)
    b.rows(0, WHITE_SH)
    b.dots('front', [(1, 0), (2, 0)], WHITE)
    b.dots('front', [(0, 2), (3, 2), (0, 4), (3, 4)], WHITE_SH)
    bodice(o, t, 1.99, ys=(-6.4, -5.2, -3.9), art=['.WwwW.', '.swws.', '.WwwW.'], colors={'w': WHITE, 'W': (244, 240, 240), 's': WHITE_SH})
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
    bodice(o, t, 2.18, out=0.65, inset=-0.52, art=['DDttDD', 'wDDDDw', '.wDDw.'], colors={'D': Dye(250), 't': WHITE_SH, 'w': WHITE})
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
    bodice(o, t, 1.96, out=0.65, inset=-0.3, art=['CwwawC', '.CwwC.', '..CC..'], colors={'w': WHITE, 'C': Dye(240), 'a': SKIN})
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
    bodice(o, t, 1.87, out=0.65, end=2.36, inset=-0.36, ys=(-6.7, -5.3, -0.7), art=['tttttt'], colors={'t': tank})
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
    bodice(o, t, 2.22, out=0.55, end=2.45, inset=-0.35, ys=(-6.7, -5.3, -2.5))[0].dots('front', [(4, 1)], Lit(255))
    # お腹のポケット
    p = o.box('torso', (-2, -2.6, -2.8), (4, 3, 1), (0.1, 0, -0.1)).fill(Dye(236))
    p.art('front', ['.pppp.'.strip('.'), 'spps', 'dppd'], {'p': Dye(248), 's': rib, 'd': rib})
    # 首まわりに折りたたんだフード（前は開き、後ろは小さくふくらむ）と、ひも
    for side in (1, -1):
        o.box('torso', (-0.5, -0.8, -2), (1, 2, 4), (0.15, 0, 0.15), pivot=(side * 2.7, -8.0, -0.2), rot=(0, side * -0.16, side * 0.3)).fill(Dye(250)).rows(-1, sh)
        o.box('torso', (-0.5, 0, -0.5), (1, 3, 1), (-0.3, 0, -0.3), pivot=(side * 1.0, -6.9, -2.55), rot=(-0.16, 0, side * -0.06)).fill(WHITE).rows(-1, Lit(255))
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
    bodice(o, t, 1.86, art=['.gGGg.', '..gg..'], colors={'g': GOLD, 'G': Dye(255)})
    o.box('torso', (-0.5, -5.9, -2.95), (1, 1, 1), (0.1, 0.1, -0.15)).fill(Lit(255), noise=0)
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


def turn(*steps):
    """順にかける回転（('x'|'y'|'z', 角度) を先にかける方から）を、box の rot（x, y, z。Z・Y・X の順の行列）に直す。"""
    m = [[1, 0, 0], [0, 1, 0], [0, 0, 1]]
    for axis, a in steps:
        c, s = math.cos(a), math.sin(a)
        r = {'x': [[1, 0, 0], [0, c, -s], [0, s, c]], 'y': [[c, 0, s], [0, 1, 0], [-s, 0, c]], 'z': [[c, -s, 0], [s, c, 0], [0, 0, 1]]}[axis]
        m = [[sum(r[i][k] * m[k][j] for k in range(3)) for j in range(3)] for i in range(3)]
    return round(math.atan2(m[2][1], m[2][2]), 4), round(math.asin(max(-1, min(1, -m[2][0]))), 4), round(math.atan2(m[1][0], m[0][0]), 4)


def frill(piece, light=WHITE, dark=WHITE_SH, only=AROUND):
    """フリル: 1列おきに明るい山と暗い谷。2段以上なら、いちばん下の段は山だけを残して波形にする。"""
    for face in only:
        w, h = piece.span(face)
        for y in range(h):
            for x in range(w):
                if h == 1 or y < h - 1 or x % 2 == 0:
                    piece.put(face, x, y, piece.outfit.vary(light if x % 2 == 0 else dark, 2))
    return piece


def bare(o, part, y, h, grow=0.06):
    """制服の袖や靴下の上に重ねる素肌。"""
    w = 3 if part[:3] in ('leg', 'shi') else 2
    return o.box(part, (-w / 2, y, -w / 2), (w, h, w), (grow, 0.05, grow)).fill(SKIN)


def pumps(o, side, c, dark):
    """低い靴（左右の太さを少し変える: 足をそろえると同じ平面に重なってちらつく）。"""
    k = 0 if side == 'l' else 0.025
    b = o.box(f'shin_{side}', (-1.5, 4, -1.5), (3, 2, 3), (0.13 + k, 0.02 + k, 0.13 + k)).fill(c)
    b.rows(1, dark)
    b.dots('front', [(1, 0)], SKIN if o.style == 'stage_outfit' and side == 'r' else c)
    toe = o.box(f'shin_{side}', (-1.5, 5, -2.5), (3, 1, 1), (0.1 + k, 0.03 + k, 0.05)).fill(c)
    toe.dots('front', [(0, 0), (2, 0)], shade(c, -14))
    return b


def stage_outfit():
    """ステージ衣装: 左の肩を出した上着に、右前が短く左後ろへ長くなる2段のフリルのスカート。左の腰に大きなリボン。"""
    o = Outfit('stage_outfit', 309, hide=('skirt', 'chest'))

    def hem(x, short, long):
        """裾の段: 右前（列 35）が短く、左後ろ（列 15）が長い。"""
        return round((long + short) / 2 + (long - short) / 2 * math.cos(math.tau * (x // 2 * 2 + 1 - 15) / 40))

    waist = dict(flare=0.4, settle=0.35, half=(3.66, 2.16), swing=1.2)
    under = o.cloth(12, pleat=0.24, **waist)
    upper = o.cloth(8, pleat=0.24, over=0.42, **waist)
    for cloth, short, long, light, dark in ((under, 5, 12, 176, 142), (upper, 3, 8, 252, 214)):
        for x in range(cloth.columns):
            h, hill = hem(x, short, long), x % 4 < 2
            for y in range(h):
                cloth.put(x, y, o.vary(Dye(light if hill else dark), 2))
            cloth.put(x, h - 2, o.vary(WHITE if hill else WHITE_SH, 2))
            if hill:
                cloth.put(x, h - 1, o.vary(WHITE, 2))
            if cloth is upper:
                cloth.put(x, h - 3, Lit(255))
    # 腰のリボンの長い端: スカートの表に沿って揺れる（ほかの所は何も塗らない）
    tails = o.cloth(11, over=0.62, **waist)
    for x0, long, step in ((4, 9, 1), (8, 11, 0)):
        for x in range(3):                          # 端は斜めに切る
            for y in range(long - (x if step else 2 - x)):
                tails.put(x0 + x, y, o.vary(Dye(255) if x == 1 else WHITE, 2))
    # 上着: 右の肩から左のわきへ斜めに切れ、左の肩は素肌
    t = body(o, Dye(240), (0.26, 0.06, 0.26))
    for x, h in enumerate((0, 1, 2, 2, 3, 3)):
        for y in range(h):
            t.put('front', x, y, SKIN)
            t.put('back', 5 - x, y, SKIN_SH)
    for y in range(4):
        t.dots('side_b', [(0, y), (1, y), (2, y)], SKIN_SH if y == 3 else SKIN)
    t.fill(SKIN, only=('up',))
    t.dots('up', [(0, 0), (0, 1), (0, 2)], Dye(240))
    for y in range(4, 8):                           # 身ごろの切り替えの線
        for x in (1, 4):
            t.put('front', x, y, Dye(204))
            t.put('back', x, y, Dye(204))
    t.dots('front', [(2, 4), (3, 4), (2, 6), (3, 6)], GOLD)
    bodice(o, t, 1.78, out=0.8, ys=(-5.95, -5.1, -3.85), art=['DdDDdD'] * 3, colors={'D': Dye(244), 'd': Dye(208)})
    # 斜めのフリル（前・後ろ・左のわき）
    for z, back in ((-2.3, False), (2.0, True)):
        f = o.box('torso', (-4, -0.7, -0.5), (8, 2, 1), (-0.1, -0.05, -0.2), pivot=(0.1, -6.35, z), rot=(0, 0, 0.47),
                  flare=(0, 0, 0.05 if back else 0.55, 0.55 if back else 0.05))
        frill(f)
        f.fill(WHITE_SH, only=('up',))
    frill(o.box('torso', (3, -4.9, -2), (1, 2, 4), (-0.2, -0.05, 0.1), flare=(0, 0.45, 0.1, 0.1)))
    # 肩の留め飾り（金の星と、型の光の色の石）
    o.box('torso', (-3.1, -8.1, -3.25), (2, 2, 1), (-0.1, -0.1, -0.2)).fill(GOLD).rows(1, GOLD_SH)
    o.box('torso', (-2.6, -7.6, -3.3), (1, 1, 1), (-0.1, -0.1, -0.05)).fill(Lit(255), noise=0)
    o.box('hips', (-3.5, -3, -2), (7, 1, 4), (0.4, 0.12, 0.4)).fill(Dye(212))
    # 左の腰の大きなリボン（正面からも横からも見えるよう、左前を向く）
    at, face = (3.5, -2.3, -2.5), ('y', -0.62)
    for side in (1, -1):
        loop = o.box('hips_bow', (-1.5, 0.3, -0.5), (3, 3, 1), (-0.55, 0, 0.05), pivot=at, rot=turn(('z', side * -(math.pi / 2 + 0.22)), face),
                     flare=(0.7, 0.7, 0.3, 0.3)).fill(Dye(255))
        for f in ('front', 'back'):
            for y in range(3):
                loop.put(f, 0, y, WHITE)
                loop.put(f, 2, y, WHITE)
            loop.put(f, 1, 0, Dye(176))
        loop.fill(WHITE, only=('side_a', 'side_b'))
        loop.fill(Dye(214), only=('down',))
    o.box('hips_bow', (-1, -1, -1), (2, 2, 2), (-0.25, -0.11, -0.15), pivot=at, rot=turn(face)).fill(Dye(232)).rows(1, Dye(196))
    # 左腕: 素肌と、ひじ上からの長い手袋
    bare(o, 'arm_l', -0.5, 4)
    o.box('arm_l', (-1, 2.7, -1), (2, 2, 2), (0.17, 0.02, 0.17)).fill(Dye(236))
    frill(o.box('arm_l', (-1, 1.9, -1), (2, 1, 2), (0.6, 0, 0.6), flare=(-0.35,) * 4))
    k = cuff(o, Dye(236), (0.15, 0.02, 0.15))
    k.rows(3, Lit(255)).rows(4, SKIN)
    # 右腕: 肩当ての下から出る短い袖と、フリル
    o.box('arm_r', (-1.5, -0.9, -1.5), (3, 2, 3), (0.2, 0.1, 0.2)).fill(Dye(246)).rows(1, Dye(206))
    frill(o.box('arm_r', (-1, 1.1, -1), (2, 1, 2), (0.45, 0, 0.45), flare=(0.35,) * 4))
    bare(o, 'arm_r', 1.5, 3)
    # 脚: 右は短い靴下、左はひざ上の靴下とガーター
    shoe, sole, sock = Dye(214), Dye(150), Dye(116)
    bare(o, 'leg_r', 0, 6, 0.02)
    bare(o, 'leg_l', 0, 3, 0.02)
    bare(o, 'shin_r', 0, 4, 0.03)
    o.box('leg_l', (-1.5, 2.2, -1.5), (3, 4, 3), (0.07, 0.03, 0.07)).fill(sock).rows(1, WHITE)
    frill(o.box('leg_l', (-1.5, 1.5, -1.5), (3, 1, 3), (0.2, 0, 0.2), flare=(0.4,) * 4))
    o.box('leg_l', (-1.5, 1.2, -1.5), (3, 1, 3), (0.24, -0.25, 0.24)).fill(Dye(255))
    o.box('shin_l', (-1.5, 0, -1.5), (3, 5, 3), (0.09, 0.05, 0.09)).fill(sock)
    o.box('shin_r', (-1.5, 3, -1.5), (3, 2, 3), (0.09, 0, 0.09)).fill(WHITE)
    frill(o.box('shin_r', (-1.5, 2.8, -1.5), (3, 1, 3), (0.12, 0, 0.12), flare=(0.3,) * 4))
    for side in 'lr':
        pumps(o, side, shoe, sole)
    return o


CREAM, CREAM_SH = (250, 241, 224), (226, 212, 194)
DIAMOND = ['.D.', 'DDD', '.D.', '...']


def diamonds(piece, face, x0, w, shift=0):
    """ひし形の模様（3列ごと）。"""
    _, h = piece.span(face)
    for y in range(h):
        for x in range(w):
            on = DIAMOND[(y + shift) % 4][x % 3] == 'D'
            piece.put(face, x0 + x, y, piece.outfit.vary(Dye(246) if on else CREAM, 2))


def harlequin_dress():
    """道化師のドール服: 体の右は無地（染まる）、左は生成りにひし形。先のとがった裾に鈴が付き、脚の色は左右が逆。"""
    o = Outfit('harlequin_dress', 310, hide=('skirt', 'chest'))
    plain, deep = Dye(246), Dye(206)
    s = o.cloth(8, flare=0.72, settle=0.6, half=(3.66, 2.16), swing=1.1)
    for x in range(s.columns):
        panel, k = divmod(x, 5)
        tip = 8 if panel % 2 == 0 else 6
        h = tip - abs(k - 2)
        dyed = panel % 2 == 0
        for y in range(h):
            s.put(x, y, o.vary((deep if k in (0, 4) else plain) if dyed else (CREAM_SH if k in (0, 4) else CREAM), 2))
        if not dyed and k == 2:
            s.put(x, 3, plain)
        if not dyed and 1 <= k <= 3:
            s.put(x, 2, plain)
            if k == 2:
                s.put(x, 1, plain)
        s.put(x, h - 1, GOLD if k % 2 == 0 else GOLD_SH)
        if k == 2:
            s.bell(x, tip)
    petticoat = o.cloth(5, flare=0.72, settle=0.6, half=(3.66, 2.16), over=-0.3)
    for y in range(5):
        for x in range(petticoat.columns):
            if y < 4 or x % 4 < 2:
                petticoat.put(x, y, o.vary(WHITE if x % 4 < 2 else WHITE_SH, 2))
    # 胴: 真ん中で色が分かれる
    t = body(o, plain, (0.26, 0.06, 0.26))
    diamonds(t, 'front', 3, 3)
    diamonds(t, 'back', 0, 3)
    diamonds(t, 'side_b', 0, 3, 2)
    for y in range(8):
        t.put('front', 2, y, Dye(222))
    t.fill(CREAM, only=('up',))
    bodice(o, t, 1.78)
    for y, z in ((-6.6, -2.85), (-4.6, -2.85), (-2.6, -2.6)):       # 丸いボンボンのボタン
        p = o.box('torso', (-0.5, y, z), (1, 1, 1), 0.14).fill(WHITE)
        p.fill(WHITE_SH, only=('down', 'side_a'))
    # 首のひだ襟（2段）
    for y, grow, out in ((-8.35, 0.2, 0.95), (-7.75, 0.35, 0.7)):
        r = frill(o.box('torso_collar', (-3, y, -1.5), (6, 1, 3), (grow, -0.1, grow), flare=(out, out, out, out * 0.8)),
                  WHITE if y < -8 else Dye(255), WHITE_SH if y < -8 else Dye(212))
        r.fill(WHITE if y < -8 else Dye(230), only=('up',))
        r.fill(WHITE_SH if y < -8 else Dye(190), only=('down',))
    w = o.box('hips', (-3.5, -3, -2), (7, 1, 4), (0.38, 0.12, 0.38)).fill(GOLD)
    for face in AROUND:
        n, _ = w.span(face)
        for x in range(1, n, 2):
            w.put(face, x, 0, GOLD_SH)
    o.box('hips', (-0.5, -3, -2.75), (1, 1, 1), (0.05, 0.05, -0.1)).fill(Lit(255), noise=0)
    # 左の袖: 縞の大きなふくらみと、ほっそりした生成りの袖
    p = o.box('arm_l', (-1.5, -1.0, -1.5), (3, 2, 3), (0.35, 0.05, 0.35), flare=(0.45, 0.45, 0.45, 0.45))
    q = o.box('arm_l', (-1.5, 1.0, -1.5), (3, 2, 3), (0.8, 0.02, 0.8), flare=(-0.65, -0.65, -0.65, -0.65))
    for piece in (p, q):
        for face in ('front', 'back', 'side_a', 'side_b', 'up', 'down'):
            _, h = piece.span(face)
            for y in range(h):
                for x in range(3):
                    piece.put(face, x, y, o.vary(plain if x % 2 else CREAM, 2))
    q.rows(1, Dye(206))
    frill(o.box('arm_l', (-1, 2.9, -1), (2, 1, 2), (0.3, 0, 0.3), flare=(0.35,) * 4))
    sleeve(o, 'l', CREAM, (0.12, 0.02, 0.12))
    k = cuff(o, CREAM, (0.13, 0.02, 0.13), length=4)
    k.dots('front', [(0, 1), (1, 2)], plain).dots('side_b', [(0, 2), (1, 1)], plain)
    frill(o.box('forearm_l', (-1, 3.3, -1), (2, 1, 2), (0.2, 0, 0.2), flare=(0.45,) * 4), GOLD, GOLD_SH)
    # 右の袖: 籠手のじゃまにならない、短い無地
    sleeve(o, 'r', Dye(240), (0.16, 0.05, 0.16))
    elbow(o, Dye(236))
    # かぼちゃ型の下ばき（色は胴と同じ側。タイツは左右が逆）
    for side in 'lr':
        z = 1 if side == 'l' else -1
        d = 0 if side == 'l' else 0.03
        c, c_sh = (CREAM, CREAM_SH) if side == 'l' else (plain, deep)
        b = o.box(f'leg_{side}', (-1.5 + z * 0.3, 0, -1.5), (3, 3, 3), (0.42, 0.05, 0.5 + d), flare=((0, 0.5) if z > 0 else (0.5, 0)) + (0.45, 0.45)).fill(c)
        g = o.box(f'leg_{side}', (-1.5 + z * 0.3, 3, -1.5), (3, 1, 3), (0.62, 0.02, 0.85 + d), flare=((-0.25, -0.55) if z > 0 else (-0.55, -0.25)) + (-0.7, -0.7)).fill(c_sh)
        for face in AROUND:
            for y in range(3):
                b.put(face, 1, y, c_sh)
        # タイツ: 左は無地、右は縞
        thigh = o.box(f'leg_{side}', (-1.5, 0, -1.5), (3, 6, 3), (0.04, 0.03, 0.04))
        shin = o.box(f'shin_{side}', (-1.5, 0, -1.5), (3, 6, 3), (0.06, 0.05, 0.06))
        for n, piece in enumerate((thigh, shin)):
            for y in range(6):
                stripe = side == 'r' and (y + 6 * n) % 2 == 0
                piece.rows(y, CREAM if stripe else Dye(226 if side == 'l' else 236), noise=2)
        # 靴: 足首に上へとがった縁、つま先に金の玉
        shoe, dark = (CREAM, CREAM_SH) if side == 'l' else (Dye(232), Dye(176))
        pumps(o, side, shoe, dark)
        ankle = o.box(f'shin_{side}', (-1.5, 2.3, -1.5), (3, 2, 3), (0.42 + d, 0, 0.42 + d), flare=(-0.24,) * 4)
        for face in AROUND:
            ankle.dots(face, [(1, 0), (0, 1), (1, 1), (2, 1)], shoe)
        o.box(f'shin_{side}', (-0.5, 4.2, -3.0), (1, 1, 1), 0.08).fill(GOLD).rows(0, (250, 222, 140))
    return o


FUR, FUR_SH = (253, 251, 248), (226, 221, 222)
KNIT, KNIT_SH = (244, 232, 214), (216, 200, 182)


def fluff(piece, rough=0.34):
    """毛皮: 明るい毛と影の毛をまばらに混ぜる（下を向いた面は影だけ）。rough は下の端の影の多さ。"""
    for face in piece.faces:
        w, h = piece.span(face)
        for y in range(h):
            for x in range(w):
                dark = face == 'down' or piece.outfit.rng.random() < (0.16 if y < h - 1 else rough)
                piece.put(face, x, y, piece.outfit.vary(FUR_SH if dark else FUR, 3))
    return piece


def knit(piece):
    """毛糸の編み目: 縦のうね。"""
    for face in piece.faces:
        w, h = piece.span(face)
        for y in range(h):
            for x in range(w):
                piece.put(face, x, y, piece.outfit.vary(KNIT_SH if x % 2 else KNIT, 3))
    return piece


SNOWFLAKE = ['.f.f.', '..f..', 'fflff', '..f..', '.f.f.']


def winter_coat():
    """もこもこの冬コート: 毛皮で縁取ったAラインのコート（染まる）。胸に揺れるぽんぽん、裾に雪の結晶。毛糸のスカートと靴下、ブーツ。"""
    o = Outfit('winter_coat', 311, hide=('skirt', 'chest'))
    coat, deep, wood = Dye(246), Dye(206), (158, 104, 64)
    shape = dict(flare=0.42, settle=0.35, half=(3.8, 2.35), swing=1.1)
    s = o.cloth(8.4, pleat=0.07, texels=10, **shape)
    for y in range(10):
        for x in range(s.columns):
            s.put(x, y, o.vary(deep if x % 8 == 0 else Dye(234) if x % 8 == 7 else coat, 2))
    for x0 in (2, 12, 23, 33):                      # 雪の結晶（真ん中は型の光の色）と、間の小さな粒
        for y, row in enumerate(SNOWFLAKE):
            for x, ch in enumerate(row):
                if ch != '.':
                    s.put(x0 + x, 1 + y, Lit(255) if ch == 'l' else FUR)
    for x, y in ((9, 2), (8, 5), (30, 2), (31, 5), (20, 1), (19, 4)):
        s.put(x, y, FUR)
    skirt = o.cloth(10, over=-0.3, texels=10, **shape)
    for y in range(10):                             # コートの下からのぞく、毛糸のスカート
        for x in range(skirt.columns):
            skirt.put(x, y, o.vary(KNIT_SH if x % 2 or y == 9 else KNIT, 3))
    fur = o.cloth(8.8, over=0.38, texels=10, **shape)
    for x in range(fur.columns):                    # 裾の毛皮（上の端は毛並みでぎざぎざ）と、前の合わせ目
        for y in range(8 - (x * 7 % 5 < 2), 10):
            fur.put(x, y, o.vary(FUR_SH if o.rng.random() < 0.2 or y == 9 and x % 3 == 0 else FUR, 3))
    for y in range(7):
        for x in (-1, 0):
            fur.put(x, y, o.vary(FUR_SH if (x + y) % 3 == 0 else FUR, 3))
    # 身ごろ: 前の合わせ目に毛皮、木のトグル
    t = body(o, coat, (0.42, 0.08, 0.42))
    for y in range(8):
        for x in (2, 3):
            t.put('front', x, y, o.vary(FUR_SH if (x + y) % 3 == 0 else FUR, 3))
        for x in (2, 3):
            t.put('back', x, y, o.vary(Dye(232), 2))
    bodice(o, t, 1.94, out=0.62, end=2.2, inset=-0.2, ys=(-6.7, -5.3, -2.7))
    for y, z in ((-3.9, -2.95), (-2.1, -2.6)):
        o.box('torso', (-1, y, z), (2, 1, 1), (0.1, -0.12, -0.15)).fill(wood).rows(0, (186, 130, 84), only=('up',))
    w = o.box('hips', (-3.5, -3, -2), (7, 1, 4), (0.5, 0.12, 0.55)).fill(Dye(190))
    w.dots('back', [(2, 0), (4, 0)], wood)
    # 首もとの毛皮の襟: まっすぐな箱1つ。厚くしたり濃淡を強くしたりすると、首が埋もれてごわついて見える
    fluff(o.box('torso_collar', (-3, -7.85, -1.5), (6, 1, 3), (0.8, 0.15, 0.95)), 0.06)
    o.box('torso_collar', (-0.5, -7.85, -2.95), (1, 1, 1), (0, 0, -0.1)).fill(Lit(255), noise=0)
    # 襟から下がる毛糸のひもと、ぽんぽん。根本は襟の箱の中（下の面 y=-6.7、前の面 z=-2.45）に入れ、胸に沿って前へ傾ける
    for side, long in ((1, 2), (-1, 1)):
        root, lean, end = (side * 1.7, -6.75, -2.2), 0.42, long + 0.2
        o.box('torso', (-0.5, 0, -0.5), (1, long, 1), (-0.3, 0.2, -0.3), pivot=root, rot=(-lean, 0, side * -0.12)).fill(KNIT)
        tip = (round(root[0] + side * 0.12 * end, 2), round(root[1] + math.cos(lean) * end, 2), round(root[2] - math.sin(lean) * end, 2))
        fluff(o.box('torso', (-0.5, -0.15, -0.5), (1, 1, 1), 0.1, pivot=tip), 0.06)
    # 背中に畳んだフード
    b = o.box('torso', (-2.5, -7.2, 1.4), (5, 3, 1), (0.2, 0.1, 0.35), flare=(-0.5, -0.5, 0, 0.15)).fill(Dye(250))
    b.rows(-1, deep)
    # 袖と、毛皮の袖口。左手はミトン、右はひじの上まで
    for side in 'lr':
        sleeve(o, side, coat, (0.42, 0.12, 0.42))
    cuff(o, coat, (0.42, 0.02, 0.42), length=3)
    fluff(o.box('forearm_l', (-1, 2.5, -1), (2, 1, 2), (0.78, 0.12, 0.78)))
    knit(o.box('forearm_l', (-1, 3.4, -1), (2, 2, 2), (0.34, 0.02, 0.34)))
    o.box('forearm_l', (-0.5, 3.6, -1.9), (1, 1, 1), (-0.05, 0.05, 0)).fill(KNIT)
    elbow(o, coat)
    fluff(o.box('arm_r', (-1, 3.6, -1), (2, 1, 2), (0.8, 0.1, 0.8)))
    # 毛糸の靴下と、毛皮のついたブーツ（左右の太さを少し変える: 足をそろえると同じ平面に重なってちらつく）
    suede, suede_sh = (176, 124, 84), (128, 86, 58)
    for side in 'lr':
        z, d = (1, 0) if side == 'l' else (-1, 0.03)
        knit(o.box(f'leg_{side}', (-1.5, 0, -1.5), (3, 6, 3), (0.05, 0.03, 0.05)))
        knit(o.box(f'shin_{side}', (-1.5, 0, -1.5), (3, 3, 3), (0.07, 0.05, 0.07)))
        boot = o.box(f'shin_{side}', (-1.5 + z * 0.12, 3, -1.5), (3, 3, 3), (0.24, 0.03 + d, 0.26 + d)).fill(suede)
        boot.rows(-1, suede_sh)
        toe = o.box(f'shin_{side}', (-1.5 + z * 0.12, 4, -2.5), (3, 2, 1), (0.2, 0.02 + d, 0.08 + d)).fill(suede)
        toe.rows(-1, suede_sh)
        fluff(o.box(f'shin_{side}', (-1.5 + z * 0.22, 2.2, -1.5), (3, 1, 3), (0.42, 0.12, 0.55 + d)))
        fluff(o.box(f'shin_{side}', (-0.5 + z * 1.5, 3.5, -2.1), (1, 1, 1), 0.08))
    return o


PINK, PINK_SH = (250, 184, 204), (228, 142, 170)


def plush(piece, first=None):
    """ふわふわの生地（染まる）。first を渡すと、2段ごとに生成りと入れ替わる太い縞になる（first は胴の上の端から数えた段。袖と身ごろの縞をそろえる）。"""
    for face in piece.faces:
        w, h = piece.span(face)
        for y in range(h):
            pale = first is not None and (y + first) // 2 % 2
            for x in range(w):
                dark = piece.outfit.rng.random() < 0.1
                piece.put(face, x, y, piece.outfit.vary((FUR_SH if dark else FUR) if pale else Dye(228 if dark else 248), 3))
    return piece


def fluffy_loungewear():
    """もこもこルームウェア: 太い縞のふわふわのセーターとショートパンツ（染まる）。お腹にうさぎのポケット、長い靴下とふわふわのスリッパ。"""
    o = Outfit('fluffy_loungewear', 312, hide=('skirt', 'chest'))
    # 縞は、身ごろ（0〜7段）・裾（8段〜）・袖（ひじから先は5段〜）でつながる
    t = plush(body(o, FUR, (0.42, 0.08, 0.42), folds=False), 0)
    plush(o.box('hips', (-3.5, -3, -2), (7, 2, 4), (0.42, 0.05, 0.48)), 8)
    fluff(o.box('hips', (-3.5, -1, -2), (7, 1, 4), (0.56, 0.02, 0.62)), 0.06)
    bodice(o, t, 1.94, out=0.68, end=2.4, inset=-0.2, ys=(-6.7, -5.3, -2.5))
    # 四角い襟と、大きなリボン（垂れの根本は結び目の中）
    fluff(o.box('torso_collar', (-3, -7.85, -1.5), (6, 1, 3), (0.8, 0.15, 0.95)), 0.06)
    for side in (1, -1):
        loop = o.box('torso_collar', (0.4 if side > 0 else -2.4, -7.75, -3.2), (2, 2, 1), (0, -0.1, -0.1)).fill(PINK)
        loop.dots('front', [(0 if side > 0 else 1, 0), (0 if side > 0 else 1, 1)], PINK_SH)
        o.box('torso_collar', (-0.5, 0, -0.5), (1, 1, 1), (-0.05, 0.1, -0.32), pivot=(side * 0.6, -6.35, -2.85), rot=(-0.1, 0, side * -0.3)).fill(PINK_SH)
    o.box('torso_collar', (-0.5, -7.25, -3.4), (1, 1, 1), 0.08).fill(PINK_SH)
    # うさぎの顔のポケット。耳は縞の染まる段に重ねて、白くても見えるようにする
    p = o.box('torso', (-3, -3.15, -3.0), (6, 4, 1), (-0.85, -0.5, -0.05)).fill(FUR, noise=2)
    p.art('front', ['......', '.k..k.', 'p.nn.p', '......'], {'k': (74, 56, 68), 'n': PINK_SH, 'p': (252, 208, 220)})
    for side in (1, -1):
        o.box('torso', (side * 1.25 - 0.5, -4.6, -3.0), (1, 2, 1), (0.05, 0.05, -0.1)).fill(FUR, noise=2).dots('front', [(0, 1)], PINK)
    # 袖。左は手の甲まで余る長さ、右はひじまで
    for side in 'lr':
        plush(sleeve(o, side, FUR, (0.56, 0.1, 0.56)), 0)
    plush(cuff(o, FUR, (0.5, 0, 0.5)), 5)
    fluff(o.box('forearm_l', (-1, 4.1, -1), (2, 1, 2), (0.68, 0.12, 0.68)), 0.06)
    plush(elbow(o, FUR))
    fluff(o.box('arm_r', (-1, 3.6, -1), (2, 1, 2), (0.74, 0.1, 0.74)), 0.06)
    # ショートパンツ（縞をつなげず無地にして、上着と見分けられるようにする）、長い靴下、スリッパ
    # 左右の太さを少し変える: 足をそろえると同じ平面に重なってちらつく
    for side in 'lr':
        d = 0 if side == 'l' else 0.03
        shorts = plush(o.box(f'leg_{side}', (-1.5, 0, -1.5), (3, 3, 3), (0.32, 0.0, 0.34 + d)))
        shorts.rows(-1, Dye(214), noise=2)
        o.box(f'leg_{side}', (-1.5, 3, -1.5), (3, 1, 3), (0.03, 0.05, 0.03 + d)).fill(SKIN)       # 制服の黒い帯を隠す
        knit(o.box(f'leg_{side}', (-1.5, 4, -1.5), (3, 2, 3), (0.12, 0.03, 0.12 + d))).rows(0, FUR)
        knit(o.box(f'shin_{side}', (-1.5, 0, -1.5), (3, 5, 3), (0.07, 0.05, 0.07 + d)))
        plush(o.box(f'shin_{side}', (-1.5, 4, -2.5), (3, 2, 4), (0.22, 0.02 + d, 0.22 + d)))
        fluff(o.box(f'shin_{side}', (-1.5, 3.6, -1.5), (3, 1, 3), (0.34, 0, 0.36 + d)), 0.06)
        fluff(o.box(f'shin_{side}', (-0.5, 3.5, -2.75), (1, 1, 1), 0.12), 0.06)
    return o


DENIM, DENIM_SH, DENIM_LT = (96, 126, 176), (72, 97, 144), (170, 192, 222)


def puff(piece):
    """ダウンのふくらみ1段（染まる）: 上の面が明るく、下の端が暗い。段のあいだの溝は、下に重ねた暗い布が見える。"""
    piece.fill(Dye(244), noise=2).rows(-1, Dye(222), noise=2)
    return piece.fill(Dye(255), only=('up',), noise=0).fill(Dye(190), only=('down',), noise=2)


def down_jacket():
    """ダウンジャケットとデニムのショートパンツ: 丈の短い、段々にふくらんだダウン（染まる）。開けた前から白と紺の横縞のニットがのぞく。"""
    o = Outfit('down_jacket', 313, hide=('skirt', 'chest'))
    groove = Dye(164)
    border = (WHITE, (84, 98, 140))                                         # 中のニット（生成りは肌に見えるので、はっきりした横縞にする）
    # 段の下の布: 前の真ん中は中のニット、ほかは溝の色
    t = body(o, groove, (0.46, 0.06, 0.5), folds=False)
    for y in range(8):
        for x in (2, 3):
            t.put('front', x, y, o.vary(border[y % 2], 3))
    chest = o.box('torso_bodice', (-1, -6.8, -2.32), (2, 3, 1)).fill(WHITE)
    chest.rows(0, border[1], noise=3).rows(2, border[1], noise=3)                  # ダウンの前の面（-2.45）より奥
    # 身ごろ3段: 後ろは1枚、前は左右に分かれる。胸の2段は前へふくらませる（装甲板があるときは描かない）
    for part, y, deep in (('torso_bodice', -7.75, 0.95), ('torso_bodice', -5.4, 1.25), ('torso', -3.05, 0.95)):
        puff(o.box('torso', (-3, y, -0.5), (6, 2, 2), (0.7, 0.08, 0.7)))
        for side in (1, -1):
            front = puff(o.box(part, (1.3 if side > 0 else -3.3, y, -1.5), (2, 2, 1), (0.46, 0.08, deep)))
            front.fill((206, 212, 222), only=('side_a' if side > 0 else 'side_b',), noise=2)       # 開いた前の端のファスナー
    rib = o.box('torso', (-3, -0.95, -1.5), (6, 1, 3), (0.56, -0.02, 0.6)).fill(groove)            # 裾のゴム
    for face in AROUND:
        w, _ = rib.span(face)
        for x in range(0, w, 2):
            rib.put(face, x, 0, Dye(196))
    rib.dots('front', [(2, 0), (3, 0)], border[1])
    o.box('torso_bodice', (-2.7, -4.9, -2.95), (1, 1, 1), (-0.1, -0.1, 0)).fill(Lit(255), noise=0)               # 胸の小さなタグ（マフラーの垂れない側）
    # ボアの四角い襟（前の真ん中から、ニットの首がのぞく）
    collar = fluff(o.box('torso_collar', (-3, -7.85, -1.5), (6, 1, 3), (0.86, 0.18, 1.06)), 0.06)
    collar.dots('front', [(2, 0), (3, 0)], border[1])
    # 袖: 左は手首まで4段、右はひじまで2段。袖口はゴム
    for side in 'lr':
        o.box(f'arm_{side}', (-1, -0.5, -1), (2, 5, 2), (0.42, 0.06, 0.42)).fill(groove)
        for y in (-0.55, 1.85):
            puff(o.box(f'arm_{side}', (-1, y, -1), (2, 2, 2), (0.72, 0.1, 0.72)))
    cuff(o, groove, (0.4, 0, 0.4), length=4)
    for y in (0.05, 2.3):
        puff(o.box('forearm_l', (-1, y, -1), (2, 2, 2), (0.66, 0.05, 0.66)))
    o.box('forearm_l', (-1, 4.35, -1), (2, 1, 2), (0.4, 0.06, 0.4)).fill(groove)
    elbow(o, groove)
    # デニム: 腰の帯・前のボタンと縫い目・後ろのポケット
    h = o.box('hips', (-3.5, -3, -2), (7, 3, 4), (0.2, 0.04, 0.22)).fill(DENIM)
    h.rows(0, DENIM_SH, noise=2)
    h.dots('front', [(3, 0)], GOLD).dots('front', [(3, 1), (3, 2)], DENIM_SH).dots('front', [(0, 1), (1, 1), (5, 1), (6, 1)], shade(DENIM, 22))
    h.dots('back', [(1, 1), (2, 1), (4, 1), (5, 1)], shade(DENIM, 22)).dots('back', [(1, 2), (2, 2), (4, 2), (5, 2)], DENIM_SH).dots('back', [(5, 0)], (168, 116, 74))
    for side in 'lr':
        d = 0 if side == 'l' else 0.03                                      # 足をそろえると同じ平面に重なるので、太さを少し変える
        s = o.box(f'leg_{side}', (-1.5, 0, -1.5), (3, 2, 3), (0.24, 0.02, 0.26 + d)).fill(DENIM)
        s.dots('side_a' if side == 'r' else 'side_b', [(1, 0), (1, 1)], DENIM_SH)
        o.box(f'leg_{side}', (-1.5, 2, -1.5), (3, 1, 3), (0.36, -0.04, 0.4 + d)).fill(DENIM_LT)     # 折り返した裾
        o.box(f'leg_{side}', (-1.5, 3, -1.5), (3, 1, 3), (0.03, 0.05, 0.03 + d)).fill(SKIN)
        # 厚手の靴下と、ダウンとおそろいのスノーブーツ（白い底）
        sock = o.box(f'leg_{side}', (-1.5, 4, -1.5), (3, 2, 3), (0.12, 0.03, 0.12 + d)).fill((64, 64, 80))
        sock.rows(0, WHITE)
        o.box(f'shin_{side}', (-1.5, 0, -1.5), (3, 3, 3), (0.07, 0.05, 0.07 + d)).fill((64, 64, 80))
        fluff(o.box(f'shin_{side}', (-1.5, 1.7, -1.5), (3, 1, 3), (0.42, -0.05, 0.46 + d)), 0.06)
        puff(o.box(f'shin_{side}', (-1.5, 2.6, -1.5), (3, 2, 3), (0.34, -0.08, 0.36 + d)))
        shoe = puff(o.box(f'shin_{side}', (-1.5, 4, -2.5), (3, 2, 4), (0.24, 0.02 + d, 0.24 + d)))
        shoe.rows(-1, WHITE_SH)
    return o


COCOA, COCOA_SH, COCOA_DK = (126, 88, 74), (106, 72, 62), (84, 56, 50)
TIGHTS = (62, 52, 62)


def ribbed(piece, light, dark, only=AROUND):
    """ゴム編み: 1列おきのうね。"""
    for face in only:
        w, h = piece.span(face)
        for y in range(h):
            for x in range(w):
                piece.put(face, x, y, piece.outfit.vary(dark if x % 2 else light, 2))
    return piece


def plaid_miniskirt():
    """カーディガンとミニスカート: チョコ色のカーディガンに白い襟のブラウス、大きなリボンとチェックのプリーツスカート（染まる）。

    スカートの下は、厚手のタイツとショートパンツ。
    """
    o = Outfit('plaid_miniskirt', 314, hide=('skirt', 'chest'))
    s = o.cloth(5.2, flare=0.52, settle=0.25, pleat=0.3, half=(3.66, 2.16), texels=6)
    for y in range(6):                              # チェック: 白い横線と縦線、あいだに濃い横帯と縦帯。裾は型の光の色
        for x in range(s.columns):
            hill = x % 4 < 2
            if y == 3 or x % 8 == 0:
                c = WHITE if hill else WHITE_SH
            else:
                dark = (y in (1, 5)) + (x % 8 in (4, 5))        # 帯の重なる所は、いちばん濃い
                c = Dye((255, 206, 164)[dark] - (0 if hill else 44))
            s.put(x, y, Lit(255) if y == 5 else o.vary(c, 2))
    # カーディガン: 白い線で縁取った V の襟ぐりから、ブラウスがのぞく。下は金のボタン
    t = body(o, COCOA, (0.4, 0.08, 0.42))
    t.art('front', ['cwwwwc', 'cwwwwc', '.cwwc.', '..cc..'], {'c': WHITE_SH, 'w': WHITE})
    for y in range(4, 8):
        t.put('front', 3, y, o.vary(COCOA_SH, 2))
        t.put('front', 2, y, GOLD if y % 2 == 0 else o.vary(COCOA, 2))
    bodice(o, t, 1.94, out=0.6, end=2.15, inset=-0.2, ys=(-6.7, -5.3, -2.7))
    ribbed(o.box('hips', (-3.5, -3, -2), (7, 1, 4), (0.5, 0.14, 0.52)), COCOA_SH, COCOA_DK)
    # 白い四角い襟と、大きなリボン（垂れの根本は結び目の中）
    o.box('torso_collar', (-3, -7.85, -1.5), (6, 1, 3), (0.62, 0.18, 0.8)).fill(WHITE).rows(-1, WHITE_SH)
    for side in (1, -1):
        loop = o.box('torso_collar', (0.4 if side > 0 else -2.4, -7.6, -3.25), (2, 2, 1), (0.05, -0.1, -0.1)).fill(Dye(250))
        loop.dots('front', [(0 if side > 0 else 1, 0), (0 if side > 0 else 1, 1)], Dye(206))
        o.box('torso_collar', (-0.5, 0, -0.5), (1, 2, 1), (-0.02, 0.05, -0.32), pivot=(side * 0.55, -6.2, -2.95), rot=(-0.12, 0, side * -0.24)).fill(Dye(236)).rows(-1, Dye(206))
    o.box('torso_collar', (-0.5, -7.1, -3.45), (1, 1, 1), 0.08).fill(Lit(255), noise=0)
    # 袖: 上腕に白い線2本。左は手首まで（ブラウスの袖口がのぞく）、右はひじまで
    for side in 'lr':
        a = sleeve(o, side, COCOA, (0.48, 0.1, 0.48))
        a.rows(1, WHITE_SH).rows(3, WHITE_SH)
    cuff(o, COCOA, (0.44, 0, 0.44), length=3)
    ribbed(o.box('forearm_l', (-1, 3, -1), (2, 1, 2), (0.54, 0.05, 0.54)), COCOA_SH, COCOA_DK)
    o.box('forearm_l', (-1, 4, -1), (2, 1, 2), (0.36, -0.08, 0.36)).fill(WHITE)
    elbow(o, COCOA)
    ribbed(o.box('arm_r', (-1, 3.7, -1), (2, 1, 2), (0.6, 0.08, 0.6)), COCOA_SH, COCOA_DK)
    # ショートパンツ、厚手のタイツ、くしゅっとした靴下、ローファー（左右の太さを少し変える）
    for side in 'lr':
        d = 0 if side == 'l' else 0.03
        o.box(f'leg_{side}', (-1.5, 0, -1.5), (3, 2, 3), (0.14, 0.02, 0.16 + d)).fill(COCOA_DK)
        o.box(f'leg_{side}', (-1.5, 1, -1.5), (3, 5, 3), (0.05, 0.03, 0.05 + d)).fill(TIGHTS)
        o.box(f'shin_{side}', (-1.5, 0, -1.5), (3, 4, 3), (0.06, 0.05, 0.06 + d)).fill(TIGHTS)
        for y, g in ((1.5, 0.3), (2.5, 0.42)):
            sock = o.box(f'shin_{side}', (-1.5, y, -1.5), (3, 1, 3), (g, 0.04, g + 0.03 + d)).fill(WHITE)
            sock.rows(0, WHITE_SH, only=('side_a', 'side_b')) if y > 2 else ribbed(sock, WHITE, WHITE_SH)
        shoe = o.box(f'shin_{side}', (-1.5, 4, -2.5), (3, 2, 4), (0.2, 0.02 + d, 0.2 + d)).fill(COCOA)
        shoe.rows(-1, COCOA_DK)
        shoe.dots('up', [(0, 0), (1, 0), (2, 0)], COCOA).dots('up', [(0, 1), (2, 1)], COCOA_SH).dots('up', [(1, 1)], GOLD)
    return o


SLACKS, SLACKS_SH = (74, 78, 98), (56, 60, 78)


def cable(piece, faces_=('front', 'back'), at=2):
    """アラン編み: at の前後4列に、明るい編み目のひし形を縦に並べる（ひし形の中は影）。"""
    for face in faces_:
        w, h = piece.span(face)
        for y in range(h):
            for x in range(4):
                line = x in (1, 2) if y % 3 == 0 else x in (0, 3)
                if 0 <= at - 1 + x < w:
                    piece.put(face, at - 1 + x, y, piece.outfit.vary(Dye(255 if line else 212), 2))
    return piece


def slouchy_sweater():
    """ゆったりセーター: 肩の落ちた大きめの編み込みのセーター（染まる）。左の袖は手の甲まで余る。裾から白いシャツ、細身のズボンとスニーカー。"""
    o = Outfit('slouchy_sweater', 315, hide=('skirt', 'chest'))
    c, rib, rib_sh = Dye(242), Dye(230), Dye(196)
    # 白いシャツの裾（脚の動きについて揺れる）
    shirt = o.cloth(2.6, top=-0.2, flare=0.14, settle=0.2, half=(3.72, 2.28), texels=3)
    for x in range(shirt.columns):
        for y in range(3):
            shirt.put(x, y, o.vary(WHITE_SH if x % 5 == 0 or y == 0 else WHITE, 2))
    # 身ごろ: 腰でたるんで、ゴム編みの裾ですぼまる
    t = cable(body(o, c, (0.64, 0.1, 0.7), folds=False, flare=(0.35, 0.35, 0, 0.25)))
    bodice(o, t, 2.22, out=0.5, end=2.85, inset=-0.36, ys=(-6.7, -5.2, -1.5))
    h = o.box('hips', (-3.5, -3, -2), (7, 3, 4), (1.0, -0.1, 1.05), flare=(-0.25,) * 4).fill(c)
    h.rows(-1, Dye(222), noise=2)
    ribbed(o.box('hips', (-3.5, -0.25, -2), (7, 1, 4), (0.5, 0.06, 0.56)), rib, rib_sh)
    o.box('hips', (2.2, -0.25, -2.75), (1, 1, 1), (-0.1, -0.1, 0)).fill(Lit(255), noise=0)                      # 裾の小さなタグ
    # ゆったりした四角いロールネック
    ribbed(o.box('torso_collar', (-3, -7.85, -1.5), (6, 1, 3), (0.86, 0.28, 1.0)).fill(c), Dye(250), Dye(214))
    # 袖: 肩からふくらんで、手首のゴム編みへ
    for side in 'lr':
        a = sleeve(o, side, c, (0.74, 0.12, 0.74))
        for face in ('side_b' if side == 'l' else 'side_a', 'front'):
            for y in range(4):
                a.put(face, y % 2, y, Dye(255))
                a.put(face, 1 - y % 2, y, Dye(226))
    cuff(o, c, (0.95, 0, 0.95), length=4).rows(-1, Dye(220), noise=2)
    ribbed(o.box('forearm_l', (-1, 4, -1), (2, 2, 2), (0.46, -0.05, 0.46)).fill(rib), rib, rib_sh)
    elbow(o, c)
    ribbed(o.box('arm_r', (-1, 3.8, -1), (2, 1, 2), (0.52, 0.14, 0.52)).fill(rib), rib, rib_sh)
    # 細身のズボン（裾は折り返し）と、白い底のスニーカー。左右の太さを少し変える
    for side in 'lr':
        d = 0 if side == 'l' else 0.03
        s = o.box(f'leg_{side}', (-1.5, 0, -1.5), (3, 6, 3), (0.14, 0.03, 0.14 + d)).fill(SLACKS)
        s.rows(-1, SLACKS_SH, noise=2)
        s.dots('side_a' if side == 'r' else 'side_b', [(1, y) for y in range(6)], SLACKS_SH)
        o.box(f'shin_{side}', (-1.5, 0, -1.5), (3, 3, 3), (0.1, 0.05, 0.1 + d)).fill(SLACKS)
        o.box(f'shin_{side}', (-1.5, 2.2, -1.5), (3, 1, 3), (0.22, 0.02, 0.24 + d)).fill(shade(SLACKS, 34))
        o.box(f'shin_{side}', (-1.5, 3.2, -1.5), (3, 1, 3), (0.1, 0, 0.1 + d)).fill(WHITE)                     # 靴下
        shoe = o.box(f'shin_{side}', (-1.5, 4, -2.5), (3, 2, 4), (0.2, 0.02 + d, 0.2 + d)).fill(Dye(236))
        shoe.rows(-1, WHITE_SH).dots('front', [(0, 0), (1, 0), (2, 0)], WHITE).dots('up', [(0, 0), (1, 0), (2, 0)], WHITE).dots('up', [(1, 1)], WHITE)
    return o


def settled(make):
    """仕上げに、重なる面を離した服を作る。"""
    @functools.wraps(make)
    def made():
        return make().settle()
    return made


OUTFITS = tuple(settled(make) for make in (
           long_skirt, maid_dress, sailor_uniform, hakama, lab_coat, mechanic_overalls, hoodie_outfit, starry_dress,
           stage_outfit, harlequin_dress, winter_coat,
           fluffy_loungewear, down_jacket, plaid_miniskirt, slouchy_sweater))


def textures(te, save):
    from PIL import Image
    for make in OUTFITS:
        o = make()
        save(o.image(Image), te / f'android_outfit_{o.style}.png')


def java(pkg):
    """GeneratedAndroidOutfits.java の中身。"""
    def f(*values):
        return ', '.join(f'{v:g}F' for v in values)

    def bells(o, c):
        if not c.bells:
            return 'null'
        return f'new Bells({o.bell_uv[0]}, {o.bell_uv[1]}, new int[]{{' + ', '.join(f'{x}, {y}' for x, y in c.bells) + '})'

    rows = []
    for make in OUTFITS:
        o = make()
        boxes = ',\n'.join(
            f'                    new Box("{p.part}", {p.uv[0]}, {p.uv[1]}, {f(*p.at)}, {f(*p.size)}, {f(*p.grow)}, {f(*p.pivot)}, {f(*p.rot)}, {f(*p.flare)})'
            for p in o.pieces)
        cloths = ',\n'.join(
            f'                    new Cloth({c.uv[0]}, {c.uv[1]}, {c.columns}, {c.length}, {f(c.shape[0], c.shape[1], *c.shape[2], *c.shape[3:-1])}, {c.shape[-1]}, {bells(o, c)})'
            for c in o.cloths)
        hide = ', '.join(f'"{h}"' for h in sorted(o.hide))
        rows.append(f'            Map.entry("{o.style}", new Outfit(\n                    List.of(' + (f'\n{boxes}' if boxes else '')
                    + '),\n                    List.of(' + (f'\n{cloths}' if cloths else '') + f'),\n                    Set.of({hide})))')
    body = ',\n'.join(rows)
    return (f'package {pkg}.generated;\n\n'
            'import java.util.List;\nimport java.util.Map;\nimport java.util.Set;\nimport javax.annotation.Nullable;\n\n'
            '/** Generated from tools/android_outfits.py. */\n'
            'public final class GeneratedAndroidOutfits {\n'
            '    /** 体の部位 part に重ねる箱: 絵の場所、位置、大きさ、各面を広げる量、支点、回転（ラジアン）、下の端を外へ広げる量（右・左・前・後ろ）。 */\n'
            '    public record Box(String part, int u, int v, float x, float y, float z, float w, float h, float d,\n'
            '                      float growX, float growY, float growZ, float pivotX, float pivotY, float pivotZ,\n'
            '                      float rotX, float rotY, float rotZ, float flareRight, float flareLeft, float flareFront, float flareBack) {}\n\n'
            '    /** 腰から垂れる布（tools/android_outfits.py の Outfit.cloth）。columns・rows は絵のドット。 */\n'
            '    public record Cloth(int u, int v, int columns, int rows, float top, float length, float halfX, float halfZ,\n'
            '                        float flare, float settle, float hem, float pleat, float openFront, float swing, float over, int stars, @Nullable Bells bells) {}\n\n'
            '    /** 布の裾に下げる鈴: 絵の場所と、下げる所（列・段の組を並べたもの）。 */\n'
            '    public record Bells(int u, int v, int[] at) {}\n\n'
            '    /** hide: 隠す制服の部品（skirt・chest・shins など）。 */\n'
            '    public record Outfit(List<Box> boxes, List<Cloth> cloths, Set<String> hide) {}\n\n'
            f'    public static final int WIDTH = {WIDTH}, LAYER = {LAYER};\n\n'
            '    /** 服の見た目の種類（AndroidAccessoryItem.style）→ 形。 */\n'
            f'    public static final Map<String, Outfit> BY_STYLE = Map.ofEntries(\n{body}\n    );\n\n'
            '    private GeneratedAndroidOutfits() {}\n'
            '}\n')
