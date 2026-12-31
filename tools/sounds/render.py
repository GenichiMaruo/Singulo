# -*- coding: utf-8 -*-
"""Singulo の効果音をすべて作り直す（各イベントの合成処理から、src/main/resources/assets/singulo/sounds/ へ）。

    uv run --no-project --python 3.12 --with numpy --with scipy --with soundfile python tools/sounds/render.py [--only 部分一致] [--check]

- 22050 Hz のモノラル、Vorbis（音質は控えめにして、mod を軽くする）。
- 'loop' は継ぎ目なく繰り返せる長さ（recipes.LOOP 秒）で作る。'shot' は鳴り終わりの無音を切る。
- 'mastered' は masters/ の調整済み Ogg Vorbis をそのまま使う。
- variants のある音は <path>_1.ogg … に分けて書き、番号なしのファイルは消す（gen_data が番号つきを束ねる）。
- --check: tools/gen_data.py の SOUNDS とレシピの過不足を調べる。--verify は書き出した全音源も復号して検査する。
"""
import argparse
import ast
import re
import sys
from pathlib import Path

import numpy as np
import soundfile as sf
from scipy.signal import resample_poly

sys.path.insert(0, str(Path(__file__).resolve().parent))
from dsp import SR, loop, normalize, fade, punch  # noqa: E402
from recipes import RECIPES, LOOP  # noqa: E402

ROOT = Path(__file__).resolve().parents[2]
OUT = ROOT / 'src' / 'main' / 'resources' / 'assets' / 'singulo' / 'sounds'
MASTERS = Path(__file__).resolve().parent / 'masters'
QUALITY = 0.82          # libsndfile の compression_level（大きいほど小さく、音は荒くなる）


def sound_paths():
    """tools/gen_data.py の SOUNDS（イベント名 → (パス, …)）から、音のファイルのパスを読む。"""
    src = (ROOT / 'tools' / 'gen_data.py').read_text(encoding='utf-8')
    start = src.index('SOUNDS = {')
    end = src.index('\n}\n', start)
    table = ast.literal_eval(src[start + len('SOUNDS = '):end + 2])
    paths = {event: spec[0] for event, spec in table.items()}
    # 同じ音源を別の距離で使うイベント（SOUNDS に同じパスを書く）は、レシピのあるほうだけが音を作る
    paths = {event: path for event, path in paths.items()
             if event in RECIPES or not any(path == paths[other] for other in RECIPES if other in paths)}
    if len(set(paths.values())) != len(paths):
        raise ValueError('複数のイベントが同じ音源を上書きする')
    return paths


def trim(x, floor_db=-60):
    """鳴り終わりの無音（floor_db より小さい所）を切って、短くフェードする。"""
    thr = 10 ** (floor_db / 20) * np.max(np.abs(x))
    idx = np.nonzero(np.abs(x) > thr)[0]
    end = min(len(x), (idx[-1] if len(idx) else len(x)) + int(0.05 * SR))
    return fade(x[:end], 0.002, min(0.08, end / SR / 4))


def write(path, x):
    path.parent.mkdir(parents=True, exist_ok=True)
    x = np.clip(x, -1, 1).astype('float32')
    with sf.SoundFile(str(path), 'w', SR, 1, format='OGG', subtype='VORBIS', compression_level=QUALITY) as f:
        for i in range(0, len(x), 4096):            # 一度に大きく書くと、libsndfile が落ちることがある
            f.write(x[i:i + 4096])


def write_mastered(path, x):
    """Vorbis 復号後のトゥルーピークに 0.8 dB の余裕を残す。"""
    limit = 10 ** (-0.8 / 20)
    for _ in range(4):
        write(path, x)
        decoded, _rate = sf.read(path)
        peak = np.max(np.abs(resample_poly(decoded, 4, 1)))
        if peak <= limit:
            return
        # 小さくして再圧縮すると符号化誤差も変わるため、補正には約0.5 dBの余白を取る。
        x = x * (0.94 * limit / peak)
    raise ValueError(f'Vorbis peak exceeds -0.8 dBTP: {path}')


def filenames(path, variants):
    if variants:
        for v in range(1, variants + 1):
            yield v, f'{path}_{v}.ogg'
    else:
        yield 0, f'{path}.ogg'


def render(path, spec):
    written = []
    for v, name in filenames(path, spec['variants']):
        if spec['kind'] == 'mastered':
            (OUT / name).parent.mkdir(parents=True, exist_ok=True)
            (OUT / name).write_bytes((MASTERS / name).read_bytes())
            written.append(name)
            continue
        seed = _seed(path) + v * 101
        if spec['kind'] == 'loop':
            x = loop(lambda dur: spec['fn'](dur, seed), LOOP)
            x = normalize(x, -3.0, spec['level'])
        else:
            x = trim(np.asarray(spec['fn'](None, seed), dtype=float))
            x = normalize(x, spec['peak'], spec['level'])
            if spec['punch_db']:
                x = punch(x, spec['punch_db'], min(spec['peak'], -2.0))
        if not np.isfinite(x).all() or np.max(np.abs(x)) < 1e-5:
            raise ValueError(f'波形が不正: {name}')
        write_mastered(OUT / name, x)
        written.append(name)
    # 版の数が変わったときの、古いファイルを消す
    base = OUT / f'{path}.ogg'
    if spec['variants'] and base.exists():
        base.unlink()
    for old in (OUT / path).parent.glob(f'{Path(path).name}_*.ogg'):
        tail = old.stem[len(Path(path).name) + 1:]
        if tail.isdigit() and (not spec['variants'] or int(tail) > spec['variants']):
            old.unlink()
    return written


def _seed(path):
    """パスから決まる乱数の種（Python の hash は実行ごとに変わるので、自前で計算する）。"""
    h = 0
    for c in path:
        h = (h * 131 + ord(c)) % 1_000_003
    return h


def verify(paths):
    """パッケージに入る音声そのものを調べる。OGG の管理番号だけが違う重複も見つける。"""
    from hashlib import sha256

    waves = {}
    loops = 0
    for event, path in paths.items():
        spec = RECIPES[event]
        for _, name in filenames(path, spec['variants']):
            if spec['kind'] == 'mastered' and (OUT / name).read_bytes() != (MASTERS / name).read_bytes():
                raise ValueError(f'調整済み音源と出力が一致しない: {name}')
            x, rate = sf.read(OUT / name)
            if rate != SR or x.ndim != 1 or not len(x) or not np.isfinite(x).all() or np.std(x) < 1e-5:
                raise ValueError(f'形式・振幅が不正: {name}')
            if np.max(np.abs(resample_poly(x, 4, 1))) > 10 ** (-.8 / 20):
                raise ValueError(f'復号後のピーク超過: {name}')
            key = sha256(x.tobytes()).digest()
            if key in waves:
                raise ValueError(f'波形の重複: {name}, {waves[key]}')
            waves[key] = name
            if spec['kind'] == 'loop':
                loops += 1
                if len(x) != round(SR * LOOP):
                    raise ValueError(f'ループ長の誤り: {name}')
                # 端と端の段差が素材中の変動を超える場合を検出する。
                if abs(x[0] - x[-1]) > max(.003, np.max(np.abs(np.diff(x)))):
                    raise ValueError(f'ループの継ぎ目に段差: {name}')
    extra = {p.relative_to(OUT).as_posix() for p in OUT.rglob('*.ogg')} - set(waves.values())
    if extra:
        raise ValueError(f'未使用の音源: {sorted(extra)}')
    print(f'確認済み {len(waves)} 音源（ループ {loops} 件）')


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--only', default='')
    ap.add_argument('--check', action='store_true')
    ap.add_argument('--verify', action='store_true')
    a = ap.parse_args()
    paths = sound_paths()
    missing = sorted(paths.keys() - RECIPES.keys())
    extra = sorted(RECIPES.keys() - paths.keys())
    if missing or extra:
        print('レシピがない音:', missing)
        print('SOUNDS にない音:', extra)
        sys.exit(1)
    if a.verify:
        verify(paths)
    if a.check or a.verify:
        print('ok', len(paths))
        return
    total = 0
    for event, path in paths.items():
        spec = RECIPES[event]
        if a.only and not re.search(a.only, path):
            continue
        for name in render(path, spec):
            total += (OUT / name).stat().st_size
            print(f'{(OUT / name).stat().st_size / 1024:7.1f} KB  {name}', flush=True)
    print(f'合計 {total / 1e6:.2f} MB')


if __name__ == '__main__':
    main()
