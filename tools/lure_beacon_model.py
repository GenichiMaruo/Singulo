"""Baked lure beacon: a four-electrode induction coil with a suspended amber resonator."""

SIDES = ('north', 'south', 'east', 'west', 'up', 'down')
# Each material gives the sprite and the top-left corner of its swatch in 16px UV space.
ARMOR = ('#metal', 0, 0)
CERAMIC = ('#metal', 8, 0)
COPPER = ('#metal', 0, 8)
PLINTH_EDGE = ('#base', 1, 14)
DECK = ('#base', 1, 0)
CONTACT = ('#signal', 12, 2)


def _box(lo, hi, material, *, surfaces=None, faces=SIDES, rotation=None, lit=False):
    surfaces = surfaces or {}
    element = {'from': lo, 'to': hi, 'faces': {}}
    dx, dy, dz = (end - start for start, end in zip(lo, hi))
    # Measure in the part's local axes; the baked rotation moves the pixels with it.
    face_size = {'north': (dx, dy), 'south': (dx, dy), 'east': (dz, dy),
                 'west': (dz, dy), 'up': (dx, dz), 'down': (dx, dz)}
    for direction in faces:
        texture, u, v = surfaces.get(direction, material)
        width, height = face_size[direction]
        element['faces'][direction] = {'texture': texture, 'uv': [u, v, round(u + width, 5), round(v + height, 5)]}
    if rotation:
        element['rotation'] = rotation
    if lit:
        element['shade'] = False
        element['neoforge_data'] = {'block_light': 15, 'sky_light': 15}
    return element


def _turn(x, y, z, quarter):
    """Turn the electrode at the north-west corner around the centre of the block."""
    return ((x, y, z), (16 - z, y, x), (16 - x, y, 16 - z), (z, y, 16 - x))[quarter]


def _electrode(quarter, lit):
    origin = _turn(3.5, 7, 3.5, quarter)
    axis, angle = (('z', -22.5), ('x', 22.5), ('z', 22.5), ('x', -22.5))[quarter]
    tilt = {'origin': origin, 'axis': axis, 'angle': angle}
    parts = []

    def piece(lo, hi, material, *, tilted=True, glow=False):
        a, b = _turn(*lo, quarter), _turn(*hi, quarter)
        lo = [min(x, y) for x, y in zip(a, b)]
        hi = [max(x, y) for x, y in zip(a, b)]
        parts.append(_box(lo, hi, material, rotation=tilt if tilted else None, lit=glow))

    piece((1.5, 2, 1.75), (5, 4.5, 5.25), ARMOR, tilted=False)
    piece((2.4, 4, 2.5), (4.5, 9.25, 4.5), CERAMIC)
    piece((2.15, 5.1, 2.25), (4.75, 6.3, 4.75), COPPER)
    piece((2.1, 9.25, 2.2), (4.8, 10.25, 4.8), ARMOR)
    piece((2.5, 10.25, 2.6), (4.4, 11.25, 4.4), CONTACT, glow=lit)
    return parts


def _spindle(width, bottom, top, material, *, surfaces=None):
    axial = {'origin': (8, 0, 8), 'axis': 'y', 'angle': 45}
    radius = width / 2
    return _box((8 - radius, bottom, 8 - radius), (8 + radius, top, 8 + radius),
                material, surfaces=surfaces, rotation=axial)


def core_elements():
    # Crop consecutive strips of the same facet texture as the cut glass tapers.
    # At rest it seats against the top contact. Within the field it rises above it.
    parts = []
    tiers = ((1.5, 7.25, 8.25), (3, 8.25, 9.25), (4, 9.25, 12.25),
             (3, 12.25, 13.5), (1.5, 13.5, 14.75))
    for width, bottom, top in tiers:
        side = ('#signal', 8 - width / 2, 15.25 - top)
        caps = dict.fromkeys(('up', 'down'), ('#signal', 3 - width / 2, 4 - width / 2))
        parts.append(_spindle(width, bottom, top, side, surfaces=caps))
    return parts


def model(lit, *, item=False):
    plinth = _box((1, 0, 1), (15, 2, 15), PLINTH_EDGE, surfaces={'up': DECK, 'down': DECK})
    plinth['faces']['down']['cullface'] = 'down'
    parts = [plinth]
    parts.append(_box((2, 2, 2), (14, 3, 14), ('#base', 2, 14), surfaces={'up': ('#base', 2, 1)},
                      faces=('north', 'south', 'east', 'west', 'up')))

    # Operator's inset status display faces the player on placement.
    panel = {'north': ('#signal', 2, 11)}
    parts.append(_box((5.5, 0.6, 0.7), (10.5, 2.65, 1.6), ARMOR, surfaces=panel))

    # The flanges and winding share a common axis, with the corners turned toward the feet.
    parts.extend([
        _spindle(6.25, 3, 3.8, CERAMIC),
        _spindle(4.8, 3.8, 6, COPPER),
        _spindle(5.8, 6, 6.65, ARMOR),
        _spindle(3, 6.65, 7.25, COPPER),
    ])
    for quarter in range(4):
        parts.extend(_electrode(quarter, lit))

    if item:
        parts.extend(core_elements())
    suffix = '_on' if lit else ''
    return {
        'parent': 'minecraft:block/block',
        'textures': {'metal': 'singulo:block/lure_beacon_metal',
                     'base': 'singulo:block/lure_beacon_base',
                     'signal': f'singulo:block/lure_beacon_signal{suffix}',
                     'particle': 'singulo:block/machine_side_t2'},
        'elements': parts,
    }


def boost_overlay():
    # Confine the animated boost trace to the vertical faces of the actual plinth.
    sides = ('north', 'south', 'east', 'west')
    return {
        'parent': 'minecraft:block/block', 'ambientocclusion': False,
        'render_type': 'minecraft:translucent',
        'textures': {'flow': 'singulo:block/boost_overlay', 'particle': 'singulo:block/boost_overlay'},
        'elements': [_box((0.98, 0, 0.98), (15.02, 2, 15.02), ('#flow', 0.98, 3), faces=sides, lit=True)],
    }


def core_models(write_json, assets):
    from raid_content import CATALYST_COLORS
    directory = assets / 'models' / 'block'
    base = 'lure_beacon_core'
    write_json(directory / f'{base}.json', {
        'parent': 'minecraft:block/block',
        'textures': {'signal': 'singulo:block/lure_beacon_signal', 'particle': '#signal'},
        'elements': core_elements(),
    })
    for stage in CATALYST_COLORS:
        write_json(directory / f'{base}_{stage}.json', {
            'parent': f'singulo:block/{base}',
            'textures': {'signal': f'singulo:block/{base}_{stage}'},
        })
