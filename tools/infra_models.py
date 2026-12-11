"""0.26.0 Phase 5 の立体モデルと絵（重力リフトほか）。

拠点防衛戦の設備（raid_models）と同じ鋼の板と光る面の道具で組む。gen_data の一般の生成のあとに models() を呼ぶ。
"""
import math
import random
from pathlib import Path

from PIL import Image, ImageDraw

from raid_models import MODID, STEEL, STEEL_DARK, STEEL_LIGHT, UP_SIDES, bevel, box, model, noise_fill, rgba, shade

LIFT = (150, 210, 255)

CUSTOM_BLOCKS = {'gravity_lift', 'standby_dock', 'status_lamp', 'holo_sign'}

# 上向きのモデルを、向きごとに回す（エンドロッドと同じ）
UPRIGHT_FACINGS = (('up', {}), ('down', {'x': 180}), ('north', {'x': 90}), ('south', {'x': 90, 'y': 180}),
                   ('east', {'x': 90, 'y': 90}), ('west', {'x': 90, 'y': 270}))


def tex_lift_top(lit):
    """重力リフトの光の口: 暗い地に、四角い同心の輪（点くと明るい水色）。"""
    im = Image.new('RGBA', (16, 16), rgba((14, 18, 28)))
    px = im.load()
    for y in range(16):
        for x in range(16):
            r = max(abs(x - 7.5), abs(y - 7.5))
            if r > 7:
                continue
            ring = 0.5 + 0.5 * math.cos(r * 2.2)
            k = (0.25 + 0.75 * ring) * (1.0 if lit else 0.35)
            px[x, y] = rgba(shade(LIFT, 0.2 + 0.8 * k))
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, 15, 15], outline=rgba(STEEL_LIGHT))
    d.rectangle([6, 6, 9, 9], fill=rgba((235, 248, 255) if lit else shade(LIFT, 0.5)))
    return im


def tex_lift_side(lit):
    """重力リフトの側面: 鋼の地に、光の帯と、向きを示す矢じり。"""
    im = noise_fill(16, STEEL, 71, 4)
    d = ImageDraw.Draw(im)
    band = shade(LIFT, 0.95 if lit else 0.35)
    d.rectangle([0, 1, 15, 3], fill=rgba(shade(band, 0.7)))
    d.line([(0, 2), (15, 2)], fill=rgba(band))
    for x in (3, 8, 13):
        d.polygon([(x - 2, 8), (x, 6), (x + 2, 8)], fill=rgba(band))
    bevel(im, STEEL_LIGHT, STEEL_DARK)
    return im


def lift(lit):
    """重力リフト: 床の板（高さ5）。上に光の口、四隅に低い柱。"""
    suffix = '_on' if lit else ''
    tx = {'top': f'gravity_lift_top{suffix}', 'side': f'gravity_lift_side{suffix}', 'panel': 'raid_panel', 'dark': 'raid_dark'}
    els = [
        box((0, 0, 0), (16, 3, 16), 'panel', per_face={'north': 'side', 'east': 'side', 'south': 'side', 'west': 'side'}),
        box((1, 3, 1), (15, 4.5, 15), 'top', faces=('up',), glow=lit),
        box((1, 3, 1), (15, 4.5, 15), 'dark', faces=('north', 'east', 'south', 'west')),
    ]
    for x, z in ((0, 0), (13, 0), (0, 13), (13, 13)):
        els.append(box((x, 3, z), (x + 3, 5, z + 3), 'panel', faces=('north', 'east', 'south', 'west', 'up')))
    return model(tx, els, 'raid_panel')


DOCK = (168, 232, 255)
DOCK_WHITE = (222, 226, 232)
DOCK_BASE = (52, 58, 70)


def tex_dock_top():
    """待機ドックの上板（窓 1..14 がちょうど14×14の上面）: 白い板に、足もとの光の輪と、前を示す小さな矢じり。
    窓の外（0 と 15）は下の暗い台の上面に見える。光の輪は描き手（StandbyDockRenderer）の呼吸する光と同じ半径。"""
    im = Image.new('RGBA', (16, 16), rgba(DOCK_BASE))
    px = im.load()
    rnd = random.Random(83)
    for y in range(1, 15):
        for x in range(1, 15):
            d = rnd.randint(-3, 3)
            px[x, y] = rgba(tuple(v + d for v in DOCK_WHITE))
            r = math.hypot(x + 0.5 - 8, y + 0.5 - 8)
            if 5.2 < r < 6.6:
                px[x, y] = rgba(shade(DOCK, 0.85))
            elif 4.6 < r <= 5.2:
                px[x, y] = rgba(shade(DOCK, 0.55))
            elif r <= 4.6:
                px[x, y] = rgba(shade(DOCK_WHITE, 0.96 + d / 200))
    for x in range(1, 15):
        px[x, 1] = rgba((245, 247, 250))
        px[x, 14] = rgba((170, 176, 186))
    for y in range(1, 15):
        px[1, y] = rgba((245, 247, 250))
        px[14, y] = rgba((170, 176, 186))
    for x, y in ((7, 2), (8, 2), (6, 3), (7, 3), (8, 3), (9, 3)):       # 前の矢じり（北）
        px[x, y] = rgba(shade(DOCK, 1.0))
    return im


def tex_dock_side():
    """待機ドックの横から見た絵（1画素＝1/16ブロック）。行 10..13 が白い台（幅14）、14..15 が暗い足（幅16）。
    白い台の中段に細い光の帯（描き手の呼吸する光がここに重なる）、足には四隅の小さな灯。"""
    im = Image.new('RGBA', (16, 16), rgba(DOCK_BASE))
    px = im.load()
    rnd = random.Random(89)
    for y in range(10, 14):
        for x in range(1, 15):
            d = rnd.randint(-3, 3)
            px[x, y] = rgba(tuple(v + d for v in (214, 218, 226)))
    for x in range(1, 15):
        px[x, 10] = rgba((245, 247, 250))
        px[x, 13] = rgba((176, 182, 194))
    for x in range(2, 14):
        px[x, 12] = rgba(shade(DOCK, 0.95))
    px[1, 12] = px[14, 12] = rgba((150, 156, 168))
    for x in range(16):
        px[x, 14] = rgba(shade(DOCK_BASE, 1.25))
        px[x, 15] = rgba(shade(DOCK_BASE, 0.8))
    for x in (1, 14):
        px[x, 15] = rgba(shade(DOCK, 0.7))
    return im


def dock():
    """待機ドック: 低い白い台（高さ6）。下に暗い足（16×2）、上に白い台（14×4）。どの面も1画素＝1/16ブロック。"""
    tx = {'top': 'standby_dock_top', 'side': 'standby_dock_side', 'dark': 'raid_dark'}
    els = [
        box((0, 0, 0), (16, 2, 16), 'side', per_face={'up': 'top', 'down': 'dark'}),
        box((1, 2, 1), (15, 6, 15), 'side', faces=UP_SIDES, per_face={'up': 'top'}),
    ]
    return model(tx, els, 'standby_dock_side')


LAMP_COLORS = {
    'none': (44, 50, 60),
    'run': (76, 240, 146),
    'idle': (246, 188, 64),
    'stop': (168, 58, 64),
    'warn': (255, 64, 64),
}


def tex_lamp_lens(color, brightness=1.0):
    """状態表示灯のレンズ（中央ほど明るく、四隅に金属の枠）。"""
    im = Image.new('RGBA', (16, 16), rgba(shade(color, 0.45 * brightness)))
    px = im.load()
    for y in range(16):
        for x in range(16):
            r = math.hypot(x - 7.5, y - 7.5)
            k = max(0.35, 1.15 - r * 0.085) * brightness
            px[x, y] = rgba(shade(color, k))
    bevel(im, shade(color, min(1.3, 1.1 * brightness)), shade(color, 0.35 * brightness))
    return im


def tex_lamp_strip(color, levels):
    """明滅するレンズの縦並びコマ。"""
    sheet = Image.new('RGBA', (16, 16 * len(levels)))
    for i, lv in enumerate(levels):
        sheet.paste(tex_lamp_lens(color, lv), (0, i * 16))
    return sheet


def status_lamp(st):
    """状態表示灯（上向きモデル。6方向へ回す）。台座・暗い首・光るレンズ。"""
    glow = st != 'none'
    tx = {'panel': 'raid_panel', 'dark': 'raid_dark', 'lens': f'status_lamp_{st}'}
    els = [
        box((4, 0, 4), (12, 2, 12), 'panel'),
        box((4.5, 2, 4.5), (11.5, 3, 11.5), 'dark'),
        box((5, 3, 5), (11, 5, 11), 'lens', faces=('up', 'north', 'east', 'south', 'west'), glow=glow),
    ]
    return model(tx, els, 'raid_panel')


def tex_holo_sign_face():
    """ホログラム看板の発光面: 暗い盤面に水色の走査線と上下の投影口。"""
    im = noise_fill(16, (20, 30, 44), 97, 3)
    d = ImageDraw.Draw(im)
    for y in range(3, 13, 2):
        d.line([(2, y), (13, y)], fill=rgba((40, 74, 102)))
    d.rectangle([1, 1, 14, 2], fill=rgba(shade(DOCK, 0.95)))
    d.rectangle([1, 13, 14, 14], fill=rgba(shade(DOCK, 0.95)))
    bevel(im, STEEL_LIGHT, STEEL_DARK)
    return im


def holo_sign():
    """ホログラム看板（北向き、z=14..16 の薄い板）。"""
    tx = {'panel': 'raid_panel', 'dark': 'raid_dark', 'face': 'holo_sign_face'}
    els = [
        box((1, 3, 14.5), (15, 13, 16), 'dark'),
        box((1, 13, 14), (15, 14, 16), 'panel'),
        box((1, 2, 14), (15, 3, 16), 'panel'),
        box((2, 3, 14.2), (14, 13, 14.5), 'face', faces=('north',), glow=True),
    ]
    return model(tx, els, 'raid_panel')


def holo_sign_display():
    """手に持つ形: バニラの看板（item/generated の板）と同じ持ち方で、表（光る面）が見えるようにする。

    バニラの板は表が south を向く。看板の表は north なので、それぞれの回転の前に y 軸で 180 度回したのと同じ角度にする
    （Rz(θ)・Ry(180) = Ry(180)・Rz(-θ)）。奥に寄った薄い板は、中心が変形の基準に来るよう平行移動を足す。持ち物欄はブロックの見え方のまま。
    """
    from lab_blocks import centered_view, held_display
    els = holo_sign()['elements']
    tp = centered_view(els, [0, 180, 0], 0.55, (0, 3, 1))
    fp = centered_view(els, [0, 90, -25], 0.68, (1.13, 3.2, 1.13))
    return {'gui': held_display(els)['gui'],
            'ground': centered_view(els, [0, 0, 0], 0.5, (0, 2, 0)),
            'fixed': centered_view(els, [0, 0, 0], 1.0),
            'head': centered_view(els, [0, 0, 0], 1.0, (0, 13, 7)),
            'thirdperson_righthand': tp, 'thirdperson_lefthand': tp,
            'firstperson_righthand': fp, 'firstperson_lefthand': fp}


def models(ctx):
    import art16
    write = ctx['write_json']
    assets = Path(ctx['ASSETS'])
    tb = assets / 'textures' / 'block'
    for lit in (False, True):
        suffix = '_on' if lit else ''
        art16.save(tex_lift_top(lit), tb / f'gravity_lift_top{suffix}.png')
        art16.save(tex_lift_side(lit), tb / f'gravity_lift_side{suffix}.png')
        write(assets / 'models' / 'block' / f'gravity_lift{suffix}.json', lift(lit))
    write(assets / 'blockstates' / 'gravity_lift.json', {'multipart': [
        {'when': {'facing': facing, 'lit': lit}, 'apply': {'model': f'{MODID}:block/gravity_lift{"_on" if lit == "true" else ""}', **rot}}
        for facing, rot in UPRIGHT_FACINGS for lit in ('false', 'true')]})
    write(assets / 'models' / 'item' / 'gravity_lift.json', {'parent': f'{MODID}:block/gravity_lift_on'})
    # 待機ドック（上板の矢じりが前。向きで回す）
    art16.save(tex_dock_top(), tb / 'standby_dock_top.png')
    art16.save(tex_dock_side(), tb / 'standby_dock_side.png')
    write(assets / 'models' / 'block' / 'standby_dock.json', dock())
    write(assets / 'blockstates' / 'standby_dock.json', {'variants': {
        f'facing={f}': {'model': f'{MODID}:block/standby_dock', **({'y': r} if r else {})}
        for f, r in (('north', 0), ('east', 90), ('south', 180), ('west', 270))}})
    write(assets / 'models' / 'item' / 'standby_dock.json', {'parent': f'{MODID}:block/standby_dock'})
    # 状態表示灯（5状態×6方向。待機はゆっくり明滅、警告は速く点滅）
    for st, color in LAMP_COLORS.items():
        if st == 'idle':
            art16.save(tex_lamp_strip(color, (0.55, 0.8, 1.0, 0.8)), tb / f'status_lamp_{st}.png')
            write(tb / f'status_lamp_{st}.png.mcmeta', {'animation': {'frametime': 6, 'interpolate': True}})
        elif st == 'warn':
            art16.save(tex_lamp_strip(color, (1.05, 0.3)), tb / f'status_lamp_{st}.png')
            write(tb / f'status_lamp_{st}.png.mcmeta', {'animation': {'frametime': 5, 'interpolate': False}})
        else:
            art16.save(tex_lamp_lens(color), tb / f'status_lamp_{st}.png')
        write(assets / 'models' / 'block' / f'status_lamp_{st}.json', status_lamp(st))
    write(assets / 'blockstates' / 'status_lamp.json', {'variants': {
        f'facing={facing},status={st}': {'model': f'{MODID}:block/status_lamp_{st}', **rot}
        for facing, rot in UPRIGHT_FACINGS for st in LAMP_COLORS}})
    write(assets / 'models' / 'item' / 'status_lamp.json', {'parent': f'{MODID}:block/status_lamp_run'})
    # ホログラム看板（4水平方向）
    art16.save(tex_holo_sign_face(), tb / 'holo_sign_face.png')
    write(assets / 'models' / 'block' / 'holo_sign.json', holo_sign())
    write(assets / 'blockstates' / 'holo_sign.json', {'variants': {
        f'facing={f}': {'model': f'{MODID}:block/holo_sign', **({'y': r} if r else {})}
        for f, r in (('north', 0), ('east', 90), ('south', 180), ('west', 270))}})
    write(assets / 'models' / 'item' / 'holo_sign.json', {'parent': f'{MODID}:block/holo_sign', 'display': holo_sign_display()})
