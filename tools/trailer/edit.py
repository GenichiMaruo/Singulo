"""Join the recorded trailer scenes into one video.

    uv run --no-project --python 3.12 --with numpy --with scipy --with soundfile python -I tools/trailer/edit.py [--ffmpeg PATH]

Reads tools/trailer/cuts.json and the scene recordings in build/trailer/video/<scene>.mp4.
A cut may name a video file of your own instead ("file"); with "optional": true it is left out until the file exists.
Writes build/trailer/video/bgm.wav (made by bgm.py to fit the cuts) and
build/trailer/video/singulo-trailer.mp4 (cuts.json の "size"。既定 1920x1080、60 fps).

With --cuts tools/trailer/cuts-shorts.json it makes the vertical YouTube Shorts version instead
(build/trailer/video/singulo-short.mp4, 1080x1920): "fill": true crops every 16:9 recording to the
output's shape instead of adding black bars, and a cut's "crop" says where (see crop_center).
Its logo card also carries a few lines of text ("logo": {"lines": ...}, see end_card), drawn with Pillow:
add --with pillow to the uv command.
"""
import argparse
import json
import shutil
import subprocess
import sys
from pathlib import Path

ROOT = Path(__file__).resolve().parents[2]
VIDEO = ROOT / 'build' / 'trailer' / 'video'


def clip_path(cut):
    """場面の録画（"scene"）か、自分で撮った動画（"file"。リポジトリからの相対か絶対パス）。"""
    if 'file' in cut:
        p = Path(cut['file'])
        return p if p.is_absolute() else ROOT / p
    return VIDEO / f"{cut['scene']}.mp4"


def crop_center(cut):
    """切り出す位置（横の中心。0 が左端、1 が右端）の ffmpeg の式。t は場面の頭からの秒。

    "crop" は数か、[[秒, 位置], ...]。後者は、その間をなめらかに（ゆっくり出てゆっくり止まる）動かす。
    """
    keys = cut.get('crop', 0.5)
    if not isinstance(keys, list):
        return f'{keys}'
    keys = sorted(keys)
    expr = f'{keys[-1][1]}'
    for (t0, x0), (t1, x1) in reversed(list(zip(keys, keys[1:]))):
        u = f'(t-{t0})/{t1 - t0}'
        expr = f'if(lt(t,{t1}),{x0}+({x1 - x0})*({u})*({u})*(3-2*({u})),{expr})'
    return f'if(lt(t,{keys[0][0]}),{keys[0][1]},{expr})'


def end_card(logo, w, h, path):
    """ロゴの下に載せる文字（"lines"）を、w x h の透明な絵に描く。行は上から順に、横の真ん中にそろえる。

    行ごとに "text"・"font"（C:/Windows/Fonts の中の名前）・"style"（可変字体の太さの名前）・"size"（幅 1080 での
    字の大きさ）・"color"・"gap"（上の行との間。幅 1080 でのピクセル）。最初の行は、ロゴの下端から "gap" 下に置く。
    """
    from PIL import Image, ImageDraw, ImageFilter, ImageFont
    k = min(w, h) / 1080
    text = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(text)
    y = h * logo.get('y', 0.5) + logo['height'] * k / 2
    for line in logo['lines']:
        font = ImageFont.truetype(str(Path('C:/Windows/Fonts') / line['font']), round(line['size'] * k))
        if line.get('style'):
            font.set_variation_by_name(line['style'])
        box = d.textbbox((0, 0), line['text'], font=font)
        y += line.get('gap', 0) * k
        d.text(((w - (box[2] - box[0])) / 2 - box[0], y - box[1]), line['text'], font=font,
               fill=(*line.get('color', [255, 255, 255]), 255))
        y += box[3] - box[1]
    shadow = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    shadow.paste((0, 0, 0, 200), mask=text.split()[3])
    Image.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(10 * k)), text).save(path)


def timeline(spec):
    """Start time of every cut in the finished video, the logo start and the total length."""
    starts = []
    t = 0.0
    for cut in spec['cuts']:
        starts.append(t)
        t += cut['length']
    logo_start = t
    total = t + spec['logo']['seconds']
    return starts, logo_start, total


def main():
    sys.stdout.reconfigure(encoding='utf-8')
    parser = argparse.ArgumentParser()
    parser.add_argument('--ffmpeg', default=shutil.which('ffmpeg') or 'ffmpeg')
    parser.add_argument('--cuts', default=str(ROOT / 'tools' / 'trailer' / 'cuts.json'))
    parser.add_argument('--out', help='既定は cuts の "out"（なければ singulo-trailer.mp4）')
    parser.add_argument('--no-music', action='store_true')
    args = parser.parse_args()
    spec = json.loads(Path(args.cuts).read_text(encoding='utf-8'))
    args.out = args.out or str(VIDEO / spec.get('out', 'singulo-trailer.mp4'))
    # 撮っていない任意の場面（"optional": true。自分で撮るボス戦など）は飛ばして詰める
    for cut in spec['cuts']:
        if cut.get('optional') and not clip_path(cut).exists():
            print(f'skip (not recorded yet): {clip_path(cut)}')
    spec['cuts'] = [c for c in spec['cuts'] if not (c.get('optional') and not clip_path(c).exists())]
    fade = spec['fade']
    w, h = spec.get('size', [1920, 1080])
    starts, logo_start, total = timeline(spec)

    music = VIDEO / ('bgm.wav' if 'out' not in spec else f"{Path(spec['out']).stem}-bgm.wav")
    if not args.no_music:
        sys.path.insert(0, str(Path(__file__).parent))
        import bgm
        bgm.render(spec, starts, logo_start, total, music)

    inputs = []
    filters = []
    for i, cut in enumerate(spec['cuts']):
        clip = clip_path(cut)
        if not clip.exists():
            raise SystemExit(f'missing recording: {clip}')
        # 撮影係が道筋の途中から撮ったときは、撮り始めた時刻が <場面>.json の offset にある
        offset = 0.0
        side = clip.with_suffix('.json')
        if cut.get('scene') and side.exists():
            offset = json.loads(side.read_text(encoding='utf-8')).get('offset', 0.0)
        ss = cut['start'] - offset
        if ss < -1e-3:
            raise SystemExit(f'{clip} starts at {offset:.2f}s, after the cut start {cut["start"]:.2f}s: record it again')
        # length は次の場面までの間隔。重ね合わせの分だけ長く読む
        inputs += ['-ss', f"{max(0.0, ss):.3f}", '-t', f"{cut['length'] + fade:.3f}", '-i', str(clip)]
        if spec.get('fill'):
            # 縦の動画: 横長の録画から出す形の分だけ切り出す（場所は "crop"）
            fit = (f"setpts=PTS-STARTPTS,crop=w='ih*{w}/{h}':h=ih:"
                   f"x='clip(({crop_center(cut)})*iw-ow/2,0,iw-ow)':y=0,scale={w}:{h}:flags=lanczos")
        else:
            # 自分で撮った動画は大きさやコマ数が違うことがあるので、w x h・60fps にそろえる
            fit = (f'scale={w}:{h}:force_original_aspect_ratio=decrease:flags=lanczos,'
                   f'pad={w}:{h}:(ow-iw)/2:(oh-ih)/2')
        filters.append(f'[{i}:v]{fit},setsar=1,fps=60,format=yuv420p,setpts=PTS-STARTPTS,fps=60[c{i}]')
    logo = spec['logo']
    n = len(spec['cuts'])
    # ロゴは四角い絵なので、縁を丸くぼかして黒になじませる（一度だけ作る）
    masked = VIDEO / 'logo_masked.png'
    size = logo['height'] * min(w, h) // 1080          # 縦の動画では幅に合わせる
    subprocess.run([args.ffmpeg, '-hide_banner', '-loglevel', 'error', '-y', '-i', str(ROOT / logo['image']),
                    '-vf', f"scale={size}:{size}:flags=lanczos,format=rgba,"
                           f"geq=r='r(X,Y)':g='g(X,Y)':b='b(X,Y)':a='255*clip(2.2-2.4*hypot(X-W/2,Y-H/2)/(W/2),0,1)'",
                    '-frames:v', '1', str(masked)], check=True)
    inputs += ['-loop', '1', '-framerate', '60', '-t', f"{logo['seconds']:.3f}", '-i', str(masked)]
    card = f"color=c=black:s={w}x{h}:r=60:d={logo['seconds']:.3f}[bg];"            f"[{n}:v]format=rgba,fade=t=in:st=0.3:d=1.2:alpha=1[logo];"            f"[bg][logo]overlay=(W-w)/2:H*{logo.get('y', 0.5)}-h/2:shortest=1"
    if logo.get('lines'):
        # 文字はロゴより少し遅れて浮かび上がる
        lines = VIDEO / f"{Path(args.out).stem}-card.png"
        end_card(logo, w, h, lines)
        inputs += ['-loop', '1', '-framerate', '60', '-t', f"{logo['seconds']:.3f}", '-i', str(lines)]
        card += f"[lg];[{n + 1}:v]format=rgba,fade=t=in:st=1.0:d=1.0:alpha=1[txt];[lg][txt]overlay=0:0:shortest=1"
    filters.append(f"{card},format=yuv420p,setpts=PTS-STARTPTS,fps=60[c{n}]")
    # 場面どうしは短い重ね合わせでつなぐ。xfade の offset は、次の場面が始まる時刻
    last = 'c0'
    for i in range(1, n + 1):
        offset = starts[i] if i < n else logo_start
        out = f'x{i}'
        filters.append(f'[{last}][c{i}]xfade=transition=fade:duration={fade}:offset={offset:.3f}[{out}]')
        last = out
    filters.append(f'[{last}]fade=t=in:st=0:d=0.8,fade=t=out:st={total - 1.2:.3f}:d=1.2[v]')

    cmd = [args.ffmpeg, '-hide_banner', '-loglevel', 'error', '-y', *inputs]
    maps = ['-map', '[v]']
    if not args.no_music:
        maps += ['-map', f"{inputs.count('-i')}:a", '-c:a', 'aac', '-b:a', '256k']
        cmd += ['-i', str(music)]
    cmd += ['-filter_complex', ';'.join(filters), *maps,
            '-c:v', 'libx264', '-preset', 'slow', '-crf', '16', '-pix_fmt', 'yuv420p', '-r', '60',
            '-movflags', '+faststart', '-t', f'{total:.3f}', args.out]
    subprocess.run(cmd, check=True)
    print(f'{args.out}  {total:.1f} s')
    for cut, start in zip(spec['cuts'], starts):
        print(f"  {start:6.2f}  {cut.get('scene') or cut.get('file')}")
    print(f'  {logo_start:6.2f}  logo')


if __name__ == '__main__':
    main()
