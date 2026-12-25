"""建設ステーション、設計図台、建築スキャナーと、外周だけに縁を出す仮設ホログラム足場。"""
from PIL import Image, ImageDraw

from raid_models import FACINGS, MODID, box, model, noise_fill, rgba

CUSTOM_BLOCKS = {'construction_station', 'blueprint_table', 'construction_scanner', 'construction_scaffold'}


def blueprint():
    """設計図と投影窓で共通の立方体。カードは金色の接点と切り欠きで紙の設計図と区別する。"""
    im = Image.new('RGBA', (16, 16))
    d = ImageDraw.Draw(im)
    d.polygon([(1, 1), (11, 1), (14, 4), (14, 14), (1, 14)], fill='#30274e')
    d.polygon([(2, 2), (11, 2), (13, 4), (13, 13), (2, 13)], fill='#b8a3e7')
    d.rectangle([2, 2, 10, 2], fill='#f4eeff')
    d.rectangle([3, 3, 11, 11], fill='#183366')
    for x in range(4, 12, 2):
        d.line([(x, 12), (x, 13)], fill='#ffcf66')
    _cube(d)
    return im


def _cube(d):
    d.polygon([(4, 5), (7, 4), (10, 5), (10, 9), (7, 10), (4, 9)], fill='#268dc4', outline='#9defff')
    d.line([(4, 5), (7, 6), (10, 5)], fill='#e4fdff')
    d.line([(7, 6), (7, 10)], fill='#e4fdff')


def console():
    """正面に小さな立体図、下にカードの差し込み口と確認灯。"""
    im = noise_fill(16, (42, 45, 63), 121, 4)
    d = ImageDraw.Draw(im)
    d.rectangle([2, 2, 13, 11], outline='#8d83b8', fill='#142f55')
    for y in (4, 7, 9):
        d.line([(3, y), (12, y)], fill='#1b436b')
    _cube(d)
    d.line([(4, 13), (10, 13)], fill='#100f1d')
    d.point((12, 13), fill='#ffbd52')
    return im


def deck():
    """投影口の左右に目盛り、建てる側（背面、+Z）を指す山形の矢印。"""
    im = noise_fill(16, (38, 42, 64), 122, 4)
    d = ImageDraw.Draw(im)
    for x in (3, 12):
        d.line([(x, 3), (x, 12)], fill='#bda0ff')
        for y in range(3, 13, 3):
            d.point((x, y), fill='#ffffff')
    for z in (4, 8):
        d.line([(5, z), (7, z + 2), (8, z + 2), (10, z)], fill='#5ac7ec', width=2)
        d.line([(5, z), (7, z + 2), (8, z + 2), (10, z)], fill='#cef7ff')
    return im


def station():
    # 角の白い支柱、縞のある台座、菫色の上枠、側面の格子。正面は北。
    tx = {'case': 'machine_side_t3', 'frame': 'machine_top_t3', 'dark': 'raid_dark', 'vent': 'raid_vent',
          'stripe': 'raid_hazard', 'front': 'construction_station_front', 'top': 'construction_station_top',
          'light': 'raid_glow_cyan'}
    parts = [
        box((0, 0, 0), (16, 2, 16), 'dark', per_face={'east': 'stripe', 'west': 'stripe', 'south': 'stripe'}),
        box((1, 2, 1), (15, 14, 15), 'vent', faces=('east', 'south', 'west')),
        box((2, 2, 0.5), (14, 14, 1), 'front', faces=('north',), glow=True),
        box((0, 14, 0), (16, 15, 16), 'case', per_face={'up': 'frame'}),
        box((2, 15, 2), (14, 16, 14), 'dark', per_face={'up': 'top'}, glow=True),
    ]
    for x in (0, 14):
        for z in (0, 14):
            parts.append(box((x, 2, z), (x + 2, 14, z + 2), 'case'))
        parts.append(box((x + 0.5, 8, 2), (x + 1.5, 9, 14), 'light', glow=True))
    return model(tx, parts, 'machine_side_t3')


def drafting_surface():
    """カードと同じ立体図を方眼に載せ、直交する二辺に製図用の目盛りを入れる。"""
    im = noise_fill(16, (17, 46, 84), 125, 3)
    d = ImageDraw.Draw(im)
    d.rectangle([1, 1, 14, 14], outline='#9988c8')
    for i in (4, 7, 10, 13):
        d.line([(i, 3), (i, 13)], fill='#215b86')
        d.line([(3, i), (13, i)], fill='#215b86')
    for i in range(3, 14, 2):
        end = 3 if i % 4 == 3 else 2
        d.line([(2, i), (end, i)], fill='#c5f1ff')
        d.line([(i, 2), (i, end)], fill='#c5f1ff')
    _cube(d)
    d.line([(4, 12), (10, 12)], fill='#ffcb6f')
    d.line([(12, 5), (12, 10)], fill='#ffcb6f')
    return im


def blueprint_table():
    # 製図面の手前にカードの挿入口と確認灯。台座と細い支柱でスキャナーと区別する。
    tx = {'case': 'machine_side_t3', 'frame': 'machine_top_t3', 'dark': 'raid_dark', 'vent': 'raid_vent',
          'top': 'blueprint_table_top', 'light': 'raid_glow_cyan'}
    parts = [
        box((1, 0, 1), (15, 2, 15), 'dark', per_face={'up': 'frame'}),
        box((4, 2, 4), (12, 12, 12), 'case', faces=('north', 'east', 'south', 'west'),
            per_face={'east': 'vent', 'west': 'vent'}),
        box((0, 12, 0), (16, 13, 16), 'dark'),
        box((0, 13, 0.25), (16, 15, 16), 'case', per_face={'up': 'frame'}),
        box((1, 15, 1), (15, 16, 15), 'dark', faces=('north', 'east', 'south', 'west')),
        box((1, 15, 1), (15, 16, 15), 'top', faces=('up',), glow=True),
        box((3, 13.5, 0), (11, 14.5, 0.25), 'dark'),
        box((12, 13.5, 0), (14, 14.5, 0.25), 'light', glow=True),
    ]
    return model(tx, parts, 'machine_side_t3')


def scanner_panel():
    """操作側。測距枠の内側に建物の断面、下の黒い帯にカード読取口と状態灯。"""
    im = noise_fill(16, (34, 35, 57), 123, 3)
    d = ImageDraw.Draw(im)
    d.rectangle([2, 3, 13, 10], fill='#0c263d', outline='#7268a1')
    d.line([(4, 8), (11, 8)], fill='#207b92')
    d.rectangle([5, 6, 6, 8], fill='#1d99be')
    d.rectangle([7, 5, 8, 8], fill='#5ecde1')
    d.rectangle([9, 7, 10, 8], fill='#2187aa')
    for x, dx in ((3, 1), (12, -1)):
        for y, dy in ((4, 1), (9, -1)):
            d.line([(x + dx, y), (x, y), (x, y + dy)], fill='#aeffff')
    d.line([(4, 7), (11, 7)], fill='#d5ffff')
    d.rectangle([3, 11, 9, 12], fill='#0b0d1c')
    d.line([(4, 12), (8, 12)], fill='#8d84ae')
    d.point((11, 11), fill='#ffd673')
    d.point((12, 11), fill='#58edcc')
    return im


def scanner_optics():
    """ガラスの奥の光学格子。明るい走査線のすぐ後ろに青い残光を引く。"""
    sheet = Image.new('RGBA', (16, 16 * 16))
    for frame in range(16):
        im = noise_fill(16, (10, 30, 55), 124, 3)
        d = ImageDraw.Draw(im)
        d.rectangle([2, 2, 13, 13], outline='#665d9b')
        for i in (4, 7, 10):
            d.line([(i, 3), (i, 12)], fill='#174967')
            d.line([(3, i), (12, i)], fill='#174967')
        for x, dx in ((3, 1), (12, -1)):
            for y, dy in ((3, 1), (12, -1)):
                d.line([(x + 2 * dx, y), (x, y), (x, y + 2 * dy)], fill='#53b1d6')
        d.rectangle([6, 6, 9, 9], outline='#429dc0')
        d.rectangle([7, 7, 8, 8], fill='#a2ffff')
        # 折り返しでも、残光の上に一番明るい線が来る順で描く。
        for age, color in ((2, '#137da5'), (1, '#14cdff'), (0, '#d8ffff')):
            y = 4 + abs(((frame - age) % 16) - 8)
            edge = 4 if age else 3
            d.line([(edge, y), (15 - edge, y)], fill=color)
        sheet.paste(im, (0, frame * 16))
    return sheet


def scanner():
    # 正面は北。背面と天面は一段奥まった光源に、映り込みだけのガラスを離して張る。
    tx = {'case': 'machine_side_t3', 'frame': 'machine_top_t3', 'dark': 'raid_dark', 'vent': 'raid_vent',
          'panel': 'construction_scanner_panel', 'lens': 'construction_scanner_optics',
          'glass': 'machine_glass', 'light': 'raid_glow_cyan'}
    parts = [
        box((0, 0, 0), (16, 2, 16), 'dark'),
        box((0, 2, 0), (16, 3, 16), 'case'),
        box((1, 3, 1), (15, 13, 15), 'dark', faces=('north', 'east', 'south', 'west'),
            per_face={'east': 'vent', 'west': 'vent'}),
        box((2, 3, 0.75), (14, 13, 1), 'panel', faces=('north',), glow=True),
        box((2, 3, 15), (14, 13, 15.125), 'lens', faces=('south',), glow=True),
        box((2, 3, 15.5), (14, 13, 15.875), 'glass', faces=('south',)),
        box((0, 13, 0), (16, 14, 16), 'dark'),
        box((2, 14, 2), (14, 14.25, 14), 'lens', faces=('up',), glow=True),
        box((2, 15, 2), (14, 15.875, 14), 'glass', faces=('up',)),
    ]
    for x in (0, 14):
        for z in (0, 14):
            parts.append(box((x, 3, z), (x + 2, 13, z + 2), 'case'))
        parts.append(box((x, 14, 0), (x + 2, 16, 16), 'case', per_face={'up': 'frame'}))
        parts.append(box((x + 0.5, 8, 2), (x + 1.5, 9, 14), 'light', glow=True))
    for z in (0, 14):
        parts.append(box((2, 14, z), (14, 16, z + 2), 'case', per_face={'up': 'frame'}))
    result = model(tx, parts, 'machine_side_t3')
    result['render_type'] = 'minecraft:cutout'
    return result


def grid():
    """足場の方眼は8画素周期。隣の面までつながり、走査線も同じ速さで流れる。"""
    sheet = Image.new('RGBA', (16, 16 * 16))
    for f in range(16):
        for y in range(16):
            for x in range(16):
                line = x % 8 == 0 or y % 8 == 0
                c = (97, 218, 255) if line else (45, 126, 216)
                a = 134 if line else 46
                if x % 8 == 0 and y % 8 == 0:
                    c, a = (221, 252, 255), 210
                sheet.putpixel((x, 16 * f + y), rgba(c, a + max(0, 42 - 14 * ((y - f) % 16))))
    return sheet


def scaffold(elements):
    base = model({'grid': 'construction_scaffold', 'trim': 'construction_scaffold_edge'}, elements, 'construction_scaffold')
    base['render_type'] = 'minecraft:translucent'
    return base


def models(write, assets):
    from art16 import save
    tb = assets / 'textures' / 'block'
    blocks = assets / 'models' / 'block'
    save(blueprint(), assets / 'textures' / 'item' / 'construction_blueprint.png')
    save(console(), tb / 'construction_station_front.png')
    save(deck(), tb / 'construction_station_top.png')
    save(drafting_surface(), tb / 'blueprint_table_top.png')
    save(scanner_panel(), tb / 'construction_scanner_panel.png')
    save(scanner_optics(), tb / 'construction_scanner_optics.png')
    write(tb / 'construction_scanner_optics.png.mcmeta', {'animation': {'frametime': 3, 'interpolate': True}})
    for name, shape in (('construction_station', station()), ('construction_scanner', scanner()),
                        ('blueprint_table', blueprint_table())):
        write(blocks / f'{name}.json', shape)
        write(assets / 'blockstates' / f'{name}.json', {'variants': {
            f'facing={face}': {'model': f'{MODID}:block/{name}', 'y': angle}
            for face, angle in FACINGS}})
        write(assets / 'models' / 'item' / f'{name}.json', {'parent': f'{MODID}:block/{name}'})

    save(grid(), tb / 'construction_scaffold.png')
    write(tb / 'construction_scaffold.png.mcmeta', {'animation': {'frametime': 4, 'interpolate': True}})
    edge = Image.new('RGBA', (16, 16), (119, 234, 255, 205))
    d = ImageDraw.Draw(edge)
    for x in range(2, 16, 4):
        d.line([(x, 0), (x - 1, 1)], fill='#f8ffff')
    save(edge, tb / 'construction_scaffold_edge.png')
    # 同じ面に縁を重ねないように床板を半画素下げる。縁は外周だけで、内側の面は作らない。
    floor = box((0, 14, 0), (16, 15.5, 16), 'grid', faces=('up', 'down'), glow=True)
    rim = box((0, 14, 0), (16, 16, 1), 'trim', faces=('north',), glow=True)
    rim['faces']['north']['cullface'] = 'north'
    top = box((0, 15.5, 0), (15, 16, 1), 'trim', faces=('up',), glow=True)
    corner = box((15, 15.5, 0), (16, 16, 1), 'trim', faces=('up',), glow=True)
    write(blocks / 'construction_scaffold.json', scaffold([floor]))
    write(blocks / 'construction_scaffold_edge.json', scaffold([rim, top]))
    write(blocks / 'construction_scaffold_corner.json', scaffold([corner]))
    multipart = [{'apply': {'model': f'{MODID}:block/construction_scaffold'}}]
    for index, (face, angle) in enumerate(FACINGS):
        multipart.append({'when': {face: 'false'}, 'apply': {'model': f'{MODID}:block/construction_scaffold_edge', 'y': angle}})
        # 上縁の最後の1ドットは時計回りに次の辺が担当。そちらの縁がない時だけ角を補う。
        clockwise = FACINGS[(index + 1) % len(FACINGS)][0]
        multipart.append({'when': {face: 'false', clockwise: 'true'},
                          'apply': {'model': f'{MODID}:block/construction_scaffold_corner', 'y': angle}})
    write(assets / 'blockstates' / 'construction_scaffold.json', {'multipart': multipart})
