"""制御ターミナル（0.26.0）の立体モデルと絵。

高さ2ブロックの1つの装置。下の段はコンピューターの本体（机の下の箱。前に差し込み口と灯、左右に信号の口、背に電源の口）、
上の段は机の上の画面とキーボード。拠点防衛戦の設備（raid_models）と同じ鋼の色で組む。gen_data の一般の生成のあとに models() を呼ぶ。

- 北（z=0）を正面にして組み、ブロックの向き（facing）で y 軸に回す。動いているあいだ（lit）は画面・前の灯・信号の口が光る。
- 部品は整数の画素の箱だけで組み、重ねない（どの面も同じ平面で重ならない）。UV は箱の位置から自動で取るので、
  絵は「その面を正面から見た立面図」として描く（列 u が見える左右、行 v が高さ。1画素 = 1/16 ブロック）。
- 戦利品表は下の段だけがアイテムを落とす（loot()。gen_data が一般の表のあとに呼んで上書きする）。
"""
import random
from pathlib import Path

from PIL import Image, ImageDraw

from raid_models import FACINGS, MODID, STEEL, STEEL_DARK, STEEL_LIGHT, TEAL, box, noise_fill, rgba, shade

CUSTOM_BLOCKS = {'factory_controller'}

SIDES = ('north', 'east', 'south', 'west')
UP_SIDES = SIDES + ('up',)
CASE = (58, 63, 74)
DESK = (86, 92, 104)
AMBER = (255, 190, 70)
SIGNAL_ON, SIGNAL_OFF = (236, 64, 50), (78, 30, 28)


def _px(d, x, y, c):
    d.point((x, y), fill=rgba(c))


def _rect(d, x0, y0, x1, y1, c):
    d.rectangle([x0, y0, x1, y1], fill=rgba(c))


# ---------------------------------------------------------------- 下の段（本体）

def tex_case_front(on):
    """本体の前（x 1〜15・y 1〜14 → u 1〜14・v 2〜14）: 上に2つの差し込み口、動作の灯の並び、電源の釦、下に吸気の格子。"""
    im = noise_fill(16, CASE, 61, 4)
    d = ImageDraw.Draw(im)
    _rect(d, 1, 2, 14, 2, STEEL_LIGHT)                       # 上の縁
    for y in (4, 7):                                         # 差し込み口
        _rect(d, 3, y, 12, y + 1, STEEL_DARK)
        _rect(d, 4, y, 11, y, (20, 22, 28))
        _px(d, 11, y + 1, TEAL if on else (40, 58, 52))
    for i, x in enumerate(range(3, 9, 2)):                   # 動作の灯
        c = (shade(TEAL, 1.0) if i != 1 else AMBER) if on else (36, 42, 44)
        _px(d, x, 9, c)
    _rect(d, 11, 9, 12, 10, STEEL_DARK)                      # 電源の釦
    _px(d, 11, 9, TEAL if on else STEEL)
    for y in range(11, 14):                                  # 吸気の格子
        _rect(d, 3, y, 12, y, (22, 24, 30) if y % 2 else STEEL)
    _rect(d, 1, 14, 14, 14, STEEL_DARK)                      # 下の縁
    return im


def tex_case_side(on):
    """本体の横（z 2〜15 → u 1〜14・v 2〜14）: 放熱の格子と、まん中の信号の口（赤い灯）。"""
    im = noise_fill(16, CASE, 63, 4)
    d = ImageDraw.Draw(im)
    _rect(d, 1, 2, 14, 2, STEEL_LIGHT)
    for y in range(4, 13, 2):
        _rect(d, 2, y, 5, y, (22, 24, 30))
        _rect(d, 10, y, 13, y, (22, 24, 30))
    _rect(d, 6, 6, 9, 10, (24, 26, 32))                      # 信号の口
    _rect(d, 7, 7, 8, 9, SIGNAL_ON if on else SIGNAL_OFF)
    _px(d, 7, 7, (255, 170, 150) if on else (100, 44, 40))
    _rect(d, 1, 14, 14, 14, STEEL_DARK)
    return im


def tex_case_back():
    """本体の背（u 1〜14・v 2〜14）: 排気の扇と、下の電源の口（黄の縁）。"""
    im = noise_fill(16, CASE, 65, 4)
    d = ImageDraw.Draw(im)
    _rect(d, 1, 2, 14, 2, STEEL_LIGHT)
    d.ellipse([3, 3, 10, 10], fill=rgba((22, 24, 30)), outline=rgba(STEEL_LIGHT))
    d.line([(4, 4), (9, 9)], fill=rgba(STEEL))
    d.line([(4, 9), (9, 4)], fill=rgba(STEEL))
    _rect(d, 11, 4, 13, 9, STEEL_DARK)                       # 信号の口
    _rect(d, 12, 5, 12, 8, SIGNAL_OFF)
    _rect(d, 4, 11, 11, 13, AMBER)                           # 電源の口
    _rect(d, 5, 12, 10, 12, (30, 26, 18))
    _px(d, 6, 12, (90, 70, 30))
    _px(d, 9, 12, (90, 70, 30))
    _rect(d, 1, 14, 14, 14, STEEL_DARK)
    return im


def tex_desk_side():
    """机の板の縁（y 14〜16 → v 0〜1）: 明るい天板の縁と暗い下の縁。"""
    im = noise_fill(16, DESK, 67, 3)
    d = ImageDraw.Draw(im)
    _rect(d, 0, 0, 15, 0, shade(DESK, 1.35))
    _rect(d, 0, 1, 15, 1, shade(DESK, 0.7))
    return im


def tex_desk_top():
    """机の天板: 縁どりと、まん中の敷き物。"""
    im = noise_fill(16, DESK, 69, 3)
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, 15, 15], outline=rgba(shade(DESK, 1.3)))
    _rect(d, 1, 0, 14, 7, shade(DESK, 0.6))                  # キーボードの敷き物（z 1〜6 のまわり1画素）
    return im


def tex_case_dark():
    """台座と下の面。"""
    return noise_fill(16, STEEL_DARK, 71, 3)


# ---------------------------------------------------------------- 上の段（画面とキーボード）

def tex_screen(on):
    """画面（x 2〜14・y 5〜14 → u 2〜13・v 2〜10）: 暗い地にプログラムの行と、実行中の行の帯。消えたときは暗い。"""
    im = Image.new('RGBA', (16, 16), rgba((10, 14, 16) if on else (14, 16, 20)))
    d = ImageDraw.Draw(im)
    rnd = random.Random(26)
    for i, y in enumerate(range(3, 11, 2)):
        indent = (0, 2, 2, 0)[i]
        length = rnd.randint(3, 8 - indent)
        if on and i == 1:
            _rect(d, 2, y, 13, y, shade(TEAL, 0.25))
        c = (shade(TEAL, 1.0) if i == 1 else shade(TEAL, 0.55)) if on else (34, 44, 46)
        _rect(d, 3 + indent, y, 3 + indent + length, y, c)
    return im


def tex_bezel():
    """画面の枠と背の箱。"""
    im = noise_fill(16, STEEL_DARK, 73, 3)
    d = ImageDraw.Draw(im)
    _rect(d, 0, 0, 15, 0, STEEL)
    return im


def tex_keys():
    """キーボードの上（x 2〜14・z 1〜6 → u 2〜13・v 1〜5）: 3段のキーと長い空白のキー。"""
    im = noise_fill(16, (30, 33, 40), 75, 3)
    d = ImageDraw.Draw(im)
    for v in (1, 2, 3):
        for u in range(2, 14):
            if (u + v) % 2 == 0:
                _px(d, u, v, STEEL_LIGHT)
            else:
                _px(d, u, v, STEEL)
    _rect(d, 5, 4, 10, 4, STEEL_LIGHT)                       # 空白のキー
    _px(d, 12, 4, TEAL)
    return im


def tex_light(on):
    """画面の上の灯。"""
    return Image.new('RGBA', (16, 16), rgba(shade(TEAL, 1.0) if on else (34, 52, 48)))


# ---------------------------------------------------------------- モデル

def lower(on):
    """下の段: 台座、本体の箱（前・横・背の絵）、机の板。"""
    tx = {'front': 'controller_case_front' + ('' if on else '_off'), 'side': 'controller_case_side' + ('' if on else '_off'),
          'back': 'controller_case_back', 'dark': 'controller_case_dark', 'desk': 'controller_desk_side', 'top': 'controller_desk_top'}
    els = [
        box((1, 0, 1), (15, 1, 15), 'dark', faces=SIDES + ('up', 'down')),                             # 台座
        box((1, 1, 2), (15, 14, 15), 'side', faces=SIDES, per_face={'north': 'front', 'south': 'back'}),  # 本体の箱
        box((0, 14, 0), (16, 16, 16), 'desk', per_face={'up': 'top', 'down': 'dark'}),                 # 机の板
    ]
    return {'parent': 'minecraft:block/block', 'ambientocclusion': False,
            'textures': {**{k: f'{MODID}:block/{v}' for k, v in tx.items()}, 'particle': f'{MODID}:block/controller_case_side_off'},
            'elements': els}


def upper_elements(on, dy=0):
    """上の段の部品（dy だけ上へずらす。アイテムのモデルで下の段に重ねるため）。"""
    def b(frm, to, tex, **kw):
        return box((frm[0], frm[1] + dy, frm[2]), (to[0], to[1] + dy, to[2]), tex, **kw)
    glow = {'glow': on}
    return [
        b((2, 0, 1), (14, 1, 6), 'base', faces=UP_SIDES, per_face={'up': 'keys'}),                  # キーボード
        b((5, 0, 8), (11, 1, 13), 'bezel', faces=UP_SIDES),                                          # 画面の足
        b((7, 1, 11), (9, 5, 12), 'bezel', faces=SIDES),                                             # 首（背の板の下）
        b((1, 4, 9), (2, 15, 11), 'bezel', faces=SIDES + ('up', 'down')),                            # 枠: 左
        b((14, 4, 9), (15, 15, 11), 'bezel', faces=SIDES + ('up', 'down')),                          # 枠: 右
        b((2, 4, 9), (14, 5, 11), 'bezel', faces=('north', 'up', 'down', 'south')),                  # 枠: 下
        b((2, 14, 9), (14, 15, 11), 'bezel', faces=('north', 'up', 'down', 'south')),                # 枠: 上
        b((2, 5, 10), (14, 14, 11), 'screen', faces=('north',), **glow),                             # 画面（1画素くぼむ）
        b((2, 5, 11), (14, 14, 12), 'bezel', faces=('east', 'south', 'west', 'up', 'down')),         # 画面の背の板
        b((4, 6, 12), (12, 12, 13), 'bezel', faces=('east', 'south', 'west', 'up', 'down')),         # 背の箱
        b((7, 15, 9), (9, 16, 11), 'light', faces=UP_SIDES, **glow),                                 # 上の灯
    ]


def upper_textures(on):
    return {'base': 'controller_case_dark', 'keys': 'controller_keys', 'bezel': 'controller_bezel',
            'screen': 'controller_screen' if on else 'controller_screen_off',
            'light': 'controller_light' if on else 'controller_light_off'}


def upper(on):
    tx = upper_textures(on)
    return {'parent': 'minecraft:block/block', 'ambientocclusion': False,
            'textures': {**{k: f'{MODID}:block/{v}' for k, v in tx.items()}, 'particle': f'{MODID}:block/controller_bezel'},
            'elements': upper_elements(on)}


def auto_uv(face, frm, to):
    """面の uv を省いたときにゲームが位置から決める uv（BlockElement と同じ式）。"""
    return {
        'down': [frm[0], 16 - to[2], to[0], 16 - frm[2]],
        'up': [frm[0], frm[2], to[0], to[2]],
        'north': [16 - to[0], 16 - to[1], 16 - frm[0], 16 - frm[1]],
        'south': [frm[0], 16 - to[1], to[0], 16 - frm[1]],
        'west': [frm[2], 16 - to[1], to[2], 16 - frm[1]],
        'east': [16 - to[2], 16 - to[1], 16 - frm[2], 16 - frm[1]],
    }[face]


def raised_upper_elements(on, dy):
    """上の段の部品を dy だけ上へずらす。位置から決まる uv は、ずらす前の位置（ブロックのモデルと同じ）で固定する
    （ずらした位置のままだと v が負になり、絵の外を読んで上の灯などが消えた）。"""
    out = []
    for e in upper_elements(on):
        faces = {f: ({**spec} if 'uv' in spec else {**spec, 'uv': auto_uv(f, e['from'], e['to'])}) for f, spec in e['faces'].items()}
        out.append({**e, 'from': [e['from'][0], e['from'][1] + dy, e['from'][2]],
                    'to': [e['to'][0], e['to'][1] + dy, e['to'][2]], 'faces': faces})
    return out


def item_model():
    """手に持つ形: 下の段と上の段を重ね（灯の点いた姿）、2ブロックの高さに合わせて小さくする。"""
    low = lower(True)
    tx = dict(low['textures'])
    tx.update({k: f'{MODID}:block/{v}' for k, v in upper_textures(True).items()})
    from lab_blocks import held_display
    s = lambda k: [k, k, k]  # noqa: E731
    elements = low['elements'] + raised_upper_elements(True, 16)
    # 手・地面・額: 模型の中心（高さ2ブロックの真ん中）を変形の基準に合わせ、1ブロックぶんの大きさで見せる。
    # バニラの基準は 16x16x16 の箱の中心なので、そのままでは上に偏り、三人称の傾きで手から大きく外れた
    # 手に持つときは、画面（前の面）が視界の内側を向くよう回し（右手で y 135 度）、バニラのブロックの 0.95 倍の大きさで、
    # 少し上へ持ち上げる（2ブロックの高さを詰めすぎない）
    display = held_display(elements, turn=90, hand=0.95, lift=1.5)
    display.update({
        'gui': {'rotation': [30, 225, 0], 'translation': [0, -3, 0], 'scale': s(0.36)},
        'head': {'rotation': [0, 0, 0], 'translation': [0, 6, 0], 'scale': s(0.5)},
    })
    return {'parent': 'minecraft:block/block', 'ambientocclusion': False, 'gui_light': 'side', 'textures': tx,
            'elements': elements, 'display': display}


def models(ctx):
    import art16
    write = ctx['write_json']
    assets = Path(ctx['ASSETS'])
    tb = assets / 'textures' / 'block'
    textures = {
        'controller_case_front': tex_case_front(True), 'controller_case_front_off': tex_case_front(False),
        'controller_case_side': tex_case_side(True), 'controller_case_side_off': tex_case_side(False),
        'controller_case_back': tex_case_back(), 'controller_case_dark': tex_case_dark(),
        'controller_desk_side': tex_desk_side(), 'controller_desk_top': tex_desk_top(),
        'controller_screen': tex_screen(True), 'controller_screen_off': tex_screen(False),
        'controller_bezel': tex_bezel(), 'controller_keys': tex_keys(),
        'controller_light': tex_light(True), 'controller_light_off': tex_light(False),
    }
    for name, im in textures.items():
        art16.save(im, tb / f'{name}.png')
    iid = 'factory_controller'
    mb = assets / 'models' / 'block'
    for on in (False, True):
        suffix = '_on' if on else ''
        write(mb / f'{iid}{suffix}.json', lower(on))
        write(mb / f'{iid}_top{suffix}.json', upper(on))
    # boosted は見た目に出さない。multipart で facing・half・lit だけを見る
    parts = []
    for facing, rot in FACINGS:
        for half, name in (('lower', iid), ('upper', f'{iid}_top')):
            for lit in ('false', 'true'):
                m = {'model': f'{MODID}:block/{name}{"_on" if lit == "true" else ""}'}
                if rot:
                    m['y'] = rot
                parts.append({'when': {'facing': facing, 'half': half, 'lit': lit}, 'apply': m})
    write(assets / 'blockstates' / f'{iid}.json', {'multipart': parts})
    write(assets / 'models' / 'item' / f'{iid}.json', item_model())


def loot(write_json, data):
    """戦利品表: 下の段だけが落とす（上の段を壊すと下の段も消え、下の段の表から1つ落ちる）。一般の表のあとに呼んで上書きする。"""
    iid = 'factory_controller'
    write_json(Path(data) / 'loot_table' / 'blocks' / f'{iid}.json', {
        'type': 'minecraft:block',
        'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': f'{MODID}:{iid}'}],
                   'conditions': [{'condition': 'minecraft:survives_explosion'},
                                  {'condition': 'minecraft:block_state_property', 'block': f'{MODID}:{iid}',
                                   'properties': {'half': 'lower'}}]}],
    })
