"""mob-motion.gradle の連番を4視点の動画にまとめる。ffmpeg が必要。"""
import argparse
import csv
from pathlib import Path
import subprocess
import tempfile

VIEWS = ['front', 'side', 'back', 'high']
FRAMES = 24
LENGTH = 3600


def run(*args):
    subprocess.run(['ffmpeg', '-nostdin', '-hide_banner', '-loglevel', 'error', '-y', *args], check=True)


def inputs(folder):
    return [opt for view in VIEWS for opt in ('-threads', '1', '-framerate', '20/3', '-i', folder / view / '%02d.png')]


def clip(folder, output):
    # 3tickごとの実写を20fpsに保持。間の画像を合成しない。
    filters = ['[0:v][1:v][2:v][3:v]xstack=inputs=4:layout=0_0|w0_0|0_h0|w0_h0,'
               'pad=iw:ih+42:0:42:color=0x101A23,'
               'drawtext=fontsize=23:fontcolor=white:x=15:y=9:text=' + folder.name]
    for index, name in enumerate(VIEWS):
        filters.append(f'drawtext=fontsize=17:fontcolor=white:box=1:boxborderw=5:boxcolor=0x101A23@0.75:'
                       f'x=12+{640*(index%2)}:y=54+{480*(index//2)}:text={name.upper()}')
    filters += ['fps=20', 'format=yuv420p[v]']
    run(*inputs(folder), '-filter_complex_threads', '1', '-filter_complex', ','.join(filters), '-map', '[v]',
        '-an', '-c:v', 'libx264', '-preset', 'superfast', '-threads', '2', '-crf', '17', '-frames:v', '72', output)


def still(folder, output):
    # 行は時刻、列は正面・側面・背面・斜め上の順。
    graph = [f'[{index}:v]select=eq(n\\,2)+eq(n\\,9)+eq(n\\,17)+eq(n\\,22),'
             f'scale=320:240:flags=lanczos,tile=1x4[c{index}]' for index in range(4)]
    graph.append('[c0][c1][c2][c3]hstack=inputs=4,format=yuvj444p[v]')
    run(*inputs(folder), '-filter_complex_threads', '1', '-filter_complex', ';'.join(graph),
        '-map', '[v]', '-q:v', '2', '-threads', '1', '-frames:v', '1', output)


def main():
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('raw', type=Path)
    parser.add_argument('out', type=Path)
    parser.add_argument('--cache', type=Path)
    args = parser.parse_args()
    args.out.mkdir(parents=True, exist_ok=True)
    with (args.raw / 'frames.csv').open(encoding='utf-8') as fp:
        rows = list(csv.DictReader(fp))
    ids = sorted({r['subject'] for r in rows})
    if not ids:
        raise ValueError('empty review')
    expected = {(s, v, str(n)) for s in ids for v in VIEWS for n in range(FRAMES)}
    got = {(r['subject'], r['view'], r['frame']) for r in rows}
    if got != expected or len(got) != len(rows):
        raise ValueError(f'missing or duplicate frames: {len(rows)} / {len(expected)}')
    for key, view, n in expected:
        if not (args.raw / key / view / ('%02d.png' % int(n))).is_file():
            raise FileNotFoundError((key, view, n))
    with tempfile.TemporaryDirectory() as tmp:
        work = args.cache or Path(tmp)
        work.mkdir(exist_ok=True)
        stills = args.out / 'stills'
        stills.mkdir(exist_ok=True)
        playlist = []
        meta = [';FFMETADATA1']
        for index, key in enumerate(ids):
            print(index + 1, key, flush=True)
            filename = f'{key}.mp4'
            folder = args.raw / key
            dest = work / filename
            image = stills / f'{key}.jpg'
            source_time = max(p.stat().st_mtime_ns for p in folder.glob('*/*.png'))
            if not dest.exists() or dest.stat().st_mtime_ns <= source_time:
                clip(folder, dest)
            if not image.exists() or image.stat().st_mtime_ns <= source_time:
                still(folder, image)
            playlist.append(f"file '{filename}'")
            meta.extend(['[CHAPTER]', 'TIMEBASE=1/1000', f'START={index*LENGTH}', f'END={(index+1)*LENGTH}', f'title={key}'])
        (work / 'clips.txt').write_text('\n'.join(playlist) + '\n', encoding='utf-8')
        (work / 'chapters.txt').write_text('\n'.join(meta) + '\n', encoding='utf-8')
        run('-f', 'concat', '-i', work / 'clips.txt', '-i', work / 'chapters.txt', '-map', '0:v', '-map_metadata', '1',
            '-map_chapters', '1', '-c:v', 'copy', '-movflags', '+faststart', args.out / 'motion.mp4')
    if args.raw.resolve() != args.out.resolve():
        (args.out / 'frames.csv').write_bytes((args.raw / 'frames.csv').read_bytes())


if __name__ == '__main__':
    main()
