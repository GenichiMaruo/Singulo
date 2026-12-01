# -*- coding: utf-8 -*-
"""機体格納庫（hangar。0.24.0、段階4）の構造物。ruins.py から呼ぶ（ruins.RUINS の 'hangar'）。

暴走したアンドロイドが格納庫の機械と一体化した「九尾」のいる遺構。地下に埋もれた機体の格納庫で、北に円筒形の発進デッキ
（ボス部屋）、南に前室（隔壁の前の前室・組立ライン・部品倉庫・格納庫制御室・崩れた搬入昇降機の立坑）がある。
<ul>
  <li>発進デッキ: 直径およそ31・高さ24の円筒。耐圧殻で包まれ、南の隔壁だけが出入口。中心に番人の封印核、床に放射状の
      発進レール、壁ぞいに整備用の台座と試作機の残骸、天井に環状クレーンと吊られたコンテナ、北の壇に保管庫</li>
  <li>観測回廊: 発進デッキの高い所をぐるりと巡る回廊。耐圧ガラスの観測窓の帯から中が見える。前室のはしごから上がる</li>
  <li>前室: 組立ライン・部品倉庫・格納庫制御室の奥の中継器（3つ）をすべて起動すると、隔壁が開く</li>
</ul>
探索コンパスは、崩れた搬入昇降機の立坑の上の端（{@link HG_ENTRANCE}）の真上を指す。
"""
import math

from ruins import (Builder, AIR, PANEL, FRAME, DARK, LAMP, STRIPED, CRACKED, PRISTINE_PILLAR, PRISTINE_LIGHT,
                   CHAIN_Y, PANEL_STAIRS, PANEL_SLAB, PANEL_WALL_POST, SCREEN, MODID, BULKHEAD, RELAY, PRESSURE_GLASS,
                   CABINET, LINED, LAB_TILES, CERAMIC, GRAPHITE, VENT, COPPER, LINE, rooms, opening, relay, ladder,
                   room_sign, instrument_bank, conveyor, connect_walls)

HULL = f'{MODID}:pressure_hull'
HULL_PROPS = {'sealed': 'true'}

# 発進デッキの中心・床の段（封印核のある段）・中の高さ。PressureRoomSeal.Room.CYLINDER と同じ
HG_CX, HG_CZ, HG_FLOOR = 29, 23, 4
HG_INNER = 15.5                 # 中の空気（中心からこれより内）
HG_WALL = 16.5                  # 内張りのパネル（HG_INNER〜HG_WALL）。その外の1枚（〜HG_HULL）が耐圧殻
HG_HULL = 17.5
HG_HEIGHT = 24                  # 中の空気は床の上 1〜24 段
HG_REACH = 19                   # 封印核から隔壁まで
HG_GATE = HG_CZ + HG_REACH
# 観測回廊（床の段・外壁の半径）
HG_GALLERY = HG_FLOOR + 14
HG_GALLERY_OUT = 21.5
# 入口（探索コンパスが真上を指す。ExplorerCompassItem.ENTRANCES と同じ）: 崩れた搬入昇降機の立坑の上の端
HG_SIZE = (58, 36, 88)
HG_ENTRANCE = (29, HG_SIZE[1] - 1, 78)


def _r(x, z):
    return math.hypot(x - HG_CX, z - HG_CZ)


def _angle(x, z):
    """南（+z）を90°とする角度（atan2(z, x)、0〜360）。"""
    return math.degrees(math.atan2(z - HG_CZ, x - HG_CX)) % 360


def _corridor(x, y, z):
    """隔壁までの通路の中（幅3・高さ4）。"""
    return abs(x - HG_CX) <= 1 and HG_FLOOR + 1 <= y <= HG_FLOOR + 4 and HG_CZ + 15 <= z < HG_GATE


def _deck(b):
    """発進デッキ（ボス部屋）の殻・床・壁・天井。"""
    F = HG_FLOOR
    top = F + HG_HEIGHT + 1                       # 天井のパネルの段
    for x in range(HG_CX - 18, HG_CX + 19):
        for z in range(HG_CZ - 18, HG_CZ + 19):
            r = _r(x, z)
            if r > HG_HULL:
                continue
            for y in range(1, top + 2):
                if _corridor(x, y, z):
                    b.set(x, y, z, AIR)
                elif r >= HG_WALL or y in (1, top + 1):
                    b.set(x, y, z, HULL, HULL_PROPS)              # 耐圧殻（底・外壁・天井の上）
                elif r >= HG_INNER:
                    b.set(x, y, z, PANEL if y > 1 else HULL)      # 内張り
                elif y < F:
                    b.set(x, y, z, DARK)
                elif y == F:
                    b.set(x, y, z, PANEL)
                elif y == top:
                    b.set(x, y, z, LAMP if (x * 3 + z * 5) % 13 == 0 and r < 13 else PANEL)
                else:
                    b.set(x, y, z, AIR)
    # 隔壁までの通路を包む耐圧殻（床・天井・両わき）と、隔壁
    for x in range(HG_CX - 2, HG_CX + 3):
        for y in range(F, F + 6):
            for z in range(HG_CZ + 16, HG_GATE + 1):
                if _corridor(x, y, z):
                    b.set(x, y, z, AIR)
                    continue
                if abs(x - HG_CX) <= 1 and F + 1 <= y <= F + 4 and z == HG_GATE:
                    b.set(x, y, z, BULKHEAD, {'open': 'false', 'wired': 'true'})
                elif _r(x, z) >= HG_INNER or z >= HG_GATE:
                    b.set(x, y, z, HULL, HULL_PROPS)
    for z in range(HG_CZ + 16, HG_GATE):
        if z % 2 == 0:
            b.set(HG_CX, F + 5, z, LAMP)
    # 内張りの縦の肋と、光の継ぎ目
    for x in range(HG_CX - 17, HG_CX + 18):
        for z in range(HG_CZ - 17, HG_CZ + 18):
            r = _r(x, z)
            if not HG_INNER <= r < HG_WALL:
                continue
            a = _angle(x, z)
            for y in range(F + 1, top):
                if b.get(x, y, z) != PANEL:
                    continue
                if int(a) % 15 == 0:
                    b.set(x, y, z, FRAME)
                elif y in (F + 6, F + 20) and int(a) % 5 == 0:
                    b.set(x, y, z, LAMP)


def _deck_floor(b):
    """床: 中心の封印核と台・光の環・放射状の発進レール（8本）・縁の警告の縞。"""
    F = HG_FLOOR
    for x in range(HG_CX - 16, HG_CX + 17):
        for z in range(HG_CZ - 16, HG_CZ + 17):
            if b.get(x, F, z) != PANEL:
                continue
            r = _r(x, z)
            a = _angle(x, z)
            rail = min(abs((a - k * 45 + 180) % 360 - 180) for k in range(8))
            across = r * math.sin(math.radians(rail))
            if r <= 3.3:
                b.set(x, F, z, FRAME)
            elif 5.5 <= r <= 6.2 and (x + z) % 2 == 0:
                b.set(x, F, z, LAMP)
            elif 7 <= r <= 13.5 and abs(across) < 0.6:
                b.set(x, F, z, LAMP if int(r) % 3 == 0 else FRAME)           # 発進レール（中心線）
            elif 7 <= r <= 13.5 and abs(across) < 1.6:
                b.set(x, F, z, DARK)
            elif 13.8 <= r <= 14.6:
                b.set(x, F, z, STRIPED)
    b.set(HG_CX, F, HG_CZ, f'{MODID}:guardian_core')
    for dx, dz in ((-2, 0), (2, 0), (0, -2), (0, 2)):
        b.set(HG_CX + dx, F + 1, HG_CZ + dz, 'minecraft:end_rod', {'facing': 'up'})
    rng = b.rng
    for _ in range(26):
        x, z = HG_CX + rng.randint(-14, 14), HG_CZ + rng.randint(-14, 14)
        if b.get(x, F, z) == PANEL and _r(x, z) > 4:
            b.set(x, F, z, CRACKED)


def _pedestals(b):
    """壁ぞいの整備用の台座（6基）と、その上の試作機の残骸（第2段階で九尾に取り込まれた、という見た目）。"""
    F = HG_FLOOR
    slab = (PANEL_SLAB, {'type': 'bottom', 'waterlogged': 'false'})
    for k, a in enumerate((0, 50, 130, 180, 230, 310)):
        rad = math.radians(a)
        x, z = round(HG_CX + math.cos(rad) * 13.6), round(HG_CZ + math.sin(rad) * 13.6)
        wx, wz = round(HG_CX + math.cos(rad) * 15), round(HG_CZ + math.sin(rad) * 15)
        b.set(x, F + 1, z, FRAME)
        b.set(wx, F + 1, wz, FRAME)
        b.fill(wx, F + 2, wz, wx, F + 5, wz, PRISTINE_PILLAR)            # 整備用の支柱（壁に沿って立つ）
        b.set(wx, F + 6, wz, PRISTINE_LIGHT)
        if k % 2 == 0:
            # 試作機の残骸: 崩れた胴と、折れた腕・尾の節
            b.set(x, F + 2, z, DARK)
            b.set(x, F + 3, z, 'minecraft:end_rod', {'facing': 'up'})
            side = (round(math.cos(rad + math.pi / 2)), round(math.sin(rad + math.pi / 2)))
            if b.get(x + side[0], F + 1, z + side[1]) == AIR:
                b.set(x + side[0], F + 1, z + side[1], *slab)
            if b.get(x - side[0], F + 1, z - side[1]) == AIR:
                b.set(x - side[0], F + 1, z - side[1], CRACKED)
        else:
            # 空の台座: 外れた固定具（尾の付け根が抜け落ちたあと）
            b.set(x, F + 2, z, *CHAIN_Y)


def _crane(b):
    """天井の環状クレーン（半径11の環）と、吊られた3つのコンテナ。"""
    F = HG_FLOOR
    y = F + HG_HEIGHT - 1
    for x in range(HG_CX - 12, HG_CX + 13):
        for z in range(HG_CZ - 12, HG_CZ + 13):
            if 10.5 <= _r(x, z) <= 11.5:
                b.set(x, y, z, FRAME)
                if int(_angle(x, z)) % 40 == 0:
                    b.set(x, y + 1, z, *CHAIN_Y)
    for a in (30, 150, 270):
        rad = math.radians(a)
        cx, cz = round(HG_CX + math.cos(rad) * 11), round(HG_CZ + math.sin(rad) * 11)
        b.fill(cx, F + 18, cz, cx, y - 1, cz, *CHAIN_Y)
        for dx in (0, 1):
            for dz in (0, 1):
                b.set(cx + dx - 1, F + 16, cz + dz - 1, COPPER)
                b.set(cx + dx - 1, F + 17, cz + dz - 1, COPPER if (dx + dz) % 2 else DARK)


def _vault(b):
    """北の壇と保管庫（九尾を倒すまで封鎖）。"""
    F = HG_FLOOR
    vz = HG_CZ - 12
    for x in range(HG_CX - 3, HG_CX + 4):
        for z in range(vz - 2, vz + 2):
            if b.get(x, F + 1, z) == AIR:
                b.set(x, F + 1, z, PANEL)
        if b.get(x, F + 1, vz + 2) == AIR:
            b.set(x, F + 1, vz + 2, PANEL_STAIRS, {'facing': 'north', 'half': 'bottom', 'shape': 'straight',
                                                   'waterlogged': 'false'})
    b.cache(HG_CX, F + 2, vz, 'hangar', sealed=True)
    b.set(HG_CX, F + 2, vz - 1, SCREEN)
    b.set(HG_CX, F + 3, vz - 1, LAMP)
    b.sealed(HG_CX - 2, F + 2, vz, 4)
    b.set(HG_CX + 2, F + 2, vz, FRAME)
    b.set(HG_CX + 2, F + 3, vz, 'minecraft:end_rod', {'facing': 'up'})


def _gallery(b):
    """発進デッキの高い所を巡る観測回廊。内側は耐圧ガラスの観測窓の帯（内張りは窓のくぼみ）。"""
    G = HG_GALLERY
    for x in range(HG_CX - 22, HG_CX + 23):
        for z in range(HG_CZ - 22, HG_CZ + 23):
            r = _r(x, z)
            if HG_INNER <= r < HG_WALL:
                for y in range(G + 1, G + 4):
                    b.set(x, y, z, AIR)                                   # 窓のくぼみ
            elif HG_WALL <= r <= HG_HULL:
                for y in range(G + 1, G + 4):
                    b.set(x, y, z, PRESSURE_GLASS, HULL_PROPS)           # 観測窓
            elif HG_HULL < r <= HG_GALLERY_OUT:
                outer = r > HG_GALLERY_OUT - 1
                b.set(x, G, z, PANEL)
                b.set(x, G + 4, z, LAMP if not outer and int(_angle(x, z)) % 20 == 0 else PANEL)
                for y in range(G + 1, G + 4):
                    b.set(x, y, z, PANEL if outer else AIR)
                if not outer and r > HG_GALLERY_OUT - 2 and int(_angle(x, z)) % 30 == 0:
                    b.set(x, G + 1, z, CABINET)                           # 観測用の計器の台
                    b.set(x, G + 2, z, SCREEN)


def _gallery_ladder(b):
    """前室の北東の隅から観測回廊へ上がるはしご（回廊の床を抜ける）。"""
    lx = HG_CX + 4
    b.fill(lx, HG_FLOOR + 8, HG_GATE, lx, HG_GALLERY, HG_GATE, PANEL)
    for y in range(HG_FLOOR + 1, HG_GALLERY + 1):
        b.set(lx, y, HG_GATE + 1, 'minecraft:ladder', {'facing': 'south', 'waterlogged': 'false'})


def _antechamber(b):
    """前室の部屋（隔壁の前の前室・組立ライン・部品倉庫・格納庫制御室・搬入昇降機の立坑）。"""
    F = HG_FLOOR
    top = HG_SIZE[1] - 1
    rooms(b, [
        (20, F, HG_GATE, 38, F + 8, 52, PANEL, LAB_TILES),         # 隔壁の前の前室
        (4, F, 52, 54, F + 11, 68, PANEL, CERAMIC),                # 組立ライン
        (4, F, 68, 26, F + 7, 87, PANEL, LAB_TILES),               # 部品倉庫
        (32, F, 68, 54, F + 7, 87, PANEL, LAB_TILES),              # 格納庫制御室
        (26, F, 73, 32, top, 83, PANEL, DARK),                     # 搬入昇降機の立坑
    ])
    opening(b, HG_CX - 2, F + 1, 52, HG_CX + 2, F + 5, 52)        # 前室 → 組立ライン
    opening(b, 12, F + 1, 68, 14, F + 4, 68)                       # 組立ライン → 部品倉庫
    opening(b, 42, F + 1, 68, 44, F + 4, 68)                       # 組立ライン → 制御室
    opening(b, 26, F + 1, 77, 26, F + 4, 79)                       # 立坑 → 部品倉庫
    opening(b, 32, F + 1, 77, 32, F + 4, 79)                       # 立坑 → 制御室
    # 立坑: 上の端まで開いたまま（崩れた搬入口）。南の壁のはしごと、落ちた昇降機の床
    opening(b, 27, top, 74, 31, top, 82)                           # 崩れた搬入口（上の端）
    for y in range(F + 1, top + 1):
        b.set(HG_CX, y, 82, 'minecraft:ladder', {'facing': 'north', 'waterlogged': 'false'})
    for x in range(27, 32):
        for z in range(74, 80):
            if (x + z) % 3:
                b.set(x, F + 1, z, PANEL_SLAB, {'type': 'bottom', 'waterlogged': 'false'})
    for x in (27, 31):
        b.fill(x, F + 2, 74, x, top - 2, 74, *CHAIN_Y)
    for y in range(F + 8, top, 7):
        b.set(27, y, 78, LAMP)
        b.set(31, y, 78, LAMP)
    room_sign(b, 30, F + 3, 82, 'north', 'freight', '^')
    # 前室: 隔壁の左右に警告の縞、観測回廊へ上がるはしご
    for x in range(21, 38):
        if abs(x - HG_CX) > 2:
            b.set(x, F, HG_GATE + 1, STRIPED)
    room_sign(b, HG_CX - 4, F + 3, HG_GATE + 1, 'south', 'hangar_deck')
    instrument_bank(b, 34, F, 51, 'north', ['dial_panel', 'mimic_panel', 'dial_panel'])


def _assembly(b):
    """組立ライン: 止まった2本のコンベアと組立機、作りかけの機体、天井の門形クレーン。東の端に中継器。"""
    F = HG_FLOOR
    for z in (57, 63):
        for x in range(7, 50):
            conveyor(b, x, F + 1, z, 'east' if z == 57 else 'west')
        for x in range(10, 48, 8):
            b.set(x, F + 1, z - 1, LINE, {'facing': 'south' if z == 57 else 'north'})
            # 作りかけの機体（組立治具に吊られた胴と、まだ付いていない腕）
            b.set(x + 3, F + 2, z, DARK)
            b.set(x + 3, F + 3, z, FRAME)
            b.fill(x + 3, F + 4, z, x + 3, F + 10, z, *CHAIN_Y)
    for x in (8, 20, 36, 50):                                  # 門形クレーン（入口の前を避ける）
        for z in range(53, 68):
            b.set(x, F + 10, z, FRAME)
        b.fill(x, F + 1, 53, x, F + 9, 53, GRAPHITE)
        b.fill(x, F + 1, 67, x, F + 9, 67, GRAPHITE)
    for x in range(6, 53, 6):
        b.set(x, F + 11, 60, LAMP)
    relay(b, 52, F + 1, 60, 'plain')
    b.set(52, F + 1, 59, CABINET)
    b.set(52, F + 1, 61, CABINET)
    room_sign(b, HG_CX + 4, F + 4, 53, 'south', 'assembly')
    b.fabricator(8, F + 1, 60)
    b.fabricator(48, F + 1, 54)


def _parts(b):
    """部品倉庫: 部品の棚（樽と木箱の山）。南西の奥に中継器。"""
    F = HG_FLOOR
    barrel = ('minecraft:barrel', {'facing': 'up', 'open': 'false'})
    for z in range(71, 85, 4):
        for x in range(6, 23):
            if x in (12, 13, 14):
                continue                                           # 通路
            b.set(x, F + 1, z, FRAME)
            b.set(x, F + 2, z, barrel[0], barrel[1]) if (x + z) % 3 else b.set(x, F + 2, z, DARK)
            if (x * 5 + z) % 4 == 0:
                b.set(x, F + 3, z, barrel[0], barrel[1])
    relay(b, 6, F + 1, 86, 'plain')
    room_sign(b, 13, F + 5, 69, 'south', 'parts')                 # 入口の上
    b.fabricator(20, F + 1, 86)


def _control(b):
    """格納庫制御室: 北の壁ぞいの計器盤と画面、南東の奥に中継器。"""
    F = HG_FLOOR
    instrument_bank(b, 34, F, 69, 'south', ['dial_panel', 'mimic_panel', 'dial_panel', 'mimic_panel', 'dial_panel', 'mimic_panel'])
    instrument_bank(b, 46, F, 69, 'south', ['mimic_panel', 'dial_panel', 'mimic_panel', 'dial_panel', 'mimic_panel'])
    for x in range(36, 52, 3):
        b.set(x, F + 2, 87, SCREEN)
        b.set(x, F + 3, 87, SCREEN)
    for x in range(36, 51):
        if x % 4 == 0:
            b.set(x, F + 7, 78, LAMP)
    for z in (76, 80):
        for x in range(38, 49):
            b.set(x, F + 1, z, CABINET if x % 5 else LINED)
    relay(b, 52, F + 1, 86, 'plain')
    room_sign(b, 43, F + 5, 69, 'south', 'hangar_control')        # 入口の上
    b.fabricator(50, F + 1, 74)


def _wire_relays(b):
    """各中継器に同じ施設の配線図（ほかの中継器と隔壁の位置）を持たせる（seal_chamber と同じ形）。"""
    peers = sorted(p for p, block in b.blocks.items() if block[0] == RELAY)
    for x, y, z in peers:
        data = b.blocks[x, y, z][2]
        data['stations'] = [[u - x, v - y, w - z] for u, v, w in peers]
        data['door'] = [HG_CX - x, HG_FLOOR + 1 - y, HG_GATE - z]


def hangar():
    """機体格納庫（前室つき）。"""
    b = Builder(*HG_SIZE, seed=524)
    _antechamber(b)
    _assembly(b)
    _parts(b)
    _control(b)
    _deck(b)
    _deck_floor(b)
    _gallery(b)
    _gallery_ladder(b)
    _pedestals(b)
    _crane(b)
    _vault(b)
    _wire_relays(b)
    connect_walls(b)
    b.decay(cracked=0.16, mossy=0.03, only_above=HG_FLOOR + 1)
    b.scatter('minecraft:cobweb', 12, HG_FLOOR + 10, (6, 54, 52, 66), floor=(AIR,))
    b.scatter('minecraft:cobweb', 8, HG_FLOOR + 6, (5, 69, 25, 86), floor=(AIR,))
    return b
