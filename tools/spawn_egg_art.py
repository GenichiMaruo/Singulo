"""スポーンエッグの絵（26.1.2 だけ）。

26.1 の本体の卵は、2色の模様ではなく、生き物の顔や持ち物を卵の形にまとめた1枚ずつの絵になっている。それにそろえる。
絵は 16×16 の文字で書く。陰を付ける色（面）は、左上から光を当て、卵の縁を濃くする。そのままの色（飾り）は、
武器・耳・翼・光のように、卵の外へはみ出すものと光るものに使う。
"""
import zlib
from pathlib import Path

from PIL import Image

S = 16


def rgb(h):
    return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4))


def shade(c, k):
    """k が正なら白へ、負なら少し青みのある暗い色へ寄せる。"""
    to = (255, 255, 255) if k > 0 else (14, 10, 26)
    k = min(1, abs(k))
    return tuple(round(a + (b - a) * k) for a, b in zip(c, to))


def paint(rows, solid, flat):
    """solid: 陰を付ける面の色。flat: そのままの色。"""
    assert len(rows) == S and all(len(r) == S for r in rows), [len(r) for r in rows]
    body = {(x, y) for y in range(S) for x in range(S) if rows[y][x] in solid}
    im = Image.new('RGBA', (S, S))
    for y in range(S):
        for x in range(S):
            k = rows[y][x]
            if k == '.':
                continue
            if k in flat:
                im.putpixel((x, y), rgb(flat[k]) + (255,))
                continue
            # 卵の縁は、左上ほど明るく、右下ほど濃い
            slope = ((x - 7.5) + 1.3 * (y - 7.5)) / 14
            if any(p not in body and not inside(rows, flat, p) for p in ((x - 1, y), (x + 1, y), (x, y - 1), (x, y + 1))):
                level = -0.42 - 0.24 * slope
            else:
                near = ((x - 5.5) ** 2 + (y - 4.5) ** 2) ** 0.5
                level = 0.26 if near < 1.6 else 0.12 if near < 3.2 else -0.02 - 0.24 * max(0, slope)
                if level > 0:
                    level *= 0.35 + 0.65 * max(rgb(solid[k])) / 255    # 暗い面は、光が当たっても灰色に浮かない
                level += (zlib.crc32(bytes((x, y))) % 3 - 1) * 0.025
            im.putpixel((x, y), shade(rgb(solid[k]), level) + (255,))
    return im


def inside(rows, flat, p):
    """卵の中の光や目（そのままの色）の隣を、卵の縁と間違えない。"""
    x, y = p
    if not (0 <= x < S and 0 <= y < S) or rows[y][x] not in flat:
        return False
    half = EGG[y]
    return 8 - half <= x < 8 + half


# 本体の中くらいの卵と同じ輪郭（各段の半分の幅）
EGG = [0, 2, 3, 4, 5, 5, 6, 6, 6, 6, 6, 6, 5, 4, 3, 0]


def overlay(rows, marks):
    """marks: (x, y, 文字列) を重ねる。空白は下の絵を残す。"""
    out = [list(r) for r in rows]
    for x, y, text in marks:
        for i, ch in enumerate(text):
            if ch != ' ':
                out[y][x + i] = ch
    return [''.join(r) for r in out]


ANDROID = [
    '................',
    '......HHHH......',
    '.....HHHHHH.....',
    '....HHHHHHAH....',
    '...HHHHHHHAHH...',
    '...HHHHHHHAHH...',
    '..HHHHHHHHHAHH..',
    '..HHHSSHHSSHHH..',
    '..HHSWISSWISHH..',
    '..HHSEESSEESHH..',
    '..HHCSSSSSSCHH..',
    '..HLLLLLLLLLLH..',
    '...LKKKGGKKKL...',
    '....LLLLLLLL....',
    '.....aaaaaa.....',
    '................',
]


def android(hair, streak, eye, iris, accent, marks, flat=None, mirror=False):
    """mirror: 髪の差し色と横の髪が、画面の左にある型。"""
    rows = [r[::-1] for r in ANDROID] if mirror else ANDROID
    rows = overlay([r.replace('IW', 'WI') for r in rows], marks)   # 白目はいつも画面の左
    return paint(rows, {'H': hair, 'A': streak, 'S': 'f6dccf', 'C': 'eeb0a8', 'L': 'd6d9df', 'K': '23242e', 'a': accent},
                 {'W': 'ffffff', 'I': iris, 'E': eye, 'G': accent, **(flat or {})})


def tail(side, tip):
    """横で結んだ髪。先だけ差し色。"""
    x = 14 if side > 0 else 1
    return [(x, 7, 'h'), (x, 8, 'h'), (x, 9, 'h'), (x + (side > 0) - (side < 0), 8, 'h'), (x + (side > 0) - (side < 0), 9, tip), (x, 10, tip)]


def eggs():
    out = {}
    out['blade'] = android('c9cede', '4fb4cc', '6edcff', '1f7fc0', '78e1ff', [
        *tail(1, 'b'), (1, 3, 'n'), (0, 4, 'nc'), (0, 5, 'cw'), (0, 6, 'cw'), (0, 7, 'cw'), (0, 8, 'cw'), (0, 9, 'cw'),
        (0, 10, 'gg'), (0, 11, 'gk'), (1, 12, 'kg')],
        {'n': 'b4f6ee', 'c': '4fd0d8', 'w': 'eaffff', 'g': 'b9bdc7', 'k': '5a5e6a', 'h': '8f95a8', 'b': '3f9db6'})
    out['whip'] = android('2b2838', 'b23a86', 'ff7ad4', '9a1f6c', 'ff6cc4', [
        *tail(1, 'b'), (1, 8, 'g'), (1, 9, 'g'), (1, 10, 'k'), (0, 11, 'pq'), (0, 12, 'p'), (0, 13, 'pq'), (1, 14, 'ppq'), (3, 15, 'pppqpppp'),
        (11, 14, 'qpp'), (13, 13, 'pq'), (14, 12, 'p')],
        {'g': '6b6f7c', 'k': '33353f', 'p': 'ff6cc4', 'q': 'ffd2ee', 'h': '1b1924', 'b': 'b23a86'}, mirror=True)
    out['saber'] = android('c4c8d4', 'b8923a', 'ffc94e', 'a86a10', 'ffc25a', [
        *tail(1, 'b'), (1, 0, 'y'), (0, 1, 'yw'), (0, 2, 'yw'), (0, 3, 'yw'), (0, 4, 'yw'), (0, 5, 'yw'), (0, 6, 'yw'), (0, 7, 'yw'), (0, 8, 'yw'),
        (0, 9, 'yy'), (0, 10, 'gg'), (1, 11, 'k'), (1, 12, 'k')],
        {'y': 'ffd75a', 'w': 'fffbe0', 'g': 'a7abb5', 'k': '3b3d49', 'h': '8d92a2', 'b': 'b8923a'})
    out['axe'] = android('96482c', 'd4552a', 'ff9058', 'b03a10', 'ff6e3a', [
        *tail(1, 'b'), (1, 0, 'g'), (0, 1, 'wkw'), (0, 2, 'okow'), (0, 3, 'okow'), (0, 4, 'oko'), (0, 5, 'wkw'), (1, 6, 'k'), (1, 7, 'k'), (1, 8, 'r'),
        (1, 9, 'r'), (1, 10, 'r'), (1, 11, 'k'), (1, 12, 'k'), (1, 13, 'g')],
        {'o': 'ff6e3a', 'w': 'ffe2cf', 'g': '8c94a2', 'k': '3c424e', 'r': '6e4838', 'h': '6a3020', 'b': 'd4552a'})
    bit = [(1, 4, 'p'), (0, 5, 'pwp'), (1, 6, 'q'), (14, 4, 'p'), (13, 5, 'pwp'), (14, 6, 'q'), (0, 10, 'p'), (0, 11, 'wp'), (0, 12, 'q'),
           (15, 10, 'p'), (14, 11, 'pw'), (15, 12, 'q')]
    out['bit'] = android('262c50', '7d55b8', 'cdb2ff', '4a32a8', 'ab7cff', bit,
                         {'p': 'ab7cff', 'w': 'f3eaff', 'q': '6b48b8'}, mirror=True)
    out['gunner'] = android('9fbcd6', '3f6fb0', '78f0e0', '18907f', '66ead4', [
        *tail(1, 'b'), (1, 3, 't'), (1, 4, 'k'), (1, 5, 'g'), (1, 6, 'g'), (1, 7, 'g'), (0, 8, 'gl'), (0, 9, 'gt'), (0, 10, 'gt'), (0, 11, 'gl'),
        (0, 12, 'kk'), (1, 13, 'k')],
        {'t': '9ffff0', 'g': 'aeb4c0', 'l': 'dfe3ea', 'k': '4a4f5c', 'h': '6d8aa8', 'b': '3f6fb0'})
    out['katana'] = android('241f26', 'a8202e', 'ff5c6c', '8c0f1e', 'ff4858', [
        *tail(1, 'b'), (0, 10, 'r'), (0, 11, 'rg'), (1, 12, 'rg'), (2, 13, 'yy'), (11, 13, 'kk'), (12, 14, 'kk'), (13, 15, 'kr')],
        {'r': 'd03444', 'g': '701822', 'y': 'e0b860', 'k': '2c2630', 'h': '17131a', 'b': 'a8202e'})
    out['spark'] = android('40444f', 'b8a82a', 'f6ec62', '8f7d08', 'fff05a', [
        (1, 4, 'y'), (0, 5, 'yw'), (1, 6, 'y'), (0, 7, 'y'), (0, 8, 'yw'), (1, 9, 'y'), (0, 10, 'y'),
        (14, 4, 'y'), (14, 5, 'wy'), (14, 6, 'y'), (15, 7, 'y'), (14, 8, 'wy'), (14, 9, 'y'), (15, 10, 'y'),
        (2, 11, 'dd'), (12, 11, 'dd')],
        {'y': 'ffe93c', 'w': 'fffce0', 'd': 'c89a4a'})
    out['shift'] = android('9cc8a4', 'd3dade', '6ff0cf', '14907a', '8fe6ff', [
        *tail(1, 'b'), (3, 0, 't'), (3, 1, 'mt'), (3, 2, 'mh'), (12, 0, 't'), (11, 1, 'tm'), (11, 2, 'hm'),
        (0, 9, 'gg'), (0, 10, 'cc'), (0, 11, 'gg')],
        {'t': 'c8f0cc', 'm': '86b690', 'h': '6f9c7a', 'b': 'd3dade', 'c': '8fe6ff', 'g': '8a92a0'})
    out['scythe'] = android('d9d7e2', '22232c', 'f6c45c', '9c6410', 'fff2dc', [
        *tail(1, 'b'), (1, 0, 'kkkkkkkkk'), (0, 1, 'kkkwwww'), (9, 1, ' kk'), (1, 2, 'gw'), (12, 2, 'k'), (1, 3, 'k'), (1, 4, 'k'), (1, 5, 'k'),
        (1, 6, 'k'), (1, 7, 'k'), (1, 8, 'g'), (1, 9, 'k'), (1, 10, 'k'), (1, 11, 'g'), (1, 12, 'k'), (1, 13, 'k'), (1, 14, 'g')],
        {'k': '1f1f29', 'w': 'bfe6ff', 'g': '767a88', 'h': '9f9db0', 'b': '22232c'})
    out['medic'] = android('dcb2c0', '62b894', '86f4c4', '18875e', '7cf7be', [
        *tail(1, 'b'), (4, 3, 'x'), (3, 4, 'xxx'), (4, 5, 'x'), (1, 8, 'g'), (0, 9, 'ggg'), (1, 10, 'g')],
        {'x': '2fcf8a', 'g': '7cf7be', 'h': 'a87f8e', 'b': '62b894'})
    out = {name + '_android': im for name, im in out.items()}

    out['security_drone'] = paint([
        '.......kk.......',
        '.......kk.......',
        '.....WWWWWW.....',
        '....WWWWWWWW....',
        '...WWVVVVVVWW...',
        '...WWVwwVVVWW...',
        '..WWWVwVVVVWWW..',
        '..WWWVVVVVVWWW..',
        'kkWWWVVVVVVWWWkk',
        'dkGGGGVVVVGGGGkd',
        'ddGGGGGGGGGGGGdd',
        '..WWWWWWWWWWWW..',
        '...WWWWvvWWWW...',
        '....WWWvvWWW....',
        '.....GGvvGG.....',
        '................',
    ], {'W': 'eceef0', 'G': 'a2a8b0'}, {'V': '78d8f2', 'w': 'e2fbff', 'v': '58bfe0', 'k': '3a3c4a', 'd': '23242e'})
    out['horizon_warden'] = paint([
        '.......vv.......',
        '......KKKK......',
        '.....KKKKKK.....',
        '....KLLLLLLK....',
        '...KKdvvvvdKK...',
        '...KKLLLLLLKK...',
        'ooKKKKLLLLKKKKoo',
        'llOOOOOOOOOOOOll',
        'ooOLLLccccLLLOoo',
        'kkOLLcbbbbcLLOkk',
        'kkOLLcbbbbcLLOkk',
        'vkOOLLccccLLOOkv',
        '...KOOOOOOOOK...',
        '....KKKvvKKK....',
        '.....KKvvKK.....',
        '................',
    ], {'K': '33364a', 'L': 'dfe1e6', 'O': 'c8963e'},
        {'v': '86e6ff', 'd': '14141c', 'c': '5fa6bc', 'b': '08080c', 'o': 'b07e30', 'l': 'e8eaee', 'k': '2a2c3c'})
    out['echo_sentinel'] = paint([
        '....rrrrrrrr....',
        '...r..TTTT..r...',
        '.....TTTTTT.....',
        '....TTTTTTTT....',
        '...TTLLLLLLTT...',
        '...TTTTTTTTTT...',
        '.tTTDDDDDDDDTTt.',
        '.tTTDDDwwDDDTTt.',
        '.tTTDDwwwwDDTTt.',
        '.eTTDDDggDDDTTe.',
        '.eTTDDDDDDDDTTe.',
        '.eLLLLLLLLLLLLe.',
        '...DDDDDDDDDD...',
        '....TTTTTTTT....',
        '.....DDDDDD.....',
        '................',
    ], {'T': '76cfdc', 'D': '2f83a4', 'L': 'd4eef2'}, {'r': 'a8eef8', 'w': 'f4ffff', 'g': 'a9b9c2', 't': '4ca6bf', 'e': 'cfd8dc'})
    out['gravity_remnant'] = paint([
        '............ddd.',
        '......PPPP..dfd.',
        '.....PPPPPP.dfd.',
        'mmm.PPppppPP....',
        'mgmPppllllppP...',
        'mm.PplbbbblpP...',
        '..PplbbbbbblpP..',
        '..PplbbbbbblpP..',
        '..PplbbbbbblpP..',
        '..PplbbbbbblpPdd',
        '..PPplbbbblpPPfd',
        'ddPPppllllppPPdd',
        'df.PPPppppPPP...',
        'dd..PPPPPPPPgmm.',
        '.....PPPPPP.mmg.',
        '................',
    ], {'P': '5d3aa6'}, {'p': '9a6cff', 'l': 'e2d2ff', 'b': '060409', 'd': '2b2b33', 'f': '4a4a56', 'm': 'd8d4bc', 'g': '5f8a3c'})
    out['ergosphere_leviathan'] = paint([
        '................',
        '......KKKK......',
        '.....KKKKKK.....',
        '....LLLLLLLL....',
        '...KKKKKKKKKK...',
        '...KtPPPPPPtK...',
        'l.KKPPppppPPKK.l',
        'lkKPPpbbbbpPPKkl',
        'lkKPpbbbbbbpPKkl',
        'lkKPpbbbbbbpPKkl',
        '.lKPPpbbbbpPPKl.',
        '..KKPPppppPPKK..',
        '...KKPPPPPPKK...',
        '....LLLLLLLL....',
        '.....KKKKKK.....',
        '................',
    ], {'K': '24242c', 'L': 'c6c8cc', 'P': '5a36a0'},
        {'p': '9a70ff', 'b': '050408', 't': '4fd8c8', 'l': 'aeb0b6', 'k': '1a1a21'})
    out['last_archivist'] = paint([
        'w..............w',
        'ww....OOOO....ww',
        'www..OOKKOO..www',
        'uwwwOOKllKOOwwwu',
        '.uwOOKlttlKOOwu.',
        '.uuOOKlttlKOOuu.',
        '..ROOOKllKOOOR..',
        '..RROOOKKOOORR..',
        '..RRRROOOORRRR..',
        '..RRRRRRRRRRRR..',
        '..RRRRRRRRRRRR..',
        '..oooooooooooo..',
        '...RRRRRRRRRR...',
        '....PPPPPPPP....',
        '.....PPPPPP.....',
        '................',
    ], {'O': 'f0c060', 'K': '2e2c34', 'R': '5c564e', 'P': '6a48d0'},
        {'w': 'f6e6c2', 'u': 'c9a871', 'l': 'dfe6ea', 't': '5fe0d0', 'o': 'ffd27a'})
    out['foundry_overseer'] = paint([
        '...cc......cc...',
        '...cc.MMMM.cc...',
        '....cMMMMMMc....',
        '....MMMMMMMM....',
        '...MmKKKKKKmM...',
        '...MmKrrrrKmM...',
        '..MKmrffffrmKM..',
        '..MKmrfyyfrmKM..',
        '..MKmrfyyfrmKM..',
        '..MKmrffffrmKM..',
        '..MKmKrrrrKmKM..',
        '..MKmKKKKKKmKM..',
        '...MMMMMMMMMM...',
        '....KMKKKKMK....',
        '.....MMMMMM.....',
        '................',
    ], {'M': '8a909c', 'K': '2c2a30'}, {'c': '1e1e24', 'm': '7c828f', 'r': '8e2a26', 'f': 'f04a34', 'y': 'ffd0a0'})
    nine = [''.join(h if h != ' ' else e for h, e in zip(h, e)) for h, e in zip([
        '    c  cc  c    ',
        ' c  tu tt ut  c ',
        ' tt ut    tu tt ',
        '  ttu      utt  ',
        'c  u        u  c',
        'ttu          utt',
        ' ttu        utt ',
        'c              c',
        'tt            tt',
        'utt          ttu',
        '                ',
        ' tt          tt ',
        'ttu          utt',
        'c              c',
        '                ',
        '                '], ANDROID)]
    out['nine_tails'] = paint(nine, {'H': 'd2d6e0', 'A': '58b8d6', 'S': 'f6dccf', 'C': 'eeb0a8', 'L': 'f0f1f3', 'K': '23242e', 'a': '78e1ff'},
                              {'W': 'ffffff', 'I': '1f7fc0', 'E': '6edcff', 'G': '78e1ff', 't': 'e4e5e8', 'u': 'a6a9b2', 'c': '8af0ff'})
    return out


def write(directory):
    """各 <生き物>_spawn_egg.png を書き、名前の一覧を返す。"""
    directory = Path(directory)
    directory.mkdir(parents=True, exist_ok=True)
    names = []
    for name, im in eggs().items():
        im.save(directory / f'{name}_spawn_egg.png', optimize=True)
        names.append(f'{name}_spawn_egg')
    return names
