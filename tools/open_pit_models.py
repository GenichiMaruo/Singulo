"""露天採掘ステーション。建設ステーションと同じ台座に、黄黒の帯・段々の採掘場の断面・掘削ドリルを付ける。"""
from PIL import ImageDraw

from raid_models import FACINGS, MODID, box, model, noise_fill

CUSTOM_BLOCKS = {'open_pit_station'}


def screen():
    """正面の画面。地表の下へ段々に狭まる採掘場と、いま掘っている段の水色の線。"""
    im = noise_fill(16, (48, 44, 40), 131, 4)
    d = ImageDraw.Draw(im)
    d.rectangle([2, 2, 13, 11], outline='#c98a2e', fill='#20303c')
    d.line([(3, 4), (12, 4)], fill='#7fb765')
    d.rectangle([3, 5, 12, 6], fill='#8a6546')
    d.rectangle([3, 7, 12, 10], fill='#59636d')
    for inset, y in ((4, 4), (5, 6), (6, 8)):
        d.rectangle([inset, y, 15 - inset, y + 1], fill='#12181d')
    d.line([(6, 9), (9, 9)], fill='#62e6f2')
    d.line([(3, 13), (9, 13)], fill='#ffbd52')
    d.point((12, 13), fill='#62e6f2')
    return im


def deck():
    """天面。背面（+Z）の採掘場を指す矢印と、段々の枠。"""
    im = noise_fill(16, (46, 44, 42), 132, 4)
    d = ImageDraw.Draw(im)
    for i, color in ((2, '#8a6324'), (4, '#c98a2e'), (6, '#ffc45e')):
        d.rectangle([i, i, 15 - i, 15 - i], outline=color)
    d.rectangle([7, 7, 8, 8], fill='#62e6f2')
    for x in range(7, 9):
        d.line([(x, 12), (x, 14)], fill='#d8fbff')
    d.line([(6, 13), (9, 13)], fill='#d8fbff')
    return im


def drill():
    """側面の掘削ドリル。斜めの刃が下へ回り込む。"""
    im = noise_fill(16, (120, 128, 136), 133, 5)
    for y in range(16):
        for x in range(16):
            band = (x + 2 * y) % 8
            if band < 2:
                im.putpixel((x, y), (214, 220, 226, 255) if band == 0 else (76, 84, 92, 255))
    return im


def station():
    tx = {'case': 'machine_side_t3', 'frame': 'machine_top_t3', 'dark': 'raid_dark', 'vent': 'raid_vent', 'stripe': 'raid_hazard',
          'front': 'open_pit_station_front', 'top': 'open_pit_station_top', 'drill': 'open_pit_station_drill', 'light': 'raid_glow_cyan'}
    sides = ('north', 'east', 'south', 'west')
    parts = [
        box((0, 0, 0), (16, 3, 16), 'stripe', per_face={'up': 'dark', 'down': 'dark'}),
        box((2, 3, 1), (14, 14, 15), 'dark', faces=sides),
        box((3, 3, 0.5), (13, 13, 1), 'front', faces=('north',), glow=True),
        box((0, 14, 0), (16, 15, 16), 'case', per_face={'up': 'frame'}),
        box((2, 15, 2), (14, 16, 14), 'dark', per_face={'up': 'top'}, glow=True),
    ]
    for x in (0, 13):
        parts.append(box((x, 3, 0), (x + 3, 14, 2), 'case'))
        parts.append(box((x, 3, 14), (x + 3, 14, 16), 'case'))
    # 左右の壁に、下ほど細いドリルを1本ずつ。
    for x in (0, 14):
        near = 0.5 if x else 0
        parts += [box((x, 11, 5), (x + 2, 14, 11), 'vent'),
                  box((x + near, 8, 5.5), (x + near + 1.5, 11, 10.5), 'drill'),
                  box((x + near, 5, 6.5), (x + near + 1.5, 8, 9.5), 'drill'),
                  box((x + near, 3.25, 7.5), (x + near + 1.5, 5, 8.5), 'drill')]
    parts.append(box((5, 5, 15), (11, 11, 15.25), 'light', faces=('south',), glow=True))
    return model(tx, parts, 'machine_side_t3')


def models(write, assets):
    from art16 import save
    tb = assets / 'textures' / 'block'
    save(screen(), tb / 'open_pit_station_front.png')
    save(deck(), tb / 'open_pit_station_top.png')
    save(drill(), tb / 'open_pit_station_drill.png')
    write(assets / 'models' / 'block' / 'open_pit_station.json', station())
    write(assets / 'blockstates' / 'open_pit_station.json', {'variants': {
        f'facing={face}': {'model': f'{MODID}:block/open_pit_station', 'y': angle} for face, angle in FACINGS}})
    write(assets / 'models' / 'item' / 'open_pit_station.json', {'parent': f'{MODID}:block/open_pit_station'})
