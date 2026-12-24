"""炉心と降着円盤、大蛇の声、創世炉。単発音の時刻は各イベント発火からの秒数。"""
import numpy as np
from scipy.signal import fftconvolve

from bank import recipe, machine, BOSS, BIG, LOOP
from dsp import (SR, bandpass, crackle, env, fade, fm, glide, highpass, lfo, lowpass,
                 mix, partials, perc, rng, sine, t_axis, white)


def _band(d, seed, low, high):
    """帯域が違う風や噴流の強さを同じ尺度で指定できるよう、実効値をそろえる。"""
    noise = highpass(lowpass(white(d, seed), high), low)
    return noise / np.sqrt(np.mean(noise ** 2))


def _pass(d, seed, start, end):
    """風が通り過ぎるとき、低い風圧と上で擦れる空気の隙間に共鳴が走る。"""
    u = t_axis(d) / d
    pitch = glide(start, end, d)
    air = sum(sine(pitch * k) * _band(d, seed + i, 12, 96)
              for i, k in enumerate((0.83, 1.0, 1.23)))
    return (0.56 * air + 0.37 * _band(d, seed + 4, 95, 730)
            + 0.16 * _band(d, seed + 5, 1700, 5700)) * np.sin(np.pi * u) ** 1.8


def _wake(x, seed, tail=1.0, wet=0.18):
    """硬い壁からの初期反射と、低域ほど長く残る響き。"""
    t = t_axis(tail)
    decay = (_band(tail, seed, 220, 4600) * np.exp(-8 * t / tail)
             + 0.44 * _band(tail, seed + 1, 110, 980) * np.exp(-5 * t / tail))
    decay *= np.clip((t - 0.024) * 60, 0, 1)
    decay /= np.linalg.norm(decay)
    for delay, gain in ((0.039, 0.72), (0.058, -0.59), (0.093, 0.46), (0.137, -0.32)):
        decay[round(SR * delay)] += gain
    dry = fade(x)
    return mix(dry, fftconvolve(highpass(dry, 108), decay) * wet)


def _pressure(d, seed, floor):
    """空気の破裂、歪む胴鳴り、少し遅れて床に残る振動。"""
    t = t_axis(d)
    pitch = floor * (1 + 2.8 * np.exp(-t / 0.029) + 0.28 * np.exp(-t / 0.28))
    body = np.tanh(1.94 * sine(pitch) + 0.61 * _band(d, seed, 50, 340))
    bed = _band(d, seed + 1, 34, 158) * perc(d, 0.043, d)
    snap = _band(d, seed + 2, 580, 6220) * perc(d, 0.001, 0.17)
    return body * perc(d, 0.003, d * 0.82) + bed * 0.51 + snap * 0.52


def _plate(f, d, seed):
    """鱗と炉殻は同じ金属。板のねじれと鳴き。"""
    return partials(f, (1, 1.073, 1.68, 2.723, 4.265, 5.28),
                    (d * 0.36, d * 0.2, d * 0.23, d * 0.12, d * 0.18, d * 0.085), d,
                    (1, 0.45, 0.61, 0.51, 0.45, 0.27), seed)


def _chips(d, seed, count, base):
    """ひびが広がると、割れた小さな破片が弾む。"""
    r = rng(seed)
    parts = []
    for i in range(count):
        u = r.random() ** 1.6
        pitch = base * (1 + u) * r.uniform(0.65, 1.6)
        ring = _plate(pitch, r.uniform(0.08, 0.24), seed + i) * (1 - u * 0.8)
        parts.append((fade(ring, 0.0007, 0.009), d * u))
    return mix(*parts)


def _disk(d, seed, f, rate):
    """降着円盤の明るい側が手前を通るときだけ、回転音の上に高い風が乗る。"""
    motion = 0.5 + 0.5 * lfo(rate, d)
    spin = fm(f * (1 + 0.048 * lfo(rate, d, phase=1.57)), 1.503, 0.5 + 0.61 * motion)
    rumble = _band(d, seed, 42, 181) + 0.63 * sine(f * 1.99, d)
    return (0.74 * spin + 0.32 * rumble + 0.29 * motion ** 2 * _band(d, seed + 1, 270, 1020))


# ── ブラックホール。常時音・瞬間的な開口・形成・物を取り込む瞬間を分ける。


@machine('black_hole.ambient', level=-17)
def ambient(d, seed):
    inner = _disk(d, seed, 46, 2 / LOOP)
    outer = _band(d, seed + 2, 115, 340) * (0.75 + 0.25 * lfo(3 / LOOP, d))
    return inner + 0.29 * outer + 0.31 * sine(69.5, d) + 0.046 * _band(d, seed + 3, 1620, 2740)


@recipe('black_hole.open', level=BIG)
def open_horizon(d, seed):
    ring = _disk(1.6, seed, 55, 2.5) * perc(1.6, 0.24, 1.58)
    cut = fm(glide(1420, 86, 0.38, 0.4), 0.53, 2.41) * perc(0.38, 0.006)
    return _wake(mix(_pressure(1.2, seed, 41), cut * 0.69, (ring, 0.065),
                     (_pass(0.64, seed + 9, 1970, 102) * 0.49, 0.045)), seed, 0.86)


@recipe('black_hole.formation', level=BIG)
def formation(d, seed):
    d = 1.37
    spiral = fm(glide(63, 343, d, 1.9), 1.51, 0.5 + 2 * t_axis(d) / d)
    gather = (0.47 * spiral + 0.33 * _band(d, seed, 185, 920)) * (t_axis(d) / d) ** 0.6
    # 地平線が閉じてから一瞬の空白を置き、低い振動へ落とす。
    return _wake(mix(fade(gather, 0.06, 0.052), _pass(d, seed + 3, 137, 1870) * 0.41,
                     (_pressure(1.55, seed + 7, 44) * 1.77, 1.43),
                     (_disk(1.82, seed + 12, 46, 1.5) * perc(1.82, 0.23), 1.45)), seed, 1.1)


@recipe('black_hole.devour', level=BOSS, variants=3)
def devour(d, seed):
    r = rng(seed)
    fall = r.uniform(0.37, 0.54)
    crack = lowpass(_chips(0.23, seed, 14, r.uniform(100, 250)), 1050)
    return mix(crack * 0.67, _pass(fall, seed + 4, 250, 1800) * 0.58,
               (_pressure(0.57, seed, r.uniform(46, 62)), fall - 0.042))


# ── 降着ジェット鍛造炉。炉心、両極の噴流、3つの収束リングと照射部で帯域を分担する。


@recipe('jet_forge.formed', level=BOSS)
def assembled(d, seed):
    bolts = [(_plate(f, 0.47, seed + i), i * 0.084) for i, f in enumerate((425, 318, 208, 126))]
    return _wake(mix(*bolts, (_pressure(1.03, seed, 59), 0.255),
                     (_plate(635, 1.22, seed) * 0.47, 0.31)), seed, 0.77)


@recipe('jet_forge.warning', level=-16)
def warning(d, seed):
    # PRIME の間は毎秒鳴る。押し戻された時の低い再生速度でも次の警報と重ならない。
    d = 0.69
    horn = fm(373 + 137 * (1 - np.exp(-t_axis(d) / 0.07)), 1.5, 0.85)
    light = env([(0, 0), (0.036, 1), (0.153, 0.81), (0.186, 0), (0.264, 0),
                 (0.282, 1), (0.42, 0.86), (0.56, 0)], d)
    return _wake((horn + sine(255, d) * 0.54 + _band(d, seed, 800, 1780) * 0.12) * light,
                 seed, 0.25, 0.105)


@recipe('jet_forge.spool', level=BOSS)
def spool(d, seed):
    # 標準の点火は 80 tick。コイルの回転が先で、15 tick 後からジェットが伸びる。
    d = 4.0
    speed = env([(0, 0), (0.76, 0.16), (2.38, 0.78), (3.61, 1)], d)
    rotor = fm(49 + 151 * speed, 2.01, 1.15) + sine(94 + 305 * speed) * 0.53
    ratchet = mix(*[(_plate(398 + 14 * i, 0.131, seed + i), 0.75 * (i / 12) ** 0.74)
                    for i in range(12)])
    return mix(fade(rotor, 0.44, 1.66) * 0.47, ratchet * 0.7,
               (_pressure(1.18, seed, 61), 0.75), (_pass(3.23, seed + 8, 165, 790) * 0.55, 0.75))


@machine('jet_forge.jet', level=-17)
def jet(d, seed):
    # 常時音の風圧。片側は少し遅れて噴き、低い成分ほどゆっくり揺らす。
    base = _band(d, seed, 54, 191) * (0.86 + 0.14 * lfo(2 / LOOP, d))
    shear = _band(d, seed + 1, 185, 582) * (0.57 + 0.17 * lfo(9 / LOOP, d, phase=1.6))
    return np.tanh(base + shear) + 0.12 * _band(d, seed + 2, 720, 1690)


@recipe('jet_forge.focus', level=BOSS)
def focus(d, seed):
    # 収束リング1枚分。3枚の間隔・音程はサーバーが決める。
    d = 0.77
    narrow = fm(glide(174, 838, d, 0.65), 1.01, 0.47) * perc(d, 0.12)
    return _wake(mix(_plate(254, 0.63, seed), (_plate(716, 0.29, seed + 2), 0.034),
                     (_pressure(0.5, seed, 86), 0.044), (narrow * 0.64, 0.03),
                     (_pass(0.6, seed, 320, 1650) * 0.43, 0.06)), seed, 0.32)


@machine('jet_forge.arc', level=-25)
def arc(d, seed):
    # 同時に最大3本。細い火花は短い放電が集まった時だけ飛び出す。
    charge = (0.53 + 0.47 * lfo(8 / LOOP, d)) ** 2
    bed = _band(d, seed, 580, 1880) * (0.16 + 0.11 * charge)
    sparks = bandpass(crackle(d, 95, seed, 0.009), 1990, 0.93)
    coil = fm(144 + 8 * charge, 2, 1.45 + 0.5 * charge)
    return bed + sparks * (0.55 + 1.19 * charge) + coil * 0.54


@recipe('jet_forge.beam_start', level=BIG, punch_db=4)
def beam_start(d, seed):
    d = 1.14
    pitch = 191 + 1237 * np.exp(-t_axis(d) / 0.125)
    plasma = fm(pitch, 1.48, 1.8) + _band(d, seed, 1160, 6730) * 0.56
    return _wake(mix(_pressure(1.51, seed, 58), plasma * perc(d, 0.003, 0.9),
                     (_plate(337, 0.93, seed) * 0.77, 0.018)), seed, 0.84)


@machine('jet_forge.beam', level=-18)
def beam(d, seed):
    current = 118 + 3.5 * lfo(6 / LOOP, d) + 0.76 * lfo(34 / LOOP, d)
    field = fm(current, 2, 1.15 + 0.28 * lfo(11 / LOOP, d))
    grain = _band(d, seed, 461, 1317) * (0.37 + 0.05 * lfo(23, d))
    return np.tanh(1.42 * field + grain) + 0.24 * sine(current * 3.01)


@recipe('jet_forge.pulse', level=-17)
def pulse(d, seed):
    return mix(_pressure(0.78, seed, 63), (_pass(0.41, seed + 3, 912, 153) * 0.44, 0.03),
               (sine(238, 0.66) * perc(0.66, 0.055) * 0.49, 0.093))


@recipe('jet_forge.finish', level=BIG, punch_db=2.5)
def finish(d, seed):
    forge = _pressure(1.9, seed, 43) * 1.47 + _plate(213, 1.9, seed)
    # 閃光の後、噴流が引く間に衝撃波が抜けて鍛造品の澄んだ音だけ残る。
    return _wake(mix(forge, (_pass(1.12, seed + 5, 2630, 118), 0.041),
                     (_chips(0.38, seed, 15, 490) * 0.31, 0.074),
                     (_plate(845, 1.54, seed) * 0.43, 0.27)), seed, 1.3, 0.23)


@recipe('jet_forge.cool', level=-18)
def cool(d, seed):
    d = 4.55
    steam = _band(d, seed, 540, 2090) + _band(d, seed + 1, 2540, 5790) * 0.52
    flow = env([(0, 0), (0.06, 1), (0.48, 0.54), (0.74, 0.78), (1.83, 0.29), (3, 0.14), (d, 0)], d)
    return mix(steam * flow * 0.46, _plate(312, 0.28, seed),
               (_chips(2.9, seed, 19, 751) * 0.41, 0.85), (_plate(162, 0.33, seed + 2), 4.3))


@recipe('jet_forge.collect', level=-19)
def collect(d, seed):
    return mix(_plate(746, 0.35, seed), (_pressure(0.39, seed, 129), 0.053),
               (_plate(421, 0.34, seed + 2), 0.075))


# ── 創世炉。種火から銀河まで、同じ倍音列が少しずつ増える。


def _light(d, seed, f, attack, release):
    """光の広がり。基音にわずかにずらした五度・倍音を足し、高い音から順にほどく。"""
    r = rng(seed)
    out = np.zeros_like(t_axis(d))
    for i, ratio in enumerate((1, 1.502, 2.005, 3.003, 4.007, 5.019, 6.011, 8.009)):
        pitch = f * ratio * (1 + lfo(0.23 + i * 0.19, d, 0.003, r.uniform(0, 6)))
        note = sine(pitch, phase=r.uniform(0, 6))
        out += fade(note, attack * (1 + 0.09 * i), release * (1 + 0.1 * i)) / ratio ** 0.87
    return out


def _sparks(d, seed, count, f):
    r = rng(seed)
    parts = []
    for i in range(count):
        pitch = f * r.choice((2, 3, 4, 5, 6, 8, 9, 12))
        hit = partials(pitch, (1, 1.01, 2.016), (0.189, 0.123, 0.064), 0.63,
                       (1, 0.24, 0.54), seed + i)
        parts.append((fade(hit, 0.003, 0.055) * r.uniform(0.35, 1), d * r.random()))
    return mix(*parts)


@recipe('genesis.form', level=BOSS)
def form(d, seed):
    return _wake(mix(_plate(193, 0.84, seed), (_plate(287, 0.77, seed + 1), 0.098),
                     (_pressure(0.91, seed, 53), 0.183),
                     (_light(1.44, seed, 196, 0.135, 0.8) * 0.47, 0.184)), seed, 0.84)


@recipe('genesis.ambient', level=-22, variants=3)
def genesis_ambient(d, seed):
    # 80 tick ごと、安定化中は速度0.8。次の鼓動を覆わない。
    f = rng(seed).uniform(45, 53)
    core = _light(2.1, seed, f, 0.58, 1.23)
    dust = _sparks(1.92, seed, 6, 147) * 0.17
    return mix(core, dust, (_pressure(1.04, seed, f) * 0.47, 0.36),
               (_pressure(0.87, seed + 5, 1.5 * f) * 0.29, 0.74))


@recipe('genesis.seed', level=BOSS)
def seed_drop(d, seed):
    sink = sine(glide(784, 98, 0.66, 1.28)) * perc(0.66, 0.18)
    return _wake(mix(sink * 0.49, _plate(795, 0.32, seed),
                     (_light(1.2, seed, 98, 0.02, 0.66) * 0.6, 0.54),
                     (_pressure(0.85, seed, 49), 0.553)), seed, 0.74)


@recipe('genesis.ignite', level=BOSS)
def kindling(d, seed):
    spark = highpass(crackle(0.38, 86, seed), 1330) * 0.84
    return _wake(mix(spark, (_pressure(1.32, seed, 59), 0.11),
                     (_light(2.18, seed, 109, 0.18, 1.25) * 0.69, 0.13),
                     (_sparks(1.38, seed, 12, 218) * 0.34, 0.15)), seed, 1.34)


@recipe('genesis.surge', level=BOSS)
def surge(d, seed):
    # 1秒ごとのうねり。投入を止めると音程が低くなる。
    d = 0.76
    sweep = fm(glide(68, 188, d, 0.78), 2.502, 1.16) * perc(d, 0.127)
    return mix(_pass(d, seed, 660, 128) * 0.59, sweep, (_pressure(0.46, seed + 3, 59), 0.246))


@recipe('genesis.alarm', level=BOSS)
def alarm(d, seed):
    # 暴走開始までの4秒で間隔を狭める。
    d = 0.39
    chime = fm(glide(491, 588, d, 0.35), 1.498, 0.71) + 0.34 * sine(294, d)
    call = fade(chime, 0.037, 0.18)
    pulses = [(call, t) for t in (0, 0.91, 1.69, 2.37, 2.91, 3.38)]
    return _wake(mix(*pulses, _disk(3.86, seed, 73.5, 1.44) * 0.31), seed, 0.26, 0.09)


@recipe('genesis.collapse', level=BIG)
def failed_collapse(d, seed):
    # 崩落では和音が歪んでほどける。再生速度0.6。
    d = 1.91
    fissure = fm(glide(472, 92, d, 0.48), 1.38, 0.42 + 1.81 * t_axis(d))
    return _wake(mix(_pressure(1.42, seed, 87), _chips(0.91, seed, 21, 460) * 0.41,
                     fissure * perc(d, 0.086) * 0.68,
                     (_pass(1.27, seed + 4, 1852, 123) * 0.58, 0.234)), seed, 0.77)


@recipe('genesis.lever', level=-20)
def lever(d, seed):
    return mix(_plate(427, 0.082, seed), (_plate(758, 0.10, seed), 0.033),
               (_pressure(0.115, seed + 2, 168) * 0.64, 0.037))


@recipe('genesis.birth_collapse', level=BIG)
def birth_collapse(d, seed):
    # 1 tick で発火、100 tick で収縮しきる。速度0.7なので約3.46秒で閉じ、120 tick の閃光まで残響を残さない。
    d = 3.46
    u = t_axis(d) / d
    converge = sum(sine(147 * k * (1 + (1 - u) ** 2 * detune)) / k ** 0.75
                   for k, detune in ((0.5, -0.09), (1, 0.06), (2, -0.15), (3, 0.03), (5, 0.08)))
    current = _band(d, seed, 123, 1360) * 0.54
    dust = _sparks(2.54, seed, 29, 196)[::-1]
    return mix(fade((converge + current) * u ** 0.75, 0.05, 0.113), dust * 0.31,
               (_pass(1.3, seed + 1, 178, 2341) * 0.82, 2.13))


@recipe('genesis.big_bang', level=BIG, punch_db=2.2)
def big_bang(d, seed):
    # 再生速度0.8で鳴り終えたとき、銀河の音と同じ基音が残る。
    flash = _pressure(3.2, seed, 61) * 1.7 + _band(3.2, seed + 5, 380, 7000) * perc(3.2, 0.002, 0.63)
    body = _light(6.6, seed, 122.5, 0.28, 3.85)
    stars = fade(_sparks(5.79, seed + 2, 45, 245), 0.15, 1.52)
    return _wake(mix(flash, (_pass(1.62, seed, 1710, 85) * 0.77, 0.055),
                     (body * 0.65, 0.14), (stars * 0.26, 0.39)), seed, 2.06, 0.28)


@recipe('genesis.sky', level=BOSS)
def sky(d, seed):
    notes = [(_light(4.8, seed + i, f, 0.78, 2.69) / (1 + i * 0.55), 0.465 * i)
             for i, f in enumerate((98, 147, 196, 245, 294))]
    return _wake(mix(*notes, _sparks(5.29, seed + 11, 40, 196) * 0.29,
                     _pass(5.7, seed, 215, 1420) * 0.22), seed, 2.34, 0.33)


@recipe('genesis.synth', level=-20)
def synth(d, seed):
    return mix(_sparks(0.177, seed, 6, 196)[::-1] * 0.75,
               (_light(0.6, seed, 392, 0.013, 0.34), 0.58), (_pressure(0.43, seed, 98), 0.593))


# ── エルゴ球の大蛇。鱗は炉殻の金属、喉は低いうなりと管のように伸びる上声。


def _throat(d, seed, pitch, strain):
    """喉の震え。口を開くと、奥にこもった低い共鳴から歯の間の高い共鳴へ移る。"""
    breath = _band(d, seed, 78, 1960)
    vibrato = 0.017 * lfo(5.05, d) + 0.006 * _band(d, seed + 1, 3, 21)
    f = pitch * (1 + vibrato + strain * 0.031 * lfo(21.5, d))
    phase = np.cumsum(f) * (2 * np.pi / SR)
    folds = np.maximum(0, np.sin(phase + 0.29 * np.sin(phase * 0.492))) ** 5
    source = folds * (1 + strain * 0.29 * breath) + 0.045 * breath
    dark = bandpass(source, 295, 2.9) + 0.56 * bandpass(source, 620, 3)
    bright = bandpass(source, 542, 2.2) + 0.53 * bandpass(source, 1320, 2.2)
    tube = sine(2.012 * f, phase=0.35 * sine(0.5 * f)) * (1 - 0.38 * strain)
    return np.tanh(5.5 * ((1 - strain) * dark + strain * bright)
                   + 0.43 * tube + 0.6 * sine(f) + 0.36 * strain * sine(f / 2))


@machine('ergosphere_leviathan.drone', level=-20)
def leviathan_drone(d, seed):
    gills = 0.52 + 0.18 * lfo(2 / LOOP, d)
    chest = _throat(d, seed, 49 + 1.2 * lfo(1 / LOOP, d), 0.17)
    return lowpass(chest, 291) * gills + _band(d, seed, 60, 235) * 0.27 + sine(74.5, d) * 0.24


@recipe('ergosphere_leviathan.emerge', level=BIG)
def vortex(d, seed):
    # 出現1 tickで始まり、30 tickで小蛇を吐き、42 tickで渦が閉じる。
    throat = _disk(1.49, seed, 82, 2.1)
    hiss = _pass(1.97, seed + 7, 129, 1707)
    return _wake(mix(fade(throat, 0.65, 0.21), hiss * 0.72,
                     (_pressure(0.39, seed, 97), 1.45),
                     (_pass(0.57, seed + 12, 1918, 107) * 0.62, 1.48),
                     (_pressure(0.55, seed, 52), 2.05)), seed, 0.53)


@recipe('ergosphere_leviathan.hatchling', level=-21, variants=4)
def hatchling(d, seed):
    # 小蛇は16 tick間隔で鳴く。二つの短い声に親と同じ上声を残す。
    r = rng(seed)
    d = r.uniform(0.36, 0.49)
    pitch = r.uniform(488, 604) * env([(0, 1), (d * 0.31, 1.51), (d * 0.63, 1.23), (d, 1.38)], d)
    voice = fm(pitch, 0.5, 0.31) + 0.46 * sine(pitch * 2.012) + 0.11 * _band(d, seed, 1730, 3780)
    return voice * env([(0, 0), (0.04, 0.9), (d * 0.47, 0), (d * 0.54, 0), (d * 0.61, 0.74), (d, 0)], d)


@recipe('ergosphere_leviathan.burst', level=BIG)
def floor_burst(d, seed):
    # 3 tick 後には咆哮、7 tick 後には噛みつきが入る。地割れは短く、低く。
    slab = lowpass(_chips(0.19, seed, 21, 247), 1420)
    return mix(_pressure(0.84, seed, 55), slab * 0.72, _pass(0.28, seed + 5, 207, 987) * 0.71)


@recipe('ergosphere_leviathan.roar', level=BIG, punch_db=3.4)
def roar(d, seed):
    d = 1.82
    pitch = env([(0, 73), (0.114, 125), (0.43, 95), (0.74, 106), (1.19, 63), (d, 46)], d)
    strain = env([(0, 0.3), (0.16, 1), (0.72, 0.88), (1.13, 0.65), (d, 0.02)], d)
    voice = _throat(d, seed, pitch, strain)
    rasp = _band(d, seed + 6, 495, 2700) * (0.18 + 0.085 * lfo(29, d))
    tension = sine(pitch * 4.31, phase=1.5 * sine(pitch * 1.47)) * strain ** 2
    return _wake(fade(voice + rasp * strain + tension * 0.32, 0.061, 0.83), seed, 1.16, 0.216)


@recipe('ergosphere_leviathan.swallow', level=BOSS, variants=3)
def swallow(d, seed):
    f = rng(seed).uniform(198, 239)
    snap = mix(_plate(f, 0.23, seed), (_plate(f * 2.78, 0.18, seed), 0.023),
               (_chips(0.09, seed + 5, 8, 585) * 0.61, 0.008))
    gulp = _throat(0.38, seed + 4, glide(132, 58, 0.38, 0.57), 0.29)
    return mix(snap, (_pressure(0.44, seed, 82), 0.026), (fade(gulp, 0.041, 0.18) * 0.75, 0.076))


@recipe('ergosphere_leviathan.rise', level=BOSS)
def rise(d, seed):
    # 135〜230 tick の一周と1/4。端で遅く中央で速い螺旋に、12節の摩擦を乗せる。
    d = 4.75
    u = t_axis(d) / d
    k = u * u * (3 - 2 * u)
    turn = 0.67 + 0.29 * np.cos(2.5 * np.pi * k)
    voice = _throat(d, seed, 63 + 118 * k, 0.29 + 0.16 * turn)
    plates = np.maximum(0, np.cos(24 * np.pi * k)) ** 3 * _band(d, seed + 8, 670, 1970)
    air = _band(d, seed + 9, 87, 422)
    return _wake(fade((0.54 * voice + 0.19 * plates + 0.39 * air) * turn, 0.42, 0.87), seed, 0.92)


@recipe('ergosphere_leviathan.ambient', level=-21, variants=3)
def song(d, seed):
    r = rng(seed)
    d = r.uniform(2.34, 3.46)
    pitch = r.uniform(98, 135) * env([(0, 0.95), (d * 0.41, r.uniform(1.23, 1.63)), (d, 0.72)], d)
    hum = _throat(d, seed, pitch, 0.12)
    ring = sine(3.013 * pitch) * 0.24 + sine(3.032 * pitch) * 0.13
    return _wake(fade(lowpass(hum, 761) + ring, 0.58, d * 0.53), seed + 4, 1.42, 0.26)


@recipe('ergosphere_leviathan.hurt', level=BOSS, variants=3)
def hurt(d, seed):
    d = 0.63
    f = rng(seed).uniform(74, 114)
    flinch = _throat(d, seed, f * env([(0, 0.78), (0.082, 1.71), (0.25, 1), (d, 0.74)], d), 0.76)
    return mix(fade(flinch, 0.029, 0.33), _plate(f * 2.59, 0.38, seed),
               (_chips(0.16, seed, 6, 412) * 0.55, 0.056))


@recipe('ergosphere_leviathan.dive', level=BOSS)
def dive(d, seed):
    tunnel = fm(glide(289, 54, 1.4, 0.7), 1.51, 1.77)
    return mix(_pass(1.27, seed, 1653, 92), fade(tunnel, 0.2, 0.78) * 0.71,
               (_pass(1.59, seed + 4, 493, 117) * 0.63, 0.28))


@recipe('ergosphere_leviathan.breath_charge', level=BOSS)
def inhale(d, seed):
    d = 1.96
    pitch = glide(48, 185, d, 1.51)
    wind = _pass(d, seed, 267, 1644) * 0.43 + _band(d, seed + 5, 179, 530) * 0.58
    return fade((wind + _throat(d, seed + 7, pitch, 0.42)) * (t_axis(d) / d) ** 0.74, 0.12, 0.11)


@recipe('ergosphere_leviathan.breath_fire', level=BIG)
def exhale(d, seed):
    # 24 tick 放ち、最終形態はさらに12 tick。余韻を最後の12 tickに乗せる。
    d = 1.8
    flutter = 0.83 + 0.13 * lfo(17, d)
    stream = _band(d, seed, 239, 1317) * 0.66 + _band(d, seed + 1, 1750, 3710) * 0.23
    tone = fm(129 + 161 * np.exp(-t_axis(d) / 0.21), 1.5, 1.93)
    return mix(_pressure(0.83, seed, 67), fade(np.tanh(tone + stream) * flutter, 0.027, 0.67))


@recipe('ergosphere_leviathan.whip', level=BOSS)
def whip(d, seed):
    return mix(_pass(0.38, seed, 2770, 185), _pressure(0.36, seed, 108) * 0.67,
               (_plate(619, 0.33, seed), 0.033), (_plate(344, 0.19, seed), 0.09))


@recipe('ergosphere_leviathan.shed', level=-20, variants=3)
def shed(d, seed):
    # 倒されたときは尾から7 tickごとに剥がれる。
    f = rng(seed).uniform(346, 507)
    return mix(_plate(f, 0.24, seed), _band(0.27, seed, 715, 2672) * perc(0.27, 0.025) * 0.36,
               (_plate(f * 1.62, 0.21, seed + 1) * 0.68, 0.058))


@recipe('ergosphere_leviathan.molt', level=BIG)
def molt(d, seed):
    fragments = _chips(0.99, seed, 41, 413)
    return _wake(mix(fragments * 0.62, _pressure(1.28, seed, 53) * 1.44,
                     (_pass(0.84, seed + 6, 1780, 306), 0.05)), seed, 0.81)


@recipe('ergosphere_leviathan.coil')
def coil(d, seed):
    d = 3.7
    bind = (0.52 + 0.48 * lfo(1.04, d)) ** 2
    scales = _band(d, seed, 630, 1890) * (0.6 + 0.35 * lfo(8.7, d))
    return fade(_disk(d, seed + 3, 61, 1.04) + scales * bind, 0.29, 0.95)


@recipe('ergosphere_leviathan.rumble', level=BOSS)
def rumble(d, seed):
    # 床を破って再出現するまで34 tick。地鳴りの間隔を詰める。
    d = 1.69
    ground = _band(d, seed, 42, 158) * t_axis(d) / d
    steps = [(_pressure(0.39, seed + i, 55 + 6 * i), t)
             for i, t in enumerate((0.015, 0.51, 0.88, 1.12, 1.28))]
    return lowpass(mix(*steps, fade(ground, 0.012, 0.066)), 385)


@recipe('ergosphere_leviathan.ascend', level=BIG)
def ascend(d, seed):
    strain = env([(0, 1), (0.33, 0.91), (1.71, 0.23)], 1.71)
    cry = _throat(1.71, seed, glide(62, 185, 1.71, 0.63), strain)
    return _wake(mix(_pressure(1.43, seed, 47), (fade(cry, 0.09, 0.69), 0.026),
                     _chips(0.72, seed, 18, 145) * 0.47), seed + 2, 1.18)


@recipe('ergosphere_leviathan.jet_charge', level=BOSS)
def horn_charge(d, seed):
    # 両角の光が22 tickで一点へ寄る。二つの音が同じ高さに収束。
    d = 1.075
    left = fm(glide(117, 622, d, 1.23), 1.5, 0.51)
    right = fm(glide(217, 622, d, 0.96), 1.51, 0.48)
    return fade(left + right + _band(d, seed, 212, 1790) * 0.57, 0.68, 0.071)


@recipe('ergosphere_leviathan.jet', level=BIG)
def horn_jet(d, seed):
    # 標準の薙ぎ払いは 90 - 22 tick。逆向きの光線が一対でほぼ半周する。
    d = 3.4
    sweep = 0.69 + 0.31 * lfo(1 / d, d, phase=-0.64)
    flare = fm(87 + 51 * sweep, 2.01, 1.28) + _band(d, seed, 286, 1270) * 0.78
    flow = _band(d, seed + 2, 1630, 4470) * (0.17 + 0.104 * lfo(14.2, d))
    return mix(_pressure(1.1, seed, 55), fade((np.tanh(flare) + flow) * sweep, 0.045, 0.23))


@recipe('ergosphere_leviathan.storm', level=-18)
def storm(d, seed):
    # 予告の柱は1本ずつ鳴る。18 tick 後に特異点が現れる。
    d = 0.89
    plunge = fm(glide(1123, 137, d, 1.72), 0.54, 0.89)
    return mix(fade(plunge, 0.029, 0.24), _pass(d, seed, 1496, 179) * 0.63,
               (_pressure(0.39, seed, 75), 0.89))


@recipe('ergosphere_leviathan.memory_discharge', level=BOSS)
def discharge(d, seed):
    d = 0.932
    bolts = crackle(d, 145, seed, 0.017) + 0.28 * _band(d, seed, 682, 3110)
    current = fm(glide(812, 103, d, 0.33), 2.02, 2.1)
    stutter = 0.63 + lfo(24.3, d, 0.32)
    return _wake(mix((current * 0.67 + bolts) * perc(d, 0.006) * stutter,
                     (_pressure(0.82, seed, 74), 0.018)), seed, 0.68)


@recipe('ergosphere_leviathan.death', level=BIG)
def sinking(d, seed):
    # 最初の1秒は身をよじる。その後4秒で一周半して沈む。剥がれる鱗の音は各節で別に鳴る。
    d = 5.04
    pitch = env([(0, 100), (0.37, 146), (1, 97), (d, 41)], d)
    strain = env([(0, 0.64), (0.32, 0.92), (0.99, 0.48), (d, 0.03)], d)
    motion = 0.72 + 0.25 * lfo(1.5 / 4, d)
    fall = _throat(d, seed, pitch, strain) * motion
    return _wake(fade(fall + _band(d, seed + 5, 63, 233) * 0.24, 0.043, 1.02), seed, 0.72)


@recipe('ergosphere_leviathan.implode', level=BIG)
def implode(d, seed):
    # 106 tick で発火、112 tick の閃光と衝撃波へ。
    return _wake(mix(_pass(0.29, seed + 3, 116, 1421),
                     (_pressure(1.38, seed, 48) * 1.66, 0.3),
                     (_pass(1.05, seed, 1499, 87) * 0.8, 0.33),
                     (_plate(188, 1.37, seed + 7) * 0.71, 0.38)), seed, 1.29, 0.23)
