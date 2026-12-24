"""ファウンドリの巻上機・油圧系と、ウォーデンの青い刃・胸の砲。"""
import numpy as np

from bank import recipe, machine, BOSS, BIG
from dsp import t_axis, sine, fm, rng, fade, mix, env, glide, lfo, crackle, echo
from resonance import coil, noise, hiss, decay, blow, strike, shards, rush, focus, jet, pitched


@machine('foundry.drone', -23)
def idling(d, seed):
    rotor = coil(d, seed, 54, 1 / 3, 2.01)
    belt = noise(d, seed + 1, 318, 735) * (.055 + .024 * lfo(7, d))
    return rotor + belt + .077 * fm(324, .5, .6, d)


@recipe('foundry.emerge', level=BOSS)
def winch(_, seed):
    # 64 tick まで降下し、残り16 tick で単眼が開く。初回の tick から再生。
    d = 3.36
    t = t_axis(d)
    speed = np.sin(np.pi * np.minimum(t / 3.2, 1)) ** .74
    f = 29 + 38 * speed + 1.7 * sine(3, d) + .24 * noise(d, seed, 2, 28)
    motor = np.tanh(fm(f, 4, 1.6) * .65 + sine(2 * f) * .83 + sine(3.07 * f) * .32)
    body = motor * .42 + .26 * noise(d, seed + 1, 54, 167) + .085 * noise(d, seed + 2, 490, 1840)
    parts = [fade(body * (.24 + .76 * speed), .12, .19)]
    for i, ratio in enumerate([7.9, 8.1]):
        cable = sine(f * ratio, phase=.62 * sine(f * 1.3)) * .15 + noise(d, seed + i, 760, 1950) * .09
        parts.append(fade(cable * speed ** .6, .2, .25))
    for at, strength in [(0, .72), (3.08, .91), (3.185, 1)]:
        latch = mix(strike(seed, 163, .15) * .55, (strike(seed, 392) * .31, .026), blow(seed, 68, .19) * .6)
        parts.append((latch * strength, at))
    # 単位時間あたりの歯の数は降下速度に比例する。
    r = rng(seed)
    for i, u in enumerate(np.linspace(.05, .95, 31)):
        at = 3.2 * np.arccos(1 - u * 2) / np.pi
        tooth = strike(seed + i, r.normal(502, 14), .026)
        parts.append((tooth * (.245 + .08 * (i % 3 == 0)), at))
        parts.append((hiss(.08, seed + i, 830, 5700, .012) * .29, at + .012))
    f = env([(0, 149), (.17, 317), (.46, 326), (.55, 326), (.71, 312)], .76)
    iris = fm(f, 1.495, 1.6) * .18 + sine(f * .5) * .2 + noise(.76, seed, 820, 2420) * .105
    parts.extend([(hiss(.76, seed, 480, 4700, .14) * .43, 3.19), (fade(iris, .16, .19), 3.24)])
    return pitched(mix(*parts), .9)


@recipe('foundry.online', level=-17)
def online(_, seed):
    ping = fade(fm(652, 968 / 652, .57, .092), .007, .026) * .34
    return mix(blow(seed, 47, .24) * .47, strike(seed, 325, .18) * .17, ping, (ping, .107))


@recipe('foundry.hurt', variants=3)
def cage(_, seed):
    f = rng(seed).uniform(147, 193)
    return mix(blow(seed, f / 2, .09), strike(seed, f), (strike(seed, f * 3, .06) * .44, .034),
               (rush(.28, seed, 1190, 380) * .35, .03))


@recipe('foundry.arm_aim')
def track(_, seed):
    return mix(focus(1.58, seed, 95, 1.28) * .59, (rush(.8, seed, 375, 1406) * .3, .12),
               (strike(seed, 441, .065), .955), (strike(seed, 660, .093) * .55, 1.02))


@recipe('foundry.arm_grab', level=BOSS)
def grab(_, seed):
    return mix(blow(seed, 77, .102), strike(seed, 363), (strike(seed, 242) * .6, .041),
               (hiss(.38, seed, 760, 5730, .093) * .41, .072), (rush(.58, seed, 195, 1530), .12))


@recipe('foundry.press_aim')
def press_warning(_, seed):
    # 床の影が濃くなる26 tick。鉄板の衝突は別に再生する。
    t = t_axis(.32)
    warn = (fm(508, 846 / 508, .66, .32) + .43 * sine(254, .32)) * decay(t, .096, .009)
    pulse = mix((warn * .47, .02), strike(seed, 311, .061) * .19)
    f = env([(0, 174), (.69, 241), (.81, 262), (1.05, 136)], 1.05)
    piston = sine(f, phase=.9 * sine(46, 1.05)) * .22 + noise(1.05, seed, 110, 610) * .42
    return mix(pulse, (pulse, .31), (pulse, .62), (fade(piston, .4, .06), .25),
               (rush(.54, seed, 2700, 120) * .64, .76))


@recipe('foundry.press_slam', level=BIG, punch_db=3)
def press_slam(_, seed):
    t = t_axis(.82)
    plate = np.tanh(hiss(1.65, seed, 140, 680, .19) * 1.5 + hiss(1.65, seed + 1, 43, 119, .29)
                    + hiss(1.65, seed + 2, 1100, 7800, .079))
    lift = fade(sine(112 + 225 * t, phase=1.9 * sine(62, .82)), .11, .34) * .215
    release = noise(.82, seed, 980, 4900) * decay(t, .23, .05) * .42
    return pitched(mix(plate * .92, blow(seed, 49, .31) * 1.88, strike(seed, 124, .43) * .88,
                       (strike(seed, 249, .27) * .72, .018), (strike(seed, 722, .23) * .29, .054),
                       (shards(seed, 28, .67, 260, 1823) * .258, .01),
                       hiss(1.65, seed + 3, 37, 163, .345) * 1.4,
                       (strike(seed, 345, .36, (1, 1.011, 2.33, 3.612)) * .48, .01),
                       (lift + release, .27), (strike(seed, 163, .1) * .38, .69),
                       (strike(seed, 349, .096) * .29, .73)), .7)


@recipe('foundry.conveyor_warn')
def reverse_signal(_, seed):
    chirp = fade(fm(946, 2, .41, .136), .009, .058)
    return mix(*[(chirp, i * .3) for i in range(4)], rush(1.2, seed, 413, 1550) * .21)


@recipe('foundry.conveyor_flip')
def reverse(_, seed):
    return mix(rush(.46, seed, 840, 123), (blow(seed, 84, .108), .19),
               (shards(seed, 13, .36, 226, 800) * .27, .18), (rush(.53, seed, 110, 643), .24))


@recipe('foundry.laser_aim')
def welding_aim(_, seed):
    return mix(focus(1.8, seed, 118, 2.5), crackle(1.8, 72, seed) * .23, (strike(seed, 788) * .32, 1.42))


@recipe('foundry.laser_fire', level=-17)
def welding(_, seed):
    return fade(jet(2.4, seed, 129, 9) + crackle(2.4, 284, seed) * .42, .012, .08)


@recipe('foundry.print')
def print_line(_, seed):
    head = rush(.23, seed, 320, 1585)
    return mix(head, (head[::-1], .165), (strike(seed, 585, .045) * .37, .18), (blow(seed, 111, .08), .385))


@recipe('foundry.line_break')
def drive_fails(_, seed):
    return mix(strike(seed, 272, .16), shards(seed, 16, .37, 260, 1050) * .26,
               fade(fm(glide(414, 33, .79), 2.23, 1.9), .02, .4) * .61)


@recipe('foundry.enrage', level=BOSS)
def overdrive(_, seed):
    siren = fade(fm(214 + 35 * lfo(2.5, 1.6), 1.502, 2.1), .2, .32)
    return mix(siren, blow(seed) * .93, (blow(seed, 58) * .95, .4), (rush(1.4, seed, 110, 1830), .27))


@recipe('foundry.dying', level=BOSS)
def rundown(_, seed):
    t = t_axis(2.15)
    f = 31 + 112 * (1 - t / 2.15) ** 1.6
    friction = noise(2.15, seed, 382, 2490) * (.24 + .17 * sine(f * .25))
    return mix(fade(fm(f, 3.01, 2) + friction, .07, .19),
               *[(strike(seed + i, 281 - 9 * i, .095) * .48, .012 * i * i) for i in range(13)])


@recipe('foundry.death', level=BIG)
def cage_falls(_, seed):
    return mix(blow(seed, 57, .47), strike(seed, 136, .38), hiss(1.9, seed, 73, 741, .29),
               (shards(seed, 56, 1.23, 146, 1200) * .47, .045), (blow(seed, 77, .145) * .36, .48))


# ウォーデンは低い D を刃と胸の砲に通す。
@machine('horizon_warden.drone', -22)
def reactor(d, seed):
    return coil(d, seed, 36.705, .5, 1.502) + .11 * sine(146.82, d) + .073 * noise(d, seed, 271, 690)


@recipe('horizon_warden.ambient', level=-24, variants=3)
def guard(_, seed):
    f = rng(seed).uniform(66, 79)
    return mix(fade(fm(f * (1 + .05 * lfo(.42, 3.2)), 1.502, 1.72), .93, 1.61),
               (rush(2.57, seed, 164, 671) * .34, .25))


@recipe('horizon_warden.emerge', level=BIG)
def ignition(_, seed):
    return mix(focus(5.75, seed, 36.7, 2.1), (rush(3.44, seed, 92, 671) * .56, .46),
               *[(strike(seed + i, 147 * (i + 1), .31) * .32, .52 + .75 * i) for i in range(6)],
               (blow(seed, 48, .44), 4.82))


@recipe('horizon_warden.phase', level=BOSS)
def plates(_, seed):
    return mix(blow(seed, 62, .22), hiss(.81, seed, 340, 6380, .137),
               (shards(seed, 29, .66, 296, 1842) * .4, .017), (rush(.84, seed, 1980, 174), .08))


@recipe('horizon_warden.hurt', variants=3)
def armor(_, seed):
    f = rng(seed).uniform(226, 280)
    return mix(strike(seed, f, .101), blow(seed, 103, .061), (strike(seed, 2.71 * f, .065) * .47, .017))


@recipe('horizon_warden.melee')
def melee(_, seed):
    # 通常攻撃は命中時に呼ばれる。構えの音は入れない。
    return mix(blow(seed, 83, .094), rush(.24, seed, 1690, 219), strike(seed, 586, .103) * .53)


@recipe('horizon_warden.sweep', level=BOSS, punch_db=2)
def crescent(_, seed):
    # 振りかぶりの始点で呼ばれる。12 tick 後に刃が走り、次の4 tick で横切る。
    t = t_axis(.63)
    arm = sine(73 + 84 * t, phase=1.4 * sine(31, .63)) * .32 + noise(.63, seed, 154, 490) * .27
    f = env([(0, 2250), (.09, 1530), (.15, 643), (.27, 308), (.82, 271)], .85)
    edge = (fm(f, .505, 2.22) * .44 + noise(.85, seed + 1, 1810, 9300) * .26) * decay(t_axis(.85), .16, .017)
    return mix(arm * np.sin(np.pi * t / .63), strike(seed, 296, .13) * .29, rush(.61, seed, 233, 2060) * .34,
               (rush(.632, seed + 2, 1560, 95) * 1.05, .424), (edge, .56), (blow(seed, 66, .18), .645),
               (strike(seed, 878, .28, (1, 1.39, 2.31, 4.17)) * .24, .64),
               (strike(seed, 586, .4, (1, 1.495, 2.49, 4.1)) * .23, .714),
               (rush(.54, seed, 700, 185) * .23, .84), (strike(seed, 181) * .14, 1.04))


@recipe('horizon_warden.beam_charge', level=-17)
def lock(_, seed):
    # 30 tick で照準が止まり、40 tick で白い芯が走る。
    t = t_axis(2)
    power = env([(0, 0), (.092, .42), (.96, .60), (1.53, .86), (1.86, 1), (1.962, 0)], 2)
    coils = noise(2, seed, 1350, 6100) * .068 + noise(2, seed + 1, 63, 185) * .14
    for side in [-1, 1]:
        f = 73.41 * 2 ** (2.97 * t / 2 + side * .014)
        coils += fm(f, 1.502, 1.7) * .18 + sine(.5 * f) * .21 + noise(2, seed + side, 310, 1710) * .09
    return mix(coils * power, (strike(seed, 587.3, .13) * .43, 1.5), (strike(seed, 880, .095) * .27, 1.57),
               *[(strike(seed + i, 1200 + i * 63, .036) * .105, .07 + .15 * i) for i in range(13)])


@recipe('horizon_warden.beam_fire', level=BIG, punch_db=2)
def piercing(_, seed):
    t = t_axis(1.55)
    f = 67 + 276 * np.exp(-t / .075) + 33 * np.exp(-t / .51)
    x = sine(f, phase=2.5 * sine(3.01 * f) + .36 * noise(1.55, seed, 170, 850))
    arc = np.tanh(1.48 * x + noise(1.55, seed + 1, 150, 1400) * .64) + .37 * noise(1.55, seed, 1300, 6300)
    arc *= env([(0, 0), (.003, 1), (.09, .78), (.385, .74), (.417, .34), (.65, .09), (1.2, 0)], 1.55)
    start = sine(1460 * np.exp(-t / .094) + 127, phase=1.7 * sine(310, 1.55))
    return mix(arc, start * decay(t, .18) * .57, blow(seed, 48, .26) * 1.35,
               (rush(.64, seed, 1920, 165) * .48, .295), (strike(seed, 291, .24) * .32, .41))


@machine('horizon_warden.laser_loop', -18)
def cutting(d, seed):
    return jet(d, seed, 73.41, .667) + .19 * crackle(d, 313, seed)


@recipe('horizon_warden.grip', level=BOSS)
def grip(_, seed):
    return mix(rush(.53, seed, 1840, 116), (strike(seed, 114, .27), .227), (blow(seed, 52, .31), .25),
               (fade(fm(glide(294, 73, .77), 1.5, 1.79), .025, .32) * .47, .27))


@recipe('horizon_warden.bolt_hit')
def bolt(_, seed):
    return mix(blow(seed, 104, .068), hiss(.29, seed, 1024, 5300, .047), strike(seed, 880, .089) * .48)


@recipe('horizon_warden.shockwave', level=BIG, punch_db=3)
def shockwave(_, seed):
    return mix(blow(seed, 45, .4), strike(seed, 147, .37) * .61, (rush(.85, seed, 1080, 86), .017),
               (hiss(1.4, seed, 92, 1500, .28) * .79, .1), (blow(seed, 57, .21) * .46, .32))


@recipe('horizon_warden.death', level=BIG)
def shutdown(_, seed):
    body = fade(fm(glide(147, 31, 3.53, 1.7), 1.5, 2.23), .06, .32)
    return mix(body * .57, echo(strike(seed, 294, .36), .37, .59, 5),
               (shards(seed, 34, 1.06, 130, 620) * .21, .55), (blow(seed, 47, .35), 1.57),
               (rush(1.75, seed, 130, 2037), 2.70), (shockwave(None, seed) * .78, 4.50))
