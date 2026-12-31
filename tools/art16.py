"""Singulo の標準テクスチャ（16×16）。

- 表面: のっぺりさせず、わずかな濃淡のむらと縁の陰、細かな擦れ（汚れではない使用感）を入れる。
- 線: 段階色の発光ラインは中央を横切らず、外装の縁に沿って内側を一周する。
- 段階: 1 銅の角金具、2 霜の角と二重の縁、3 菫色の点線の縁、4 金の縁と歯車の刻み、5 黒地に金の角金具と白い光の縁。
- 正面: 装置ごとの 8×8 の絵柄。段階3以上は稼働中に動く（縦に並べたコマ）。
"""
import math
import random
import zlib

from PIL import Image, ImageDraw


def stable_hash(text):
    """実行ごとに変わらないハッシュ（Python の hash() は起動ごとに変わり、絵が毎回変わってしまう）。"""
    return zlib.crc32(text.encode("utf-8"))


S = 16

TIERS = {
    1: dict(base=(232, 234, 236), dark=(170, 176, 184), trim=(190, 118, 66), glow=(110, 205, 238)),
    2: dict(base=(226, 236, 244), dark=(160, 178, 196), trim=(130, 150, 172), glow=(150, 232, 255)),
    3: dict(base=(232, 230, 244), dark=(176, 168, 204), trim=(98, 76, 152), glow=(190, 160, 255)),
    4: dict(base=(240, 235, 222), dark=(190, 176, 150), trim=(196, 154, 72), glow=(255, 190, 92)),
    5: dict(base=(44, 44, 54), dark=(18, 18, 24), trim=(220, 188, 108), glow=(250, 250, 255)),
}


def rgba(c, a=255):
    return tuple(int(v) for v in c[:3]) + (a,)


def mix(a, b, t):
    return tuple(int(a[i] + (b[i] - a[i]) * t) for i in range(3))


def lighten(c, t):
    return mix(c, (255, 255, 255), t)


def darken(c, t):
    return mix(c, (0, 0, 0), t)


def new(size=S, fill=(0, 0, 0, 0)):
    im = Image.new('RGBA', (size, size), fill)
    return im, ImageDraw.Draw(im)


def save(im, path):
    path.parent.mkdir(parents=True, exist_ok=True)
    im.save(path)


def weathered(base, seed, edge=True, strength=1.0):
    """わずかなむらと縁の陰、擦れのある面。"""
    rnd = random.Random(seed)
    im, d = new()
    for y in range(S):
        for x in range(S):
            n = (rnd.random() - 0.5) * 0.06 * strength
            # 大きなむら（ゆっくり変わる明るさ）
            n += 0.025 * strength * math.sin(x * 0.7 + seed) * math.cos(y * 0.5 + seed * 0.3)
            c = lighten(base, n) if n > 0 else darken(base, -n)
            if edge:
                e = min(x, y, S - 1 - x, S - 1 - y)
                if e == 0:
                    c = darken(c, 0.10)
                elif e == 1:
                    c = darken(c, 0.03)
            d.point((x, y), fill=rgba(c))
    # 細かな擦れ（明るい短い線）
    for _ in range(int(3 * strength)):
        x, y = rnd.randrange(2, S - 3), rnd.randrange(2, S - 2)
        c = im.getpixel((x, y))
        d.point((x, y), fill=rgba(lighten(c, 0.08)))
        d.point((x + 1, y), fill=rgba(lighten(c, 0.05)))
    return im


def grime(im, seed, drips=4, dirt=1.0, rust=0, mineral=0, rust_col=(150, 92, 54), only_opaque=True):
    """汚し: 上から垂れた雨だれの筋、裾にたまった汚れ、錆の点（下へ短く垂れる）、白い水垢の筋。
    半透明の所（ガラス）は触らない（only_opaque）。同じ seed なら同じ汚れになる。"""
    rnd = random.Random(seed * 7919 + 13)
    px = im.load()

    def shade(x, y, k, col=None):
        if not (0 <= x < S and 0 <= y < S):
            return
        r, g, b, a = px[x, y]
        if a == 0 or only_opaque and a < 200:
            return
        if col is None:
            c = darken((r, g, b), k) if k > 0 else lighten((r, g, b), -k)
        else:
            c = mix((r, g, b), col, k)
        px[x, y] = (c[0], c[1], c[2], a)

    # 裾の汚れ（下ほど濃く、むらがある）
    for y in range(S - 4, S):
        depth = (y - (S - 5)) / 4
        for x in range(S):
            shade(x, y, dirt * depth * (0.05 + 0.05 * rnd.random()))
    # 雨だれ: 上の方から下へ、だんだん薄くなる筋
    for _ in range(drips):
        x, y0 = rnd.randrange(1, S - 1), rnd.randrange(0, 7)
        length = rnd.randrange(4, 11)
        for k in range(length):
            shade(x, y0 + k, 0.16 * (1 - k / length) + 0.04)
    # 錆の点と、そこから垂れた錆
    for _ in range(rust):
        x, y = rnd.randrange(1, S - 1), rnd.randrange(1, S - 3)
        shade(x, y, 0.55, rust_col)
        for k in range(1, rnd.randrange(2, 5)):
            shade(x, y + k, 0.35 / k, rust_col)
    # 水垢: 白っぽい細い筋
    for _ in range(mineral):
        x, y0 = rnd.randrange(1, S - 1), rnd.randrange(2, 9)
        for k in range(rnd.randrange(2, 6)):
            shade(x, y0 + k, -0.10 * (1 - k / 6))
    return im


def edge_line(d, inset, color, gap=1, dotted=False):
    """縁に沿って内側を一周する線（角は gap だけ空ける）。"""
    a, b = inset, S - 1 - inset
    pts = []
    for i in range(a + gap, b - gap + 1):
        pts += [(i, a), (i, b), (a, i), (b, i)]
    for k, p in enumerate(pts):
        if dotted and (p[0] + p[1]) % 2:
            continue
        d.point(p, fill=color)


def casing(stage, face='side', seed=0):
    t = TIERS[stage]
    base, dark, trim, glow = t['base'], t['dark'], t['trim'], t['glow']
    im = weathered(base, seed=stage * 31 + seed + (0 if face == 'side' else 7 if face == 'top' else 13))
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, S - 1, S - 1], outline=rgba(dark))
    if face == 'bottom':
        for x, y in ((1, 1), (S - 2, 1), (1, S - 2), (S - 2, S - 2)):
            d.point((x, y), fill=rgba(darken(base, 0.35)))
        return im
    if face == 'top':
        # 排気の格子（縁と平行な細い溝）
        g = darken(base, 0.45) if stage < 5 else (14, 14, 20)
        for y in (5, 7, 9):
            d.line([(5, y), (10, y)], fill=rgba(g))
        d.rectangle([4, 4, 11, 11], outline=rgba(trim))
    if stage == 1:
        edge_line(d, 2, rgba(glow, 200), gap=2)
        for x, y in ((1, 1), (S - 3, 1), (1, S - 3), (S - 3, S - 3)):
            d.rectangle([x, y, x + 1, y + 1], fill=rgba(trim))
            d.point((x, y), fill=rgba(lighten(trim, 0.35)))
    elif stage == 2:
        edge_line(d, 2, rgba(glow, 210), gap=1)
        edge_line(d, 3, rgba(lighten(glow, 0.5), 110), gap=3)
        for x, y in ((1, 1), (S - 2, 1), (1, S - 2), (S - 2, S - 2)):
            d.point((x, y), fill=(255, 255, 255, 255))
    elif stage == 3:
        edge_line(d, 2, rgba(glow), gap=1, dotted=True)
        for x, y in ((1, 1), (S - 2, 1), (1, S - 2), (S - 2, S - 2)):
            d.point((x, y), fill=rgba(trim))
    elif stage == 4:
        edge_line(d, 1, rgba(trim), gap=0)
        edge_line(d, 3, rgba(glow, 190), gap=2)
        for x, y in ((7, 1), (8, 1), (7, S - 2), (8, S - 2), (1, 7), (1, 8), (S - 2, 7), (S - 2, 8)):
            d.point((x, y), fill=rgba(darken(trim, 0.25)))
    elif stage == 5:
        rnd = random.Random(seed + 5)
        for _ in range(4):
            d.point((rnd.randrange(3, S - 3), rnd.randrange(3, S - 3)), fill=(255, 255, 255, rnd.choice([110, 170, 230])))
        edge_line(d, 2, rgba(glow, 220), gap=2)
        for cx, cy, sx, sy in ((1, 1, 1, 1), (S - 2, 1, -1, 1), (1, S - 2, 1, -1), (S - 2, S - 2, -1, -1)):
            for i in range(3):
                d.point((cx + sx * i, cy), fill=rgba(trim))
                d.point((cx, cy + sy * i), fill=rgba(trim))
    return im


def machine_frame(stage):
    """装置の骨組み（台座・柱・縁）: 段階色の金属に、縁に沿った面取りの明暗と擦れ。"""
    t = TIERS[stage]
    base = mix(t['trim'], (120, 126, 136), 0.35) if stage != 5 else (34, 34, 42)
    im = weathered(base, seed=stage * 57, strength=1.5)
    d = ImageDraw.Draw(im)
    d.line([(0, 0), (S - 1, 0)], fill=rgba(lighten(base, 0.3)))
    d.line([(0, 0), (0, S - 1)], fill=rgba(lighten(base, 0.2)))
    d.line([(0, S - 1), (S - 1, S - 1)], fill=rgba(darken(base, 0.35)))
    d.line([(S - 1, 0), (S - 1, S - 1)], fill=rgba(darken(base, 0.3)))
    for x, y in ((3, 3), (S - 4, 3), (3, S - 4), (S - 4, S - 4)):
        d.point((x, y), fill=rgba(darken(base, 0.45)))
        d.point((x + 1, y + 1), fill=rgba(lighten(base, 0.25)))
    if stage == 5:
        d.line([(0, 0), (S - 1, 0)], fill=rgba(t['trim']))
    return im


def glass():
    """装置の窓ガラス。切り抜きで描く（半透明だと、描く順番によって奥の壁が消え、向こうの景色が透けて見えるため）。
    ガラス自体は透明で、映り込みの短い斜線だけを点で残す。"""
    im, d = new()
    for k in (-6, 3):
        for i in range(4):
            x, y = 9 + k + i, 3 + 3 - i + (0 if k < 0 else 5)
            if 0 <= x < S and 0 <= y < S:
                d.point((x, y), fill=(236, 246, 252, 255))
    d.point((12, 4), fill=(236, 246, 252, 255))
    return im


def inner():
    """窓の内側の壁（暗い金属）。"""
    im = weathered((50, 56, 66), seed=88, strength=1.4)
    d = ImageDraw.Draw(im)
    for y in range(1, S, 4):
        d.line([(0, y), (S - 1, y)], fill=(40, 44, 52, 255))
    return im


def weather_existing(im, seed=0, strength=0.07):
    """できあがった絵に、わずかな濃淡のむら・縁の陰・擦れを足す（透明な所は触らない）。"""
    rnd = random.Random(seed)
    px = im.load()
    w, h = im.size
    for y in range(h):
        for x in range(w):
            r, g, b, a = px[x, y]
            if a == 0:
                continue
            n = (rnd.random() - 0.5) * strength + 0.02 * math.sin(x * 0.8 + seed) * math.cos(y * 0.6)
            e = min(x, y, w - 1 - x, h - 1 - y)
            if e == 0:
                n -= 0.05
            c = lighten((r, g, b), n) if n > 0 else darken((r, g, b), -n)
            px[x, y] = rgba(c, a)
    for _ in range(3):
        x, y = rnd.randrange(1, w - 2), rnd.randrange(1, h - 1)
        r, g, b, a = px[x, y]
        if a > 0:
            px[x, y] = rgba(lighten((r, g, b), 0.08), a)
    return im


def accent(stage):
    """装置の出っ張り（煙突・アンテナなど）に使う、段階色の金属。"""
    t = TIERS[stage]
    im = weathered(darken(t['trim'], 0.05) if stage != 5 else (60, 60, 72), seed=stage * 101, strength=1.4)
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, S - 1, S - 1], outline=rgba(darken(t['trim'], 0.4)))
    edge_line(d, 2, rgba(t['glow'], 160), gap=3)
    return im


# ---------------------------------------------------------------- 8×8 の絵柄（# 色、+ 明るい、. 透明）

ICONS = {
    # メモリの改良（0.24.0）: 上向きの山形と、端子のついた小型クリスタルメモリ
    'lure': ["...++...", "..+##+..", "...##...", "+..##..+", ".+.##.+.", "...##...", "..####..", ".######."],
    'memory_up': ["...++...", "..+..+..", ".+....+.", "..####..", ".#+##+#.", ".######.", ".#.##.#.", "..#..#.."],
    'pendant': ["########", "..####..", "...##...", "..####..", ".######.", ".##++##.", "..####..", "........"],
    'lamina': ["########", "........", "+#+#+#+#", "........", "########", "........", "#+#+#+#+", "########"],
    'spool': ["#.....##", "##...###", ".+#..###", "..+#.###", "...+####", "..+#.###", ".+#..###", "##...###"],
    'jet': ["........", "...##...", "..#..#..", "+++..+++", "+++..+++", "..#..#..", "...##...", "........"],
    'flame': ["...#....", "..##....", "..###...", ".####+..", ".##++##.", "##+++##.", "##+++##.", ".######."],
    'press': ["########", "...##...", "...##...", "...##...", ".######.", "..####..", "........", "########"],
    'bubbles': ["....##..", "...#..#.", "#...##..", ".......#", "..##..#.", ".#..#...", "..##...#", "......#."],
    'screen': ["######..", "........", "####....", "........", "#####+..", "........", "###.....", "........"],
    'thermo': ["..##....", "..#+....", "..#+....", "..#+....", "..#+....", ".####...", ".####...", "..##...."],
    'arm': ["......##", ".....#+#", "....#...", "...#....", "..#.....", ".##.....", "####....", "####...."],
    'flask': ["..##....", "..##....", "..##....", ".#..#...", "#....#..", "#++++#..", "#++++#..", ".####..."],
    'fan': ["..#..#..", "...##...", "#..##..#", ".######.", ".######.", "#..##..#", "...##...", "..#..#.."],
    'dish': ["#......#", ".#....#.", "..####..", "...##...", "...##...", "...##...", "..####..", ".######."],
    'battery': ["..####..", ".######.", ".#....#.", ".#++++#.", ".#++++#.", ".#++++#.", ".#++++#.", ".######."],
    'anchor': ["...##...", "..####..", "...##...", "...##...", "#..##..#", "#..##..#", ".#.##.#.", "..####.."],
    'link': ["........", ".##..##.", "#..##..#", "#..++..#", "#..##..#", ".##..##.", "........", "........"],
    'beam': ["#......#", ".#....#.", "..#..#..", "...++...", "...++...", "..#..#..", ".#....#.", "#......#"],
    'atom': ["...##...", ".#.##.#.", "#..##..#", ".##++##.", ".##++##.", "#..##..#", ".#.##.#.", "...##..."],
    # 核融合: プラズマの輪（トカマク）と、まん中で光る火
    'fusion': ["..####..", ".#....#.", "#..++..#", "#.++++.#", "#.++++.#", "#..++..#", ".#....#.", "..####.."],
    'wave': ["........", "........", "#..#....", ".##.#..#", "....#.#.", ".....#..", "........", "........"],
    'shield': [".######.", "#++++++#", "#+####+#", "#+#..#+#", ".#+##+#.", "..#++#..", "...##...", "........"],
    'echo': ["#.#..#.#", "#.#..#.#", "..#..#..", "...++...", "...++...", "..#..#..", "#.#..#.#", "#.#..#.#"],
    'crystal': ["...##...", "..#+##..", ".#++###.", ".#+####.", ".#+####.", ".#+####.", "..####..", "...##..."],
    'probe': ["...##...", "..#++#..", "########", "..#..#..", "..#..#..", ".#....#.", "#......#", "........"],
    'sphere': ["#.####.#", ".#....#.", "#.####.#", "#.####.#", "#.####.#", "#.####.#", ".#....#.", "#.####.#"],
    'halo': ["........", ".######.", "#......#", "#..##..#", "#..##..#", "#......#", ".######.", "........"],
    'tank': ["..####..", ".#....#.", ".######.", ".#++++#.", ".#++++#.", ".#++++#.", ".######.", "..####.."],
    'dome': ["........", "..####..", ".#....#.", "#......#", "#......#", "########", "...##...", "...##..."],
    'cylinder': ["..####..", "..#+.#..", "..#.+#..", "..#+.#..", "..#.+#..", "..#+.#..", "..#.+#..", "..####.."],
    'swirl': ["..####..", ".#....#.", "#..##..#", "#.#..#.#", "#.#.##.#", "#..#...#", ".#....#.", "..####.."],
    'port': ["..####..", ".#....#.", "#..#...#", "#..##..#", "#..###.#", "#..##..#", ".#.#..#.", "..####.."],
    'snow': ["#..#..#.", ".#.#.#..", "..###...", "#######.", "..###...", ".#.#.#..", "#..#..#.", "........"],
    'ring': ["########", "#......#", "#.####.#", "#.#..#.#", "#.#..#.#", "#.####.#", "#......#", "########"],
    'inward': ["...#....", "...#....", "#..#..#.", ".#.#.#..", "...+....", ".#.#.#..", "#..#..#.", "...#...."],
    'mirrors': ["########", "........", "..+..+..", ".+..+...", "..+..+..", "........", "########", "........"],
    'piston': ["########", ".######.", "...##...", "..####..", "..#++#..", "..####..", "...##...", "########"],
    'blackhole': ["........", "..####..", "+######+", "++#..#++", "++#..#++", "+######+", "..####..", "........"],
    'star': ["...#....", ".#.#.#..", "..###...", "###+###.", "..###...", ".#.#.#..", "...#....", "........"],
    'generic': ["........", ".######.", ".#....#.", ".#.++.#.", ".#.++.#.", ".#....#.", ".######.", "........"],
}

MACHINE_ICONS = {
    'kiln': ('flame', (255, 150, 80)), 'compressor': ('press', None), 'electrolyzer': ('bubbles', (120, 200, 255)),
    'archive_terminal': ('screen', (140, 240, 220)), 'thermoelectric_generator': ('thermo', (255, 120, 90)),
    'precision_assembler': ('arm', None), 'catalytic_reactor': ('flask', (150, 255, 180)),
    'cryogenic_turbine': ('fan', None), 'cosmic_muon_collector': ('dish', None), 'smes_cell': ('battery', None),
    'muon_fusion_reactor': ('fusion', (200, 150, 255)),
    'hydrogen_fuel_cell': ('battery', (150, 220, 255)), 'peltier_cooler': ('snow', (170, 230, 255)),
    'worldline_anchor': ('anchor', None), 'entanglement_synthesizer': ('link', None), 'laser_cooler': ('beam', (255, 90, 120)),
    'quantum_heat_engine': ('atom', None), 'gravitational_wave_detector': ('wave', None), 'inertial_stabilizer': ('shield', None),
    'echo_resonator': ('echo', (120, 255, 220)), 'time_crystal_incubator': ('crystal', None), 'probe_station': ('probe', None),
    'smes_module': ('battery', None), 'singularity_encapsulator': ('sphere', None), 'halo_collector': ('halo', (200, 160, 255)),
    'gravitational_containment_tank': ('tank', (200, 160, 255)), 'advanced_worldline_anchor': ('anchor', None),
    'shield_tower_core': ('dome', (180, 230, 255)), 'tipler_core': ('cylinder', None), 'wormhole_generator_core': ('swirl', (200, 160, 255)),
    'wormhole_stabilizer': ('swirl', None), 'wormhole_mouth': ('blackhole', (200, 160, 255)), 'wormhole_port': ('port', (200, 160, 255)),
    'cooling_tower_controller': ('snow', None), 'accelerator_controller': ('ring', None),
    'degenerate_compactor_controller': ('inward', None), 'casimir_cavity_controller': ('mirrors', None),
    'degenerate_furnace_controller': ('piston', (255, 180, 90)), 'reactor_core_controller': ('blackhole', (255, 200, 140)),
    'creative_energy_source': ('star', (255, 120, 255)),
    'neutrino_observatory': ('dish', (190, 150, 255)),
    'deep_sea_collector': ('bubbles', (90, 150, 255)), 'void_collector': ('halo', (170, 120, 240)),
    'keraunos_tower': ('star', (150, 220, 255)),
    'jet_forge_core': ('jet', (176, 226, 255)),
    'suspension_reservoir': ('pendant', (150, 226, 240)), 'pasta_accumulator': ('lamina', (232, 90, 192)),
    'tidal_spindle': ('spool', (255, 235, 192)),
    'android_upgrade_bench': ('memory_up', (150, 230, 255)),
    'lure_beacon': ('lure', (255, 154, 80)),
}


def put_icon(d, kind, ox, oy, col, hi):
    for y, row in enumerate(ICONS.get(kind, ICONS['generic'])):
        for x, ch in enumerate(row):
            if ch == '#':
                d.point((ox + x, oy + y), fill=col)
            elif ch == '+':
                d.point((ox + x, oy + y), fill=hi)


def front_frame(iid, stage, on, frame=0, frames=1):
    """正面の1コマ。窓の中に絵柄。動く装置は明るさの波と走査線を重ねる。"""
    t = TIERS[stage]
    im = casing(stage, 'side', seed=stable_hash(iid) % 97)
    d = ImageDraw.Draw(im)
    # 窓（縁は段階の金属、ガラスは暗い）
    d.rectangle([3, 3, 12, 12], fill=rgba(t['trim']))
    glass = (16, 22, 30) if not on else (22, 32, 44)
    d.rectangle([4, 4, 11, 11], fill=rgba(glass))
    kind, color = MACHINE_ICONS.get(iid, ('generic', None))
    c = color or t['glow']
    if on:
        # 明るさの波は控えめに（強弱の差を小さく）
        pulse = 0.5 + 0.5 * math.sin(2 * math.pi * frame / max(1, frames)) if frames > 1 else 1.0
        col = rgba(mix(c, lighten(c, 0.35), 0.35 + pulse * 0.2))
        hi = rgba(lighten(c, 0.62 + 0.1 * pulse))
    else:
        col = rgba(mix(c, (30, 40, 50), 0.62))
        hi = rgba(mix(c, (30, 40, 50), 0.45))
    put_icon(d, kind, 4, 4, col, hi)
    if on and frames > 1:
        # 窓を上から下へ走る淡い走査線
        sy = 4 + frame * 8 // frames
        for x in range(4, 12):
            p = im.getpixel((x, sy))
            d.point((x, sy), fill=rgba(lighten(p, 0.08)))
    # 状態ランプ（窓の下、縁に沿った短い線）
    lamp = t['glow'] if on else mix(t['glow'], (40, 50, 60), 0.7)
    if on and frames > 1:
        lamp = lighten(lamp, 0.1 + 0.1 * math.sin(2 * math.pi * frame / frames))
    d.line([(6, 13), (9, 13)], fill=rgba(lamp))
    return im


# ---------------------------------------------------------------- クリエイティブ電源（無限の電力。星空と虹色の縁）

CREATIVE_FRAMES = 8


def creative_casing(frame=0, frames=CREATIVE_FRAMES):
    """クリエイティブ電源の外装: 深い宇宙の黒紫に、またたく星。縁は虹色にゆっくり移ろう。"""
    rnd = random.Random(77)
    im, d = new(fill=(18, 10, 32, 255))
    for y in range(S):
        for x in range(S):
            n = 0.5 + 0.5 * math.sin(x * 0.6 + y * 0.35) * math.cos(y * 0.5 - x * 0.2)
            d.point((x, y), fill=rgba(mix((14, 8, 28), (52, 22, 78), n * 0.7)))
    t = 2 * math.pi * frame / frames
    for k in range(14):
        x, y = rnd.randrange(2, S - 2), rnd.randrange(2, S - 2)
        ph = rnd.random() * 2 * math.pi
        b = 0.5 + 0.5 * math.sin(t + ph)
        d.point((x, y), fill=rgba(mix((120, 90, 170), (255, 255, 255), b)))
        if b > 0.8:
            for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                d.point((x + dx, y + dy), fill=rgba(mix((60, 40, 100), (220, 200, 255), b - 0.5)))
    # 虹色の縁（色相が縁に沿って流れる）
    import colorsys
    edge = [(x, 0) for x in range(S)] + [(S - 1, y) for y in range(1, S)] + \
           [(x, S - 1) for x in range(S - 2, -1, -1)] + [(0, y) for y in range(S - 2, 0, -1)]
    for i, (x, y) in enumerate(edge):
        h = (i / len(edge) + frame / frames) % 1.0
        r, g, b = colorsys.hsv_to_rgb(h, 0.55, 1.0)
        d.point((x, y), fill=(int(r * 255), int(g * 255), int(b * 255), 255))
    for x, y in ((1, 1), (S - 2, 1), (1, S - 2), (S - 2, S - 2)):
        d.point((x, y), fill=(255, 255, 255, 255))
    return im


def creative_casing_sheet():
    sheet = Image.new('RGBA', (S, S * CREATIVE_FRAMES), (0, 0, 0, 0))
    for f in range(CREATIVE_FRAMES):
        sheet.paste(creative_casing(f), (0, S * f))
    return sheet


def creative_front(on, frame=0, frames=CREATIVE_FRAMES):
    """クリエイティブ電源の正面: 星空の外装の中央に、脈打つ星（無限の電力のしるし）。"""
    im = creative_casing(frame, frames)
    d = ImageDraw.Draw(im)
    t = 2 * math.pi * frame / frames
    p = 0.5 + 0.5 * math.sin(t) if on else 0.0
    core = mix((255, 150, 255), (255, 255, 255), p)
    ray = mix((200, 90, 220), (255, 200, 255), p)
    r = 4 + (1 if p > 0.6 else 0)
    for k in range(1, r + 1):
        a = 1 - k / (r + 1)
        c = rgba(mix((40, 20, 60), ray, a))
        for dx, dy in ((k, 0), (-k, 0), (0, k), (0, -k)):
            d.point((7 + dx, 7 + dy), fill=c)
            d.point((8 + dx, 8 + dy), fill=c)
    for k in (1, 2):
        for x, y in ((7 - k, 7 - k), (8 + k, 7 - k), (7 - k, 8 + k), (8 + k, 8 + k)):
            d.point((x, y), fill=rgba(mix((60, 30, 90), ray, 0.7 - 0.25 * k)))
    d.rectangle([6, 6, 9, 9], fill=rgba(core))
    d.rectangle([7, 7, 8, 8], fill=(255, 255, 255, 255))
    return im


# ---------------------------------------------------------------- アンドロイドの装置（正面は顔の形のバイザー）

# どの装置も同じ顔（色だけ段階で変わる）
ANDROID_FACES = ('android_station', 'android_work_console', 'android_supply_port', 'android_delivery_port',
                 'android_recipe_rack', 'android_workbench', 'advanced_android_workbench', 'quantum_android_workbench')
# ドローン輸送の装置（同じバイザーに、橙の単眼。tools/drones.py）
DRONE_FACES = ('drone_station', 'drone_port', 'fluid_drone_port')
# 動いている間のまばたき: コマ0が開いた目、コマ1が閉じた目。ふだんは開けていて、ときどき1回か2回つぶる（time は tick）
ANDROID_BLINK = {'animation': {'interpolate': False, 'frames': [
    {'index': 0, 'time': 90}, {'index': 1, 'time': 3},
    {'index': 0, 'time': 55}, {'index': 1, 'time': 3}, {'index': 0, 'time': 4}, {'index': 1, 'time': 3},
    {'index': 0, 'time': 120}, {'index': 1, 'time': 3}]}}


def android_front(iid, stage, on, blink=False):
    """アンドロイドの装置の正面の1コマ: 四角いバイザーに、段階の色で光る顔。
    動いている間は、離れぎみの目（左上に光）とほっぺ、小さな笑った口（blink なら目をつぶった瞬間）。
    止まっている間は、目を閉じて眠っている。"""
    t = TIERS[stage]
    im = casing(stage, 'side', seed=stable_hash(iid) % 97)
    d = ImageDraw.Draw(im)
    # バイザー（縁は段階の金属）
    d.rectangle([2, 3, 13, 12], fill=rgba(t['trim']))
    glass = (22, 32, 44) if on else (16, 22, 30)
    d.rectangle([3, 4, 12, 11], fill=rgba(glass))
    c = t['glow']
    px = lambda x, y, col: d.point((x, y), fill=rgba(col))
    pink = (255, 135, 165)
    if not on:
        # 眠っている: 下へ弧を描く閉じた目、うっすらほっぺ、小さな口
        lid = mix(c, glass, 0.55)
        for x0 in (3, 9):
            px(x0, 6, lid)
            px(x0 + 1, 7, lid)
            px(x0 + 2, 7, lid)
            px(x0 + 3, 6, lid)
        for x in (3, 4, 11, 12):
            px(x, 8, mix(pink, glass, 0.75))
        px(7, 10, mix(c, glass, 0.7))
        px(8, 10, mix(c, glass, 0.7))
        return im
    lit = mix(c, lighten(c, 0.35), 0.55)
    # 目（2x2）: 左上に白い光。まばたきの瞬間は、下の段だけの横線
    for ex in (4, 10):
        if blink:
            px(ex, 7, lit)
            px(ex + 1, 7, lit)
        else:
            d.rectangle([ex, 6, ex + 1, 7], fill=rgba(lit))
            px(ex, 6, (255, 255, 255))
    # ほっぺ（目の下）
    for x in (3, 4, 11, 12):
        px(x, 8, mix(pink, glass, 0.3))
    # 小さな笑った口
    px(6, 9, lit)
    px(7, 10, lit)
    px(8, 10, lit)
    px(9, 9, lit)
    return im


def machine_front(iid, stage, on):
    """正面のテクスチャと、動く場合のコマ数を返す。段階3以上の稼働中は8コマ（アンドロイドの装置は、まばたきの2コマ）。"""
    if iid in ANDROID_FACES or iid in DRONE_FACES:
        import drones
        draw = drones.front if iid in DRONE_FACES else android_front
        frames = 2 if on else 1
        sheet = Image.new('RGBA', (S, S * frames), (0, 0, 0, 0))
        for f in range(frames):
            sheet.paste(draw(iid, stage, on, f == 1), (0, S * f))
        return sheet, frames
    import attire_tables
    if iid in attire_tables.TABLES:
        return attire_tables.face(iid, 'front'), 1
    frames = 8 if on and stage >= 3 or iid == 'creative_energy_source' else 1
    sheet = Image.new('RGBA', (S, S * frames), (0, 0, 0, 0))
    for f in range(frames):
        if iid == 'creative_energy_source':
            sheet.paste(creative_front(on, f, frames), (0, S * f))
        elif iid == 'degenerate_furnace_controller':
            sheet.paste(furnace_front(on, f, frames), (0, S * f))
        elif iid in CONTROLLER_FRONTS:
            sheet.paste(controller_front(iid, on, f, frames), (0, S * f))
        else:
            sheet.paste(front_frame(iid, stage, on, f, frames), (0, S * f))
    return sheet, frames


def boost_overlay(frames=16):
    """恩恵の模様: 縁から少し内側の1本の道を、やわらかい光がゆっくり巡る（動くテクスチャ）。
    縁そのものは光らせない。明るさの差は小さく、常にうっすら光っている道の上を、少しだけ明るい所が流れる。"""
    sheet = Image.new('RGBA', (S, S * frames), (0, 0, 0, 0))
    lane = [(x, 3) for x in range(3, S - 3)] + [(S - 4, y) for y in range(4, S - 3)] + \
           [(x, S - 4) for x in range(S - 5, 2, -1)] + [(3, y) for y in range(S - 5, 3, -1)]
    n = len(lane)
    for f in range(frames):
        im = Image.new('RGBA', (S, S), (0, 0, 0, 0))
        d = ImageDraw.Draw(im)
        for k, (x, y) in enumerate(lane):
            # 道に沿ったなだらかな明るさの波（2つの山）。最も暗い所でも 0.6、明るい所で 1.0
            phase = 2 * math.pi * (k / n * 2 - f / frames)
            w = 0.8 + 0.2 * math.cos(phase)
            d.point((x, y), fill=(int(150 + 60 * w), int(220 + 25 * w), 255, int(150 * w)))
        sheet.paste(im, (0, S * f))
    return sheet


# ---------------------------------------------------------------- 縮退熱炉（コントローラーと部品で同じ素材・配色）

FURNACE = dict(
    steel=(66, 64, 72),       # 外装板の黒鉄
    frame=(44, 42, 50),       # 枠の重い鋼材
    edge=(104, 100, 110),     # 面取りの明るい縁
    copper=(186, 112, 62),    # 磨いた銅の金具
    heat=(255, 138, 56),      # 熱の光
    hot=(255, 226, 176),      # 白熱
)


def _bevel(d, color, light, dark, inset=0):
    a, b = inset, S - 1 - inset
    d.line([(a, a), (b, a)], fill=rgba(light))
    d.line([(a, a), (a, b)], fill=rgba(light))
    d.line([(a, b), (b, b)], fill=rgba(dark))
    d.line([(b, a), (b, b)], fill=rgba(dark))


def furnace_shell(seed=40):
    """外装板: 黒鉄の板。面取りの縁と、四隅の銅の鋲。マルチブロック搬入出ポートと入れ替えられる板。"""
    f = FURNACE
    im = weathered(f['steel'], seed=seed, strength=1.2)
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, S - 1, S - 1], outline=rgba(darken(f['steel'], 0.45)))
    _bevel(d, f['steel'], lighten(f['steel'], 0.18), darken(f['steel'], 0.25), inset=1)
    # 板を留める細い溝
    d.line([(4, 7), (11, 7)], fill=rgba(darken(f['steel'], 0.3)))
    d.line([(4, 8), (11, 8)], fill=rgba(lighten(f['steel'], 0.08)))
    for x, y in ((3, 3), (S - 4, 3), (3, S - 4), (S - 4, S - 4)):
        d.point((x, y), fill=rgba(f['copper']))
        d.point((x + 1, y + 1), fill=rgba(darken(f['copper'], 0.4)))
    return im


def furnace_part(iid):
    f = FURNACE
    if iid == 'degenerate_furnace_shell':
        return furnace_shell()
    if iid == 'degenerate_furnace_frame':
        # 枠: 重い鋼材の梁。太い面取りと、銅のボルト
        im = weathered(f['frame'], seed=41, strength=1.4)
        d = ImageDraw.Draw(im)
        d.rectangle([0, 0, S - 1, S - 1], outline=rgba(darken(f['frame'], 0.5)))
        _bevel(d, f['frame'], f['edge'], darken(f['frame'], 0.35), inset=1)
        _bevel(d, f['frame'], lighten(f['frame'], 0.12), darken(f['frame'], 0.2), inset=2)
        d.rectangle([5, 5, 10, 10], outline=rgba(darken(f['frame'], 0.3)))
        d.rectangle([6, 6, 9, 9], fill=rgba(lighten(f['frame'], 0.06)))
        for x, y in ((3, 3), (S - 4, 3), (3, S - 4), (S - 4, S - 4)):
            d.point((x, y), fill=rgba(lighten(f['copper'], 0.15)))
        return im
    if iid == 'degenerate_furnace_piston':
        # 圧縮ピストン: 外から見える丸い頭。銅の輪の奥に、押しつぶす熱がわずかに見える
        im = furnace_shell(seed=42)
        d = ImageDraw.Draw(im)
        d.ellipse([2, 2, 13, 13], fill=rgba(f['frame']), outline=rgba(f['copper']))
        d.ellipse([4, 4, 11, 11], fill=rgba(lighten(f['frame'], 0.15)), outline=rgba(darken(f['copper'], 0.3)))
        d.ellipse([6, 6, 9, 9], fill=rgba(darken(f['heat'], 0.25)))
        d.point((7, 7), fill=rgba(f['heat']))
        d.point((8, 8), fill=rgba(darken(f['heat'], 0.1)))
        for x, y in ((7, 3), (7, 12), (3, 7), (12, 7)):
            d.point((x, y), fill=rgba(f['edge']))
        return im
    if iid == 'degenerate_furnace_fin':
        # 放熱フィン: 縦に並ぶ薄い板。すき間の奥がうっすら赤い
        im = weathered(f['steel'], seed=43)
        d = ImageDraw.Draw(im)
        for x in range(1, S - 1):
            if x % 3 == 1:
                d.line([(x, 2), (x, S - 3)], fill=rgba(lighten(f['steel'], 0.22)))
            elif x % 3 == 2:
                d.line([(x, 2), (x, S - 3)], fill=rgba(darken(f['steel'], 0.15)))
            else:
                for y in range(2, S - 2):
                    k = (y - 2) / (S - 5)
                    d.point((x, y), fill=rgba(mix((26, 22, 26), (120, 52, 30), k * 0.8)))
        d.rectangle([0, 0, S - 1, 1], fill=rgba(f['frame']))
        d.rectangle([0, S - 2, S - 1, S - 1], fill=rgba(f['frame']))
        d.line([(0, 1), (S - 1, 1)], fill=rgba(darken(f['copper'], 0.2)))
        d.line([(0, S - 2), (S - 1, S - 2)], fill=rgba(darken(f['copper'], 0.2)))
        return im
    if iid == 'degenerate_furnace_tube':
        # 熱交換管: 銅の管が3本。継ぎ目の帯
        im, d = new(fill=rgba((30, 28, 32)))
        for x0 in (1, 6, 11):
            for x in range(x0, x0 + 4):
                k = (x - x0) / 3
                c = mix(lighten(f['copper'], 0.3), darken(f['copper'], 0.45), k)
                d.line([(x, 0), (x, S - 1)], fill=rgba(c))
            for y in (3, 12):
                d.line([(x0, y), (x0 + 3, y)], fill=rgba(f['frame']))
        d.rectangle([0, 0, S - 1, S - 1], outline=rgba(darken(f['frame'], 0.4)))
        return im
    if iid == 'degenerate_furnace_window':
        # 観察窓: 琥珀色の耐熱ガラス（半透明）。鋼の縁と銅の留め具
        im, d = new(fill=(255, 176, 96, 64))
        d.rectangle([0, 0, S - 1, S - 1], outline=rgba(f['frame']))
        d.rectangle([1, 1, S - 2, S - 2], outline=rgba(darken(f['copper'], 0.15)))
        for x, y in ((1, 1), (S - 2, 1), (1, S - 2), (S - 2, S - 2)):
            d.point((x, y), fill=rgba(lighten(f['copper'], 0.2)))
        for i in range(4, 9):
            d.point((i, i - 1), fill=(255, 240, 220, 120))
        d.point((10, 4), fill=(255, 240, 220, 90))
        return im
    return None


def furnace_front(on, frame=0, frames=1):
    """縮退熱炉コントローラーの正面: 外装板と同じ黒鉄の板に、炉の中をのぞく窓と熱の計器。稼働中は炎がゆらぐ。"""
    f = FURNACE
    im = furnace_shell(seed=44)
    d = ImageDraw.Draw(im)
    # 窓の枠（銅）と、奥の炉
    d.rectangle([3, 3, 12, 10], fill=rgba(f['frame']), outline=rgba(f['copper']))
    t = 2 * math.pi * frame / max(1, frames)
    for y in range(4, 10):
        for x in range(4, 12):
            if not on:
                c = (30, 24, 26) if (x + y) % 5 else (40, 30, 30)
            else:
                # 下ほど熱い。ゆっくりした揺らぎ（強弱は控えめ）
                k = (y - 4) / 5
                w = 0.5 + 0.5 * math.sin(t + x * 0.9 + y * 0.4)
                h = min(1.0, 0.35 + 0.55 * k + 0.12 * w)
                c = mix(darken(f['heat'], 0.55), f['hot'], max(0.0, h - 0.45) * 1.6) if h > 0.45 else mix((60, 26, 18), darken(f['heat'], 0.55), h / 0.45)
            d.point((x, y), fill=rgba(c))
    # 押しつぶす2本のピストン（窓の上下から中心へ）
    d.line([(7, 4), (7, 5)], fill=rgba(f['edge']))
    d.line([(8, 4), (8, 5)], fill=rgba(f['edge']))
    d.line([(7, 8), (7, 9)], fill=rgba(f['edge']))
    d.line([(8, 8), (8, 9)], fill=rgba(f['edge']))
    # 熱の計器（窓の下の横棒）
    d.rectangle([3, 12, 12, 13], fill=rgba(darken(f['frame'], 0.3)))
    if on:
        n = 7 + int(round(1.5 + 1.5 * math.sin(t)))
        for x in range(4, 4 + n):
            k = (x - 4) / 9
            d.point((x, 12), fill=rgba(mix(f['heat'], f['hot'], k)))
            d.point((x, 13), fill=rgba(darken(mix(f['heat'], f['hot'], k), 0.25)))
    else:
        d.point((4, 12), fill=rgba(darken(f['heat'], 0.5)))
    return im



# ---------------------------------------------------------------- マルチブロックの素材（コントローラーと部品で同じ素材・配色）

MATERIALS = {
    # 降着ジェット鍛造炉: 黒に近い砲金と、青白いジェットの光（tools/jet_forge_assets.py）
    'jet': __import__('jet_forge_assets').JET,
    # 宇宙現象を封じ込める設備: 紫がかった黒鋼と、淡いシアンの重力の光（tools/cosmic_assets.py）
    'cosmic': __import__('cosmic_assets').COSMIC,
    # 冷却塔: 白いコンクリートと鋼、氷の青
    'tower': dict(plate=(198, 210, 220), frame=(118, 128, 140), edge=(236, 241, 246), trim=(96, 150, 190), glow=(150, 232, 255),
                  hot=(232, 250, 255), dark=(40, 56, 72)),
    # 縮退圧縮炉: 青黒い鋼と、縮退物質の紫
    'compactor': dict(plate=(78, 80, 96), frame=(50, 50, 64), edge=(120, 120, 142), trim=(150, 110, 220), glow=(200, 160, 255),
                      hot=(240, 228, 255), dark=(24, 22, 34)),
    # C空洞: 白い実験容器と、真空のシアン
    'cavity': dict(plate=(216, 222, 232), frame=(146, 156, 172), edge=(244, 247, 251), trim=(86, 168, 208), glow=(140, 230, 255),
                   hot=(230, 252, 255), dark=(30, 44, 58)),
    # シールド発生塔: 紺の石と白い装甲、金の縁
    'shield': dict(plate=(206, 212, 226), frame=(54, 58, 80), edge=(236, 240, 250), trim=(220, 188, 108), glow=(170, 220, 255),
                   hot=(242, 250, 255), dark=(26, 30, 46)),
    # Tシリンダー: 黒と金、時間結晶の紫
    'tipler': dict(plate=(46, 46, 58), frame=(28, 28, 36), edge=(92, 90, 106), trim=(220, 188, 108), glow=(200, 160, 255),
                   hot=(250, 240, 255), dark=(14, 14, 20)),
    # ワームホール生成器: 深い紫の殻と、マゼンタの場
    'wormhole': dict(plate=(48, 36, 66), frame=(26, 20, 38), edge=(100, 80, 128), trim=(176, 112, 232), glow=(214, 144, 255),
                     hot=(250, 232, 255), dark=(12, 8, 20)),
}


def mat_plate(m, seed, rivets=True, seam=True):
    """外装板: 素材の板。面取りの縁と、四隅の鋲。"""
    base = m['plate']
    im = weathered(base, seed=seed, strength=1.1)
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, S - 1, S - 1], outline=rgba(darken(base, 0.4)))
    _bevel(d, base, lighten(base, 0.18), darken(base, 0.22), inset=1)
    if seam:
        d.line([(4, 7), (11, 7)], fill=rgba(darken(base, 0.2)))
        d.line([(4, 8), (11, 8)], fill=rgba(lighten(base, 0.08)))
    if rivets:
        for x, y in ((3, 3), (S - 4, 3), (3, S - 4), (S - 4, S - 4)):
            d.point((x, y), fill=rgba(m['trim']))
            d.point((x + 1, y + 1), fill=rgba(darken(m['trim'], 0.4)))
    return im


def mat_frame(m, seed):
    """枠: 重い鋼材の梁。太い面取りと、縁取りの色のボルト。"""
    base = m['frame']
    im = weathered(base, seed=seed, strength=1.3)
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, S - 1, S - 1], outline=rgba(darken(base, 0.5)))
    _bevel(d, base, m['edge'], darken(base, 0.35), inset=1)
    _bevel(d, base, lighten(base, 0.12), darken(base, 0.2), inset=2)
    d.rectangle([5, 5, 10, 10], outline=rgba(darken(base, 0.3)))
    d.rectangle([6, 6, 9, 9], fill=rgba(lighten(base, 0.06)))
    for x, y in ((3, 3), (S - 4, 3), (3, S - 4), (S - 4, S - 4)):
        d.point((x, y), fill=rgba(lighten(m['trim'], 0.1)))
    return im


def mat_window(m, tint, alpha=64):
    """観察窓: 色つきの半透明ガラス。枠と留め具。"""
    im, d = new(fill=tint + (alpha,))
    d.rectangle([0, 0, S - 1, S - 1], outline=rgba(m['frame']))
    d.rectangle([1, 1, S - 2, S - 2], outline=rgba(darken(m['trim'], 0.1)))
    for x, y in ((1, 1), (S - 2, 1), (1, S - 2), (S - 2, S - 2)):
        d.point((x, y), fill=rgba(lighten(m['trim'], 0.2)))
    for i in range(4, 9):
        d.point((i, i - 1), fill=(255, 255, 255, 110))
    d.point((10, 4), fill=(255, 255, 255, 80))
    return im


def mat_coil(m, seed, vertical=False):
    """コイル: 枠の中に巻いた線。中心に光る芯。"""
    im = weathered(m['dark'], seed=seed, strength=0.8)
    d = ImageDraw.Draw(im)
    for k in range(2, S - 2):
        c = lighten(m['trim'], 0.25) if k % 2 == 0 else darken(m['trim'], 0.35)
        if vertical:
            d.line([(k, 2), (k, S - 3)], fill=rgba(c))
        else:
            d.line([(2, k), (S - 3, k)], fill=rgba(c))
    if vertical:
        d.line([(2, 7), (S - 3, 7)], fill=rgba(m['glow']))
        d.line([(2, 8), (S - 3, 8)], fill=rgba(lighten(m['glow'], 0.4)))
    else:
        d.line([(7, 2), (7, S - 3)], fill=rgba(m['glow']))
        d.line([(8, 2), (8, S - 3)], fill=rgba(lighten(m['glow'], 0.4)))
    d.rectangle([0, 0, S - 1, S - 1], outline=rgba(m['frame']))
    d.rectangle([1, 1, S - 2, S - 2], outline=rgba(darken(m['frame'], 0.3)))
    return im


# 冷却塔の部品の汚し: (雨だれ, 裾の汚れ, 錆, 水垢)。屋外に立つ濡れた塔なので、筋と水垢が多い
TOWER_GRIME = {
    'cooling_tower_base': (5, 1.6, 1, 3),
    'cooling_tower_casing': (5, 1.2, 2, 2),
    'cooling_tower_glass': (3, 1.0, 1, 1),
    'cooling_tower_coolant_band': (3, 1.0, 1, 4),
    'cooling_tower_rim': (4, 1.0, 2, 2),
    'cooling_tower_grate': (2, 0.6, 4, 0),
}


def multiblock_part(iid):
    """縮退熱炉以外のマルチブロックの部品。対応しないものは None。冷却塔の部品には汚しを入れる。"""
    im = _multiblock_part(iid)
    if im is not None and iid in TOWER_GRIME:
        drips, dirt, rust, mineral = TOWER_GRIME[iid]
        grime(im, seed=sum(map(ord, iid)), drips=drips, dirt=dirt, rust=rust, mineral=mineral)
    return im


def _multiblock_part(iid):
    if iid.startswith('jet_forge_'):
        import jet_forge_assets
        return jet_forge_assets.part(iid)
    import cosmic_assets
    if iid in cosmic_assets.PARTS:
        return cosmic_assets.part(iid)
    T, C, V, SH, TI, W = (MATERIALS[k] for k in ('tower', 'compactor', 'cavity', 'shield', 'tipler', 'wormhole'))
    # ---- 冷却塔
    if iid == 'cooling_tower_base':
        im = weathered((148, 152, 158), seed=50, strength=1.4)
        d = ImageDraw.Draw(im)
        for y in (4, 9, 14):
            d.line([(0, y), (S - 1, y)], fill=(118, 122, 128, 255))
        for y0, xs in ((0, (5, 12)), (5, (2, 9)), (10, (6, 13))):
            for x in xs:
                d.line([(x, y0), (x, y0 + 3)], fill=(118, 122, 128, 255))
        d.rectangle([0, 0, S - 1, S - 1], outline=(96, 100, 106, 255))
        return im
    if iid == 'cooling_tower_casing':
        im = mat_plate(T, 51, seam=False)
        d = ImageDraw.Draw(im)
        for x in (5, 10):
            d.line([(x, 2), (x, S - 3)], fill=rgba(darken(T['plate'], 0.1)))
            d.line([(x + 1, 2), (x + 1, S - 3)], fill=rgba(lighten(T['plate'], 0.1)))
        return im
    if iid == 'cooling_tower_glass':
        return mat_window(T, (180, 228, 250), 60)
    if iid == 'cooling_tower_coolant_band':
        im = weathered(T['frame'], seed=52)
        d = ImageDraw.Draw(im)
        for y0 in (3, 9):
            d.rectangle([0, y0, S - 1, y0 + 3], fill=rgba(darken(T['trim'], 0.2)))
            d.line([(0, y0 + 1), (S - 1, y0 + 1)], fill=rgba(T['glow']))
            d.line([(0, y0), (S - 1, y0)], fill=rgba(lighten(T['glow'], 0.6)))
            for x in range(1, S, 5):
                d.line([(x, y0), (x, y0 + 3)], fill=rgba(T['frame']))
        d.rectangle([0, 0, S - 1, S - 1], outline=rgba(darken(T['frame'], 0.3)))
        return im
    if iid == 'cooling_tower_rim':
        im = mat_frame(T, 53)
        d = ImageDraw.Draw(im)
        d.line([(1, 2), (S - 2, 2)], fill=rgba(T['edge']))
        d.line([(1, 3), (S - 2, 3)], fill=rgba(T['trim']))
        return im
    if iid == 'cooling_tower_grate':
        im, d = new()
        for k in range(0, S, 4):
            d.line([(k, 0), (k, S - 1)], fill=rgba(T['frame']))
            d.line([(0, k), (S - 1, k)], fill=rgba(T['frame']))
            d.line([(k + 1, 0), (k + 1, S - 1)], fill=rgba(darken(T['frame'], 0.3)))
        d.rectangle([0, 0, S - 1, S - 1], outline=rgba(darken(T['frame'], 0.3)))
        return im
    # ---- 縮退圧縮炉
    if iid == 'degenerate_compactor_plate':
        return mat_plate(C, 54)
    if iid == 'degenerate_compactor_frame':
        return mat_frame(C, 55)
    if iid == 'degenerate_compactor_ram':
        im = mat_plate(C, 56, rivets=False, seam=False)
        d = ImageDraw.Draw(im)
        d.rectangle([2, 2, 13, 13], fill=rgba(C['frame']), outline=rgba(C['trim']))
        # 注意の破線: 枠の内側（3〜12）に左右対称に収める（つなげて引くと枠の外へはみ出る）
        for x0, x1 in ((3, 5), (7, 8), (10, 12)):
            d.line([(x0, 3), (x1, 3)], fill=rgba((230, 200, 80)))
            d.line([(x0, 12), (x1, 12)], fill=rgba((230, 200, 80)))
        d.rectangle([5, 5, 10, 10], fill=rgba(lighten(C['frame'], 0.2)), outline=rgba(C['edge']))
        d.rectangle([7, 7, 8, 8], fill=rgba(C['glow']))
        return im
    if iid == 'degenerate_compactor_anvil':
        im = weathered(C['dark'], seed=57, strength=1.2)
        d = ImageDraw.Draw(im)
        d.rectangle([0, 0, S - 1, S - 1], outline=rgba(C['frame']))
        d.rectangle([2, 2, 13, 13], fill=rgba(darken(C['plate'], 0.3)), outline=rgba(C['edge']))
        d.line([(3, 3), (12, 12)], fill=rgba(darken(C['trim'], 0.3)))
        d.line([(12, 3), (3, 12)], fill=rgba(darken(C['trim'], 0.3)))
        d.rectangle([6, 6, 9, 9], fill=rgba(darken(C['glow'], 0.4)))
        return im
    if iid == 'degenerate_compactor_vent':
        im = mat_plate(C, 58, rivets=False, seam=False)
        d = ImageDraw.Draw(im)
        for y in range(3, 13, 3):
            d.rectangle([2, y, 13, y + 1], fill=rgba(C['dark']))
            d.line([(2, y), (13, y)], fill=rgba(darken(C['trim'], 0.5)))
        return im
    if iid == 'degenerate_compactor_window':
        return mat_window(C, (190, 150, 255), 60)
    # ---- C空洞
    if iid == 'casimir_cavity_wall':
        im = mat_plate(V, 59, seam=False)
        d = ImageDraw.Draw(im)
        d.line([(3, 12), (12, 12)], fill=rgba(V['trim']))
        return im
    if iid == 'casimir_cavity_frame':
        return mat_frame(V, 60)
    if iid == 'casimir_cavity_pump':
        im = mat_frame(V, 61)
        d = ImageDraw.Draw(im)
        d.ellipse([2, 2, 13, 13], fill=rgba(V['dark']), outline=rgba(V['edge']))
        d.line([(7, 3), (8, 12)], fill=rgba(V['glow']))
        d.line([(3, 8), (12, 7)], fill=rgba(V['glow']))
        d.point((7, 7), fill=rgba(V['hot']))
        d.point((8, 8), fill=rgba(V['hot']))
        return im
    if iid == 'casimir_cavity_shield':
        return mat_coil(V, 62, vertical=True)
    if iid == 'casimir_cavity_window':
        return mat_window(V, (170, 236, 255), 56)
    # ---- シールド発生塔
    if iid == 'shield_tower_plinth':
        im = weathered(SH['frame'], seed=63, strength=1.3)
        d = ImageDraw.Draw(im)
        d.rectangle([0, 0, S - 1, S - 1], outline=rgba(darken(SH['frame'], 0.4)))
        _bevel(d, SH['frame'], lighten(SH['frame'], 0.25), darken(SH['frame'], 0.3), inset=1)
        d.line([(2, 12), (13, 12)], fill=rgba(SH['trim']))
        d.line([(2, 3), (13, 3)], fill=rgba(darken(SH['trim'], 0.3)))
        return im
    if iid == 'shield_tower_coil':
        return mat_coil(SH, 64)
    if iid == 'shield_tower_body':
        im = mat_plate(SH, 65, rivets=True, seam=False)
        d = ImageDraw.Draw(im)
        d.line([(7, 2), (7, S - 3)], fill=rgba(darken(SH['plate'], 0.15)))
        d.line([(8, 2), (8, S - 3)], fill=rgba(lighten(SH['plate'], 0.1)))
        return im
    if iid == 'shield_tower_waveguide':
        im, d = new(fill=(170, 220, 255, 56))
        d.rectangle([0, 0, S - 1, S - 1], outline=rgba(SH['trim']))
        for x in (4, 11):
            d.line([(x, 1), (x, S - 2)], fill=(220, 240, 255, 120))
        d.line([(7, 1), (7, S - 2)], fill=(255, 255, 255, 90))
        return im
    if iid == 'shield_tower_crown':
        im = weathered(darken(SH['trim'], 0.15), seed=66, strength=1.0)
        d = ImageDraw.Draw(im)
        d.rectangle([0, 0, S - 1, S - 1], outline=rgba(darken(SH['trim'], 0.5)))
        d.polygon([(8, 2), (13, 8), (8, 13), (3, 8)], fill=rgba(SH['edge']), outline=rgba(lighten(SH['trim'], 0.3)))
        d.polygon([(8, 5), (10, 8), (8, 10), (6, 8)], fill=rgba(SH['glow']))
        return im
    # ---- Tシリンダー
    if iid == 'tipler_housing':
        return mat_plate(TI, 67)
    if iid == 'tipler_frame':
        return mat_frame(TI, 68)
    if iid == 'tipler_bearing':
        im = mat_plate(TI, 69, rivets=False, seam=False)
        d = ImageDraw.Draw(im)
        d.ellipse([2, 2, 13, 13], outline=rgba(TI['trim']))
        d.ellipse([4, 4, 11, 11], fill=rgba(TI['frame']), outline=rgba(darken(TI['trim'], 0.3)))
        d.ellipse([6, 6, 9, 9], fill=rgba(TI['edge']))
        for x, y in ((7, 3), (7, 12), (3, 7), (12, 7)):
            d.point((x, y), fill=rgba(lighten(TI['trim'], 0.3)))
        return im
    if iid == 'tipler_window':
        return mat_window(TI, (200, 170, 255), 52)
    if iid == 'tipler_holder':
        im = mat_plate(TI, 70, rivets=False, seam=False)
        d = ImageDraw.Draw(im)
        d.rectangle([4, 2, 11, 13], fill=rgba(TI['dark']), outline=rgba(TI['trim']))
        d.polygon([(8, 3), (10, 7), (8, 12), (6, 7)], fill=rgba(TI['glow']))
        d.line([(8, 4), (8, 10)], fill=rgba(TI['hot']))
        return im
    # ---- ワームホール生成器
    # ---- Pリアクターの追加部品（炉殻と同じ黒い素材）
    if iid == 'reactor_stabilizer':
        im = weathered((26, 26, 34), seed=74, strength=1.4)
        d = ImageDraw.Draw(im)
        d.rectangle([0, 0, S - 1, S - 1], outline=(236, 238, 240, 255))
        d.ellipse([2, 2, 13, 13], outline=(220, 188, 108, 255))
        d.ellipse([4, 4, 11, 11], outline=(150, 120, 70, 255))
        d.ellipse([6, 6, 9, 9], fill=(150, 232, 255, 255))
        for x, y in ((7, 1), (1, 7), (14, 8), (8, 14)):
            d.point((x, y), fill=(220, 188, 108, 255))
        return im
    if iid == 'reactor_mass_alarm':
        return alarm_texture(False)
    if iid == 'wormhole_generator_shell':
        im = mat_plate(W, 71, seam=False)
        d = ImageDraw.Draw(im)
        d.arc([2, 2, 13, 13], 200, 340, fill=rgba(darken(W['trim'], 0.25)))
        return im
    if iid == 'wormhole_generator_coil':
        return mat_coil(W, 72)
    if iid == 'wormhole_generator_focuser':
        im = mat_plate(W, 73, rivets=False, seam=False)
        d = ImageDraw.Draw(im)
        d.ellipse([1, 1, 14, 14], fill=rgba(W['dark']), outline=rgba(W['trim']))
        d.ellipse([4, 4, 11, 11], outline=rgba(W['glow']))
        d.ellipse([6, 6, 9, 9], fill=rgba(W['hot']))
        return im
    if iid == 'wormhole_generator_window':
        return mat_window(W, (200, 150, 255), 56)
    if iid == 'wormhole_generator_port':
        # 外殻と同じ板に、受電口（白い矢印）と搬出口（赤紫の矢印）
        im = mat_plate(W, 74, seam=False)
        d = ImageDraw.Draw(im)
        d.rectangle([3, 3, 12, 12], fill=rgba(W['dark']), outline=rgba(W['trim']))
        w, o = (230, 234, 238, 255), rgba(W['glow'])
        d.line([(4, 6), (8, 6)], fill=w)
        d.point([(7, 5), (7, 7), (6, 4), (6, 8)], fill=w)
        d.line([(7, 9), (11, 9)], fill=o)
        d.point([(8, 8), (8, 10), (9, 7), (9, 11)], fill=o)
        for x, y in ((3, 3), (12, 3), (3, 12), (12, 12)):
            d.point((x, y), fill=rgba(W['hot']))
        return im
    return None


def alarm_texture(on):
    """炉心質量警報器: 黒い炉殻に、赤いランプと警告の縞。"""
    im = weathered((26, 26, 34), seed=75, strength=1.3)
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, S - 1, S - 1], outline=(236, 238, 240, 255))
    for k in range(0, S, 4):
        d.line([(k, 1), (k + 2, 1)], fill=(230, 190, 60, 255))
        d.line([(k + 2, S - 2), (k + 4, S - 2)], fill=(230, 190, 60, 255))
    lamp = (255, 70, 60) if on else (110, 30, 30)
    d.ellipse([4, 4, 11, 11], fill=rgba(darken(lamp, 0.3)), outline=(160, 160, 170, 255))
    d.ellipse([5, 5, 10, 10], fill=rgba(lamp))
    d.point((6, 6), fill=rgba(lighten(lamp, 0.6)))
    return im


# コントローラーの正面: (外装の部品, 素材, 絵柄)
CONTROLLER_FRONTS = {
    'cooling_tower_controller': ('cooling_tower_casing', 'tower', 'snow'),
    'degenerate_compactor_controller': ('degenerate_compactor_plate', 'compactor', 'inward'),
    'casimir_cavity_controller': ('casimir_cavity_wall', 'cavity', 'mirrors'),
    'shield_tower_core': ('shield_tower_plinth', 'shield', 'dome'),
    'tipler_core': ('tipler_housing', 'tipler', 'cylinder'),
    'wormhole_generator_core': ('wormhole_generator_shell', 'wormhole', 'swirl'),
    'jet_forge_core': ('jet_forge_foundation', 'jet', 'jet'),
    'suspension_reservoir': ('cosmic_frame', 'cosmic', 'pendant'),
    'pasta_accumulator': ('cosmic_frame', 'cosmic', 'lamina'),
    'tidal_spindle': ('cosmic_frame', 'cosmic', 'spool'),
}


def controller_front(iid, on, frame=0, frames=1):
    """マルチブロックのコントローラーの正面: 部品と同じ外装の板に、操作盤の画面と計器。"""
    skin, mat, icon = CONTROLLER_FRONTS[iid]
    m = MATERIALS[mat]
    im = multiblock_part(skin)
    d = ImageDraw.Draw(im)
    # 画面の縁（凹みのまわりの1ドット。面の上）と、凹みの中の画面（絵の 4〜11。shapes.py の SCREEN と同じ所）
    d.rectangle([3, 3, 12, 12], outline=rgba(m['trim']))
    for x, y in ((3, 3), (12, 3), (3, 12), (12, 12)):
        d.point((x, y), fill=rgba(darken(m['trim'], 0.3)))
    d.rectangle([4, 4, 11, 11], fill=rgba(m['dark']))
    t = 2 * math.pi * frame / max(1, frames)
    if on:
        pulse = 0.5 + 0.5 * math.sin(t)
        col = rgba(mix(m['glow'], lighten(m['glow'], 0.3), 0.35 + 0.2 * pulse))
        hi = rgba(lighten(m['glow'], 0.62 + 0.1 * pulse))
    else:
        col = rgba(mix(m['glow'], m['dark'], 0.65))
        hi = rgba(mix(m['glow'], m['dark'], 0.45))
    # 8×8 の絵柄の中央 8×6 を画面の上に、いちばん下の行を計器にする
    rows = ICONS.get(icon, ICONS['generic'])[1:7]
    for y, row in enumerate(rows):
        for x, ch in enumerate(row):
            if ch == '#':
                d.point((4 + x, 4 + y), fill=col)
            elif ch == '+':
                d.point((4 + x, 4 + y), fill=hi)
    if on:
        n = 5 + int(round(1.5 + 1.5 * math.sin(t)))
        for x in range(4, 4 + n):
            d.point((x, 11), fill=rgba(mix(m['glow'], m['hot'], (x - 4) / 7)))
    else:
        d.point((4, 11), fill=rgba(darken(m['glow'], 0.5)))
    # 画面の下の面に、状態の小さなランプ2つ
    lamp = m['glow'] if on else mix(m['glow'], m['dark'], 0.7)
    d.point((10, 14), fill=rgba(lamp))
    d.point((12, 14), fill=rgba(darken(lamp, 0.3)))
    return im


# ---------------------------------------------------------------- マルチブロック搬入出ポート（どの機械にも置くので、落ち着いた中間の色）

def multiblock_port():
    im = weathered((84, 88, 96), seed=45, strength=1.1)
    d = ImageDraw.Draw(im)
    d.rectangle([0, 0, S - 1, S - 1], outline=(40, 42, 48, 255))
    _bevel(d, (84, 88, 96), (128, 132, 140), (56, 58, 66), inset=1)
    d.rectangle([3, 3, 12, 12], fill=(26, 28, 34, 255), outline=(150, 156, 166, 255))
    # 入る矢印（白、右向き）と出る矢印（琥珀、左向き）
    w, o = (230, 234, 238, 255), (255, 196, 110, 255)
    d.line([(4, 6), (8, 6)], fill=w)
    d.point([(7, 5), (7, 7), (6, 4), (6, 8)], fill=w)
    d.line([(7, 9), (11, 9)], fill=o)
    d.point([(8, 8), (8, 10), (9, 7), (9, 11)], fill=o)
    for x, y in ((3, 3), (12, 3), (3, 12), (12, 12)):
        d.point((x, y), fill=(200, 206, 214, 255))
    return im


# ---------------------------------------------------------------- 部品・ブロック

def part_texture(iid):
    fp = furnace_part(iid)
    if fp is None:
        fp = multiblock_part(iid)
    if fp is not None:
        return fp
    if iid == 'multiblock_port':
        return multiblock_port()
    if iid == 'cooling_tower_heat_exchange_core':
        im = weathered((128, 82, 54), seed=11)
        d = ImageDraw.Draw(im)
        for x in range(1, S - 1, 2):
            d.line([(x, 1), (x, S - 2)], fill=(214, 144, 92, 255))
        d.line([(0, 7), (S - 1, 7)], fill=(150, 230, 255, 255))
        d.line([(0, 8), (S - 1, 8)], fill=(110, 200, 240, 255))
        # 汚し: 濡れた銅の緑青と、垂れた筋
        return grime(im, seed=11, drips=4, dirt=1.2, rust=3, mineral=1, rust_col=(92, 160, 128))
    if iid == 'accelerator_tube':
        im = weathered((206, 212, 220), seed=12)
        d = ImageDraw.Draw(im)
        d.rectangle([0, 5, S - 1, 10], fill=(160, 205, 230, 255))
        d.line([(0, 7), (S - 1, 7)], fill=(255, 255, 255, 255))
        d.line([(0, 8), (S - 1, 8)], fill=(150, 232, 255, 255))
        for x in (1, S - 2):
            d.line([(x, 0), (x, S - 1)], fill=(156, 166, 178, 255))
        return im
    if iid == 'accelerator_focusing_magnet':
        im = weathered((200, 206, 214), seed=13)
        d = ImageDraw.Draw(im)
        d.rectangle([2, 2, 6, S - 3], fill=(206, 72, 72, 255))
        d.rectangle([9, 2, S - 3, S - 3], fill=(72, 110, 206, 255))
        d.line([(7, 1), (8, S - 2)], fill=(255, 255, 255, 255))
        return im
    if iid == 'casimir_cavity_mirror_plate':
        im, d = new()
        for y in range(S):
            for x in range(S):
                t = ((x + y) % 16) / 16
                d.point((x, y), fill=rgba(mix((200, 214, 230), (252, 253, 255), abs(0.5 - t) * 2)))
        d.rectangle([0, 0, S - 1, S - 1], outline=(140, 150, 164, 255))
        d.line([(3, 11), (11, 3)], fill=(255, 255, 255, 255))
        return im
    if iid == 'degenerate_furnace_piston':
        im = weathered((76, 78, 90), seed=15)
        d = ImageDraw.Draw(im)
        d.rectangle([3, 3, 12, 12], fill=(150, 156, 164, 255), outline=(220, 224, 230, 255))
        d.rectangle([6, 6, 9, 9], fill=(255, 170, 80, 255))
        return im
    if iid == 'reactor_shell':
        im = weathered((26, 26, 34), seed=16, strength=1.5)
        d = ImageDraw.Draw(im)
        for y in (0, 5, 10, 15):
            for x in range(0 if y % 10 == 0 else 2, S, 5):
                d.line([(x, y), (x + 2, y)], fill=(66, 68, 86, 255))
        edge_line(d, 0, (236, 238, 240, 255), gap=0)
        return im
    if iid == 'reactor_gyro_drive':
        im = weathered((32, 32, 42), seed=17)
        d = ImageDraw.Draw(im)
        d.rectangle([0, 0, S - 1, S - 1], outline=(236, 238, 240, 255))
        d.ellipse([2, 2, 13, 13], outline=(220, 188, 108, 255))
        d.ellipse([2, 5, 13, 10], outline=(255, 255, 255, 255))
        d.ellipse([5, 2, 10, 13], outline=(150, 232, 255, 255))
        d.point((7, 7), fill=(255, 255, 255, 255))
        d.point((8, 8), fill=(255, 255, 255, 255))
        return im
    if iid == 'reactor_extraction_port':
        im = weathered((32, 32, 42), seed=18)
        d = ImageDraw.Draw(im)
        d.rectangle([0, 0, S - 1, S - 1], outline=(236, 238, 240, 255))
        d.rectangle([4, 4, 11, 11], fill=(12, 12, 18, 255), outline=(220, 188, 108, 255))
        for p in ((2, 2), (S - 3, 2), (2, S - 3), (S - 3, S - 3)):
            d.point(p, fill=(255, 255, 255, 255))
        return im
    if iid == 'raid_hologram':
        return raid_hologram(S)
    if iid == 'strangelet':
        rnd = random.Random(5)
        im, d = new()
        d.rectangle([0, 0, S - 1, S - 1], fill=(32, 10, 42, 255))
        for _ in range(50):
            d.point((rnd.randrange(S), rnd.randrange(S)), fill=rgba(rnd.choice([(200, 120, 255), (120, 60, 180), (255, 200, 255)])))
        d.ellipse([5, 5, 10, 10], fill=(255, 230, 255, 255))
        return im
    return casing(1, 'side')


def raid_hologram(size):
    """ホログラムの足場: うすい水色の地に、明るい縁と格子の線（半透明）。"""
    im = Image.new('RGBA', (size, size), (90, 200, 255, 70))
    d = ImageDraw.Draw(im)
    step = size // 4
    for k in range(step, size, step):
        d.line([(k, 0), (k, size - 1)], fill=(150, 230, 255, 120))
        d.line([(0, k), (size - 1, k)], fill=(150, 230, 255, 120))
    d.rectangle([0, 0, size - 1, size - 1], outline=(200, 245, 255, 220))
    return im


def strange_matter():
    im = weathered((54, 32, 72), seed=19, strength=1.6)
    d = ImageDraw.Draw(im)
    rnd = random.Random(9)
    for _ in range(9):
        x, y = rnd.randrange(1, S - 1), rnd.randrange(1, S - 1)
        d.point((x, y), fill=(140, 90, 190, 255))
        d.point((x, y - 1), fill=(220, 180, 255, 255))
    return im


def compressed_block(level, metal):
    """角金具で締めた塊（0.20.0）。くぼんだ中の板に斜めの押さえ、下の縁の灯りの数（1〜3）で段が読める。金属は真鍮の金具。"""
    base = (128, 132, 140) if not metal else (158, 146, 122)
    b = tuple(int(c * (1 - 0.17 * (level - 1))) for c in base)
    im = weathered(b, seed=70 + level + (10 if metal else 0), edge=False, strength=1.1)
    d = ImageDraw.Draw(im)
    put = lambda x, y, c: im.putpixel((x, y), rgba(c))
    trim = (176, 182, 190) if not metal else (206, 170, 92)
    glow = (150, 232, 255)
    d.rectangle([0, 0, S - 1, S - 1], outline=rgba(darken(b, 0.45)))
    d.rectangle([1, 1, S - 2, S - 2], outline=rgba(lighten(b, 0.10)))
    # 出っ張った縁: 左上を明るく、右下を暗く
    for i in range(1, S - 1):
        put(i, 1, lighten(im.getpixel((i, 1))[:3], 0.18))
        put(1, i, lighten(im.getpixel((1, i))[:3], 0.18))
        put(i, S - 2, darken(im.getpixel((i, S - 2))[:3], 0.25))
        put(S - 2, i, darken(im.getpixel((S - 2, i))[:3], 0.25))
    # 内側のくぼんだ板（逆の陰）
    for i in range(4, 12):
        put(i, 4, darken(b, 0.25))
        put(4, i, darken(b, 0.25))
        put(i, 11, lighten(b, 0.12))
        put(11, i, lighten(b, 0.12))
    # 斜めの押さえ（Lv2 から太く）
    for i in range(5, 11):
        put(i, i, darken(b, 0.18))
        put(15 - i, i, darken(b, 0.18))
        if level >= 2:
            put(i + 1 if i < 10 else i, i, darken(b, 0.10))
    # 角金具
    for cx, cy, sx, sy in ((0, 0, 1, 1), (15, 0, -1, 1), (0, 15, 1, -1), (15, 15, -1, -1)):
        for k in range(4):
            put(cx + sx * k, cy, trim)
            put(cx, cy + sy * k, trim)
        put(cx + sx, cy + sy, darken(trim, 0.25))
        put(cx + sx * 2, cy + sy * 2, lighten(trim, 0.3))
    # 段の灯り（下の縁に 1〜3 つ）
    for x in {1: [7], 2: [5, 9], 3: [4, 7, 10]}.get(level, [7]):
        put(x, 13, glow)
        put(x + 1, 13, lighten(glow, 0.3))
    return im

# ---------------------------------------------------------------- アイテム（16×16）

OUT = (24, 28, 36, 255)


def vcenter(im):
    """絵を上下中央へ寄せる（上と下の透明な余白をそろえる。差が奇数のときは下の余白を1ドット広く残す）。"""
    from PIL import Image as _Image
    box = im.getbbox()
    if box is None:
        return im
    top, bottom = box[1], im.size[1] - box[3]
    dy = (top - bottom) // 2
    if dy == 0:
        return im
    out = _Image.new('RGBA', im.size, (0, 0, 0, 0))
    out.paste(im, (0, -dy))
    return out


def shrink(im, axis='x'):
    """絵を1ドット縮める: 内側（端から2ドットより内）の行（axis='y'）か列（axis='x'）のうち、隣といちばん似ているものを抜き、
    残りを詰める。拡大縮小と違って、ドットの形が崩れない。"""
    from PIL import Image as _Image
    box = im.getbbox()
    if box is None:
        return im
    px = im.load()
    w, h = im.size
    if axis == 'x':
        lines = range(box[0] + 2, box[2] - 3)
        diff = lambda k: sum(sum(abs(a - b) for a, b in zip(px[k, y], px[k + 1, y])) for y in range(h))
    else:
        lines = range(box[1] + 2, box[3] - 3)
        diff = lambda k: sum(sum(abs(a - b) for a, b in zip(px[x, k], px[x, k + 1])) for x in range(w))
    drop = min(lines, key=diff)
    out = _Image.new('RGBA', im.size, (0, 0, 0, 0))
    po = out.load()
    for y in range(h):
        for x in range(w):
            sx, sy = (x if x < drop else x + 1, y) if axis == 'x' else (x, y if y < drop else y + 1)
            if sx < w and sy < h:
                po[x, y] = px[sx, sy]
    return out


def center(im):
    """絵を上下左右の中央へ寄せる（上下・左右それぞれの透明な余白をそろえる。差が奇数なら下・右を1ドット広く残す）。"""
    from PIL import Image as _Image
    box = im.getbbox()
    if box is None:
        return im
    dx = (box[0] - (im.size[0] - box[2])) // 2
    dy = (box[1] - (im.size[1] - box[3])) // 2
    if dx == 0 and dy == 0:
        return im
    out = _Image.new('RGBA', im.size, (0, 0, 0, 0))
    out.paste(im, (-dx, -dy))
    return out


def deepen(c, dark, vivid=1.5):
    """同じ色の濃い版: 灰色や紺を混ぜずに、明るさを dark だけ落とし、鮮やかさを vivid 倍にする（色味が残る）。"""
    import colorsys
    h, s, v = colorsys.rgb_to_hsv(*(x / 255 for x in c))
    r, g, b = colorsys.hsv_to_rgb(h, min(1.0, s * vivid + 0.06), v * (1 - dark))
    return (round(r * 255), round(g * 255), round(b * 255))


# インゴット・板の輪郭: 地金や板の色をそのまま濃くした縁（灰色を足さない）
SOFT_EDGE = dict(dark=0.45, deep=True)


def outlined(fn, dark=0.62, tint=0.25, deep=True):
    """形を描き、外側に1ドットの輪郭を付ける。輪郭は真っ黒にせず、内側の色を dark だけ暗くし、紺を tint だけ混ぜた色にする。
    deep（既定）なら紺を混ぜずに、内側の色をそのまま濃くする（deepen）。"""
    im, d = new()
    fn(d)
    px = im.load()
    out = im.copy()
    po = out.load()
    edge = set()
    for y in range(S):
        for x in range(S):
            if px[x, y][3] == 0:
                cols = []
                for dx, dy in ((1, 0), (-1, 0), (0, 1), (0, -1)):
                    nx, ny = x + dx, y + dy
                    if 0 <= nx < S and 0 <= ny < S and px[nx, ny][3] > 128:
                        cols.append(px[nx, ny][:3])
                if cols:
                    avg = tuple(sum(c[i] for c in cols) // len(cols) for i in range(3))
                    po[x, y] = rgba(deepen(avg, dark) if deep else mix(darken(avg, dark), (40, 44, 60), tint))
                    edge.add((x, y))
    out.info['outline'] = edge
    return out


def grain(im, seed, strength=0.09):
    """アイテムの面にも使用感を入れる: 左上から光が当たる濃淡、輪郭の内側の陰、細かなむら、小さな擦れ
    （汚れではない）。透明な所と輪郭線は触らない。"""
    rnd = random.Random(seed)
    px = im.load()
    src = im.copy().load()
    edge = im.info.get('outline', set())

    def solid(x, y):
        return 0 <= x < S and 0 <= y < S and src[x, y][3] > 200 and (x, y) not in edge

    for y in range(S):
        for x in range(S):
            if not solid(x, y):
                continue
            r, g, b, a = src[x, y]
            n = (rnd.random() - 0.5) * strength
            n += (7.5 - (x + y) / 2) * 0.008                      # 左上が明るく、右下が暗い
            if not solid(x + 1, y) or not solid(x, y + 1):          # 右下の輪郭の内側は少し暗い
                n -= 0.08
            if not solid(x - 1, y) or not solid(x, y - 1):          # 左上の輪郭の内側は少し明るい
                n += 0.06
            c = lighten((r, g, b), n) if n > 0 else darken((r, g, b), -n)
            px[x, y] = rgba(c, a)
    for _ in range(2):
        x, y = rnd.randrange(2, S - 2), rnd.randrange(2, S - 2)
        if solid(x, y):
            r, g, b, a = px[x, y]
            px[x, y] = rgba(lighten((r, g, b), 0.12), a)
    return im


def ingot(c):
    return outlined(lambda d: (d.polygon([(2, 9), (6, 5), (13, 5), (9, 9)], fill=rgba(lighten(c, 0.3))),
                               d.rectangle([2, 9, 9, 12], fill=rgba(c)),
                               d.polygon([(9, 9), (13, 5), (13, 8), (9, 12)], fill=rgba(darken(c, 0.25))),
                               d.line([(3, 10), (8, 10)], fill=rgba(lighten(c, 0.45)))), **SOFT_EDGE)


def plate(c, stripes=0, accent=(110, 205, 238)):
    def f(d):
        d.polygon([(1, 7), (9, 3), (14, 6), (6, 10)], fill=rgba(lighten(c, 0.2)))
        d.polygon([(1, 7), (6, 10), (6, 12), (1, 9)], fill=rgba(darken(c, 0.22)))
        d.polygon([(6, 10), (14, 6), (14, 8), (6, 12)], fill=rgba(darken(c, 0.1)))
        for k in range(stripes):
            d.line([(4 + k * 2, 7), (8 + k * 2, 5)], fill=rgba(accent))
    return outlined(f, **SOFT_EDGE)


def circuit(board, chip, trace):
    def f(d):
        d.rectangle([2, 3, 13, 12], fill=rgba(board))
        for y in (5, 7, 9, 11):
            d.point((3, y), fill=rgba(trace))
            d.point((12, y), fill=rgba(trace))
        d.rectangle([5, 5, 10, 10], fill=rgba(chip))
        d.rectangle([6, 6, 9, 9], outline=rgba(lighten(chip, 0.35)))
        d.point((7, 7), fill=rgba(trace))
    return outlined(f)


def coil(wire, core):
    def f(d):
        d.rectangle([4, 3, 11, 12], fill=rgba(core))
        for y in range(3, 13, 2):
            d.line([(3, y), (12, y)], fill=rgba(wire))
        d.rectangle([3, 2, 12, 2], fill=rgba(darken(core, 0.25)))
        d.rectangle([3, 13, 12, 13], fill=rgba(darken(core, 0.25)))
    return outlined(f)


def spool(wire):
    return outlined(lambda d: (d.ellipse([2, 2, 13, 13], fill=rgba(wire)),
                               d.ellipse([4, 4, 11, 11], outline=rgba(lighten(wire, 0.35))),
                               d.ellipse([6, 6, 9, 9], fill=(40, 44, 52, 255))))


def frame(c, trim):
    def f(d):
        d.rectangle([2, 2, 13, 13], fill=rgba(c))
        d.rectangle([5, 5, 10, 10], fill=(0, 0, 0, 0))
        d.line([(2, 2), (5, 5)], fill=rgba(trim))
        d.line([(13, 2), (10, 5)], fill=rgba(trim))
        d.line([(2, 13), (5, 10)], fill=rgba(trim))
        d.line([(13, 13), (10, 10)], fill=rgba(trim))
    return outlined(f)


def module(body, lamp):
    """モジュール: 基板（circuit）と同じ外形（輪郭込みで 14×12）。上の明るい縁、表示窓のランプ、下の光る帯。"""
    def f(d):
        d.rectangle([2, 3, 13, 12], fill=rgba(body))
        d.line([(2, 3), (13, 3)], fill=rgba(lighten(body, 0.3)))
        d.rectangle([4, 5, 11, 8], fill=(30, 38, 48, 255))
        for x in (5, 7, 9):
            d.point((x, 6), fill=rgba(lamp))
        d.line([(4, 10), (11, 10)], fill=rgba(lamp))
    return outlined(f)


def neutrino_module(tier):
    """ニュートリノ感度モジュール（0.20.0）: 縦長の差し込み札に ν の字、下に金の端子。ほかの四角いモジュールと形で見分けられる。
    札は検出器と同じ紫。字と下の印は段の色（Mk2 は金、Mk3 は水色）で、印の数（2・3）で段が読める。"""
    body, lamp = (60, 54, 90), {2: (250, 200, 90), 3: (120, 230, 255)}[tier]
    nu = ('XX..X', '.X..X', '.X.X.', '.XX..', '.X...')

    def f(d):
        d.rectangle([4, 2, 11, 12], fill=rgba(body))
        d.line([(4, 2), (11, 2)], fill=rgba(lighten(body, 0.3)))
        d.line([(4, 2), (4, 12)], fill=rgba(lighten(body, 0.18)))
        d.rectangle([5, 3, 10, 9], fill=(24, 28, 42, 255))
        for y, row in enumerate(nu):
            for x, ch in enumerate(row):
                if ch == 'X':
                    d.point((5 + x, 4 + y), fill=rgba(lamp))
        for i in range(tier):
            d.point((6 + i * 2, 11), fill=rgba(lamp))
        for x in (5, 7, 8, 10):
            d.point((x, 13), fill=(214, 180, 90, 255))
    return outlined(f)


def card(stripe, blank=False):
    def f(d):
        d.rectangle([2, 4, 13, 11], fill=(236, 238, 240, 255))
        d.rectangle([2, 4, 13, 5], fill=rgba(stripe))
        if not blank:
            d.rectangle([3, 7, 5, 9], fill=(214, 180, 90, 255))
            d.line([(7, 7), (12, 7)], fill=rgba(darken(stripe, 0.2)))
            d.line([(7, 9), (11, 9)], fill=rgba(darken(stripe, 0.2)))
    return outlined(f)


def pressure_gem():
    """高圧結晶: 圧力で押し固められた八面体の宝石（淡い紫）。面ごとに明暗を分け、左右から押さえる圧力の印（括弧）を添える。
    ミュオン触媒（青い結晶の束）と見分けがつくよう、形も色も変える。"""
    im, d = new()
    light, mid, dark, edge = (238, 214, 255), (182, 132, 236), (112, 70, 170), (58, 30, 96)
    top, left, right, bottom = (8, 2), (3, 8), (12, 8), (8, 14)
    d.polygon([top, left, (8, 8)], fill=rgba(light))
    d.polygon([top, right, (8, 8)], fill=rgba(mid))
    d.polygon([left, bottom, (8, 8)], fill=rgba(mid))
    d.polygon([right, bottom, (8, 8)], fill=rgba(dark))
    d.line([top, left, bottom, right, top], fill=rgba(edge))
    d.line([left, right], fill=rgba(mix(mid, light, 0.5)))
    d.point([(7, 4), (6, 5)], fill=(255, 255, 255, 255))
    # 圧力の印: 左右の括弧
    for x, dx in ((1, 1), (14, -1)):
        d.line([(x, 5), (x, 11)], fill=rgba((150, 160, 176)))
        d.point([(x + dx, 5), (x + dx, 11)], fill=rgba((150, 160, 176)))
    return im


def crystal_cluster(c, seed=0, spent=False, mark=None, star=False):
    """固まった結晶の塊: 傾いた六角柱を3本寄せ、光の当たる面・陰の面・稜線で立体感を出す。
    star なら、中央の結晶の真ん中に光る星（白い芯から上下左右へのびる光と、斜めの小さな輝き）を浮かべる（覚醒の核）。"""
    if spent:
        c = mix(c, (118, 116, 120), 0.75)

    def prism(d, x, top, bottom, w, lean):
        # 柱の左面（明るい）・右面（暗い）・先端
        mid = x + w // 2
        d.polygon([(x, bottom), (x + lean, top + 2), (mid + lean, top), (mid, bottom)], fill=rgba(lighten(c, 0.28)))
        d.polygon([(mid, bottom), (mid + lean, top), (x + w + lean, top + 2), (x + w, bottom)], fill=rgba(darken(c, 0.18)))
        d.line([(mid, bottom), (mid + lean, top)], fill=rgba(lighten(c, 0.55)))
        d.point((mid + lean, top), fill=(255, 255, 255, 255) if not spent else rgba(lighten(c, 0.3)))

    def f(d):
        prism(d, 3, 6, 12, 3, -1)
        prism(d, 9, 5, 12, 3, 1)
        prism(d, 5, 2, 13, 5, 0)
        d.line([(3, 13), (12, 13)], fill=rgba(darken(c, 0.35)))
        if star:
            glow, tip = rgba(mix(mark or c, (255, 255, 255), 0.7)), rgba(mark or lighten(c, 0.6))
            for x, y in ((7, 6), (7, 7), (7, 9), (7, 10), (5, 8), (6, 8), (8, 8), (9, 8)):
                d.point((x, y), fill=glow)
            for x, y in ((7, 5), (7, 11), (4, 8), (10, 8)):           # 光の先（少し淡く）
                d.point((x, y), fill=tip)
            for x, y in ((6, 7), (8, 7), (6, 9), (8, 9)):              # 斜めの小さな輝き
                d.point((x, y), fill=rgba(mark or lighten(c, 0.6)))
            d.point((7, 8), fill=(255, 255, 255, 255))                 # 白い芯
        elif mark:
            d.point((7, 8), fill=rgba(mark))
            d.point((8, 9), fill=rgba(mark))
        if spent:
            d.line([(4, 9), (7, 11), (9, 8), (11, 10)], fill=(56, 54, 58, 255))
    return outlined(f)


def vial(liquid, glow=False):
    def f(d):
        d.rectangle([6, 2, 9, 3], fill=(150, 156, 164, 255))
        d.polygon([(6, 4), (9, 4), (12, 13), (3, 13)], fill=(220, 236, 246, 120))
        d.polygon([(5, 8), (10, 8), (12, 13), (3, 13)], fill=rgba(liquid))
        if glow:
            d.point((6, 10), fill=(255, 255, 255, 255))
            d.point((9, 11), fill=(255, 255, 255, 255))
    return outlined(f)


def cloud(dot, seed=3):
    def f(d):
        rnd = random.Random(seed)
        d.ellipse([2, 3, 13, 12], fill=rgba(dot, 70))
        for _ in range(12):
            a, r = rnd.random() * 6.28, rnd.random() * 5
            d.point((8 + r * math.cos(a), 8 + r * math.sin(a) * 0.8), fill=rgba(lighten(dot, rnd.random() * 0.5)))
    return outlined(f)


def blob(c, swirl):
    def f(d):
        d.polygon([(8, 2), (13, 4), (13, 10), (10, 13), (4, 12), (3, 8), (4, 3)], fill=rgba(c))
        for k in range(12):
            a = k * 0.55
            r = 0.5 + k * 0.4
            d.point((8 + r * math.cos(a), 8 + r * math.sin(a)), fill=rgba(swirl))
    return outlined(f)


def torus(c, accent_c):
    return outlined(lambda d: (d.ellipse([1, 4, 14, 11], fill=rgba(c)), d.ellipse([5, 6, 10, 9], fill=(0, 0, 0, 0)),
                               d.arc([1, 4, 14, 11], 190, 350, fill=rgba(accent_c))))


def book(cover, band):
    return outlined(lambda d: (d.rectangle([3, 2, 12, 13], fill=rgba(cover)), d.rectangle([3, 2, 4, 13], fill=rgba(darken(cover, 0.3))),
                               d.rectangle([5, 11, 12, 12], fill=(236, 238, 240, 255)), d.rectangle([6, 4, 11, 5], fill=rgba(band)),
                               d.rectangle([7, 7, 10, 9], outline=rgba(band))))


def fusion_circuit():
    """融合回路: 九尾の尾の白い陶磁の八角の基板に、青白い狐火の芯を封じた回路。芯のまわりの黒い封止から、光の筋が四方と斜めへ伸びる。"""
    board, rim, seal, glow, core = (234, 238, 244), (168, 178, 194), (36, 44, 60), (110, 214, 250), (236, 252, 255)

    def f(d):
        d.polygon([(5, 2), (10, 2), (13, 5), (13, 10), (10, 13), (5, 13), (2, 10), (2, 5)], fill=rgba(board))
        d.line([(10, 13), (13, 10)], fill=rgba(rim))
        d.line([(5, 13), (10, 13)], fill=rgba(rim))
        for a, b in (((7, 2), (7, 4)), ((8, 11), (8, 13)), ((2, 8), (4, 8)), ((11, 7), (13, 7))):
            d.line([a, b], fill=rgba(glow))
        for p in ((4, 4), (11, 4), (4, 11), (11, 11)):
            d.point(p, fill=rgba(lighten(glow, 0.3)))
        d.rectangle([5, 5, 10, 10], fill=rgba(seal))
        d.rectangle([6, 6, 9, 9], outline=rgba(glow))
        d.rectangle([7, 7, 8, 8], fill=rgba(core))
    return outlined(f)


def portable_jammer():
    """携帯ジャマー: 片手で持つ黒鉄の本体。上に2本のアンテナ（先が光る）、前に妨害波を出す水色の輪、下に残りの回数の3つの灯。"""
    body, edge, grip, glow = (70, 76, 90), (112, 120, 136), (44, 48, 58), (110, 214, 250)

    def f(d):
        d.line([(5, 1), (5, 5)], fill=rgba(edge))
        d.line([(10, 2), (10, 5)], fill=rgba(edge))
        d.point((5, 1), fill=rgba(lighten(glow, 0.4)))
        d.point((10, 2), fill=rgba(lighten(glow, 0.4)))
        d.rectangle([3, 5, 12, 14], fill=rgba(body))
        d.line([(3, 5), (3, 14)], fill=rgba(edge))
        d.line([(3, 5), (12, 5)], fill=rgba(edge))
        d.ellipse([5, 6, 10, 11], outline=rgba(glow))
        d.rectangle([7, 8, 8, 9], fill=rgba((236, 252, 255)))
        d.rectangle([4, 12, 11, 14], fill=rgba(grip))
        for x in (5, 7, 9):
            d.point((x + 1, 13), fill=rgba(glow))
    return outlined(f)


def device(body, screen, beam=None):
    def f(d):
        d.rectangle([4, 5, 11, 13], fill=rgba(body))
        d.rectangle([5, 6, 10, 9], fill=rgba(screen))
        d.point((6, 11), fill=rgba(darken(body, 0.3)))
        d.point((9, 11), fill=rgba(darken(body, 0.3)))
        if beam:
            d.polygon([(6, 5), (9, 5), (12, 2), (3, 2)], fill=rgba(beam, 110))
    return outlined(f)


def glove(body, orb=None, accent_c=(110, 205, 238)):
    """手袋。指4本と親指、手首の帯。orb があれば手のひらの上に浮かぶ宝珠（端に触れない）。"""
    def f(d):
        top = 7 if orb else 5
        d.rectangle([5, top + 3, 10, 13], fill=rgba(body))
        for i, x in enumerate((5, 7, 9)):
            d.rectangle([x, top + (0 if i == 1 else 1), x + 1, top + 3], fill=rgba(body))
        d.rectangle([11, top + 4, 11, top + 6], fill=rgba(body))
        d.line([(5, 12), (10, 12)], fill=rgba(accent_c))
        d.line([(5, top + 3), (5, 11)], fill=rgba(lighten(body, 0.2)))
        if orb:
            d.ellipse([6, 2, 9, 5], fill=rgba(orb))
            d.point((7, 3), fill=rgba(accent_c))
    return outlined(f)


def scroll(paper, ink, torn=False):
    def f(d):
        if torn:
            d.polygon([(2, 3), (12, 2), (13, 6), (12, 13), (3, 13), (2, 8)], fill=rgba(paper))
        else:
            d.rectangle([3, 3, 12, 12], fill=rgba(paper))
            d.rectangle([2, 2, 13, 3], fill=rgba(darken(paper, 0.3)))
            d.rectangle([2, 12, 13, 13], fill=rgba(darken(paper, 0.3)))
        for y in range(5, 11, 2):
            d.line([(5, y), (10 - (y % 3), y)], fill=rgba(ink))
    return outlined(f)


def tablet(glow):
    return outlined(lambda d: (d.rectangle([3, 2, 12, 13], fill=(40, 46, 56, 255)), d.rectangle([4, 3, 11, 12], fill=rgba(darken(glow, 0.6))),
                               [d.line([(5, y), (10 - (y % 3), y)], fill=rgba(glow)) for y in range(4, 12, 2)],
                               d.rectangle([3, 2, 12, 13], outline=(236, 238, 240, 255))))


def steel_blend():
    """鋼の素（0.21.0。質量ペレットと見分けるため玉から変えた）: 銀灰色の粉の小山（左右対称）に、石炭の黒い粒が混ざる。"""
    iron, coal = (150, 152, 160), (40, 40, 46)

    def f(d):
        d.polygon([(2, 12), (5, 8), (7, 6), (8, 6), (10, 8), (13, 12), (8, 13), (7, 13)], fill=rgba(iron))
        d.polygon([(5, 8), (7, 6), (8, 6), (6, 9), (4, 10)], fill=rgba(lighten(iron, 0.3)))
        d.polygon([(10, 8), (13, 12), (11, 12)], fill=rgba(darken(iron, 0.2)))
        for x, y in ((5, 11), (8, 9), (10, 11), (7, 12), (11, 10), (6, 10), (9, 7)):
            d.point((x, y), fill=rgba(coal))
        d.point((7, 7), fill=(230, 232, 238, 255))
    return vcenter(outlined(f, **SOFT_EDGE))


def mass_pellet():
    """質量ペレット（0.21.0。鋼の素と見分けるため玉から変えた）: 濃い黒の玉を、空間のゆがみの菫色の輪が斜めに巡る（輪の奥側は玉に隠れる）。"""
    dense, glow = (52, 50, 70), (170, 120, 255)

    def f(d):
        d.ellipse([1, 6, 14, 12], outline=rgba(darken(glow, 0.35)))
        d.ellipse([4, 3, 11, 10], fill=rgba(dense))
        d.ellipse([5, 4, 8, 6], fill=rgba(lighten(dense, 0.25)))
        d.arc([1, 6, 14, 12], 20, 160, fill=rgba(glow))
        d.point((5, 5), fill=rgba(lighten(glow, 0.5)))
    return vcenter(outlined(f))


# ---------------------------------------------------------------- 隕石・雷・深海・虚空の素材と、中間素材

def raw_meteoric_iron():
    """隕鉄の原石: ごつごつした焦げ茶の塊に、銀色の金属の粒がのぞく。"""
    body = (92, 78, 70)

    def f(d):
        d.polygon([(3, 7), (5, 3), (10, 2), (13, 5), (13, 10), (10, 13), (5, 13), (2, 10)], fill=rgba(body))
        d.polygon([(5, 3), (10, 2), (12, 4), (7, 6)], fill=rgba(lighten(body, 0.18)))
        d.polygon([(10, 13), (13, 10), (13, 8), (9, 11)], fill=rgba(darken(body, 0.3)))
        for x, y in ((6, 8), (9, 6), (10, 9), (5, 11), (8, 10)):
            d.point((x, y), fill=(206, 212, 220, 255))
        d.point((9, 7), fill=(245, 248, 252, 255))
    return outlined(f)


def meteoric_ingot():
    """隕鉄インゴット: 銀灰色の地に、鉄とニッケルの結晶の筋（ウィドマンシュテッテン構造）。"""
    c = (150, 154, 164)

    def f(d):
        d.polygon([(2, 9), (6, 5), (13, 5), (9, 9)], fill=rgba(lighten(c, 0.3)))
        d.rectangle([2, 9, 9, 12], fill=rgba(c))
        d.polygon([(9, 9), (13, 5), (13, 8), (9, 12)], fill=rgba(darken(c, 0.25)))
        for k in range(3):
            d.line([(4 + k * 2, 8), (6 + k * 2, 6)], fill=rgba(darken(c, 0.12)))
        d.line([(3, 11), (5, 9)], fill=rgba(darken(c, 0.15)))
        d.line([(6, 12), (8, 10)], fill=rgba(darken(c, 0.15)))
        d.point((7, 10), fill=rgba(lighten(c, 0.5)))
    return outlined(f, **SOFT_EDGE)


def stardust():
    """星屑: 小さな山に、水色と菫色にまたたく粒。"""
    def f(d):
        # 山は x2〜13 の左右対称（輪郭込みで14ドット幅。16ドットの中でちょうど中央に置ける）
        d.polygon([(2, 12), (5, 8), (7, 7), (8, 7), (10, 8), (13, 12), (8, 13), (7, 13)], fill=(70, 76, 110, 255))
        d.polygon([(5, 9), (7, 7), (8, 7), (10, 9), (8, 10), (7, 10)], fill=(104, 112, 160, 255))
        for x, y, col in ((4, 11, (150, 230, 255)), (7, 8, (255, 255, 255)), (9, 10, (210, 170, 255)), (6, 11, (150, 230, 255)),
                          (11, 11, (210, 170, 255))):
            d.point((x, y), fill=rgba(col))
        # 上に舞う粒（縁が欠けないよう、粒どうし・山から2ドット以上離す）
        for x, y in ((3, 4), (12, 5)):
            d.point((x, y), fill=(200, 236, 255, 255))
        d.point((8, 3), fill=(200, 236, 255, 255))
        d.line([(8, 2), (8, 4)], fill=(255, 255, 255, 200))
        d.line([(7, 3), (9, 3)], fill=(255, 255, 255, 200))
    return outlined(f)


def fulgurite():
    """雷ガラス: 枝分かれした管状の天然ガラス。外はざらついた砂色、中は溶けて光るガラス。"""
    sand, glass = (196, 170, 120), (236, 224, 190)

    def f(d):
        d.line([(3, 13), (6, 9), (8, 7), (12, 2)], fill=rgba(sand), width=3)
        d.line([(6, 9), (3, 5)], fill=rgba(sand), width=2)
        d.line([(8, 7), (12, 9)], fill=rgba(sand), width=2)
        d.line([(4, 12), (7, 8), (11, 3)], fill=rgba(glass))
        d.point((11, 3), fill=(255, 255, 255, 255))
        d.point((3, 5), fill=rgba(lighten(sand, 0.3)))
    return outlined(f)


def void_dust():
    """虚空の塵: 黒紫の渦に、かすかな星の粒。"""
    def f(d):
        d.ellipse([3, 3, 12, 12], fill=(30, 18, 46, 255))
        d.arc([4, 4, 11, 11], 200, 360, fill=(140, 90, 210, 255))
        d.arc([5, 5, 10, 10], 20, 180, fill=(190, 140, 255, 255))
        d.point((8, 8), fill=(240, 220, 255, 255))
        for x, y in ((5, 6), (10, 5), (9, 10)):
            d.point((x, y), fill=(170, 130, 230, 255))
    return outlined(f)


def coolant_cartridge():
    """冷媒カートリッジ: 鋼の容器に水色の帯と霜。口金の弁。"""
    steel = (176, 184, 196)

    def f(d):
        d.rectangle([5, 3, 10, 13], fill=rgba(steel))
        d.rectangle([5, 3, 6, 13], fill=rgba(lighten(steel, 0.25)))
        d.rectangle([9, 3, 10, 13], fill=rgba(darken(steel, 0.2)))
        d.rectangle([5, 7, 10, 9], fill=(120, 220, 255, 255))
        d.line([(6, 8), (9, 8)], fill=(230, 250, 255, 255))
        d.rectangle([6, 1, 9, 2], fill=rgba(darken(steel, 0.35)))
        for x, y in ((6, 11), (8, 5), (9, 12)):
            d.point((x, y), fill=(236, 248, 255, 255))
    return outlined(f)


def fluid_canister():
    """液体キャニスター: 鉄の筒に、縦長の窓（中身は窓の絵を重ねて染める。ここでは空の暗い窓）。口に赤い弁。"""
    iron = (196, 200, 206)

    def f(d):
        d.rectangle([4, 4, 11, 14], fill=rgba(iron))
        d.rectangle([4, 4, 5, 14], fill=rgba(lighten(iron, 0.25)))
        d.rectangle([10, 4, 11, 14], fill=rgba(darken(iron, 0.22)))
        d.line([(4, 14), (11, 14)], fill=rgba(darken(iron, 0.3)))
        d.rectangle([6, 2, 9, 3], fill=rgba(darken(iron, 0.3)))
        d.rectangle([6, 1, 9, 1], fill=(200, 64, 56, 255))
        d.rectangle([6, 6, 9, 11], fill=(52, 60, 74, 255))
        d.point((6, 6), fill=(96, 108, 128, 255))
    return outlined(f)


def limestone_powder():
    """石灰粉: 白っぽい粉の小山。粒の陰と、方解石らしい灰色の粒。"""
    def f(d):
        d.polygon([(2, 13), (5, 8), (8, 6), (11, 8), (14, 13)], fill=(232, 230, 222, 255))
        d.polygon([(8, 6), (11, 8), (14, 13), (9, 13)], fill=(206, 204, 196, 255))
        d.line([(3, 13), (13, 13)], fill=(188, 186, 178, 255))
        for x, y in ((6, 9), (9, 10), (5, 11), (11, 11), (8, 8)):
            d.point((x, y), fill=(172, 174, 170, 255))
        for x, y in ((7, 7), (4, 11)):
            d.point((x, y), fill=(250, 250, 246, 255))
    return outlined(f)


def carbon_dust():
    """炭素粉: 黒い粉の小山。鈍い光沢の粒。"""
    def f(d):
        d.polygon([(2, 13), (5, 8), (8, 6), (11, 8), (14, 13)], fill=(58, 58, 64, 255))
        d.polygon([(8, 6), (11, 8), (14, 13), (9, 13)], fill=(40, 40, 46, 255))
        d.line([(3, 13), (13, 13)], fill=(30, 30, 34, 255))
        for x, y in ((6, 9), (9, 10), (5, 11), (11, 11)):
            d.point((x, y), fill=(26, 26, 30, 255))
        for x, y in ((7, 7), (4, 11), (10, 9)):
            d.point((x, y), fill=(120, 122, 132, 255))
    return outlined(f)


def zinc_dust():
    """亜鉛の粉: 青みがかった灰色の粉の小山。"""
    def f(d):
        d.polygon([(2, 13), (5, 8), (8, 6), (11, 8), (14, 13)], fill=(168, 178, 190, 255))
        d.polygon([(8, 6), (11, 8), (14, 13), (9, 13)], fill=(140, 150, 164, 255))
        d.line([(3, 13), (13, 13)], fill=(118, 128, 142, 255))
        for x, y in ((6, 9), (9, 10), (5, 11), (11, 11)):
            d.point((x, y), fill=(120, 132, 148, 255))
        for x, y in ((7, 7), (4, 11), (10, 9)):
            d.point((x, y), fill=(214, 224, 236, 255))
    return outlined(f)


def bismuth_ingot():
    """ビスマスインゴット: 銀白の地に、酸化膜の虹色（紫・青・金）が帯になって浮く。"""
    c = (196, 188, 200)

    def f(d):
        d.polygon([(2, 9), (6, 5), (13, 5), (9, 9)], fill=rgba(lighten(c, 0.2)))
        d.rectangle([2, 9, 9, 12], fill=rgba(c))
        d.polygon([(9, 9), (13, 5), (13, 8), (9, 12)], fill=rgba(darken(c, 0.25)))
        for (x0, x1), col in (((4, 6), (200, 120, 230)), ((6, 8), (110, 170, 240)), ((8, 10), (236, 200, 90))):
            d.line([(x0, 8), (x1, 6)], fill=rgba(col))
        d.line([(3, 10), (5, 10)], fill=(150, 120, 220, 255))
        d.line([(6, 11), (8, 11)], fill=(230, 180, 90, 255))
        d.point((12, 6), fill=(120, 210, 220, 255))
    return outlined(f, **SOFT_EDGE)


NIHONIUM = (150, 166, 176)
NIHONIUM_GLOW = (120, 236, 214)


def nihonium():
    """ニホニウム: 小さな重い金属の粒に、安定な原子核のかすかな光（青緑）と、軌道の輪。"""
    def f(d):
        d.ellipse([4, 4, 11, 11], fill=rgba(NIHONIUM))
        d.ellipse([5, 5, 8, 8], fill=rgba(lighten(NIHONIUM, 0.3)))
        d.point((6, 6), fill=(240, 250, 250, 255))
        d.arc([1, 5, 14, 10], 0, 360, fill=rgba(NIHONIUM_GLOW))
        d.point((13, 7), fill=(220, 255, 246, 255))
        d.point((2, 8), fill=rgba(darken(NIHONIUM_GLOW, 0.2)))
    return outlined(f)


def zinc_ingot():
    """亜鉛インゴット: 鋼鉄より明るく青みのある地金。上の面に、亜鉛が固まるときにできるスパングル（花のような結晶の模様）。"""
    c = (172, 196, 230)

    def f(d):
        d.polygon([(2, 9), (6, 5), (13, 5), (9, 9)], fill=rgba(lighten(c, 0.22)))
        d.rectangle([2, 9, 9, 12], fill=rgba(c))
        d.polygon([(9, 9), (13, 5), (13, 8), (9, 12)], fill=rgba(darken(c, 0.25)))
        # スパングル: 結晶の区画ごとに明るさが違い、境目に細い線
        d.polygon([(6, 6), (9, 6), (7, 8)], fill=rgba(lighten(c, 0.45)))
        d.polygon([(9, 6), (12, 6), (10, 7)], fill=rgba(lighten(c, 0.08)))
        d.line([(5, 7), (8, 7)], fill=rgba(darken(c, 0.12)))
        d.line([(9, 6), (8, 8)], fill=rgba(darken(c, 0.12)))
        d.point((10, 7), fill=rgba(lighten(c, 0.55)))
        # 前の面: 区画の境目と、明るい結晶面
        d.line([(5, 9), (5, 12)], fill=rgba(darken(c, 0.12)))
        d.rectangle([6, 10, 8, 11], fill=rgba(lighten(c, 0.18)))
        d.point((3, 11), fill=rgba(lighten(c, 0.3)))
        d.point((11, 9), fill=rgba(lighten(c, 0.1)))
    return outlined(f, **SOFT_EDGE)


def nihonium_ingot():
    """ニホニウムインゴット: 青みの灰色の重い地金に、青緑の光の筋。"""
    c = NIHONIUM

    def f(d):
        d.polygon([(2, 9), (6, 5), (13, 5), (9, 9)], fill=rgba(lighten(c, 0.25)))
        d.rectangle([2, 9, 9, 12], fill=rgba(c))
        d.polygon([(9, 9), (13, 5), (13, 8), (9, 12)], fill=rgba(darken(c, 0.28)))
        d.line([(3, 10), (8, 10)], fill=rgba(NIHONIUM_GLOW))
        d.line([(6, 7), (10, 6)], fill=rgba(lighten(c, 0.5)))
    return outlined(f, **SOFT_EDGE)


def unfired_phosphor():
    """未焼成の蛍光体: 灰白色の粉の小山に、硫黄の黄色と銅の赤茶の粒。"""
    def f(d):
        d.polygon([(2, 13), (5, 8), (8, 6), (11, 8), (14, 13)], fill=(206, 206, 190, 255))
        d.polygon([(8, 6), (11, 8), (14, 13), (9, 13)], fill=(178, 178, 162, 255))
        d.line([(3, 13), (13, 13)], fill=(150, 150, 136, 255))
        for x, y in ((6, 9), (10, 11), (4, 11)):
            d.point((x, y), fill=(232, 210, 80, 255))
        for x, y in ((9, 9), (7, 11)):
            d.point((x, y), fill=(190, 110, 70, 255))
        d.point((8, 7), fill=(240, 240, 226, 255))
    return outlined(f)


def unfired_teacup():
    """未焼成のティーカップ: 焼く前の粘土のカップ（ティーカップと同じ形。金の縁も紅茶もない）。"""
    from PIL import Image as _Image
    import androids
    base, _, inner = androids.teacup_layers(_Image)
    clay = (178, 152, 130)
    im = _Image.new('RGBA', (S, S), (0, 0, 0, 0))
    src, px = base.load(), im.load()
    for y in range(S):
        for x in range(S):
            r, g, b, a = src[x, y]
            if a:
                k = r / 255
                px[x, y] = (int(clay[0] * k), int(clay[1] * k), int(clay[2] * k), 255)
    for p in inner:
        px[p] = rgba(darken(clay, 0.35))
    return im


def helium_cartridge():
    """液体ヘリウム・カートリッジ: 冷媒カートリッジと同じ鋼の容器に、淡い菫色の帯と霜。"""
    steel = (176, 184, 196)

    def f(d):
        d.rectangle([5, 3, 10, 13], fill=rgba(steel))
        d.rectangle([5, 3, 6, 13], fill=rgba(lighten(steel, 0.25)))
        d.rectangle([9, 3, 10, 13], fill=rgba(darken(steel, 0.2)))
        d.rectangle([5, 7, 10, 9], fill=(200, 168, 255, 255))
        d.line([(6, 8), (9, 8)], fill=(246, 236, 255, 255))
        d.rectangle([6, 1, 9, 2], fill=rgba(darken(steel, 0.35)))
        d.point((6, 2), fill=(200, 168, 255, 255))
        for x, y in ((6, 11), (8, 5), (9, 12)):
            d.point((x, y), fill=(244, 238, 255, 255))
    return outlined(f)


def empty_coolant_cartridge():
    """空の冷媒カートリッジ: 冷媒カートリッジと同じ鋼の容器で、窓の帯が暗い（中が空）。"""
    steel = (176, 184, 196)

    def f(d):
        d.rectangle([5, 3, 10, 13], fill=rgba(steel))
        d.rectangle([5, 3, 6, 13], fill=rgba(lighten(steel, 0.25)))
        d.rectangle([9, 3, 10, 13], fill=rgba(darken(steel, 0.2)))
        d.rectangle([5, 7, 10, 9], fill=(70, 82, 98, 255))
        d.line([(6, 8), (7, 8)], fill=(120, 136, 156, 255))
        d.rectangle([6, 1, 9, 2], fill=rgba(darken(steel, 0.35)))
    return outlined(f)


def phase_sync_plate():
    """位相同期板: 薄い光格子の板に、そろった波の縞（琥珀と菫）。"""
    def f(d):
        d.polygon([(1, 7), (9, 3), (14, 6), (6, 10)], fill=(214, 220, 236, 255))
        d.polygon([(1, 7), (6, 10), (6, 12), (1, 9)], fill=(150, 156, 176, 255))
        d.polygon([(6, 10), (14, 6), (14, 8), (6, 12)], fill=(176, 182, 200, 255))
        for k in range(4):
            col = (255, 196, 110) if k % 2 == 0 else (200, 160, 255)
            d.line([(3 + k * 2, 7 + (k % 2)), (7 + k * 2, 5 + (k % 2))], fill=rgba(col))
    return outlined(f, **SOFT_EDGE)


def degenerate_precursor():
    """縮退前駆体: 押し固められた黒い立方体。ひびから菫色の光が漏れる。"""
    c = (40, 36, 56)

    def f(d):
        # 頂点を2ドット幅にして左右対称に（横幅が偶数なので、16ドットの中でちょうど中央に置ける）
        d.polygon([(2, 5), (7, 2), (8, 2), (13, 5), (8, 8), (7, 8)], fill=rgba(lighten(c, 0.25)))
        d.polygon([(2, 5), (7, 8), (7, 13), (2, 10)], fill=rgba(c))
        d.polygon([(8, 8), (13, 5), (13, 10), (8, 13)], fill=rgba(darken(c, 0.3)))
        d.line([(4, 7), (5, 10)], fill=(200, 150, 255, 255))
        d.line([(10, 8), (11, 10), (10, 11)], fill=(200, 150, 255, 255))
        d.point((7, 5), fill=(230, 210, 255, 255))
        d.point((8, 5), fill=(230, 210, 255, 255))
    return outlined(f)


def crystal_memory():
    """クリスタルメモリ（旧文明の記録媒体）: 透き通った六角の水晶板。中に光で刻まれた記録の層が、うっすら光って見える。
    地は半透明で、向こうが透ける。縁と刻まれた層だけ不透明。"""
    im, d = new()
    body = (190, 236, 250)
    pts = [(5, 2), (11, 2), (14, 7), (11, 13), (5, 13), (2, 7)]
    d.polygon(pts, fill=rgba(body, 120))
    # 上半分は光が当たって少し明るい（それでも透ける）
    d.polygon([(5, 2), (11, 2), (14, 7), (2, 7)], fill=rgba(lighten(body, 0.35), 140))
    # 中に刻まれた記録の層（細い光の線と、データの点）
    for y, x0, x1 in ((5, 5, 11), (8, 4, 12), (10, 5, 11)):
        d.line([(x0, y), (x1, y)], fill=(110, 220, 255, 200))
    for x, y in ((6, 6), (9, 6), (7, 9), (10, 9), (6, 11), (9, 11)):
        d.point((x, y), fill=(230, 252, 255, 255))
    # 縁（面取りの稜線）と映り込み
    d.line(pts + [pts[0]], fill=(120, 170, 196, 255))
    d.line([(5, 3), (8, 3)], fill=(255, 255, 255, 230))
    d.point((4, 5), fill=(255, 255, 255, 220))
    return im


def sentinel_core():
    """番人の投影核: 白い枠にはまった細長い水色の八面体の結晶。中心が強く光り、まわりに投影の光の輪。
    結晶は少し透け、枠と稜線だけ不透明。"""
    im, d = new()
    glow = (143, 234, 255)
    # 投影の光の輪（薄く透ける）
    d.ellipse([1, 4, 14, 11], outline=rgba(glow, 110))
    # 結晶（縦長の八面体: 上下の三角を2色で）
    d.polygon([(8, 1), (12, 7), (8, 8), (4, 7)], fill=rgba(lighten(glow, 0.35), 200))
    d.polygon([(4, 7), (8, 8), (8, 15), ], fill=rgba(glow, 180))
    d.polygon([(8, 8), (12, 7), (8, 15)], fill=rgba(darken(glow, 0.25), 200))
    d.line([(8, 1), (12, 7), (8, 15), (4, 7), (8, 1)], fill=(90, 160, 196, 255))
    # 白い留め枠（左右の爪）
    d.rectangle([2, 7, 3, 8], fill=(232, 236, 240, 255))
    d.rectangle([12, 7, 13, 8], fill=(232, 236, 240, 255))
    # 中心の光
    d.rectangle([7, 6, 8, 8], fill=(240, 254, 255, 255))
    d.point((7, 3), fill=(255, 255, 255, 230))
    return im


def degenerate_nucleus():
    """縮退核: 光を飲む黒い球に、菫色の縁の光と、傾いた細い輪。まわりに小さな瓦礫の粒が止まっている。"""
    def f(d):
        d.ellipse([2, 2, 13, 13], fill=(70, 40, 120, 255))
        d.ellipse([3, 3, 12, 12], fill=(160, 110, 240, 255))
        d.ellipse([4, 4, 11, 11], fill=(8, 6, 14, 255))
        d.line([(1, 10), (5, 8), (10, 7), (14, 5)], fill=(225, 200, 255, 255))
        d.point((6, 6), fill=(60, 50, 80, 255))
        for x, y in ((1, 3), (13, 12), (14, 2)):
            d.point((x, y), fill=(140, 140, 150, 255))
    return outlined(f)


def precision_actuator():
    """精密アクチュエーター: 鋼の歯車と、そこから斜め上へ伸びるピストンの腕。継ぎ目に橙の警告色、軸は光る。
    縁取りを含めて枠の内側に1マスの余白が残るよう、絵は 2〜13 の範囲に収める。"""
    def f(d):
        steel, dark, hi = (150, 158, 172, 255), (70, 76, 90, 255), (214, 220, 230, 255)
        orange = (240, 140, 60, 255)
        # 歯車（左下）
        d.ellipse([3, 6, 9, 12], fill=steel)
        for x, y in ((6, 5), (6, 13), (2, 9), (10, 9), (3, 7), (9, 7), (3, 11), (9, 11)):
            d.point((x, y), fill=steel)
        d.ellipse([4, 7, 8, 11], fill=dark)
        d.ellipse([5, 8, 7, 10], fill=(255, 200, 120, 255))
        # ピストンの腕（右上へ）
        d.line([(7, 8), (12, 3)], fill=dark, width=3)
        d.line([(8, 7), (11, 4)], fill=hi)
        d.rectangle([9, 5, 10, 6], fill=orange)
        d.rectangle([11, 2, 13, 4], fill=steel)
        d.point((12, 3), fill=(255, 255, 255, 255))
    return outlined(f)


def facility_reconstructor():
    """施設再構築装置（0.23.0）: 黄ばんだ遺構パネルの筐体に銅の帯と角金具、正面にクリスタルメモリの六角の窓。
    上の投影口の上に、段のある施設の形が半透明の光で浮かぶ（稜線は明るい）。
    投影は輪郭線を付けずに後から重ねる（細い線が太らないように）。"""
    panel, copper, steel = (226, 220, 198), (206, 126, 78), (70, 76, 90)
    cyan = (110, 220, 255)

    def f(d):
        d.rectangle([3, 9, 12, 14], fill=rgba(panel))
        d.line([(3, 9), (12, 9)], fill=rgba(copper))                    # 銅の帯
        d.line([(3, 14), (12, 14)], fill=rgba(darken(panel, 0.25)))
        for x in (3, 12):                                                # 角金具（アクチュエーターの継ぎ手）
            d.point((x, 10), fill=rgba(darken(copper, 0.15)))
            d.point((x, 13), fill=rgba(steel))
        d.rectangle([6, 7, 9, 8], fill=rgba(steel))                      # 投影口
        d.line([(7, 7), (8, 7)], fill=rgba(cyan))
        # クリスタルメモリの窓
        d.polygon([(7, 10), (8, 10), (9, 11), (9, 12), (8, 13), (7, 13), (6, 12), (6, 11)], fill=rgba(darken(cyan, 0.35)))
        d.line([(7, 11), (8, 11)], fill=rgba(cyan))
        d.point((7, 12), fill=rgba(lighten(cyan, 0.4)))
        d.point((7, 10), fill=(255, 255, 255, 255))

    im = outlined(f)
    d = ImageDraw.Draw(im)
    px = im.load()
    # 投影: 施設の形（左の棟・中央の塔・右の棟）を半透明の光で満たし、稜線を明るく描く。投影口の上に浮かぶ
    shape = [(3, 5), (3, 3), (5, 3), (5, 0), (10, 0), (10, 2), (12, 2), (12, 5)]
    d.polygon(shape, fill=rgba(cyan, 90))
    d.line(shape + [shape[0]], fill=rgba(lighten(cyan, 0.35), 235))
    # 組み上がりかけの階の線（塔の中と右の棟）
    for seg in (((6, 2), (9, 2)), ((11, 4), (11, 4)), ((4, 4), (4, 4))):
        d.line(seg, fill=rgba(cyan, 170))
    # 投影口から立ちのぼる光
    for x in (7, 8):
        px[x, 6] = rgba(cyan, 160)
    return im


def facility_imprinter(glow):
    """施設転写機（0.27.0）: 上に座標の記録を読む六角の結晶（段階の色）、その下の黄ばんだ遺構パネルの投影器と銅の帯、
    下へ伸びて地面（茶の線）に刺さる鋼の杭。地面の下に、生む施設の形が段階の色の半透明の光で浮かぶ（中央の 14×14 に収める）。"""
    panel, copper, steel = (226, 220, 198), (206, 126, 78), (96, 102, 116)
    glow = tuple(glow[:3])

    def f(d):
        # 結晶（座標の記録）
        d.polygon([(7, 2), (8, 2), (9, 3), (9, 4), (8, 5), (7, 5), (6, 4), (6, 3)], fill=rgba(darken(glow, 0.3)))
        d.line([(7, 3), (8, 3)], fill=rgba(lighten(glow, 0.45)))
        d.point((7, 3), fill=(255, 255, 255, 255))
        # 投影器の筐体と銅の帯
        d.rectangle([4, 6, 11, 8], fill=rgba(panel))
        d.line([(4, 6), (11, 6)], fill=rgba(copper))
        d.line([(4, 8), (11, 8)], fill=rgba(darken(panel, 0.25)))
        d.point((5, 7), fill=rgba(glow))
        d.point((10, 7), fill=rgba(glow))
        # 杭
        d.rectangle([7, 9, 8, 11], fill=rgba(steel))
        d.point((7, 12), fill=rgba(darken(steel, 0.2)))

    im = outlined(f)
    d = ImageDraw.Draw(im)
    # 地面の線と、その下に浮かぶ施設の影（輪郭線を付けずに重ねる）
    d.line([(2, 11), (5, 11)], fill=(120, 92, 60, 255))
    d.line([(10, 11), (13, 11)], fill=(120, 92, 60, 255))
    shape = [(2, 14), (2, 13), (4, 13), (4, 12), (11, 12), (11, 13), (13, 13), (13, 14)]
    d.polygon(shape, fill=rgba(glow, 80))
    d.line(shape + [shape[0]], fill=rgba(lighten(glow, 0.3), 210))
    return im


def afterglow_wings():
    """残光の翼: 左右へ広げた一対の天使の翼（中央に寄せて描く）。前縁は中央の付け根から外上へ反り上がり、
    そこから白い風切羽が一枚ずつ下へ垂れる（羽根の先のあいだが透けて、扇のように見える）。羽根の先は淡い水色に光る。"""
    im, d = new()
    white = (255, 255, 255, 255)
    shade = (206, 222, 244, 255)
    glow = (130, 222, 255, 255)
    for side in (-1, 1):
        def X(x):
            return 7.5 + side * (x + 0.5)
        # 前縁: 付け根 (0, 9) から外上の (6, 3) へ
        edge = [(0, 9), (1, 8), (2, 7), (3, 6), (4, 5), (5, 4), (6, 3)]
        # 風切羽: 前縁の各点から下（少し外）へ。外ほど長い
        for i, (ex, ey) in enumerate(edge[1:], start=1):
            length = 3 + (i + 1) // 2
            for k in range(1, length + 1):
                x = ex + (k * i) // 12
                y = ey + k
                if y > 14:
                    break
                c = glow if k == length else (shade if (k + i) % 3 == 0 else white)
                d.point((X(x), y), fill=c)
                if k < length and x > 0:
                    d.point((X(x - 1), y), fill=shade)         # 羽根の内側の重なり（ふっくら見せる）
        for ex, ey in edge:
            d.point((X(ex), ey), fill=white)
        d.point((X(6), 3), fill=glow)
    return im


def confinement_ring():
    """磁気閉じ込め環: 銀の隕鉄の芯に、赤紫のトポロジカル導線を巻いた輪。"""
    def f(d):
        d.ellipse([2, 3, 13, 12], fill=(150, 154, 164, 255))
        d.ellipse([5, 5, 10, 10], fill=(0, 0, 0, 0))
        for a in range(0, 360, 40):
            x = 7.5 + 5 * math.cos(math.radians(a))
            y = 7.5 + 4.2 * math.sin(math.radians(a))
            d.point((round(x), round(y)), fill=(220, 120, 255, 255))
        d.arc([2, 3, 13, 12], 200, 300, fill=(230, 236, 246, 255))
    return outlined(f)


def tracks(c):
    def f(d):
        for k, a in enumerate((0.3, 1.5, 2.7, 3.9, 5.1)):
            d.line([(8, 8), (8 + 6 * math.cos(a), 8 + 6 * math.sin(a))], fill=rgba(lighten(c, k * 0.1)))
        d.point((8, 8), fill=(255, 255, 255, 255))
    return outlined(f)


def magnet():
    return outlined(lambda d: (d.rectangle([4, 2, 11, 13], fill=(208, 70, 70, 255)), d.rectangle([6, 4, 9, 11], fill=(240, 120, 120, 255)),
                               d.rectangle([7, 5, 8, 10], fill=(255, 255, 255, 255))))


def bottle():
    return outlined(lambda d: (d.rectangle([6, 2, 9, 3], fill=(150, 156, 164, 255)), d.ellipse([3, 4, 12, 13], fill=(220, 236, 246, 120)),
                               d.line([(3, 7), (12, 7)], fill=(190, 118, 66, 255)), d.line([(3, 11), (12, 11)], fill=(190, 118, 66, 255)),
                               d.rectangle([7, 8, 8, 9], fill=(200, 120, 255, 255))))


def drink_can(body, top, label):
    """飲み物の缶（真ん中に立つ円筒）: 銀のふちと飲み口、胴の色、帯の模様。輪郭は胴の色を濃くした色。"""
    def f(d):
        d.rectangle([5, 3, 10, 13], fill=rgba(body))
        d.rectangle([5, 3, 10, 4], fill=(200, 204, 212, 255))           # 上のふち
        d.point((7, 3), fill=(120, 124, 132, 255))                       # 飲み口
        d.rectangle([5, 13, 10, 13], fill=(170, 174, 182, 255))          # 下のふち
        d.rectangle([5, 7, 10, 9], fill=rgba(top))                       # 帯
        d.point((6, 8), fill=rgba(label))
        d.line([(6, 5), (6, 12)], fill=rgba(lighten(body, 0.35)))       # 光
    return outlined(f)


def coffee_bottle():
    """瓶のコーヒー: ガラス瓶に、こげ茶のコーヒーと、白い湯気の点。"""
    def f(d):
        d.rectangle([7, 2, 8, 4], fill=(150, 156, 164, 255))             # 口
        d.rectangle([5, 5, 10, 13], fill=(196, 216, 228, 150))           # ガラス
        d.rectangle([5, 8, 10, 13], fill=(92, 54, 32, 255))              # コーヒー
        d.line([(5, 8), (10, 8)], fill=(132, 84, 52, 255))               # 液面
        d.line([(6, 6), (6, 12)], fill=(236, 244, 250, 180))             # ガラスの光
    return outlined(f)


def unit(body, lamp, broken=False):
    def f(d):
        d.rectangle([2, 3, 13, 12], fill=rgba(body))
        d.rectangle([4, 5, 11, 8], fill=(30, 38, 48, 255))
        d.rectangle([5, 6, 10, 7], fill=rgba(lamp))
        for x in (4, 7, 10):
            d.point((x, 10), fill=rgba(darken(body, 0.3)))
        if broken:
            d.line([(3, 4), (7, 8), (6, 11)], fill=(40, 40, 46, 255))
    return outlined(f)


def seed_item(c, ring=None):
    def f(d):
        d.polygon([(8, 2), (11, 6), (10, 12), (6, 12), (5, 6)], fill=rgba(c))
        d.line([(8, 3), (8, 11)], fill=rgba(lighten(c, 0.3)))
        if ring:
            d.ellipse([2, 6, 13, 9], outline=rgba(ring))
    return outlined(f)


def belt(body, core):
    return outlined(lambda d: (d.rectangle([1, 6, 14, 9], fill=rgba(body)), d.ellipse([5, 4, 10, 11], fill=rgba(darken(body, 0.2))),
                               d.ellipse([6, 6, 9, 9], fill=rgba(core))))


def star(core, rays):
    def f(d):
        for k in range(8):
            a = k * math.pi / 4
            r = 5 if k % 2 == 0 else 4
            d.line([(8, 8), (8 + r * math.cos(a), 8 + r * math.sin(a))], fill=rgba(rays))
        d.ellipse([5, 5, 10, 10], fill=rgba(core))
        d.point((7, 6), fill=(255, 255, 255, 255))
    return outlined(f)


def shell_sphere():
    return outlined(lambda d: (d.ellipse([3, 3, 12, 12], fill=(16, 16, 22, 255)), d.arc([3, 3, 12, 12], 200, 340, fill=(236, 238, 240, 255)),
                               d.line([(8, 3), (8, 12)], fill=(80, 80, 96, 255))))


# コンパスの色: (外枠, 縁, 文字盤, 目盛り, 針の先, 針の尾)
EXPLORER_COMPASS = ((236, 238, 240), (190, 118, 66), (30, 40, 52), (110, 205, 238), (255, 110, 80), (210, 214, 222))
# 隕石コンパス: 焼けた隕鉄の枠に、星屑の光る目盛りと針
METEOR_COMPASS = ((92, 88, 94), (52, 46, 50), (20, 18, 30), (190, 160, 255), (150, 225, 255), (170, 150, 200))


def compass_frame(angle, palette=EXPLORER_COMPASS):
    """コンパスの1コマ（angle は 0〜1、北が上）。"""
    body, rim, face, mark, tip, tail = palette
    tip = tip + (255,)
    im, d = new()
    d.ellipse([1, 1, 14, 14], fill=body + (255,), outline=rim + (255,))
    d.ellipse([3, 3, 12, 12], fill=face + (255,))
    if palette is METEOR_COMPASS:
        # 枠の焼けた筋と、文字盤の星屑の粒
        d.arc([1, 1, 14, 14], 200, 260, fill=(130, 110, 100, 255))
        d.point((5, 9), fill=(120, 110, 170, 255))
        d.point((10, 5), fill=(120, 110, 170, 255))
    for k in range(4):
        a = k * math.pi / 2
        d.point((7.5 + 4.5 * math.cos(a), 7.5 + 4.5 * math.sin(a)), fill=mark + (255,))
    # 針: ドットを数点打つだけだと、斜めの向きで途切れる。画素ごとに、針（中心から先へ細くなる線分）に
    # どれだけ覆われるかを 4×4 の点で数え、半分近く覆われていれば塗る（どの向きでも途切れない）
    a = angle * 2 * math.pi - math.pi / 2
    dx, dy = math.cos(a), math.sin(a)
    px = im.load()

    def coverage(x, y, length, width):
        hit = 0
        for sx in range(4):
            for sy in range(4):
                qx = x + (sx + 0.5) / 4 - 8
                qy = y + (sy + 0.5) / 4 - 8
                t = qx * dx + qy * dy                     # 針の向きに沿った位置
                n = abs(-qx * dy + qy * dx)               # 針からの距離
                if 0 <= t <= length and n <= width * (1 - 0.6 * t / length):
                    hit += 1
        return hit / 16

    # 真上・真下・真左・真右のときは、針の軸が画素の境目に重なって2ドットの太さになるので、
    # 先端の2ドットぶんは片側だけ残して細く尖らせる
    cardinal = abs(angle * 4 - round(angle * 4)) < 1 / 16
    for y in range(3, 13):
        for x in range(3, 13):
            if coverage(x, y, 4.6, 0.75) >= 0.3:
                qx, qy = x + 0.5 - 8, y + 0.5 - 8
                along = qx * dx + qy * dy
                side = -qx * dy + qy * dx
                if cardinal and along > 4.6 - 2.2 and side > 0:
                    continue
                px[x, y] = tip                            # 指す先
    dx, dy = -dx, -dy
    for y in range(3, 13):
        for x in range(3, 13):
            if px[x, y] != tip and coverage(x, y, 3.0, 0.6) >= 0.3:
                px[x, y] = tail + (255,)                  # 反対側の尾
    return im


T1, T2, T3, T4, T5 = (TIERS[i]['glow'] for i in range(1, 6))
COPPER = (206, 126, 78)
STEEL = (172, 178, 188)

ITEM_ART = {
    # 0.25.0: 誘引触媒（ひし形の結晶。tools/raid_art.py）
    'lure_catalyst_2': lambda: __import__('raid_art').lure_catalyst(2, 16),
    'lure_catalyst_3': lambda: __import__('raid_art').lure_catalyst(3, 16),
    'lure_catalyst_4': lambda: __import__('raid_art').lure_catalyst(4, 16),
    'lure_catalyst_5': lambda: __import__('raid_art').lure_catalyst(5, 16),
    'collapsar_billet': lambda: __import__('jet_forge_assets').collapsar_billet(),
    'canned_soda': lambda: drink_can((70, 150, 255), (236, 244, 252), (70, 150, 255)),
    'sports_drink': lambda: drink_can((240, 244, 248), (60, 120, 220), (240, 244, 248)),
    'energy_drink': lambda: drink_can((250, 206, 40), (40, 40, 44), (250, 206, 40)),
    'coffee': lambda: coffee_bottle(),
    'steel_blend': steel_blend,
    'steel_ingot': lambda: vcenter(ingot(STEEL)),
    'unfired_ceramic': lambda: plate((190, 178, 164)),
    'white_ceramic_composite': lambda: plate((236, 238, 240)),
    'basic_circuit': lambda: circuit((60, 120, 90), (40, 44, 52), COPPER),
    'handbook': lambda: book((40, 90, 130), T1),
    'holo_projector': lambda: device((220, 224, 230), (40, 70, 90), T1),
    'explorer_compass': lambda: compass_frame(0.0),
    'meteor_compass': lambda: compass_frame(0.0, METEOR_COMPASS),
    'thermocouple_module': lambda: module((220, 224, 230), (255, 130, 90)),
    'basic_frame': lambda: frame(STEEL, (236, 238, 240)),
    'wormhole_mouth_casing': lambda: frame((58, 48, 82), (214, 144, 255)),
    'raw_meteoric_iron': raw_meteoric_iron,
    'meteoric_iron_ingot': lambda: vcenter(meteoric_ingot()),
    'stardust': lambda: center(stardust()),
    'fulgurite': fulgurite,
    'pressure_crystal': lambda: pressure_gem(),
    'void_dust': void_dust,
    'coolant_cartridge': lambda: center(shrink(coolant_cartridge(), 'y')),
    'empty_coolant_cartridge': lambda: center(shrink(empty_coolant_cartridge(), 'y')),
    'helium_cartridge': lambda: center(shrink(helium_cartridge(), 'y')),
    'fluid_canister': fluid_canister,
    'limestone_powder': lambda: center(shrink(limestone_powder(), 'x')),
    'carbon_dust': lambda: center(shrink(carbon_dust(), 'x')),
    'zinc_dust': lambda: center(shrink(zinc_dust(), 'x')),
    'zinc_ingot': lambda: vcenter(zinc_ingot()),
    'bismuth_ingot': lambda: vcenter(bismuth_ingot()),
    'nihonium': nihonium,
    'nihonium_ingot': lambda: vcenter(nihonium_ingot()),
    'nihonium_plate': lambda: plate(NIHONIUM, stripes=2, accent=NIHONIUM_GLOW),
    'nihonium_frame': lambda: frame(NIHONIUM, NIHONIUM_GLOW),
    'unfired_phosphor': lambda: center(shrink(unfired_phosphor(), 'x')),
    'unfired_teacup': lambda: vcenter(unfired_teacup()),
    'phase_sync_plate': phase_sync_plate,
    'degenerate_precursor': lambda: center(degenerate_precursor()),
    'confinement_ring': confinement_ring,
    'sentinel_core': sentinel_core,
    'afterglow_wings': afterglow_wings,
    'degenerate_nucleus': degenerate_nucleus,
    'steel_plate': lambda: plate(STEEL),
    'ceramic_substrate': lambda: plate((236, 238, 240), 3, COPPER),
    'blank_data_card': lambda: card((200, 206, 214), blank=True),
    'data_card_observation_log': lambda: card(T1),
    'data_card_quantum_fragment': lambda: card(T3),
    'data_card_culture_data': lambda: card(T4),
    'mass_pellet': mass_pellet,
    'superconducting_coil': lambda: coil(COPPER, (200, 230, 250)),
    'superconducting_wire': lambda: spool((150, 210, 240)),
    'muon_bundle': lambda: tracks(T2),
    'muon_catalyst': lambda: crystal_cluster((96, 140, 236), mark=(200, 230, 255)),
    'bose_condensate_catalyst': lambda: crystal_cluster((110, 220, 236), mark=(255, 255, 255)),
    'time_crystal_catalyst': lambda: crystal_cluster((250, 182, 84), mark=(255, 250, 220)),
    'time_crystal_module': lambda: module((236, 238, 244), (250, 182, 84)),
    'awakening_record_core': lambda: crystal_cluster((176, 120, 255), mark=(255, 230, 255), star=True),
    'awakening_echo_core': lambda: crystal_cluster((112, 214, 255), mark=(230, 250, 255), star=True),
    'awakening_gravity_core': lambda: crystal_cluster((236, 96, 132), mark=(255, 225, 235), star=True),
    'awakening_ergosphere_core': lambda: crystal_cluster((140, 104, 250), mark=(240, 228, 255), star=True),
    'awakening_foundry_core': lambda: crystal_cluster((246, 136, 64), mark=(255, 236, 214), star=True),
    'precision_actuator': precision_actuator,
    'fusion_circuit': fusion_circuit,
    'awakening_fusion_core': lambda: crystal_cluster((150, 236, 246), mark=(244, 254, 255), star=True),
    'portable_jammer': portable_jammer,
    'echo_chapter': lambda: scroll((232, 246, 255), (80, 196, 240)),
    'gravity_chapter': lambda: scroll((236, 226, 250), (140, 90, 230)),
    'horizon_chapter': lambda: scroll((242, 242, 255), (150, 190, 255)),
    'ergosphere_chapter': lambda: scroll((226, 216, 246), (110, 70, 210)),
    'terminus_record': lambda: book((34, 26, 54), (255, 210, 120)),
    'archivist_halo': lambda: torus((255, 210, 120), (255, 246, 214)),
    'spent_muon_catalyst': lambda: crystal_cluster((96, 140, 236), spent=True),
    'spent_bose_condensate_catalyst': lambda: crystal_cluster((110, 220, 236), spent=True),
    'spent_time_crystal_catalyst': lambda: crystal_cluster((250, 182, 84), spent=True),
    'monopole_upgrade': lambda: circuit((60, 50, 90), (200, 70, 70), (190, 160, 255)),
    'quantum_computing_module': lambda: circuit((70, 56, 110), (30, 24, 50), T3),
    'entangled_element': lambda: outlined(lambda d: (d.ellipse([1, 4, 7, 10], fill=rgba(T3)), d.ellipse([8, 5, 14, 11], fill=rgba(lighten(T3, 0.2))),
                                                    d.line([(7, 7), (8, 8)], fill=(255, 255, 255, 255)))),
    'cold_atoms': lambda: cloud((150, 220, 255)),
    'optical_lattice_substrate': lambda: plate((210, 200, 240), 4, T3),
    'neutrino_scanner': lambda: device((60, 54, 90), (180, 140, 255)),
    'inertial_control_gauntlet': lambda: glove((220, 224, 230)),
    'degenerate_matter_shell': shell_sphere,
    'exotic_matter': lambda: blob((60, 20, 80), (220, 160, 255)),
    'toroidal_magnetic_coil': lambda: torus(COPPER, T2),
    'magnetic_bottle': bottle,
    'gravity_field_stabilizer': lambda: module((40, 40, 50), (255, 255, 255)),
    'hawking_collector': lambda: module((30, 30, 40), (255, 140, 80)),
    'jet_collector': lambda: module((30, 30, 40), (120, 220, 255)),
    'ergosphere_ring': lambda: torus((30, 30, 40), (220, 188, 108)),
    'jet_condensate': lambda: vial((120, 220, 255), glow=True),
    'artificial_star_core': lambda: star((255, 220, 120), (255, 180, 80)),
    'hawking_condensate': lambda: vial((255, 140, 80), glow=True),
    'metric_drive': lambda: belt((40, 40, 50), (200, 160, 255)),
    'graviton_manipulator': lambda: glove((44, 44, 54), orb=(10, 10, 14), accent_c=(220, 188, 108)),
    'observation_log': lambda: scroll((230, 222, 200), (90, 110, 130)),
    'degraded_control_unit': lambda: unit((180, 170, 150), (90, 60, 50), broken=True),
    'control_unit': lambda: unit((236, 238, 240), T1),
    'quantum_data_fragment': lambda: scroll((220, 214, 240), T3, torn=True),
    'degraded_cold_atom_trap': lambda: unit((170, 176, 186), (60, 70, 90), broken=True),
    'cold_atom_trap': lambda: unit((210, 230, 246), (150, 220, 255)),
    'degraded_time_crystal_seed': lambda: seed_item((150, 120, 90)),
    'time_crystal_seed': lambda: seed_item((255, 190, 90)),
    'culture_data': lambda: scroll((236, 226, 200), T4),
    'degraded_anomaly_sample': lambda: vial((90, 80, 100)),
    'anomaly_sample': lambda: vial((60, 20, 80), glow=True),
    'magnetic_monopole': magnet,
    'crystal_memory': crystal_memory,
    'decoded_record': lambda: tablet(T1),
    'facility_reconstructor': facility_reconstructor,
    # 0.27.0 施設転写機: 段階の色の光で、地面に打ち込む杭と、下に浮かぶ施設の影
    **{f'facility_imprinter_{t}': (lambda t=t: facility_imprinter(TIERS[t]['glow'])) for t in range(2, 6)},
    'creative_catalyst': lambda: crystal_cluster((255, 120, 255), mark=(255, 255, 255)),
    'shield_permit': lambda: permit_card(),
    'empty_black_hole_vessel': lambda: vessel(None),
    'micro_black_hole_vessel': lambda: vessel((200, 140, 255)),
    'black_hole_bomb': lambda: bomb_item(),
    'settings_card': lambda: settings_card(),
    'relocation_wrench': lambda: relocation_wrench(),
    'builder_wand': lambda: outlined(lambda d: (d.line([(3, 12), (10, 5)], fill=(150, 110, 70, 255), width=2),
                                               d.ellipse([10, 2, 13, 5], fill=(255, 120, 255, 255)))),
    'neutrino_scanner_module_2': lambda: neutrino_module(2),
    'neutrino_scanner_module_3': lambda: neutrino_module(3),
    'magnetic_key': lambda: seal_key(1),
    'quantum_key': lambda: seal_key(2),
    'temporal_key': lambda: seal_key(3),
    'singularity_key': lambda: seal_key(4),
    'overclock_chip': lambda: overclock_chip(),
    'assembly_stock_upgrade': lambda: assembly_stock_upgrade(),
    'capacity_upgrade_1': lambda: capacity_upgrade(1),
    'capacity_upgrade_2': lambda: capacity_upgrade(2),
    'capacity_upgrade_3': lambda: capacity_upgrade(3),
    'gravity_boots': lambda: gravity_boots(),
    'catalyst_stabilizer': lambda: catalyst_stabilizer(),
    'dimensional_pocket': lambda: dimensional_pocket(),
    'sealed_record': lambda: sealed_record(),
}

# ---------------------------------------------------------------- 封印コンテナと鍵

# 封印の段階の色（鍵の芯・コンテナの継ぎ目の光）。Java の SealedContainerRenderer と同じ値
SEAL_COLORS = {1: (110, 205, 238), 2: (190, 160, 255), 3: (250, 182, 84), 4: (255, 110, 150)}


def seal_key(tier):
    """封印コンテナの鍵: 白い持ち手と、段階の色に光る差し込み部（段が増えるほど歯が多い）。"""
    im, d = new()
    c = SEAL_COLORS[tier]
    d.rounded_rectangle([1, 5, 7, 11], radius=2, fill=(232, 236, 240, 255), outline=(120, 126, 140, 255))
    d.rectangle([3, 7, 5, 9], fill=rgba(c))
    d.rectangle([7, 7, 14, 9], fill=(150, 156, 170, 255))
    d.line([(8, 8), (14, 8)], fill=rgba(c))
    for k in range(tier):
        d.point((13 - k * 2, 10), fill=(120, 126, 140, 255))
    d.point((2, 6), fill=(255, 255, 255, 255))
    return im


def assembly_stock_upgrade():
    """Four copper storage drawers in a steel cartridge."""
    im, d = new()
    d.rectangle([2, 2, 13, 13], fill=(47, 55, 66), outline=(159, 178, 190))
    for x in (4, 8):
        for y in (4, 8):
            d.rectangle([x, y, x + 2, y + 2], fill=(160, 95, 53))
            d.line([x, y, x + 2, y], fill=(250, 193, 114))
    d.line([5, 14, 10, 14], fill=(183, 151, 87))
    return im


def capacity_upgrade(tier):
    """A capacitor cartridge with one, two or three illuminated charge cells."""
    im, d = new()
    color = ((70, 175, 240), (175, 120, 250), (245, 190, 70))[tier - 1]
    d.rectangle([2, 3, 13, 12], fill=(42, 48, 60, 255), outline=(170, 185, 200, 255))
    d.rectangle([5, 1, 10, 2], fill=(195, 185, 140, 255))
    for i in range(3):
        d.rectangle([4 + i * 3, 5, 5 + i * 3, 10], fill=rgba(color if i < tier else (65, 75, 85)))
    d.point((3, 4), fill=(255, 255, 255, 255))
    return im


def overclock_chip():
    """オーバークロック・チップ: 熱で赤く光るチップと放熱フィン。"""
    im, d = new()
    d.rectangle([3, 3, 12, 12], fill=(40, 40, 50, 255), outline=(120, 126, 140, 255))
    for x in range(4, 12, 2):
        d.line([(x, 1), (x, 2)], fill=(200, 180, 120, 255))
        d.line([(x, 13), (x, 14)], fill=(200, 180, 120, 255))
    d.rectangle([5, 5, 10, 10], fill=(255, 110, 60, 255))
    d.rectangle([6, 6, 9, 9], fill=(255, 220, 120, 255))
    d.point((7, 7), fill=(255, 255, 255, 255))
    return im


def gravity_boots():
    """重力ブーツ（0.21.0 で描き直した）: バニラのブーツと同じく、白い装甲のブーツを左右に2足（つま先は外へ）。
    すねに水色の発光の帯、黒い靴底。2足の間は透明に抜き、内側の縁は陰の色。輪郭を含めて14×14以内で、上下左右の真ん中に置く。"""
    armor, armor_sh, sole, blue = (232, 236, 242), (192, 200, 214), (58, 62, 76), (110, 205, 238)
    top = 5

    def f(d):
        for side in (0, 1):
            sx = 4 if side == 0 else 9                                     # すねの左端
            fx0, fx1 = (2, 6) if side == 0 else (9, 13)                    # 足の左右
            inner = 6 if side == 0 else 9
            d.rectangle([sx, top, sx + 2, 10], fill=rgba(armor))          # すね
            d.rectangle([fx0, 10, fx1, 11], fill=rgba(armor))             # 足
            d.line([(fx0, 12), (fx1, 12)], fill=rgba(sole))               # 靴底
            d.line([(inner, top), (inner, 11)], fill=rgba(armor_sh))      # 内側の陰
            d.line([(fx0, 11), (fx1, 11)], fill=rgba(armor_sh))
            d.line([(sx, top + 1), (sx + 2, top + 1)], fill=rgba(blue))   # すねの帯
            d.point((sx, top + 2), fill=(255, 255, 255, 255))
    im = outlined(f, **SOFT_EDGE)
    for x in (7, 8):                                                       # 2足の間（輪郭で埋まる）を抜く
        for y in range(16):
            im.putpixel((x, y), (0, 0, 0, 0))
    box = im.getbbox()
    w, h = box[2] - box[0], box[3] - box[1]
    assert w <= 14 and h <= 14, (w, h)
    out = Image.new('RGBA', (16, 16), (0, 0, 0, 0))
    out.paste(im.crop(box), ((16 - w) // 2, (16 - h) // 2))
    return out


def catalyst_stabilizer():
    """触媒安定化剤: 金の口金の小瓶に、金色に光る液。"""
    im, d = new()
    d.rectangle([6, 1, 9, 3], fill=(220, 188, 108, 255))
    d.ellipse([3, 4, 12, 14], fill=(230, 236, 244, 110), outline=(150, 160, 175, 255))
    d.ellipse([4, 8, 11, 13], fill=(250, 200, 90, 255))
    d.point((6, 9), fill=(255, 255, 220, 255))
    d.point((5, 6), fill=(255, 255, 255, 220))
    return im


def dimensional_pocket():
    """次元ポケット: 黒い小袋の口に、紫に渦巻く空間。"""
    im, d = new()
    d.polygon([(3, 5), (12, 5), (13, 14), (2, 14)], fill=(44, 40, 56, 255), outline=(120, 110, 150, 255))
    d.rectangle([3, 3, 12, 5], fill=(220, 188, 108, 255))
    d.ellipse([5, 7, 10, 12], fill=(20, 10, 30, 255), outline=(190, 140, 255, 255))
    d.point((7, 9), fill=(255, 255, 255, 255))
    d.point((9, 10), fill=(190, 140, 255, 255))
    return im


def sealed_record():
    """封印記録: 黒い記録板に、桃色の封印の帯。"""
    im = tablet((255, 110, 150))
    d = ImageDraw.Draw(im)
    d.line([(2, 8), (13, 8)], fill=(255, 110, 150, 255))
    d.point((7, 8), fill=(255, 255, 255, 255))
    return im


def sealed_container_side(tier):
    """封印コンテナの側面: 白いカプセルの外装と縦の継ぎ目。継ぎ目の芯は段階の色（描画で光らせる）。"""
    c = SEAL_COLORS[tier]
    im, d = new(fill=(230, 233, 237, 255))
    d.rectangle([0, 0, 15, 15], outline=(196, 200, 206, 255))
    d.line([(0, 2), (15, 2)], fill=(196, 200, 206, 255))
    d.line([(0, 13), (15, 13)], fill=(196, 200, 206, 255))
    for x in (3, 12):
        d.line([(x, 3), (x, 12)], fill=(150, 156, 166, 255))
    d.line([(7, 4), (7, 11)], fill=rgba(darken(c, 0.15)))
    d.line([(8, 4), (8, 11)], fill=rgba(c))
    for y in (5, 10):
        d.point([(5, y), (10, y)], fill=(170, 176, 186, 255))
    return weather_existing(im, seed=tier, strength=0.04)


def sealed_container_base():
    """封印コンテナの台座: 暗い金属の縁取り。"""
    im, d = new(fill=(52, 56, 64, 255))
    d.rectangle([0, 0, 15, 15], outline=(80, 86, 96, 255))
    for x in range(1, 15, 3):
        d.line([(x, 1), (x, 14)], fill=(44, 48, 55, 255))
    return im


def sealed_container_lid(tier):
    """蓋（4枚の板で1つ）。ブロックの中のドットの位置そのままに貼る（板は x・z とも 1〜8 と 8〜15、厚さは y 13〜15）。
    天面: 外周の縁と、十字の合わせ目、板ごとの段階の色の筋、中央の留め具。行1〜2は板の側面にも使う（縁の帯）。"""
    c = SEAL_COLORS[tier]
    white, rim, seam = (236, 239, 243), (190, 194, 200), (120, 126, 136)
    im, d = new(fill=rgba(white))
    # 外周の縁（側面の2段もここを使う）
    d.rectangle([1, 1, 14, 14], outline=rgba(rim))
    d.rectangle([2, 2, 13, 13], outline=rgba(lighten(white, 0.4)))
    d.line([(1, 2), (14, 2)], fill=rgba(darken(c, 0.1)))
    # 十字の合わせ目（4枚の板の境目）
    d.line([(7, 1), (7, 14)], fill=rgba(seam))
    d.line([(8, 1), (8, 14)], fill=rgba(darken(white, 0.12)))
    d.line([(1, 7), (14, 7)], fill=rgba(seam))
    d.line([(1, 8), (14, 8)], fill=rgba(darken(white, 0.12)))
    # 板ごとの段階の色の筋（外の角へ向かう）
    for x0, y0, dx, dy in ((3, 3, 1, 1), (12, 3, -1, 1), (3, 12, 1, -1), (12, 12, -1, -1)):
        d.line([(x0, y0), (x0 + 2 * dx, y0 + 2 * dy)], fill=rgba(c))
    # 中央の留め具
    d.rectangle([6, 6, 9, 9], fill=(200, 204, 212, 255), outline=(170, 176, 186, 255))
    d.point([(7, 7), (8, 8)], fill=rgba(lighten(c, 0.3)))
    return im


def sealed_container_inner():
    """コンテナの内側: 冷えた暗い金属と、底の光る輪。"""
    im, d = new(fill=(34, 38, 46, 255))
    d.rectangle([0, 0, 15, 15], outline=(60, 66, 76, 255))
    d.ellipse([3, 3, 12, 12], outline=(90, 150, 180, 255))
    return im


def gravity_boots_layer():
    """重力ブーツを履いたときの絵（防具の1枚目、64×32）。0.21.0: アイテムの絵（白い装甲・すねの水色の帯・黒い靴底）に合わせ、
    高さはバニラの革のブーツと同じ（脚の側面の下6段 v=26〜31 と、足の裏の面）。"""
    from PIL import Image
    im = Image.new('RGBA', (64, 32), (0, 0, 0, 0))
    d = ImageDraw.Draw(im)
    armor, armor_sh, sole, blue = (232, 236, 242), (192, 200, 214), (58, 62, 76), (110, 205, 238)
    # 脚の展開図: 側面は v=20〜31（右 u0〜3・前 u4〜7・左 u8〜11・後ろ u12〜15）、足の裏は u8〜11, v16〜19
    d.rectangle([0, 26, 15, 31], fill=rgba(armor))
    d.line([(0, 26), (15, 26)], fill=rgba(armor_sh))        # 履き口
    d.line([(0, 27), (15, 27)], fill=rgba(blue))            # すねの帯
    d.line([(0, 30), (15, 30)], fill=rgba(armor_sh))        # 足の陰
    d.line([(0, 31), (15, 31)], fill=rgba(sole))            # 靴底
    d.rectangle([12, 28, 15, 29], fill=rgba(armor_sh))      # 後ろは陰
    d.point((4, 28), fill=(255, 255, 255, 255))             # 前の光
    d.rectangle([8, 16, 11, 19], fill=rgba(sole))           # 足の裏
    return im


def vessel(ring):
    """BH格納容器: 鋼の枠に収まった球。中にブラックホールがあれば黒い芯と紫の輪。"""
    im, d = new()
    d.ellipse([3, 3, 12, 12], fill=(200, 220, 236, 90) if ring is None else (30, 18, 44, 255), outline=(150, 160, 175, 255))
    if ring is not None:
        d.ellipse([5, 7, 10, 9], outline=rgba(ring))
        d.ellipse([6, 6, 9, 9], fill=(4, 2, 8, 255))
        d.point((8, 7), fill=(255, 255, 255, 255))
    else:
        d.point((5, 5), fill=(255, 255, 255, 200))
    for x in (2, 13):
        d.line([(x, 4), (x, 11)], fill=(120, 126, 140, 255))
    d.line([(4, 2), (11, 2)], fill=(120, 126, 140, 255))
    d.line([(4, 13), (11, 13)], fill=(120, 126, 140, 255))
    for x, y in ((3, 3), (12, 3), (3, 12), (12, 12)):
        d.point((x, y), fill=(220, 188, 108, 255))
    return im


def bomb_item():
    """ブラックホール爆弾: 黒い球に4枚のひれと、紫に光る筋。"""
    im, d = new()
    d.ellipse([3, 4, 12, 13], fill=(30, 26, 40, 255), outline=(90, 80, 110, 255))
    d.polygon([(7, 1), (9, 1), (9, 4), (7, 4)], fill=(150, 156, 170, 255))
    d.line([(4, 8), (11, 8)], fill=(200, 140, 255, 255))
    d.line([(7, 5), (7, 12)], fill=(150, 90, 220, 255))
    d.point((6, 6), fill=(255, 255, 255, 255))
    d.point((10, 2), fill=(255, 200, 80, 255))
    return im


def settings_card():
    """設定カード: 白いカードに、写す・貼るの矢印。"""
    def f(d):
        d.rectangle([2, 4, 13, 11], fill=(236, 240, 246, 255))
        d.rectangle([2, 4, 13, 5], fill=(110, 205, 238, 255))
        d.line([(4, 7), (8, 7)], fill=(60, 110, 170, 255))
        d.point([(7, 6), (7, 8)], fill=(60, 110, 170, 255))
        d.line([(7, 10), (11, 10)], fill=(240, 160, 60, 255))
        d.point([(8, 9), (8, 11)], fill=(240, 160, 60, 255))
    return outlined(f)


def permit_card():
    """シールド許可証: 白いカードに、金の縁と青いシールドの紋章、名前の欄。"""
    im, d = new()
    d.rectangle([1, 3, 14, 12], fill=(236, 240, 248, 255), outline=(150, 156, 170, 255))
    d.rectangle([2, 4, 13, 11], outline=(220, 188, 108, 255))
    # シールドの紋章（左）
    d.polygon([(4, 5), (8, 5), (8, 8), (6, 10), (4, 8)], fill=(110, 180, 240, 255), outline=(60, 110, 170, 255))
    d.point((6, 7), fill=(255, 255, 255, 255))
    # 名前の欄（右）
    for y in (6, 8):
        d.line([(9, y), (12, y)], fill=(120, 126, 140, 255))
    d.line([(9, 10), (11, 10)], fill=(220, 188, 108, 255))
    return im


# ---------------------------------------------------------------- 動くアイテムの絵（縦に並べたコマ。gen_data.py が .mcmeta を付ける）

def anim_cold_atoms(t):
    """冷却原子: 細いガラスのアンプル（外の縁と金属の栓は不透明、ガラスの壁は半透明、中の真空はほとんど透ける）。
    格子に並んだ8つの原子が順にまたたき、冷やすレーザーの光の筋が上から下へ通る。原子は時々わずかに揺れる。"""
    from PIL import Image
    im = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    px = im.load()
    f = round(t * 16) % 16
    ink, cyan, ice, white = (24, 28, 40), (90, 200, 255), (190, 236, 255), (250, 254, 255)

    def put(x, y, c, a=255):
        px[x, y] = tuple(c[:3]) + (a,)

    for y in range(3, 14):
        for x in range(4, 12):
            if x in (4, 11) and y in (3, 13):
                continue
            if x in (4, 11) or y == 13:
                put(x, y, ink)                              # 外の縁
            elif x in (5, 10) or y == 12:
                put(x, y, (150, 210, 240), 150)             # ガラスの壁
            else:
                put(x, y, (30, 60, 100), 70)                # 中の真空
    for y in (4, 5, 6):
        put(5, y, (230, 248, 255), 210)                     # ガラスの光の筋
    for x in range(4, 12):
        put(x, 2, ink if x in (4, 11) else (150, 156, 170))
        put(x, 1, ink if x in (4, 11) else (110, 116, 130))
    for x in range(5, 11):
        put(x, 0, ink)
    row = 4 + f * 9 // 16                                   # レーザーの光の筋
    for x in range(5, 11):
        put(x, row, (120, 230, 255), 120)
    for i, (x, y) in enumerate(((6, 5), (8, 5), (7, 7), (9, 7), (6, 9), (8, 9), (7, 11), (9, 11))):
        k = 0.5 + 0.5 * math.cos((f + i * 5) % 16 / 16 * 2 * math.pi)
        dx = 1 if (f // 4 + i) % 4 == 0 else 0
        put(x + dx - (1 if x + dx > 9 else 0), y, mix(cyan, white, k), int(170 + 85 * k))
        if k > 0.85:
            put(x, y - 1, ice, 90)
    centred = Image.new('RGBA', (S, S), (0, 0, 0, 0))
    centred.paste(im, (0, 1))                               # 栓の上端（0）から底（13）まで: 1つ下げて上下の余白をそろえる
    return centred


def _glow_pt(d, x, y, c, a=255):
    d.point((round(x), round(y)), fill=rgba(c, a))


def anim_micro_black_hole(t):
    """小型BH格納容器: 枠の中の黒い芯のまわりを、紫の降着円盤の光が回る。"""
    im, d = new()
    d.ellipse([3, 3, 12, 12], fill=(30, 18, 44, 255), outline=(150, 160, 175, 255))
    # 円盤（傾いた楕円）の上を、明るい点が回る
    d.ellipse([4, 7, 11, 9], outline=(120, 70, 170, 255))
    for k in range(3):
        a = (t + k / 3) * 2 * math.pi
        x = 7.5 + 3.4 * math.cos(a)
        y = 8 + 0.9 * math.sin(a)
        _glow_pt(d, x, y, (230, 190, 255) if k == 0 else (190, 140, 255))
    d.ellipse([6, 6, 9, 9], fill=(4, 2, 8, 255))
    pulse = 0.5 + 0.5 * math.sin(t * 2 * math.pi)
    d.point((8, 7), fill=rgba(mix((120, 80, 160), (255, 255, 255), pulse)))
    for x in (2, 13):
        d.line([(x, 4), (x, 11)], fill=(120, 126, 140, 255))
    d.line([(4, 2), (11, 2)], fill=(120, 126, 140, 255))
    d.line([(4, 13), (11, 13)], fill=(120, 126, 140, 255))
    for x, y in ((3, 3), (12, 3), (3, 12), (12, 12)):
        d.point((x, y), fill=(220, 188, 108, 255))
    return im


def anim_exotic_matter(t):
    """エキゾチック物質: 紫の塊の中で渦がゆっくり回り、明るさが脈打つ。"""
    pulse = 0.5 + 0.5 * math.sin(t * 2 * math.pi)
    body = mix((60, 20, 80), (90, 34, 120), pulse * 0.6)

    def f(d):
        d.polygon([(8, 2), (13, 4), (13, 10), (10, 13), (4, 12), (3, 8), (4, 3)], fill=rgba(body))
        for k in range(12):
            a = k * 0.55 + t * 2 * math.pi
            r = 0.5 + k * 0.4
            c = mix((220, 160, 255), (255, 240, 255), pulse) if k > 8 else (220, 160, 255)
            d.point((8 + r * math.cos(a), 8 + r * math.sin(a)), fill=rgba(c))
    return outlined(f)


def _anim_vial(t, liquid, glow, bubbles=True, sparkle=None):
    """液の入った小瓶: 液面がゆれ、光る液なら泡が昇る。sparkle を与えると瓶の中に光の粒がまたたく。"""
    wave = round(math.sin(t * 2 * math.pi))

    def f(d):
        from PIL import Image as _Image, ImageDraw as _Draw
        d.rectangle([6, 2, 9, 3], fill=(150, 156, 164, 255))
        d.polygon([(6, 4), (9, 4), (12, 13), (3, 13)], fill=(220, 236, 246, 120))
        top = 8 + wave * 0.5
        # ガラスのいちばん外側の1ドットは不透明な縁にし、液はその内側だけに塗る。
        # 液面が動いても瓶の外形（と、その外の輪郭）がどのコマでも同じになり、液が瓶の外へはみ出さない
        glass = d._image.load()
        inside = {(x, y) for y in range(S) for x in range(S) if glass[x, y][3] > 0}
        rim = {(x, y) for (x, y) in inside if y >= 4
               and any((x + dx, y + dy) not in inside for dx, dy in ((1, 0), (-1, 0), (0, 1)))}
        for p in rim:
            d.point(p, fill=(196, 212, 224, 255))
        layer = _Image.new('L', (S, S), 0)
        _Draw.Draw(layer).polygon([(5, top), (10, top - wave * 0.5), (12, 13), (3, 13)], fill=255)
        mask = layer.load()
        for (x, y) in inside - rim:
            if mask[x, y]:
                d.point((x, y), fill=rgba(liquid))
        if glow and bubbles:
            for k in range(2):
                y = 12 - ((t + k * 0.5) % 1.0) * 4
                d.point((6 + k * 3, y), fill=(255, 255, 255, 255))
        if sparkle:
            for k in range(3):
                ph = (t * 3 + k * 0.37) % 1.0
                if ph < 0.35:
                    d.point((5 + k * 2, 10 + (k % 2)), fill=rgba(sparkle))
    return outlined(f)


def anim_star_core(t):
    """人工星核: 光の筋がまたたきながらゆっくり回り、芯が脈打つ。"""
    pulse = 0.5 + 0.5 * math.sin(t * 2 * math.pi)

    def f(d):
        for k in range(8):
            a = k * math.pi / 4 + t * math.pi / 2
            r = (5 if k % 2 == 0 else 4) + (1 if (k + round(t * 8)) % 4 == 0 else 0)
            d.line([(8, 8), (8 + r * math.cos(a), 8 + r * math.sin(a))], fill=rgba(mix((255, 180, 80), (255, 240, 200), pulse)))
        d.ellipse([5, 5, 10, 10], fill=rgba(mix((255, 220, 120), (255, 250, 220), pulse)))
        d.point((7, 6), fill=(255, 255, 255, 255))
    return outlined(f)


def anim_bomb(t):
    """ブラックホール爆弾: 紫の筋が脈打ち、頭の信管が赤く点滅する。"""
    pulse = 0.5 + 0.5 * math.sin(t * 2 * math.pi)
    im, d = new()
    d.ellipse([3, 4, 12, 13], fill=(30, 26, 40, 255), outline=(90, 80, 110, 255))
    d.polygon([(7, 1), (9, 1), (9, 4), (7, 4)], fill=(150, 156, 170, 255))
    d.line([(4, 8), (11, 8)], fill=rgba(mix((150, 90, 220), (230, 190, 255), pulse)))
    d.line([(7, 5), (7, 12)], fill=rgba(mix((110, 60, 180), (200, 140, 255), pulse)))
    d.point((6, 6), fill=(255, 255, 255, 255))
    blink = (t * 2) % 1.0 < 0.5
    d.point((10, 2), fill=(255, 90, 70, 255) if blink else (120, 60, 50, 255))
    return im


def anim_pocket(t):
    """次元ポケット: 口の中の紫の空間が渦を巻く。"""
    im, d = new()
    d.polygon([(3, 5), (12, 5), (13, 14), (2, 14)], fill=(44, 40, 56, 255), outline=(120, 110, 150, 255))
    d.rectangle([3, 3, 12, 5], fill=(220, 188, 108, 255))
    d.ellipse([5, 7, 10, 12], fill=(20, 10, 30, 255), outline=(190, 140, 255, 255))
    for k in range(3):
        a = (t + k / 3) * 2 * math.pi
        d.point((7.5 + 1.4 * math.cos(a), 9.5 + 1.4 * math.sin(a)), fill=(200, 160, 255, 255) if k else (255, 255, 255, 255))
    return im


# ID: (コマを描く関数（t は 0〜1）, コマ数, 1コマの tick 数)
ANIMATED_ITEMS = {
    'micro_black_hole_vessel': (anim_micro_black_hole, 12, 2),
    'cold_atoms': (anim_cold_atoms, 16, 2),
    'exotic_matter': (anim_exotic_matter, 12, 3),
    'jet_condensate': (lambda t: _anim_vial(t, (120, 220, 255), True), 8, 3),
    'hawking_condensate': (lambda t: _anim_vial(t, (255, 140, 80), True), 8, 3),
    'anomaly_sample': (lambda t: _anim_vial(t, (60, 20, 80), True, bubbles=False, sparkle=(220, 160, 255)), 12, 3),
    'degraded_anomaly_sample': (lambda t: _anim_vial(t, (90, 80, 100), False, sparkle=(150, 140, 160)), 12, 4),
    'black_hole_bomb': (anim_bomb, 10, 2),
    'artificial_star_core': (anim_star_core, 12, 2),
    'dimensional_pocket': (anim_pocket, 12, 2),
    'collapsar_ingot': (lambda t: __import__('jet_forge_assets').collapsar_ingot_frame(t), 12, 4),
    # 高脅威の誘引触媒: ふつうの誘引触媒に、半透明のオーラと脈打つ信号（tools/raid_art.py）
    **{f'high_threat_lure_catalyst_{n}': (lambda t, n=n: __import__('raid_art').lure_catalyst_threat(n, t),
                                          __import__('raid_art').THREAT_FRAMES, __import__('raid_art').THREAT_TICKS)
       for n in range(2, 6)},
    # 星界の誘引触媒（0.26.0）: 段階5の高脅威の絵に、星明かりの淡い青白いオーラと、またたく星
    'stellar_lure_catalyst': (lambda t: __import__('raid_art').lure_catalyst_stellar(t),
                              __import__('raid_art').THREAT_FRAMES, __import__('raid_art').THREAT_TICKS),
}


def animated_item(iid):
    """動くアイテムの絵（コマを縦に並べた1枚）と、1コマの tick 数。どのコマにも同じ汚しを入れる。"""
    from PIL import Image
    fn, frames, ticks = ANIMATED_ITEMS[iid]
    sheet = Image.new('RGBA', (S, S * frames), (0, 0, 0, 0))
    for k in range(frames):
        sheet.paste(grain(fn(k / frames), seed=stable_hash(iid) % 1000), (0, k * S))
    return sheet, ticks


def item_texture(iid, stage):
    fn = ITEM_ART.get(iid)
    im = fn() if fn is not None else module((220, 224, 230), TIERS[stage]['glow'])
    return grain(im, seed=stable_hash(iid) % 1000)


# ---------------------------------------------------------------- ケーブル

# 断面（ケーブルの軸に直交する面の長方形の集まり、0〜16 の座標）。上位ほど凹凸のある断面になる
# 断面は中心に置いた正方形の一辺（偶数）。Java の CableProfile と同じ値
CABLE_WIDTHS = {'copper_wire': 4, 'superconducting_cable': 4, 'topological_wire': 6, 'horizon_bus': 8,
                'sky_panel_cable': 4, 'video_cable': 4}


def cable_bands(iid, core, on, glow):
    """ケーブルの断面の帯（中心から外へ: 芯 → 段階ごとの帯 → 被覆の縁）。幅は CABLE_WIDTHS の半分の数。"""
    jacket = (226, 230, 234)
    c = glow if on and glow else core
    half = CABLE_WIDTHS[iid] // 2
    if iid == 'copper_wire':
        return [c, darken(c, 0.22)]                                   # 銅むき出しの1本（縁は少し酸化した色）
    if iid == 'superconducting_cable':
        return [c, darken(jacket, 0.15)]                              # 芯と白い被覆
    if iid == 'sky_panel_cable':
        return [c, (46, 47, 94)]                                     # 空色の芯と濃い藍色の被覆
    if iid == 'video_cable':
        return [c, (40, 44, 52)]                                     # 監視機器の琥珀色の芯と黒い被覆
    if iid == 'topological_wire':
        return [c, lighten(c, 0.45) if on else mix(c, jacket, 0.5), darken(jacket, 0.18)]   # 芯・リブ・被覆
    return ([c, (40, 40, 50), lighten(jacket, 0.05)][:half - 1]
            + [(220, 188, 108)])                                      # 芯・黒い層・白・金の縁


def cable_texture(iid, core, on=False, glow=None):
    """ケーブルの側面: 軸に沿った帯。行8を境に上下対称で、幅 w のケーブルは行 8-w/2 〜 8+w/2-1 を1ドットずつそのまま使う
    （引き伸ばさない）。"""
    bands = cable_bands(iid, core, on, glow)
    im, d = new()
    for k, col in enumerate(bands):
        for y in (7 - k, 8 + k):
            for x in range(S):
                n = ((x * 7 + y * 3) % 5 - 2) * 0.012
                d.point((x, y), fill=rgba(lighten(col, n) if n > 0 else darken(col, -n)))
    if on:
        for x in range(1, S, 4):
            d.point((x, 7), fill=(255, 255, 255, 255))
            d.point((x, 8), fill=(255, 255, 255, 255))
    return im


def cable_end(iid, core, on=False, glow=None):
    """ケーブルの切り口: 中心から同じ帯が四角く広がる（側面の帯と同じ色の並び）。"""
    bands = cable_bands(iid, core, on, glow)
    im, d = new()
    for k in range(len(bands) - 1, -1, -1):
        d.rectangle([7 - k, 7 - k, 8 + k, 8 + k], fill=rgba(bands[k]))
    return im


def relocation_wrench(cable=False):
    """Ceramic service wrench: open steel jaws, copper collar, slate grip and a status light.

    The jaws are light grey rather than near-black so the head stays visible on the dark hotbar.
    cable=True is the cable-removal mode: the status lights turn amber.
    """
    im, d = new()
    light = (255, 178, 74, 255) if cable else (118, 211, 239, 255)
    light_hi = (255, 206, 120, 255) if cable else (106, 222, 246, 255)
    # Diagonal handle, outlined so it stays readable against snow and machine casings.
    d.line([(3, 13), (10, 6)], fill=(86, 97, 112, 255), width=5)
    d.line([(3, 13), (10, 6)], fill=(188, 198, 210, 255), width=3)
    d.line([(3, 12), (7, 8)], fill=(242, 245, 248, 255), width=2)
    d.line([(3, 14), (6, 11)], fill=(98, 112, 128, 255), width=2)
    d.point((3, 13), fill=light)
    d.line([(7, 7), (9, 9)], fill=(129, 74, 45, 255), width=3)
    d.line([(7, 7), (9, 9)], fill=(215, 144, 86, 255), width=1)
    # Open-ended head; transparent mouth, never a solid hammer silhouette.
    d.polygon([(8, 1), (11, 1), (9, 3), (12, 6), (14, 4), (14, 7),
               (11, 9), (7, 5), (7, 3)], fill=(132, 143, 157, 255))
    d.polygon([(8, 2), (9, 2), (8, 3), (12, 7), (13, 6), (13, 7),
               (11, 8), (8, 5)], fill=(206, 216, 227, 255))
    d.line([(8, 3), (8, 5), (10, 7)], fill=(250, 252, 253, 255))
    d.point((11, 7), fill=light_hi)
    return im
