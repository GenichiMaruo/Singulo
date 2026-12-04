"""Lure beacon textures on a 16-texel-per-block grid, with aligned 32px HD variants."""

from PIL import Image, ImageDraw


def _metal(size):
    # Graphite housing / ceramic trim, copper winding / recessed steel deck.
    tiles = (
        (("23333331", "21112220", "22222210", "22221220",
          "21122220", "22222210", "12221110", "10000000"),
         ((34, 41, 50), (48, 57, 66), (57, 69, 80), (82, 98, 109))),
        (("23333331", "22223221", "22222221", "22221221",
          "22222221", "22122221", "22222111", "11110000"),
         ((86, 91, 91), (132, 141, 139), (179, 187, 180), (218, 221, 206))),
        (("23333332", "12222221", "11111110", "00000100",
          "23323332", "12222221", "11111111", "00000000"),
         ((71, 46, 44), (129, 70, 46), (191, 111, 60), (236, 168, 96))),
        (("11111111", "13022231", "20022202", "22200222",
          "22211222", "20222202", "23022232", "11111111"),
         ((43, 51, 59), (63, 74, 82), (79, 92, 99), (147, 158, 155))),
    )
    scale = size // 16
    image = Image.new('RGB', (size, size))
    for y in range(size):
        for x in range(size):
            u, v = x // scale, y // scale
            rows, palette = tiles[2 * (v // 8) + u // 8]
            color = palette[int(rows[v % 8][u % 8])]
            # A fine horizontal brushed finish at HD resolution.
            grain = (x // 5 + 3 * y) % 5 - 2 if scale > 1 else 0
            image.putpixel((x, y), tuple(c + grain for c in color))
    return image


def _swatch(image, x, y, rows, palette):
    for dy, row in enumerate(rows):
        for dx, color in enumerate(row):
            image.putpixel((x + dx, y + dy), palette[int(color)])


def _base(size):
    # The raised deck and lower plinth use the same steel. The side has its own two-pixel lip.
    steel = ((32, 40, 48), (49, 61, 72), (65, 77, 86),
             (83, 95, 102), (104, 116, 121), (152, 161, 158))
    image = Image.new('RGB', (16, 16), steel[2])
    deck = (
        '23333333333332', '25333333333352', '33112222221132', '33132222223132',
        '33233222233232', '33223222232232', '33222233222232', '33222233222232',
        '33223222232232', '33233222233232', '33132222223132', '33112222221132',
        '25333333333352', '21111111111112',
    )
    _swatch(image, 1, 0, deck, steel)
    _swatch(image, 1, 14, ('34434333343443', '21112000021112'), steel)
    if size == 32:
        image = image.resize((32, 32), Image.Resampling.NEAREST)
        draw = ImageDraw.Draw(image)
        for x in (4, 26):
            for y in (2, 24):
                draw.point((x + 1, y + 1), steel[1])  # Slot cut into each fastener.
        for x in (8, 18):
            draw.line((x, 29, x + 4, 29), fill=steel[2])
    return image


def _signal(size, lit, catalyst=None):
    # Side facets of the entire tapered crystal occupy a shared 4×8 region.
    palette = (((204, 101, 46), (242, 131, 50), (255, 173, 72),
                (255, 206, 112), (255, 227, 154), (255, 244, 202))
               if lit else ((88, 58, 54), (119, 66, 47), (150, 81, 51),
                            (182, 106, 64), (208, 138, 83), (228, 182, 133)))
    if catalyst is not None:
        # Keep the cuts and glints of the glass in the catalyst item's hue.
        palette = tuple(tuple(round(channel * shade + (255 - channel) * glint) for channel in catalyst)
                        for shade, glint in ((0.49, 0), (0.69, 0), (0.86, 0), (1, 0), (1, 0.36), (1, 0.74)))
    image = Image.new('RGB', (16, 16), palette[1])
    _swatch(image, 6, 0, ('1332', '1522', '1431', '3421', '4320', '3210', '2321', '1210'), palette)
    _swatch(image, 1, 2, ('3452', '3432', '2321', '2210'), palette)  # Crystal caps.
    _swatch(image, 12, 2, ('54', '32'), palette)                    # Electrode contacts.
    panel = ((26, 34, 41), (53, 65, 72), palette[2], palette[4])
    bars = ('03223', '13221') if lit else ('01002', '11111')
    _swatch(image, 2, 11, (*bars, bars[-1]), panel)
    if size == 32:
        image = image.resize((32, 32), Image.Resampling.NEAREST)
        draw = ImageDraw.Draw(image)
        draw.line((15, 4, 14, 7), fill=palette[5])
        draw.line((14, 9, 13, 12), fill=palette[3])
        draw.point((25, 4), fill=palette[5])
    return image


def textures(block_dir, hd_block_dir):
    from raid_content import CATALYST_COLORS
    for directory, size in ((block_dir, 16), (hd_block_dir, 32)):
        directory.mkdir(parents=True, exist_ok=True)
        _metal(size).save(directory / 'lure_beacon_metal.png')
        _base(size).save(directory / 'lure_beacon_base.png')
        for lit, suffix in ((False, ''), (True, '_on')):
            _signal(size, lit).save(directory / f'lure_beacon_signal{suffix}.png')
        for stage, color in CATALYST_COLORS.items():
            _signal(size, True, color).save(directory / f'lure_beacon_core_{stage}.png')
