# -*- coding: utf-8 -*-
"""Singulo の効果音のレシピ（音のファイルのパス → 作り方）。

kind:
- 'loop': 継ぎ目なく繰り返す音（装置の動作音・持続音）。LOOP 秒で作る。
- 'shot': 一回きりの音。
level: 大きさの目安（平均の大きさ dBFS。ピークは -1 dBFS を超えない）。装置の音は控えめ、ボスや大きな出来事は大きめ。
variants: 同じ音の別の版の数（<path>_1.ogg …。生き物の鳴き声などを、鳴るたびに少し変える）。
"""
import numpy as np

from dsp import (SR, t_axis, rng, sine, saw, square, tri, fm, partials, white, pink, brown, crackle, bubbles,
                 lowpass, highpass, bandpass, resonator, env, perc, glide, lfo, reverb, echo, drive, crush,
                 mix, fit, fade, loop, chorus)
from instruments import (hum, buzz, air, pulses, thump, clank, tick, shimmer, throb, whine, whoosh, zap, arc, boom,
                         impact, riser, beep, chime, glass, voices, roar, sub_drop, servo, alarm, heartbeat, ring_burst,
                         pad, groove, scatter, machine_bed, rich)

LOOP = 6.0
RECIPES = {}

MACHINE, SHOT, BOSS, BIG = -27, -18, -15, -13


def recipe(path, kind='shot', level=SHOT, variants=0):
    def wrap(fn):
        RECIPES[path] = dict(fn=fn, kind=kind, level=level, variants=variants)
        return fn
    return wrap


def machine(path, level=MACHINE):
    return recipe(path, 'loop', level)


# =================================================================== ブラックホール

@machine('black_hole/ambient_loop', level=-13)
def black_hole_ambient(d, seed):
    # 重い脈動（小さなスピーカーでも聞こえるよう、同じ高さの倍音を重ねる）と、渦を巻く風、ホーキング放射のかすかな雑音
    swirl = bandpass(pink(d, seed), 180 + 120 * lfo(1 / 3, d), 2) * (0.6 + 0.4 * lfo(1 / 3, d))
    hawking = highpass(white(d, seed + 1), 6000) * 0.05 * (1 + lfo(0.5, d))
    beat = 1 - 0.6 * 0.5 * (1 + np.cos(2 * np.pi / 3 * t_axis(d)))
    body = hum(32, d, (1, 2, 3, 4), (1, 0.7, 0.45, 0.25), 0.004, seed) * beat
    return throb(d, 1 / 3, 32, 0.6) * 1.2 + sine(21, d) * 0.6 + body * 0.6 + swirl * 0.8 + hawking


@recipe('black_hole/devour', level=BOSS, variants=3)
def black_hole_devour(d, seed):
    # 炉心がブロックを崩して吸い込む: 石が砕けてきしみ、渦へ引き込まれる風が高まって、低く落ちる
    r = rng(seed)
    crack = mix(lowpass(white(0.25, seed), 3000) * perc(0.25, 0.002, 0.07), (lowpass(white(0.2, seed + 1), 2000) * perc(0.2, 0.002, 0.05) * 0.6, 0.05),
                lowpass(crackle(0.5, 50, seed, 0.008), 1800) * 1.2)
    pull = whoosh(0.9, 2500, 150, 2, seed + 2, 0.6)[::-1] * 0.8
    sink = sine(glide(180 + 60 * r.random(), 35, 0.9, 0.5)) * env([(0, 0), (0.5, 0.5), (0.9, 0)], 0.9) * 0.6
    return reverb(mix(crack, (pull, 0.05), (sink, 0.1)), 0.8, 0.3, 2500, 0.6)


@recipe('black_hole/formation', level=BIG)
def black_hole_formation(d, seed):
    pull = riser(2.6, 60, 900, seed) * 0.8
    implode = whoosh(0.6, 6000, 120, 1.5, seed, 0.5)[::-1] * 1.2
    return reverb(mix(pull, (implode, 2.2), (sub_drop(2.0, 140, 22) * 1.4, 2.7), (boom(1.5, 30, seed, 0.2) * 0.8, 2.75)), 0.9, 0.3, 1800, 1.0)


# =================================================================== 装置（動作音・ループ）
# どれも machine_bed で、空気・電源・リズム・質感・和音・ときどきの音を重ね、部屋の響きでまとめる。
# リズムの型は 16 刻み（'X' 強く、'x' ふつう、'?' ときどき、'.' 休み）。6 秒を 3 小節として繰り返す。

A2, C3, D3, E3, F3, G3, A3, B3, C4, D4, E4, G4, A4 = 110, 130.8, 146.8, 164.8, 174.6, 196, 220, 246.9, 261.6, 293.7, 329.6, 392, 440


@machine('machine/kiln_running')
def kiln(d, seed):
    fire = lowpass(brown(d, seed), 450) * (0.8 + 0.2 * lfo(0.5, d)) + bandpass(crackle(d, 16, seed, 0.008), 2200, 1) * 2.5
    return machine_bed(d, seed, 55, 0.12, (150, 900), 0.3, {'puff': 'x.......x.......', 'tick': '....?.......?...'}, 0.6,
                       fire, 0.9, (A2, E3), 0.06, 500, [lambda s: clank(500, 0.3, s) * 0.3], 2)


@machine('machine/compressor_running')
def compressor(d, seed):
    return machine_bed(d, seed, 60, 0.2, (300, 3000), 0.15,
                       {'deep': 'X.......X.......', 'clank': '.X.......X......', 'hiss': '...x.......x....', 'servo': '......x.......x.', 'tick': 'x.x.x.x.x.x.x.x.'},
                       1.0, None, 0, (D3, A3), 0.05, 600, [lambda s: highpass(white(0.6, s), 1500) * perc(0.6, 0.02, 0.3) * 0.4], 2)


@machine('machine/electrolyzer_running')
def electrolyzer(d, seed):
    fizz = bubbles(d, 30, seed, 350, 1500) * 0.6 + highpass(crackle(d, 40, seed, 0.002), 4000) * 0.8
    return machine_bed(d, seed, 100, 0.08, (200, 1200), 0.25, {'drop': 'x..?..x...?..x..', 'click': '........x.......'}, 0.6,
                       fizz, 1.0, (E3, B3, E4), 0.08, 1200, [lambda s: bubbles(0.6, 40, s, 200, 600)], 2)


@machine('machine/archive_terminal_running')
def archive_terminal(d, seed):
    data = shimmer(d, 2, 2500, 1.5, 0.12, seed) * 0.4
    return machine_bed(d, seed, 120, 0.1, (400, 3000), 0.12,
                       {'blip': 'x.?x..x?.x?..x.?', 'tick': '..x...x...x...x.', 'servo': 'x...............', 'click': '........X.......'},
                       0.9, data, 0.6, (C4, E4, G4), 0.07, 1800, [lambda s: beep(2400, 0.04, 'square') * 0.3, lambda s: tick(900, 0.05, s)], 4)


@machine('machine/precision_assembler_running')
def precision_assembler(d, seed):
    return machine_bed(d, seed, 80, 0.12, (300, 3000), 0.12,
                       {'servo': 'x...x...x.?.x...', 'tick': '..x...x...x...x.', 'ting': '.......x.......?', 'click': 'X.......X.......', 'zap': '?...............'},
                       1.0, None, 0, (G3, D4), 0.05, 1500, [lambda s: clank(1600, 0.2, s) * 0.4, lambda s: servo(0.5, 200, 400, s) * 0.4], 3)


@machine('machine/catalytic_reactor_running')
def catalytic_reactor(d, seed):
    brew = bubbles(d, 14, seed, 200, 800) * 0.5 + highpass(pink(d, seed), 1800) * (0.2 + 0.15 * lfo(0.33, d))
    return machine_bed(d, seed, 80, 0.2, (200, 1500), 0.2, {'pump': 'x.......x.......', 'drop': '..?...?...?...?.'}, 0.8,
                       brew, 0.9, (F3, C4, A4), 0.07, 1000, [lambda s: chime(1800, 0.8, s) * 0.3, lambda s: bandpass(pink(0.8, s), 2500, 2) * perc(0.8, 0.05, 0.4)], 3)


@machine('machine/cooling_tower_running', level=-25)
def cooling_tower(d, seed):
    falls = bandpass(pink(d, seed + 3), 1800, 0.8) * 0.4 + bubbles(d, 10, seed, 900, 2500) * 0.25
    return machine_bed(d, seed, 50, 0.2, (100, 2500), 0.5, {'puff': 'x...x...x...x...'}, 0.4,
                       falls + lowpass(brown(d, seed), 100) * 0.4, 1.0, (D3, A3), 0.04, 500, [lambda s: bubbles(0.8, 25, s, 700, 2000)], 3, room=0.5)


def _orbit_pass(seed, f=1400, length=0.32):
    """粒子の塊がそばを通り過ぎる「シュン」: 近づくと高く、離れると低く（ドップラー）、通る瞬間がいちばん大きい。"""
    t = t_axis(length)
    x = (t - length / 2) / (length / 2)                          # -1（近づく）→ 0（真横）→ 1（離れる）
    doppler = f * (1 - 0.35 * np.tanh(3 * x))
    whoosh_ = bandpass(white(length, seed), doppler, 3) * 0.8 + sine(doppler * 0.5) * 0.25
    return mix(whoosh_ * np.exp(-6 * x ** 2), (zap(0.03, 5000, 2500, seed) * 0.08, length / 2))


def _tube(x):
    """金属の管の中の響き（管の長さで決まる、いくつかの共鳴を重ねる）。"""
    return x * 0.6 + sum(resonator(x, f, 0.08) * g for f, g in ((180, 0.04), (360, 0.03), (540, 0.02), (1270, 0.015)))


def _collision(seed):
    """粒子がぶつかる「パチパチ」: 鋭いはじける音が素早く数回続き、管に小さく響く。"""
    r = rng(seed)
    snaps = mix(*[(highpass(white(0.012, seed + i), 3000) * perc(0.012, 0.0005, 0.003) * r.uniform(0.4, 1), r.uniform(0, 0.12))
                  for i in range(int(r.integers(3, 8)))])
    ping = resonator(snaps, r.uniform(2500, 4200), 0.05) * 0.15
    return mix(snaps, ping, (zap(0.04, 6000, 3000, seed) * 0.15, 0.0))


@machine('machine/particle_accelerator_running', level=-24)
def particle_accelerator(d, seed):
    # 2つの粒子の塊が、別の速さ（毎秒3周と4.5周）で管の中を回り、追い越し合う
    passes = pulses(d, 1 / 3, lambda s: _orbit_pass(seed + int(s * 100), 1300)) + pulses(d, 1 / 4.5, lambda s: _orbit_pass(seed + 7 + int(s * 100), 1900) * 0.7, 0.05)
    # 周回と同じ速さで、管の中の風切りが明るく暗く巡る
    t = t_axis(d)
    swirl = bandpass(pink(d, seed), 900 + 500 * np.sin(2 * np.pi * 3 * t), 2) * (0.5 + 0.5 * np.sin(2 * np.pi * 3 * t)) * 0.4
    magnets = sine(50, d) * (0.6 + 0.4 * np.sin(2 * np.pi * 3 * t)) * 0.5 + sine(100, d) * 0.15
    rf = sine(2850, d) * 0.02 * (1 + 0.5 * lfo(9, d))                # 加速空洞の高い電気の音
    core = _tube(passes + swirl) + magnets + rf
    return machine_bed(d, seed, 50, 0.15, (300, 3000), 0.08, None, 0, core, 1.0, (A2, E3, A3), 0.04, 600,
                       [lambda s: zap(0.15, 6000, 800, s) * 0.4, _collision, _collision, _collision], 6, 0.8, room=0.45)


@machine('machine/thermoelectric_generator_running')
def thermoelectric(d, seed):
    warm = lowpass(brown(d, seed), 300) * 0.3 + bandpass(crackle(d, 5, seed, 0.01), 900, 1) * 1.5
    return machine_bed(d, seed, 60, 0.3, (200, 1500), 0.15, {'click': '...x.......x....', 'tick': '?.......?.......'}, 0.6,
                       warm, 0.8, (C3, G3, E4), 0.07, 800, [lambda s: tick(700, 0.05, s), lambda s: clank(900, 0.2, s) * 0.2], 3)


@machine('machine/cryogenic_turbine_running')
def cryo_turbine(d, seed):
    spin = chorus(whine(1750, d, 0.003, 3) * 0.12, 2, 0.002, 0.5, seed) + highpass(pink(d, seed), 3500) * 0.35
    return machine_bed(d, seed, 42, 0.4, (2000, 8000), 0.25, {'puff': 'x.x.x.x.x.x.x.x.', 'tick': '....x.......x...'}, 0.3,
                       spin, 1.0, (B3, F3 * 2, B3 * 2), 0.05, 2500, [lambda s: highpass(white(0.7, s), 3000) * perc(0.7, 0.05, 0.4) * 0.5], 2, room=0.45)


@machine('machine/smes_cell_running')
def smes(d, seed):
    coil = buzz(120, d, 1400) * 0.4 + sine(2400, d) * 0.03 * (1 + lfo(0.5, d)) + arc(d, seed, 8) * 0.15
    return machine_bed(d, seed, 60, 0.35, (500, 4000), 0.1, {'zap': '?.......?.......', 'click': 'x...............'}, 0.6,
                       coil, 0.9, (A2, D3, A3), 0.06, 900, [lambda s: zap(0.25, 3000, 300, s) * 0.4], 2)


@machine('machine/muon_collector_running')
def muon(d, seed):
    geiger = crackle(d, 11, seed, 0.002) * 2.5
    sky = shimmer(d, 0.8, 3000, 2, 0.3, seed) * 0.3
    return machine_bed(d, seed, 70, 0.2, (1500, 8000), 0.1, {'tick': '?.?.?.?.?.?.?.?.'}, 0.5,
                       geiger + sky, 0.9, (E3, B3, G4), 0.06, 1500, [lambda s: beep(1760, 0.08) * 0.3], 3)


@machine('machine/worldline_anchor_running')
def worldline_anchor(d, seed):
    time_ = voices(d, (A2, E3), 'o', seed, 0.05) * 0.06 * (0.6 + 0.4 * lfo(0.5, d)) + shimmer(d, 0.5, 900, 2, 1.5, seed) * 0.15
    return machine_bed(d, seed, 55, 0.25, (100, 1200), 0.2, {'deep': 'X.......x.......', 'ting': '....?.......?...'}, 0.6,
                       time_ + throb(d, 0.5, 55, 0.7) * 0.5, 1.0, (A2, E3, C4), 0.06, 700, [lambda s: chime(660, 1.5, s) * 0.3], 2, room=0.55)


@machine('machine/advanced_worldline_anchor_running')
def advanced_anchor(d, seed):
    time_ = voices(d, (A2, E3, A3), 'o', seed, 0.05) * 0.07 * (0.6 + 0.4 * lfo(1, d)) + shimmer(d, 1.2, 1100, 2, 1.2, seed) * 0.18
    return machine_bed(d, seed, 55, 0.25, (100, 1500), 0.2, {'deep': 'X...x...X...x...', 'ting': '..?...?...?...?.', 'tick': 'x.x.x.x.x.x.x.x.'}, 0.6,
                       time_ + throb(d, 1, 55, 0.7) * 0.5, 1.0, (A2, E3, A3, C4), 0.07, 900, [lambda s: chime(880, 1.5, s) * 0.3], 3, room=0.6)


@machine('machine/entanglement_synthesizer_running')
def entanglement(d, seed):
    pairs = chorus(sine(440, d) * 0.12 + sine(441.5, d) * 0.12 + sine(660, d) * 0.06 + sine(662.2, d) * 0.06, 2, 0.003, 0.3, seed)
    return machine_bed(d, seed, 60, 0.15, (500, 4000), 0.12, {'blip': '..x...?...x...?.', 'ting': 'x.......?.......'}, 0.6,
                       pairs + shimmer(d, 3, 1500, 3, 0.5, seed) * 0.25, 1.0, (A3, E4), 0.06, 2000, [lambda s: chime(1320, 1.0, s) * 0.3], 3, room=0.5)


@machine('machine/laser_cooler_running')
def laser_cooler(d, seed):
    beam = sine(3200, d) * 0.04 * (1 + 0.3 * lfo(11, d)) + highpass(pink(d, seed), 4500) * 0.2
    return machine_bed(d, seed, 60, 0.2, (200, 1500), 0.3, {'puff': 'x...x...x...x...', 'click': '......x.......x.'}, 0.4,
                       beam, 1.0, (G3, D4, A4), 0.05, 2500, [lambda s: beep(3200, 0.1) * 0.2, lambda s: highpass(white(0.5, s), 4000) * perc(0.5, 0.02, 0.3) * 0.4], 3)


@machine('machine/echo_resonator_running')
def echo_resonator(d, seed):
    rings = fit(echo(shimmer(d, 1.2, 600, 2, 1.0, seed), 0.375, 0.5, 3), d) * 0.4
    return machine_bed(d, seed, 90, 0.2, (300, 2500), 0.12, {'ting': 'x.....x.....x...'}, 0.5,
                       rings, 1.0, (D3, A3, F3 * 2), 0.07, 1200, [lambda s: fit(echo(chime(440, 0.6, s), 0.25, 0.5, 3), 2.0) * 0.4], 2, room=0.65)


@machine('machine/quantum_heat_engine_running')
def quantum_heat(d, seed):
    bells = pulses(d, 1.0, lambda s: fm(900, 1.41, 2, 0.4) * perc(0.4, 0.003, 0.15) * 0.25)
    return machine_bed(d, seed, 75, 0.25, (200, 2000), 0.15, {'thump': 'X.......X.......', 'hiss': '....x.......x...', 'tick': '..x...x...x...x.'}, 0.8,
                       bells, 1.0, (E3, B3, E4), 0.06, 1000, [lambda s: fm(600, 2.0, 3, 0.6) * perc(0.6, 0.005, 0.3) * 0.4], 2)


@machine('machine/inertial_stabilizer_running')
def inertial(d, seed):
    gyro = chorus(whine(900 * (1 + 0.05 * lfo(1 / 3, d)), d, 0.002, 2) * 0.12, 2, 0.002, 0.3, seed)
    return machine_bed(d, seed, 65, 0.35, (300, 2500), 0.15, {'tick': 'x...x...x...x...', 'servo': '........?.......'}, 0.5,
                       gyro, 1.0, (C3, G3, D4), 0.05, 900, [lambda s: whoosh(0.8, 300, 1500, 2, s) * 0.4], 2)


@machine('machine/degenerate_compactor_running', level=-24)
def degenerate_compactor(d, seed):
    groan = lowpass(saw(38 + 4 * lfo(0.5, d), n=int(d * SR)), 300) * 0.4 + lowpass(brown(d, seed), 200) * 0.3
    return machine_bed(d, seed, 40, 0.3, (100, 800), 0.2, {'deep': 'X...............', 'clank': 'x...............', 'hiss': '..x.............', 'pump': '........x...x...'}, 1.1,
                       groan, 1.0, (D3 / 2, A2, D3), 0.06, 400, [lambda s: clank(140, 0.6, s) * 0.5, lambda s: bandpass(saw(glide(60, 45, 1.0)), 300, 3) * perc(1.0, 0.1, 0.6)], 3, room=0.5)


@machine('machine/casimir_cavity_running')
def casimir(d, seed):
    plates = bandpass(white(d, seed), 5000, 8) * (0.5 + 0.5 * lfo(17, d)) * 0.25 + bandpass(white(d, seed + 1), 7000, 10) * 0.1
    return machine_bed(d, seed, 48, 0.4, (2000, 8000), 0.08, {'ting': '?...?...?...?...'}, 0.4,
                       plates, 1.0, (F3, C4, E4), 0.05, 1500, [lambda s: chime(2600, 0.6, s) * 0.2], 3)


@machine('machine/time_crystal_incubator_running')
def time_crystal(d, seed):
    crystal = shimmer(d, 2, 1800, 2, 0.9, seed) * 0.3
    return machine_bed(d, seed, 60, 0.12, (500, 4000), 0.1, {'tick': 'X.......x.......', 'click': '....x.......x...', 'ting': '..?.......?.....'}, 0.8,
                       crystal, 1.0, (C4, E4, G4, B3 * 2), 0.06, 2500, [lambda s: chime(1047, 1.2, s) * 0.4, lambda s: chime(1568, 1.0, s) * 0.3], 3, room=0.55)


@machine('machine/degenerate_furnace_running', level=-24)
def degenerate_furnace(d, seed):
    fire = lowpass(brown(d, seed), 350 + 100 * lfo(1, d)) * (0.8 + 0.2 * lfo(1, d)) + bandpass(crackle(d, 10, seed, 0.01), 1500, 1) * 2
    return machine_bed(d, seed, 36, 0.3, (100, 900), 0.2, {'deep': 'X.......X.......', 'puff': '....x.......x...'}, 0.7,
                       fire + throb(d, 1, 36, 0.5) * 0.5, 1.0, (E3 / 2, B3 / 2, E3), 0.06, 400, [lambda s: clank(200, 0.5, s) * 0.4], 2, room=0.5)


@machine('machine/singularity_encapsulator_running', level=-24)
def encapsulator(d, seed):
    well = throb(d, 0.5, 30, 0.6) + bandpass(pink(d, seed), 300 + 200 * lfo(0.5, d), 3) * 0.5 + buzz(110, d, 900) * 0.1
    return machine_bed(d, seed, 55, 0.2, (100, 1500), 0.15, {'zap': '?.......?.......', 'tick': '....x.......x...'}, 0.5,
                       well, 1.0, (F3 / 2, C3, G3), 0.06, 600, [lambda s: whoosh(1.0, 2000, 200, 2, s) * 0.4], 2, room=0.55)


@machine('machine/shield_tower_running')
def shield_tower(d, seed):
    field = buzz(110, d, 2500) * (0.6 + 0.4 * lfo(0.5, d))
    phased = bandpass(field, 800 + 600 * lfo(1 / 3, d), 2) * 0.6 + bandpass(crackle(d, 5, seed), 3000, 1) * 1.5
    return machine_bed(d, seed, 55, 0.2, (500, 4000), 0.1, {'zap': 'x.......?.......'}, 0.5,
                       phased + field * 0.15, 1.0, (A2, E3, B3), 0.06, 1200, [lambda s: zap(0.3, 2500, 400, s) * 0.4], 2)


@machine('machine/tipler_cylinder_running', level=-24)
def tipler(d, seed):
    spin = bandpass(pink(d, seed), 700, 2) * (0.55 + 0.45 * lfo(8, d)) * 0.8 + whine(1300, d, 0.002, 8) * 0.06
    return machine_bed(d, seed, 40, 0.3, (80, 600), 0.3, {'tick': 'x.x.x.x.x.x.x.x.', 'deep': 'X...............'}, 0.5,
                       spin + lowpass(brown(d, seed), 100) * 0.5, 1.0, (D3 / 2, A2, F3), 0.05, 500, [lambda s: whoosh(0.6, 300, 2000, 2, s) * 0.4], 2, room=0.5)


@machine('machine/wormhole_mouth_ambient', level=-24)
def wormhole_mouth(d, seed):
    wind = bandpass(pink(d, seed), 400 + 300 * lfo(1 / 6, d) + 150 * lfo(0.5, d), 4) * 0.8
    eerie = chorus(sine(220 * (1 + 0.03 * lfo(1 / 3, d)), d) * 0.05 + sine(331 * (1 + 0.02 * lfo(0.5, d)), d) * 0.04, 3, 0.004, 0.2, seed)
    return machine_bed(d, seed, 30, 0.3, (100, 3000), 0.2, None, 0,
                       wind + eerie + shimmer(d, 0.6, 500, 4, 2.0, seed) * 0.2, 1.0, (A2, D3, G3), 0.06, 700,
                       [lambda s: whoosh(1.5, 200, 2500, 3, s) * 0.4, lambda s: chime(330, 2.0, s) * 0.2], 3, room=0.7)


@machine('machine/wormhole_stabilizer_running')
def wormhole_stabilizer(d, seed):
    clamps = bandpass(buzz(165, d, 3000), 1000 + 700 * lfo(0.5, d), 2) * 0.4 + throb(d, 1, 82, 0.4) * 0.3
    return machine_bed(d, seed, 55, 0.3, (200, 2500), 0.15, {'pump': 'x.......x.......', 'tick': '..x...x...x...x.', 'zap': '?...............'}, 0.6,
                       clamps, 1.0, (E3, B3, D4), 0.06, 1000, [lambda s: clank(400, 0.3, s) * 0.3], 2)


@machine('machine/halo_collector_running')
def halo_collector(d, seed):
    dark = highpass(pink(d, seed), 3000) * 0.12 * (1 + 0.3 * lfo(1 / 6, d)) + shimmer(d, 0.9, 700, 2.5, 2.0, seed) * 0.3
    return machine_bed(d, seed, 40, 0.25, (1000, 6000), 0.15, {'ting': '?.......?.......'}, 0.4,
                       dark, 1.0, (D3, A3, E4, F3 * 2), 0.07, 1800, [lambda s: chime(587, 2.0, s) * 0.3], 2, room=0.7)


@machine('machine/containment_tank_running')
def containment_tank(d, seed):
    tank = bubbles(d, 5, seed, 150, 500) * 0.4 + sine(1300, d) * 0.015 * (1 + lfo(0.5, d))
    return machine_bed(d, seed, 50, 0.35, (100, 1200), 0.15, {'pump': 'x...............', 'drop': '......?.......?.'}, 0.6,
                       tank, 1.0, (C3, G3), 0.05, 500, [lambda s: bubbles(0.8, 15, s, 120, 400) * 0.8], 2)


@machine('machine/suspension_reservoir_running', level=-20)
def suspension_reservoir(d, seed):
    # 重力で液体を吊る: 低く澄んだうなりに、液体の中をゆっくり昇る泡と、遠い水の揺れ
    field = sine(55, d) * 0.5 * (0.85 + 0.15 * lfo(0.25, d)) + sine(110, d) * 0.14 + sine(165.5, d) * 0.05
    sway = lowpass(brown(d, seed), 260) * 0.6 * (0.7 + 0.3 * lfo(0.5, d))
    rising = bubbles(d, 2, seed + 1, 90, 260) * 0.22
    return field + sway + rising + shimmer(d, 0.4, 500, 1.0, 2.0, seed + 2) * 0.05


@machine('machine/pasta_accumulator_running', level=-19)
def pasta_accumulator(d, seed):
    # 押し固められた核物質: 重い圧力のうなりと母線の交流、ときどき軋む
    pressure = lowpass(brown(d, seed), 110) * 0.9 * (0.8 + 0.2 * lfo(0.25, d))
    busbar = bandpass(saw(50, d), 300, 1.5) * 0.14 + sine(100, d) * 0.12
    strain = bandpass(pink(d, seed + 1), 900, 3.0) * (0.04 + 0.05 * lfo(0.5, d))
    return pressure + busbar + strain + sine(28, d) * 0.3


@machine('machine/tidal_spindle_running', level=-18)
def tidal_spindle(d, seed):
    # ブラックホールの低い轟きの上で、スプールが軽やかに回り、糸がガイドを擦る
    hole = lowpass(brown(d, seed), 90) * 0.8 * (0.85 + 0.15 * lfo(0.5, d))
    whirl = bandpass(pink(d, seed + 1), 1400 + 200 * lfo(1.0, d), 3.0) * 0.14 * (0.7 + 0.3 * lfo(4.0, d))
    thread = highpass(white(d, seed + 2), 5000) * 0.03 * (0.7 + 0.3 * lfo(2.0, d))
    motor = sine(220, d) * 0.05 + sine(330, d) * 0.03
    return hole + whirl + thread + motor


@machine('machine/graviton_manipulator_active')
def graviton_active(d, seed):
    warp = fm(70, 0.5, 2 + lfo(1, d), d) * 0.5 + bandpass(pink(d, seed), 500 + 300 * lfo(2, d), 3) * 0.3
    return machine_bed(d, seed, 70, 0.15, (200, 2000), 0.15, None, 0, warp, 1.0, (D3, A3), 0.06, 800,
                       [lambda s: whoosh(0.6, 400, 1500, 2, s) * 0.3], 2)


@machine('machine/graviton_manipulator_charge')
def graviton_charge(d, seed):
    pulse = fm(110, 1.5, 3, d) * (0.6 + 0.4 * lfo(4, d)) * 0.5 + buzz(220, d, 3000) * 0.15
    return machine_bed(d, seed, 55, 0.3, (500, 4000), 0.12, {'zap': 'x...x...x...x...'}, 0.4, pulse, 1.0, (A2, E3, A3), 0.07, 1500,
                       [lambda s: zap(0.15, 3000, 800, s) * 0.3], 3)


# =================================================================== 装置（一回きり）

@recipe('machine/advanced_worldline_anchor_embed')
def anchor_embed(d, seed):
    return reverb(mix(impact(0.8, 60, seed, 0.4), (chime(330, 2.0, seed) * 0.5, 0.05), (riser(1.2, 60, 200, seed, 0.1)[::-1] * 0.4, 0.1)), 0.6, 0.3)


@recipe('machine/degenerate_furnace_press')
def furnace_press(d, seed):
    hiss = highpass(white(0.8, seed), 1200) * perc(0.8, 0.02, 0.4) * 0.4
    return mix(thump(40, 0.9, 0.5, seed) * 1.2, (clank(160, 0.7, seed) * 0.4, 0.01), (hiss, 0.25))


@recipe('machine/wormhole_generator_charge')
def wormhole_charge(d, seed):
    return reverb(riser(4.0, 50, 700, seed, 0.5) + throb(4.0, 3, 40, 0.5) * env([(0, 0), (4, 1)], 4.0) * 0.6, 0.7, 0.2)


@recipe('machine/wormhole_generator_open', level=BOSS)
def wormhole_open(d, seed):
    swirl = whoosh(3.0, 3000, 200, 3, seed, 0.6) * 0.8
    return reverb(mix(boom(2.0, 35, seed, 0.6), (swirl, 0.1), (shimmer(2.5, 6, 800, 4, 1.0, seed)[::-1] * 0.3, 0.0)), 0.9, 0.35, 2500, 1.5)


@recipe('machine/penrose_reactor_ignition', level=BOSS)
def penrose_ignition(d, seed):
    # 点火の演出（16 秒）に合わせる。鳴り終わる瞬間に炉心ができる（そこで形成の音が鳴る）
    # 目覚め 0〜6 秒: リングを光が巡り始め、抽出ポートが 0.5 秒ごとに 1 つずつ灯る
    # 注入 6〜13.6 秒: 12 のポートから光が流れ込み、種が脈打ちながら膨らむ
    # 崩壊 13.6〜16 秒: すべてが中心へ絞り込まれ、吸い込まれる
    D = 16.0
    t = t_axis(D)
    wake = np.clip(t / 6, 0, 1)
    inject = np.clip((t - 6) / 7.6, 0, 1)
    collapse = np.clip((t - 13.6) / 2.4, 0, 1)
    power = 0.25 * wake + 0.75 * inject
    # リングを巡る光: 回転の速さが上がっていくうなりと、巡る風
    spin_rate = 0.4 + 3.5 * power ** 2 + 14 * collapse ** 2
    whirl = (bandpass(pink(D, seed), 300 + 1500 * power + 2500 * collapse, 2) * (0.6 + 0.4 * sine(spin_rate))
             * (0.15 + 0.6 * power + 0.5 * collapse))
    f = 30 + 40 * power + 120 * collapse ** 2
    drone = (sine(f * (1 + 0.003 * lfo(0.3, D))) * 0.7 + saw(f * 2) * 0.12) * (0.25 + 0.5 * power + 0.3 * collapse)
    # ポートが灯る音（12 個、少しずつ高く）
    ports = mix(*[(mix(chime(330 * 2 ** (i / 12), 1.4, seed + i, 0.8) * 0.18, tick(2500, 0.03, seed + i) * 0.3), 0.5 * i) for i in range(12)])
    # 注入: 流れ込む電流と、速まる種の鼓動、高まる唸り
    current = buzz(55, D, 1800, seed) * inject * 0.18 * (1 - 0.6 * collapse)
    beat_rate = 0.8 + 3.5 * inject + 6 * collapse
    beat = sine(beat_rate / 2) ** 8
    pulse = sine(48, D) * beat * (0.2 + 0.6 * inject) * (inject > 0)
    rise = riser(7.6, 60, 700, seed + 1, 0.4) * 0.5
    sing = whine(glide(180, 900, 7.6, 1.4), 7.6, 0.005, 6) * env([(0, 0), (7.6, 0.18)], 7.6)
    # 崩壊: 吸い込みの風が高まり、音程が一気に落ちる
    suck = whoosh(2.4, 6000, 150, 2, seed + 2, 0.5)[::-1] * 1.1
    dive = sine(glide(400, 40, 2.4, 0.6)) * env([(0, 0), (2.0, 0.6), (2.4, 0)], 2.4)
    out = mix(whirl, drone, ports, current, pulse, (rise, 6.0), (sing, 6.0), (suck, 13.6), (dive, 13.6))
    return fade(fit(reverb(out, 0.85, 0.3, 3000, 0.0), D), 0, 0.03)


@recipe('machine/probe_station_launch')
def probe_launch(d, seed):
    jet = lowpass(brown(3.0, seed), glide(300, 2000, 3.0)) * env([(0, 0), (0.3, 1), (2.2, 0.8), (3, 0)], 3.0)
    return mix(jet, whoosh(3.0, 200, 3000, 1.2, seed, 1.5) * 0.6, impact(0.5, 50, seed) * 0.6)


@recipe('machine/probe_station_return')
def probe_return(d, seed):
    jet = lowpass(brown(2.5, seed), glide(2000, 250, 2.5)) * env([(0, 0), (0.4, 0.8), (2.3, 1), (2.5, 0)], 2.5)
    return mix(jet, whoosh(2.5, 3000, 300, 1.2, seed, 0.7) * 0.5, (impact(0.6, 55, seed, 0.3), 2.3))


@recipe('machine/gravitational_wave_detector_ping')
def gw_ping(d, seed):
    return rich(_gw_ping(seed), seed, 0.1, 0.35)


def _gw_ping(seed):
    # 連星が近づいて合体する「チャープ」: 音程と大きさが加速して上がり、最後に減衰振動（リングダウン）
    t = t_axis(1.6)
    tau = np.maximum(1.62 - t, 0.02)
    f = 35 * tau ** (-3 / 8)
    chirp = sine(np.minimum(f, 900)) * np.minimum(1, (0.25 / tau) ** 0.25)
    chirp *= env([(0, 0), (0.2, 0.4), (1.55, 1), (1.6, 0)], 1.6)
    ring = sine(900, 0.5) * np.exp(-t_axis(0.5) / 0.08)
    return reverb(mix(chirp * 0.7, (ring * 0.6, 1.58), (beep(1760, 0.15) * 0.3, 1.75)), 0.4, 0.2)


@recipe('machine/multiblock_formed')
def multiblock_formed(d, seed):
    notes = mix((chime(523, 1.2, 1) * 0.6, 0), (chime(659, 1.2, 2) * 0.6, 0.12), (chime(784, 1.6, 3) * 0.7, 0.24))
    chord = pad(1.8, (261.6, 392, 523), 1400, 0.3, seed) * env([(0, 0), (0.3, 1), (1.8, 0)], 1.8) * 0.5
    locks = mix(clank(500, 0.4, seed) * 0.4, (thump(80, 0.3, 0.3, seed) * 0.5, 0.0), (servo(0.3, 300, 500, seed) * 0.2, 0.05))
    return rich(mix(locks, notes, (chord, 0.2), (shimmer(1.5, 8, 1500, 2, 0.6, seed) * 0.2, 0.3)), seed, 0.1, 0.35)


@recipe('machine/graviton_manipulator_throw')
def graviton_throw(d, seed):
    return mix(whoosh(0.7, 200, 2500, 1.5, seed, 0.6), thump(60, 0.3, 0.3, seed) * 0.8, fm(80, 0.5, 4, 0.5) * perc(0.5, 0.01, 0.2) * 0.5)


@recipe('machine/keraunos_tower_charge')
def keraunos_charge(d, seed):
    return riser(2.5, 100, 1200, seed, 0.2) * 0.6 + arc(2.5, seed, 40) * env([(0, 0), (2.5, 1)], 2.5) * 0.5


@recipe('machine/keraunos_tower_discharge', level=BOSS)
def keraunos_discharge(d, seed):
    crack = mix(zap(0.25, 6000, 300, seed) * 1.2, highpass(white(0.15, seed), 1000) * perc(0.15, 0.001, 0.05))
    thunder = lowpass(brown(3.0, seed + 1), glide(1500, 150, 3.0)) * env([(0, 0), (0.05, 1), (0.6, 0.6), (3, 0)], 3.0)
    return reverb(mix(crack, (thunder, 0.05)), 0.8, 0.3)


@recipe('machine/keraunos_tower_mode')
def keraunos_mode(d, seed):
    relay = mix(clank(700, 0.2, seed) * 0.4, (thump(120, 0.12, 0.4, seed) * 0.4, 0.0))
    tones = mix((beep(880, 0.08, 'square') * 0.3, 0.05), (beep(1320, 0.1, 'square') * 0.3, 0.13))
    return rich(mix(relay, tones, (arc(0.4, seed, 50) * 0.25, 0.08)), seed, 0.1, 0.25)


@recipe('machine/impact_generator_absorb')
def impact_absorb(d, seed):
    return mix(thump(55, 0.3, 0.2, seed), (zap(0.3, 400, 2500, seed) * 0.4, 0.05), (beep(1500, 0.15) * 0.15, 0.25))


@recipe('machine/deep_sea_collector_collect')
def deep_sea_collect(d, seed):
    creak = bandpass(saw(glide(90, 60, 0.6)) * perc(0.6, 0.05, 0.4), 400, 3) * 0.6
    return reverb(mix(creak, (bubbles(0.5, 20, seed, 200, 600) * 0.4, 0.1), (chime(1800, 1.2, seed) * 0.4, 0.4)), 0.7, 0.4, 1500)


@recipe('machine/void_collector_collect')
def void_collect(d, seed):
    return reverb(mix(whoosh(0.8, 4000, 300, 2, seed, 0.6)[::-1] * 0.5, (shimmer(0.8, 12, 2500, 2, 0.4, seed) * 0.4, 0.5)), 0.8, 0.4)


@recipe('nature/fulgurite_form')
def fulgurite(d, seed):
    sizzle = highpass(crackle(1.0, 60, seed, 0.003), 2000) * perc(1.0, 0.01, 0.5) * 2
    return mix(zap(0.3, 5000, 400, seed), (sizzle, 0.05), (glass(0.8, seed, 12) * 0.4, 0.3))


# =================================================================== 封印コンテナ

@recipe('sealed/denied')
def sealed_denied(d, seed):
    buzzer = mix(beep(220, 0.18, 'square') * 0.5, (beep(165, 0.3, 'square') * 0.5, 0.2))
    return rich(mix(buzzer, thump(70, 0.2, 0.3, seed) * 0.5, (clank(260, 0.25, seed) * 0.25, 0.2), (buzz(110, 0.5, 1200) * perc(0.5, 0.01, 0.3) * 0.2, 0.0)), seed, 0.1, 0.25)


@recipe('sealed/insert')
def sealed_insert(d, seed):
    slide = bandpass(white(0.25, seed), 2500, 2) * env([(0, 0), (0.05, 0.5), (0.25, 0.3)], 0.25)
    return mix(slide, (tick(2200, 0.03, seed) * 0.9, 0.24), (clank(900, 0.2, seed) * 0.3, 0.25))


@recipe('sealed/scan')
def sealed_scan(d, seed):
    sweep = sine(glide(600, 2400, 1.0)) * 0.2 * perc(1.0, 0.05, 1.0, 1)
    laser = bandpass(white(1.0, seed), glide(1500, 4000, 1.0), 6) * 0.3 * env([(0, 0), (0.1, 1), (1, 0)], 1.0)
    return rich(mix(sweep, laser, hum(120, 1.0, seed=seed) * 0.1, *[(beep(1800 + 200 * i, 0.06) * 0.3, 0.15 * i) for i in range(6)]), seed, 0.1, 0.3)


@recipe('sealed/unlock')
def sealed_unlock(d, seed):
    clunks = mix(clank(300, 0.4, seed) * 0.5, (clank(380, 0.4, seed + 1) * 0.5, 0.18), (thump(70, 0.3, 0.3, seed), 0.35))
    return reverb(mix(clunks, (chime(880, 1.2, seed) * 0.4, 0.45), (chime(1320, 1.2, seed + 1) * 0.3, 0.55)), 0.5, 0.3)


@recipe('sealed/vent')
def sealed_vent(d, seed):
    return highpass(pink(1.8, seed), 900) * env([(0, 0), (0.05, 1), (0.4, 0.7), (1.8, 0)], 1.8) + lowpass(brown(1.8, seed), 200) * 0.3 * perc(1.8, 0.02, 0.6)


@recipe('sealed/open')
def sealed_open(d, seed):
    seal = highpass(white(0.5, seed), 1500) * perc(0.5, 0.005, 0.15) * 0.5
    return mix(seal, (servo(1.4, 140, 220, seed) * 0.5, 0.1), (clank(260, 0.4, seed) * 0.4, 1.45))


@recipe('sealed/rise')
def sealed_rise(d, seed):
    return mix(servo(1.6, 120, 260, seed) * 0.6, (thump(80, 0.25, 0.2, seed) * 0.5, 1.55))


@recipe('sealed/lock')
def sealed_lock(d, seed):
    hiss = highpass(white(0.4, seed), 2000) * perc(0.4, 0.01, 0.2) * 0.3
    return rich(mix(servo(0.4, 260, 150, seed) * 0.3, (clank(220, 0.5, seed) * 0.6, 0.35), (thump(60, 0.3, 0.3, seed), 0.4), (hiss, 0.45),
                    (beep(330, 0.2) * 0.25, 0.65)), seed, 0.08, 0.25)


# =================================================================== 道具

@recipe('item/gravity_boots_wall_jump')
def wall_jump(d, seed):
    spring = sine(glide(300, 700, 0.15)) * perc(0.15, 0.003, 0.08) * 0.3
    return mix(thump(110, 0.12, 0.4, seed) * 0.6, spring, whoosh(0.35, 400, 2500, 1.5, seed, 0.6) * 0.5)


@recipe('item/dimensional_pocket_open', level=-14)
def pocket_open(d, seed):
    # 開く: 短く空間がめくれる音と、下から上へ澄んだ2音。最後にほんの少しのきらめき
    fwip = bandpass(pink(0.22, seed), glide(600, 3500, 0.22), 2) * env([(0, 0), (0.12, 1), (0.22, 0)], 0.22) * 0.5
    tone = mix(sine(660, 0.3) * perc(0.3, 0.005, 0.18) * 0.35, (sine(990, 0.45) * perc(0.45, 0.005, 0.28) * 0.35, 0.08),
               (sine(1980, 0.3) * perc(0.3, 0.005, 0.12) * 0.08, 0.08))
    body = mix(sine(glide(160, 240, 0.15)) * perc(0.15, 0.005, 0.08) * 0.45, lowpass(pink(0.2, seed + 1), 500) * perc(0.2, 0.01, 0.1) * 0.3)
    sparkle = shimmer(0.3, 10, 2400, 2, 0.25, seed) * 0.12
    return drive(reverb(mix(fwip, body, (tone, 0.06), (sparkle, 0.14)), 0.4, 0.18, 6000, 0.3) * 2.2, 1.6)


@recipe('item/dimensional_pocket_close')
def pocket_close(d, seed):
    pop = sine(glide(500, 150, 0.08)) * perc(0.08, 0.002, 0.04)
    return rich(mix(whoosh(0.4, 4000, 300, 2, seed, 0.6) * 0.5, (pop * 0.6, 0.35), (shimmer(0.4, 10, 1500, 2, 0.3, seed)[::-1] * 0.2, 0.0)), seed, 0.1, 0.3)


# =================================================================== ボス: 浮かぶ製造ライン「ファウンドリ」（重い工場の機械）

@recipe('boss/foundry_emerge', level=BOSS)
def foundry_emerge(d, seed):
    startup = riser(3.0, 30, 220, seed, 0.2) * 0.8
    clanks = mix(*[(clank(180 + 60 * i, 0.5, seed + i) * 0.4, 0.4 + 0.45 * i) for i in range(5)])
    return reverb(mix(startup, clanks, (alarm(1.2, 660, 440, 3) * 0.2, 1.8), (impact(1.0, 45, seed, 0.6), 3.0)), 0.9, 0.3)


@recipe('boss/foundry_hurt', level=BOSS, variants=3)
def foundry_hurt(d, seed):
    # 装甲が殴られて鳴り、怒った機械が低くうなる（うなりは歪んで落ちていく）
    r = rng(seed)
    clang = _metal_hit(seed, 90 + 30 * r.random(), 1.2, 0.8)
    snarl = (drive(lowpass(saw(glide(95 + 20 * r.random(), 55, 0.7, 0.8)) + 0.5 * square(glide(48, 30, 0.7)), 900), 3.0)
             * env([(0, 0), (0.02, 1), (0.5, 0.6), (0.7, 0)], 0.7) * 0.6)
    burst = bandpass(white(0.25, seed), 2500, 1.5) * perc(0.25, 0.002, 0.08) * 0.5
    return reverb(mix(clang, snarl, burst), 0.8, 0.3, 2500, 0.6)


@recipe('boss/foundry_arm_aim')
def foundry_arm_aim(d, seed):
    gears = groove(0.9, {'tick': 'x.x.x.x.x.x.x.x.'}, 0.9 / 16, seed) * 0.3
    return rich(mix(servo(0.9, 140, 280, seed) * 0.6, gears, highpass(white(0.9, seed), 3000) * 0.05, (clank(600, 0.3, seed) * 0.4, 0.85)), seed, 0.05, 0.3)


@recipe('boss/foundry_arm_grab', level=BOSS)
def foundry_arm_grab(d, seed):
    return mix(servo(0.4, 300, 180, seed) * 0.5, (clank(260, 0.4, seed) * 0.8, 0.35), (whoosh(0.6, 300, 2500, 1.5, seed, 0.5) * 0.6, 0.5))


@recipe('boss/foundry_press_aim')
def foundry_press_aim(d, seed):
    hydraulic = lowpass(saw(glide(50, 75, 1.2)), 400) * env([(0, 0), (0.1, 0.6), (1.2, 1)], 1.2)
    return hydraulic * 0.6 + highpass(pink(1.2, seed), 2000) * env([(0, 0), (1.2, 0.3)], 1.2)


@recipe('boss/foundry_press_slam', level=BIG)
def foundry_press_slam(d, seed):
    return reverb(mix(thump(35, 1.2, 0.8, seed) * 1.4, clank(140, 1.0, seed) * 0.6, boom(1.2, 40, seed, 0.3) * 0.6), 0.8, 0.25)


@recipe('boss/foundry_conveyor_warn')
def foundry_conveyor_warn(d, seed):
    siren = alarm(1.0, 990, 740, 4) * env([(0, 0), (0.02, 1), (0.98, 1), (1.0, 0)], 1.0) * 0.5
    beacon = bandpass(pink(1.0, seed), 1500, 2) * (0.5 + 0.5 * lfo(2, 1.0)) * 0.2
    return rich(mix(siren, beacon, groove(1.0, {'clank': 'x...x...x...x...', 'tick': '..x...x...x...x.'}, 1.0 / 16, seed) * 0.5), seed, 0.08, 0.4)


@recipe('boss/foundry_conveyor_flip')
def foundry_conveyor_flip(d, seed):
    motor = lowpass(saw(glide(120, 40, 0.4)), 800) * 0.5
    return mix(clank(200, 0.4, seed) * 0.6, motor, (lowpass(saw(glide(40, 120, 0.5)), 800) * 0.5, 0.4))


@recipe('boss/foundry_laser_aim')
def foundry_laser_aim(d, seed):
    return whine(glide(600, 2400, 1.5), 1.5, 0.01, 12) * 0.25 * env([(0, 0), (1.5, 1)], 1.5) + arc(1.5, seed, 20) * 0.2


@recipe('boss/foundry_laser_fire', level=BOSS)
def foundry_laser_fire(d, seed):
    beam = bandpass(white(1.8, seed), 2500, 1.5) * 0.6 + saw(180 + 10 * lfo(13, 1.8), n=int(1.8 * SR)) * 0.25
    sizzle = crackle(1.8, 80, seed, 0.003) * 1.5
    return (lowpass(beam, 5000) + sizzle) * env([(0, 0), (0.03, 1), (1.6, 1), (1.8, 0)], 1.8)


@recipe('boss/foundry_print')
def foundry_print(d, seed):
    r = rng(seed)
    zips = mix(*[(servo(0.12, r.uniform(500, 900), r.uniform(500, 900), seed + i) * 0.3, 0.13 * i) for i in range(9)])
    return mix(zips, (tick(3000, 0.02, seed) * 0.6, 1.2))


@recipe('boss/foundry_line_break', level=BOSS)
def foundry_line_break(d, seed):
    wind_down = lowpass(saw(glide(140, 30, 1.6)), 900) * env([(0, 1), (1.6, 0)], 1.6) * 0.6
    sparks = bandpass(crackle(1.0, 30, seed, 0.004), 3000, 1) * 2
    return mix(clank(240, 0.5, seed) * 0.6, wind_down, (sparks, 0.05))


@recipe('boss/foundry_enrage', level=BOSS)
def foundry_enrage(d, seed):
    return reverb(mix(alarm(2.0, 880, 587, 5) * 0.5, riser(2.0, 60, 300, seed, 0.3) * 0.6, (impact(0.8, 50, seed, 0.6), 1.9)), 0.8, 0.3)


@recipe('boss/foundry_death', level=BIG)
def foundry_death(d, seed):
    falls = mix(*[(clank(120 + 40 * i, 0.8, seed + i) * 0.5, 0.3 * i) for i in range(6)])
    down = lowpass(saw(glide(120, 20, 3.5)), 600) * env([(0, 1), (3.5, 0)], 3.5) * 0.5
    return reverb(mix(boom(3.0, 32, seed, 0.6), falls, down, (boom(2.0, 28, seed + 3, 0.3) * 0.7, 1.5)), 0.95, 0.3, 2000, 1.5)


# =================================================================== ボス: 残響の番人（光の像・ガラス・こだま）

def _glitch(x, seed=0):
    return crush(x, 5, 3)


@recipe('boss/echo_sentinel_emerge', level=BOSS)
def echo_emerge(d, seed):
    gather = shimmer(3.0, 18, 900, 4, 0.8, seed)[::-1] * 0.5
    return reverb(mix(gather, (chime(440, 2.5, seed) * 0.6, 2.8), (voices(2.0, (220, 330, 440), 'a', seed) * 0.03, 1.8)), 0.95, 0.4, 3000, 1.5)


@recipe('boss/echo_sentinel_ambient', level=BOSS - 4, variants=3)
def echo_ambient(d, seed):
    whisper = bandpass(pink(1.6, seed), 1200 + 600 * rng(seed).random(), 5) * env([(0, 0), (0.4, 1), (1.6, 0)], 1.6)
    return fit(echo(mix(whisper * 0.5, chime(600 * 1.5 ** rng(seed).integers(0, 3), 1.2, seed) * 0.2), 0.28, 0.5, 4), 2.5)


@recipe('boss/echo_sentinel_hurt', level=BOSS, variants=3)
def echo_hurt(d, seed):
    # 像が乱れる: 引き裂かれた声のような高い叫びが、崩れたデジタルの音になって落ちる
    r = rng(seed)
    f0 = 520 + 120 * r.random()
    shriek = voices(0.55, (f0, f0 * 1.06, f0 * 1.5), 'i', seed, 0.3, 0.02) * 0.05
    shriek = sum(bandpass(shriek, f, 3) for f in (1200, 2600)) * env([(0, 0), (0.02, 1), (0.55, 0)], 0.55)
    tear = sine(glide(1400, 120, 0.5, 0.5)) * perc(0.5, 0.005, 0.2) * 0.4
    under = sub_drop(0.6, 90, 30) * 0.5
    return reverb(mix(_glitch(mix(shriek, tear), seed), under, zap(0.15, 4000, 300, seed) * 0.4), 0.85, 0.35, 4000, 0.6)


@recipe('boss/echo_sentinel_bolt')
def echo_bolt(d, seed):
    return reverb(mix(zap(0.3, 3500, 700, seed) * 0.7, chime(1400, 0.4, seed) * 0.3), 0.4, 0.25)


@recipe('boss/echo_sentinel_blink')
def echo_blink(d, seed):
    return _glitch(mix(whoosh(0.3, 3000, 600, 2, seed, 0.6) * 0.8, beep(2200, 0.05) * 0.3), seed)


@recipe('boss/echo_sentinel_strike_windup')
def echo_strike_windup(d, seed):
    rise = sum(sine(glide(500 * k, 2000 * k, 0.9)) * a for k, a in ((1, 1), (1.5, 0.4), (2.01, 0.3))) * env([(0, 0), (0.9, 0.5)], 0.9)
    return rich(mix(rise, shimmer(0.9, 20, 1500, 2, 0.3, seed) * 0.3, whoosh(0.9, 800, 5000, 3, seed, 2.0) * 0.3), seed, 0.1, 0.4)


@recipe('boss/echo_sentinel_strike', level=BOSS)
def echo_strike(d, seed):
    return reverb(mix(whoosh(0.35, 1200, 6000, 2.5, seed, 0.5), (chime(1100, 0.8, seed) * 0.5, 0.08)), 0.5, 0.3)


@recipe('boss/echo_sentinel_lance_aim')
def echo_lance_aim(d, seed):
    e = env([(0, 0), (1.2, 0.6)], 1.2)
    tone = (sine(glide(300, 1200, 1.2)) + sine(glide(303, 1212, 1.2)) + 0.4 * saw(glide(150, 600, 1.2))) * e
    return rich(mix(lowpass(tone, 3000), arc(1.2, seed, 25) * e * 0.3, shimmer(1.2, 10, 1200, 2, 0.4, seed) * e * 0.3), seed, 0.1, 0.4)


@recipe('boss/echo_sentinel_lance_fire', level=BOSS)
def echo_lance_fire(d, seed):
    beam = bandpass(white(0.9, seed), 3000, 2) * perc(0.9, 0.005, 0.5)
    return reverb(mix(zap(0.5, 5000, 600, seed), beam * 0.7, chime(900, 1.0, seed) * 0.4), 0.7, 0.3)


@recipe('boss/echo_sentinel_circle_cast')
def echo_circle_cast(d, seed):
    ring = mix(*[(chime(600 * 2 ** (k / 12), 1.2, seed + k) * 0.3, 0.07 * i) for i, k in enumerate((0, 4, 7, 12, 16))])
    return reverb(ring, 0.7, 0.4)


@recipe('boss/echo_sentinel_circle_erupt', level=BOSS)
def echo_circle_erupt(d, seed):
    return reverb(mix(whoosh(0.8, 300, 5000, 2, seed, 0.5), zap(0.4, 4000, 1000, seed) * 0.5, chime(500, 1.0, seed) * 0.3), 0.7, 0.3)


@recipe('boss/echo_sentinel_summon')
def echo_summon(d, seed):
    return reverb(mix(*[(chime(500 * 1.25 ** i, 0.8, seed + i) * 0.3, 0.12 * i) for i in range(4)], whoosh(0.8, 500, 3000, 2, seed) * 0.3), 0.8, 0.4)


@recipe('boss/echo_sentinel_echo_vanish')
def echo_vanish(d, seed):
    return reverb(mix(shimmer(0.8, 15, 1200, 2, 0.5, seed)[::-1] * 0.5, whoosh(0.6, 3000, 600, 2, seed, 0.6) * 0.3), 0.6, 0.3)


@recipe('boss/echo_sentinel_death_unravel', level=BOSS)
def echo_unravel(d, seed):
    falling = sum(sine(glide(800 * 1.5 ** k, 100 * 1.5 ** k, 3.0)) for k in range(3)) * env([(0, 1), (3, 0)], 3.0) * 0.3
    return reverb(_glitch(falling + shimmer(3.0, 10, 800, 3, 0.6, seed) * 0.3, seed), 0.9, 0.4, 3000, 1.0)


@recipe('boss/echo_sentinel_death_shatter', level=BIG)
def echo_shatter(d, seed):
    return reverb(mix(glass(1.8, seed, 70), impact(0.6, 70, seed) * 0.6), 0.9, 0.35, 5000, 1.5)


@recipe('boss/echo_projector_power_down')
def echo_projector_down(d, seed):
    fade_ = lowpass(saw(glide(400, 40, 1.2)) + 0.5 * saw(glide(600, 60, 1.2)), 1500) * env([(0, 0.6), (1.2, 0)], 1.2) * 0.5
    flicker = crush(shimmer(1.2, 10, 1200, 2, 0.3, seed), 5, 3) * env([(0, 1), (1.2, 0)], 1.2) * 0.3
    return rich(mix(fade_, flicker, (clank(500, 0.3, seed) * 0.4, 1.15)), seed, 0.08, 0.3)


# =================================================================== ボス: 重力の澱（暗い質量・岩・水槽）

@recipe('boss/gravity_remnant_emerge', level=BOSS)
def remnant_emerge(d, seed):
    return reverb(mix(heartbeat(3.5, 50, 42) * 1.2, lowpass(brown(3.5, seed), 150) * 0.4, bubbles(3.5, 3, seed, 100, 300) * 0.4), 0.7, 0.3, 1200)


@recipe('boss/containment_tank_crack', level=BOSS)
def tank_crack(d, seed):
    cracks = mix(*[(highpass(white(0.05, seed + i), 2000) * perc(0.05, 0.001, 0.02) * 0.8, 0.09 * i) for i in range(7)])
    return reverb(mix(cracks, chime(2600, 0.8, seed) * 0.2), 0.6, 0.3)


@recipe('boss/containment_tank_shatter', level=BIG)
def tank_shatter(d, seed):
    splash = lowpass(pink(1.5, seed), 1800) * env([(0, 0), (0.05, 1), (1.5, 0)], 1.5)
    return reverb(mix(glass(1.5, seed, 60), splash * 0.7, impact(0.8, 55, seed) * 0.6), 0.8, 0.3)


@recipe('boss/gravity_remnant_ambient', level=BOSS - 3, variants=2)
def remnant_ambient(d, seed):
    groan = lowpass(saw(glide(55, 40 + 10 * rng(seed).random(), 2.5)), 250) * env([(0, 0), (0.6, 1), (2.5, 0)], 2.5)
    return groan * 0.8 + throb(2.5, 1.5, 33, 0.7) * 0.6


@recipe('boss/gravity_remnant_hurt', level=BOSS, variants=3)
def remnant_hurt(d, seed):
    # 殻の瓦礫が砕け、奥の核が低くうめく（重力に引かれて音程が沈む）
    r = rng(seed)
    rock = lowpass(white(0.4, seed), 2500) * perc(0.4, 0.002, 0.1)
    groan = drive(roar(0.8, 48 + 10 * r.random(), seed, 0.9, (300, 650, 1800), env([(0, 1.1), (0.8, 0.6)], 0.8)), 2.0) * 0.6
    return reverb(mix(rock, (rock * 0.5, 0.06), thump(45, 0.4, 0.2, seed) * 0.9, (groan, 0.03), sub_drop(0.8, 70, 22) * 0.7),
                  0.85, 0.3, 1800, 0.7)


@recipe('boss/gravity_remnant_debris_launch', level=BOSS)
def debris_launch(d, seed):
    return mix(whoosh(0.8, 150, 1500, 1.2, seed, 0.6) * 0.9, thump(50, 0.3, 0.4, seed) * 0.6)


@recipe('boss/gravity_debris_impact', level=BOSS)
def debris_impact(d, seed):
    shards = mix(*[(lowpass(white(0.2, seed + i), 3000) * perc(0.2, 0.002, 0.05) * 0.5, 0.04 * i) for i in range(5)])
    return mix(impact(0.6, 60, seed), shards)


@recipe('boss/gravity_remnant_shell_regrow', level=BOSS)
def shell_regrow(d, seed):
    gather = mix(*[(lowpass(white(0.15, seed + i), 2000) * perc(0.15, 0.002, 0.05) * 0.4, 0.1 * i) for i in range(14)])
    return reverb(mix(gather[::-1], whoosh(1.6, 2000, 200, 1.5, seed, 0.8)[::-1] * 0.4), 0.6, 0.3)


@recipe('boss/gravity_remnant_lift', level=BOSS)
def remnant_lift(d, seed):
    return reverb(mix(whoosh(1.4, 200, 2500, 1.2, seed, 1.5) * 0.7, sine(glide(40, 120, 1.4)) * env([(0, 0), (1.4, 0.8)], 1.4)), 0.7, 0.3)


@recipe('boss/gravity_remnant_slam', level=BIG)
def remnant_slam(d, seed):
    return reverb(mix(boom(1.8, 30, seed, 0.5) * 1.2, thump(32, 1.0, 0.6, seed)), 0.8, 0.3)


@machine('boss/gravity_remnant_well_loop', level=-18)
def remnant_well(d, seed):
    vortex = bandpass(pink(d, seed), 250 + 150 * lfo(1, d), 3) * (0.6 + 0.4 * lfo(1, d))
    return vortex + sine(32, d) * 0.8 + fm(64, 0.5, 2, d) * 0.2


@recipe('boss/gravity_remnant_death_collapse', level=BIG)
def remnant_collapse(d, seed):
    rumble = lowpass(brown(3.5, seed), glide(800, 80, 3.5)) * env([(0, 0), (0.2, 1), (3.5, 0)], 3.5)
    return reverb(mix(rumble, *[(debris_impact(0, seed + i) * 0.4, 0.5 * i) for i in range(5)]), 0.8, 0.3)


@recipe('boss/gravity_remnant_death_implode', level=BIG)
def remnant_implode(d, seed):
    suck = whoosh(1.2, 6000, 100, 2, seed, 0.4)[::-1] * 0.8
    return mix(suck, (sub_drop(1.5, 160, 20) * 1.4, 1.1), (boom(1.2, 25, seed, 0.2) * 0.6, 1.15))


# =================================================================== ボス: ホライズン・ウォーデン（巨大な宇宙の番兵）

@recipe('boss/horizon_warden_emerge', level=BIG)
def warden_emerge(d, seed):
    # 6 秒（出現 120 tick）に合わせる: 0〜1.8 秒 特異点が開いて光を吸い込む → 1.8〜4.5 秒 重い装甲が次々に組み上がる
    # → 4.5〜6 秒 力がみなぎり、目覚めの衝撃波（別の音）へつながる
    r = rng(seed)
    suck = mix(whoosh(1.9, 4000, 120, 2, seed, 0.6)[::-1] * 0.9, riser(1.9, 22, 200, seed + 1, 0.4) * 0.6)
    hits, at = [], 1.8
    while at < 4.5:
        k = (at - 1.8) / 2.7
        hits.append(((_gachakon(seed + len(hits), 0.9 + 0.5 * r.random()) if r.random() < 0.6
                      else _metal_hit(seed + 50 + len(hits), 90 + 60 * r.random(), 1.1, 0.9)), at))
        if r.random() < 0.45:
            hits.append((servo(0.35, 120 + 60 * r.random(), 260 + 80 * r.random(), seed + 90 + len(hits)) * 0.35, at + 0.05))
        if r.random() < 0.35:
            hits.append((zap(0.08, 5000, 1500, seed + 130 + len(hits)) * 0.25, at + 0.02))
        at += r.uniform(0.28, 0.42) * (1 - 0.45 * k)
    frame = groove(2.7, {'tick': 'x.x.x?x.x.x?x.x.', 'deep': 'X.......x.......'}, None, seed) * 0.35
    power = mix(riser(1.8, 40, 600, seed + 2, 0.5) * 0.8,
                voices(1.8, (55, 82.5, 110, 164.8), 'o', seed + 3, 0.1) * 0.05 * env([(0, 0), (1.6, 1), (1.8, 0.7)], 1.8),
                hum(55, 1.8, (1, 2, 3), (1, 0.5, 0.3)) * 0.4 * env([(0, 0), (1.8, 1)], 1.8))
    under = lowpass(brown(6.2, seed + 4), 160) * 1.2 * env([(0, 0), (1, 0.6), (4.5, 1), (6.2, 0.4)], 6.2)
    return reverb(mix(suck, under, (frame, 1.8), *hits, (power, 4.4)), 0.9, 0.3, 2500, 1.2)


@recipe('boss/horizon_warden_phase', level=BIG)
def warden_phase(d, seed):
    shards = mix(*[(clank(400 + 200 * i, 0.6, seed + i) * 0.3, 0.05 * i) for i in range(8)])
    return reverb(mix(boom(2.0, 35, seed, 0.6), shards), 0.85, 0.3)


@recipe('boss/horizon_warden_beam_charge', level=BOSS)
def warden_beam_charge(d, seed):
    return reverb(riser(2.2, 60, 1500, seed, 0.5) + whine(glide(300, 1800, 2.2), 2.2, 0.01, 9) * env([(0, 0), (2.2, 0.3)], 2.2), 0.7, 0.25)


@recipe('boss/horizon_warden_beam_fire', level=BIG)
def warden_beam_fire(d, seed):
    blast = boom(2.5, 40, seed, 0.8)
    beam = bandpass(white(2.5, seed), 1800, 1) * env([(0, 0), (0.03, 1), (2, 0.6), (2.5, 0)], 2.5)
    return reverb(mix(blast, beam * 0.8, sub_drop(2.0, 90, 25) * 0.8), 0.9, 0.3)


@machine('boss/horizon_warden_laser_loop', level=-16)
def warden_laser(d, seed):
    sizzle = bandpass(white(d, seed), 2200, 1.2) * (0.8 + 0.2 * lfo(9, d))
    return sizzle * 0.6 + saw(150 + 8 * lfo(13, d), n=int(d * SR)) * 0.2 + crackle(d, 50, seed, 0.004) * 1.5


@recipe('boss/horizon_warden_sweep', level=BOSS)
def warden_sweep(d, seed):
    return mix(whoosh(0.9, 150, 3000, 1.5, seed, 0.7) * 1.1, fm(60, 0.5, 3, 0.9) * perc(0.9, 0.05, 0.4) * 0.4)


@recipe('boss/horizon_warden_grip', level=BOSS)
def warden_grip(d, seed):
    crunch = lowpass(crackle(1.2, 40, seed, 0.01), 1500) * 2
    return reverb(mix(fm(45, 0.5, 5, 1.2) * env([(0, 0), (0.2, 1), (1.2, 0)], 1.2) * 0.8, crunch * 0.5), 0.6, 0.25)


@recipe('boss/horizon_warden_shockwave', level=BIG)
def warden_shockwave(d, seed):
    return reverb(mix(boom(2.0, 38, seed, 0.6), whoosh(1.5, 3000, 200, 1.5, seed, 0.5) * 0.6), 0.9, 0.3)


@recipe('boss/horizon_warden_death', level=BIG)
def warden_death(d, seed):
    # 倒されたときの演出（5 秒）に合わせる: 0〜2.75 秒 外装が 0.45 秒ごとに爆ぜて剥がれ、火花が散る
    # → 2.75〜4.5 秒 胸の特異点がふくらんで光を吸い込む → 4.5 秒 一点へつぶれて閃光と衝撃波
    pops = [(mix(impact(0.6, 55 + 10 * (i % 3), seed + i, 0.6), _metal_hit(seed + 20 + i, 110 + 30 * (i % 4), 0.7, 0.8)), 0.05 + 0.45 * i)
            for i in range(7)]
    sparks = scatter(2.8, [lambda s: zap(0.1, 5000, 1200, s) * 0.4], 18, seed) * 0.6
    fall = voices(4.5, (110, 82.5, 55), 'u', seed, 0.1) * 0.04 * env([(0, 1), (4.5, 0.2)], 4.5)
    suck = mix(whoosh(1.75, 5000, 120, 2, seed + 1, 0.6)[::-1] * 1.0, throb(1.75, 4, 45, 0.9) * env([(0, 0), (1.75, 1)], 1.75) * 0.6)
    collapse = mix(boom(3.0, 26, seed + 2, 0.7) * 1.3, sub_drop(2.5, 90, 18) * 1.1, whoosh(1.8, 3000, 200, 1.5, seed + 3, 0.5) * 0.7)
    return reverb(mix(fall, sparks, *pops, (suck, 2.75), (collapse, 4.5)), 0.95, 0.35, 1800, 2.0)


@recipe('boss/horizon_warden_hurt', level=BOSS, variants=3)
def warden_hurt(d, seed):
    # 巨体の装甲が鈍く鳴り、胸の炉心が歪んだ低い咆哮を上げる
    r = rng(seed)
    clang = _metal_hit(seed, 60 + 25 * r.random(), 1.4, 1.0)
    growl = drive(roar(0.8, 40 + 10 * r.random(), seed, 0.7, (300, 600, 1500)), 2.5) * 0.7
    warp = sine(glide(160, 35, 0.6, 0.5)) * perc(0.6, 0.005, 0.3) * 0.5
    return reverb(mix(clang, (growl, 0.02), warp), 0.9, 0.35, 1800, 0.9)


@recipe('boss/horizon_warden_ambient', level=BOSS - 3, variants=3)
def warden_ambient(d, seed):
    f = 50 + 15 * rng(seed).random()
    return lowpass(saw(glide(f, f * 0.8, 3.0)) + 0.5 * saw(glide(f * 1.5, f * 1.2, 3.0)), 400) * env([(0, 0), (0.8, 1), (3, 0)], 3.0)


@recipe('boss/guardian_core_awaken', level=BIG)
def core_awaken(d, seed):
    spin = lowpass(saw(glide(20, 140, 4.5, 1.5)), glide(200, 2000, 4.5)) * env([(0, 0), (4.5, 1)], 4.5) * 0.6
    rings = pulses(4.5, 0.5, lambda s: clank(200 + s * 60, 0.4, int(s * 10)) * 0.2 * (s / 4.5))
    return reverb(mix(spin, rings, (impact(1.0, 50, seed, 0.5), 4.4)), 0.9, 0.3)


@recipe('boss/vault_unseal')
def vault_unseal(d, seed):
    return reverb(mix(buzz(110, 1.5, 2500) * env([(0, 1), (1.5, 0)], 1.5) * 0.4, shimmer(1.8, 10, 1200, 2, 0.6, seed) * 0.4,
                      (chime(660, 1.5, seed) * 0.4, 1.0)), 0.8, 0.35)


# =================================================================== ボス: エルゴ球の大蛇（鯨の歌のような声・渦・ジェット）

def _song(dur, f0, f1, seed, vowel='u'):
    """鯨の歌のような、長くすべる声。"""
    f = glide(f0, f1, dur, 0.8) * (1 + 0.01 * lfo(5, dur))
    src = saw(f) * 0.5 + sine(f) * 0.5
    fmt = {'u': (350, 700), 'o': (500, 850), 'a': (750, 1150)}[vowel]
    return (bandpass(src, fmt[0], 3) + bandpass(src, fmt[1], 4) * 0.5) * env([(0, 0), (dur * 0.2, 1), (dur * 0.8, 0.9), (dur, 0)], dur)


@recipe('boss/ergosphere_leviathan_emerge', level=BIG)
def lev_emerge(d, seed):
    # 渦が開く（1.5 秒）→ 小さな蛇を吐き出す → 渦が吸い込むように閉じる（2.1 秒で閉じ切る）
    vortex = mix(whoosh(1.5, 80, 900, 2, seed, 1.4) * 0.9, _song(1.6, 70, 52, seed, 'o') * 0.5)
    spit = mix(ring_burst(0.6, 220, seed) * 0.6, whoosh(0.5, 400, 3000, 2, seed + 1, 0.5) * 0.7)
    close = whoosh(0.6, 120, 1500, 2, seed + 2, 0.7)[::-1] * 0.8
    shut = mix(thump(40, 0.5, 0.1, seed) * 1.2, sub_drop(0.8, 70, 25) * 0.7)
    return reverb(mix(vortex, (spit, 1.45), (close, 1.5), (shut, 2.05)), 0.9, 0.3, 2000, 1.0)


@recipe('boss/ergosphere_leviathan_ambient', level=BOSS - 3, variants=3)
def lev_ambient(d, seed):
    r = rng(seed)
    a = _song(2.4, r.uniform(150, 220), r.uniform(90, 140), seed, 'u')
    return reverb(a, 0.95, 0.4, 2000, 1.2)


@recipe('boss/ergosphere_leviathan_hurt', level=BOSS, variants=3)
def lev_hurt(d, seed):
    # 怒った巨大な獣の唸り: 喉の奥の低いうなりに、引きつった高い叫びが重なり、鱗がきしむ
    r = rng(seed)
    f0 = 52 + 14 * r.random()
    growl = roar(0.9, f0, seed, 1.0, (380, 760, 2000), env([(0, 0.85), (0.15, 1.15), (0.9, 0.7)], 0.9))
    shriek = (bandpass(saw(glide(f0 * 9, f0 * 6, 0.7, 0.6)) + pink(0.7, seed) * 0.6, 1800, 3)
              * env([(0, 0), (0.05, 1), (0.7, 0)], 0.7) * 0.35)
    scales = lowpass(crackle(0.5, 60, seed, 0.01), 1500) * 1.5
    hit = mix(thump(40, 0.45, 0.3, seed) * 1.1, sub_drop(0.7, 80, 25) * 0.6)
    return reverb(mix(drive(growl, 2.2) * 0.9, shriek, scales, hit), 0.92, 0.35, 2000, 0.9)


@recipe('boss/ergosphere_leviathan_roar', level=BIG)
def lev_roar(d, seed):
    return reverb(roar(2.6, 80, seed, 0.7) + roar(2.6, 120, seed + 1, 0.4, (650, 1100, 2600)) * 0.5, 0.9, 0.3, 2500, 1.2)


@recipe('boss/ergosphere_leviathan_dive', level=BOSS)
def lev_dive(d, seed):
    return mix(whoosh(1.2, 300, 3000, 1.5, seed, 0.5), roar(1.0, 110, seed, 0.5) * 0.4)


@recipe('boss/ergosphere_leviathan_breath_charge', level=BOSS)
def lev_breath_charge(d, seed):
    inhale = whoosh(1.8, 3000, 300, 2, seed, 1.5) * 0.8
    return reverb(inhale + riser(1.8, 50, 400, seed, 0.2) * 0.5, 0.7, 0.25)


@recipe('boss/ergosphere_leviathan_breath_fire', level=BIG)
def lev_breath_fire(d, seed):
    beam = bandpass(white(2.2, seed), 1200, 1) * env([(0, 0), (0.05, 1), (1.8, 0.7), (2.2, 0)], 2.2)
    return reverb(mix(beam, roar(2.2, 75, seed, 0.6) * 0.7, boom(1.2, 45, seed, 0.3) * 0.5), 0.85, 0.3)


@recipe('boss/ergosphere_leviathan_shed', level=BOSS)
def lev_shed(d, seed):
    return mix(*[(clank(800 + 300 * i, 0.3, seed + i) * 0.35, 0.06 * i) for i in range(6)], whoosh(0.5, 2000, 800, 2, seed) * 0.3)


@recipe('boss/ergosphere_leviathan_death', level=BIG)
def lev_death(d, seed):
    sinking = _song(4.5, 160, 40, seed, 'o') * 1.2
    return reverb(mix(sinking, roar(2.0, 70, seed, 0.5) * 0.6, (sub_drop(3.0, 60, 18), 1.5)), 0.95, 0.4, 1800, 2.0)


@recipe('boss/ergosphere_leviathan_implode', level=BIG)
def lev_implode(d, seed):
    return mix(whoosh(1.0, 5000, 100, 2, seed, 0.4)[::-1], (boom(1.8, 26, seed, 0.4) * 1.1, 0.9))


@recipe('boss/ergosphere_leviathan_hatchling', variants=2)
def lev_hatchling(d, seed):
    r = rng(seed)
    chirps = mix(*[(_song(0.18, r.uniform(700, 1000), r.uniform(1100, 1500), seed + i, 'a') * 0.6, 0.15 * i) for i in range(3)])
    return chirps


@recipe('boss/ergosphere_leviathan_rumble', level=BOSS)
def lev_rumble(d, seed):
    return lowpass(brown(2.5, seed), 180) * env([(0, 0), (0.5, 1), (2.5, 0)], 2.5) + throb(2.5, 3, 35, 0.6) * 0.5


@recipe('boss/ergosphere_leviathan_swallow', level=BOSS)
def lev_swallow(d, seed):
    gulp = sine(glide(200, 60, 0.4)) * perc(0.4, 0.01, 0.2)
    return mix(clank(160, 0.4, seed) * 0.7, thump(70, 0.3, 0.6, seed), (gulp * 0.6, 0.2))


@recipe('boss/ergosphere_leviathan_whip', level=BOSS)
def lev_whip(d, seed):
    return mix(whoosh(0.5, 400, 5000, 2.5, seed, 1.8) * 0.9, (highpass(white(0.08, seed), 2500) * perc(0.08, 0.001, 0.02), 0.45))


@recipe('boss/ergosphere_leviathan_molt', level=BOSS)
def lev_molt(d, seed):
    return mix(impact(0.4, 90, seed) * 0.6, *[(clank(600 + 250 * i, 0.4, seed + i) * 0.3, 0.03 * i) for i in range(10)])


@recipe('boss/ergosphere_leviathan_coil')
def lev_coil(d, seed):
    slither = bandpass(pink(1.8, seed), 1800, 2) * (0.5 + 0.5 * lfo(6, 1.8)) * env([(0, 0), (0.3, 1), (1.8, 0)], 1.8)
    return slither * 0.7 + lowpass(brown(1.8, seed), 150) * 0.4


@recipe('boss/ergosphere_leviathan_ascend', level=BIG)
def lev_ascend(d, seed):
    return reverb(mix(whoosh(2.0, 150, 4000, 1.5, seed, 1.5), roar(2.0, 90, seed, 0.5, contour=glide(0.8, 1.6, 2.0)) * 0.6), 0.85, 0.3)


@recipe('boss/ergosphere_leviathan_jet_charge', level=BOSS)
def lev_jet_charge(d, seed):
    return reverb(riser(2.0, 80, 2000, seed, 0.3) * 0.7 + shimmer(2.0, 12, 1500, 3, 0.4, seed) * env([(0, 0), (2, 1)], 2.0) * 0.4, 0.7, 0.3)


@recipe('boss/ergosphere_leviathan_jet', level=BIG)
def lev_jet(d, seed):
    jet = bandpass(white(2.5, seed), glide(800, 2500, 2.5), 1) * env([(0, 0), (0.05, 1), (2.2, 0.8), (2.5, 0)], 2.5)
    return reverb(mix(jet, sub_drop(2.0, 100, 35) * 0.6, whine(glide(1200, 600, 2.5), 2.5) * 0.1), 0.8, 0.3)


@recipe('boss/ergosphere_leviathan_storm', level=BIG)
def lev_storm(d, seed):
    r = rng(seed)
    falls = mix(*[(mix(whoosh(0.5, 3000, 300, 2, seed + i, 0.5) * 0.5, (impact(0.6, 50, seed + i) * 0.6, 0.45)), r.uniform(0, 2.5)) for i in range(6)])
    return reverb(falls, 0.9, 0.3)


# =================================================================== ボス: 最後の記録者（聖歌・光輪・鐘）

@recipe('boss/last_archivist_emerge', level=BIG)
def arch_emerge(d, seed):
    choir = voices(5.0, (220, 277, 330, 440), 'a', seed) * 0.03 * env([(0, 0), (3.5, 1), (5, 0.6)], 5.0)
    bells = mix(*[(chime(660 * 1.5 ** (i % 3), 2.0, seed + i) * 0.25, 0.5 + 0.6 * i) for i in range(6)])
    return reverb(mix(choir, bells), 0.95, 0.4, 3000, 2.0)


@recipe('boss/last_archivist_ambient', level=BOSS - 4, variants=3)
def arch_ambient(d, seed):
    r = rng(seed)
    root = r.choice([196, 220, 247])
    return reverb(voices(2.8, (root, root * 1.5), 'u', seed, 0.25) * 0.05 * env([(0, 0), (1, 1), (2.8, 0)], 2.8), 0.95, 0.5, 2500, 1.0)


@recipe('boss/last_archivist_hurt', level=BOSS, variants=3)
def arch_hurt(d, seed):
    # 不協和の合唱がひきつって叫び、光の結晶がひび割れる。最後に低い響きが残る
    r = rng(seed)
    f = 220 + 40 * r.random()
    cry = (voices(0.8, (f, f * 1.06, f * 1.41, f * 2.12), 'a', seed, 0.2, 0.012) * 0.04
           * env([(0, 0), (0.03, 1), (0.25, 0.7), (0.8, 0)], 0.8))
    crack = mix(glass(0.5, seed, 10) * 0.5, zap(0.12, 6000, 900, seed) * 0.3)
    swell = whoosh(0.35, 3000, 300, 2, seed, 0.6)[::-1] * 0.5
    return reverb(mix(swell, (cry, 0.3), (crack, 0.3), (sub_drop(0.9, 70, 25) * 0.7, 0.3)), 0.95, 0.4, 4000, 1.0)


@recipe('boss/last_archivist_phase', level=BIG)
def arch_phase(d, seed):
    chord1 = voices(1.2, (220, 262, 330), 'a', seed) * 0.04
    chord2 = voices(2.0, (233, 294, 349, 466), 'a', seed + 1) * 0.05
    return reverb(mix(chord1, (ring_burst(1.0, 400, seed), 1.0), (chord2, 1.05)), 0.95, 0.4, 3000, 1.5)


@recipe('boss/last_archivist_judgment_aim', level=BOSS)
def arch_judgment_aim(d, seed):
    e = env([(0, 0), (1.5, 0.6)], 1.5)
    choir = voices(1.5, (440, 554, 659), 'a', seed) * 0.03 * e
    return rich(mix(sine(glide(440, 1760, 1.5)) * e * 0.6, chime(1760, 1.5, seed) * e, choir, shimmer(1.5, 12, 1500, 2, 0.5, seed) * e * 0.3), seed, 0.1, 0.5)


@recipe('boss/last_archivist_judgment_fire', level=BIG)
def arch_judgment_fire(d, seed):
    hit = voices(1.5, (330, 415, 494, 659), 'a', seed) * 0.05 * perc(1.5, 0.01, 0.8, 2)
    return reverb(mix(zap(0.6, 6000, 800, seed) * 0.6, hit, whoosh(1.0, 6000, 800, 2, seed, 0.5) * 0.5), 0.9, 0.35)


@recipe('boss/last_archivist_verdict', level=BOSS)
def arch_verdict(d, seed):
    circle = mix(*[(chime(523 * 2 ** (k / 12), 1.5, seed + i) * 0.25, 0.1 * i) for i, k in enumerate((0, 7, 12, 19, 24, 19, 12, 7))])
    return reverb(circle, 0.85, 0.4)


@recipe('boss/last_archivist_collapse', level=BOSS)
def arch_collapse(d, seed):
    return mix(sine(glide(1500, 200, 0.7)) * perc(0.7, 0.01, 0.6, 2) * 0.4, (sub_drop(0.8, 140, 30) * 0.9, 0.6), (impact(0.5, 50, seed) * 0.5, 0.65))


@recipe('boss/last_archivist_recall', level=BOSS)
def arch_recall(d, seed):
    r = rng(seed)
    syllables = mix(*[(bandpass(saw(r.uniform(180, 240), 0.14) + pink(0.14, seed + i) * 0.3,
                                  r.choice([700, 1100, 1800, 2400]), 4) * perc(0.14, 0.01, 0.1, 2) * 0.6, 0.13 * i) for i in range(16)])
    return reverb(syllables, 0.9, 0.45, 3000, 1.0)


@recipe('boss/last_archivist_nova_charge', level=BOSS)
def arch_nova_charge(d, seed):
    return reverb(mix(whoosh(2.0, 6000, 400, 2, seed, 1.5) * 0.7, voices(2.0, (220, 330, 440), 'a', seed) * 0.03 * env([(0, 0), (2, 1)], 2.0)), 0.8, 0.3)


@recipe('boss/last_archivist_nova', level=BIG)
def arch_nova(d, seed):
    choir = voices(2.5, (262, 330, 392, 523), 'a', seed) * 0.05 * perc(2.5, 0.01, 1.5, 2)
    return reverb(mix(boom(2.0, 45, seed, 0.8), ring_burst(1.5, 500, seed) * 0.8, choir), 0.95, 0.35, 3500, 1.5)


@recipe('boss/last_archivist_death', level=BIG)
def arch_death(d, seed):
    falling = voices(4.0, (440, 330, 262), 'u', seed) * 0.04 * env([(0, 1), (4, 0)], 4.0)
    return reverb(mix(glass(1.5, seed, 50), falling), 0.95, 0.4, 3000, 2.0)


@recipe('boss/last_archivist_death_flash', level=BIG)
def arch_death_flash(d, seed):
    e = env([(0, 0), (0.05, 1), (3, 0)], 3.0)
    light = voices(3.0, (440, 659, 880, 1319), 'a', seed) * 0.04 * e
    return rich(mix(sine(1760, 3.0) * e * 0.3, chime(880, 3.0, seed) * 0.6, light, whoosh(3.0, 6000, 800, 1.5, seed, 0.4) * 0.3,
                    shimmer(3.0, 15, 2000, 2, 1.0, seed) * e * 0.3), seed, 0.1, 0.5)


# =================================================================== 創世炉（宇宙を生む炉）

@recipe('genesis/form', level=BOSS)
def genesis_form(d, seed):
    clunks = mix(*[(clank(160 + 50 * i, 0.5, seed + i) * 0.4, 0.35 * i) for i in range(5)])
    chord = voices(2.5, (131, 196, 262), 'o', seed) * 0.05 * env([(0, 0), (2.5, 1)], 2.5)
    return reverb(mix(clunks, (chord, 1.2), (chime(523, 2.0, seed) * 0.4, 3.0)), 0.9, 0.35, 2500, 1.5)


@recipe('genesis/ambient', level=-22, variants=3)
def genesis_ambient(d, seed):
    r = rng(seed)
    f = r.choice([55, 65.4, 73.4])
    pad = voices(4.0, (f * 2, f * 3), 'o', seed, 0.1) * 0.04 * env([(0, 0), (1.5, 1), (4, 0)], 4.0)
    return reverb(throb(4.0, 0.5, f, 0.6) * 0.8 + pad + shimmer(4.0, 1, 800, 3, 1.5, seed) * 0.15, 0.95, 0.4, 2000, 1.0)


@recipe('genesis/seed', level=BOSS)
def genesis_seed(d, seed):
    return reverb(mix(chime(330, 2.0, seed) * 0.5, sine(glide(600, 60, 1.5)) * env([(0, 0), (0.1, 0.6), (1.5, 0)], 1.5)), 0.85, 0.4)


@recipe('genesis/ignite', level=BOSS)
def genesis_ignite(d, seed):
    fire = lowpass(brown(2.5, seed), glide(300, 3000, 2.5, 0.5)) * env([(0, 0), (0.2, 1), (2.5, 0.4)], 2.5)
    return reverb(mix(zap(0.3, 4000, 600, seed) * 0.6, (fire, 0.1), (whoosh(1.0, 300, 4000, 1.5, seed, 0.6) * 0.5, 0.1)), 0.8, 0.3)


@recipe('genesis/surge', level=BOSS)
def genesis_surge(d, seed):
    return reverb(riser(2.5, 40, 300, seed, 0.4) * env([(0, 0), (2, 1), (2.5, 0)], 2.5) + throb(2.5, 2, 45, 0.5) * 0.6, 0.85, 0.3)


@recipe('genesis/alarm', level=BOSS)
def genesis_alarm(d, seed):
    return reverb(alarm(2.0, 740, 554, 2) * env([(0, 0), (0.05, 1), (1.9, 1), (2, 0)], 2.0) * 0.6 + throb(2.0, 4, 50, 0.8) * 0.4, 0.6, 0.25)


@recipe('genesis/collapse', level=BIG)
def genesis_collapse(d, seed):
    crumble = lowpass(brown(3.0, seed), glide(2000, 100, 3.0)) * env([(0, 0), (0.3, 1), (3, 0)], 3.0)
    return reverb(mix(crumble, sub_drop(3.0, 80, 22) * 0.8, crackle(3.0, 20, seed, 0.01) * 0.8), 0.9, 0.3)


@recipe('genesis/lever')
def genesis_lever(d, seed):
    surge = pad(0.8, (196, 294), 1200, 0.3, seed) * env([(0, 0), (0.1, 1), (0.8, 0)], 0.8) * 0.4
    return rich(mix(clank(350, 0.3, seed) * 0.6, (thump(90, 0.2, 0.4, seed) * 0.6, 0.05), (beep(660, 0.1) * 0.2, 0.12), (surge, 0.1)), seed, 0.08, 0.35)


@recipe('genesis/birth_collapse', level=BIG)
def genesis_birth_collapse(d, seed):
    fall = whoosh(2.5, 6000, 80, 2, seed, 0.3)[::-1] * 0.9
    return mix(fall, voices(2.5, (523, 392, 262), 'a', seed) * 0.03 * env([(0, 0), (2.4, 1), (2.5, 0)], 2.5), (sub_drop(1.0, 200, 30), 2.3))


@recipe('genesis/big_bang', level=BIG)
def genesis_big_bang(d, seed):
    blast = boom(5.0, 30, seed, 1.0) * 1.2
    light = voices(5.0, (262, 330, 392, 523, 659), 'a', seed) * 0.05 * env([(0, 0), (0.1, 1), (5, 0)], 5.0)
    sparkle = shimmer(5.0, 25, 1500, 4, 1.0, seed) * env([(0, 1), (5, 0)], 5.0) * 0.4
    return reverb(mix(blast, light, sparkle, whoosh(3.0, 200, 8000, 1.2, seed, 0.3) * 0.6), 0.95, 0.35, 4000, 2.0)


@recipe('genesis/sky', level=BOSS)
def genesis_sky(d, seed):
    pad = voices(5.0, (262, 392, 523, 784), 'o', seed, 0.1) * 0.04 * env([(0, 0), (2, 1), (5, 0)], 5.0)
    return reverb(mix(pad, shimmer(5.0, 8, 1500, 3, 1.5, seed) * 0.35, whoosh(5.0, 200, 3000, 1.2, seed, 1.0) * 0.2), 0.95, 0.4, 3500, 1.5)


@recipe('genesis/synth', variants=3)
def genesis_synth(d, seed):
    r = rng(seed)
    f = r.choice([440, 523, 587, 659])
    return reverb(mix(whoosh(0.5, 3000, 600, 2, seed, 0.6)[::-1] * 0.4, (chime(f, 1.2, seed) * 0.5, 0.45), (chime(f * 1.5, 1.0, seed + 1) * 0.3, 0.5)), 0.7, 0.35)


# =================================================================== アンドロイド（バニラの音の代わり。かわいく、機械らしく）

@recipe('android/power_down')
def android_power_down(d, seed):
    sigh = (sine(glide(1200, 180, 0.7, 0.7)) + 0.3 * sine(glide(1800, 270, 0.7, 0.7))) * env([(0, 0), (0.03, 0.5), (0.7, 0)], 0.7)
    whir = servo(0.7, 400, 120, seed) * env([(0, 0.5), (0.7, 0)], 0.7) * 0.3
    return rich(mix(sigh, whir, lowpass(saw(glide(300, 60, 0.7)), 800) * env([(0, 0.3), (0.7, 0)], 0.7), (thump(100, 0.15, 0.3, seed) * 0.4, 0.66)), seed, 0.08, 0.25)


@recipe('android/charge_start')
def android_charge_start(d, seed):
    rise = riser(0.6, 200, 800, seed, 0.2) * 0.3
    return rich(mix(beep(880, 0.1) * 0.5, (beep(1175, 0.14) * 0.5, 0.1), (hum(120, 0.6, seed=seed) * env([(0, 0), (0.2, 0.3), (0.6, 0)], 0.6), 0.15),
                    (rise, 0.1), (shimmer(0.6, 10, 2000, 2, 0.3, seed) * 0.2, 0.25)), seed, 0.08, 0.25)


@recipe('android/charged')
def android_charged(d, seed):
    bells = mix((chime(1047, 0.6, 1) * 0.4, 0), (chime(1319, 0.6, 2) * 0.4, 0.09), (chime(1568, 0.9, 3) * 0.5, 0.18))
    chord = pad(1.0, (523, 659, 784), 2500, 0.3, seed) * env([(0, 0), (0.2, 1), (1.0, 0)], 1.0) * 0.35
    return rich(mix(bells, (chord, 0.15), (shimmer(0.8, 15, 2500, 2, 0.4, seed) * 0.25, 0.2)), seed, 0.08, 0.3)


@recipe('android/gunner_shot')
def android_gunner_shot(d, seed):
    pew = (sine(glide(2600, 500, 0.12, 0.6)) + 0.4 * square(glide(1300, 250, 0.12, 0.6))) * perc(0.12, 0.001, 0.06) * 0.5
    tail = highpass(white(0.25, seed), 2500) * perc(0.25, 0.002, 0.1) * 0.25
    return rich(mix(pew, zap(0.1, 5000, 1500, seed) * 0.3, thump(160, 0.08, 0.3, seed) * 0.4, (tick(3500, 0.02, seed) * 0.4, 0.0), tail), seed, 0.05, 0.25, 2)


def _metal_hit(seed, base=140, weight=1.0, length=0.7):
    """重い金属の塊どうしがぶつかる「ガン」: 鋭い衝撃で、厚い鉄の低い固有振動をいくつも鳴らし、床に伝わる低い音を足す。"""
    r = rng(seed)
    t = t_axis(length)
    strike = white(length, seed) * np.exp(-t / 0.002)                              # ぶつかった瞬間の衝撃
    modes = sum(resonator(strike, base * k, length * dk) * g
                for k, dk, g in ((1, 0.55, 1.0), (1.59, 0.4, 0.8), (2.14, 0.3, 0.6), (2.95, 0.22, 0.45), (4.3, 0.12, 0.3), (6.1, 0.07, 0.2)))
    return mix(modes * 6 * weight, thump(55 + 10 * r.random(), 0.3, 0.6, seed) * 0.9 * weight, lowpass(strike, 4000) * 0.4 * weight)


def _gachakon(seed, weight=1.0):
    """重い金属がぶつかってはまる「ガ・ガン」: 一度軽く当たり、すぐに重くぶつかって止まる。"""
    r = rng(seed)
    return mix(_metal_hit(seed, 210 + 30 * r.random(), 0.45 * weight, 0.35), (_metal_hit(seed + 1, 130 + 20 * r.random(), weight), 0.05))


@recipe('android/railgun_assemble', level=-19)
def android_railgun_assemble(d, seed):
    # 重い部品が次々とぶつかってはまる: 間隔はばらばら（0.07〜0.16 秒）で、前の音が鳴りやまないうちに次が重なる。
    # 組み上がりの終わり（0.75 秒ほど）で、ひときわ重く固まる
    r = rng(seed)
    release = mix(clank(380, 0.3, seed) * 0.3, lowpass(white(0.15, seed), 2500) * perc(0.15, 0.003, 0.05) * 0.2)
    times, s_ = [], 0.04
    while s_ < 0.68:
        times.append(s_)
        s_ += r.uniform(0.07, 0.16)
    hits = mix(*[(_gachakon(seed + 10 * i, r.uniform(0.55, 0.95)) if r.random() < 0.75 else _metal_hit(seed + 10 * i, r.uniform(200, 260), 0.4, 0.3), st)
                 for i, st in enumerate(times)])
    scrape = bandpass(white(0.7, seed), 600 + 200 * lfo(5, 0.7), 3) * env([(0, 0), (0.1, 0.15), (0.6, 0.1), (0.7, 0)], 0.7)
    final = _gachakon(seed + 99, 1.2)
    power = sine(glide(150, 400, 0.35)) * env([(0, 0), (0.1, 0.2), (0.35, 0)], 0.35)
    return reverb(mix(release, (scrape, 0.03), hits, (final, 0.74), (power, 0.84)), 0.6, 0.25, 3000, 0.6)


@recipe('android/railgun_charge', level=BOSS)
def android_railgun_charge(d, seed):
    # 1.3 秒（ためる 26 tick）に合わせる: コイルが 0.3・0.6・0.95 秒で灯り、0.85 秒で狙いが固まり、最後の一瞬で息をのむ
    D = 1.3
    t = t_axis(D)
    grow = np.clip(t / 1.2, 0, 1) ** 1.5
    sub = sine(glide(35, 70, D, 1.5)) * grow * 0.8
    steps = np.select([t < 0.3, t < 0.6, t < 0.95], [1.0, 1.26, 1.5], 2.0)
    coil = chorus(sine(700 * steps * (1 + 0.15 * t)) * 0.2 + sine(1400 * steps * (1 + 0.15 * t)) * 0.08, 2, 0.002, 6, seed) * grow
    chord = pad(D, (110, 165, 220, 330), 300, 0.0, seed)
    chord = lowpass(chord, 300 + 4000 * grow) * grow * 0.5
    bells = mix(*[(chime(880 * 1.26 ** i, 0.6, seed + i) * 0.4, st) for i, st in enumerate((0.3, 0.6, 0.95))])
    lock = beep(1760, 0.12, 'square') * 0.25 + beep(2637, 0.12) * 0.2
    # 周りのエネルギーが吸い寄せられる: 響きを逆さにした寄せ波、時間差で流れ込む風、密に高くなる光の粒、低い吸い込み
    bloom = reverb(shimmer(0.4, 30, 1200, 3, 0.4, seed), 0.95, 0.9, 5000, 1.0)[::-1]
    gather = fit(bloom[-int(D * SR):], D) * np.clip(t / D, 0, 1) * 0.7      # 寄せ波の山（逆さの響きの終わり）を、ためる終わりに合わせる
    streams = mix(*[(whoosh(0.9 - 0.15 * k, 6000 - 800 * k, 300 + 150 * k, 2.5, seed + k, 0.6)[::-1] * (0.35 + 0.1 * k), 0.15 + 0.12 * k)
                    for k in range(4)])
    grains = shimmer(D, 40, 1500, 3, 0.15, seed + 9) * grow ** 2 * 0.35       # 吸い込まれていく光（なめらかなきらめき）
    suck = lowpass(brown(D, seed + 11), glide(80, 1500, D, 1.8)) * grow * 0.6
    body = mix(sub, coil, chord * 0.8, bells, gather, streams, grains, suck, (lock, 0.85))
    body *= np.concatenate([np.ones(int(1.18 * SR)), np.linspace(1, 0.3, len(body) - int(1.18 * SR))])   # 撃つ直前に、ぐっと息をのむ
    inhale = whoosh(0.35, 5000, 400, 2, seed, 0.5)[::-1] * 0.5
    return reverb(mix(body, (inhale, 0.95)), 0.7, 0.25, 4000, 0.4)


@recipe('android/railgun_fire', level=BIG)
def android_railgun_fire(d, seed):
    crack = mix(*[(zap(0.18, 9000 - 1500 * i, 500, seed + i) * (0.9 - 0.15 * i), 0.004 * i) for i in range(4)],
                highpass(white(0.12, seed), 2500) * perc(0.12, 0.0005, 0.02) * 1.2)
    shock = boom(2.2, 45, seed, 1.0) * 1.1
    sub = sub_drop(1.8, 110, 22) * 1.0
    rails = mix(clank(330, 1.4, seed) * 0.35, clank(495, 1.2, seed + 1) * 0.25)
    thunder = lowpass(brown(3.5, seed + 2), glide(1800, 120, 3.5, 0.6)) * env([(0, 0), (0.08, 1), (0.8, 0.6), (3.5, 0)], 3.5) * 0.8
    sweep = whoosh(1.0, 8000, 300, 1.5, seed, 0.4) * 0.6
    return reverb(mix(crack, shock, sub, rails, sweep, (thunder, 0.05)), 0.95, 0.3, 3000, 1.5)


# ------------------------------------------------------------------- 刀型（ルージュ）
# ざらつかないように: 雑音は白色雑音やパチパチ（crackle）を使わず、なめらかなピンク雑音を帯域で絞って使う。
# 風切りの高さは 5 kHz ほどまでに抑え、仕上げに _smooth で高い所を丸める（小さく圧縮した音のファイルで、
# 高い雑音がジャリジャリに崩れないように）。


def _smooth(x, cutoff=6500):
    """仕上げ: 高い所をなだらかに落とし、頭と終わりを短くフェードして、プツッという音を消す。"""
    return fade(lowpass(np.asarray(x, dtype=float), cutoff, 4), 0.003, 0.04)


def _soft_noise(dur, seed):
    return lowpass(pink(dur, seed), 7000, 2)


def _blade_ring(seed, f=2400, length=0.9):
    """刀身が鳴る: 薄い鋼の固有振動を、なめらかな正弦波で重ねて細く長く残す（わずかにずらした音でうなりをつける）。"""
    t = t_axis(length)
    out = np.zeros_like(t)
    for k, dk, g in ((1, 0.9, 1.0), (1.006, 0.85, 0.5), (1.47, 0.55, 0.5), (2.09, 0.4, 0.3), (2.76, 0.25, 0.15)):
        out += np.sin(2 * np.pi * f * k * t + seed * k) * np.exp(-t / (length * dk / 4)) * g
    attack = np.clip(t / 0.002, 0, 1)
    return out * attack * 0.5


def _scrape(dur, f0, f1, seed):
    """鞘走り: 鋼が鯉口をこすって滑る、細くなめらかな音（高さがすべる）。"""
    slide = bandpass(_soft_noise(dur, seed), glide(f0, f1, dur, 1.4), 3)
    hiss = sine(glide(f0 * 0.8, f1 * 0.8, dur, 1.4)) * 0.05
    return (slide + hiss) * env([(0, 0), (dur * 0.2, 0.5), (dur * 0.85, 1), (dur, 0)], dur)


def _tsuba(seed):
    """鍔が鯉口に当たる「チン」: 小さく硬い打音（短く丸めた金属の響き）と、澄んだ響き。"""
    knock = clank(1900, 0.12, seed) * 0.12
    return mix(lowpass(knock, 5000), _blade_ring(seed + 1, 3100, 0.5) * 0.6)


def _slice(seed, f=1.0):
    """刃が空気を裂く「ヒュッ」: 上がって下がる細い風切り（ピンク雑音の帯をすべらせる）。"""
    d = 0.22
    t = t_axis(d)
    center = np.where(t < 0.08, 1200 + (4200 - 1200) * (t / 0.08) ** 0.7, 4200 * (2200 / 4200) ** ((t - 0.08) / (d - 0.08))) * f
    cut = bandpass(_soft_noise(d, seed), center, 2.5) * env([(0, 0), (0.07, 1), (0.1, 0.8), (d, 0)], d)
    body = bandpass(_soft_noise(d, seed + 1), 900 * f, 1.2) * env([(0, 0), (0.06, 0.5), (d, 0)], d) * 0.5
    return cut + body


@recipe('android/katana_draw', level=-18)
def android_katana_draw(d, seed):
    # 抜刀（10 tick）: 腰の鞘から 0.25 秒すべらせ、抜けきった瞬間に刀身が澄んで鳴る
    slide = _scrape(0.26, 1400, 4200, seed + 1)
    ring = _blade_ring(seed + 2, 2300, 1.0) * 0.5
    swish = _slice(seed + 3, 0.9) * 0.4
    return _smooth(reverb(mix(slide, (ring, 0.24), (swish, 0.22)), 0.4, 0.2, 5000, 0.6))


@recipe('android/katana_sheathe', level=-19)
def android_katana_sheathe(d, seed):
    # 納刀（12 tick）: 刀身を鞘へゆっくりすべらせ、0.4 秒（SHEATHE_SEAT）で鍔が鳴る
    slide = _scrape(0.38, 3800, 1400, seed) * 0.7
    return _smooth(reverb(mix((slide, 0.02), (_tsuba(seed + 3), 0.4)), 0.35, 0.2, 5000, 0.5))


@recipe('android/katana_swing', level=-19, variants=3)
def android_katana_swing(d, seed):
    r = rng(seed)
    f = 0.9 + 0.2 * r.random()
    return _smooth(mix(_slice(seed, f), (_blade_ring(seed + 5, 2600 * f, 0.35) * 0.06, 0.08)), 6000)


@recipe('android/katana_step', level=-18)
def android_katana_step(d, seed):
    # 踏み込み斬り: 低く床を蹴って飛び込み、0.2 秒（4 tick）で横一文字に振り抜く
    kick = lowpass(thump(70, 0.15, 0.0, seed), 2000) * 0.7
    rush = bandpass(_soft_noise(0.22, seed + 1), glide(300, 1800, 0.22), 1.2) * env([(0, 0), (0.1, 1), (0.22, 0)], 0.22) * 0.8
    return _smooth(mix(kick, rush, (_slice(seed + 2, 0.85) * 1.1, 0.18), (_blade_ring(seed + 3, 2500, 0.4) * 0.08, 0.25)), 6000)


@recipe('android/katana_iai_charge', level=BOSS)
def android_katana_iai_charge(d, seed):
    # 紅一閃の構え（34 tick = 1.7 秒）: 鼓動がしだいに速まり、刀が細く鳴りはじめて、低いうなりが満ちていく。
    # 向きを固める 1.3 秒（26 tick）で、すべてがすっと引いて、高い一音だけが残る（息をのむ間）
    D = 1.7
    t = t_axis(D)
    grow = np.clip(t / 1.3, 0, 1) ** 1.4
    times, s_, gap = [], 0.08, 0.5
    while s_ < 1.28:
        times.append(s_)
        s_ += gap
        gap = max(0.2, gap * 0.78)
    beats = mix(*[(mix(thump(50, 0.22, 0.0, seed + i), (thump(44, 0.2, 0.0, seed + 50 + i) * 0.7, 0.13)) * (0.55 + 0.45 * i / len(times)), st)
                  for i, st in enumerate(times)])
    bow = chorus(sine(1320 * (1 + 0.004 * lfo(5, D))) * 0.12 + sine(1985, D) * 0.05 + sine(2645, D) * 0.025, 3, 0.003, 4, seed) * grow
    drone = (sine(55 * (1 + 0.003 * lfo(0.7, D))) + 0.4 * sine(110, D) + 0.15 * sine(165, D)) * grow * 0.3
    pull = fit(bandpass(_soft_noise(1.3, seed + 8), glide(3000, 400, 1.3), 1.5)[::-1], D) * np.clip(t / 1.3, 0, 1) * 0.4
    hush = np.where(t < 1.3, 1.0, np.exp(-(t - 1.3) / 0.05))
    body = mix(fit(beats, D), bow, drone, pull) * hush
    return _smooth(reverb(mix(body, (_blade_ring(seed + 9, 3300, 0.6) * 0.5, 1.3)), 0.6, 0.25, 4500, 0.6))


@recipe('android/katana_iai_flash', level=BIG)
def android_katana_iai_flash(d, seed):
    # 駆け抜け: 二本の刀が交わるように二度、空気を裂き（0.035 秒ずらす）、体が風を引きちぎって抜け、刀身が長く鳴る
    rush = bandpass(_soft_noise(0.3, seed), glide(3500, 300, 0.3), 1.5) * env([(0, 0), (0.04, 1), (0.3, 0)], 0.3) * 0.8
    cuts = mix(_slice(seed + 1, 1.1) * 1.1, (_slice(seed + 2, 0.95) * 1.0, 0.035))
    ring = mix(_blade_ring(seed + 4, 2600, 1.6) * 0.4, (_blade_ring(seed + 5, 2950, 1.4) * 0.3, 0.035))
    sub = sub_drop(0.6, 90, 35) * 0.5
    return _smooth(reverb(mix(rush, (cuts, 0.02), (ring, 0.06), sub), 0.7, 0.3, 4500, 1.0))


@recipe('android/katana_iai_release', level=BIG)
def android_katana_iai_release(d, seed):
    # 抜いた紅刀の刃鳴りに続いて斬撃と衝撃が走る。鍔鳴りは実際の納刀時に katana_sheathe で鳴らす。
    r = rng(seed)
    ring = _blade_ring(seed, 2550, 0.45) * 0.25
    slices = mix(*[(_slice(seed + 10 + i, 1.1 - 0.06 * i) * (1 - 0.1 * i), 0.07 + 0.03 * i + 0.012 * r.random()) for i in range(5)])
    shock = lowpass(boom(1.6, 42, seed + 1, 0.2), 1500) * 0.9
    glow = chorus(sine(660, 1.2) * 0.1 + sine(990, 1.2) * 0.05, 3, 0.003, 3, seed) * perc(1.2, 0.05, 0.9)
    return _smooth(reverb(mix(ring, slices, (shock, 0.08), (glow, 0.1)), 0.85, 0.3, 4000, 1.4))


# ------------------------------------------------------------------- 放電型（エクレール）
# 電気の音: はじける鋭い頭（zap）と、帯域を絞ったジリジリ（arc）、コイルの唸り。仕上げは _smooth で高い所を丸める。


def _crack(seed, f0=7000, length=0.16, weight=1.0):
    """放電のはじける「バチッ」: 下がる鋭い音を少しずつずらして重ね、短い衝撃を足す。"""
    return mix(*[(zap(length, f0 - 900 * i, 400, seed + i) * (0.8 - 0.15 * i) * weight, 0.003 * i) for i in range(3)],
               thump(180, 0.06, 0.5, seed) * 0.35 * weight)


@recipe('android/spark_arc')
def android_spark_arc(d, seed):
    # 指先から放つ鋭い放電と、跳び移るたびの小さなはじけ（3回）、残るジリジリ
    jumps = mix(*[(_crack(seed + 10 * i, 6000 - 600 * i, 0.12, 0.7 - 0.15 * i), 0.07 * i) for i in range(3)])
    buzz_ = arc(0.4, seed, 90) * env([(0, 0), (0.02, 1), (0.4, 0)], 0.4) * 0.35
    return _smooth(reverb(mix(_crack(seed, 7500, 0.18), (jumps, 0.06), (buzz_, 0.02)), 0.4, 0.2, 5000, 0.4), 8000)


@recipe('android/spark_palm')
def android_spark_palm(d, seed):
    # 掌が当たる重い衝撃と、はじける放電
    hit = mix(thump(90, 0.2, 0.6, seed) * 0.9, lowpass(pink(0.12, seed), 2500) * perc(0.12, 0.001, 0.04) * 0.5)
    return _smooth(reverb(mix(hit, (_crack(seed + 1, 6500, 0.2, 1.1), 0.01)), 0.4, 0.2, 4500, 0.4), 8000)


@recipe('android/spark_field')
def android_spark_field(d, seed):
    # 掌を床に当てて広がる電場: 低い唸りが立ち上がり、まわりでパチパチが散らばる
    D = 1.2
    hum_ = hum(100, D, (1, 2, 3), (1, 0.5, 0.3), 0.01, seed) * env([(0, 0), (0.08, 1), (0.6, 0.6), (D, 0)], D) * 0.5
    spread = arc(D, seed, 60) * env([(0, 0), (0.1, 1), (D, 0)], D) * 0.35
    return _smooth(reverb(mix(_crack(seed, 5000, 0.2, 0.8), (hum_, 0.02), (spread, 0.05)), 0.6, 0.3, 4000, 0.6), 7500)


@recipe('android/spark_tenrai_charge', level=BOSS)
def android_spark_tenrai_charge(d, seed):
    # 1.8 秒（溜め 36 tick）: 唸りが上がりながら電荷が集まり、ジリジリが密になって、最後に一瞬静まる
    D = 1.8
    t = t_axis(D)
    grow = np.clip(t / 1.7, 0, 1) ** 1.4
    rise = riser(D, 70, 700, seed, 0.25) * 0.6
    coil = chorus(sine(glide(220, 660, D, 1.3)) * 0.25 + saw(glide(110, 330, D, 1.3)) * 0.08, 3, 0.003, 5, seed) * grow
    sizzle = arc(D, seed, 40 + 0) * grow * 0.45
    snaps = mix(*[(_crack(seed + 20 + i, 5000 + 300 * i, 0.08, 0.3 + 0.1 * i), 0.4 + 0.25 * i) for i in range(5)])
    body = mix(rise, coil, sizzle, snaps)
    body *= np.concatenate([np.ones(int(1.65 * SR)), np.linspace(1, 0.35, len(body) - int(1.65 * SR))])
    return _smooth(reverb(body, 0.6, 0.25, 4500, 0.5), 7500)


@recipe('android/spark_tenrai_strike', level=BIG)
def android_spark_tenrai_strike(d, seed):
    # 天雷: 裂けるような鋭い落雷が何本も重なり、少し遅れて遠くまで転がる雷鳴
    crack = mix(*[(_crack(seed + i, 9000 - 700 * i, 0.22, 1.0 - 0.1 * i), 0.006 * i) for i in range(5)],
                highpass(white(0.1, seed), 2500) * perc(0.1, 0.0005, 0.02) * 1.0)
    shock = boom(2.0, 42, seed, 0.8) * 1.0
    thunder = lowpass(brown(3.8, seed + 2), glide(2000, 110, 3.8, 0.6)) * env([(0, 0), (0.1, 1), (0.9, 0.65), (3.8, 0)], 3.8) * 0.9
    rumble = sub_drop(2.0, 90, 25) * 0.6
    return reverb(mix(crack, shock, rumble, (thunder, 0.12)), 0.95, 0.3, 3000, 1.6)


@recipe('android/spark_supply', level=-24)
def android_spark_supply(d, seed):
    # 仲間へ給電する、細く静かなジリッ
    return _smooth(mix(arc(0.25, seed, 50) * env([(0, 0), (0.03, 1), (0.25, 0)], 0.25) * 0.5,
                       sine(glide(900, 1400, 0.2)) * perc(0.2, 0.01, 0.1) * 0.15), 7000)


@recipe('android/spark_link')
def android_spark_link(d, seed):
    # 仲間に電力を注ぎ足す: つながる「バチッ」と、上がっていく唸り
    D = 0.8
    hum_ = sine(glide(300, 900, D, 1.2)) * env([(0, 0), (0.05, 0.6), (D, 0)], D) * 0.3
    return _smooth(reverb(mix(_crack(seed, 6000, 0.14, 0.8), (hum_, 0.02), (arc(D, seed, 40) * perc(D, 0.02, 0.4) * 0.3, 0.03)),
                          0.5, 0.2, 4500, 0.4), 7500)


@recipe('android/spark_play', level=-26)
def android_spark_play(d, seed):
    # 指先ではじける小さな火花
    return _smooth(mix(_crack(seed, 5500, 0.06, 0.5), (_crack(seed + 1, 6200, 0.05, 0.35), 0.11)), 8000)


@recipe('ergosphere_leviathan/memory_discharge', level=BOSS)
def leviathan_memory_discharge(d, seed):
    # 大蛇の残骸から放電が走り、結晶が残る: いくつもの放電と、澄んだ鈴の音
    jumps = mix(*[(_crack(seed + 5 * i, 7000 - 500 * i, 0.16, 0.9 - 0.1 * i), 0.09 * i) for i in range(5)])
    bell = mix((chime(1175, 1.2, seed) * 0.35, 0.5), (chime(1568, 1.4, seed + 1) * 0.3, 0.62))
    return _smooth(reverb(mix(jumps, bell, (arc(0.8, seed, 50) * perc(0.8, 0.02, 0.5) * 0.3, 0.05)), 0.8, 0.3, 4500, 1.0), 8000)


@recipe('android/ring_inflate')
def android_ring_inflate(d, seed):
    pop = sine(glide(400, 900, 0.06)) * perc(0.06, 0.001, 0.03) * 0.5
    rush = highpass(pink(0.45, seed), 1200) * env([(0, 0), (0.02, 1), (0.45, 0)], 0.45) * 0.5
    squeak = sine(glide(900, 1400, 0.12)) * perc(0.12, 0.01, 0.08) * 0.15
    return mix(pop, (rush, 0.02), (squeak, 0.35))


# =================================================================== 画面

@recipe('ui/click', level=-20)
def ui_click(d, seed):
    # 軽いスイッチ: カチッという接点、小さな筐体の響き、澄んだ短い電子音
    snap = tick(4200, 0.03, seed) * 1.0
    body = resonator(white(0.002, seed) * 1.0, 1150, 0.035) * 3
    blip = sine(glide(1900, 1500, 0.06)) * perc(0.06, 0.001, 0.02) * 0.25
    return mix(snap, body, (blip, 0.004))


# =================================================================== ボスのうなり（出現から倒されるまで鳴り続ける、炉のような低い音）

def _dread(d, seed, f=34.0, interval=1.414, rumble=(30, 220), choir=None, vowel='u', metal=0, swirl=0.0, grit=0.0, pulse=0.0):
    """不気味な低いうなり: 炉が回るような重い基音（わずかにずれてうねる）と不安な音程、ゴーッという空気の流れ。
    ボスごとに、遠い合唱・きしむ金属・渦の風・ざらつき・脈動を重ねる。"""
    t = t_axis(d)
    swell = 0.8 + 0.2 * np.sin(2 * np.pi * 2 * t / d)
    core = (hum(f, d, (1, 2, 3, 5), (1, 0.55, 0.3, 0.12), 0.005, seed) + hum(f * 1.008, d, (1, 2), (0.7, 0.3), 0.004, seed + 1)) * 0.5
    tension = hum(f * interval, d, (1, 2), (0.35, 0.12), 0.006, seed + 2)
    flow = highpass(lowpass(brown(d, seed + 3), rumble[1] * (1 + 0.5 * np.sin(2 * np.pi * 3 * t / d))), rumble[0]) * 1.6
    layers = [core * swell, tension * swell, flow]
    if choir:
        layers.append(voices(d, choir, vowel, seed + 4, 0.1) * 0.03 * (0.6 + 0.4 * np.sin(2 * np.pi * t / d)))
    if metal:
        layers.append(scatter(d, [lambda s: _metal_hit(s, 70 + 30 * (s % 3), 0.5, 1.4)], metal, seed + 5) * 0.2)
    if swirl:
        layers.append(bandpass(pink(d, seed + 6), 300 + 220 * np.sin(2 * np.pi * 2 * t / d), 2) * swirl)
    if grit:
        layers.append(lowpass(crackle(d, 25, seed + 7, 0.01), 900) * grit)
    if pulse:
        layers.append(throb(d, pulse, f * 2, 0.9) * 0.4)
    return reverb(mix(*layers), 0.9, 0.35, 1500, 0.0)


@machine('boss/ergosphere_leviathan_drone', level=-17)
def lev_drone(d, seed):
    # リアクターが回り続けるようなゴーッという低音に、遠くの鯨の歌と、渦を巻く風
    song = _song(d * 0.7, 62, 48, seed, 'o') * 0.25
    return mix(_dread(d, seed, 30.0, 1.414, (25, 200), swirl=0.35), (song, d * 0.15))


@machine('boss/horizon_warden_drone', level=-17)
def warden_drone(d, seed):
    return _dread(d, seed, 36.7, 1.5, (30, 260), choir=(55, 77.8, 110), vowel='o', metal=4, pulse=0.5)


@machine('boss/echo_sentinel_drone', level=-19)
def echo_drone(d, seed):
    glassy = shimmer(d, 3, 900, 2, 1.2, seed) * 0.15
    return mix(_dread(d, seed, 41.2, 1.414, (60, 400), choir=(164.8, 233.1), vowel='i'), glassy)


@machine('boss/gravity_remnant_drone', level=-18)
def remnant_drone(d, seed):
    return _dread(d, seed, 27.5, 1.414, (20, 180), metal=3, grit=0.8, pulse=0.75)


@machine('boss/foundry_drone', level=-18)
def foundry_drone(d, seed):
    press = groove(d, {'deep': 'X.......x.......', 'clank': '....x.......?...'}, None, seed) * 0.3
    return mix(_dread(d, seed, 32.7, 1.5, (40, 320), metal=5, grit=0.4), press)


@machine('boss/last_archivist_drone', level=-17)
def archivist_drone(d, seed):
    return _dread(d, seed, 29.1, 1.414, (25, 240), choir=(58.3, 87.3, 116.5, 174.6), vowel='u', swirl=0.25, pulse=0.33)


@recipe('boss/ergosphere_leviathan_burst', level=BIG)
def lev_burst(d, seed):
    # 前ぶれなく床が裂け、渦が一気に開いて、下から巨大なものが噴き上がる
    tear = mix(zap(0.25, 3000, 150, seed) * 0.8, highpass(white(0.3, seed), 800) * perc(0.3, 0.002, 0.08) * 1.2,
               _metal_hit(seed, 60, 1.2, 1.0) * 0.5)
    rush = whoosh(1.2, 60, 2500, 1.5, seed + 1, 0.35) * 1.3
    return reverb(mix(tear, (rush, 0.03), (boom(2.0, 30, seed + 2, 0.6), 0.12), (sub_drop(1.5, 90, 22) * 1.1, 0.12)),
                  0.95, 0.3, 2000, 1.2)


@recipe('boss/ergosphere_leviathan_rise', level=BOSS)
def lev_rise(d, seed):
    # 丸呑みにしたあと、螺旋を描いて昇る（4.8 秒）: 渦巻く風、崩れる床、高まっていく低い声
    D = 4.8
    t = t_axis(D)
    swirl = bandpass(pink(D, seed), (250 + 900 * (0.5 + 0.5 * np.sin(2 * np.pi * 1.2 * t))) * (0.5 + t / D), 1.5) * 1.4
    rumble = lowpass(brown(D, seed + 1), 200) * 1.5
    fade = env([(0, 0.7), (0.3, 1), (4.2, 0.9), (D, 0)], D)
    debris = scatter(D, [lambda s: impact(0.4, 50 + 20 * (s % 3), s, 0.3)], 10, seed + 2) * 0.35
    moan = _song(4.2, 55, 105, seed, 'o') * 0.7
    return reverb(mix((swirl + rumble) * fade, debris * fade, moan), 0.95, 0.35, 1800, 1.0)


# =================================================================== ボスの演出の切れ目を埋める音

@recipe('boss/foundry_online', level=BIG)
def foundry_online(d, seed):
    # 目覚め: 重いリレーが入り、電力が一気に流れ込み、単眼が灯る
    relay = mix(_metal_hit(seed, 80, 1.3, 1.0), thump(45, 0.5, 0.3, seed) * 1.2)
    surge = mix(riser(0.6, 60, 900, seed, 0.3) * 0.7, hum(55, 1.8, (1, 2, 3, 4), (1, 0.6, 0.4, 0.2)) * env([(0, 0), (0.15, 1), (1.8, 0)], 1.8) * 0.6)
    eye = beep(1320, 0.25, 'square') * 0.25
    return reverb(mix(surge, (relay, 0.55), (eye, 0.75), (zap(0.2, 5000, 800, seed) * 0.3, 0.6)), 0.85, 0.3, 3000, 1.0)


@recipe('boss/foundry_dying', level=BOSS)
def foundry_dying(d, seed):
    # 倒れていく: モーターが回転を落とし、火花が途切れ途切れに散り、装甲がきしむ
    D = 2.7
    motor = lowpass(saw(glide(140, 25, D, 0.7)) * 0.5 + square(glide(280, 50, D, 0.7)) * 0.15, 1200) * env([(0, 1), (D, 0)], D)
    sparks = scatter(D, [lambda s: zap(0.12, 4500, 900, s) * 0.5, lambda s: tick(3000, 0.03, s)], 14, seed) * 0.6
    groan = mix(*[(_metal_hit(seed + i, 60 + 15 * i, 0.6, 1.0), 0.4 + 0.7 * i) for i in range(3)])
    return reverb(mix(motor, sparks, groan), 0.85, 0.3, 2500, 0.8)


@recipe('boss/echo_sentinel_awake', level=BOSS)
def echo_awake(d, seed):
    # 姿を結び終える: 澄んだ光がはじけ、結晶の和音が広がる
    bloom = mix(ring_burst(1.0, 330, seed) * 0.8, chime(660, 1.8, seed, 1.2) * 0.4, (chime(990, 1.6, seed + 1) * 0.3, 0.05))
    return reverb(mix(bloom, shimmer(1.6, 30, 1500, 3, 0.5, seed) * 0.3, sub_drop(1.0, 80, 30) * 0.5), 0.9, 0.35, 5000, 1.0)


@recipe('boss/gravity_remnant_pulse', level=BOSS)
def remnant_pulse(d, seed):
    # 核の不安定な鼓動: 低い鼓動と、まわりを一瞬吸い込むうねり
    return reverb(mix(thump(36, 0.45, 0.15, seed) * 1.2, (sine(glide(70, 30, 0.5), 0.5) * perc(0.5, 0.01, 0.25) * 0.6),
                      whoosh(0.4, 900, 150, 2, seed, 0.6)[::-1] * 0.3), 0.7, 0.25, 1500, 0.4)


@recipe('boss/last_archivist_dissolve', level=BOSS)
def archivist_dissolve(d, seed):
    # 体が足元から金の塵になって昇る: きらめきが高く昇り、合唱がほどけていく
    D = 3.0
    dust = shimmer(D, 40, 1800, 3, 0.4, seed) * env([(0, 0), (0.4, 1), (D, 0.3)], D) * 0.6
    rise = bandpass(pink(D, seed), glide(600, 4000, D), 2) * env([(0, 0), (0.5, 1), (D, 0)], D) * 0.6
    choir = voices(D, (233.1, 349.2, 466.2), 'a', seed, 0.1) * 0.025 * env([(0, 1), (D, 0)], D)
    return reverb(mix(dust, rise, choir), 0.95, 0.4, 5000, 1.2)


@recipe('boss/last_archivist_inhale', level=BIG)
def archivist_inhale(d, seed):
    # 頭の特異点が光と塵を吸い込み、ふくらんでいく
    D = 2.9
    suck = whoosh(D, 5000, 120, 2, seed, 0.6)[::-1] * 1.0
    swell = mix(riser(D, 30, 400, seed, 0.3) * 0.7, throb(D, 3, 48, 0.8) * 0.5 * env([(0, 0), (D, 1)], D))
    return reverb(mix(suck, swell), 0.9, 0.3, 2000, 0.6)


# =================================================================== 見た目だけで音がなかった所

@recipe('android/blade_cast', level=-18)
def android_blade_cast(d, seed):
    # 光刃型が光柱を呼ぶ: 澄んだ光が足元から立ち上がる
    return reverb(mix(riser(0.5, 300, 2500, seed, 0.3) * 0.5, chime(1320, 0.9, seed, 1.2) * 0.4, (chime(1980, 0.8, seed + 1) * 0.3, 0.06),
                      zap(0.15, 5000, 1500, seed) * 0.25), 0.8, 0.3, 5000, 0.6)


@recipe('android/tend', level=-24)
def android_tend(d, seed):
    # 植木に手をかざす: 小さなきらめき
    return reverb(mix(shimmer(0.7, 25, 2200, 2, 0.4, seed) * 0.6, chime(1760, 0.6, seed, 0.8) * 0.2), 0.6, 0.3, 6000, 0.4)


@recipe('android/sweep', level=-24)
def android_sweep(d, seed):
    # ほうきで床を掃く: さっと擦れる音
    swish = bandpass(pink(0.35, seed), glide(1800, 3500, 0.35), 1.5) * env([(0, 0), (0.08, 1), (0.35, 0)], 0.35)
    return mix(swish, highpass(white(0.25, seed + 1), 4000) * perc(0.25, 0.01, 0.1) * 0.3)


@recipe('android/chatter', level=-22, variants=3)
def android_chatter(d, seed):
    # 仲間と話す: 小さな電子音のおしゃべり（音程の上下する短いさえずり）
    r = rng(seed)
    parts = []
    at = 0.0
    for k in range(int(r.integers(3, 6))):
        f0 = 900 + 700 * r.random()
        f1 = f0 * r.uniform(0.7, 1.5)
        dur = r.uniform(0.05, 0.11)
        parts.append((sine(glide(f0, f1, dur)) * perc(dur, 0.005, dur * 0.6) * 0.5 + square(glide(f0, f1, dur)) * perc(dur, 0.005, dur * 0.4) * 0.08, at))
        at += dur + r.uniform(0.02, 0.06)
    return reverb(mix(*parts), 0.4, 0.2, 6000, 0.2)


@machine('android/thruster', level=-24)
def android_thruster(d, seed):
    # スラスターの噴射: 細い炎のゴーッという音と、小刻みな揺らぎ
    t = t_axis(d)
    jet = bandpass(pink(d, seed), 900 + 300 * np.sin(2 * np.pi * 0.5 * t), 1.2) * (0.85 + 0.15 * lfo(13, d))
    roar_ = lowpass(brown(d, seed + 1), 400) * 0.8
    return mix(jet, roar_, highpass(white(d, seed + 2), 5000) * 0.08)


@recipe('boss/horizon_warden_bolt_hit', level=BOSS)
def warden_bolt_hit(d, seed):
    # 光弾が当たってはじける
    return reverb(mix(zap(0.25, 4000, 300, seed) * 0.7, impact(0.5, 70, seed, 0.3) * 0.7, ring_burst(0.5, 500, seed) * 0.4), 0.7, 0.25, 4000, 0.4)


@recipe('boss/last_archivist_floor_fade', level=BOSS)
def archivist_floor_fade(d, seed):
    # 戦いが終わり、ホログラムの床がほどけて消える
    D = 2.5
    fade = shimmer(D, 50, 1500, 3, 0.3, seed) * env([(0, 1), (D, 0)], D) * 0.6
    down = sine(glide(880, 220, D, 0.6)) * env([(0, 0), (0.1, 0.4), (D, 0)], D) * 0.4
    return reverb(mix(fade, down, crackle(1.2, 40, seed, 0.004) * 0.8), 0.9, 0.4, 5000, 1.0)


@recipe('ruin/security_drone_sputter', level=-20)
def drone_sputter(d, seed):
    # 壊れかけたドローン: ぱちっと火花が散り、回路がじりじり言う
    return mix(zap(0.12, 5000, 900, seed) * 0.7, lowpass(crackle(0.4, 80, seed, 0.005), 3000) * 1.2,
               (buzz(120, 0.2, 2000, seed) * perc(0.2, 0.005, 0.1) * 0.3, 0.05))


# =================================================================== ドローン輸送（0.14.0。バニラの音の代わり）

@machine('drone/rotor', level=-27)
def drone_rotor(d, seed):
    # 4つの小さなローター: 羽根が空気を切る細かい脈（少しずつ違う速さで、うなりが揺れる）と、やわらかい風
    t = t_axis(d)
    blades = mix(*[bandpass(pink(d, seed + i), 700 + 120 * i, 3) * (0.6 + 0.4 * np.abs(np.sin(2 * np.pi * (52 + 3 * i) * t)))
                   for i in range(4)])
    motor = hum(210, d, (1, 2, 3), (0.5, 0.25, 0.1), 0.003, seed) * 0.25
    wind = lowpass(pink(d, seed + 9), 600) * 0.5
    return mix(blades * 0.6, motor, wind)


@machine('drone/jet', level=-27)
def drone_jet(d, seed):
    # 2つの小さなジェット: 低めのタービンのうなり（2つが少しずれて揺れる。高い鳴きは耳につくので入れない）と、
    # 噴射のごうっという息、低い燃焼のうなり
    t = t_axis(d)
    whine = mix(*[sine(np.full(len(t), f)) * (0.8 + 0.2 * np.sin(2 * np.pi * 0.7 * t + i)) * a
                  for i, (f, a) in enumerate(((620, 0.5), (628, 0.5), (1240, 0.1)))])
    roar = lowpass(bandpass(pink(d, seed), 420, 0.7), 1400) * 0.9 + lowpass(brown(d, seed + 3), 220) * 0.7
    core = hum(70, d, (1, 2, 3), (0.5, 0.3, 0.12), 0.006, seed) * 0.4
    return mix(whine * 0.14, roar * 0.6, core)


@machine('drone/hover', level=-28)
def drone_hover(d, seed):
    # 反重力の場: 澄んだ低い和音がゆっくり揺れ（ビートで脈打つ）、きらめきがときどき混じる
    t = t_axis(d)
    pad = mix(*[sine(np.full(len(t), f)) * a for f, a in ((110, 0.5), (110.8, 0.4), (165, 0.3), (220.5, 0.2), (330, 0.08))])
    pulse = 0.75 + 0.25 * np.sin(2 * np.pi * 0.5 * t)
    air_ = bandpass(pink(d, seed + 1), 2200, 3) * 0.12
    shine = shimmer(d, 2, 2600, 2, 0.5, seed) * 0.12
    return chorus(mix(pad * pulse * 0.5, air_, shine), 3, 0.004, 0.3, seed)


@recipe('drone/print', level=-26, variants=3)
def drone_print(d, seed):
    # 印刷ヘッドが一層を描く: 細いノズルのジジッという音と、小さなサーボ
    r = rng(seed)
    f = 2400 + 500 * r.random()
    hiss = bandpass(white(0.12, seed), f, 4) * perc(0.12, 0.004, 0.08) * 0.6
    step = servo(0.1, 500, 700 + 200 * r.random(), seed) * env([(0, 0), (0.02, 0.4), (0.1, 0)], 0.1) * 0.5
    return mix(hiss, (step, 0.02), (tick(3500, 0.015, seed) * 0.3, 0.0))


@recipe('drone/print_start', level=-22)
def drone_print_start(d, seed):
    # 印刷の始まり: 起動の2音と、腕がせり上がるサーボ
    beeps = mix(beep(784, 0.08) * 0.5, (beep(1175, 0.1) * 0.5, 0.09))
    arm = servo(0.5, 220, 520, seed) * env([(0, 0), (0.1, 0.5), (0.5, 0)], 0.5) * 0.5
    return rich(mix(beeps, (arm, 0.12), (riser(0.5, 150, 600, seed, 0.2) * 0.2, 0.12)), seed, 0.06, 0.2)


@recipe('drone/printed', level=-20)
def drone_printed(d, seed):
    # 印刷し終えた: 明るい和音と、ローターが回り始める高まり
    bells = mix((chime(1047, 0.5, 1) * 0.35, 0), (chime(1568, 0.7, 2) * 0.4, 0.08))
    spin = (lowpass(saw(glide(60, 180, 0.8)), 1500) + bandpass(pink(0.8, seed), 700, 2) * 0.5) * env([(0, 0), (0.6, 0.6), (0.8, 0)], 0.8) * 0.6
    return rich(mix(spin, (bells, 0.1)), seed, 0.06, 0.25)


@recipe('drone/arm_retract', level=-24)
def drone_arm_retract(d, seed):
    # 印刷の腕がステーションの中へ下がる: 下がっていくサーボと、しまったときの小さな音
    down = servo(0.5, 520, 200, seed) * env([(0, 0), (0.05, 0.5), (0.5, 0.2)], 0.5) * 0.6
    return mix(down, (clank(900, 0.12, seed) * 0.4, 0.48))


@recipe('drone/dismantle', level=-20)
def drone_dismantle(d, seed):
    # 解体: ローターが止まっていき、部品がほどけて消える
    wind_down = (lowpass(saw(glide(180, 40, 1.0)), 1500) + bandpass(pink(1.0, seed), 600, 2) * 0.5) * env([(0, 0.6), (1.0, 0)], 1.0) * 0.6
    sigh = sine(glide(1000, 250, 0.8, 0.7)) * env([(0, 0), (0.05, 0.4), (0.8, 0)], 0.8) * 0.4
    return rich(mix(wind_down, (sigh, 0.1), (shimmer(0.8, 12, 1800, 2, 0.4, seed) * 0.2, 0.3)), seed, 0.06, 0.25)


@recipe('drone_port/hatch_open', level=-20)
def drone_port_hatch_open(d, seed):
    # 天井の扉: ロックが外れて空気が抜け、2枚が跳ね上がって、壁ぎわへ引っ込む
    unlock = clank(1200, 0.1, seed) * 0.5
    vent = bandpass(white(0.35, seed + 1), 3500, 1.5) * env([(0, 0), (0.02, 0.5), (0.35, 0)], 0.35) * 0.4
    lift = servo(0.45, 260, 480, seed + 2) * env([(0, 0), (0.05, 0.5), (0.45, 0.1)], 0.45) * 0.5
    stow = thump(90, 0.12, 0.3, seed + 3) * 0.5
    return reverb(mix(unlock, (vent, 0.04), (lift, 0.1), (stow, 0.62)), 0.3, 0.2, 4000, 0.3)


@recipe('drone_port/hatch_close', level=-20)
def drone_port_hatch_close(d, seed):
    # 扉が壁ぎわからせり上がって倒れ、閉じてロックがかかる
    rise = servo(0.4, 300, 520, seed) * env([(0, 0), (0.05, 0.5), (0.4, 0.1)], 0.4) * 0.5
    shut = mix(thump(80, 0.15, 0.4, seed + 1) * 0.6, (clank(1000, 0.1, seed + 2) * 0.4, 0.05))
    return reverb(mix(rise, (shut, 0.55)), 0.3, 0.2, 4000, 0.3)


@recipe('drone_port/lift', level=-23)
def drone_port_lift(d, seed):
    # 昇降台が動く: 低いモーターのうなりと、ガイドを滑る音
    motor = servo(0.6, 140, 220, seed) * env([(0, 0), (0.08, 0.6), (0.5, 0.6), (0.6, 0)], 0.6) * 0.6
    slide = bandpass(pink(0.6, seed + 1), 1500, 2) * env([(0, 0), (0.1, 0.3), (0.6, 0)], 0.6) * 0.3
    return mix(motor, slide, (thump(70, 0.1, 0.2, seed) * 0.3, 0.55))


@recipe('drone_port/clamp', level=-19)
def drone_port_clamp(d, seed):
    # 爪が箱をつかむ・はなす: 金属のカチッという音と、短いサーボ
    snap = mix(clank(1500, 0.08, seed) * 0.6, (tick(4000, 0.02, seed) * 0.4, 0.01))
    grip = servo(0.15, 600, 900, seed + 1) * env([(0, 0), (0.02, 0.4), (0.15, 0)], 0.15) * 0.4
    return reverb(mix(grip, (snap, 0.1)), 0.2, 0.15, 5000, 0.2)


@recipe('drone_port/pack', level=-20)
def drone_port_pack(d, seed):
    # 梱包: ふたを閉めて、留め具を2つかける
    lid = thump(110, 0.15, 0.5, seed) * 0.6
    latches = mix((clank(1300, 0.08, seed + 1) * 0.4, 0.18), (clank(1450, 0.08, seed + 2) * 0.4, 0.3))
    return reverb(mix(lid, latches), 0.25, 0.15, 4000, 0.25)


@recipe('drone_port/arrive', level=-19)
def drone_port_arrive(d, seed):
    # 荷物が届いた: やわらかい2音の知らせ
    return rich(mix(chime(880, 0.6, 1) * 0.45, (chime(1319, 0.8, 2) * 0.45, 0.14)), seed, 0.06, 0.3)


@recipe('drone/phase', level=-19)
def drone_phase(d, seed):
    # 位相透過: 澄んだ音が揺らぎながら高まり、すっと抜ける（小さな鈴のきらめきと、ほどける風）
    rise = sine(glide(400, 1600, 0.6, 0.6)) * env([(0, 0), (0.45, 0.5), (0.6, 0)], 0.6) * 0.4
    shine = shimmer(0.8, 18, 2400, 2, 0.5, seed) * 0.35
    air_ = bandpass(pink(0.8, seed + 1), 1800, 2) * env([(0, 0), (0.3, 0.4), (0.8, 0)], 0.8) * 0.4
    return chorus(reverb(mix(rise, shine, air_), 0.6, 0.35, 5000, 0.6), 3, 0.006, 0.5, seed)


# =================================================================== 降着ジェット鍛造炉（0.15.0）

@recipe('jet_forge/formed', level=BOSS)
def jet_forge_formed(d, seed):
    # 形ができた: 長い施設の端から端へ、留め具がかかっていく連打と、炉心が目を覚ます低い和音
    locks = mix(*[(clank(380 + 40 * i, 0.3, seed + i) * 0.35, 0.09 * i) for i in range(10)])
    wake = pad(2.6, (65.4, 98, 130.8, 196), 900, 0.3, seed) * env([(0, 0), (0.8, 1), (2.6, 0)], 2.6) * 0.6
    sub = sub_drop(1.8, 90, 30) * 0.6
    return reverb(mix(locks, (wake, 0.6), (sub, 0.9), (chime(523, 1.6, seed) * 0.3, 1.0)), 0.9, 0.35, 2500, 1.2)


@recipe('jet_forge/warning', level=-16)
def jet_forge_warning(d, seed):
    # 起動の予告: 2音の警報（1秒ごとに鳴らす）。施設の広さに響く
    tone = alarm(0.9, 740, 554, 2.2) * env([(0, 0), (0.03, 1), (0.8, 0.8), (0.9, 0)], 0.9)
    return reverb(mix(tone * 0.6, (lowpass(tone, 600) * 0.4, 0.0)), 0.8, 0.35, 3000, 0.9)


@recipe('jet_forge/spool', level=BOSS)
def jet_forge_spool(d, seed):
    # 点火（4秒）: 拘束コイルに電流が入り、降着円盤が速く回り始め、両極からジェットが噴き出す
    D = 4.0
    t = t_axis(D)
    k = np.clip(t / D, 0, 1)
    coil = whine(glide(60, 420, D, 1.6), D, 0.003, 4) * (0.2 + 0.5 * k)
    whirl = bandpass(pink(D, seed), 200 + 1800 * k ** 2, 2) * (0.5 + 0.5 * sine(1 + 9 * k)) * (0.2 + 0.7 * k)
    drone = (sine(28 + 30 * k) * 0.8 + saw(56 + 60 * k) * 0.1) * (0.3 + 0.6 * k)
    burst = mix(whoosh(1.4, 400, 5000, 1.4, seed + 1, 0.7) * 0.9, boom(1.6, 40, seed + 2, 0.5) * 0.8)
    return fade(fit(reverb(mix(coil, whirl, drone, (burst, 1.2)), 0.85, 0.3, 3000, 0.8), D + 1.5), 0, 0.3)


@recipe('jet_forge/focus', level=-15)
def jet_forge_focus(d, seed):
    # 収束リングが入る: 重い留め具の音と、電磁石が一気に励磁されるうなり、ビームが細く締まる鋭い音
    lock = mix(thump(50, 0.4, 0.6, seed) * 0.9, (clank(260, 0.5, seed) * 0.5, 0.0))
    charge = mix(zap(0.35, 3000, 400, seed + 1) * 0.6, arc(0.5, seed + 2, 80) * 0.3)
    squeeze = sine(glide(220, 1400, 0.6, 0.7)) * env([(0, 0), (0.1, 0.5), (0.6, 0)], 0.6) * 0.35
    return reverb(mix(lock, (charge, 0.02), (squeeze, 0.05)), 0.7, 0.3, 3500, 0.7)


@recipe('jet_forge/beam_start', level=BIG)
def jet_forge_beam_start(d, seed):
    # 照射の始まり: ビームが素材に届く瞬間の衝撃と、白い光の鋭い立ち上がり
    hit = mix(impact(0.8, 60, seed, 0.4) * 1.0, boom(2.2, 34, seed + 1, 0.6) * 0.8)
    sizzle = highpass(crackle(1.6, 180, seed + 2, 0.003), 2500) * env([(0, 1), (1.6, 0)], 1.6) * 0.5
    sing = whine(glide(1800, 900, 1.6, 0.5), 1.6, 0.004, 9) * env([(0, 0.4), (1.6, 0)], 1.6) * 0.25
    return reverb(mix(hit, sizzle, sing), 0.9, 0.35, 3000, 1.2)


@machine('jet_forge/beam', level=-14)
def jet_forge_beam(d, seed):
    # 照射中のビーム（くり返し）: 太いうなりと、ビームの中を流れる電流の細かいうねり（ジリジリした放電は収束リングの音）
    core = hum(41, d, (1, 2, 3, 5), (1, 0.6, 0.35, 0.2), 0.003, seed) * (0.85 + 0.15 * lfo(3, d))
    flow = bandpass(pink(d, seed), 900 + 300 * lfo(1.5, d), 3) * 0.5
    whine_ = whine(1240, d, 0.003, 7) * 0.08
    return core + flow + whine_ + throb(d, 1, 36, 0.4) * 0.5


@recipe('jet_forge/pulse', level=-17)
def jet_forge_pulse(d, seed):
    # 2秒ごとの脈動: ビームが太くなる重い一拍
    return reverb(mix(thump(38, 0.7, 0.2, seed) * 1.0, (lowpass(white(0.5, seed), 500) * perc(0.5, 0.01, 0.3) * 0.4, 0.0)),
                  0.7, 0.25, 2000, 0.6)


@recipe('jet_forge/finish', level=BIG)
def jet_forge_finish(d, seed):
    # 仕上げ: 閃光の鋭い破裂、地の底まで届く重低音、遠くへ抜けていく衝撃波の残響
    crack = mix(highpass(white(0.15, seed), 1500) * perc(0.15, 0.001, 0.05) * 1.2, impact(1.0, 45, seed + 1, 0.6))
    low = mix(sub_drop(4.0, 70, 18) * 1.4, boom(5.0, 26, seed + 2, 0.3) * 1.2)
    wave = whoosh(3.5, 3000, 120, 1.2, seed + 3, 0.6) * env([(0, 0), (0.2, 1), (3.5, 0)], 3.5) * 0.6
    ring_ = shimmer(4.0, 10, 1800, 3, 1.4, seed + 4) * 0.25
    return reverb(mix(crack, low, (wave, 0.05), (ring_, 0.2)), 1.0, 0.4, 2200, 2.5)


@recipe('jet_forge/cool', level=-15)
def jet_forge_cool(d, seed):
    # 冷却: 冷媒が吹きつける長い噴気と、冷えて縮む金属のきしみ・こつこつという音
    hiss = highpass(white(4.5, seed), 1800) * env([(0, 0), (0.15, 1), (2.5, 0.6), (4.5, 0)], 4.5) * 0.5
    creak = mix(*[(resonator(white(0.05, seed + i), 700 + 160 * i, 0.25) * 0.35, 0.6 + 0.55 * i) for i in range(6)])
    ticks = mix(*[(tick(2500 + 300 * (i % 3), 0.02, seed + 10 + i) * 0.35, 1.2 + 0.4 * i) for i in range(7)])
    return reverb(mix(hiss, creak, ticks), 0.6, 0.3, 4000, 0.8)


@recipe('jet_forge/collect', level=-17)
def jet_forge_collect(d, seed):
    # 完成品が回収口に収まる: 重い金属の落ち着く音と、澄んだ知らせ
    return reverb(mix(clank(220, 0.5, seed) * 0.7, (thump(70, 0.3, 0.4, seed) * 0.6, 0.0), (chime(659, 1.2, seed) * 0.35, 0.15),
                      (chime(988, 1.4, seed + 1) * 0.3, 0.3)), 0.6, 0.3, 4000, 0.8)


@recipe('black_hole/open', level=BIG)
def black_hole_open(d, seed):
    # ブラックホールが開く瞬間（小型BH爆弾・鍛造炉の炉心）: 鳴った瞬間に空間が裂けて破裂し、
    # 0.5秒ほどで地平線が広がるあいだ、周りの空気が渦を巻いて吸い込まれ、低い唸りへ落ち着く
    crack = mix(highpass(white(0.12, seed), 1800) * perc(0.12, 0.001, 0.04) * 1.1, impact(0.9, 50, seed + 1, 0.5) * 0.9)
    low = mix(boom(2.2, 32, seed + 2, 0.4) * 1.0, sub_drop(1.6, 110, 26) * 0.9)
    suck = whoosh(0.7, 3500, 180, 2, seed + 3, 0.6)[::-1] * env([(0, 0.6), (0.6, 1), (0.7, 0)], 0.7) * 0.7
    whirl = bandpass(pink(1.8, seed + 4), 260, 2) * env([(0, 0), (0.3, 0.6), (1.8, 0)], 1.8) * (0.7 + 0.3 * lfo(3, 1.8)) * 0.5
    return reverb(mix(crack, low, (suck, 0.02), (whirl, 0.15)), 0.85, 0.3, 2400, 1.2)


@machine('jet_forge/jet', level=-17)
def jet_forge_jet(d, seed):
    # 両極のジェット（くり返し）: 吹き出すプラズマの轟音。割れないよう歪ませず、余裕を残した大きさにする
    # 低い唸り（重い噴流）・荒れる中域の噴流・ゆっくり脈打つ吹き出し・かすかな噴気と放電
    rumble = lowpass(brown(d, seed), 140) * (0.85 + 0.15 * lfo(0.5, d))
    roar = bandpass(pink(d, seed + 1), 380 + 90 * lfo(0.8, d), 1.0) * (0.8 + 0.2 * lfo(1.7, d)) * 0.7
    blast = lowpass(white(d, seed + 2), 1600) * (0.6 + 0.4 * lfo(3.0, d)) * 0.18
    hiss = highpass(white(d, seed + 3), 6000) * 0.035
    sub = sine(32, d) * 0.25 * (0.8 + 0.2 * lfo(1.0, d))
    return rumble + roar + blast + hiss + sub


@machine('jet_forge/arc', level=-21)
def jet_forge_arc(d, seed):
    # 収束リング（くり返し）: 磁場で絞り込むときの、励磁されたコイルの澄んだうなり。耳に刺さるバリバリした音にしないよう、
    # 放電は細かな火花ではなく、こもったやわらかい「シュワッ」という揺らぎにする
    t = t_axis(d)
    wob = 1 + 0.004 * lfo(5.5, d)
    tone = (sine(120 * wob) * 0.5 + sine(240 * wob) * 0.28 + sine(360 * wob) * 0.12 + sine(482 * wob) * 0.05) * (0.85 + 0.15 * lfo(0.6, d))
    shimmer = lowpass(bandpass(pink(d, seed), 1800 + 500 * lfo(0.35, d), 1.5), 3000) * (0.5 + 0.5 * lfo(1.3, d)) * 0.35
    air = lowpass(highpass(white(d, seed + 1), 900), 2400) * 0.06
    swells = lowpass(bandpass(pink(d, seed + 2), 1200, 1.2), 2200) * (np.clip(lfo(0.45, d) * lfo(0.17, d, phase=1.0), 0, 1) ** 2) * 0.5
    return reverb(tone + shimmer + air + swells, 0.5, 0.25, 2500, 0.0)


def _printer_sweep(length, f, seed):
    """印刷ヘッドの台車が端から端まで走る「ジーッ」: 加速して一定の速さで走り、減速して止まる。
    モーターのうなり（速さにつれて高くなる、音階にしない）に、ベルトのこすれと、レールを転がる低いゴロゴロを重ねる。"""
    ramp = min(0.08, length / 4)
    speed = env([(0, 0), (ramp, 1), (length - ramp, 1), (length, 0)], length)
    freq = f * (0.6 + 0.4 * speed)
    motor = lowpass(saw(freq) * 0.5 + square(freq * 2.003, duty=0.3) * 0.12, 1600)
    belt = bandpass(white(length, seed), 1200 + 450 * speed, 1.6) * 0.3
    rumble = lowpass(brown(length, seed + 1), 160) * 0.6
    return (motor * 0.45 + belt + rumble) * (0.2 + 0.8 * speed)


@machine('machine/food_printer_running')
def food_printer(d, seed):
    # 食品を印刷する音（事務のプリンターのように）: 印刷ヘッドの台車が左右に「ジーッ、ジーッ」と一定の間で往復し、折り返しで「カチッ」と止まる。
    # 4往復ごとに台が1層ぶん下がる（短いモーターの「ウィッ」と送りの「カタン」）。止まるたびにノズルがペーストを押し出す小さな音。
    # 6 秒にちょうど 8 回（0.75 秒ごと）入れて、継ぎ目でもリズムがずれない
    period, sweep = 0.75, 0.5
    n = int(d * SR)
    out = np.zeros(n)

    def put(x, at):
        i = int(at * SR)
        if i < n:
            k = min(n - i, len(x))
            out[i:i + k] += x[:k]

    for k in range(int(np.ceil(d / period))):
        t = k * period
        f = 410 if k % 2 == 0 else 395                                   # 行きと帰りで、わずかに高さが違う
        put(_printer_sweep(sweep, f, seed + k % 8), t)
        stop = t + sweep
        put(tick(1500, 0.025, seed + k % 8) * 0.9, stop)                                                  # 折り返しで止まる
        put(clank(600, 0.08, seed + k % 8) * 0.07, stop)
        put(bandpass(pink(0.1, seed + 20 + k % 8), 420, 1.4) * perc(0.1, 0.01, 0.045) * 0.4, stop + 0.03)    # ペーストを押し出す
        if k % 4 == 3:
            put(servo(0.12, 160, 210, seed + k % 8) * 0.3, stop + 0.06)                                    # 台が1層下がる
            put(tick(800, 0.035, seed + 40 + k % 8) * 0.8, stop + 0.19)
    return machine_bed(d, seed, 45, 0.06, (500, 2000), 0.05, None, 0, out, 1.0, None, 0, 900, None, 0, room=0.18)


# =================================================================== 0.24.0 九尾と換装型（ルナール）
# 共通の手ざわり: 白い陶磁の房が触れ合う乾いた「カチ」、青白い狐火のゆらめき、狐の機械の声、重力鈴。
# 録音のように複雑に聞こえるよう、正弦波を直に鳴らさず、物の鳴り方をまねて作る:
# 打撃は雑音で多くの固有振動を打つ（モード合成。打つ強さで明るさが変わり、毎回少し違う）、
# 炎は低いごうっという音・シューという音・大小のはぜる音に分ける、声は声帯の揺らぎとかすれと口の形の動きで作る、
# 響きは格納庫の広い金属の部屋（初期反射と、高い音ほど早く消える残響）を畳み込む。

from scipy.signal import fftconvolve as _fftconvolve


def _burst(seed, force=1.0):
    """打った瞬間の短い雑音（強く打つほど短く明るい）。"""
    r = rng(seed)
    length = 0.0045 - 0.003 * force * r.uniform(0.7, 1.0)
    n = max(8, int(length * SR))
    x = r.standard_normal(n) * np.hanning(2 * n)[n:]
    return lowpass(x, 2500 + 6500 * force, 2)


def _modal(excite, freqs, decays, gains, tail):
    """モード合成: 打撃 excite で、固有振動 freqs（decays 秒で減る）をそれぞれ鳴らして足す。"""
    x = np.concatenate([excite, np.zeros(int(tail * SR))])
    out = np.zeros_like(x)
    for f, d, g in zip(freqs, decays, gains):
        if f < SR / 2 - 200:
            out += resonator(x, f, d) * g
    return out / max(1e-9, np.max(np.abs(out)))


# 陶磁の板の固有振動の比（四角い薄い板。焼き物らしい、整数倍からずれた並び）
_PLATE = (1.0, 1.59, 2.14, 2.30, 2.65, 2.92, 3.16, 3.50, 4.15, 4.61, 5.20, 6.08)


def _ceramic(seed, f=1800, length=0.1, force=None):
    """陶磁の房が触れ合う「カチ」: 小さな陶磁の板を打ったときの、硬く乾いた響き（毎回、板の形と打ち方が少し違う）。"""
    r = rng(seed)
    force = r.uniform(0.4, 1.0) if force is None else force
    f = f * r.uniform(0.85, 1.15)
    ks = [k * r.uniform(0.97, 1.03) for k in _PLATE]
    freqs = [f * k for k in ks]
    decays = [length * r.uniform(0.7, 1.3) / k ** 0.8 for k in ks]
    gains = [r.uniform(0.3, 1.0) * (0.4 + 0.6 * force) ** (k - 1) / k ** 0.4 for k in ks]
    ring = _modal(_burst(seed + 1, force), freqs, decays, gains, length * 1.3)
    tick_ = highpass(_burst(seed + 2, 1.0), 3000) * 0.35 * force
    knock = lowpass(_burst(seed + 3, 0.3), 700) * 0.25          # 房の根元の鈍い当たり
    return mix(ring * (0.5 + 0.5 * force), tick_, knock)


def _rattle(dur, seed, count=10, f=1700):
    """房がいっせいに揺れる: 房が数枚ずつ固まってぶつかり、はね返りながら静まる（間が詰まっていく）。下にこすれる音。"""
    r = rng(seed)
    hits = []
    clusters = max(1, count // 4)
    for c in range(clusters):
        start = r.uniform(0, dur * 0.8)
        gap, force, at = r.uniform(0.02, 0.05), r.uniform(0.6, 1.0), start
        for k in range(int(r.integers(3, 7))):
            hits.append((_ceramic(seed + 100 * c + k, f * r.uniform(0.75, 1.3), 0.07, force) * force, at))
            at += gap * r.uniform(0.7, 1.3)
            gap *= 0.7
            force *= r.uniform(0.55, 0.85)
    t = t_axis(dur + 0.2)
    swell = np.zeros_like(t)
    for _, at in hits:
        swell += np.exp(-np.abs(t - at) / 0.05)
    rub = bandpass(_soft_noise(dur + 0.2, seed + 7), 2600, 1.2) * np.clip(swell, 0, 1) * 0.12
    return mix(*hits, rub)


def _foxfire(dur, seed, f=1600, amount=1.0):
    """青白い狐火: 炎の録音の成り立ちをまねる。低いごうっという音（ゆっくり乱れる）、シューという音（速くゆらぐ）、
    大小さまざまにはぜる音（小さいものほど多く、高い）。"""
    r = rng(seed)
    t = t_axis(dur)
    turb = sum(np.sin(2 * np.pi * r.uniform(0.3, 4) * t + r.uniform(0, 6)) * r.uniform(0.3, 1) for _ in range(5))
    turb = 0.6 + 0.4 * turb / max(1e-9, np.max(np.abs(turb)))
    roar_ = lowpass(brown(dur, seed), 380) * turb * 1.2
    flick = 0.65 + 0.35 * np.abs(lowpass(r.standard_normal(len(t)), 18))
    flick /= max(1e-9, np.max(flick))
    hiss = bandpass(_soft_noise(dur, seed + 1), f * 1.4, 0.7) * flick * 0.5
    pops = np.zeros_like(t)
    for _ in range(int(14 * dur)):
        size = r.pareto(2.2) + 0.2                               # 大きいはぜは、まれ
        fr = np.clip(3800 / (1 + size), 500, 3800)
        p = resonator(_burst(int(r.integers(1e6)), 1.0), fr, 0.004 + 0.01 * size) * min(size, 3)
        i = int(r.uniform(0, dur) * SR)
        pops[i:i + len(p)] += p[:len(pops) - i]
    pops = pops / max(1e-9, np.max(np.abs(pops))) * 0.45
    return (roar_ + hiss + pops) * env([(0, 0), (min(0.1, dur * 0.2), 1), (dur * 0.7, 0.85), (dur, 0)], dur) * amount


def _fox_cry(dur, f0, seed, rise=1.35, grit=0.5):
    """機械の狐の叫び: 声帯の振動（揺らぎ・かすれ・一つおきに弱まる振動のざらつき）を、動く口の形（フォルマント）に通し、
    わずかに金属の響きをかける。高さは細く上ずってから落ちる（狐の鳴き声の形）。"""
    r = rng(seed)
    t = t_axis(dur)
    peak = dur * 0.25
    f = np.where(t < peak, f0 * (1 + (rise - 1) * (np.clip(t, 0, peak) / peak) ** 0.7),
                 f0 * rise * (0.7 / rise) ** ((np.clip(t - peak, 0, None) / (dur - peak)) ** 1.4))
    jitter = 1 + 0.025 * lowpass(r.standard_normal(len(t)), 30) / 0.3
    phase = np.cumsum(f * jitter) / SR
    ph = phase % 1.0
    flow = np.where(ph < 0.55, 0.5 * (1 - np.cos(np.pi * ph / 0.55)), np.cos(0.5 * np.pi * (ph - 0.55) / 0.45))
    pulse = np.gradient(flow)                                    # 声門の流れの変化 = 声の源
    period = np.floor(phase).astype(int)
    pulse *= 1 - grit * 0.6 * (period % 2)                       # 一つおきに弱まる: ざらついた叫び
    pulse *= 1 + 0.15 * lowpass(r.standard_normal(len(t)), 40) / 0.3
    pulse /= max(1e-9, np.max(np.abs(pulse)))
    breath = bandpass(white(dur, seed + 1), 3000, 0.8) * (0.3 + 0.7 * np.clip(flow, 0, 1)) * (0.15 + 0.3 * grit)
    src = pulse + breath
    open_ = env([(0, 0.8), (peak, 1.15), (dur, 0.9)], dur)
    voice = mix(bandpass(src, 800 * open_, 4) * 1.0, bandpass(src, 1900 * open_, 6) * 0.8,
                bandpass(src, 3100, 8) * 0.5, bandpass(src, 4300, 9) * 0.3)
    voice = drive(voice / max(1e-9, np.max(np.abs(voice))), 1.4 + grit)
    metal = voice * (1 - 0.18 + 0.18 * np.sin(2 * np.pi * 93 * t))        # 機械の体に響く、わずかなうなり
    return metal * env([(0, 0), (0.025, 1), (dur * 0.6, 0.85), (dur, 0)], dur)


# 鐘の固有振動の比（ハム・プライム・ティアス・クイント・ノミナルと上の倍音）と、減りかたの比
_BELL = ((0.5, 1.0, 0.55), (1.0, 0.85, 1.0), (1.19, 0.6, 0.65), (1.5, 0.45, 0.35), (2.0, 0.42, 0.55), (2.51, 0.28, 0.35),
         (2.66, 0.25, 0.25), (3.01, 0.2, 0.22), (3.37, 0.16, 0.15), (4.1, 0.12, 0.12), (4.8, 0.09, 0.08), (5.95, 0.06, 0.06))


def _bell(f, dur, seed, bright=1.0):
    """鐘: 打撃で鐘の固有振動を鳴らす。どの振動もわずかにずれた2本で鳴ってうなりを生み、高い振動ほど早く消える。"""
    r = rng(seed)
    freqs, decays, gains = [], [], []
    for k, d, g in _BELL:
        for split in (1.0, 1 + r.uniform(0.0006, 0.0025)):
            freqs.append(f * k * split * r.uniform(0.998, 1.002))
            decays.append(dur * d / 3 * r.uniform(0.85, 1.15))
            gains.append(g * (bright if k > 1.6 else 1.0) * (1.0 if split == 1.0 else 0.7))
    ring = _modal(_burst(seed + 1, 0.9), freqs, decays, gains, dur)
    clang = highpass(_burst(seed + 2, 1.0), 2000) * 0.25
    return lowpass(mix(ring * 0.8, clang), 9000)


def _gravity_bell(f, dur, seed, weight=1.0):
    """九尾の重力鈴: 鐘の響きに、低い重力のうなりが沈む。"""
    bell = _bell(f, dur, seed)
    swell = lowpass(brown(dur, seed + 5), glide(f / 4, f / 10, dur)) * env([(0, 0), (0.08, 1), (dur, 0)], dur) * 0.5 * weight
    return mix(bell, swell, thump(60, 0.25, 0.2, seed) * 0.3 * weight)


# 響きは控えめに: 短い間隔で密に返る反射（お風呂のような響き）を避け、まばらな遠い反射と、薄い残響だけを足す
HANGAR_WET, ROOM_WET = 0.4, 0.25


def _hangar(x, size=0.8, mix_=0.3, damp=4000, tail=1.2, wet=HANGAR_WET):
    """格納庫の響き: 広い部屋のまばらな遠い反射と、高い音ほど早く消える薄い残響を畳み込む。
    引数は reverb と同じ並び（size 0〜1・混ぜる量・高い音の減り・後ろへのばす秒）。混ぜる量は wet 倍に抑える。"""
    r = rng(2401)
    T = 0.5 + 1.6 * size
    n = int(T * SR)
    t = np.arange(n) / SR
    ir = np.zeros(n)
    ir[0] = 1.0
    for _ in range(6):                                           # 遠い壁・天井からの、まばらな反射
        at = r.uniform(0.025, 0.14) * (0.7 + 0.5 * size)
        ir[int(at * SR)] += r.uniform(0.08, 0.22) * r.choice((-1, 1))
    noise = r.standard_normal(n)
    late = (lowpass(noise, 600) * np.exp(-t / (T * 0.3))
            + highpass(lowpass(noise, damp), 600) * np.exp(-t / (T * 0.16)) * 0.6)
    late *= np.clip((t - 0.04) / 0.08, 0, 1)                    # 残響は少し遅れて、なだらかに立ち上がる
    ir += late * 0.05
    x = np.concatenate([np.asarray(x, dtype=float), np.zeros(int(tail * SR))])
    wet_ = _fftconvolve(x, ir)[:len(x)]
    wet_ /= max(1e-9, np.max(np.abs(wet_)))
    k = mix_ * wet
    return (1 - k) * x / max(1e-9, np.max(np.abs(x))) + k * wet_


def _room(x, size=0.5, mix_=0.3, damp=4000, tail=0.8):
    """換装型の響き: 同じ作りで、さらに薄く（ふだんの場所で鳴る音）。"""
    return _hangar(x, size * 0.6, mix_, damp, tail, ROOM_WET)


# ------------------------------------------------------------------- 換装型（ルナール）

@recipe('android/shift_slash', level=-19, variants=3)
def android_shift_slash(d, seed):
    # 尾の刃で前を薙ぐ: 風切りに、房の「チリッ」と小さな狐火が尾を引く
    r = rng(seed)
    f = 0.9 + 0.2 * r.random()
    return _smooth(_room(mix(_slice(seed, f) * 1.1, (_rattle(0.2, seed + 3, 4, 2800) * 0.35, 0.05),
                              (_foxfire(0.35, seed + 5, 1800, 0.25), 0.06)), 0.4, 0.2, 5000, 0.5))


@recipe('android/shift_thrust', level=-18)
def android_shift_thrust(d, seed):
    # 槍で貫く: 踏み込み → 尾がまっすぐ伸びる鋭い風 → 穂先が澄んで鳴る
    kick = lowpass(thump(75, 0.14, 0.0, seed), 2000) * 0.6
    rush = bandpass(_soft_noise(0.25, seed + 1), glide(500, 3200, 0.25, 0.6), 1.6) * env([(0, 0), (0.12, 1), (0.25, 0)], 0.25)
    ring = _blade_ring(seed + 2, 3000, 0.5) * 0.12
    return _smooth(_room(mix(kick, (rush, 0.03), (ring, 0.16), (_ceramic(seed + 4, 3200) * 0.3, 0.14)), 0.45, 0.2, 5000, 0.5))


@recipe('android/shift_shot', level=-18)
def android_shift_shot(d, seed):
    # 砲の光弾: 狐火を圧して放つ、すべり落ちる澄んだ光の音と、軽い反動
    beam = sine(glide(2600, 700, 0.22, 0.6)) * perc(0.22, 0.003, 0.12) * 0.5
    body = bandpass(_soft_noise(0.25, seed), glide(2400, 900, 0.25), 2) * perc(0.25, 0.002, 0.1)
    recoil = thump(110, 0.12, 0.3, seed + 1) * 0.5
    return _smooth(_room(mix(beam, body, recoil, (_foxfire(0.3, seed + 2, 2000, 0.3), 0.04)), 0.5, 0.25, 5000, 0.6))


@recipe('android/shift_change', level=-20)
def android_shift_change(d, seed):
    # 道具を変える（8 tick）: 房がたたまれて前の道具が沈み、0.2 秒（4 tick目）で新しい道具が噛み合って伸びる
    fold = mix(*[(_ceramic(seed + i, 2200 + 250 * i, 0.12) * 0.5, 0.025 * i) for i in range(3)])
    slide = servo(0.16, 260, 420, seed + 5) * 0.25
    latch = mix(clank(1800, 0.08, seed + 6) * 0.15, _ceramic(seed + 7, 3400, 0.3) * 0.6)
    return _smooth(_room(mix(fold, (slide, 0.04), (latch, 0.2)), 0.35, 0.2, 5000, 0.4))


@recipe('android/shift_sanpen', level=-16)
def android_shift_sanpen(d, seed):
    # 大技「三変」の構え: 狐火が尾へ集まり、三つの道具を告げる鈴が上ずって三度鳴る
    gather = mix(_foxfire(1.0, seed, 1400, 0.8), riser(1.0, 200, 1400, seed + 1, 0.3) * 0.25)
    chimes = mix(*[(_bell(880 * 1.26 ** i, 0.9, seed + 2 + i, 0.6) * 0.35, 0.15 + 0.22 * i) for i in range(3)])
    return _smooth(_room(mix(gather, chimes, (_blade_ring(seed + 6, 3300, 0.6) * 0.15, 0.82)), 0.7, 0.3, 4500, 0.9))


@recipe('android/shift_tend', level=-26)
def android_shift_tend(d, seed):
    # 尾の手入れ: 手のひらで房をなでる、やわらかくこすれる音と、毛先の小さな「チリッ」
    stroke = bandpass(_soft_noise(0.5, seed), glide(900, 1500, 0.5), 1.2) * env([(0, 0), (0.12, 1), (0.4, 0.7), (0.5, 0)], 0.5)
    return _smooth(mix(stroke * 0.8, (_rattle(0.15, seed + 2, 3, 3000) * 0.2, 0.36)), 5000)


# ------------------------------------------------------------------- ボス: 九尾

@machine('boss/nine_tails_drone', level=-18)
def nine_tails_drone(d, seed):
    # 格納庫の低いうなりに、遠くで房が触れ合う音と、狐火のゆらぎ
    bed = _dread(d, seed, 36.7, 1.5, (35, 260), swirl=0.15, pulse=0.2)
    tails = lowpass(scatter(d, [lambda s: _ceramic(s, 1400 + 200 * (s % 4), 0.25)], 4, seed + 7), 3000) * 0.04
    return mix(bed, tails, _foxfire(d, seed + 9, 900, 0.12))


@recipe('boss/nine_tails_ambient', level=BOSS - 10, variants=3)
def nine_tails_ambient(d, seed):
    # 気配: 九本の房が遠くでさざめき、狐火がささやく。ずっとそばで鳴るので、高いきらめきは削って控えめにする
    rustle = _rattle(1.6, seed, 8, 1300) * 0.3
    return _hangar(lowpass(mix(rustle, _foxfire(1.8, seed + 1, 900, 0.7)), 2800), 0.85, 0.3, 3000, 1.0)


@recipe('boss/nine_tails_hurt', level=BOSS, variants=3)
def nine_tails_hurt(d, seed):
    # 陶磁の装甲にひびが入る硬い音と、短い機械の悲鳴
    r = rng(seed)
    crack = mix(_ceramic(seed, 1800, 0.3), highpass(crackle(0.15, 200, seed + 1, 0.004), 1500) * 0.8)
    yelp = _fox_cry(0.32, r.uniform(700, 850), seed + 2, 1.25, 0.6) * 0.5
    return _hangar(mix(crack, (yelp, 0.03), thump(90, 0.2, 0.5, seed + 3) * 0.5), 0.6, 0.25, 4000, 0.6)


@recipe('boss/nine_tails_emerge', level=BIG)
def nine_tails_emerge(d, seed):
    # 出現: 床から狐火が灯って広がり、九本の尾が順に開いて房が鳴りそろう（約 2.5 秒）
    glow = mix(_foxfire(2.6, seed, 900, 1.0), riser(2.4, 60, 700, seed + 1, 0.3) * 0.4)
    unfurl = mix(*[(mix(servo(0.25, 140 + 15 * i, 260 + 20 * i, seed + 10 + i) * 0.25, _rattle(0.3, seed + 20 + i, 5, 2400) * 0.4),
                    0.6 + 0.18 * i) for i in range(9)])
    return _hangar(mix(glow, unfurl, (sub_drop(1.2, 90, 30) * 0.5, 0.2)), 0.9, 0.35, 3000, 1.4)


@recipe('boss/nine_tails_awaken', level=BIG)
def nine_tails_awaken(d, seed):
    # 目覚め: 機械の狐が高く鳴き、重力鈴が一打
    return _hangar(mix(_fox_cry(1.1, 620, seed, 1.4, 0.4), (_gravity_bell(880, 2.2, seed + 1), 0.5)), 0.9, 0.35, 3500, 1.4)


@recipe('boss/nine_tails_cry', level=BIG)
def nine_tails_cry(d, seed):
    # 叫び: 細く長い機械の狐の声（必殺技の構え・面が割れるとき）
    return _hangar(mix(_fox_cry(1.4, 560, seed, 1.5, 0.6), _fox_cry(1.4, 563, seed + 1, 1.48, 0.3) * 0.5), 0.9, 0.35, 3500, 1.3)


@recipe('boss/nine_tails_tail_ready', level=BOSS)
def nine_tails_tail_ready(d, seed):
    # 尾を構える: 重い房が持ち上がり、刃がしゃらりと開く
    lift = whoosh(0.45, 200, 1200, 1.5, seed, 1.2) * 0.6
    return _hangar(mix(lift, _rattle(0.45, seed + 1, 12, 2000) * 0.7, servo(0.3, 120, 220, seed + 2) * 0.3), 0.6, 0.25, 4000, 0.6)


@recipe('boss/nine_tails_sweep', level=BOSS, variants=2)
def nine_tails_sweep(d, seed):
    # 尾の薙ぎ: 太い尾が空気を押しのける重い風と、房の刃の風切り
    heavy = whoosh(0.55, 150, 2200, 1.2, seed, 1.0)
    blades = mix(*[(_slice(seed + i, 0.7 + 0.1 * i) * 0.6, 0.06 + 0.04 * i) for i in range(3)])
    return _hangar(mix(heavy, blades, (_rattle(0.3, seed + 5, 8, 2200) * 0.4, 0.2)), 0.7, 0.3, 4000, 0.7)


@recipe('boss/nine_tails_slam', level=BIG)
def nine_tails_slam(d, seed):
    # 尾の叩きつけ: 床を打つ重い衝撃と、床を広がる衝撃の輪
    hit = mix(impact(0.8, 55, seed, 0.3), thump(45, 0.5, 0.4, seed + 1))
    wave = whoosh(0.9, 1500, 200, 1.5, seed + 2, 0.6) * 0.5
    return _hangar(mix(hit, (wave, 0.05), (_rattle(0.4, seed + 3, 10, 1800) * 0.4, 0.05)), 0.85, 0.3, 3000, 1.0)


@recipe('boss/nine_tails_dash', level=BOSS)
def nine_tails_dash(d, seed):
    # 尾の突進: 推進器の噴射と、前へ抜ける風
    jet = bandpass(white(0.8, seed), glide(600, 2400, 0.8), 1) * env([(0, 0), (0.08, 1), (0.6, 0.6), (0.8, 0)], 0.8) * 0.6
    return _hangar(mix(jet, whoosh(0.7, 300, 3500, 1.5, seed + 1, 0.8) * 0.8, _foxfire(0.6, seed + 2, 1500, 0.4)), 0.7, 0.3)


@recipe('boss/nine_tails_lance', level=BOSS)
def nine_tails_lance(d, seed):
    # 尾の槍: 穂先が尾から伸び出して噛み合い、まっすぐ空を裂く
    extend = mix(servo(0.2, 300, 700, seed) * 0.35, (_ceramic(seed + 1, 3000, 0.3) * 0.5, 0.18))
    pierce = bandpass(_soft_noise(0.3, seed + 2), glide(800, 4000, 0.3, 0.5), 1.8) * env([(0, 0), (0.15, 1), (0.3, 0)], 0.3)
    return _hangar(mix(extend, (pierce, 0.2), (_blade_ring(seed + 3, 2400, 0.7) * 0.15, 0.3)), 0.7, 0.3, 4500, 0.7)


@recipe('boss/nine_tails_lodged', level=BOSS)
def nine_tails_lodged(d, seed):
    # 槍が壁に刺さる: 硬い打撃と、抜こうとしてきしむ音
    hit = mix(clank(500, 0.5, seed) * 0.6, impact(0.4, 80, seed + 1, 0.6) * 0.7)
    grind = bandpass(pink(0.8, seed + 2), 700, 3) * env([(0, 0), (0.2, 1), (0.8, 0)], 0.8) * 0.5
    return _hangar(mix(hit, (grind, 0.15)), 0.6, 0.25)


@recipe('boss/nine_tails_cannon', level=BOSS)
def nine_tails_cannon(d, seed):
    # 砲を構える: 尾の先が砲に組み変わり、狐火が砲口に溜まる
    shift = mix(*[(_ceramic(seed + i, 2000 + 200 * i, 0.12) * 0.5, 0.04 * i) for i in range(4)])
    charge = riser(0.8, 300, 1800, seed + 5, 0.2) * 0.4 + _foxfire(0.8, seed + 6, 1800, 0.5)
    return _hangar(mix(shift, (charge, 0.1)), 0.6, 0.25, 4500, 0.7)


@recipe('boss/nine_tails_shot', level=BOSS, variants=2)
def nine_tails_shot(d, seed):
    # 光の矢: 砲口から狐火の弾が放たれる
    pew = sine(glide(2000, 500, 0.3, 0.6)) * perc(0.3, 0.003, 0.15) * 0.5
    burst = bandpass(white(0.3, seed), glide(2500, 800, 0.3), 1.5) * perc(0.3, 0.002, 0.1)
    return _hangar(mix(pew, burst, thump(90, 0.2, 0.3, seed + 1) * 0.5, _foxfire(0.4, seed + 2, 2000, 0.3)), 0.6, 0.25)


@recipe('boss/nine_tails_mortar', level=BOSS)
def nine_tails_mortar(d, seed):
    # 曲射: 重い打ち出しと、高く昇っていく弾
    launch = mix(thump(60, 0.4, 0.5, seed), impact(0.4, 70, seed + 1) * 0.5)
    climb = whoosh(1.0, 400, 2500, 2, seed + 2, 0.7) * 0.5
    return _hangar(mix(launch, (climb, 0.05)), 0.75, 0.3)


@recipe('boss/nine_tails_mortar_land', level=BOSS)
def nine_tails_mortar_land(d, seed):
    # 曲射の弾が落ちる: 空から落ちる光の筋と、床ではじける狐火
    fall = whoosh(0.35, 3000, 600, 2, seed, 0.5) * 0.5
    burst = mix(impact(0.6, 60, seed + 1, 0.2), _foxfire(0.6, seed + 2, 1400, 0.6))
    return _hangar(mix(fall, (burst, 0.3)), 0.75, 0.3)


@recipe('boss/nine_tails_beam', level=BIG)
def nine_tails_beam(d, seed):
    # 床を薙ぐ光線: 鋭く立ち上がる光の帯が、床をなめて焦がしていく
    D = 1.4
    # 焦げる音は細かいパチパチを詰めるとジジジという電気のうなりに聞こえるので、炎のようにゆらぐシューという音とまばらなはぜにする
    beam = bandpass(_soft_noise(D, seed), glide(1800, 900, D), 1.0) * env([(0, 0), (0.04, 1), (1.1, 0.7), (D, 0)], D)
    tone = (sine(glide(1100, 700, D)) + sine(glide(1650, 1050, D)) * 0.4) * env([(0, 0), (0.04, 1), (D, 0)], D) * 0.2
    burn = _foxfire(D, seed + 1, 1100, 0.5) * env([(0, 0), (0.12, 1), (1.1, 0.8), (D, 0)], D) * 0.5
    return _hangar(mix(beam, tone, burn, thump(70, 0.3, 0.4, seed + 2) * 0.5), 0.75, 0.3)


@recipe('boss/nine_tails_foxfire', level=BOSS)
def nine_tails_foxfire(d, seed):
    # 狐火: 火の玉がいくつも灯って、ふわりと漂い出す
    lights = mix(*[(_foxfire(0.7, seed + i, 1200 + 200 * i, 0.6), 0.12 * i) for i in range(5)])
    breath = whoosh(1.0, 300, 1200, 1.5, seed + 9, 1.2) * 0.4
    return _hangar(mix(lights, breath), 0.85, 0.35, 4000, 1.0)


@recipe('boss/nine_tails_orb', variants=2)
def nine_tails_orb(d, seed):
    # 狐火が消える・当たる: 小さくはじけて、すうっと消える
    return _hangar(mix(_foxfire(0.4, seed, 1600, 0.8), thump(150, 0.12, 0.6, seed + 1) * 0.4), 0.6, 0.25)


@recipe('boss/nine_tails_rays_charge', level=BIG)
def nine_tails_rays_charge(d, seed):
    # 必殺技「光砲」の溜め（約 1.8 秒）: 尾の砲口が次々に開き、狐火が一点へ吸い込まれていく
    D = 1.8
    opens = mix(*[(mix(clank(1500 + 120 * i, 0.12, seed + i) * 0.15, _ceramic(seed + 20 + i, 2600, 0.2) * 0.4), 0.12 * i) for i in range(9)])
    inhale = whoosh(D, 3000, 400, 2, seed + 30, 1.5)[::-1] * 0.5
    swell = riser(D, 80, 1200, seed + 31, 0.2) * 0.5
    return _hangar(mix(opens, inhale, swell, _foxfire(D, seed + 32, 1400, 0.6)), 0.85, 0.35, 3500, 1.0)


@recipe('boss/nine_tails_rays_fire', level=BIG)
def nine_tails_rays_fire(d, seed):
    # 光砲を放つ: 何本もの光の柱が一度に走り、低い衝撃が部屋を満たす
    D = 2.0
    beams = mix(*[(bandpass(white(D, seed + i), 900 + 350 * i, 1.4) * env([(0, 0), (0.03, 1), (D, 0)], D) * 0.4, 0.02 * i) for i in range(5)])
    tone = (sine(440, D) + sine(660, D) + sine(990, D)) * env([(0, 0), (0.05, 1), (D, 0)], D) * 0.12
    return _hangar(mix(boom(2.0, 40, seed + 9, 0.5) * 0.9, beams, tone), 0.9, 0.35, 3000, 1.5)


@recipe('boss/nine_tails_rays_hum', level=BOSS)
def nine_tails_rays_hum(d, seed):
    # 光砲を照らしている間のうなり（1 秒ごとに鳴らす）
    D = 1.1
    body = (sine(330 * (1 + 0.01 * lfo(9, D))) + sine(495, D) * 0.5 + sine(660, D) * 0.25) * env([(0, 0), (0.1, 1), (0.9, 1), (D, 0)], D)
    return mix(body * 0.4, bandpass(pink(D, seed), 1500, 1.5) * env([(0, 0), (0.1, 1), (D, 0)], D) * 0.5)


@recipe('boss/nine_tails_scorch', level=-24, variants=2)
def nine_tails_scorch(d, seed):
    # 光線が床を焦がす: ジュッと焼ける音が、なめらかにふくらんで消える。光線の数だけ重なって鳴るので、
    # 細かいパチパチ（重なるとジジジという電気のうなりになる）は使わず、炎のようにゆらぐ音とまばらなはぜにする
    D = 0.6
    sear = bandpass(_soft_noise(D, seed), glide(2200, 1200, D), 0.8) * env([(0, 0), (0.06, 1), (0.25, 0.6), (D, 0)], D) * 0.5
    burn = _foxfire(D, seed + 1, 1000, 0.7)
    return mix(sear, burn)


@recipe('boss/nine_tails_well', level=BOSS)
def nine_tails_well(d, seed):
    # 重力井戸を構える: 印が固まり、重い引力がゆっくり唸りはじめる
    D = 1.6
    pull = sine(glide(80, 45, D)) * env([(0, 0), (0.4, 1), (D, 0.6)], D) * 0.6
    swirl = bandpass(brown(D, seed), glide(300, 120, D), 1.5) * (0.6 + 0.4 * lfo(3, D)) * 0.8
    return _hangar(mix(pull, swirl, _gravity_bell(440, 1.6, seed + 1, 0.4) * 0.4), 0.85, 0.35, 2500, 1.0)


@recipe('boss/nine_tails_well_crush', level=BIG)
def nine_tails_well_crush(d, seed):
    # 重力井戸がつぶれる: 吸い込まれて、一点で押しつぶされる
    suck = whoosh(0.6, 3000, 150, 2, seed, 0.5)[::-1] * 0.6
    return _hangar(mix(suck, (impact(0.9, 40, seed + 1, 0.3), 0.55), (sub_drop(1.0, 70, 22) * 0.7, 0.55)), 0.85, 0.3)


@recipe('boss/nine_tails_bell', level=BOSS)
def nine_tails_bell(d, seed):
    # 重力鈴を鳴らす（技ごとに高さを変えて鳴らす）
    return _hangar(_gravity_bell(660, 2.0, seed), 0.85, 0.35, 4000, 1.2)


@recipe('boss/nine_tails_bell_ready', level=BOSS)
def nine_tails_bell_ready(d, seed):
    # 鈴を構える: 鈴がかすかに震え、小さく鳴りはじめる
    trem = fit(_bell(990, 1.0, seed, 0.5), 1.0) * (0.6 + 0.4 * lfo(11, 1.0)) * 0.5
    return _hangar(mix(trem, _ceramic(seed + 1, 3000, 0.4) * 0.3), 0.8, 0.3, 4500, 0.9)


@recipe('boss/nine_tails_bell_wave', level=BIG)
def nine_tails_bell_wave(d, seed):
    # 鈴の衝撃波: 両手の鈴を振り下ろす低い一打と、床を走る波
    wave = whoosh(1.0, 1200, 200, 1.5, seed + 2, 0.6) * 0.6
    return _hangar(mix(_gravity_bell(330, 2.0, seed, 1.5), thump(45, 0.5, 0.3, seed + 1), (wave, 0.1)), 0.85, 0.35, 3000, 1.2)


@recipe('boss/nine_tails_tail_break', level=BOSS)
def nine_tails_tail_break(d, seed):
    # 尾がちぎれる: 留め具がはじけ、房が崩れて床に散らばる
    snap = mix(clank(900, 0.3, seed) * 0.5, highpass(white(0.05, seed + 1), 1500) * perc(0.05, 0.001, 0.02))
    spill = _rattle(0.8, seed + 2, 18, 2000) * 0.7
    return _hangar(mix(snap, (spill, 0.05), (thump(70, 0.3, 0.4, seed + 3) * 0.6, 0.4)), 0.7, 0.3)


@recipe('boss/nine_tails_stagger', level=BOSS)
def nine_tails_stagger(d, seed):
    # よろめく: 体がきしみ、装甲がぶつかり合う
    return _hangar(mix(impact(0.5, 70, seed, 0.5) * 0.7, _rattle(0.5, seed + 1, 10, 1800) * 0.5, servo(0.4, 200, 90, seed + 2) * 0.3), 0.7, 0.3)


@recipe('boss/nine_tails_purge', level=BIG)
def nine_tails_purge(d, seed):
    # パージ: 尾と裾の装甲がいっせいに外れ、火花と破片が落ちる
    blast = mix(boom(1.6, 45, seed, 0.5), impact(0.8, 60, seed + 1, 0.6) * 0.6)
    pieces = mix(*[(clank(500 + 200 * (i % 5), 0.3, seed + 10 + i) * 0.25, 0.12 + 0.07 * i) for i in range(10)])
    return _hangar(mix(blast, pieces, (_rattle(1.2, seed + 30, 20, 1800) * 0.5, 0.1)), 0.85, 0.3, 3000, 1.2)


@recipe('boss/nine_tails_mask_break', level=BOSS)
def nine_tails_mask_break(d, seed):
    # 狐面が割れる: 陶磁が割れる鋭い音と、破片が散る音
    crack = mix(_ceramic(seed, 1500, 0.4), highpass(crackle(0.2, 300, seed + 1, 0.003), 2000) * 0.8)
    return _hangar(mix(crack, (_rattle(0.6, seed + 2, 14, 1600) * 0.6, 0.03)), 0.7, 0.3, 5000, 0.8)


@recipe('boss/nine_tails_field_up', level=BOSS)
def nine_tails_field_up(d, seed):
    # 力場が立ち上がる: 床から光の壁が伸びあがって閉じる
    rise = riser(1.4, 100, 900, seed, 0.3) * 0.6
    body = (sine(110, 1.6) + sine(165, 1.6) * 0.5) * env([(0, 0), (1.2, 1), (1.6, 0)], 1.6) * 0.3
    return _hangar(mix(rise, body, (thump(55, 0.4, 0.3, seed + 1) * 0.6, 1.3)), 0.85, 0.35, 3000, 1.0)


@recipe('boss/nine_tails_field_down', level=BOSS)
def nine_tails_field_down(d, seed):
    # 力場が消える: 光の壁がほどけて沈む
    return _hangar(mix(riser(1.2, 900, 120, seed, 0.3) * 0.6, whoosh(1.2, 2500, 300, 1.5, seed + 1, 0.8) * 0.35), 0.85, 0.35, 3000, 1.0)


@recipe('boss/nine_tails_death', level=BIG)
def nine_tails_death(d, seed):
    # 倒れる: 最後の狐の声が細く消え、鈴が一度だけ鳴って、狐火が散っていく
    cry = _fox_cry(1.6, 520, seed, 1.2, 0.3) * env([(0, 1), (1.6, 0.3)], 1.6) * 0.7
    return _hangar(mix(cry, (_gravity_bell(990, 3.0, seed + 1, 0.5) * 0.6, 1.0), (_foxfire(2.5, seed + 2, 1000, 0.6), 0.8)), 0.95, 0.4, 3000, 2.0)


@recipe('boss/nine_tails_shield', level=BOSS)
def nine_tails_shield(d, seed):
    # 盾の尾を組む: 重い房が前へ回って次々に噛み合い、内側に膜が張って低く唸る
    swing = whoosh(0.5, 180, 1400, 1.3, seed, 1.1) * 0.6
    locks = mix(*[(_ceramic(seed + 10 + i, 1300 + 90 * i, 0.12, 0.9) * 0.6, 0.18 + 0.05 * i) for i in range(6)])
    D = 1.3
    film = (lowpass(brown(D, seed + 30), 260) * 1.2 + bandpass(_soft_noise(D, seed + 31), 900, 1.0) * 0.3) \
        * env([(0, 0), (0.45, 0), (0.6, 1), (1.0, 0.7), (D, 0)], D)
    return _hangar(mix(swing, locks, film, (thump(70, 0.3, 0.3, seed + 2) * 0.5, 0.45)), 0.6, 0.25, 4000, 0.8)


@recipe('boss/nine_tails_shield_reflect', level=BOSS, variants=2)
def nine_tails_shield_reflect(d, seed):
    # はね返す: 盾の陶磁が硬く打たれ、膜がはじけて、跳ね返った物が風を切って戻っていく
    clash = lowpass(_ceramic(seed, 850, 0.075, 0.8), 2800)
    back = whoosh(0.19, 1550, 460, 1.2, seed + 1, 0.6)
    return _hangar(mix(clash, thump(110, 0.15, 0, seed + 2) * 0.45, (back * 0.75, 0.023)), 0.5, 0.18, 2400, 0.25)
