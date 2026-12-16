"""監視カメラ一式。モデルの正面は北。カメラの取り付け板は南側に置く。"""
from blocks_extra import MODID, new, rgba
from lab_blocks import (AMBER, CYAN, FACING_Y, RED, SEAM, SHADE, STEEL, STEEL_DARK, STEEL_HI,
                        WHITE, _all, _box, _orientable, _rot, glow_layer, held_display)


def _mount(start):
    """白い取り付け板。小型と大型で四隅のねじの位置を変える。"""
    im, d = new(rgba(WHITE))
    end = 15 - start
    d.line([(start, end), (end, end), (end, start)], fill=SEAM)
    for x in (start + 1, end - 1):
        for y in (start + 1, end - 1):
            d.point((x, y), fill=STEEL_HI)
    return im


def _security_front():
    # 中央8×6が正面。中央4×4のレンズと右横の録画ランプ。
    im, d = new(rgba(STEEL_DARK))
    d.line((4, 5, 11, 5), fill=WHITE)
    d.line((4, 10, 11, 10), fill=STEEL)
    d.rectangle((5, 6, 10, 9), fill=(13, 20, 31))
    d.rectangle((6, 6, 9, 9), fill=(29, 58, 94))
    d.rectangle((7, 7, 8, 8), fill=(3, 20, 40))
    d.point([(7, 6), (6, 7), (8, 9), (9, 8)], fill=(44, 163, 211))
    d.point((7, 7), fill=(216, 252, 255))
    d.point((11, 7), fill=RED)
    return im


def _security_side():
    # 左側面は横軸が z。右側面では UV を反転し、左右のスリットを揃える。
    im, d = new(rgba(WHITE))
    d.line((3, 6, 10, 6), fill=SEAM)
    d.line((3, 9, 10, 9), fill=SHADE)
    d.line((3, 10, 10, 10), fill=STEEL)
    d.line((3, 6, 3, 9), fill=STEEL_DARK)
    for x in (6, 8, 10):
        d.line((x, 7, x, 8), fill=STEEL_HI)
    d.point((4, 7), fill=(30, 188, 225))
    return im


def _fisheye():
    """ドームの正面。外周の青い反射と中央の暗い瞳を二重の弧光でつなぐ。"""
    im, d = new(rgba(STEEL_DARK))
    d.ellipse((3, 3, 12, 12), fill=(20, 48, 92))
    d.ellipse((4, 4, 11, 11), fill=(39, 114, 177))
    d.ellipse((5, 5, 10, 10), fill=(24, 76, 140))
    d.ellipse((6, 6, 9, 9), fill=(6, 19, 45))
    d.line((5, 5, 8, 5), fill=(105, 221, 255))
    d.line((4, 6, 4, 8), fill=(71, 184, 240))
    d.rectangle((5, 6, 6, 7), fill=(199, 248, 255))
    d.point((7, 6), fill=WHITE)
    d.line((7, 11, 9, 11), fill=(78, 111, 226))
    d.point([(9, 9), (10, 8)], fill=(136, 182, 253))
    return im


def _dome_side():
    im, d = new(rgba(STEEL_DARK))
    # 横軸はレンズの先端から取り付け板までの深さ。
    for z, color in enumerate(((20, 60, 114), (44, 120, 182), (68, 172, 232), (37, 129, 202),
                               (32, 93, 167), (24, 63, 119), (16, 39, 81), (11, 21, 42)), 2):
        d.line((z, 0, z, 15), fill=color)
    d.line((4, 6, 5, 6), fill=CYAN)
    d.line((5, 7, 6, 7), fill=(117, 195, 255))
    return im


def _controller(sky):
    im, d = new(rgba(WHITE))
    d.rectangle((0, 0, 15, 15), outline=SEAM)
    d.rectangle((1, 1, 14, 10), fill=STEEL_DARK)
    d.rectangle((2, 2, 13, 9), fill=(13, 32, 47))
    if sky:
        # 星と地平線が映ったモニター。
        d.rectangle((2, 2, 13, 9), fill=(41, 38, 89))
        d.rectangle((2, 5, 13, 6), fill=(90, 80, 160))
        d.line((2, 7, 13, 7), fill=(220, 132, 201))
        d.rectangle((8, 5, 10, 7), fill=(255, 211, 157))
        d.line((9, 4, 9, 5), fill=(255, 211, 157))
        d.point([(4, 3), (6, 4), (12, 3)], fill=WHITE)
        d.polygon([(2, 9), (2, 7), (4, 6), (9, 9), (13, 6), (13, 9)], fill=(33, 29, 67))
        lamp = (191, 142, 255)
    else:
        # カメラのファインダーと録画ランプ。
        for x, dx in ((3, 1), (12, -1)):
            for y, dy in ((3, 1), (8, -1)):
                d.line([(x + dx, y), (x, y), (x, y + dy)], fill=CYAN)
        d.ellipse((6, 4, 9, 7), outline=(65, 159, 203))
        d.point((10, 3), fill=RED)
        lamp = CYAN
    d.rectangle((2, 12, 7, 13), fill=STEEL_DARK)
    d.line((3, 12, 4, 12), fill=lamp)
    d.point((6, 12), fill=AMBER)
    for x in (9, 12):
        d.rectangle((x, 12, x + 1, 13), fill=STEEL)
        d.point((x, 12), fill=STEEL_HI)
    return im


def _repeater():
    """中継アンテナと、強さの違う2本の電波。"""
    im, d = new(rgba(WHITE))
    d.rectangle((0, 0, 15, 15), outline=SEAM)
    d.rectangle((1, 1, 14, 12), fill=(11, 25, 42), outline=STEEL_DARK)
    for x, step in ((2, 1), (13, -1)):
        d.line((x, 5, x, 8), fill=CYAN)
        d.point([(x + step, 4), (x + step, 9), (x + 2 * step, 3), (x + 2 * step, 10)], fill=CYAN)
        d.line((x + 2 * step, 6, x + 2 * step, 7), fill=(64, 167, 209))
        d.point([(x + 3 * step, 5), (x + 3 * step, 8)], fill=(64, 167, 209))
    d.rectangle((7, 7, 8, 10), fill=STEEL_HI)
    d.rectangle((7, 6, 8, 7), fill=AMBER)
    d.line((6, 10, 9, 10), fill=WHITE)
    d.line((3, 13, 12, 13), fill=SHADE)
    d.line((7, 13, 8, 13), fill=AMBER)
    return im


def _server():
    im, d = new(rgba(WHITE))
    d.rectangle((0, 0, 15, 15), outline=SEAM)
    d.rectangle((1, 1, 14, 14), fill=STEEL_DARK)
    for y in (2, 6, 10):
        d.rectangle((2, y, 13, y + 2), fill=STEEL)
        d.line((2, y, 13, y), fill=STEEL_HI)
        d.line((3, y + 1, 8, y + 1), fill=(13, 23, 35))
        d.line((3, y + 2, 5, y + 2), fill=SEAM)
        d.point((10, y + 1), fill=AMBER if y == 6 else CYAN)
        d.point((12, y + 1), fill=CYAN if y == 2 else STEEL_DARK)
    d.line((2, 13, 13, 13), fill=(13, 23, 35))
    return im


def _split_monitor():
    im, d = new(rgba(STEEL_DARK))
    d.line((1, 0, 14, 0), fill=STEEL)
    for x in (1, 9):
        for y in (1, 9):
            d.rectangle((x, y, x + 5, y + 5), fill=(15, 28, 43))
            d.line((x, y, x + 5, y), fill=(32, 59, 79))
            d.line((x, y, x, y + 5), fill=(25, 42, 58))
            d.point((x + 4, y + 1), fill=CYAN if x == y else AMBER)
    return im


def _portable_monitor():
    """携帯端末。受信アンテナと、照準越しの山並み。"""
    im, d = new()
    d.rectangle((12, 1, 13, 4), fill=STEEL_DARK)
    d.line((12, 1, 12, 3), fill=STEEL_HI)
    d.line((12, 1, 13, 1), fill=AMBER)
    d.rectangle((1, 4, 14, 14), fill=STEEL, outline=STEEL_DARK)
    d.line((2, 4, 13, 4), fill=WHITE)
    d.line((1, 5, 1, 13), fill=SEAM)
    d.rectangle((2, 5, 13, 12), fill=(24, 105, 147), outline=(8, 20, 34))
    d.line((3, 6, 12, 6), fill=(41, 151, 184))
    d.polygon([(3, 11), (6, 8), (9, 11), (11, 9), (12, 10), (12, 11)], fill=(12, 44, 65))
    for x, dx in ((3, 1), (12, -1)):
        for y, dy in ((6, 1), (11, -1)):
            d.line([(x + dx, y), (x, y), (x, y + dy)], fill=CYAN)
    d.point((10, 7), fill=RED)
    d.line((3, 13, 5, 13), fill=CYAN)
    d.point([(10, 13), (12, 13)], fill=SHADE)
    return im


def textures(tb, save):
    save(_mount(4), tb / 'camera_mount.png')
    # 首とレンズは監視カメラと共通。動体検知型は台座の上下と側面に琥珀色の帯を入れる。
    plate, d = new(rgba(AMBER))
    d.rectangle((4, 4, 11, 11), outline=STEEL_DARK)
    d.rectangle((5, 6, 10, 9), fill=SHADE)
    d.point([(5, 5), (10, 5), (5, 10), (10, 10)], fill=STEEL_HI)
    save(plate, tb / 'motion_camera_mount.png')
    save(_mount(2), tb / 'panoramic_camera_mount.png')
    save(_security_front(), tb / 'security_camera.png')
    save(_security_side(), tb / 'security_camera_side.png')
    save(_fisheye(), tb / 'panoramic_camera.png')
    save(_dome_side(), tb / 'panoramic_camera_side.png')
    for iid in ('camera_controller', 'sky_panel_controller'):
        front = _controller(iid == 'sky_panel_controller')
        save(front, tb / f'{iid}.png')
        save(glow_layer(front, [(2, 2, 13, 9), (3, 12, 6, 12)]), tb / f'{iid}_glow.png')
    screen, d = new(rgba((0, 0, 0)))
    d.rectangle((0, 0, 15, 15), outline=STEEL_DARK)
    d.line((1, 0, 14, 0), fill=STEEL)
    save(screen, tb / 'camera_monitor.png')
    save(_split_monitor(), tb / 'split_monitor.png')
    save(_portable_monitor(), tb.parent / 'item' / 'portable_monitor.png')
    for iid, front, lights in (
            ('camera_repeater', _repeater(), [(2, 3, 13, 10), (7, 13, 8, 13)]),
            ('surveillance_server', _server(), [(10, y, 12, y) for y in (3, 7, 11)])):
        save(front, tb / f'{iid}.png')
        save(glow_layer(front, lights), tb / f'{iid}_glow.png')


def _camera(elements, textures, item=False):
    model = {'parent': 'minecraft:block/block', 'elements': elements,
             'textures': {k: f'{MODID}:block/{v}' for k, v in dict(
                 particle='lab_plastic', white='lab_plastic', dark='lab_plastic_dark', **textures).items()}}
    if item:
        model['display'] = held_display(elements, gui_fill=14, turn=180)
    return model


def _head():
    # 軸 (8,8,7) を中心に BER で回す。北を向いたときのレンズ先端は (8,8,1)。
    body = _box([4, 5, 3], [12, 10, 11], {**_all('#white', ('up',)), 'north': '#lens',
                                         'east': '#side', 'west': '#side', 'down': '#dark'})
    body['faces']['east']['uv'] = [11, 6, 3, 11]
    return [body, _box([4, 10, 2], [12, 11, 11], _all('#white')),
            _box([5, 5, 2], [11, 10, 3], {**_all('#dark', ('up', 'south')), 'north': '#lens'}),
            _box([6, 6, 1], [10, 10, 2], _all('#dark', ('north', 'south'))),
            _box([6, 6, 1], [10, 10, 1], {'north': '#lens'}, glow=True),
            _box([4, 8, 2], [5, 9, 3], _all('#dark', ('north', 'south', 'east'))),
            _box([4, 8, 2], [5, 9, 2], {'north': '#lens'}, glow=True)]


def _dome():
    elements = [_box([2, 2, 12], [14, 14, 16], {**_all('#white'), 'north': '#plate'}),
                _box([3, 3, 10], [13, 13, 12], _all('#dark', ('south',)))]
    # レンズの外周を階段状に丸める。天・底・両側面で先端からの色の並びを揃える。
    for start, z, end, corner in ((6, 2, 3, 0), (5, 3, 4, 0), (4, 4, 6, 1), (3, 6, 10, 2)):
        for inset in range(corner + 1):
            x = start + inset
            y = start + corner - inset
            bands = ((y, 16 - y),) if not inset else ((y, y + 1), (15 - y, 16 - y))
            for lo, hi in bands:
                faces = {'north': '#lens', 'east': '#rim', 'west': '#rim'}
                if lo <= 8:
                    faces['down'] = '#rim'
                if hi >= 8:
                    faces['up'] = '#rim'
                part = _box([x, lo, z], [16 - x, hi, end], faces)
                part['faces']['east']['uv'] = [end, 16 - hi, z, 16 - lo]
                for face in ('up', 'down'):
                    if face in faces:
                        part['faces'][face].update(uv=[z, x, end, 16 - x], rotation=90 if face == 'up' else 270)
                elements.append(part)
    return elements


def models(write_json, assets):
    block, item = (assets / 'models' / part for part in ('block', 'item'))
    controls = ('camera_controller', 'sky_panel_controller', 'camera_repeater', 'surveillance_server')
    monitors = ('camera_monitor', 'split_monitor')
    for iid in ('security_camera', 'motion_camera', 'panoramic_camera', *monitors, *controls):
        variants = {f'facing={f}': _rot(iid, y) for f, y in FACING_Y.items()}
        if iid not in controls:
            for face, angle in (('up', 270), ('down', 90)):
                variants[f'facing={face}'] = {'model': f'{MODID}:block/{iid}', 'x': angle}
        write_json(assets / 'blockstates' / f'{iid}.json', {'variants': variants})
    mount = [_box([4, 4, 14], [12, 12, 16], {**_all('#white'), 'north': '#plate'}),
             _box([6, 6, 7], [10, 10, 14], _all('#dark', ('south',)))]
    head = _head()
    plate = {'plate': 'camera_mount'}
    lens = {'lens': 'security_camera', 'side': 'security_camera_side'}
    write_json(block / 'security_camera.json', _camera(mount, plate))
    write_json(block / 'security_camera_head.json', _camera(head, lens))
    write_json(item / 'security_camera.json', _camera(mount + head, plate | lens, item=True))
    sensor = [_box([4, 4, 14], [12, 12, 16], _all('#plate')), mount[1]]
    plate = {'plate': 'motion_camera_mount'}
    write_json(block / 'motion_camera.json', _camera(sensor, plate))
    write_json(item / 'motion_camera.json', _camera(sensor + head, plate | lens, item=True))

    dome = _dome()
    glass = {'plate': 'panoramic_camera_mount', 'lens': 'panoramic_camera', 'rim': 'panoramic_camera_side'}
    write_json(block / 'panoramic_camera.json', _camera(dome, glass))
    write_json(item / 'panoramic_camera.json', _camera(dome, glass, item=True))
    for iid in (*monitors, *controls):
        glow = f'{iid}_glow' if iid in controls else None
        write_json(block / f'{iid}.json', _orientable(iid, glow=glow))
        write_json(item / f'{iid}.json', {'parent': f'{MODID}:block/{iid}'})
