"""九尾。白い装甲は硬質な磁器、狐火は揺れる細い倍音、素顔の重力鈴は舌の跳ね返りを伴う。"""
import numpy as np

from bank import machine, recipe, BOSS, BIG
from dsp import t_axis, sine, fm, rng, mix, fade, glide, lfo, crackle, env, echo
from resonance import coil, noise, hiss, decay, strike, blow, rush, shards, focus, jet, CERAMIC, CRYSTAL, pitched


def _tile(seed, f, release=.13):
    return strike(seed, f, release, CERAMIC)


def _flame(d, seed, f):
    drift = f * (1 + .012 * lfo(3.7, d) + .007 * noise(d, seed, 2, 14))
    return (.3 * sine(drift) + .13 * sine(drift * 1.503) + .32 * noise(d, seed + 1, 675, 3660)
            + .21 * crackle(d, 39, seed + 2)) * (.68 + .16 * lfo(5.1, d) + .08 * lfo(11, d))


@machine('nine_tails.drone', -26)
def hovering(d, seed):
    return coil(d, seed, 51.91, .5, 1.5) + _flame(d, seed, 830.61) * .078


@recipe('nine_tails.ambient', level=-29, variants=3)
def tassels(_, seed):
    r = rng(seed)
    return mix(fade(_flame(3.55, seed, r.uniform(611, 830)), .79, 1.34), rush(3.1, seed, 920, 295) * .62,
               *[(_tile(seed + i, 1108 + 42 * i, .072) * .339, r.uniform(.49, 2.91)) for i in range(5)])


@recipe('nine_tails.hurt', level=-21, variants=3)
def fracture(_, seed):
    return mix(blow(seed, 133, .068), _tile(seed, rng(seed).uniform(540, 704), .085),
               (shards(seed, 7, .14, 1260, 3370, CERAMIC) * .31, .012))


@recipe('nine_tails.emerge', level=BOSS)
def ignition(_, seed):
    # 48 tick で tail_ready、60 tick で awaken と bell が重なる。
    sparks = [(_tile(seed + i, 415 * 2 ** (i / 9), .174) * .39, .55 + .182 * i) for i in range(9)]
    return mix(fade(_flame(2.91, seed, 554), .66, .31), rush(2.4, seed, 155, 1270) * .63,
               (focus(1.44, seed, 103.8, 2.25), 1.42), *sparks)


def _call(seed, d, f):
    # 鳴き始めは息、途中で裏返り、鳴き終わりに下がる。
    pitch = env([(0, .61), (.13 * d, 1.15), (.34 * d, 1.37), (.46 * d, 1.08),
                 (.54 * d, 1.19), (d, .49)], d)
    pitch *= f * (1 + .023 * lfo(9.7, d) + .008 * noise(d, seed, 2, 17))
    voice = fm(pitch, 1.997, .89) + .32 * sine(pitch * .498) + .21 * noise(d, seed + 1, 710, 2270)
    return fade(voice, .075, d * .51)


@recipe('nine_tails.awaken', level=BOSS)
def awaken(_, seed):
    return mix(blow(seed, 72, .18), (echo(_call(seed, .84, 421), .136, .32, 3), .057),
               (rush(.67, seed, 500, 2116) * .49, .12))


@recipe('nine_tails.cry', level=-16)
def cry(_, seed):
    return mix(rush(.71, seed, 180, 1900), (_call(seed, .86, 494) * .71, .03),
               (_tile(seed, 830, .19) * .53, .33))


@recipe('nine_tails.tail_ready', level=-17)
def ready(_, seed):
    return mix(*[(_tile(seed + i, 554 * 1.16 ** i, .061) * (.64 + .1 * i), .042 * i) for i in range(5)],
               rush(.37, seed, 461, 2130) * .6, (strike(seed, 269, .06) * .62, .26))


@recipe('nine_tails.sweep', level=BOSS, variants=2, punch_db=2)
def sweep(_, seed):
    f = rng(seed).uniform(1360, 1830)
    return mix(rush(.35, seed, f, 150), (blow(seed, 84, .12), .079), (_tile(seed, 830) * .43, .053),
               (rush(.4, seed + 1, 942, 360) * .46, .151))


@recipe('nine_tails.slam', level=BIG, punch_db=2.7)
def slam(_, seed):
    # 叩きつけの3 tick 後に床の輪が広がる。
    return mix(blow(seed, 49, .28) * 1.61, _tile(seed, 277, .18), hiss(.58, seed, 152, 1600, .138),
               (shards(seed, 16, .41, 550, 1960, CERAMIC) * .24, .022), (rush(.74, seed, 1103, 72), .15))


@recipe('nine_tails.dash', level=BOSS)
def dash(_, seed):
    return mix(focus(.65, seed, 104, 2.1), (rush(.43, seed, 2420, 160) * 1.17, .522),
               (blow(seed, 75, .127), .659), (shards(seed, 9, .162, 640, 1550, CERAMIC) * .23, .73))


@recipe('nine_tails.lance', level=BOSS, punch_db=2)
def thrust(_, seed):
    # 三連は 6, 16, 26 tick に本体が一発ずつ鳴らす。先端の打音を頭に置く。
    t = t_axis(.45)
    f = 130 + 1360 * np.exp(-t / .04)
    edge = hiss(.45, seed, 1100, 6750, .044) * .5 + sine(f, phase=1.3 * sine(276, .45)) * decay(t, .102) * .51
    return mix(edge, blow(seed, 77, .113) * .83, rush(.215, seed, 2260, 272) * .81,
               *[(_tile(seed + i, 987.77 * (1.16 - i * .184), .042) * .24, i * .024) for i in range(4)],
               (_tile(seed, 987.77) * .325, .014), (rush(.266, seed + 1, 510, 1430) * .32, .112))


@recipe('nine_tails.lodged', level=BOSS, variants=2)
def stuck(_, seed):
    return mix(blow(seed, 73, .17), strike(seed, 207, .24), (_tile(seed, 622, .31), .022),
               (shards(seed, 11, .41, 151, 719) * .4, .031))


@recipe('nine_tails.cannon')
def cannon(_, seed):
    return mix(focus(.37, seed, 208, 1.7), *[(_tile(seed + i, 830 - 103 * i, .044) * .55, .059 * i)
                                            for i in range(5)], (blow(seed, 102, .064) * .42, .31))


@recipe('nine_tails.shot', level=-17, variants=2)
def shot(_, seed):
    return mix(blow(seed, 112, .061), hiss(.199, seed, 1300, 6300, .026),
               fade(fm(glide(1930, 379, .172, .53), 1.503, .94), .003, .097), _tile(seed, 1244, .069) * .51)


@recipe('nine_tails.mortar', level=BOSS)
def mortar(_, seed):
    return mix(blow(seed, 73, .121), (rush(.46, seed, 217, 1780), .024),
               (fade(fm(glide(918, 431, .74), 1.49, .38), .035, .52) * .47, .029))


@recipe('nine_tails.mortar_land', level=-17)
def shell(_, seed):
    return mix(blow(seed, 69, .13), hiss(.39, seed, 173, 2410, .112), _tile(seed, 415, .091),
               (shards(seed, 9, .19, 673, 2620, CERAMIC) * .26, .018))


@recipe('nine_tails.beam', level=BOSS)
def floor_beam(_, seed):
    return mix(blow(seed, 88, .107), fade(jet(1.1, seed, 138.59, 2.27), .009, .046),
               rush(1.09, seed, 1770, 263) * .42, (_tile(seed, 622, .1) * .44, 1.095))


@recipe('nine_tails.foxfire')
def foxfire(_, seed):
    return mix(fade(_flame(1.77, seed, 830.61), .25, .54), (rush(.62, seed, 193, 920), .07),
               *[(_tile(seed + i, 622 * 1.13 ** i, .107) * .24, .85 + .15 * i) for i in range(5)])


@recipe('nine_tails.orb', level=-20, variants=2)
def orb(_, seed):
    return mix(blow(seed, 97, .095), fade(_flame(.34, seed, 1109), .012, .22),
               hiss(.43, seed, 806, 5200, .094) * .66)


@recipe('nine_tails.scorch', level=-28, variants=2)
def contact(_, seed):
    return mix(hiss(.32, seed, 970, 8200, .072), crackle(.25, 133, seed) * .58, rush(.25, seed, 466, 131) * .63)


@recipe('nine_tails.rays_charge', level=BOSS)
def focus_rays(_, seed):
    # 上昇の鳴き声の後、14 tick で標的を固定して 36 tick で点火。
    return mix(focus(1.10, seed, 103.8, 2.02), *[(_tile(seed + j, f, .083) * .205, j * .034)
                                                 for j, f in enumerate([415, 554, 622, 830, 1108])])


@recipe('nine_tails.rays_fire', level=BIG)
def ignition_blast(_, seed):
    t = t_axis(.88)
    flare = noise(.88, seed, 185, 2320) * .82 + noise(.88, seed, 3000, 7900) * .4
    flare += sine(200 + 974 * np.exp(-t / .1), phase=1.35 * sine(146, .88)) * .56
    return mix(blow(seed, 47, .31) * 1.2, _tile(seed, 415, .36) * .37, flare * decay(t, .156))


@machine('nine_tails.rays_hum', -20)
def rays(d, seed):
    # 命中面の焦げる音は別の発音点で鳴る。ここでは5本の発振の干渉を残す。
    beams = sum(jet(d, seed + j * 7, 103.8 * (1 + .008 * (j - 2)), .7 + j * .25) for j in range(5))
    pressure = noise(d, seed, 160, 1200) * (.19 + .044 * lfo(.833, d) + .035 * lfo(22, d))
    return beams * .34 + pressure + .063 * noise(d, seed, 1540, 8730)


@recipe('nine_tails.well', level=-17)
def trap(_, seed):
    return mix(focus(1.08, seed, 59, 2.93, 1.49), _tile(seed, 831, .241) * .34,
               (rush(.74, seed, 116, 1433) * .51, .33))


@recipe('nine_tails.well_crush', level=BIG)
def crush(_, seed):
    return mix(blow(seed, 45, .248), rush(.4, seed, 1330, 82), _tile(seed, 416, .195) * .62,
               hiss(.62, seed, 222, 1950, .081) * .7)


def _bell(seed, f):
    # 金属の殻の主振動に、わずかに高い振動が混ざる。舌は複数回跳ね返る。
    t = t_axis(1.88)
    r = rng(seed)
    x = np.zeros_like(t)
    modes = [(1, 1, .55), (1.005, .32, .39), (1.51, .22, .44), (2.013, .52, .45), (2.752, .24, .19),
             (3.83, .24, .22), (5.39, .167, .19), (6.33, .114, .091), (8.5, .094, .067)]
    for ratio, strength, release in modes:
        x += sine(f * ratio * (1 + .009 * np.exp(-t / .021)), phase=r.uniform(0, 6.28)) * strength * decay(t, release, .0019)
    taps = [(_tile(seed + i, f * r.uniform(2.5, 3.5), .046) * .139 * (1 - i * .112), at)
            for i, at in enumerate([0, .011, .031, .068, .137, .212])]
    return mix(x * .39, (x * .115, .083), sine(f / 4, 1.88) * decay(t, .234, .01) * .31,
               hiss(.51, seed, 2450, 8900, .086) * .23, *taps)


@recipe('nine_tails.bell', level=-18)
def bell(_, seed):
    # 連鈴の三打は本体が 1.15、1.43、0.74 倍で鳴らす。
    return _bell(seed, 554.36)


@recipe('nine_tails.bell_ready', level=-22)
def quiver(_, seed):
    return mix(rush(.51, seed, 510, 1910) * .4, (_tile(seed, 1320, .058) * .39, .043),
               (strike(seed, 1108, .083, CRYSTAL) * .21, .188))


@recipe('nine_tails.bell_wave', level=BOSS)
def wave(_, seed):
    return pitched(mix(_bell(seed, 415.3), (_bell(seed + 1, 1108.73) * .45, .013),
                       (rush(.96, seed, 910, 118) * .49, .045)), .72)


@recipe('nine_tails.bell_impact', level=BOSS)
def resonance(_, seed):
    return mix(blow(seed, 49, .291), hiss(.54, seed, 110, 810, .123),
               (blow(seed, 71, .14) * .46, .18))


@recipe('nine_tails.tail_break', level=BOSS)
def split(_, seed):
    return mix(_tile(seed, 370, .21), blow(seed, 74, .168), hiss(.354, seed, 1370, 7710, .081),
               (shards(seed, 21, .43, 616, 2200, CERAMIC) * .52, .046))


@recipe('nine_tails.stagger')
def stagger(_, seed):
    return mix(fade(fm(glide(554, 83, .84), 1.96, .62), .025, .35),
               (shards(seed, 15, .56, 280, 735, CERAMIC) * .46, .051), (blow(seed, 75, .18), .31))


@recipe('nine_tails.purge', level=BOSS)
def shedding(_, seed):
    return mix(blow(seed, 54, .27), rush(.65, seed, 2360, 207), hiss(.77, seed, 1490, 7300, .13),
               (shards(seed, 34, 1.12, 294, 1140, CERAMIC) * .49, .023))


@recipe('nine_tails.mask_break', variants=2)
def mask(_, seed):
    return mix(_tile(seed, 988, .104), _tile(seed + 1, 1020, .081), hiss(.25, seed, 1280, 9010, .039),
               (shards(seed, 17, .29, 1430, 3260, CERAMIC) * .46, .018))


@recipe('nine_tails.field_up', level=BOSS)
def boundary(_, seed):
    return mix(blow(seed, 64, .16), rush(1.15, seed, 117, 2210),
               (focus(.95, seed, 138, 2), .06), (_tile(seed, 554, .29), 1.05))


@recipe('nine_tails.field_down')
def release(_, seed):
    return mix(_tile(seed, 554, .25), fade(fm(glide(554, 57, 1.24), 2.005, .86), .017, .54),
               (rush(.89, seed, 1447, 158), .26))


@recipe('nine_tails.death', level=BOSS)
def extinguish(_, seed):
    return mix(blow(seed, 71, .167), rush(.82, seed, 713, 2130),
               fade(_flame(1.77, seed, 622), .03, 1.21), (echo(_tile(seed, 1108, .19), .163, .61, 4) * .47, .09))


@recipe('nine_tails.shield', level=BOSS)
def interlock(_, seed):
    return mix(*[(_tile(seed + i, 880 - i * 73, .064) * .71, .028 * i) for i in range(9)],
               (blow(seed, 74, .151), .232), rush(.34, seed, 1130, 173) * .49)


@recipe('nine_tails.shield_reflect', level=-17, variants=2)
def deflect(_, seed):
    return mix(_tile(seed, rng(seed).uniform(625, 780), .155), blow(seed, 123, .057),
               (rush(.24, seed, 314, 2100) * .79, .058), (strike(seed, 1244, .089, CRYSTAL) * .51, .044))
