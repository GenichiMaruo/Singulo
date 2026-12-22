"""遺構の投影器と記録結晶、重力の澱、最後の記録者。"""
import numpy as np

from bank import recipe, machine, BIG, BOSS
from dsp import t_axis, sine, fm, rng, mix, fade, echo, glide, lfo, crackle
from instruments import voices
from resonance import coil, noise, hiss, decay, strike, blow, rush, shards, focus, CRYSTAL, HALO, pitched


# 残響の番人。走査線と水晶の短い残響が対になる。
def _echo(seed, freq, release=.18):
    return echo(strike(seed, freq, release, CRYSTAL), .093, .33, 3)


@machine('echo_sentinel.drone', -25)
def projector(d, seed):
    line = fm(293.66, .502, .63, d) * (.08 + .039 * lfo(3, d))
    return coil(d, seed, 73.414, .667, 2.01) + line + .04 * noise(d, seed, 802, 2110)


@recipe('echo_sentinel.ambient', variants=3, level=-25)
def trace(_, seed):
    f = rng(seed).choice([294, 392, 440])
    return mix(fade(fm(f * (1 + .011 * lfo(5, 2.64)), 1.501, .51), .78, 1.55),
               (rush(2.73, seed, 1240, 241), .13), (_echo(seed, f * 2.01) * .41, 1.43))


@recipe('echo_sentinel.hurt', variants=3)
def dropout(_, seed):
    f = rng(seed).uniform(389, 571)
    t = t_axis(.38)
    glitch = fm(glide(f * 2, f / 2, .38), 1.96, 1.16) * (sine(43, .38) > -.23)
    return mix(_echo(seed, f, .065), glitch * decay(t, .14), hiss(.43, seed, 570, 6300, .06))


def _scan(seed, d, start, end):
    f = glide(start, end, d)
    flicker = .65 + .32 * np.tanh(5 * sine(glide(7, 28, d)))
    x = fm(f, 2.015, .7) + sine(2.01 * f) * .32 + noise(d, seed, 970, 5100) * .39
    return fade(x * flicker, .08, .19)


@recipe('echo_sentinel.emerge', level=BOSS)
def project(_, seed):
    return mix(rush(1.7, seed, 2600, 465) * .49, (_scan(seed, 3.84, 124, 587) * .48, .72),
               *[(_echo(seed + i, 293.66 * (i + 1), .12) * .45, .6 + i * .7) for i in range(6)])


@recipe('echo_sentinel.awake', level=BOSS)
def boot(_, seed):
    return mix(blow(seed, 82, .11), _echo(seed, 587.3), (_echo(seed + 1, 880, .22) * .62, .077))


@recipe('echo_sentinel.bolt')
def bolt(_, seed):
    return mix(fade(fm(glide(1620, 312, .164), 1.5, .9), .003, .098), rush(.17, seed, 1330, 360),
               _echo(seed, 988, .038) * .42)


@recipe('echo_sentinel.blink', variants=2)
def blink(_, seed):
    return mix(rush(.23, seed, 391, 3730), (rush(.21, seed + 1, 2811, 338) * .71, .099),
               (_echo(seed, 1174, .045) * .53, .104))


@recipe('echo_sentinel.strike_windup')
def draw(_, seed):
    return mix(focus(.6, seed, 196, 2.52), _echo(seed, 880, .076) * .27, rush(.58, seed, 680, 2900) * .31)


@recipe('echo_sentinel.strike', level=BOSS, punch_db=2)
def cut(_, seed):
    return mix(blow(seed, 83, .108), rush(.36, seed, 2410, 172), _echo(seed, 1174, .17) * .77,
               (hiss(.32, seed, 3170, 7500, .068), .034))


@recipe('echo_sentinel.lance_aim', level=-21)
def project_aim(_, seed):
    return mix(focus(1.2, seed, 147, 2.58), *[(_echo(seed + i, f, .05) * .27, at)
                                             for i, (at, f) in enumerate([(0, 587), (.55, 880), (.93, 1175)])])


@recipe('echo_sentinel.lance_fire', level=-17, punch_db=1.7)
def lance(_, seed):
    t = t_axis(.68)
    return mix(fm(185 + 1370 * np.exp(-t / .041), 1.502, 1.7) * decay(t, .19),
               blow(seed, 91, .18), hiss(.54, seed, 930, 7410, .106), _echo(seed, 1174, .22) * .52)


@recipe('echo_sentinel.circle_cast')
def seal(_, seed):
    return mix(_scan(seed, 1.49, 245, 492), (_echo(seed, 740, .105), .61),
               (_echo(seed + 1, 988, .1), 1.12))


@recipe('echo_sentinel.circle_erupt', level=BOSS)
def column(_, seed):
    return mix(blow(seed, 63), rush(.54, seed, 292, 3150), _echo(seed, 987.77) * .66,
               (shards(seed, 19, .42, 700, 2310, CRYSTAL) * .31, .14))


@recipe('echo_sentinel.summon')
def duplicate(_, seed):
    return mix(_echo(seed, 440, .18)[::-1], (rush(.73, seed, 170, 1780), .45), (_echo(seed, 659), 1.04))


@recipe('echo_sentinel.echo_vanish')
def disappear(_, seed):
    return mix(_scan(seed, .57, 1360, 140), _echo(seed, 493.88, .11) * .48, crackle(.38, 62, seed) * .31)


@recipe('echo_sentinel.death_unravel', level=-17)
def unravel(_, seed):
    # 45 tick で像が消える。54 tick の砕ける音は結晶から独立して鳴る。
    r = rng(seed)
    parts = [_scan(seed, 2.34, 229, 796) * .185]
    for i in range(41):
        u = i / 41
        d = .184 - .078 * u
        f = r.choice([587, 880, 1175, 1320, 1760, 2349])
        grain = sine(f * (1 + .04 * lfo(14, d))) * .6 + noise(d, seed + i, 1350, 6700) * .25
        parts.append((echo(grain * decay(t_axis(d), .033, .002), .119, .31, 1) * .227, 2.19 * u ** .89))
    return mix(*parts, (strike(seed, 1174, .144, CRYSTAL)[::-1] * .37, 1.896),
               (strike(seed, 880, .084, CRYSTAL) * .23, 2.21))


@recipe('echo_sentinel.death_shatter', level=BOSS, variants=3)
def crystal(_, seed):
    return mix(hiss(.65, seed, 1600, 10000, .074) * .62, hiss(.65, seed, 360, 2010, .043) * .45,
               blow(seed, 89, .141) * .7, (shards(seed, 51, .76, 1420, 4480, CRYSTAL) * .19, .02),
               *[(strike(seed + i, f, .31, CRYSTAL) * (.33 - i * .032), .011 * i)
                 for i, f in enumerate([740, 989, 1319, 1977, 2349])])


@recipe('echo_projector.power_down')
def power_down(_, seed):
    return mix(fade(fm(glide(586, 48, .79), .5, 1.4), .012, .42), crackle(.52, 47, seed) * .31,
               (_echo(seed, 196, .068), .51))


# 重力の澱。殻だけに乾いた石の音を使い、核の鼓動と分離する。
def _rubble(seed, n=12):
    return mix(shards(seed, n, .32, 143, 503) * .21, hiss(.57, seed, 167, 1350, .073),
               (blow(seed, 91, .076) * .59, .031))


@machine('gravity_remnant.drone', -22)
def mass(d, seed):
    return coil(d, seed, 44, .667, .5) + noise(d, seed + 1, 112, 640) * (.085 + .066 * lfo(1 / 3, d))


@recipe('gravity_remnant.pulse', level=-16)
def heartbeat(_, seed):
    # 脈を打つたびにゲーム側が音程を上げる。二つ目の弁の閉じる音までが一拍。
    t = t_axis(.415)
    y = fm(45 + 48 * np.exp(-t / .069), 1.96, .32)
    main = (np.tanh(1.73 * y) + .44 * y + noise(.415, seed, 83, 244) * .49) * decay(t, .089, .007)
    valve = (sine(69 + 70 * np.exp(-t / .04)) + .4 * noise(.415, seed, 100, 390)) * decay(t, .047, .003)
    return mix(main, (valve * .48, .083))


@recipe('gravity_remnant.ambient', level=-23, variants=2)
def breathing(_, seed):
    gap = rng(seed).uniform(.83, 1.43)
    return mix(rush(2.74, seed, 152, 319) * .38, (heartbeat(None, seed), .18),
               (heartbeat(None, seed + 1) * .67, gap + .18))


@recipe('gravity_remnant.emerge', level=BOSS)
def incubation(_, seed):
    return mix(focus(4.06, seed, 37, 1.7, 2.01), (rush(1.37, seed, 159, 740) * .44, 3.98),
               *[(heartbeat(None, seed + i) * .51, t) for i, t in enumerate([.19, 1.36, 2.27, 2.99, 3.47, 3.81])])


@recipe('containment_tank.crack', variants=3)
def crack(_, seed):
    return mix(hiss(.18, seed, 621, 4720, .018), strike(seed, 693, .087, CRYSTAL),
               (shards(seed, 9, .178, 1050, 2960, CRYSTAL) * .39, .017))


@recipe('containment_tank.shatter', level=BOSS)
def break_tank(_, seed):
    return mix(blow(seed, 58, .17), _rubble(seed), (shards(seed, 63, .94, 330, 4050, CRYSTAL) * .45, .044),
               hiss(1.18, seed, 1410, 7300, .15))


@recipe('gravity_remnant.hurt', variants=3)
def chip(_, seed):
    return mix(_rubble(seed, 5), strike(seed, rng(seed).uniform(141, 215), .08))


@recipe('gravity_remnant.debris_launch', level=BOSS)
def throw(_, seed):
    return mix(_rubble(seed), rush(.57, seed, 360, 1540), (blow(seed, 82, .16), .091))


@recipe('gravity_debris.impact', variants=3)
def land(_, seed):
    return mix(_rubble(seed, 16), blow(seed, rng(seed).uniform(62, 95), .13))


@recipe('gravity_remnant.shell_regrow')
def regrow(_, seed):
    return mix(_rubble(seed, 28)[::-1], rush(.74, seed, 1240, 213), (strike(seed, 153, .12), .66))


@recipe('gravity_remnant.lift', level=BOSS)
def lift(_, seed):
    return mix(focus(.89, seed, 42, 2.62), rush(.71, seed, 115, 930), blow(seed, 71, .097) * .51)


@recipe('gravity_remnant.slam', level=BIG)
def slam(_, seed):
    return mix(rush(.45, seed, 1570, 73), (blow(seed, 48, .31) * 1.53, .18),
               (_rubble(seed, 26), .21), (hiss(.94, seed, 33, 214, .16), .24))


@machine('gravity_remnant.well_loop', -19)
def accretion(d, seed):
    return (coil(d, seed, 47, 1.33, 1.495) + noise(d, seed + 2, 92, 460) * (.29 + .17 * lfo(.83, d))
            + fm(154 + 29 * lfo(.667, d), .51, 1.36) * .19)


@recipe('gravity_remnant.death_collapse', level=-16)
def collapse(_, seed):
    # 落石のあと、ゲーム側で鳴らす鼓動のための空間を空ける。50〜74 tick で音を絞り込む。
    t = t_axis(1.248)
    u = t / 1.248
    f = 51 * 2 ** (3.17 * u ** 1.88)
    core = fm(f, 1.49, 1.04) * .41 + noise(1.248, seed, 41, 296) * .38
    core += rush(1.248, seed, 220, 1390) * .27
    return mix(fade(mass(2.63, seed) * .46, .15, .25), rush(.63, seed, 482, 146) * .21,
               (_rubble(seed, 21) * .38, .46), (_rubble(seed + 1) * .32, .62),
               (fade(core * u ** .7, .065, .052), 2.39))


@recipe('gravity_remnant.death_implode', level=BIG, punch_db=2)
def implosion(_, seed):
    t = t_axis(.84)
    burst = mix(hiss(.84, seed, 280, 4700, .062) * .86, hiss(.84, seed, 4000, 9600, .03) * .36,
                sine(65 + 740 * np.exp(-t / .033), phase=.6 * sine(40, .84)) * decay(t, .143),
                (blow(seed, 46, .289) * 1.91, .013), rush(.39, seed, 630, 85) * .38)
    # GravityRemnant は閃光の2 tick 前に音を送る。
    return mix((burst, .10))


# 最後の記録者。金の輪は整数倍に近い響き、背後には息の混じる声。
def _choir(d, seed, vowel='o'):
    return fade(voices(d, [110, 164.81, 220.17, 329.63], vowel, seed, .43), d * .31, d * .46)


@machine('last_archivist.drone', -23)
def vigil(d, seed):
    return coil(d, seed, 55, .333, 1.503) + .21 * voices(d, [110, 165], 'u', seed, .17)


@recipe('last_archivist.ambient', level=-23, variants=3)
def whisper(_, seed):
    r = rng(seed)
    return mix(_choir(3.74, seed, r.choice(['u', 'i', 'o'])), (rush(2.47, seed, 1340, 514) * .11, .29),
               (strike(seed, r.uniform(540, 713), .51, HALO) * .13, .75))


@recipe('last_archivist.emerge', level=BOSS)
def awakening(_, seed):
    parts = [_choir(8.8, seed), focus(8.33, seed, 55, 2.01, 1.5) * .41]
    for i, f in enumerate((220, 330, 440, 554, 660, 880)):
        parts.append((strike(seed + i, f, .41, HALO) * .26, 1.62 + i * 1.02))
        parts.append((rush(1.08, seed + i, 183, 1150) * .19, 1.47 + i * 1.02))
    return mix(*parts)


@recipe('last_archivist.hurt', variants=3)
def halo_hit(_, seed):
    f = rng(seed).uniform(412, 458)
    return mix(strike(seed, f, .129, HALO), strike(seed + 1, f * 1.017, .16, HALO), blow(seed, 94, .097))


@recipe('last_archivist.phase', level=BOSS)
def wings(_, seed):
    return mix(blow(seed, 55, .34), (rush(.84, seed, 113, 1740), .018), (_choir(1.83, seed, 'a'), .096),
               *[(strike(seed + i, f, .23, HALO) * .43, .09 * i) for i, f in enumerate((220, 330, 440))])


@recipe('last_archivist.judgment_aim', level=-17)
def aim(_, seed):
    # 残り8 tickの照準固定でも1.8倍速で再生される。発射より前に二音とも鳴らす。
    return mix(focus(.68, seed, 147, 1.85), (strike(seed, 880, .077, HALO) * .42, .083),
               (strike(seed, 1320, .06, HALO) * .37, .25))


@recipe('last_archivist.judgment_fire', level=BOSS, punch_db=2)
def judgement(_, seed):
    return mix(blow(seed, 56, .305), hiss(.82, seed, 340, 5700, .135), rush(.45, seed, 3160, 89),
               strike(seed, 330, .4, HALO), (strike(seed, 880, .23, HALO) * .44, .09))


@recipe('last_archivist.verdict', level=-17)
def verdict(_, seed):
    return mix(rush(1.25, seed, 620, 177), *[(strike(seed + i, f, .18, HALO), i * .29)
                                             for i, f in enumerate([660, 554, 440, 330])])


@recipe('last_archivist.collapse', level=BOSS)
def drop(_, seed):
    return mix(blow(seed, 52, .144), rush(.36, seed, 1580, 117), (strike(seed, 220, .18, HALO), .08))


@recipe('last_archivist.recall', level=-17)
def recall(_, seed):
    return mix(_choir(1.9, seed, 'i'), echo(strike(seed, 493.88, .17, HALO), .226, .61, 5) * .48)


@recipe('last_archivist.nova_charge', level=BOSS)
def convergence(_, seed):
    # 50 tick の間に部分音のうなりが一点へ収束する。発光の直前だけ静かにする。
    d = 2.475
    u = t_axis(d) / d
    parts = [rush(d, seed, 160, 1800) * .204]
    for j, ratio in enumerate(HALO):
        f = 110 * ratio * (1 - ((j % 3) - 1) * .082 * (1 - u) ** 1.6 + .002 * lfo(4 + j * .13, d))
        tone = sine(f, phase=.11 * noise(d, seed + j, 6, 30))
        parts.append(fade(tone * (.25 + .75 * u ** 2), .43 + j * .16, .08) * .33 * ratio ** -.54)
    r = rng(seed)
    for j in range(31):
        f = r.choice([880, 989, 1109, 1320, 1760, 2217])
        parts.append((fade(strike(seed + j, f, .049, CRYSTAL)[::-1], .031, .017) * .092, r.uniform(.02, 2.16)))
    return mix(*parts)


@recipe('last_archivist.nova', level=BIG, punch_db=2.5)
def nova(_, seed):
    t = t_axis(1.92)
    parts = [blow(seed, 53, .394) * 1.31, hiss(1.92, seed, 600, 6500, .145) * .52,
             hiss(1.92, seed + 1, 210, 965, .254) * .66, hiss(1.92, seed, 5500, 10400, .187) * .144,
             (rush(.85, seed, 1800, 85) * .69, .13), (blow(seed, 42, .308) * .66, .507),
             (strike(seed, 880, .41, CRYSTAL) * .115, .557)]
    for j, f in enumerate([110, 165, 220, 330, 440, 555, 660, 880, 1320]):
        tone = sine(f * (1 + .024 * np.exp(-t / .327)), phase=.25 * sine(f * 2.005, 1.92))
        parts.append((tone * decay(t, .72 - j * .032, .006) * .48 / (1 + j * .29), j * .004))
    return mix(*parts)


@recipe('last_archivist.death', level=BIG)
def broken_halo(_, seed):
    return mix(blow(seed, 55, .39), strike(seed, 110, .88, HALO), (_choir(3.72, seed, 'a'), .07),
               *[(strike(seed + i, 880 / (i + 1), .43, HALO) * .58, .51 * i) for i in range(6)])


@recipe('last_archivist.dissolve', level=BOSS)
def dissolve(_, seed):
    return mix(_choir(1.92, seed, 'e'), (shards(seed, 48, 1.45, 555, 2217, HALO) * .21, .02),
               (rush(1.69, seed, 490, 2217) * .4, .14))


@recipe('last_archivist.inhale', level=BOSS)
def final_pull(_, seed):
    return pitched(mix(focus(2.77, seed, 47, 3.5), rush(2.76, seed, 104, 1880) * .42,
                       _choir(2.75, seed, 'u')[::-1]), 1.25)


@recipe('last_archivist.death_flash', level=BIG)
def afterglow(_, seed):
    return mix(blow(seed, 44, .5), rush(1.12, seed, 2130, 77), _choir(2.74, seed, 'a'),
               echo(strike(seed, 660, .58, HALO), .32, .55, 3))


@recipe('last_archivist.floor_fade')
def floor(_, seed):
    return mix(_scan(seed, .86, 590, 114) * .58, rush(.96, seed, 870, 167),
               (strike(seed, 330, .2, HALO) * .41, .146))


@recipe('guardian_core.awaken', level=BOSS)
def unseal(_, seed):
    return mix(strike(seed, 181, .27), focus(1.84, seed, 61, 2.4), (blow(seed, 51, .47), 1.74),
               (strike(seed, 543, .43, CRYSTAL) * .64, 1.766))


@recipe('vault.unseal')
def vault(_, seed):
    return mix(strike(seed, 231, .13), (strike(seed, 462, .14), .129),
               (rush(.85, seed, 1460, 114), .14), (blow(seed, 73, .19), .78))
