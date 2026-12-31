# -*- coding: utf-8 -*-
"""アンドロイド仕立て台とRGB染色台の絵（16×16、6面）。

2台で1組の「顔のある作業机」: 厚い天板と4本の脚は同じで、仕立て台は裁縫係、染色台は染色係。どの面の絵にも意味がある:

          仕立て台                       染色台
  正面    顔とリボン、ハサミの前掛け     顔と、インクの染みの前掛け
  上      作業台と同じ大きさの格子       混ざり合う染め液の桶
  左      材料の布の束                   材料の5色のインク
  右      できあがった白い服             色の輪と明るさ（画面と同じ）
  後ろ    道具のハサミと巻き尺           同じ服を染めたもの

正面の目は、まばたきして視線を動かす（EYES と GAZE。動くテクスチャなので、装置が何台あっても描く手間は変わらない）。
左右は、正面に向かって見たときの左右。染色台の天板の縁から垂れる染料は、上面の染みと側面の垂れが角でつながる（DRIPS）。
"""
import colorsys
import math

from PIL import Image

TABLES = ('android_tailoring_table', 'rgb_dye_station')
FACES = ('front', 'back', 'left', 'right', 'top', 'bottom')
# モデルの面（正面が北のとき）。上面は、絵の下の辺が正面に来るように回す
MODEL_FACES = {'north': 'front', 'south': 'back', 'east': 'left', 'west': 'right', 'up': 'top', 'down': 'bottom'}

_SLAB = ('FFFFFF', 'DCE2E9', 'A3AEBA')          # 天板（明・中・暗）
_LEG = ('F2F5F8', 'CDD5DD', '98A4B0')           # 脚
_BACK, _SHADE, _FACE = '222C38', '12161C', '1B2430'
_C = {'white': ('FFFFFF', 'EEF1F5', 'C9CFD8'), 'pink': ('FFC6D8', 'F08DB0', 'B95C80'), 'gold': ('FFE59A', 'F0C468', 'B98A34'),
      'violet': ('D2B4FF', 'A279E8', '6E4AB4'), 'red': ('FF8A8A', 'E04848', 'A02C34'), 'green': ('8EE08A', '48B050', '2C7A3A'),
      'blue': ('86B4FF', '4076E0', '2A4CA8'), 'black': ('5A5A68', '34343E', '1C1C24'), 'steel': ('F0F4F8', 'BCC6D0', '76828E'),
      'wood': ('DDB682', 'B98A54', '8A6036')}
# 天板の縁から垂れる染料: 面ごとの（左からの位置、垂れる先の行、色）
DRIPS = {'front': ((3, 2, 'red'), (7, 3, 'green'), (11, 2, 'blue')), 'right': ((3, 2, 'blue'), (11, 3, 'red')),
         'back': ((3, 2, 'green'), (11, 3, 'red')), 'left': ((3, 2, 'green'), (11, 3, 'blue'))}

# 目の形: 名前 → （左目、右目）。それぞれ（横へのずれ、縦へのずれ、まぶた）
EYES = {'open': ((0, 0, 'open'),) * 2, 'half': ((0, 0, 'half'),) * 2, 'shut': ((0, 0, 'shut'),) * 2,
        'left': ((-1, 0, 'open'),) * 2, 'right': ((1, 0, 'open'),) * 2, 'up': ((0, -1, 'open'),) * 2, 'down': ((0, 1, 'open'),) * 2,
        'smile': ((0, 0, 'smile'),) * 2, 'wink': ((0, 0, 'open'), (0, 0, 'smile'))}
_BLINK = (('half', 1), ('shut', 2), ('half', 1))
# 目の動き（形、続くtick）。最初のコマは止まった絵（アイコンやレシピの画像）にも使う。2台を並べても揃わないように、1周の長さを変える
GAZE = {
    # 裁縫係: 左右の布と服を見比べ、手元へ目を落として、にっこりする
    'android_tailoring_table': (('open', 64), *_BLINK, ('open', 36), ('left', 22), ('open', 4), ('right', 22), *_BLINK, ('open', 44),
                                ('down', 34), ('shut', 2), ('down', 18), ('open', 30), ('smile', 28), ('open', 40), *_BLINK, ('open', 5), *_BLINK),
    # 染色係: 垂れてくる染料を見上げ、左右の色を確かめて、ウインクする
    'rgb_dye_station': (('open', 52), ('up', 30), *_BLINK, ('open', 40), ('right', 20), ('left', 20), ('open', 34), *_BLINK, ('open', 5), *_BLINK,
                        ('open', 58), ('up', 16), ('open', 28), ('wink', 18), ('open', 46), *_BLINK)}


def _rgba(c):
    return c if isinstance(c, tuple) else tuple(int(c[i:i + 2], 16) for i in (0, 2, 4)) + (255,)


def _hsv(h, s, v):
    return tuple(int(c * 255) for c in colorsys.hsv_to_rgb(h, s, v)) + (255,)


class _Face:
    def __init__(self, color):
        self.image = Image.new('RGBA', (16, 16), _rgba(color))
        self._px = self.image.load()

    def dot(self, x, y, color):
        self._px[x, y] = _rgba(color)

    def rect(self, x0, y0, x1, y1, color):
        for y in range(y0, y1 + 1):
            for x in range(x0, x1 + 1):
                self.dot(x, y, color)

    def art(self, x0, y0, rows, **colors):
        """文字の絵。colors にない文字（.）は描かない。"""
        for y, row in enumerate(rows):
            for x, ch in enumerate(row):
                if ch in colors:
                    self.dot(x0 + x, y0 + y, colors[ch])


def _tones(name):
    return dict(zip('HML', _C[name]))


def _desk():
    """側面の机: 上3行が天板、左右2列が脚、下2行が横木。"""
    f = _Face(_BACK)
    f.rect(0, 3, 1, 15, _LEG[1])
    f.rect(14, 3, 15, 15, _LEG[1])
    f.rect(0, 3, 0, 14, _LEG[0])
    f.rect(15, 3, 15, 15, _LEG[2])
    f.rect(2, 14, 13, 14, _LEG[1])
    f.rect(0, 15, 15, 15, _LEG[2])
    for y in range(3):
        f.rect(0, y, 15, y, _SLAB[y])
    f.rect(2, 3, 13, 3, _SHADE)
    return f


def _drip(f, side):
    for x, end, name in DRIPS[side]:
        hi, mid, lo = _C[name]
        f.rect(x, 0, x + 1, 1, mid)
        f.rect(x, 2, x, end, mid)
        f.dot(x, 0, hi)
        if end > 2:
            f.dot(x, end + 1, lo)


def _dress(f, name):
    """ハンガーに掛けた服。"""
    f.art(4, 3, ('...S...', '..SSS..', '.S...S.'), S=_C['steel'][2])
    f.art(4, 6, ('HHM..MML', 'HHMMMMLL', '..HMML..', '..TTTT..', '..HMML..', '.HMMMML.', 'HMMMMMML', 'WLWLWLWL'),
          T=_C['gold'][1], W=_C['pink'][1] if name == 'white' else 'FFFFFF', **_tones(name))


def _eye(f, x, y, lid, color):
    """2×3の目。閉じるときは、まぶたが上から下りる。smile は上へ弧を描く閉じた目。"""
    if lid == 'smile':
        f.rect(x, y, x + 1, y, color)                   # 下の端は口（y=8）と角でもつながらない高さにする
        f.dot(x - 1, y + 1, color)
        f.dot(x + 2, y + 1, color)
        return
    top = {'open': 0, 'half': 1, 'shut': 2}[lid]
    f.rect(x, y + top, x + 1, y + 2, color)
    if lid != 'shut':
        f.rect(x, y + top, x + 1, y + top, 'FFFFFF')


def _front(dye, eyes='open'):
    f = _desk()
    color = _C['violet' if dye else 'pink'][1]
    f.rect(2, 3, 13, 10, _FACE)
    f.rect(2, 11, 13, 13, 'FFFFFF')                    # 前掛け
    f.rect(2, 11, 13, 11, color)
    for x, (dx, dy, lid) in zip((4, 10), EYES[eyes]):
        _eye(f, x + dx, 5 + dy, lid, color)
    f.rect(7, 8, 8, 8, color)
    if dye:
        f.art(4, 11, ('RR..G..B', '.R.GG.BB', '....G..B'), R=_C['red'][1], G=_C['green'][1], B=_C['blue'][1])
    else:
        f.art(5, 11, ('RR..RR', 'RR..RR', '.SSSS.'), R=_C['red'][1], S=_C['steel'][2])
        f.art(4, 0, ('HMMLLMML', 'HMMLLMML', 'MM....ML'), **_tones('red'))
    return f


def _left(dye):
    f = _desk()
    if dye:
        for k, (name, level) in enumerate((('red', 6), ('green', 4), ('blue', 7), ('white', 5), ('black', 3))):
            x, top = 1 + 3 * k, 14 - level
            hi, mid, lo = _C[name]
            f.rect(x, 5, x + 1, 5, _C['wood'][0])      # 栓
            f.rect(x, 6, x, 13, '46586A')
            f.rect(x + 1, 6, x + 1, 13, '34424F')
            f.rect(x, top, x, 13, mid)
            f.rect(x + 1, top, x + 1, 13, lo)
            f.dot(x, top, hi)
            f.dot(x + 1, top, mid)
    else:
        for y, name in ((5, 'pink'), (8, 'white'), (11, 'blue')):
            hi, mid, lo = _C[name]
            f.rect(3, y, 12, y + 2, mid)
            f.rect(4, y + 2, 12, y + 2, lo)
            f.rect(3, y, 12, y, hi)
            f.rect(3, y, 3, y + 2, hi)
    return f


def _right(dye):
    f = _desk()
    if not dye:
        _dress(f, 'white')
        return f
    for y in range(4, 14):
        for x in range(2, 12):
            dx, dy = x - 6.5, y - 8.5
            d = math.hypot(dx, dy)
            if d <= 4.6:
                f.dot(x, y, _hsv(math.atan2(dy, dx) / (2 * math.pi) % 1, min(1, d / 4.3), 1))
    f.dot(8, 7, 'FFFFFF')
    for y in range(5, 13):
        v = 255 - (y - 5) * 32
        f.rect(12, y, 13, y, (v, v, v, 255))
    return f


def _back(dye):
    f = _desk()
    if dye:
        _dress(f, 'violet')
        return f
    f.art(2, 4, ('H......S', 'HS....SL', '.HS..SL.', '..HSSL..', '...LL...', '..R..R..', 'RRR..RRR', 'R.R..R.R', 'R.R..R.R', 'RRR..RRR'),
          H='FFFFFF', S=_C['steel'][1], L=_C['steel'][2], R=_C['red'][1])
    for y in range(3, 12):                             # 巻き尺
        f.dot(11, y, _C['gold'][0])
        f.dot(12, y, _C['gold'][0] if y % 2 else _C['black'][1])
    return f


def _top(dye):
    f = _Face(_SLAB[1])
    f.rect(0, 0, 15, 0, _SLAB[0])
    f.rect(0, 0, 0, 15, _SLAB[0])
    f.rect(15, 0, 15, 15, _SLAB[2])
    f.rect(0, 15, 15, 15, _SLAB[2])
    for x, sx in ((0, 1), (15, -1)):                   # 四隅の金具
        for y, sy in ((0, 1), (15, -1)):
            for dx, dy in ((0, 0), (1, 0), (2, 0), (0, 1), (0, 2)):
                f.dot(x + sx * dx, y + sy * dy, _C['steel'][2])
            f.dot(x + sx, y + sy, _C['steel'][1])
    if not dye:
        # バニラの作業台と同じ寸法の格子: 線は1ピクセル、マス目は 2×2、まわりの余白は3
        f.rect(3, 3, 12, 12, 'EDF1F5')
        for k in (3, 6, 9, 12):
            f.rect(k, 3, k, 12, '5F6D7B')
            f.rect(3, k, 12, k, '5F6D7B')
        return f
    for y in range(16):
        for x in range(16):
            dx, dy = x - 7.5, y - 7.5
            d = math.hypot(dx, dy)
            if d > 5.4:
                continue
            turn = (math.atan2(dy, dx) / (2 * math.pi) + d * .13) % 1
            f.dot(x, y, _C['steel'][1 if dx + dy < 0 else 2] if d > 4.35 else _C['violet'][1] if d < 1.2
                  else _C['pink'][1] if turn < .27 else _C['blue'][0] if .5 <= turn < .77 else _C['violet'][1])
    for side, drips in DRIPS.items():
        for u, _, name in drips:
            for k in (u, u + 1):
                x, y = {'front': (k, 15), 'left': (0, k), 'right': (15, 15 - k), 'back': (15 - k, 0)}[side]
                f.dot(x, y, _C[name][1])
    return f


def _bottom(dye):
    f = _Face(_LEG[1])
    f.rect(2, 2, 13, 13, _LEG[2])
    for x in (0, 12):
        for y in (0, 12):
            f.rect(x, y, x + 3, y + 3, _LEG[0])
            f.rect(x + 1, y + 1, x + 2, y + 2, _LEG[1])
    return f


def gaze(iid):
    """正面の動く絵: 使う目の形のコマを縦に並べた絵と、.mcmeta の中身。"""
    names = list(dict.fromkeys(name for name, _ in GAZE[iid]))
    sheet = Image.new('RGBA', (16, 16 * len(names)))
    for n, name in enumerate(names):
        sheet.paste(face(iid, 'front', name), (0, 16 * n))
    return sheet, {'animation': {'interpolate': False, 'frames': [{'index': names.index(name), 'time': time} for name, time in GAZE[iid]]}}


def face(iid, name, eyes='open'):
    """1面の絵（止まった絵）。eyes は正面の目の形。"""
    dye = iid == 'rgb_dye_station'
    f = _front(dye, eyes) if name == 'front' else {'back': _back, 'left': _left, 'right': _right, 'top': _top, 'bottom': _bottom}[name](dye)
    if dye and name in DRIPS:
        _drip(f, name)
    return f.image


def dress_model(model, iid, texture):
    """装置のモデルを、6面それぞれの絵にする。texture は絵の名前を参照に変える関数。"""
    model['textures'] = {name: texture(f'{iid}_{name}') for name in FACES}
    model['textures']['particle'] = texture(f'{iid}_bottom')
    faces = {d: {'texture': f'#{name}'} for d, name in MODEL_FACES.items()}
    faces['up']['rotation'] = 180
    model['elements'] = [{'from': [0, 0, 0], 'to': [16, 16, 16], 'faces': faces}]
