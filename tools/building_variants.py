# -*- coding: utf-8 -*-
"""0.20.0: 建材の階段・ハーフブロック・塀。

元の建材と同じ絵・硬さ・音を使う（Java の SinguloBlocks.registerVariants が元のブロックの性質を写す）。
作業台では元の建材をバニラと同じ形に並べ、石切台では元の建材1個から作る（設計図は元の建材を作るときだけ要る）。
新しく生まれる研究所・遺構では、白い建材の代わりに置いていたバニラのクォーツの階段・ハーフブロックをこれに替える
（lab.py・ruins.py）。レシピは一覧の番号がずれないよう recipes.py の最後に足す。
"""

MODID = 'singulo'

# (元の建材の名前, 元の ID, 変種の ID の頭, 英語名の頭)。タイルはバニラと同じく単数にする（deepslate_tiles → deepslate_tile_stairs）
BASES = (
    ('ホワイトパネル', 'white_panel', 'white_panel', 'White Panel'),
    ('黒色強化パネル', 'black_reinforced_panel', 'black_reinforced_panel', 'Black Reinforced Panel'),
    ('遺構パネル', 'ruin_panel', 'ruin_panel', 'Ruin Panel'),
    ('ひび割れた遺構パネル', 'cracked_ruin_panel', 'cracked_ruin_panel', 'Cracked Ruin Panel'),
    ('苔むした遺構パネル', 'mossy_ruin_panel', 'mossy_ruin_panel', 'Mossy Ruin Panel'),
    ('遺構のタイルパネル', 'tiled_ruin_panel', 'tiled_ruin_panel', 'Tiled Ruin Panel'),
    ('無垢の遺構パネル', 'pristine_ruin_panel', 'pristine_ruin_panel', 'Pristine Ruin Panel'),
    ('無垢の遺構タイル', 'pristine_ruin_tiles', 'pristine_ruin_tile', 'Pristine Ruin Tile'),
    ('研究所の白いパネル', 'lab_panel', 'lab_panel', 'Lab Panel'),
    ('研究所の床タイル', 'lab_tiles', 'lab_tile', 'Lab Floor Tile'),
)

# 0.23.0 で足した建材（階段・ハーフブロック・塀）。作業台のレシピは一覧の番号がずれないよう、recipes.py の最後で足す
LATE_BASES = (
    ('コラプサー強化パネル', 'collapsar_reinforced_panel', 'collapsar_reinforced_panel', 'Collapsar Reinforced Panel'),
)

# 0.23.0 で足したガラス（階段・ハーフブロック）。作業台のレシピは recipes.py の最後で足す
LATE_GLASS_BASES = (
    ('コラプサー強化ガラス', 'collapsar_reinforced_glass', 'collapsar_reinforced_glass', 'Collapsar Reinforced Glass'),
)

# (形, 日本語, 英語, 作業台の形, 作業台で使う数, できる数)
SHAPES = (
    ('stairs', '階段', 'Stairs', ('B  ', 'BB ', 'BBB'), 6, 4),
    ('slab', 'ハーフブロック', 'Slab', ('BBB',), 3, 6),
    ('wall', '塀', 'Wall', ('BBB', 'BBB'), 6, 6),
)
# 透けるガラスは階段だけ（0.20.0 で足した。レシピは一覧の番号がずれないよう recipes.py の最後で glass_recipes を呼ぶ）
GLASS_BASES = (
    ('ホワイトガラスパネル', 'white_glass_panel', 'white_glass_panel', 'White Glass Panel'),
    ('黒色強化ガラス', 'black_reinforced_glass', 'black_reinforced_glass', 'Black Reinforced Glass'),
    # アンドロイドだけが通れるガラス（無地は、となりの同じガラスとつながって見える。Java の ConnectedGlassModel）
    ('アンドロイド透過ガラス', 'android_gate_glass', 'android_gate_glass', 'Android Gate Glass'),
    ('模様入りアンドロイド透過ガラス', 'android_gate_glass_patterned', 'android_gate_glass_patterned', 'Patterned Android Gate Glass'),
    # アンドロイドだけが通れないガラス（無地は、となりの同じガラスとつながって見える）
    ('アンドロイド遮断ガラス', 'android_barrier_glass', 'android_barrier_glass', 'Android Barrier Glass'),
    ('模様入りアンドロイド遮断ガラス', 'android_barrier_glass_patterned', 'android_barrier_glass_patterned', 'Patterned Android Barrier Glass'),
)
GLASS_SHAPES = tuple(s for s in SHAPES if s[0] == 'stairs')
# 0.21.0 ガラスのハーフブロック（模様のないガラス4種。レシピは recipes.py の最後で足す）
GLASS_SLAB_BASES = tuple(b for b in GLASS_BASES
                         if b[1] in ('white_glass_panel', 'black_reinforced_glass', 'android_gate_glass', 'android_barrier_glass'))
GLASS_SLAB_SHAPES = tuple(s for s in SHAPES if s[0] == 'slab')
# 0.23.0 のガラスの形（階段とハーフブロック）
LATE_GLASS_SHAPES = tuple(s for s in SHAPES if s[0] in ('stairs', 'slab'))
# 0.24.0 ガラスの塀（模様のないガラス5種。レシピは recipes.py の最後で足す）
GLASS_WALL_BASES = tuple(b for b in GLASS_BASES + LATE_GLASS_BASES
                         if b[1] in ('white_glass_panel', 'black_reinforced_glass', 'collapsar_reinforced_glass',
                                     'android_gate_glass', 'android_barrier_glass'))
GLASS_WALL_SHAPES = tuple(s for s in SHAPES if s[0] == 'wall')
# 石切台で元の建材1個からできる数
STONECUT = {'stairs': 1, 'slab': 2, 'wall': 1}

# 変種の ID → (元の ID, 形)
VARIANTS = {f'{prefix}_{shape}': (base_id, shape) for _, base_id, prefix, _ in BASES + LATE_BASES for shape, *_ in SHAPES}
VARIANTS.update({f'{prefix}_{shape}': (base_id, shape) for _, base_id, prefix, _ in GLASS_BASES for shape, *_ in GLASS_SHAPES})
VARIANTS.update({f'{prefix}_{shape}': (base_id, shape) for _, base_id, prefix, _ in GLASS_SLAB_BASES for shape, *_ in GLASS_SLAB_SHAPES})
VARIANTS.update({f'{prefix}_{shape}': (base_id, shape) for _, base_id, prefix, _ in LATE_GLASS_BASES for shape, *_ in LATE_GLASS_SHAPES})
VARIANTS.update({f'{prefix}_{shape}': (base_id, shape) for _, base_id, prefix, _ in GLASS_WALL_BASES for shape, *_ in GLASS_WALL_SHAPES})
# 半透明で描く変種（ガラス）
GLASS_VARIANTS = {v for v, (base, _) in VARIANTS.items() if base in {b for _, b, _, _ in GLASS_BASES + LATE_GLASS_BASES}}
# 遺構の建材（ニュートリノの探知で遺構と見なす）
RUIN_VARIANTS = {v for v, (base, _) in VARIANTS.items() if 'ruin' in base}
# 鉄以上のツルハシで掘る（元の建材と同じ）
IRON_VARIANTS = {v for v, (base, _) in VARIANTS.items() if base.startswith(('pristine_', 'lab_', 'black_', 'white_', 'android_'))}
# ダイヤ以上のツルハシで掘り、ウィザーとエンダードラゴンに壊されない変種（コラプサー強化パネル）
COLLAPSAR_VARIANTS = {v for v, (base, _) in VARIANTS.items() if base in ('collapsar_reinforced_panel', 'collapsar_reinforced_glass')}

IDS = {}
DESC = {}
for _ja, _base, _prefix, _en, _shapes in ([b + (SHAPES,) for b in BASES + LATE_BASES] + [b + (GLASS_SHAPES,) for b in GLASS_BASES]
                                         + [b + (GLASS_SLAB_SHAPES,) for b in GLASS_SLAB_BASES]
                                         + [b + (LATE_GLASS_SHAPES,) for b in LATE_GLASS_BASES]
                                         + [b + (GLASS_WALL_SHAPES,) for b in GLASS_WALL_BASES]):
    for _shape, _sja, _sen, *_ in _shapes:
        _name = f'{_ja}の{_sja}'
        IDS[_name] = (f'{_prefix}_{_shape}', f'{_en} {_sen}', 'variant')
        DESC[_name] = {
            'stairs': (f'{_ja}を階段の形にしたもの。', f'Stairs made from {_en}.'),
            'slab': (f'{_ja}を半分の高さにしたもの。2つ重ねると1ブロックになる。', f'A half-height {_en}. Two make a full block.'),
            'wall': (f'{_ja}の塀。柵のように隣とつながる。', f'A {_en} wall that connects like a fence.'),
        }[_shape]


def recipes(R, shaped, stage_of, bases=BASES, shapes=SHAPES):
    """作業台のレシピ（元の建材をバニラと同じ形に並べる）。stage_of(元の名前) で元の建材の段階を得る。"""
    for ja, _base, _prefix, _en in bases:
        for shape, sja, _sen, rows, count, out in shapes:
            name = f'{ja}の{sja}'
            R(name, stage_of(ja), '作業台', {ja: count}, out=out, cat='part')
            shaped[name] = (rows, {'B': ja})


def stonecutting(write_json, data):
    """石切台: 元の建材1個から、階段1・ハーフブロック2・塀1。"""
    for variant, (base, shape) in VARIANTS.items():
        write_json(data / 'recipe' / 'stonecutting' / f'{variant}.json', {
            'type': 'minecraft:stonecutting',
            'ingredient': {'item': f'{MODID}:{base}'},
            'result': {'id': f'{MODID}:{variant}', 'count': STONECUT[shape]},
        })


# 階段の上の段に入っている 1/8 の箱（東向き・下付きのバニラの形。(x, z) は 0 が西・北、1 が東・南）。下の段は4つとも入る
STAIR_TOPS = {
    'stairs': {(1, 0), (1, 1)},
    'inner_stairs': {(1, 0), (1, 1), (0, 1)},
    'outer_stairs': {(1, 1)},
}
# 面の向き → (隣の箱へのずれ, 面の名前)
_FACES = {'down': (0, -1, 0), 'up': (0, 1, 0), 'north': (0, 0, -1), 'south': (0, 0, 1), 'west': (-1, 0, 0), 'east': (1, 0, 0)}


def _face_uv(name, f, t):
    """面の位置どおりの UV（Minecraft の既定と同じ）。"""
    return {'down': [f[0], 16 - t[2], t[0], 16 - f[2]], 'up': [f[0], f[2], t[0], t[2]],
            'north': [16 - t[0], 16 - t[1], 16 - f[0], 16 - f[1]], 'south': [f[0], 16 - t[1], t[0], 16 - f[1]],
            'west': [f[2], 16 - t[1], t[2], 16 - f[1]], 'east': [16 - t[2], 16 - t[1], 16 - f[2], 16 - f[1]]}[name]


# ガラスの枠の描き方（元のガラスの絵と同じ色。tools/blocks_extra3.py の white_glass_panel・black_reinforced_glass）
GLASS_STYLE = {
    'white_glass_panel': {'fill': (236, 244, 250, 72), 'edge': (196, 202, 210, 255), 'light': (254, 254, 255, 230),
                          'dark': (218, 222, 228, 230), 'dot': (176, 184, 194, 255)},
    'collapsar_reinforced_glass': {'fill': (30, 24, 38, 128), 'edge': (8, 6, 10, 255), 'light': (62, 52, 72, 255),
                                   'dark': (62, 52, 72, 255), 'dot': (200, 116, 58, 255)},
    'black_reinforced_glass': {'fill': (22, 24, 32, 128), 'edge': (12, 12, 16, 255), 'light': (46, 48, 58, 255),
                               'dark': (46, 48, 58, 255), 'dot': (120, 124, 136, 255)},
    # 四芒星のガラス（0.23.0）: 一部が覆われた面の枠の絵だけに使う（階段・ハーフブロックはない）。色は元のガラスと同じ
    'white_star_glass_panel': {'fill': (236, 244, 250, 72), 'edge': (196, 202, 210, 255), 'light': (254, 254, 255, 230),
                               'dark': (218, 222, 228, 230), 'dot': (176, 184, 194, 255)},
    'black_star_glass': {'fill': (22, 24, 32, 128), 'edge': (12, 12, 16, 255), 'light': (46, 48, 58, 255),
                         'dark': (46, 48, 58, 255), 'dot': (120, 124, 136, 255)},
    'collapsar_star_glass': {'fill': (30, 24, 38, 128), 'edge': (8, 6, 10, 255), 'light': (62, 52, 72, 255),
                             'dark': (62, 52, 72, 255), 'dot': (200, 116, 58, 255)},
    # アンドロイド用のガラス: 中身（と模様）は元の絵のまま、縁は元の1ドットの縁（tools/androids.py）
    'android_gate_glass': {'android': 'android_gate_glass', 'patterned': False},
    'android_gate_glass_patterned': {'android': 'android_gate_glass', 'patterned': True},
    'android_barrier_glass': {'android': 'android_barrier_glass', 'patterned': False},
    'android_barrier_glass_patterned': {'android': 'android_barrier_glass', 'patterned': True},
}


# 白いパネル・黒色強化パネルの階段・ハーフブロックの面（0.23.0）。元の絵（tools/blocks_extra.py）と同じ色
PANEL_STYLE = {
    'white_panel': {'fill': (240, 242, 245, 255), 'edge': (196, 202, 210, 255), 'light': (254, 254, 255, 255),
                    'dark': (218, 222, 228, 255), 'dot': (176, 184, 194, 255)},
    'black_reinforced_panel': {'fill': (30, 32, 38, 255), 'edge': (12, 12, 16, 255), 'light': (64, 66, 76, 255),
                               'dark': (20, 20, 24, 255), 'dot': (120, 124, 136, 255), 'brace': (46, 48, 56, 255)},
    'collapsar_reinforced_panel': {'fill': (24, 20, 30, 255), 'edge': (8, 6, 10, 255), 'light': (70, 60, 82, 255),
                                   'dark': (14, 10, 18, 255), 'dot': (200, 116, 58, 255), 'brace': (42, 36, 52, 255)},
}
# 重ねハーフブロックの材料（Java の MixedPanelSlab.Panel と同じ順・名前）
PANEL_MATERIALS = (('white', 'white_panel'), ('black', 'black_reinforced_panel'), ('collapsar', 'collapsar_reinforced_panel'))
MIXED_PANEL_SLAB = 'mixed_panel_slab'


def panel_face_texture(mask, style):
    """パネルの見える面（mask: UV の画素の集まり）の形に沿って、元のパネルと同じ縁を描く。
    外周は1画素の縁、その内側は上・左が明るく下・右が暗い線。出っぱった角から3画素内に鋲。黒色強化パネルは、角から内へ補強の筋。
    外の画素は透明（面の外なので見えない）。"""
    from PIL import Image
    if len(mask) == 256:
        # 面いっぱいの面は、元のパネルの絵そのまま（黒色強化パネルの真ん中の四角も残す）
        import blocks_extra
        return blocks_extra.DECO_ART[[k for k, v in PANEL_STYLE.items() if v is style][0]]()
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()

    def inside(u, v):
        return (u, v) in mask

    for (u, v) in mask:
        px[u, v] = style['fill']
    corners = [(u, v, du, dv) for (u, v) in mask for du in (1, -1) for dv in (1, -1)
               if not inside(u - du, v) and not inside(u, v - dv)]           # 出っぱった角（その外へ向かう向きが -du, -dv）
    if 'brace' in style:
        for (u, v, du, dv) in corners:
            for k in range(2, 16):
                p = (u + k * du, v + k * dv)
                if not inside(*p) or not inside(p[0] + 2 * du, p[1] + 2 * dv):
                    break
                px[p] = style['brace']
    edge = {(u, v) for (u, v) in mask if not all(inside(u + du, v + dv) for du, dv in ((1, 0), (-1, 0), (0, 1), (0, -1)))}
    for (u, v) in mask:
        if (u, v) in edge:
            px[u, v] = style['edge']
        elif (u - 1, v) in edge or (u, v - 1) in edge:
            px[u, v] = style['light']
        elif (u + 1, v) in edge or (u, v + 1) in edge:
            px[u, v] = style['dark']
    rivets = []
    for (u, v, du, dv) in sorted(corners):
        p = (u + 3 * du, v + 3 * dv)
        # 狭い所（幅8画素）では両側の角の鋲がとなり合うので、1つにまとめる
        if inside(*p) and p not in edge and all(abs(p[0] - q[0]) + abs(p[1] - q[1]) > 2 for q in rivets):
            rivets.append(p)
    for p in rivets:
        px[p] = style['dot']
    return im


def android_face_texture(mask, style, beyond=frozenset()):
    """アンドロイド用のガラス: 元の中身（模様入りは模様も）を見える所だけ残し、その形の外周に元の1ドットの縁。
    beyond（描かないがガラスが続く画素）に接する所には縁を描かない。"""
    from PIL import Image
    import androids
    iid = style['android']
    frame, glow, fill = androids.GLASSES[iid]
    base = androids.glass_pattern(iid, frame, glow, fill, Image) if style['patterned'] else androids.glass_fill(fill, Image)
    src = base.load()
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()
    whole = set(mask) | set(beyond)
    for (u, v) in mask:
        edge = any((u + du, v + dv) not in whole for du, dv in ((1, 0), (-1, 0), (0, 1), (0, -1)))
        px[u, v] = androids.edge_color(frame, glow, u + v) if edge else src[u, v]
    return im


def _runs(mask):
    """各画素を通る、mask の中の横と縦の続きの長さのうち短い方。"""
    def run(u, v, du, dv):
        n = 1
        for sign in (1, -1):
            k = 1
            while (u + sign * k * du, v + sign * k * dv) in mask:
                n += 1
                k += 1
        return n

    return {(u, v): min(run(u, v, 1, 0), run(u, v, 0, 1)) for (u, v) in mask}


def glass_face_texture(mask, style, thin=0, beyond=frozenset(), lines=None):
    """見える面（mask: UV の画素の集まり）の形に沿って、元のガラスと同じ枠を描く。外の画素は透明（見えない）。
    thin を渡すと、横か縦の幅が thin 画素より狭い所（塀の柱の1画素の縁など）は、縁とガラスの地だけにする
    （内側の明暗の線と鋲を詰めると、細い帯が込み入って見えるため）。
    beyond は、描かないがガラスが続いている画素（UV の外でもよい）。そこに接する所には枠を描かない（塀の腕のつなぎ目など）。
    lines（画素 → 'light' か 'dark'）は、縁の内側の線の色で塗る（透ける地が、となりの黒い縁にじかに接しないように）。"""
    from PIL import Image
    if 'android' in style:
        return android_face_texture(mask, style, beyond)
    im = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    px = im.load()
    whole = set(mask) | set(beyond)

    def inside(u, v):
        return (u, v) in whole

    narrow = {p for p, r in _runs(whole).items() if r < thin and p in mask} if thin else set()
    edge = {(u, v) for (u, v) in whole if not all(inside(u + du, v + dv) for du, dv in ((1, 0), (-1, 0), (0, 1), (0, -1)))}
    for (u, v) in mask:
        if (u, v) in edge:
            px[u, v] = style['edge']
            continue
        px[u, v] = style['fill']
        if (u, v) in narrow:
            continue
        # 枠の内側の線: 外が上か左なら明るく、下か右なら暗く（元の絵の光の当たり方）
        if (u - 1, v) in edge or (u, v - 1) in edge:
            px[u, v] = style['light']
        elif (u + 1, v) in edge or (u, v + 1) in edge:
            px[u, v] = style['dark']
    for p, tone in (lines or {}).items():
        if p in mask and p not in edge:
            # その線が縁と交わる所（線の端）は鋲にする（ふつうの枠の角の鋲と同じ、縁の角から内へ1画素の所）
            touches = any((p[0] + du, p[1] + dv) in edge for du, dv in ((1, 0), (-1, 0), (0, 1), (0, -1)))
            px[p] = style['dot'] if touches else style[tone]
    # 角の鋲: 出っぱった角から内へ2画素の所
    for (u, v) in mask:
        if (u, v) in narrow:
            continue
        for du in (1, -1):
            for dv in (1, -1):
                if (inside(u - du, v) and not inside(u - 2 * du, v) and inside(u, v - dv) and not inside(u, v - 2 * dv)
                        and inside(u - du, v - dv) and not inside(u - 2 * du, v - 2 * dv)):
                    px[u, v] = style['dot']
    return im


def glass_join_textures(textures):
    """ガラスの階段に接するガラスの面のうち、階段に隠れずに見える所の枠の絵（Java の GlassJoinModel が貼る）。
    面を UV の4つの 1/4 に分け、見える 1/4 の組（bits: 1 左上・2 右上・4 左下・8 右下）ごとに <元のガラス>_join_<bits>.png。
    枠の内側は、階段・ハーフブロックの面と同じ地の色だけ（どの 1/4 も同じ見た目にするため、単体のときの補強の筋・四芒星は描かない）。"""
    quarters = {1: (0, 0), 2: (8, 0), 4: (0, 8), 8: (8, 8)}
    for base, style in GLASS_STYLE.items():
        for bits in range(1, 16):
            mask = {(u0 + du, v0 + dv) for bit, (u0, v0) in quarters.items() if bits & bit for du in range(8) for dv in range(8)}
            glass_face_texture(mask, style).save(textures / f'{base}_join_{bits}.png')


def glass_stairs_model(tex, tops, name=None, base=None, textures=None, cells=None, panel=False):
    """透けるガラスの階段: 形を 1/8 の箱に分け、箱どうしが接する内側の面は描かない。

    バニラの階段（下の板と上の段の2つの箱）のままだと、下の板の天面のうち上の段に隠れた所と、上の段の底面がガラス越しに見え、
    ブロックの途中に枠の線が出る。見える面ごとに、その形に沿って枠を描いた絵（textures の下に name_<向き><位置>.png）を作って貼り、
    踏み板・蹴上げ・側面の L 字のどれにも枠が回るようにする。絵は形と一緒に回す（状態の uvlock を使わない）。
    cells を渡すと、その 1/8 の箱の集まり（ハーフブロック）で作る。
    """
    if cells is None:
        cells = {(x, 0, z) for x in (0, 1) for z in (0, 1)} | {(x, 1, z) for x, z in tops}
    elements = []
    planes = {}                    # (向き, 面の位置) → UV の画素
    for (x, y, z) in sorted(cells):
        f, t = [x * 8, y * 8, z * 8], [x * 8 + 8, y * 8 + 8, z * 8 + 8]
        faces = {}
        for fname, (dx, dy, dz) in _FACES.items():
            n = (x + dx, y + dy, z + dz)
            if n in cells:
                continue                                   # 内側の面（となりの箱に隠れる）
            axis = 0 if dx else 1 if dy else 2
            at = (t if (dx + dy + dz) > 0 else f)[axis]
            key = f'{fname}{at}'
            uv = _face_uv(fname, f, t)
            planes.setdefault(key, set()).update((u, v) for u in range(uv[0], uv[2]) for v in range(uv[1], uv[3]))
            face = {'texture': f'#{key}', 'uv': uv}
            if not all(0 <= c <= 1 for c in n):
                face['cullface'] = fname                   # ブロックの外周の面
            faces[fname] = face
        elements.append({'from': f, 'to': t, 'faces': faces})
    tex_map = {'particle': tex}
    for key, mask in planes.items():
        tex_map[key] = f'{MODID}:block/{name}_{key}'
        if textures is not None:
            painter = panel_face_texture(mask, PANEL_STYLE[base]) if panel else glass_face_texture(mask, GLASS_STYLE[base])
            painter.save(textures / f'{name}_{key}.png')
    model = {'parent': 'minecraft:block/block', 'render_type': 'minecraft:translucent',
            'textures': tex_map, 'elements': elements,
            'display': {'gui': {'rotation': [30, 135, 0], 'translation': [0, 0, 0], 'scale': [0.625, 0.625, 0.625]},
                        'head': {'rotation': [0, -90, 0], 'translation': [0, 0, 0], 'scale': [1, 1, 1]},
                        'thirdperson_lefthand': {'rotation': [75, -135, 0], 'translation': [0, 2.5, 0],
                                                 'scale': [0.375, 0.375, 0.375]}}}
    if panel:
        del model['render_type']                           # パネルは不透明
    return model


# 白黒ガラスの重ねハーフブロック（0.21.0。状態 black_on_top は保存されているので変えない）と、
# コラプサー強化ガラスと白か黒のガラスの重ねハーフブロック（0.23.0。状態 collapsar_on_top・other）
MIXED_SLAB = 'mixed_glass_slab'
MIXED_COLLAPSAR_SLAB = 'mixed_collapsar_glass_slab'
GLASS_PAIR = ('white_glass_panel', 'black_reinforced_glass')
GLASS_OTHERS = (('white', 'white_glass_panel'), ('black', 'black_reinforced_glass'))
COLLAPSAR_GLASS = 'collapsar_reinforced_glass'
# ガラスとパネルの重ねハーフブロック（0.23.0。Java の MixedPanelGlassSlab。ガラスは MixedGlassSlab.Glass と同じ順・名前）
MIXED_PANEL_GLASS_SLAB = 'mixed_panel_glass_slab'
GLASS_MATERIALS = (('white', 'white_glass_panel'), ('black', 'black_reinforced_glass'), ('collapsar', COLLAPSAR_GLASS))


def mixed_slab_models(write_json, assets, block=MIXED_PANEL_SLAB, materials=PANEL_MATERIALS, translucent=False):
    """違う2つのガラス（またはパネル）のハーフブロックを上下に重ねた模型（下・上の材料の組ごと）。面の絵は各ハーフブロックと同じ。
    同じ材料どうしの状態は使わないが、元のブロックの模型を当てる。"""
    states = {}
    for lower_name, lower in materials:
        for upper_name, upper in materials:
            key = f'lower={lower_name},upper={upper_name}'
            if lower == upper:
                states[key] = {'model': f'{MODID}:block/{lower}'}
                continue
            name = f'{block}_{lower_name}_{upper_name}'
            states[key] = {'model': f'{MODID}:block/{name}'}
            textures = {'particle': f'{MODID}:block/{upper}'}
            elements = []
            for top, base in ((False, lower), (True, upper)):
                f, t = [0, 8 if top else 0, 0], [16, 16 if top else 8, 16]
                slab = base + ('_slab_top' if top else '_slab')
                faces = {}
                for face in _FACES:
                    if face == ('down' if top else 'up'):
                        continue
                    plane = 16 if face in ('south', 'east', 'up') else 0
                    tkey = ('upper_' if top else 'lower_') + face
                    textures[tkey] = f'{MODID}:block/{slab}_{face}{plane}'
                    faces[face] = {'texture': '#' + tkey, 'uv': _face_uv(face, f, t), 'cullface': face}
                elements.append({'from': f, 'to': t, 'faces': faces})
            model = {'parent': 'minecraft:block/block', 'textures': textures, 'elements': elements}
            if translucent:
                model['render_type'] = 'minecraft:translucent'
            write_json(assets / 'models' / 'block' / f'{name}.json', model)
    write_json(assets / 'blockstates' / f'{block}.json', {'variants': states})


def _stack_model(write_json, assets, name, lower, upper, translucent):
    """下 lower・上 upper のハーフブロックを重ねた模型。面の絵は各ハーフブロックと同じ。"""
    textures = {'particle': f'{MODID}:block/{upper}'}
    elements = []
    for top, base in ((False, lower), (True, upper)):
        f, t = [0, 8 if top else 0, 0], [16, 16 if top else 8, 16]
        slab = base + ('_slab_top' if top else '_slab')
        faces = {}
        for face in _FACES:
            if face == ('down' if top else 'up'):
                continue
            plane = 16 if face in ('south', 'east', 'up') else 0
            tkey = ('upper_' if top else 'lower_') + face
            textures[tkey] = f'{MODID}:block/{slab}_{face}{plane}'
            faces[face] = {'texture': '#' + tkey, 'uv': _face_uv(face, f, t), 'cullface': face}
        elements.append({'from': f, 'to': t, 'faces': faces})
    model = {'parent': 'minecraft:block/block'}
    if translucent:
        model['render_type'] = 'minecraft:translucent'
    model.update({'textures': textures, 'elements': elements})
    write_json(assets / 'models' / 'block' / f'{name}.json', model)


def mixed_glass_models(write_json, assets):
    """白黒ガラスの重ねハーフブロック（black_on_top）と、コラプサーガラスとの重ねハーフブロック（collapsar_on_top・other）。"""
    states = {}
    for black_on_top in (False, True):
        lower, upper = GLASS_PAIR if black_on_top else tuple(reversed(GLASS_PAIR))
        name = f'{MIXED_SLAB}_{"black" if black_on_top else "white"}_top'
        states[f'black_on_top={str(black_on_top).lower()}'] = {'model': f'{MODID}:block/{name}'}
        _stack_model(write_json, assets, name, lower, upper, True)
    write_json(assets / 'blockstates' / f'{MIXED_SLAB}.json', {'variants': states})
    states = {}
    for other_name, other in GLASS_OTHERS:
        for on_top in (False, True):
            lower, upper = (other, COLLAPSAR_GLASS) if on_top else (COLLAPSAR_GLASS, other)
            name = f'{MIXED_COLLAPSAR_SLAB}_{other_name}_{"collapsar" if on_top else other_name}_top'
            states[f'collapsar_on_top={str(on_top).lower()},other={other_name}'] = {'model': f'{MODID}:block/{name}'}
            _stack_model(write_json, assets, name, lower, upper, True)
    write_json(assets / 'blockstates' / f'{MIXED_COLLAPSAR_SLAB}.json', {'variants': states})


def _half_model(write_json, assets, name, base, top, inner, translucent):
    """ハーフブロック base の上（top）か下の半分だけの模型。面の絵はそのハーフブロックと同じ。
    inner なら、もう一方の半分に接する面も描く（cullface なし。透けるガラスの向こうに見えるパネルの面）。"""
    f, t = [0, 8 if top else 0, 0], [16, 16 if top else 8, 16]
    slab = base + ('_slab_top' if top else '_slab')
    textures = {'particle': f'{MODID}:block/{base}'}
    faces = {}
    for face in _FACES:
        inside = face == ('down' if top else 'up')
        if inside and not inner:
            continue
        if face == 'up':
            plane = 16 if top else 8
        elif face == 'down':
            plane = 8 if top else 0
        else:
            plane = 16 if face in ('south', 'east') else 0
        textures[face] = f'{MODID}:block/{slab}_{face}{plane}'
        entry = {'texture': '#' + face, 'uv': _face_uv(face, f, t)}
        if not inside:
            entry['cullface'] = face
        faces[face] = entry
    model = {'parent': 'minecraft:block/block'}
    if translucent:
        model['render_type'] = 'minecraft:translucent'
    model.update({'textures': textures, 'elements': [{'from': f, 'to': t, 'faces': faces}]})
    write_json(assets / 'models' / 'block' / f'{name}.json', model)


def mixed_panel_glass_models(write_json, assets):
    """ガラスとパネルの重ねハーフブロック（glass・panel・glass_on_top）。ガラスの半分（透ける描き方）とパネルの半分（不透明）の
    模型を multipart で重ねる（描き方が違うので1つの模型にできない）。ガラスの、パネルに接する面は描かない。
    パネルの、ガラスに接する面はガラス越しに見えるので描く。"""
    parts = []
    for top in (False, True):
        where = 'top' if top else 'bottom'
        for glass_name, glass in GLASS_MATERIALS:
            name = f'{MIXED_PANEL_GLASS_SLAB}_glass_{glass_name}_{where}'
            _half_model(write_json, assets, name, glass, top, False, True)
            parts.append({'when': {'glass': glass_name, 'glass_on_top': str(top).lower()}, 'apply': {'model': f'{MODID}:block/{name}'}})
        for panel_name, panel in PANEL_MATERIALS:
            name = f'{MIXED_PANEL_GLASS_SLAB}_panel_{panel_name}_{where}'
            _half_model(write_json, assets, name, panel, top, True, False)
            parts.append({'when': {'panel': panel_name, 'glass_on_top': str(not top).lower()}, 'apply': {'model': f'{MODID}:block/{name}'}})
    write_json(assets / 'blockstates' / f'{MIXED_PANEL_GLASS_SLAB}.json', {'multipart': parts})


def mixed_loot(write_json, data, block, materials):
    """重ねハーフブロック: 下と上のハーフブロックを1つずつ落とす（状態の lower・upper で選ぶ）。"""
    write_json(data / 'loot_table' / 'blocks' / f'{block}.json', {
        'type': 'minecraft:block',
        'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:alternatives', 'children': [
            {'type': 'minecraft:item', 'name': f'{MODID}:{base}_slab',
             'conditions': [{'condition': 'minecraft:block_state_property', 'block': f'{MODID}:{block}', 'properties': {layer: name}}],
             'functions': [{'function': 'minecraft:explosion_decay'}]} for name, base in materials]}]}
                  for layer in ('lower', 'upper')]})


def panel_join_textures(textures):
    """パネルの面のうち、となりのハーフブロック・階段に隠れずに見える所の縁の絵（Java の PanelJoinModel が貼る）。
    面を UV の4つの 1/4 に分け、見える 1/4 の組（bits: 1 左上・2 右上・4 左下・8 右下）ごとに <パネル>_join_<bits>.png。"""
    quarters = {1: (0, 0), 2: (8, 0), 4: (0, 8), 8: (8, 8)}
    for base, style in PANEL_STYLE.items():
        for bits in range(1, 16):
            mask = {(u0 + du, v0 + dv) for bit, (u0, v0) in quarters.items() if bits & bit for du in range(8) for dv in range(8)}
            panel_face_texture(mask, style).save(textures / f'{base}_join_{bits}.png')


def models(write_json, assets):
    """ブロックの状態・モデル・アイテムのモデル（バニラの階段・ハーフブロック・塀の形に、元の建材の絵を貼る）。"""
    bs, mb, mi = assets / 'blockstates', assets / 'models' / 'block', assets / 'models' / 'item'
    mixed_glass_models(write_json, assets)
    mixed_slab_models(write_json, assets, MIXED_PANEL_SLAB, PANEL_MATERIALS, translucent=False)
    mixed_panel_glass_models(write_json, assets)
    (assets / 'textures' / 'block').mkdir(parents=True, exist_ok=True)
    glass_join_textures(assets / 'textures' / 'block')     # ガラスの階段に接するガラスの面
    panel_join_textures(assets / 'textures' / 'block')     # ハーフブロック・階段に一部覆われたパネルの面
    for variant, (base, shape) in VARIANTS.items():
        tex = f'{MODID}:block/{base}'
        m = f'{MODID}:block/{variant}'
        if shape == 'stairs':
            for suffix, parent in (('', 'stairs'), ('_inner', 'inner_stairs'), ('_outer', 'outer_stairs')):
                if variant in GLASS_VARIANTS or base in PANEL_STYLE:
                    tb = assets / 'textures' / 'block'
                    tb.mkdir(parents=True, exist_ok=True)
                    model = glass_stairs_model(tex, STAIR_TOPS[parent], f'{variant}{suffix}', base, tb, panel=base in PANEL_STYLE)
                else:
                    model = {'parent': f'minecraft:block/{parent}', 'textures': {'bottom': tex, 'top': tex, 'side': tex}}
                write_json(mb / f'{variant}{suffix}.json', model)
            # ガラスは面ごとの枠の絵を形と一緒に回す（uvlock だと絵が世界に固定され、枠が形からずれる）
            write_json(bs / f'{variant}.json', {'variants': stairs_variants(m, uvlock=variant not in GLASS_VARIANTS and base not in PANEL_STYLE)})
            write_json(mi / f'{variant}.json', {'parent': m})
        elif shape == 'slab' and (variant in GLASS_VARIANTS or base in PANEL_STYLE):
            # ガラスのハーフブロック: 階段と同じく、見える面の形に沿った枠の絵。2つ重ねると元のガラス
            tb = assets / 'textures' / 'block'
            for suffix, y in (('', 0), ('_top', 1)):
                cells = {(x, y, z) for x in (0, 1) for z in (0, 1)}
                write_json(mb / f'{variant}{suffix}.json',
                           glass_stairs_model(tex, (), f'{variant}{suffix}', base, tb, cells, panel=base in PANEL_STYLE))
            write_json(bs / f'{variant}.json', {'variants': {
                'type=bottom': {'model': m}, 'type=top': {'model': f'{m}_top'}, 'type=double': {'model': f'{MODID}:block/{base}'}}})
            write_json(mi / f'{variant}.json', {'parent': m})
        elif shape == 'slab':
            write_json(mb / f'{variant}.json', {'parent': 'minecraft:block/slab', 'textures': {'bottom': tex, 'top': tex, 'side': tex}})
            write_json(mb / f'{variant}_top.json', {'parent': 'minecraft:block/slab_top',
                                                   'textures': {'bottom': tex, 'top': tex, 'side': tex}})
            write_json(bs / f'{variant}.json', {'variants': {
                'type=bottom': {'model': m}, 'type=top': {'model': f'{m}_top'}, 'type=double': {'model': f'{MODID}:block/{base}'}}})
            write_json(mi / f'{variant}.json', {'parent': m})
        elif variant in GLASS_VARIANTS:
            tb = assets / 'textures' / 'block'
            tb.mkdir(parents=True, exist_ok=True)
            glass_wall_models(write_json, mb, mi, bs, variant, base, tex, tb)
        else:
            for suffix, parent in (('_post', 'template_wall_post'), ('_side', 'template_wall_side'),
                                   ('_side_tall', 'template_wall_side_tall'), ('_inventory', 'wall_inventory')):
                write_json(mb / f'{variant}{suffix}.json', {'parent': f'minecraft:block/{parent}', 'textures': {'wall': tex}})
            write_json(bs / f'{variant}.json', {'multipart': wall_multipart(m)})
            write_json(mi / f'{variant}.json', {'parent': f'{m}_inventory'})


# ガラスの塀の形（バニラの塀と同じ。画素）。柱は 4〜12、腕は幅 5〜11・低い腕の高さ 14
WALL_POST = ([4, 0, 4], [12, 16, 12])
WALL_ARM_X = (5, 11)
WALL_LOW = 14


def _rect(uv):
    return {(u, v) for u in range(uv[0], uv[2]) for v in range(uv[1], uv[3])}


def _glass_model(tex, elements, tex_map):
    """ガラスの塀の部品の模型。バニラのガラス板と同じく、まわりのブロックで角を暗くしない（ambientocclusion なし。
    柱と腕はブロックの中にあるので、地面に埋めると全体が暗く見えるため）。"""
    tex_map = {'particle': tex, **tex_map}
    return {'parent': 'minecraft:block/block', 'ambientocclusion': False, 'render_type': 'minecraft:translucent',
            'textures': tex_map, 'elements': elements}


# 塀のすべての面を切る共通の格子（画素）。柱・腕・まっすぐ続く腕と、それを回した形の面の角がそろう（角がずれると、
# 面の継ぎ目に1画素に満たないすき間ができ、向こうの光が見える）
WALL_GRID = ((0, 4, 5, 8, 11, 12, 16), (0, WALL_LOW, 16), (0, 4, 5, 8, 11, 12, 16))
# 横か縦の幅がこれより狭い所は、縁とガラスの地だけ
WALL_THIN = 6
_DIRS = {'down': (1, -1), 'up': (1, 1), 'north': (2, -1), 'south': (2, 1), 'west': (0, -1), 'east': (0, 1)}


def _cells(f, t):
    """箱 f〜t を、共通の格子で切った区画。"""
    cuts = [[c for c in WALL_GRID[a] if f[a] <= c <= t[a]] for a in range(3)]
    return [((x0, y0, z0), (x1, y1, z1))
            for x0, x1 in zip(cuts[0], cuts[0][1:]) for y0, y1 in zip(cuts[1], cuts[1][1:]) for z0, z1 in zip(cuts[2], cuts[2][1:])]


def _neighbour(cell, fname):
    """区画の面 fname の向こうの区画（格子の上の、となりの1区画）。"""
    a, sign = _DIRS[fname]
    f, t = list(cell[0]), list(cell[1])
    grid = WALL_GRID[a]
    if sign > 0:
        k = grid.index(t[a])
        if k + 1 >= len(grid):
            return None
        f[a], t[a] = t[a], grid[k + 1]
    else:
        k = grid.index(f[a])
        if k == 0:
            return None
        f[a], t[a] = grid[k - 1], f[a]
    return tuple(f), tuple(t)


# 面の裏（同じ平面で向かいを向く面）の UV。表の面と同じ画素が、裏から見て同じ所に来るようにする
_BACK = {'north': ('south', lambda f, t: [16 - f[0], 16 - t[1], 16 - t[0], 16 - f[1]]),
         'south': ('north', lambda f, t: [t[0], 16 - t[1], f[0], 16 - f[1]]),
         'west': ('east', lambda f, t: [t[2], 16 - t[1], f[2], 16 - f[1]]),
         'east': ('west', lambda f, t: [16 - f[2], 16 - t[1], 16 - t[2], 16 - f[1]]),
         'up': ('down', lambda f, t: [f[0], t[2], t[0], f[2]]),
         'down': ('up', lambda f, t: [f[0], 16 - f[2], t[0], 16 - t[2]])}


def _wall_part(write_json, mb, name, base, tex, textures, own, others=(), faces=tuple(_DIRS), run=False, beyond=None, joints=(),
               cap=False, center=()):
    """塀の部品の模型。own の区画の面のうち、faces の向きで、となりに own・others の区画がない面だけを描く。
    面の絵は、同じ平面の面をまとめた形に沿った枠。
    run なら腕として、続く向き（z）の両端には枠を描かない（柱へのつなぎ目・となりの塀・向かいの腕へ続くので。ガラス板のように、
    上と下の縁だけが通る）。beyond（平面ごとの画素）にも枠を描かない（柱の面の、腕が付く所のまわり）。
    腕の端が joints（柱）の区画に接する所は、端の1画素を縁の内側の線の色で塗る（透ける地が柱の黒い角にじかに接しないように）。
    どの面にも裏の面を足し、ガラス越しに向こう側の面も見えるようにする（裏の面は表と同じ絵。外周の面なら、表と一緒に隠れる）。
    cap なら、ブロックの外周の端（z = 0。ほかの種類の塀・ブロックへつながる所）には枠を描く。
    center の区画の上下の面は、別の絵の四角い枠にする（柱のない十字の真ん中。z = 8 で向かいの半分へ続く）。"""
    filled = set(own) | set(others)
    center = set(center)

    def key(cell, fname, at):
        return f'{fname}{at}' + ('c' if cell in center and fname in ('up', 'down') else '')

    planes, draw = {}, []
    for cell in own:
        for fname in faces:
            n = _neighbour(cell, fname)
            if n in filled:
                continue
            draw.append((cell, fname))
    for cell, fname in draw:
        a, sign = _DIRS[fname]
        at = (cell[1] if sign > 0 else cell[0])[a]
        planes.setdefault(key(cell, fname, at), set()).update(_rect(_face_uv(fname, list(cell[0]), list(cell[1]))))
    open_ = {k: set(v) for k, v in (beyond or {}).items()}
    run_cells = set(own) if run is True else set(run or ())
    if run_cells:
        for cell, fname in draw:
            if fname in ('north', 'south') or cell not in run_cells or key(cell, fname, 0).endswith('c'):
                continue
            a, sign = _DIRS[fname]
            at = (cell[1] if sign > 0 else cell[0])[a]
            longer = [cell[0][0], cell[0][1], 0 if cap else -16], [cell[1][0], cell[1][1], 32]
            open_.setdefault(f'{fname}{at}', set()).update(_rect(_face_uv(fname, *longer)))
    # 十字の真ん中の四角: 向かいの半分（z = 8〜16 へ映した区画）へ続くので、そこには枠を描かない
    for cell, fname in draw:
        k = key(cell, fname, (cell[1] if _DIRS[fname][1] > 0 else cell[0])[_DIRS[fname][0]])
        if k.endswith('c'):
            mirror = [cell[0][0], cell[0][1], 16 - cell[1][2]], [cell[1][0], cell[1][1], 16 - cell[0][2]]
            open_.setdefault(k, set()).update(_rect(_face_uv(fname, *mirror)))
    # 柱へのつなぎ目: 腕の面の、柱に接する端の1画素（その向こうの柱の中の1画素が左か上なら明るい線、右か下なら暗い線）
    lines = {}
    for cell, fname in draw:
        if fname in ('north', 'south') or cell not in run_cells:
            continue
        a, sign = _DIRS[fname]
        at = (cell[1] if sign > 0 else cell[0])[a]
        for toward in ('north', 'south'):
            if _neighbour(cell, toward) not in set(joints):
                continue
            end = cell[0][2] if toward == 'north' else cell[1][2]
            step = -1 if toward == 'north' else 1
            mine = [cell[0][0], cell[0][1], min(end, end - step)], [cell[1][0], cell[1][1], max(end, end - step)]
            theirs = [cell[0][0], cell[0][1], min(end, end + step)], [cell[1][0], cell[1][1], max(end, end + step)]
            u0, v0, *_ = _face_uv(fname, *mine)
            u1, v1, *_ = _face_uv(fname, *theirs)
            tone = 'light' if (u1 < u0 or v1 < v0) else 'dark'
            for px_ in _rect(_face_uv(fname, *mine)):
                lines.setdefault(key(cell, fname, at), {})[px_] = tone
    elements, backs = {}, []
    for cell, fname in draw:
        a, sign = _DIRS[fname]
        at = (cell[1] if sign > 0 else cell[0])[a]
        face = {'texture': '#' + key(cell, fname, at), 'uv': _face_uv(fname, list(cell[0]), list(cell[1]))}
        if at in (0, 16):
            face['cullface'] = fname                       # ブロックの外周の面
        elements.setdefault(cell, {})[fname] = face
        # 裏の面: 同じ平面の薄い箱に、向かいを向けて貼る
        f, t = list(cell[0]), list(cell[1])
        f[a] = t[a] = at
        back_name, back_uv = _BACK[fname]
        back = {'texture': '#' + key(cell, fname, at), 'uv': back_uv(list(cell[0]), list(cell[1]))}
        if 'cullface' in face:
            back['cullface'] = fname
        backs.append({'from': f, 'to': t, 'faces': {back_name: back}})
    tex_map = {}
    for key, mask in planes.items():
        tex_map[key] = f'{MODID}:block/{name}_{key}'
        if textures is not None:
            glass_face_texture(mask, GLASS_STYLE[base], WALL_THIN, open_.get(key, set()) - mask,
                               lines.get(key)).save(textures / f'{name}_{key}.png')
    els = [{'from': list(c[0]), 'to': list(c[1]), 'faces': fs} for c, fs in sorted(elements.items())] + backs
    write_json(mb / f'{name}.json', _glass_model(tex, els, tex_map))


def glass_wall_models(write_json, mb, mi, bs, variant, base, tex, textures):
    """透けるガラスの塀（0.24.0）。形はバニラの塀と同じ（柱 4〜12、腕の幅 5〜11・低い腕の高さ 14）。
    柱と腕を重ねると、ガラス越しに柱の中の腕の面や、腕の中の柱の面が見えて線が出るので、重ならないように分ける。
    <ul>
    柱の上下の面（{variant}_post）と、向きごとの柱の側面（その向きの腕に合わせて、腕のない面・低い腕の所をあけた面・高い腕の所をあけた面）。
    柱があるときの腕は柱の手前まで（_arm・_arm_tall）。柱がないとき（まっすぐ続く塀）の腕はブロックの真ん中まで伸ばし（_span・_span_tall）、
    向かいの腕へ続く端には枠を描かない。
    </ul>
    どの面も共通の格子（{@link WALL_GRID}）の区画で切り、面の角をそろえる。細い所は縁とガラスの地だけ。
    北向きの形で作り、状態で回す（絵も形と一緒に回す）。"""
    (pf, pt), (ax0, ax1) = WALL_POST, WALL_ARM_X
    m = f'{MODID}:block/{variant}'
    post = _cells(pf, pt)
    arms = {'low': _cells([ax0, 0, 0], [ax1, WALL_LOW, pf[2]]), 'tall': _cells([ax0, 0, 0], [ax1, 16, pf[2]])}
    spans = {'low': _cells([ax0, 0, 0], [ax1, WALL_LOW, 8]), 'tall': _cells([ax0, 0, 0], [ax1, 16, 8])}
    across = {h: _cells([ax0, 0, 8], [ax1, top, 16]) for h, top in (('low', WALL_LOW), ('tall', 16))}
    _wall_part(write_json, mb, f'{variant}_post', base, tex, textures, post, faces=('up', 'down'))
    for kind in ('none', 'low', 'tall'):
        # 柱の面の、腕が付く所（腕の切り口）へはガラスが続くので、そのまわりに枠を描かない（柱の角と上の縁だけが残る）
        joint = {'north4': set().union(*[_rect(_face_uv('north', list(c[0]), list(c[1]))) for c in arms[kind]])} if kind in arms else None
        _wall_part(write_json, mb, f'{variant}_post_{kind}', base, tex, textures, post, arms.get(kind, ()), faces=('north',), beyond=joint)
    for kind, suffix in (('low', ''), ('tall', '_tall')):
        # _cap: ほかの種類の塀・ブロックへつながる腕（Java の client/GlassWallModel が隣を見て選ぶ）。その端に枠を描く
        for cap, end in ((False, ''), (True, '_cap')):
            _wall_part(write_json, mb, f'{variant}_arm{suffix}{end}', base, tex, textures, arms[kind], post, run=True, joints=post, cap=cap)
            _wall_part(write_json, mb, f'{variant}_span{suffix}{end}', base, tex, textures, spans[kind], across[kind], run=True, cap=cap)
    # 柱のない十字（4方向とも腕があり、柱が立たない）: まっすぐな腕を2本重ねると真ん中で面が重なってちらつくので、
    # 南北はまっすぐ通し（_xspan）、東西は南北の腕の脇で止める（_xbranch。つなぎ目はひと続きのガラス）。
    # 名前の高さは、自分の腕・交わる腕の順（Java の client/GlassWallModel が選ぶ）
    tops = {'low': WALL_LOW, 'tall': 16}
    for own_h, own_top in tops.items():
        for other_h, other_top in tops.items():
            branches = _cells([0, 0, 5], [ax0, other_top, 11]) + _cells([ax1, 0, 5], [16, other_top, 11])
            through = _cells([0, 0, 5], [16, other_top, 11])
            branch = _cells([ax0, 0, 0], [ax1, own_top, 5])
            middle = _cells([ax0, 0, 5], [ax1, own_top, 8])
            for cap, end in ((False, ''), (True, '_cap')):
                _wall_part(write_json, mb, f'{variant}_xspan_{own_h}_{other_h}{end}', base, tex, textures,
                           _cells([ax0, 0, 0], [ax1, own_top, 8]), _cells([ax0, 0, 8], [ax1, own_top, 16]) + branches, run=True, cap=cap,
                           joints=middle, center=middle)
                _wall_part(write_json, mb, f'{variant}_xbranch_{own_h}_{other_h}{end}', base, tex, textures,
                           branch, through, run=True, cap=cap, joints=through)
    parts = [{'when': {'up': 'true'}, 'apply': {'model': f'{m}_post'}}]
    for side, rot in (('north', 0), ('east', 90), ('south', 180), ('west', 270)):
        for height in ('none', 'low', 'tall'):
            apply = {'model': f'{m}_post_{height}'}
            if rot:
                apply['y'] = rot
            parts.append({'when': {'up': 'true', side: height}, 'apply': apply})
    # 腕（_arm・_span と、ほかの種類の塀へつながる端に枠を描く _cap）は状態の模型に入れず、描くときに隣を見て選んで足す
    # （Java の client/GlassWallModel。端の枠のための状態を増やさない）
    write_json(bs / f'{variant}.json', {'multipart': parts})
    # 持ったとき: 柱と、柱を貫く低い腕（バニラの wall_inventory と同じ形。柱に隠れる腕の面は描かない）
    inventory_arm = [c for c in _cells([ax0, 0, 0], [ax1, WALL_LOW, 16]) if not (pf[2] <= c[0][2] and c[1][2] <= pt[2])]
    _wall_part(write_json, mb, f'{variant}_inventory', base, tex, textures, post + inventory_arm, run=inventory_arm, joints=post)
    write_json(mi / f'{variant}.json', {'parent': f'{m}_inventory'})


def stairs_variants(m, uvlock=True):
    """バニラの階段と同じ向きと形の割り当て。"""
    y = {'east': 0, 'south': 90, 'west': 180, 'north': 270}
    out = {}
    for facing, base_y in y.items():
        for half in ('bottom', 'top'):
            for shape in ('straight', 'inner_left', 'inner_right', 'outer_left', 'outer_right'):
                model = m + ('_inner' if shape.startswith('inner') else '_outer' if shape.startswith('outer') else '')
                rot = base_y
                if half == 'bottom' and shape in ('inner_left', 'outer_left'):
                    rot -= 90
                if half == 'top' and shape in ('inner_right', 'outer_right'):
                    rot += 90
                entry = {'model': model}
                if half == 'top':
                    entry['x'] = 180
                rot %= 360
                if rot:
                    entry['y'] = rot
                if uvlock and (half == 'top' or rot):
                    entry['uvlock'] = True
                out[f'facing={facing},half={half},shape={shape}'] = entry
    return out


def wall_multipart(m):
    """バニラの塀と同じ、柱と4方向の低い・高い側面。"""
    parts = [{'when': {'up': 'true'}, 'apply': {'model': f'{m}_post'}}]
    for side, rot in (('north', 0), ('east', 90), ('south', 180), ('west', 270)):
        for height, suffix in (('low', '_side'), ('tall', '_side_tall')):
            apply = {'model': f'{m}{suffix}', 'uvlock': True}
            if rot:
                apply['y'] = rot
            parts.append({'when': {side: height}, 'apply': apply})
    return parts


def loot(write_json, data):
    """ハーフブロックは2つ重ねたものを壊すと2個（バニラと同じ）。階段・塀は1個。"""
    # 白黒ガラス: 白と黒を1つずつ。コラプサーガラスとの組: コラプサーと、もう一方（状態 other）を1つずつ
    write_json(data / 'loot_table' / 'blocks' / f'{MIXED_SLAB}.json', {
        'type': 'minecraft:block',
        'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': f'{MODID}:{base}_slab',
                                            'functions': [{'function': 'minecraft:explosion_decay'}]}]}
                  for base in GLASS_PAIR]})
    write_json(data / 'loot_table' / 'blocks' / f'{MIXED_COLLAPSAR_SLAB}.json', {
        'type': 'minecraft:block',
        'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:item', 'name': f'{MODID}:{COLLAPSAR_GLASS}_slab',
                                            'functions': [{'function': 'minecraft:explosion_decay'}]}]},
                  {'rolls': 1, 'entries': [{'type': 'minecraft:alternatives', 'children': [
                      {'type': 'minecraft:item', 'name': f'{MODID}:{base}_slab',
                       'conditions': [{'condition': 'minecraft:block_state_property', 'block': f'{MODID}:{MIXED_COLLAPSAR_SLAB}',
                                       'properties': {'other': name}}],
                       'functions': [{'function': 'minecraft:explosion_decay'}]} for name, base in GLASS_OTHERS]}]}]})
    mixed_loot(write_json, data, MIXED_PANEL_SLAB, PANEL_MATERIALS)
    # ガラスとパネルの重ねハーフブロック（0.23.0）: ガラス（状態 glass）とパネル（状態 panel）のハーフブロックを1つずつ
    write_json(data / 'loot_table' / 'blocks' / f'{MIXED_PANEL_GLASS_SLAB}.json', {
        'type': 'minecraft:block',
        'pools': [{'rolls': 1, 'entries': [{'type': 'minecraft:alternatives', 'children': [
            {'type': 'minecraft:item', 'name': f'{MODID}:{base}_slab',
             'conditions': [{'condition': 'minecraft:block_state_property', 'block': f'{MODID}:{MIXED_PANEL_GLASS_SLAB}',
                             'properties': {prop: name}}],
             'functions': [{'function': 'minecraft:explosion_decay'}]} for name, base in materials]}]}
                  for prop, materials in (('glass', GLASS_MATERIALS), ('panel', PANEL_MATERIALS))]})
    for variant, (_base, shape) in VARIANTS.items():
        entry = {'type': 'minecraft:item', 'name': f'{MODID}:{variant}'}
        if shape == 'slab':
            entry['functions'] = [{'function': 'minecraft:set_count', 'count': 2, 'add': False, 'conditions': [{
                'condition': 'minecraft:block_state_property', 'block': f'{MODID}:{variant}', 'properties': {'type': 'double'}}]},
                {'function': 'minecraft:explosion_decay'}]
        write_json(data / 'loot_table' / 'blocks' / f'{variant}.json', {
            'type': 'minecraft:block',
            'pools': [{'rolls': 1, 'entries': [entry]}
                      | ({} if shape == 'slab' else {'conditions': [{'condition': 'minecraft:survives_explosion'}]})],
        })


def tags(write_json, data):
    """バニラの階段・ハーフブロック・塀のタグ（ブロックとアイテム。他modや塀のつながりが見る）。"""
    for shape, tag in (('stairs', 'stairs'), ('slab', 'slabs'), ('wall', 'walls')):
        values = [f'{MODID}:{v}' for v, (_b, s) in VARIANTS.items() if s == shape]
        write_json(data.parent / 'minecraft' / 'tags' / 'block' / f'{tag}.json', {'replace': False, 'values': values})
        write_json(data.parent / 'minecraft' / 'tags' / 'item' / f'{tag}.json', {'replace': False, 'values': values})
