"""YouTube のサムネイル（1280x720）を作る。炉の場面の 4K の絵から切り出し、左に題名を載せる。

    uv run --no-project --python 3.12 --with pillow python -I tools/trailer/thumbnail.py --ffmpeg <ffmpeg.exe>

できる物: build/trailer/video/thumbnail.jpg（2 MB 未満）。
--vertical を付けると、ショート用の縦（1080x1920）の build/trailer/video/thumbnail-short.jpg を作る
（ブラックホールを真ん中に置き、文字は上にまとめる）。
--mv2 は第2作の雲海の庭。素材と出力は build/trailer-mv2/video に分ける。
"""
import argparse
import subprocess
from pathlib import Path

from PIL import Image, ImageDraw, ImageEnhance, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parents[2]
VIDEO = ROOT / 'build' / 'trailer' / 'video'
FONTS = Path('C:/Windows/Fonts')


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--ffmpeg', default='ffmpeg')
    ap.add_argument('--mv2', action='store_true', help='第2作の雲海の庭を使う')
    ap.add_argument('--clip')
    ap.add_argument('--at', type=float, help='切り出す時刻（クリップの中の秒）')
    ap.add_argument('--out', help='既定は thumbnail.jpg（--vertical なら thumbnail-short.jpg）')
    ap.add_argument('--vertical', action='store_true', help='ショート用の縦（1080x1920）')
    ap.add_argument('--font', default='seguibl.ttf', help='題名の字体（C:/Windows/Fonts の中の名前か、パス）')
    ap.add_argument('--font-style', default=None, help='可変字体の太さの名前（bahnschrift.ttf なら Bold など）')
    ap.add_argument('--sub-font', default='bahnschrift.ttf', help='黄色の 2 行の字体')
    ap.add_argument('--sub-font-style', default='SemiBold', help='黄色の 2 行の可変字体の太さの名前（可変でない字体のときは none）')
    args = ap.parse_args()

    video = ROOT / 'build/trailer-mv2/video' if args.mv2 else VIDEO
    clip = args.clip or str(video / ('mv2_garden.mp4' if args.mv2 else 'base_reactor.mp4'))
    at = args.at if args.at is not None else (5.63 if args.mv2 else 3.5)
    lines = ('BUILD YOUR OWN SKY', 'UNDERGROUND') if args.mv2 else ('FROM A THERMOCOUPLE', 'TO A BLACK HOLE')
    frame = video / 'thumbnail_source.png'
    subprocess.run([args.ffmpeg, '-v', 'error', '-y', '-ss', str(at), '-i', clip, '-frames:v', '1', str(frame)], check=True)
    im = Image.open(frame).convert('RGB')
    if args.vertical:
        vertical(im, args, lines, args.out or str(video / 'thumbnail-short.jpg'))
        return
    args.out = args.out or str(video / 'thumbnail.jpg')
    # 第2作は右の桜と橋の先のアンドロイドを残すために広めに切り出す。
    w = im.width * (3104 if args.mv2 else 2700) // 3840
    h = w * 9 // 16
    y0 = im.height * (200 if args.mv2 else 379) // 2160
    im = im.crop((0, y0, w, y0 + h)).resize((1280, 720), Image.LANCZOS)
    im = ImageEnhance.Color(ImageEnhance.Contrast(im).enhance(1.12)).enhance(1.1)

    # 左を暗くして、文字の下地にする
    shade = Image.new('L', (1280, 720))
    d = ImageDraw.Draw(shade)
    for x in range(1280):
        a = min(1.0, max(0.0, 1.25 - x / 640)) ** 1.2
        if args.mv2:
            # 降着円盤が文字の背後まで続く。見出しの終わりまで暗くして、中心の手前で透明にする。
            u = min(1.0, max(0.0, (x - 430) / 455))
            a = (1 - 0.115 * x / 885) * (1 - u * u * (3 - 2 * u))
        d.line([(x, 0), (x, 720)], fill=int((241 if args.mv2 else 225) * a))
    im = Image.composite(Image.new('RGB', (1280, 720), (8, 6, 18)), im, shade)

    text = Image.new('RGBA', (1280, 720), (0, 0, 0, 0))
    t = ImageDraw.Draw(text)
    title = fit(args.font, args.font_style, 'SINGULO', 566 if args.mv2 else 640, 150)
    sub = fit(args.sub_font, args.sub_font_style, lines[0], 520, 40 if args.mv2 else 34, lines[1])
    small = ImageFont.truetype(str(FONTS / 'bahnschrift.ttf'), 28 if args.mv2 else 30)
    x = 58
    # 題名は字の上端が 230 に来るように置き、下の行はその下に続ける（字体で高さが違っても重ならない）
    box = t.textbbox((0, 0), 'SINGULO', font=title)
    t.text((x - box[0], 230 - box[1]), 'SINGULO', font=title, fill=(255, 255, 255, 255))
    y = 230 + (box[3] - box[1]) + 34
    sb = sub.getbbox(lines[0])
    line = (sb[3] - sb[1]) * 1.55
    for i, words in enumerate(lines):
        t.text((x + 6 - sb[0], y + i * line - sb[1]), words, font=sub, fill=(255, 205, 120, 255))
    t.text((x + 6, y + 2 * line + 34), 'Minecraft 26.1.2 / 1.21.1 / 1.20.1  Tech Mod', font=small, fill=(200, 205, 225, 255))
    shadow = Image.new('RGBA', (1280, 720), (0, 0, 0, 0))
    shadow.paste((0, 0, 0, 200), mask=text.split()[3])
    shadow = shadow.filter(ImageFilter.GaussianBlur(10))
    out = Image.alpha_composite(Image.alpha_composite(im.convert('RGBA'), shadow), text)
    out.convert('RGB').save(args.out, quality=93)
    print(args.out)


def vertical(im, args, lines, out_path):
    """ショート用。4K の絵の高さいっぱいを 9:16 で切り出し（ブラックホールが横の真ん中、高さ 0.45 の所）、
    上を暗くして文字を真ん中そろえで載せる。下と右はショートの画面の名前やボタンが重なるので、文字を置かない。"""
    W, H = 1080, 1920
    cw = im.height * 9 // 16
    x0 = im.width // 2 - cw // 2
    im = im.crop((x0, 0, x0 + cw, im.height)).resize((W, H), Image.LANCZOS)
    im = ImageEnhance.Color(ImageEnhance.Contrast(im).enhance(1.12)).enhance(1.1)

    shade = Image.new('L', (W, H))
    d = ImageDraw.Draw(shade)
    for y in range(H):
        top = min(1.0, max(0.0, 1.12 - y / 820)) ** 1.3          # 上 900 ピクセルほどを、上ほど暗く（文字の下はほぼ黒）
        if args.mv2:
            u = min(1.0, max(0.0, (y - 410) / 445))
            top = (1 - 0.19 * y / 855) * (1 - u * u * (3 - 2 * u))
        bottom = min(1.0, max(0.0, (y - 1500) / 420)) ** 1.5     # 下の端も少し落とす
        d.line([(0, y), (W, y)], fill=int(235 * max(top, 0.8 * bottom)))
    im = Image.composite(Image.new('RGB', (W, H), (8, 6, 18)), im, shade)

    text = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    t = ImageDraw.Draw(text)
    version = 'Minecraft 26.1.2 / 1.21.1 / 1.20.1  Tech Mod'
    title = fit(args.font, args.font_style, 'SINGULO', 880, 220)
    sub = fit(args.sub_font, args.sub_font_style, lines[0], 760, 54, lines[1])
    small = fit('bahnschrift.ttf', None, version, 820, 34)

    def center(y, words, font, fill):
        b = t.textbbox((0, 0), words, font=font)
        t.text(((W - (b[2] - b[0])) / 2 - b[0], y - b[1]), words, font=font, fill=fill)
        return y + b[3] - b[1]

    y = center(150, 'SINGULO', title, (255, 255, 255, 255)) + 46
    line = (sub.getbbox(lines[0])[3] - sub.getbbox(lines[0])[1]) * 1.55
    for i, words in enumerate(lines):
        center(y + i * line, words, sub, (255, 205, 120, 255))
    center(y + 2 * line + 30, version, small, (200, 205, 225, 255))
    shadow = Image.new('RGBA', (W, H), (0, 0, 0, 0))
    shadow.paste((0, 0, 0, 200), mask=text.split()[3])
    shadow = shadow.filter(ImageFilter.GaussianBlur(12))
    out = Image.alpha_composite(Image.alpha_composite(im.convert('RGBA'), shadow), text)
    out.convert('RGB').save(out_path, quality=93)
    print(out_path)


def fit(font, style, text, width, size, *others):
    """text（と others）が横 width ピクセル、字の高さ size までに収まる大きさの字体。"""
    path = font if Path(font).is_absolute() else str(FONTS / font)
    for s in range(240, 12, -1):
        f = ImageFont.truetype(path, s)
        if style and style.lower() != 'none':
            f.set_variation_by_name(style)
        b = f.getbbox(text)
        if b[3] - b[1] <= size and all(f.getbbox(o)[2] - f.getbbox(o)[0] <= width for o in (text, *others)):
            return f
    return f


if __name__ == '__main__':
    main()
