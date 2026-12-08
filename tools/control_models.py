"""制御ターミナル（0.26.0）の立体モデルと絵。

拠点防衛戦の設備（raid_models）と同じ鋼の板と光る面の道具で組む。gen_data の一般の生成のあとに models() を呼ぶ。
北（z=0）を正面にして組み、ブロックの向き（facing）で y 軸に回す。動いているあいだ（lit）は画面が光る。
"""
import random
from pathlib import Path

from PIL import Image, ImageDraw

from raid_models import (FACINGS, MODID, STEEL, STEEL_DARK, STEEL_LIGHT, TEAL, UP_SIDES, bevel, box, model, noise_fill,
                         rgba, shade)

CUSTOM_BLOCKS = {'factory_controller'}


def tex_screen(on):
    """画面: 暗い地にプログラムの行（字下げのある短い線）と、実行中の行の明るい帯。消えたときは暗い。"""
    im = Image.new('RGBA', (16, 16), rgba((10, 14, 16) if on else (14, 16, 20)))
    d = ImageDraw.Draw(im)
    rnd = random.Random(26)
    for i, y in enumerate(range(2, 14, 2)):
        indent = (0, 2, 2, 4, 2, 0)[i % 6]
        length = rnd.randint(4, 10 - indent)
        if on:
            c = shade(TEAL, 1.0) if i == 2 else shade(TEAL, 0.55)
        else:
            c = (34, 44, 46)
        if on and i == 2:
            d.line([(1, y), (14, y)], fill=rgba(shade(TEAL, 0.25)))
        d.line([(2 + indent, y), (2 + indent + length, y)], fill=rgba(c))
    d.rectangle([0, 0, 15, 15], outline=rgba((24, 28, 34)))
    return im


def tex_keys():
    """入力の台: 鋼の地に小さなキーの並び。"""
    im = noise_fill(16, STEEL_DARK, 41, 4)
    d = ImageDraw.Draw(im)
    for y in range(3, 13, 3):
        for x in range(2, 14, 3):
            d.rectangle([x, y, x + 1, y + 1], fill=rgba(STEEL_LIGHT if (x + y) % 2 else STEEL))
    bevel(im, STEEL, (20, 22, 28))
    return im


def tex_port(on):
    """面ごとの信号の口: 鋼の枠に赤い灯（動いていないときは暗い）。"""
    im = noise_fill(16, STEEL, 43, 4)
    d = ImageDraw.Draw(im)
    d.rectangle([3, 3, 12, 12], fill=rgba((24, 26, 32)))
    d.rectangle([5, 5, 10, 10], fill=rgba((230, 60, 48) if on else (70, 26, 24)))
    d.rectangle([6, 6, 7, 7], fill=rgba((255, 170, 150) if on else (96, 40, 36)))
    bevel(im, STEEL_LIGHT, STEEL_DARK)
    return im


def terminal(on):
    """制御ターミナル: 台座、胴（左右に放熱、まわりに信号の口）、前に傾いた入力の台、上に立つ画面と枠、背の配線の箱。"""
    tx = {'panel': 'raid_panel', 'dark': 'raid_dark', 'vent': 'raid_vent', 'keys': 'controller_keys',
          'screen': 'controller_screen' if on else 'controller_screen_off', 'port': 'controller_port' if on else 'controller_port_off',
          'glow': 'raid_glow_teal' if on else 'raid_glow_teal_off'}
    els = [
        box((1, 0, 1), (15, 2, 15), 'panel'),                                                   # 台座
        box((2, 2, 4), (14, 8, 14), 'dark', faces=UP_SIDES, per_face={'east': 'vent', 'west': 'vent', 'north': 'port', 'south': 'port'}),
        box((2, 8, 2), (14, 9, 9), 'panel', faces=UP_SIDES),                                    # 入力の台の受け
        box((2.5, 9, 2.5), (13.5, 9.5, 8.5), 'keys', faces=UP_SIDES),                           # 入力の台
        box((2, 8, 9), (14, 16, 12), 'panel', faces=UP_SIDES),                                  # 画面の枠
        box((3, 9, 8.8), (13, 15, 9), 'screen', faces=('north',), glow=on),                     # 画面
        box((3, 15.2, 8.8), (13, 15.6, 9), 'glow', faces=('north',), glow=on),                  # 画面の上の灯
        box((4, 8, 12), (12, 14, 14.5), 'dark', faces=UP_SIDES, per_face={'south': 'vent'}),    # 背の配線の箱
        box((0.8, 3, 7), (2, 6, 11), 'port', faces=UP_SIDES),                                   # 左右の信号の口
        box((14, 3, 7), (15.2, 6, 11), 'port', faces=UP_SIDES),
    ]
    return model(tx, els, 'raid_panel')


BUILDERS = {'factory_controller': terminal}


def models(ctx):
    import art16
    from raid_models import tex_glow
    write = ctx['write_json']
    assets = Path(ctx['ASSETS'])
    tb = assets / 'textures' / 'block'
    textures = {
        'controller_screen': tex_screen(True), 'controller_screen_off': tex_screen(False), 'controller_keys': tex_keys(),
        'controller_port': tex_port(True), 'controller_port_off': tex_port(False),
        'raid_glow_teal': tex_glow(TEAL), 'raid_glow_teal_off': tex_glow(TEAL, dim=True),
    }
    for name, im in textures.items():
        art16.save(im, tb / f'{name}.png')
    for iid, make in BUILDERS.items():
        for on in (False, True):
            write(assets / 'models' / 'block' / f'{iid}{"_on" if on else ""}.json', make(on))
        variants = {}
        for facing, rot in FACINGS:
            for lit in ('false', 'true'):
                m = {'model': f'{MODID}:block/{iid}{"_on" if lit == "true" else ""}'}
                if rot:
                    m['y'] = rot
                variants[f'facing={facing},lit={lit}'] = m
        # boosted は見た目に出さない（どの値でも同じモデル）。multipart で facing と lit だけを見る
        write(assets / 'blockstates' / f'{iid}.json',
              {'multipart': [{'when': {'facing': k.split(',')[0].split('=')[1], 'lit': k.split(',')[1].split('=')[1]}, 'apply': v}
                             for k, v in variants.items()]})
        write(assets / 'models' / 'item' / f'{iid}.json', {'parent': f'{MODID}:block/{iid}_on'})
