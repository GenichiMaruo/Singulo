"""第2作「地底に、もうひとつの空」。編集表から音楽と効果音をまとめて生成する。"""
from pathlib import Path

import numpy as np
import soundfile as sf
from scipy import signal

import bgm as b

SOUNDS = Path(__file__).resolve().parents[2] / 'src/main/resources/assets/singulo/sounds'
SR = b.SR

# 低音と、その上に重ねる音。冒頭と庭園で同じフレーズを短調から長調へひらく。
EM = (28, 52, 59, 66, 67)
C = (36, 52, 55, 62, 71)
G = (31, 50, 57, 59, 67)
D = (38, 54, 57, 64, 69)
AM = (33, 48, 55, 59, 64)
BM = (35, 50, 54, 61, 66)
E = (28, 52, 59, 66, 68)
A = (33, 52, 57, 61, 71)
B = (35, 54, 59, 63, 66)


def hz(key):
    return 440 * 2 ** ((key - 69) / 12)


def bell(key):
    """雲海の庭の主旋律。打音からわずかにうなりの残る余韻へ。"""
    t = np.arange(3 * SR) / SR
    p = 2 * np.pi * hz(key) * t
    x = (np.sin(p) + .34 * np.sin(p * 1.0018)) * np.exp(-t * 1.8)
    x += .42 * np.sin(p * 2.002) * np.exp(-t * 4.2) + .27 * np.sin(p * 4.13) * np.exp(-t * 10)
    return x * b.env(len(t), .007, .45)


def render(spec, starts, logo_start, total, path):
    b.rng = np.random.default_rng(20261226)
    music = b.Track(total)
    short = spec.get('fill', False)
    # 冒頭で先に見せる庭の映像と、終盤の空が変わる本番には同じ素材を使う。
    # 場面名ごとの音の合図は最後に使ったカットとその開始時刻に合わせる。
    names = [cut['scene'].removeprefix('mv2_') for cut in spec['cuts']]
    cuts = dict(zip(names, spec['cuts']))
    at = dict(zip(names, starts))
    # ショートは動作の途中から始まる。録画の0秒を基準に書いた効果音は、その分だけ前へ。
    origin = {name: at[name] - cut['start'] for name, cut in cuts.items()}
    beat = 60 / spec['tempo']

    def phrase(t, notes, gain):
        for i, (offset, key) in enumerate(notes):
            note = bell(key)
            pan = .23 * (-1) ** i
            music.add(t + offset * beat, note, gain, pan, .57)
            music.add(t + (offset + 1.5) * beat, note, gain * .22, -pan * 2, .42)

    def chord(t, length, keys, level=.34, bright=1450):
        n = round((length + .4) * SR)
        sec = np.arange(n) / SR
        for side in (-1, 1):
            out = np.zeros(n)
            for i, key in enumerate(keys[1:]):
                f = hz(key) * (1 + .0021 * side * (-1) ** i)
                p = 2 * np.pi * (sec * f + b.rng.random())
                out += .26 * np.sin(p) + .19 * b.saw(f * 1.002, n, b.rng.random())
            music.add(t, b.lowpass(out, bright) * b.env(n, .4, .66), level, side * .71, .38)
        sub = np.sin(2 * np.pi * hz(keys[0]) * sec)
        music.add(t, sub * b.env(n, .21, .64), level * .41, send=.04)

    def pulse(start, end, chords, battle=False):
        for bar, t in enumerate(np.arange(start, end, beat * 4)):
            keys = chords[bar % len(chords)]
            chord(t, min(end - t, beat * 4), keys, .4 if battle else .32)
            for j, index in enumerate((1, 3, 2, 4, 2, 3, 1, 2)):
                u = t + j * beat / 2
                if u >= end:
                    break
                # 低音の刻みは3＋3＋2、建設のリズムを防衛戦で倍にする。
                if j in (0, 3, 6):
                    music.add(u, b.bass(hz(keys[0]), .44), .37, send=.07)
                if j in ((0, 3, 5, 6) if battle else (0, 3, 6)):
                    music.add(u, b.kick(), .46 if j == 0 else .32, send=.05)
                if j in (2, 6):
                    music.add(u, b.snare(), .24 if battle else .16, .09, .26)
                music.add(u + .008, b.hat(), .16 if j % 2 else .065, .32 * (-1) ** j)
                x = b.pluck(hz(keys[index] + 12), .22, 2800)
                music.add(u, x * b.env(len(x), .003, .06), .21, .36 * (-1) ** j, .37)
                if battle:
                    music.add(u + beat / 4, b.hat(), .09, -.27)

    def effect(t, name, level, pan=0, pitch=1):
        wave, rate = sf.read(SOUNDS / (name + '.ogg'), always_2d=True)
        mono = signal.resample_poly(wave.mean(axis=1), SR, round(rate * pitch))
        mono *= b.env(len(mono), .002, .02)
        music.add(t, mono / max(.01, np.abs(mono).max()), level, pan, .25)

    def cue(scene, seconds, *args):
        cut = cuts.get(scene)
        if cut and cut['start'] <= seconds < cut['start'] + cut['length']:
            effect(origin[scene] + seconds, *args)

    motif = [(0, 71), (1.5, 78), (3, 76), (5.5, 79)]
    if short:
        # 1小節だけ空を見せ、ベルの後半から採掘の拍が重なる。建設と空輸の間は刻みを切らない。
        chord(0, at['miners'], EM, .34, 1050)
        phrase(.25, motif, .175)
        pulse(at['miners'], at['focus'], [EM, C, G, AM, D, G, BM])
        music.add(at['miners'], b.boom(), .4)
        phrase(at['plan'], [(0, 76), (2, 79), (3, 81), (4.5, 83), (6, 79), (8.5, 76)], .16)
        phrase(at['flight'], [(0, 74), (1.5, 78), (2, 79), (3, 83), (5, 86), (6.5, 83)], .165)
    else:
        # 空のモチーフ。輪郭だけを残し、掘り進むごとに楽器が増える。
        chord(0, at['rim'], EM, .26, 720)
        phrase(.5, motif, .15)
        chord(at['rim'], 4, C)
        phrase(at['rim'], [(1, 74), (3, 71), (4.5, 67)], .14)
        pulse(at['miners'], at['plan'], [EM, D, AM, C, BM])
        for key in ('pit', 'pit_mid', 'pit_deep'):
            music.add(at[key], b.boom(), .44, send=.18)
        pulse(at['plan'], at['warning'] - .5, [C, G, AM, EM, D, G, C, AM, BM])
        phrase(at['plan'], [(0, 76), (3, 79), (4, 81), (6.5, 83), (9, 79), (11, 76), (13, 71)], .155)
        phrase(at['flight'], [(0, 74), (2, 78), (3, 81), (5, 83), (7, 86), (9.5, 79), (12, 76)], .16)
    cue('plan', .85, 'construction/blueprint_write', .33)
    effect(at['flight'], 'drone_port/lift', .32, .35)
    cue('flight', 3.4, 'drone_port/arrive', .37, -.22)

    # 予告中はサイレンを前に出す。リングの音程と時刻は JetForgeBlockEntity に合わせる。
    if 'warning' in cuts:
        chord(at['warning'], 3, EM, .115, 420)
    for i in range(3):
        cue('warning', i, 'jet_forge/warning', .49)
        cue('focus', i * 1.5, 'jet_forge/focus', .46, .23 * (i - 1), .85 + i * .15)
    beam = origin['focus'] + 4.5
    chord(at['focus'], beam - at['focus'], BM)
    music.add(at['focus'], b.riser(beam - at['focus']), .31)
    effect(beam, 'jet_forge/beam_start', .54)
    music.add(beam, b.boom(), .59)
    space = at['space'] + cuts['space']['panel_switch']
    chord(space, at.get('monitor', at['drop']) - space, G, .33, 2600)
    phrase(space, [(0, 83), (.5, 81), (1.5, 74)], .16)
    if 'monitor' in cuts:
        chord(at['monitor'], 4, BM)
        music.add(at['monitor'] + 1, b.riser(3), .25)
    else:
        music.add(at['drop'] - 1.5, b.riser(1.5), .22)

    # 降下から皆既まで。ドームが降りると刻みが半分になり、衝撃波で止まる。
    hold = origin['eclipse'] + 2
    battle = [EM, D, C, BM] if short else [EM, EM, C, BM, AM, EM, C, D, BM]
    pulse(at['drop'], hold, battle, battle=True)
    music.add(at['drop'] + .3, b.whoosh(.9), .54)
    music.add(at['drop'] + 1.2, b.boom(), .75)
    music.add(at['drop'] + 1.2, b.crash(), .19)
    if 'bridge' in cuts:
        phrase(at['bridge'] + 1, [(0, 71), (3, 79), (5.5, 76), (6, 78), (7.5, 74)], .16)
    else:
        phrase(at['drop'] + 1.5, [(0, 71), (1, 74), (2.5, 78), (4, 81), (5, 79), (7, 76)], .155)
    # 映像の先頭を0とした砲口が光るフレーム。砲撃は低く、対空レーザーは右に振る。
    for frame in (29, 92, 158, 221):
        cue('turret', frame / 60, 'android/railgun_fire', .29, -.32)
    for frame in (26, 59, 92, 125, 161, 194, 227):
        cue('laser', frame / 60, 'machine/anti_air_fire', .31, .32)
    cue('eclipse', 1.25, 'android/scythe_totality', .46)
    chord(hold, at['shield'] - hold, EM, .41, 900)
    music.add(hold, b.riser(1.55), .26)
    cue('eclipse', 3.55, 'android/scythe_totality_cut', .62)
    music.add(origin['eclipse'] + 3.55, b.boom(), .67)
    shield = at['shield']
    dome = origin['shield'] + 2.25
    shock = origin['shield'] + 5.25
    chord(shield, dome - shield, C, .47)
    chord(dome, 3, D, .49)
    chord(shock, at['rest'] - shock, G, .48)
    effect(shield, 'machine/shield_tower_running', .26)
    phrase(origin['shield'] + 1.5, [(0, 67), (1.5, 69), (2.5, 74), (4, 78), (6, 81), (7.5, 83)], .19)
    for i in range(5):
        music.add(shield + i, b.kick(), .43)
    music.add(dome, b.riser(3), .27)
    music.add(shock, b.boom(), .83)
    music.add(shock, b.crash(1.75), .23, send=.32)

    # 手のひらの日食と、冒頭と同じ背中。静止する2秒を経て、全パネルの朝焼けに合わせて長調へ。
    garden = at['garden']
    sunrise = garden + cuts['garden']['panel_switch']
    dawn = at['dawn']
    chord(at['rest'], garden - at['rest'], BM, .21, 640)
    cue('rest', 3.2, 'android/scythe_play', .19)
    chord(garden, 4, EM, .3, 880)
    phrase(garden + .5, motif, .16)
    chord(garden + 4, sunrise - garden - 4, AM, .34)
    phrase(garden + 4, [(0, 76), (1.5, 71), (2.5, 69)] if short else [(1, 76), (2.5, 71), (4, 69)], .14)
    music.add(sunrise - 2, b.whoosh(2), .19, send=.65)
    chord(sunrise, dawn - sunrise, E, .54, 3400)
    phrase(sunrise, [(0, 80), (.5, 83), (1, 88), (4.5, 83), (6, 78)], .17)
    turn = (logo_start - dawn) / 2
    chord(dawn, turn, A, .41, 1800)
    chord(dawn + turn, turn, B, .3, 1100)
    if short:
        phrase(dawn, [(0, 76), (1.5, 73), (3, 75), (4.5, 78)], .155)
    else:
        phrase(dawn, [(0, 76), (1.5, 73), (3, 71), (6, 75), (7.5, 78)], .155)
    chord(logo_start, 3.4, E, .36, 1100)
    phrase(logo_start + .32, [(0, 71), (.5, 76)], .16)

    mix = (music.mix + .78 * b.reverb(music.verb))[:round(total * SR)]
    mix[:SR // 2] *= np.linspace(0, 1, SR // 2)[:, None]
    mix[-2 * SR:] *= np.linspace(1, 0, 2 * SR)[:, None] ** 2
    mix = np.tanh(mix * .78)
    mix *= .76 / np.abs(mix).max()
    sf.write(path, mix, SR, subtype='PCM_24')
