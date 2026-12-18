"""人工空パネル用の正距円筒図。左から北・東・南・西・北、上端が天頂、下端が天底。

ArtificialSkyPanelRenderer が視線をステレオ投影して読む。太陽・月・惑星は
天井・壁・床を通じて1つだけ見える。
"""
from math import atan2, cos, exp, hypot, pi, sin, sqrt, tan
from random import Random

from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageOps

SIZE = 512
MID = SIZE // 2
WIDTH = 4 * SIZE


def _noise(rng, size, width, height, detail):
    """幅・高さの異なる雲の塊を、細部を足しながら重ねる。"""
    field = None
    for scale, opacity in zip((1, 3, 8, 19), (1, *detail)):
        shape = (width * scale, height * scale)
        layer = Image.frombytes('L', shape, rng.randbytes(shape[0] * shape[1]))
        layer = layer.resize((size, size), Image.Resampling.BICUBIC)
        field = layer if field is None else Image.blend(field, layer, opacity)
    return field


def _glow(sky, x, y, radius, color):
    # 中心から外へゆっくり薄くなる光。画面外の部分は paste が切り取る。
    light = Image.radial_gradient('L').point([round(255 * max(0, 1 - i / 181) ** 2.5) for i in range(256)])
    light = light.resize((radius * 2, radius * 2), Image.Resampling.BILINEAR)
    sky.paste(color, (x - radius, y - radius, x + radius, y + radius), light)


def _clouds(sky, rng, palette, body_x, body_z):
    # 地面に平行な雲の層を見上げる。地平線側ほど遠く細く霞む。
    field = _noise(rng, 768, 26, 12, (0.25, 0.12, 0.06)).load()
    veil = Image.new('RGBA', (MID, MID))
    cloud = veil.load()
    for row in range(MID):
        z = (row + 0.5) * 2 - MID
        for col in range(MID):
            x = (col + 0.5) * 2 - MID
            elevation = 1 - (x * x + z * z) / (MID * MID)
            if elevation <= 0.12:
                continue
            stretch = 0.5 / max(0.35, elevation)
            value = field[384 + int(x * stretch), 384 + int(z * stretch)]
            # 太陽や月のまわりに雲の切れ間を作る。
            value -= max(0, 110 - 2 * hypot(x - body_x + MID, z - body_z + MID))
            if value < 144:
                continue
            color = palette[(value >= 151) + (value >= 171) + (value >= 195)]
            cloud[col, row] = (*color, int(194 * min(1, (elevation - 0.12) * 3)))
    veil = veil.resize(sky.size, Image.Resampling.NEAREST)
    sky.paste(veil, mask=veil)


def _stars(sky, rng, count):
    draw = ImageDraw.Draw(sky, 'RGBA')
    for i in range(count):
        x, y = rng.randrange(SIZE), rng.randrange(SIZE)
        color = rng.choice(((178, 232, 255), (248, 250, 255), (255, 223, 188), (159, 171, 255)))
        if i % 53 == 0:
            draw.line((x - 2, y, x + 2, y), (*color, 120))
            draw.line((x, y - 2, x, y + 2), (*color, 120))
            draw.point((x, y), (255, 255, 255))
        else:
            draw.point((x, y), (*color, rng.randrange(65, 245)))


def _twilight(horizon, dawn):
    rng = Random(100 if dawn else 101)
    if dawn:
        sky = ImageOps.colorize(horizon, '#417cca', '#ffcd95', '#acaee8', midpoint=142)
        clouds = ((255, 244, 202), (255, 203, 173), (230, 173, 190), (168, 143, 191))
        sun = 409
    else:
        sky = ImageOps.colorize(horizon, '#191c53', '#ff784c', '#9e427e', midpoint=170)
        clouds = ((255, 168, 90), (217, 84, 89), (122, 49, 101), (62, 34, 86))
        sun = 103
        _stars(sky, rng, 230)
    _glow(sky, sun, MID, 335, '#fff3bb' if dawn else '#ff8a31')
    _glow(sky, sun, MID, 95, '#fff9ce')
    draw = ImageDraw.Draw(sky)
    draw.rectangle((sun - 13, MID - 13, sun + 13, MID + 13), fill='#ffffeb', outline='#fff5b8')
    _clouds(sky, rng, clouds, sun, MID)
    return sky


def _cloud_sea(horizon, dawn):
    """上空から見た雲海。遠い雲ほど小さく、太陽側の縁に光が当たる。"""
    rng = Random(300 if dawn else 301)
    if dawn:
        sky = ImageOps.colorize(horizon, '#456699', '#ffcd95', '#bda6cd', midpoint=156)
        clouds = ((103, 111, 168), (160, 146, 190), (236, 184, 176), (255, 227, 193), (255, 246, 219))
    else:
        sky = ImageOps.colorize(horizon, '#141735', '#ff784c', '#773a72', midpoint=160)
        clouds = ((49, 35, 80), (89, 43, 104), (171, 67, 95), (255, 135, 81), (255, 205, 118))
    light = 1 if dawn else -1
    _glow(sky, MID + light * 175, MID, 195, '#ffeaaa' if dawn else '#ff8631')
    field = _noise(rng, 768, 26, 17, (0.52, 0.24, 0.11)).load()
    # 低い雲の上に、近くて陰影の濃い雲を重ねる。
    for layer, opacity in enumerate((155, 232)):
        veil = Image.new('RGBA', (MID, MID))
        pixels = veil.load()
        for row in range(MID):
            z = 2 * row + 1 - MID
            for col in range(MID):
                x = 2 * col + 1 - MID
                elevation = 1 - (x * x + z * z) / (MID * MID)
                if elevation <= 0.1:
                    continue
                stretch = (0.52 - 0.25 * layer) / (0.33 + elevation)
                u = 384 + int(x * stretch)
                v = 384 + int(z * stretch) + 74 * layer
                h = field[u, v]
                if h < 110 + 34 * layer:
                    continue
                slope = h - field[u + 4 * light, v]
                tone = h + 0.8 * slope + 24 * light * x / MID
                color = clouds[(tone > 121) + (tone > 155) + (tone > 184) + (tone > 213)]
                pixels[col, row] = (*color, opacity)
        veil = veil.resize(sky.size, Image.Resampling.NEAREST)
        sky.paste(veil, mask=veil)
    return sky


def _stardust(sky, rng, space, below=False):
    # 夜空の天の川と宇宙の星雲。中心の暗黒帯の両側に淡いガスと微細な星を重ねる。
    dust = _noise(rng, SIZE, 11, 10, (0.33, 0.33, 0.33)).load()
    pixels = sky.load()
    for y in range(SIZE):
        for x in range(SIZE):
            d = y - MID + 0.56 * (x - MID) + 15 * sin(x / 49) + (dust[x, y] - 127) * 0.33
            if below:
                # 天の川が反対側の地平線まで弧を描いて続く。
                d -= 84 * max(0, 1 - ((x - MID) ** 2 + (y - MID) ** 2) / (MID * MID))
            if abs(d) > 155:
                continue
            clouds = exp(-((d / 67) ** 2)) * (1 - 0.76 * exp(-((d / 16) ** 2)))
            intensity = max(0, dust[x, y] - 68) * clouds
            if rng.random() < clouds * 0.06:
                intensity += rng.randrange(30, 126)
            if space:
                tint = (1.1, 0.43, 1.16) if d > 0 else (0.36, 0.86, 1.27)
            else:
                tint = (0.25, 0.32, 0.54)
            r, g, b = pixels[x, y]
            pixels[x, y] = (r + int(intensity * tint[0]), g + int(intensity * tint[1]), b + int(intensity * tint[2]))


def _planet_light(cx, cy, sx, sy):
    """天球上の太陽の方向を、惑星中心での右・下・観測者向きの成分に分ける。"""
    def direction(x, y):
        # 上半球のステレオ投影を戻す。各画素の中心を使う。
        x = (x + 0.5 - MID) / (MID - 0.5)
        y = (y + 0.5 - MID) / (MID - 0.5)
        scale = 2 / (1 + x * x + y * y)
        return x * scale, y * scale, scale - 1

    px, py, pz = direction(cx, cy)
    x, y, z = direction(sx, sy)
    depth = px * x + py * y + pz * z
    # 惑星の方向を天頂に戻す回転を、光源にも同じようにかける。
    k = (depth + z) / (1 + pz)
    return x - k * px, y - k * py, -depth


def _ring_density(radius):
    if 1.25 < radius < 1.72:
        return 1.0
    if 1.78 < radius < 2.04 or 2.09 < radius < 2.12:
        return 0.55
    return 0.0


def _planet(sky):
    """西北西の太陽と、同じ光源で照らした惑星と氷の環。"""
    sx, sy = 129, 190
    _glow(sky, sx, sy, 78, '#a95634')
    _glow(sky, sx, sy, 44, '#ffab4d')
    _glow(sky, sx, sy, 24, '#fff6ad')
    ImageDraw.Draw(sky).rectangle((sx - 8, sy - 8, sx + 8, sy + 8), fill='#fffff4', outline='#fff3b4')

    cx, cy = 297, 210
    tilt_cos, tilt_sin = cos(pi / 9), sin(pi / 9)

    def axes(x, y):
        return tilt_cos * x - tilt_sin * y, tilt_sin * x + tilt_cos * y

    lx, ly, lz = _planet_light(cx, cy, sx, sy)
    lu, lv = axes(lx, ly)
    opening = 0.26
    slope = sqrt(1 - opening ** 2)
    sun_height = opening * lz - slope * lv
    _glow(sky, cx, cy, 150, '#216698')
    pixels = sky.load()
    for y in range(-76, 77):
        for x in range(-123, 124):
            u, v = axes(x / 54, y / 54)
            radius = hypot(u, v)
            if radius < 1:
                z = sqrt(1 - radius * radius)
                latitude = slope * v - opening * z
                bands = 13 * sin(33 * latitude) + 6 * sin(125 * latitude)
                direct = max(0, lu * u + lv * v + lz * z)
                # 太陽へ向かう光線が環を横切る場所だけ、帯ごとの濃さで影を落とす。
                if direct and latitude * sun_height > 0:
                    t = latitude / sun_height
                    direct *= 1 - 0.8 * _ring_density(hypot(u + t * lu, (v + t * lv) / opening))
                light = 0.12 + 0.88 * direct ** 0.7
                rim = (1 - z) ** 3
                pixels[cx + x, cy + y] = (int((197 + bands) * light + 21 * rim),
                                          int((147 + bands) * light + 90 * rim + 6),
                                          int((103 + bands) * light + 121 * rim + 21))
            ring = hypot(u, v / opening)
            density = _ring_density(ring)
            if density and (v > 0 or radius >= 1):
                shade = (0.75 + 0.17 * sin(94 * ring) + 0.08 * sin(37 * ring)) * density
                # 環から太陽を見たときに惑星が手前にあれば、光線と中心の距離から影をつける。
                along = u * lu + v * lv + (v * slope / opening) * lz
                if along < 0:
                    shade *= 0.18 + 0.82 * min(1, max(0, (ring * ring - along * along - 0.86) / 0.28))
                pixels[cx + x, cy + y] = (int(248 * shade), int(221 * shade), int(182 * shade))


def _dark(horizon, space, below=False):
    rng = Random((201 if space else 200) + (100 if below else 0))
    sky = ImageOps.colorize(horizon, '#040417' if space else '#070c2d', '#120e31' if space else '#336898')
    if below:
        _glow(sky, 196, 348, 170, '#25345e' if space else '#184674')
    _stardust(sky, rng, space, below)
    _stars(sky, rng, 2100 if space else 1450)
    if below:
        return sky
    if space:
        _planet(sky)
    else:
        _glow(sky, 171, 285, 90, '#a2e5ff')
        moon = ImageDraw.Draw(sky)
        moon.rectangle((158, 272, 184, 298), fill='#e4fbff', outline='#c4ebff')
        for x, y, size in ((162, 275, 5), (159, 278, 4), (172, 291, 5), (178, 278, 3), (164, 290, 2)):
            moon.rectangle((x, y, x + size, y + size), fill='#bcd9f2')
        _clouds(sky, rng, ((55, 86, 145), (31, 50, 110), (20, 34, 82), (15, 24, 58)), 171, 285)
    return sky


_HALF_TURN = 240
_PIXELS_PER_MASS = 8


def _light_path(impact):
    """非回転ブラックホールの周りを逆向きにたどる光線。距離の単位は GM/c²。"""
    # 軌道面で逆半径 u の式 u'' = 3u² - u を等角度刻みで解く。
    step = pi / _HALF_TURN
    path = [0, sin(step) / impact]
    while len(path) <= 3 * _HALF_TURN:
        u = path[-1]
        if u >= 0.5:  # 事象の地平面
            break
        v = 2 * u - path[-2] + step * step * u * (3 * u - 1)
        if v <= 0:
            return path, (len(path) - 1 + u / (u - v)) * step - pi
        path.append(v)
    return path, None


def _disk_heat(path, x, y):
    # 視線から約11°傾いた降着円盤。半周ごとに円盤の平面と再び交わる。
    angle = atan2(0.19, y)
    first = round(angle * _HALF_TURN / pi)
    for i in range(first, len(path), _HALF_TURN):
        r = 1 / path[i]
        if not 5.8 < r < 22:
            continue
        # 円周に沿って流れる細いガスの筋。向かってくる左側は一段明るい。
        phase = atan2(cos(angle), x * sin(angle)) + (i - first) * pi / _HALF_TURN
        stream = r + 0.12 * sin(4 * phase + 2 * r) + 0.05 * sin(11 * phase - r)
        bands = 1 + 0.19 * sin(7 * stream) + 0.12 * sin(17 * stream) + 0.07 * sin(39 * stream)
        edge = min(1, (r - 5.8) * 2, (22 - r) / 5)
        return 1.22 * (6 / r) ** 1.4 * (1 - 0.28 * x) * edge * bands
    return 0


def _black_hole(horizon, south=False):
    """北を正面にした半球の中心に降着円盤を描く。反対側は星空だけ。"""
    rng = Random(402 if south else 401)
    sky = ImageOps.colorize(horizon, '#02040f', '#0c112b')
    _stardust(sky, rng, True, south)
    sky = sky.transpose(Image.Transpose.FLIP_LEFT_RIGHT).point(
        [int(i * tint) for tint in (0.56, 0.85, 1) for i in range(256)])
    _stars(sky, rng, 2000)
    if south:
        return sky

    tilt = pi / 15
    c, s = cos(tilt), sin(tilt)
    stars = sky.copy().load()
    pixels = sky.load()
    heat = Image.new('L', sky.size)
    glow = heat.load()
    paths = {}
    for y in range(-190, 191):
        for x in range(-190, 191):
            d = hypot(x, y)
            if d >= 190:
                continue
            p = MID + x, MID + y
            pixels[p] = (0, 0, 0)
            if not d:
                continue
            # 半径が同じ光線は軌道も共通。1/8画素単位でまとめ、生成時だけ計算する。
            key = round(8 * d)
            if key not in paths:
                paths[key] = _light_path(key / (8 * _PIXELS_PER_MASS))
            path, bend = paths[key]
            light = _disk_heat(path, (c * x + s * y) / d, (c * y - s * x) / d)
            # 円盤の外縁ではガスの薄い筋の間に星が透ける。
            if bend is not None and light < 0.2:
                offset = 120 * sin(bend) * min(1, (190 - d) / 60)
                star = stars[round(p[0] - x * offset / d), round(p[1] - y * offset / d)]
                pixels[p] = tuple(round(v * (1 - 5 * light)) for v in star) if light else star
            # 光子リングは縮小しても残る太さにする。
            light += 0.9 * exp(-((d - _PIXELS_PER_MASS * sqrt(27)) / 0.95) ** 2)
            glow[p] = min(255, round(light * 210))
    disk = ImageOps.colorize(heat, '#000000', '#fff9de', '#fa7625', midpoint=104)
    for radius, scale in ((3, 0.34), (13, 0.28)):
        bloom = disk.filter(ImageFilter.GaussianBlur(radius))
        sky = ImageChops.add(sky, bloom.point(lambda v: round(scale * v)))
    return ImageChops.add(sky, disk)


def _mesh(width, height, point):
    # 8px ごとの座標から Pillow が各画素の参照位置を補間する。
    step = 8
    mesh = []
    for y in range(0, height, step):
        for x in range(0, width, step):
            box = (x, y, x + step, y + step)
            quad = point(x, y) + point(x, y + step) + point(x + step, y + step) + point(x + step, y)
            mesh.append((box, quad))
    return mesh


def _panorama_mesh():
    """極から地平線までの半球を展開する。上下とも右が東、下が南の原画を使う。"""
    def point(x, y):
        angle = 2 * pi * x / WIDTH
        radius = (MID - 0.5) * tan(pi * y / (4 * SIZE))
        return MID + radius * sin(angle), MID - radius * cos(angle)

    return _mesh(WIDTH, SIZE, point)


def _equatorial_panorama(north, south):
    """地平線をまたぐ天体を一続きに描くため、南北の半球から正距円筒図へ展開する。"""
    def point(x, y):
        azimuth = (x - SIZE) * pi / (2 * SIZE)
        down = (y - SIZE) * pi / (2 * SIZE)
        scale = (MID - 0.5) / (1 + cos(down) * cos(azimuth))
        return MID + scale * cos(down) * sin(azimuth), MID + scale * sin(down)

    size = (2 * SIZE, 2 * SIZE)
    mesh = _mesh(*size, point)
    front = north.transform(size, Image.Transform.MESH, mesh, Image.Resampling.NEAREST)
    back = south.transform(size, Image.Transform.MESH, mesh, Image.Resampling.NEAREST)
    sky = Image.new('RGB', (WIDTH, 2 * SIZE))
    # 北が左右端、東が左から1/4。南半球の原画も右が東なので左右を反転する。
    sky.paste(front, (-SIZE, 0))
    sky.paste(ImageOps.mirror(back), (SIZE, 0))
    sky.paste(front, (3 * SIZE, 0))
    for y in (0, 2 * SIZE - 1):
        sky.paste(sky.getpixel((0, y)), (0, y, WIDTH, y + 1))
    sky.paste(sky.crop((0, 0, 1, 2 * SIZE)), (WIDTH - 1, 0))
    # 地平線は同じ原画を横切る。斜めの円盤を折り返さず、投影先の外周1画素だけ共有する。
    edge = sky.crop((0, SIZE - 2, WIDTH, SIZE + 2)).resize((WIDTH, 1), Image.Resampling.BOX)
    sky.paste(edge.resize((WIDTH, 4), Image.Resampling.NEAREST), (0, SIZE - 2))
    return sky


def _panorama(upper, lower, mesh):
    sky = Image.new('RGB', (WIDTH, 2 * SIZE))
    for disk, below in ((upper, False), (lower, True)):
        half = disk.transform((WIDTH, SIZE), Image.Transform.MESH, mesh, Image.Resampling.NEAREST)
        # 両極は経度に依存せず、北の継ぎ目では左右端が一致する。
        half.paste(disk.getpixel((MID, MID)), (0, 0, WIDTH, 1))
        half.paste(half.crop((0, 0, 1, SIZE)), (WIDTH - 1, 0))
        sky.paste(ImageOps.flip(half) if below else half, (0, SIZE if below else 0))
    return sky


def _quantize(sky):
    # 階調の多い空と、占有面積の小さい太陽や星の色を半分ずつ残す。
    background = sky.quantize(colors=128).getpalette()
    highlights = sky.quantize(colors=128, method=Image.Quantize.MAXCOVERAGE).getpalette()
    palette = Image.new('P', (1, 1))
    palette.putpalette(background[:384] + highlights[:384])
    return sky.quantize(palette=palette, dither=Image.Dither.NONE)


def generate(textures):
    out = textures / 'artificial_sky'
    out.mkdir(parents=True, exist_ok=True)
    mesh = _panorama_mesh()
    horizon = Image.radial_gradient('L').resize((SIZE, SIZE)).point([min(255, round(i * sqrt(2))) for i in range(256)])
    # 地平線をまたぐ三角形の補間誤差に備え、外周の約5%は同じ絵にする。
    blend = horizon.point([round(255 * min(1, max(0, (239 - r) / 40))) for r in range(256)])
    for name in ('dawn', 'sunset', 'night', 'space'):
        if name in ('dawn', 'sunset'):
            upper = _twilight(horizon, name == 'dawn')
            lower = _cloud_sea(horizon, name == 'dawn')
        else:
            upper = _dark(horizon, name == 'space')
            lower = _dark(horizon, name == 'space', below=True)
        sky = _panorama(upper, Image.composite(lower, upper, blend), mesh)
        _quantize(sky).save(out / f'{name}.png')

    north = _black_hole(horizon)
    south = _black_hole(horizon, south=True)
    sky = _equatorial_panorama(north, Image.composite(south, north, blend))
    _quantize(sky).save(out / 'black_hole.png')
