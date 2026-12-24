"""工場と道具。連続音には機構固有の動きを残し、手前の単発音に音量を譲る。"""
import numpy as np

from bank import recipe, machine, BOSS, LOOP
from dsp import (SR, bandpass, bubbles, crackle, echo, env, fade, fm, glide, highpass,
                 lfo, lowpass, mix, partials, perc, sine, t_axis, white)
from instruments import hum, pulses, thump, whoosh


def _air(d, seed, low, high):
    """帯域の違う風・摩擦音の大きさを揃える。"""
    x = lowpass(highpass(white(d, seed), low), high)
    return x / max(1e-9, np.std(x))


def _clack(f, d, seed):
    """留め具を打つ。短い擦過音と、板の厚みで変わる不揃いな部分音。"""
    metal = partials(f, (1, 1.46, 2.35, 2.73, 3.71, 5.13),
                     (d / 4, d / 5, d / 7, d / 9, d / 12, d / 16), d,
                     (1, .69, .45, .38, .28, .17), seed)
    scrape = _air(d, seed + 1, 930, 4900) * perc(d, .001, .041)
    return fade(metal + .22 * scrape, .0008, .008)


def _vent(d, seed, low=690, high=4100):
    return _air(d, seed, low, high) * perc(d, .022, d, 3.6)


def _drive(d, f, seed, teeth=0):
    """加速・減速する減速機。回転角から歯の当たる時刻を逆算する。"""
    t = t_axis(d)
    speed = np.sin(np.pi * t / d) ** .76
    hz = f * (.76 + .24 * speed + .012 * lfo(7.2, d))
    motor = fm(hz, 2.01, .69) + .39 * sine(3.01 * hz)
    mesh = 1 + .27 * sine(.38 * hz)
    x = (.34 * motor + .37 * _air(d, seed, 190, 1290) * mesh) * speed
    if teeth:
        for i, k in enumerate(np.linspace(.04, .96, teeth)):
            pos = int(np.arccos(1 - 2 * k) / np.pi * len(t))
            tooth = _clack(480 + 56 * (i % 3), .053, seed + i)
            x[pos:pos + len(tooth)] += .78 * tooth[:len(x) - pos]
    return x


def _wash(d, seed, f, turns):
    """回転体の風。軸と吸気口の共鳴を別々に揺らす。"""
    rate = turns / LOOP
    pulse = lfo(rate, d)
    blades = lfo(5 * rate, d, phase=.6 * pulse)
    friction = _air(d, seed, 85, 750) * (.38 + .07 * pulse + .025 * blades)
    return friction + .72 * hum(f, d, seed=seed) + .12 * sine(2 * f + .8 * blades)


# 加工ライン。反復する動作の周期はループ長の約数にする。

@machine('kiln_running', level=-29)
def kiln(d, seed):
    draft = _air(d, seed, 64, 300) * (.64 + .11 * lfo(.5, d) + .05 * lfo(5.5, d))
    embers = highpass(crackle(d, 14, seed + 1, .013), 1240)
    return draft + .18 * _air(d, seed + 2, 320, 1500) + 1.75 * embers


@machine('compressor_running')
def compressor(d, seed):
    # ラムが進み、受けに当たってから弁が開く。帰りは軽く止める。
    stroke = mix(.43 * _drive(.47, 138, seed, 7),
                 (thump(72, .38, .12, seed), .47), (_clack(231, .29, seed), .49),
                 (.27 * _vent(.37, seed + 1), .56), (.29 * _drive(.42, 167, seed + 2), .86),
                 (.44 * _clack(360, .13, seed + 3), 1.28))
    return .22 * _wash(d, seed, 58, 4) + pulses(d, 1.5, lambda _: stroke, .12)


@machine('electrolyzer_running', level=-29)
def electrolyzer(d, seed):
    small = bubbles(d, 93, seed, 470, 1380) * (.6 + .24 * lfo(2, d))
    large = bubbles(d, 17, seed + 1, 168, 420)
    return .19 * _air(d, seed + 2, 220, 2040) + .22 * hum(100, d) + small + large


@machine('archive_terminal_running', level=-31)
def archive_terminal(d, seed):
    # 読み出しヘッドの短い往復と不規則なデータの粒。
    seek = mix(_drive(.098, 394, seed), (.53 * _clack(945, .046, seed), .095),
               (.62 * _drive(.072, 323, seed + 1), .16))
    reads = bandpass(crackle(d, 32, seed + 2, .008), 1480, 2.8)
    return .53 * _wash(d, seed, 119, 9) + reads + pulses(d, 1, lambda _: .38 * seek, .57)


@machine('precision_assembler_running', level=-29)
def precision_assembler(d, seed):
    move = mix(_drive(.28, 242, seed), (_clack(770, .14, seed), .3),
               (.54 * _vent(.16, seed, 1800, 4300), .38), (_drive(.25, 183, seed + 2), .63),
               (.63 * _clack(341, .13, seed + 4), .89))
    return .28 * _wash(d, seed, 77, 5) + pulses(d, 1.2, lambda _: move, .12)


@machine('catalytic_reactor_running', level=-29)
def catalytic_reactor(d, seed):
    stir = _air(d, seed, 140, 520) * (.43 + .13 * lfo(2.5, d))
    foam = lowpass(bubbles(d, 45, seed + 1, 143, 700), 1000)
    gas = _air(d, seed + 2, 970, 2550) * (.09 + .08 * lfo(.5, d))
    return stir + foam + gas


@machine('cooling_tower_running', level=-26)
def cooling_tower(d, seed):
    # 霜の帯がコアを昇り、格子から蒸気が膨らむ。
    frost = _air(d, seed, 1250, 3700) * (.13 + .041 * lfo(2.4, d))
    steam = _air(d, seed + 1, 240, 1150) * (.44 + .11 * lfo(1.44, d))
    return frost + steam + .62 * _wash(d, seed + 2, 51, 1)


@machine('particle_accelerator_running', level=-25)
def accelerator(d, seed):
    # AcceleratorRenderer の軌道を光が40 tickで一周する。
    pass_by = (.5 + .5 * lfo(.5, d)) ** 4
    approach = 505 + 84 * lfo(.5, d, phase=np.pi / 2)
    beam = (.44 * sine(approach) + .37 * _air(d, seed, 530, 2150)) * pass_by
    return _wash(d, seed + 1, 74, 6) + beam + .16 * fm(149, 2, pass_by, d)


@machine('entanglement_synthesizer_running', level=-30)
def entanglement(d, seed):
    # 二つの帯が交互に強まり、同じ周波数に寄っていく。
    drift = lfo(1 / LOOP, d)
    pair = sine(245 - drift * 17) * (.20 + .09 * drift) + sine(245 + drift * 17) * (.20 - .09 * drift)
    return pair + .31 * _air(d, seed, 136, 710) + .15 * hum(61.25, d, seed=seed)


@machine('laser_cooler_running', level=-29)
def laser_cooler(d, seed):
    coolant = _air(d, seed, 210, 1000) + .26 * _air(d, seed + 1, 1400, 3900)
    scan = fm(457 + 36 * lfo(1.5, d), .5, .42) * (.5 + .4 * lfo(3, d))
    return .46 * coolant + .26 * scan + .39 * hum(84, d, seed=seed)


@machine('echo_resonator_running', level=-30)
def echo_resonator(d, seed):
    # 胴の減衰音が何度か跳ね返る。
    pulse = fade(partials(293, (1, 2.01, 4.94), (.38, .22, .093), 1, (1, .48, .2), seed), .055, .08)
    returns = echo(pulse, .21, .53, 3)
    return .32 * _air(d, seed, 138, 512) + pulses(d, 2, lambda _: returns, .22)


@machine('degenerate_compactor_running', level=-26)
def compactor(d, seed):
    # 大型の万力。左右から締め込み、負荷が抜けるまで軸がきしむ。
    strain = fm(glide(137, 81, .98), 2.06, 1.36) * np.sin(np.pi * t_axis(.98) / .98)
    cycle = mix(.57 * _drive(1.42, 117, seed, 14), (.32 * strain, .5),
                (thump(50, .68, .06, seed), 1.46), (.72 * _clack(163, .61, seed), 1.48),
                (.42 * _vent(.69, seed + 2, 320, 1510), 1.52), (.31 * _drive(.62, 136, seed + 3), 2.11))
    return .33 * _wash(d, seed, 67, 2) + pulses(d, 3, lambda _: cycle, .14)


@machine('casimir_cavity_running', level=-29)
def casimir(d, seed):
    bend = lfo(1 / 3, d) + .08 * lfo(17, d)
    plates = sine(118 + bend) + .63 * sine(119.5 - bend) + .31 * sine(352 + 2 * bend)
    return .43 * plates + .42 * _air(d, seed, 160, 510)


@machine('time_crystal_incubator_running', level=-31)
def time_crystal(d, seed):
    # 響きの立ち上がりと減衰を鏡合わせにする。
    ring = fade(partials(494, (1, 1.51, 2.04, 4.88), (.34, .22, .16, .09), 1.12,
                         (1, .6, .32, .14), seed), .026, .1)
    growth = mix(ring[::-1], (ring, 1.12))
    return .7 * _wash(d, seed, 123, 4) + pulses(d, 3, lambda _: .58 * growth, .21)


@machine('singularity_encapsulator_running', level=-28)
def encapsulator(d, seed):
    vacuum = _air(d, seed, 88, 650) * (.27 + .13 * lfo(2 / 3, d))
    shutter = mix(_vent(.46, seed + 1, 240, 1850)[::-1], (_clack(233, .22, seed + 2), .46))
    return vacuum + .34 * fm(73, 1.5, 1, d) + pulses(d, 1.5, lambda _: .86 * shutter, .49)


# 発電・蓄電・場の保持

@machine('thermoelectric_generator_running', level=-31)
def thermoelectric(d, seed):
    fins = _air(d, seed, 138, 680) * (.47 + .056 * lfo(.5, d))
    return fins + .44 * hum(98, d, seed=seed) + .06 * sine(391, d)


@machine('cryogenic_turbine_running', level=-28)
def turbine(d, seed):
    blades = sine(408 + .9 * lfo(17, d)) * (.13 + .046 * lfo(17, d))
    spray = _air(d, seed, 920, 3050) * (.18 + .054 * lfo(17, d))
    return _wash(d, seed + 1, 68, 17) + blades + spray


@machine('quantum_heat_engine_running', level=-29)
def heat_engine(d, seed):
    hot = .5 + .5 * lfo(2, d)
    cold = 1 - hot
    gas = _air(d, seed, 140, 720) * (.33 + .23 * hot)
    return gas + .27 * fm(85 + 5 * cold, 2, cold) + .21 * _air(d, seed + 1, 800, 2190) * cold


@machine('smes_cell_running', level=-31)
def smes(d, seed):
    coil = hum(60, d, (1, 2, 4, 6), (.7, 1, .28, .12), .001, seed)
    return coil + .33 * _air(d, seed, 122, 435) + .11 * sine(239, d)


@machine('muon_collector_running', level=-30)
def muon(d, seed):
    # 検出器の散発的な短いパルス。
    counts = crackle(d, 13, seed, .018)
    return .48 * _wash(d, seed + 1, 88, 5) + 1.6 * bandpass(counts, 1260, 1.5)


@machine('worldline_anchor_running', level=-30)
def anchor(d, seed):
    field = fm(81, 1.5, .58 + .29 * lfo(.5, d), d)
    return .38 * field + .49 * _air(d, seed, 114, 487) + .17 * sine(162, d)


@machine('advanced_worldline_anchor_running', level=-29)
def advanced_anchor(d, seed):
    rings = sum(sine(f + lfo(.5, d, phase=i * 2.09)) for i, f in enumerate((77, 154, 231)))
    return .25 * rings + .4 * _air(d, seed, 75, 369) + .13 * _air(d, seed + 1, 527, 1210)


@recipe('advanced_worldline_anchor_embed')
def embed(d, seed):
    pull = _vent(.28, seed, 240, 1970)[::-1]
    return mix(.36 * pull, (_clack(236, .26, seed), .24), (thump(62, .62, .12, seed), .26),
               (.34 * fm(glide(411, 81, .78, .45), 1.51, .83) * perc(.78, .02, .78), .28))


@machine('inertial_stabilizer_running', level=-30)
def stabilizer(d, seed):
    bearing = sine(132 + 1.4 * lfo(4, d))
    correction = _air(d, seed, 370, 1280) * (.22 + .11 * lfo(2 / 3, d))
    return .33 * bearing + correction + .31 * _air(d, seed + 1, 80, 274)


@machine('degenerate_furnace_running', level=-27)
def furnace(d, seed):
    # 加熱音だけを回す。上下のピストンの着弾はゲーム側が60 tickごとに別に鳴らす。
    heat = _air(d, seed, 52, 170) * (.57 + .09 * lfo(1 / 3, d))
    pipe = _air(d, seed + 1, 285, 970) * (.29 + .052 * lfo(.8, d))
    return heat + pipe + .47 * hum(58, d, seed=seed) + .46 * crackle(d, 37, seed + 2)


@recipe('degenerate_furnace_press', level=-21)
def furnace_press(d, seed):
    ram = mix(thump(53, .49, .18, seed), (.71 * _clack(157, .41, seed), .009),
              (.47 * _clack(271, .34, seed + 1), .027))
    return mix(ram, (.31 * _vent(.61, seed + 2, 130, 680), .014), (.13 * _vent(.56, seed + 3), .29))


@machine('shield_tower_running', level=-28)
def shield(d, seed):
    field = sine(110, d) + .48 * sine(220.5, d) + .22 * sine(329.5, d)
    arcs = highpass(crackle(d, 34, seed, .009), 1650) * (.5 + .45 * lfo(.5, d))
    return .36 * field + .44 * _air(d, seed + 1, 197, 1150) + .46 * arcs


@machine('tipler_cylinder_running', level=-26)
def tipler(d, seed):
    # 定速で24度/tick。ピッチ0.8で再生すると6秒分の10周が7.5秒になる。
    pass_by = (.5 + .5 * lfo(10 / LOOP, d)) ** 3
    wall = _air(d, seed, 132, 940) * (.35 + .38 * pass_by)
    return wall + .87 * _wash(d, seed + 1, 66, 10) + .21 * sine(201 + 4 * pass_by)


# ワームホールと貯蔵設備

@recipe('wormhole_generator_charge')
def wormhole_charge(d, seed):
    # 生成器は200 tick。一対の口に対応する二つの音が近づいて揃う。
    d = 10
    u = t_axis(d) / d
    pitch = 92 + 152 * u ** 2
    split = 48 * (1 - u) ** 2
    flicker = sine(1.5 + u ** 3 * 14)
    pair = fm(pitch + split, 1.5, .4 + .3 * flicker) + fm(pitch - split, 1.5, .48)
    pump = _air(d, seed, 66, 376) * (.49 + .19 * flicker)
    hiss = _air(d, seed + 1, 830, 3450) * .27 * u ** 4
    return fade((.46 * pair + pump + hiss) * (.18 + .82 * u), .12, .08)


@recipe('wormhole_generator_open', level=BOSS)
def wormhole_open(d, seed):
    wave = fm(glide(595, 74, .67, .43), 1.5, .83) * perc(.67, .003)
    edge = partials(367, (1, 1.998, 3.01, 4.5), (.49, .41, .15, .14), 1.48,
                    (1, .69, .3, .13), seed)
    return mix(wave, thump(52, .69, .12, seed), (.64 * edge, .042), (.52 * edge, .124),
               (.21 * _vent(1.36, seed + 2, 120, 975), .08))


@machine('wormhole_mouth_ambient', level=-26)
def mouth(d, seed):
    orbit = lfo(.5, d)
    breath = _air(d, seed, 124, 587) * (.34 + .08 * orbit)
    whirl = _air(d, seed + 1, 630, 1550) * (.17 - .074 * orbit)
    return breath + whirl + .31 * fm(73 + 2 * orbit, 1.5, .67 + .29 * lfo(1 / 3, d))


@machine('wormhole_stabilizer_running', level=-29)
def wormhole_stabilizer(d, seed):
    # 口の渦と同じ高さで、ずれを周期的に補正する。
    field = sine(73, d) + .6 * sine(146 + lfo(1, d)) + .19 * sine(293, d)
    clamp = .46 * _vent(.27, seed, 270, 1590)
    return .34 * field + .29 * _air(d, seed + 2, 113, 483) + pulses(d, 1.5, lambda _: clamp, .61)


@machine('halo_collector_running')
def halo(d, seed):
    sweep = .5 + .5 * lfo(1 / 3, d)
    glints = bandpass(crackle(d, 38, seed, .013), 1700, 1.9) * sweep
    return .7 * _wash(d, seed + 1, 64, 4) + glints + .17 * sine(252 + 35 * sweep) * sweep


@machine('containment_tank_running', level=-30)
def tank(d, seed):
    pressure = lfo(1 / LOOP, d)
    hull = _air(d, seed, 103, 275) * (.55 + .06 * pressure)
    return hull + .31 * sine(93 + pressure) + .12 * lowpass(bubbles(d, 11, seed + 1, 133, 411), 780)


@machine('suspension_reservoir_running', level=-29)
def suspension(d, seed):
    bob = lfo(.5, d)
    fluid = bubbles(d, 15, seed, 228, 629) * (.44 + .22 * bob)
    field = .28 * fm(122 + 4 * bob, 1.5, .38)
    return field + fluid + .34 * _air(d, seed + 2, 116, 450)


@machine('pasta_accumulator_running', level=-28)
def pasta(d, seed):
    # 薄板を幾層も押し重ねる。ピッチ0.76で再生。
    plates = mix(*[(_clack(429 - i * 41, .17, seed + i), .21 * i) for i in range(5)])
    ram = mix(.68 * _drive(1.24, 182, seed), (.91 * plates, .22),
              (thump(83, .36, .09, seed), 1.21), (.37 * _vent(.43, seed), 1.34))
    return .38 * _wash(d, seed + 7, 98, 12) + pulses(d, 2, lambda _: ram, .07)


@machine('tidal_spindle_running', level=-28)
def spindle(d, seed):
    tension = lfo(1, d)
    thread = _air(d, seed, 700, 2110) * (.21 + .065 * tension)
    spool = sine(311 + 18 * tension) * (.13 + .03 * lfo(14, d))
    guide = pulses(d, .5, lambda _: .41 * _clack(797, .076, seed), .23)
    return .72 * _wash(d, seed + 1, 79, 13) + thread + spool + guide


@machine('food_printer_running', level=-30)
def food_printer(d, seed):
    # 往復ごとに供給ポンプが少し進み、ノズルが高さを変える。
    feed = .21 * lowpass(bubbles(d, 29, seed, 217, 390), 850)
    head = mix(_drive(.35, 147, seed + 1), (.33 * _vent(.21, seed + 4), .14),
               (_drive(.42, 132, seed + 2), .41), (.46 * _clack(402, .085, seed + 3), .84))
    return feed + .23 * _wash(d, seed, 117, 7) + pulses(d, 1, lambda _: head, .05)


# 大型装置の始動と通知

@recipe('penrose_reactor_ignition', level=BOSS)
def ignition(d, seed):
    # PenroseReactorRenderer の目覚め、注入、崩壊。ジェット鍛造炉も同じ320 tick。
    d = 16
    t = t_axis(d)
    wake = np.minimum(t / 6, 1)
    inject = np.clip((t - 6) / 7.6, 0, 1)
    collapse = np.maximum(0, (t - 13.6) / 2.4)
    power = .25 * wake + .75 * inject
    # 12のポートが0.5秒ずつずれて灯る。圧力が抜ける音も少しずつ強める。
    ports = np.zeros_like(t)
    for index in range(12):
        start = int(index * .5 * SR)
        click = mix(_clack(233 + 21 * (index % 3), .31, seed + index),
                    (.3 * _vent(.41, seed + index, 410, 2170), .03))
        ports[start:start + len(click)] += (.35 + .018 * index) * click
    # 光が巡る三つのリングと中心の種。最後の2.4秒に回転数が急に増す。
    spin = sine(.76 + 3.7 * power ** 2 + 14 * collapse)
    orbit = 49 + 43 * power + 120 * collapse ** 2
    gyro = sum(fm(orbit * f, 2.01, .4 + .28 * spin) for f in (1, 1.504, 2.003))
    core = sine(47 + 7 * wake - 16 * collapse) * (.9 + .24 * spin)
    intake = _air(d, seed + 16, 66, 370) + .28 * _air(d, seed + 17, 510, 2490)
    intake *= (.19 + .28 * inject + .34 * collapse) * (1 + .15 * spin)
    rim = sine(327 + 390 * collapse + 1200 * collapse ** 4)
    plasma = .16 * fm(294 + 196 * inject + 7 * spin, 1.51, 1.2) * inject * (1 - collapse)
    x = ports + (.16 + .13 * power) * gyro + (.26 + .57 * power) * core + intake + .21 * rim * collapse + plasma
    return fade(x, .02, .075)


@recipe('probe_station_launch')
def launch(d, seed):
    exhaust = _air(1.28, seed, 97, 570) + .42 * _air(1.28, seed + 1, 940, 3760)
    rise = sine(glide(149, 699, 1.28, .8))
    jet = (.71 * exhaust + .45 * rise) * env([(0, 0), (.12, 1), (.38, .53), (1.28, 0)], 1.28)
    return mix(_clack(217, .22, seed), (.72 * _clack(401, .15, seed + 1), .054), (jet, .086))


@recipe('probe_station_return', level=-20)
def land(d, seed):
    brake = (.47 * sine(glide(426, 129, .5)) + .27 * _air(.5, seed, 390, 2350))
    return mix(fade(brake, .34, .11), (thump(78, .33, .23, seed), .48),
               (_clack(217, .26, seed), .50), (.49 * _clack(401, .18, seed + 1), .61))


@recipe('gravitational_wave_detector_ping', level=-21)
def detector(d, seed):
    # 合体直前に間隔が狭くなる重力波のチャープ。
    u = t_axis(.47) / .47
    chirp = fade(sine(117 + 88 * u + 754 * u ** 5) * (.29 + .71 * u), .021, .036)
    return mix(chirp, (.48 * _clack(935, .45, seed), .453), (.17 * chirp, .14))


@recipe('multiblock_formed')
def formed(d, seed):
    seat = mix(thump(81, .42, .19, seed), (_clack(244, .29, seed), .024))
    ready = partials(440, (1, 1.5, 2.005), (.24, .31, .13), .85, (1, .77, .44), seed)
    return mix(seat, (.63 * _clack(369, .23, seed + 2), .09), (.57 * ready, .144))


@machine('graviton_manipulator_active', level=-29)
def manipulate(d, seed):
    tension = lfo(2.5, d)
    return .52 * fm(82 + 4 * tension, 1.51, .54) + .38 * _air(d, seed, 123, 420)


@machine('graviton_manipulator_charge', level=-28)
def charge(d, seed):
    # 手元の音は MachineSounds がピッチを0.8から1.6へ上げる。
    buzz = fm(113, 2, .71 + .22 * lfo(4, d), d)
    return .42 * buzz + .19 * sine(226, d) + .36 * _air(d, seed, 220, 910)


@recipe('graviton_manipulator_throw')
def throw(d, seed):
    kick = .82 * fm(glide(287, 71, .41, .38), 1.51, .66) * perc(.41, .008)
    return mix(kick, thump(64, .27, .13, seed), (.51 * _vent(.34, seed + 1, 244, 1910), .04))


# 封印コンテナ。SealedContainerBlockEntity と SealedContainerRenderer の段取りに合わせる。

@recipe('sealed_container.denied', level=-22)
def denied(d, seed):
    recoil = fade(fm(249, 2, .97, .105), .008, .024)
    return mix(_clack(558, .12, seed), (.61 * recoil, .044), (.54 * recoil, .172))


@recipe('sealed_container.insert', level=-20)
def insert(d, seed):
    slide = _air(.124, seed, 617, 3200) * perc(.124, .034, .13, 2)
    return mix(.29 * slide, (_clack(558, .18, seed), .102), (thump(98, .12, .08, seed), .136))


@recipe('sealed_container.scan', level=-23)
def scan(d, seed):
    # 6〜26 tick、光の輪が蓋から底まで下がる。
    f = glide(787, 293, 1)
    line = fm(f, 1.5, .51 + .32 * lfo(9, 1))
    return fade(.45 * line + .17 * _air(1, seed, 790, 2930), .042, .095)


@recipe('sealed_container.unlock', level=-20)
def unlock(d, seed):
    # 26 tickから3 tickごとに四面の錠が外れる。
    return mix(*[(_clack(f, .22, seed + i), .15 * i) for i, f in enumerate((346, 391, 438, 524))])


@recipe('sealed_container.vent', level=-22)
def vent(d, seed):
    valve = _clack(291, .085, seed)
    mist = _vent(.59, seed + 1, 630, 4260) + .38 * _vent(.59, seed + 2, 173, 586)
    return mix(.67 * valve, (.56 * mist, .015))


@recipe('sealed_container.open', level=-21)
def open_lid(d, seed):
    # 24 tickの最初の3割で蓋が浮き、そのあと4枚が回りながら倒れる。
    plates = mix(*[(_clack(292 + 27 * i, .14, seed + i), i * .016) for i in range(4)])
    return mix(.72 * _drive(.36, 173, seed), (_drive(.836, 126, seed + 1, 9), .36),
               (.56 * plates, 1.15))


@recipe('sealed_container.rise', level=-22)
def rise(d, seed):
    stem = _drive(1, 181, seed, 7)
    light = sine(glide(416, 624, 1.19)) * env([(0, 0), (.88, .21), (1.19, 0)], 1.19)
    return mix(stem, light, (.65 * _clack(238, .17, seed + 1), .986))


@recipe('sealed_container.lock', level=-21)
def lock(d, seed):
    # 封印の4 tick目から鳴る。台が戻り、40 tick目の別音で錠がかかる。
    return mix(_drive(.6, 155, seed), (.76 * _drive(1.38, 119, seed + 1, 13), .4),
               (thump(82, .33, .12, seed), 1.77))


@recipe('gravity_boots.wall_jump', level=-20)
def wall_jump(d, seed):
    kick = thump(94, .17, .23, seed)
    thrust = sine(glide(177, 549, .19)) * perc(.19, .023, .23)
    return mix(kick, (.57 * _vent(.28, seed, 315, 2280), .014), (.42 * thrust, .022))


def _pocket(d, seed):
    opening = fm(glide(174, 429, d), 1.49, .59)
    return fade(.54 * opening + .29 * _air(d, seed, 245, 1670), d * .28, d * .58)


@recipe('dimensional_pocket.open', level=-22)
def pocket_open(d, seed):
    return mix(.53 * _clack(653, .18, seed), (_pocket(.36, seed + 1), .03))


@recipe('dimensional_pocket.close', level=-22)
def pocket_close(d, seed):
    return mix(_pocket(.26, seed)[::-1], (.76 * _clack(337, .17, seed + 1), .215))


# 放電と採取

@recipe('keraunos_tower.charge')
def tower_charge(d, seed):
    d = 2  # CHARGE_TICKS = 40
    u = t_axis(d) / d
    arcs = bandpass(crackle(d, 114, seed, .019), 2130, .95) * (1 + 2.2 * u)
    spin = sine(1 + 12 * u)
    field = fm(72 + 252 * u ** 2, 2.01, .84 + .46 * spin)
    coils = _air(d, seed + 1, 155, 885) * (.42 + .15 * spin)
    return fade((arcs + field + coils) * (.22 + .78 * u), .023, .074)


@recipe('keraunos_tower.discharge', level=BOSS)
def discharge(d, seed):
    # 12 tickのあいだ2 tickごとに枝が変わり、少し遅れて低い雷鳴が返る。
    forks = mix(*[(_vent(.18, seed + i, 440, 5700) / (1 + i), i * .1) for i in range(6)])
    roll = _air(1.66, seed + 6, 39, 217) * perc(1.66, .086, 1.66, 3.2)
    return mix(forks, thump(54, .48, .37, seed), (.92 * roll, .077), (.39 * roll, .32))


@recipe('keraunos_tower.mode', level=-23)
def mode(d, seed):
    return mix(_clack(432, .114, seed), (.59 * _clack(859, .133, seed + 2), .046))


@recipe('impact_generator.absorb', level=-24)
def absorb(d, seed):
    cell = fm(glide(162, 419, .235), 2.02, .83) * perc(.235, .01, .27)
    return mix(thump(105, .185, .13, seed), (.53 * cell, .021), (.27 * _vent(.15, seed), .043))


@recipe('deep_sea_collector.collect', level=-21)
def underwater(d, seed):
    pressure = lowpass(bubbles(.52, 73, seed, 182, 550), 780)
    crystal = partials(477, (1, 1.68, 3.14), (.28, .19, .08), .87, (1, .61, .2), seed)
    return mix(.58 * pressure, (crystal, .165), (.28 * thump(85, .39, .04, seed), .159))


@recipe('void_collector.collect', level=-22)
def void_dust(d, seed):
    dust = highpass(crackle(.41, 160, seed, .032), 1316) * perc(.41, .013)
    pull = whoosh(.51, 209, 1890, 1.9, seed + 1)
    return mix(dust[::-1], pull * 1.86, (.42 * _clack(646, .42, seed), .408))


@recipe('fulgurite.form')
def fulgurite(d, seed):
    sand = highpass(crackle(.58, 331, seed, .012), 731) * perc(.58, .011, .68)
    glass = partials(933, (1, 1.014, 1.72, 3.03), (.22, .25, .16, .095), .83,
                     (1, .57, .68, .36), seed)
    return mix(sand, .37 * _vent(.45, seed + 1, 1103, 4590), (.67 * glass, .077))


@recipe('ui.click', level=-24)
def click(d, seed):
    # 連打しても後ろに響きを残さないスイッチ。
    return mix(_clack(581, .056, seed), (.47 * _clack(868, .036, seed + 1), .013))


@recipe('blueprint_table.write', level=-22)
def blueprint(d, seed):
    # 読み取りヘッドが二度走り、記録済みのカードが戻る。
    write = mix(_drive(.15, 283, seed), .36 * bandpass(crackle(.15, 162, seed, .008), 2120, 1.6))
    return mix(write, (.81 * write[::-1], .169), (_clack(491, .16, seed + 1), .34),
               (.49 * _clack(982, .22, seed + 2), .406))
