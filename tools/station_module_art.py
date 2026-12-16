"""建設・露天採掘ステーションのモジュールのアイコン（0.29.0）。

黄と黒の帯がある厚い差し込みカートリッジで揃え、中央の画面の印と色で見分ける。
絵は輪郭を含めて中央の14×14に収める。
"""
# 印の色と、明るい芯の色
MODULES = {
    'wireless_power_module': ((104, 236, 190), (226, 255, 240)),
    'mining_speed_module': ((255, 158, 66), (255, 232, 176)),
    'antigravity_module': ((178, 132, 255), (238, 226, 255)),
    'discard_filter_module': ((240, 104, 112), (255, 208, 206)),
    'ore_extraction_module': ((88, 200, 250), (228, 250, 255)),
    'mass_pellet_module': ((236, 96, 206), (255, 226, 248)),
}

# 画面の印（10×6）。G は印の色、H は明るい芯。
SIGNS = {
    # 電波
    'wireless_power_module': ('PPGGGGGGPP', 'PGPPPPPPGP', 'PPPGGGGPPP', 'PPGPPPPGPP', 'PPPPHHPPPP', 'PPPPHHPPPP'),
    # 下へ掘る二重の矢印
    'mining_speed_module': ('PGGPPPPGGP', 'PPGGPPGGPP', 'PPPGGGGPPP', 'PHHPGGPHHP', 'PPHHPPHHPP', 'PPPHHHHPPP'),
    # 地面の線から離れて浮く上向きの矢印
    'antigravity_module': ('PPPPHHPPPP', 'PPPHHHHPPP', 'PPHHPPHHPP', 'PPPPPPPPPP', 'PPPGGGGPPP', 'PGGGGGGGGP'),
    # じょうごと、こぼれ落ちる物
    'discard_filter_module': ('PGGGGGGGGP', 'PPGGGGGGPP', 'PPPGGGGPPP', 'PPPPGGPPPP', 'PPPPPPPPPP', 'PPPHPPHPPP'),
    # 鉱石の結晶
    'ore_extraction_module': ('PPPPGGPPPP', 'PPPGHHGPPP', 'PPGHHGGGPP', 'PPGHGGGGPP', 'PPPGGGGPPP', 'PPPPGGPPPP'),
    # 両側から押し固められる玉
    'mass_pellet_module': ('GGPPPPPPGG', 'PGGPHHPGGP', 'PPGHHHHGPP', 'PPGHHHHGPP', 'PGGPHHPGGP', 'GGPPPPPPGG'),
}

PALETTE = {
    'W': (232, 235, 240), 'S': (186, 193, 205), 'M': (134, 142, 158), 'T': (92, 99, 115),
    'P': (22, 25, 36), 'O': (218, 180, 84), 'Y': (250, 196, 56), 'K': (36, 36, 44),
}


def cartridge(module):
    """1文字1ドットの図から描く。'.' は透明。"""
    glow, hot = MODULES[module]
    palette = PALETTE | {'G': glow, 'H': hot}
    rows = ('..MMMMMMMM..', 'YYKKYYKKYYKK', 'WWWWWWWWWWWS', *('W' + row + 'S' for row in SIGNS[module]),
            'WWWWWWWWWWWS', 'SSSSSSSSSSST', '.OO.OO.OO.O.')

    def f(d):
        for y, row in enumerate(rows):
            assert len(row) == 12, (module, y, row)
            for x, ch in enumerate(row):
                if ch != '.':
                    d.point((2 + x, 2 + y), fill=palette[ch] + (255,))
    return f


def icon(module):
    from art16 import SOFT_EDGE, grain, outlined
    im = grain(outlined(cartridge(module), **SOFT_EDGE), seed=290 + len(module), strength=0.05)
    left, top, right, bottom = im.getbbox()
    assert left >= 1 and top >= 1 and right <= 15 and bottom <= 15, (module, im.getbbox())
    return im


def models(assets):
    from art16 import save
    for module in MODULES:
        save(icon(module), assets / 'textures' / 'item' / f'{module}.png')
