"""アンドロイド・輸送ドローン・警備設備。動作の節目を基準に、機構音と電気・光の音を重ねる。"""
import numpy as np

from bank import recipe, machine, BOSS, BIG
from dsp import (t_axis, rng, sine, fm, partials, pink, crackle, lowpass, highpass, bandpass,
                 env, perc, glide, lfo, mix, fade, drive)
from instruments import hum, thump
from resonance import CERAMIC, STEEL, noise


# 同じ材質は同じ振動モードを使い、部品の大きさと鳴りの長さで差を出す。
_EDGE = (1, 1.004, 1.49, 2.45, 3.08, 4.13)


def _ring(seed, base, dur, modes=STEEL):
    decays = [dur / (3.6 + i * 1.7) for i in range(len(modes))]
    x = partials(base, modes, decays, dur, [m ** -0.83 for m in modes], seed)
    return fade(x, 0.001, 0.018)


def _air(seed, dur, start, end, peak=0.35, q=1.7):
    """物が通り過ぎる風。最接近の瞬間を peak（全長に対する比）で決める。"""
    slide = bandpass(pink(dur, seed), glide(start, end, dur), q)
    level = env([(0, 0), (dur * peak, 1), (dur, 0)], dur)
    wind = noise(dur, seed + 51, max(76, min(start, end) * 0.52), min(6400, max(start, end) * 1.66))
    return (0.64 * slide / np.sqrt(np.mean(slide ** 2)) + 0.67 * wind) * (0.5 - 0.5 * np.cos(np.pi * level))


def _catch(seed, base):
    """ラッチの歯が弾かれ、筐体にぶつかって止まる。"""
    click = noise(0.06, seed, 1000, 5500) * perc(0.06, 0.001, 0.026)
    seat = noise(0.13, seed + 1, 235, 3140) * perc(0.13, 0.001, 0.083)
    return mix(click * 0.67, _ring(seed, base * 2.3, 0.11) * 0.65, (seat * 0.66, 0.019),
               (_ring(seed + 1, base, 0.16), 0.021), (thump(base * 0.53, 0.14, 0.08, seed) * 0.62, 0.022))


def _motor(seed, dur, start, end):
    """小さな歯車を通したサーボ。負荷に応じて歯の音の高さもいっしょに変わる。"""
    f = glide(start, end, dur) * (1 + 0.013 * lfo(8, dur))
    mesh = (0.72 + 0.28 * sine(f / 3)) * noise(dur, seed, 450, 2400)
    turns = fm(f, 2.02, 0.56) + 0.36 * sine(f * 3.005)
    return fade(turns * 0.58 + 0.81 * mesh + 0.35 * noise(dur, seed + 1, 82, 371), 0.035, 0.048)


def _signal(f, dur):
    """装置の操作音。ゲーム側で音程が倍近く上がっても刺さらない高さに抑える。"""
    index = 0.48 * perc(dur, 0.004, 0.15)
    return fade(fm(f, 2.005, index, dur) * perc(dur, 0.009, dur, 2.9), 0.002, 0.028)


# 充電・暮らし

@recipe('android.power_down')
def power_down(d, seed):
    fall = glide(398, 83, 0.56, 1.35)
    voice = fm(fall, 1.5, 0.37) * perc(0.56, 0.024, 0.56, 1.75)
    return mix(voice, _motor(seed, 0.62, 202, 56) * 0.4, (_catch(seed, 177) * 0.47, 0.574))


@recipe('android.charge_start')
def charge_start(d, seed):
    coil = fm(glide(127, 288, 0.45), 2, 0.55) * perc(0.45, 0.132, 0.32)
    return mix(_catch(seed, 281) * 0.7, (coil * 0.58, 0.032), (_signal(392, 0.17), 0.046),
               (_signal(523, 0.28), 0.153))


@recipe('android.charged')
def charged(d, seed):
    return mix(_signal(523, 0.21), (_signal(784, 0.48), 0.113), (_ring(seed, 392, 0.68, CERAMIC) * 0.63, 0.13))


@recipe('android.ring_inflate')
def inflate(d, seed):
    # 薄いゴムに空気が入り、栓が閉まってから弾む。
    body = sine(glide(141, 426, 0.46, 1.7)) * env([(0, 0), (0.31, 0.45), (0.46, 0)], 0.46)
    puff = _air(seed, 0.51, 1220, 3210, 0.17, 0.9)
    plug = fm(glide(365, 168, 0.114), 2, 0.17) * perc(0.114, 0.006, 0.11)
    return mix(puff * 0.54, body, (plug, 0.425), (plug * 0.27, 0.517))


@recipe('android.tend', level=-24, variants=3)
def tend(d, seed):
    # 葉先を分けて一本ずつ手入れする。
    r = rng(seed)
    leaves = [(_air(seed + i, r.uniform(0.085, 0.195), r.uniform(950, 2450), 4100, 0.28, 0.84)
               * r.uniform(0.18, 0.47), r.uniform(0.025, 0.36)) for i in range(6)]
    return mix(_motor(seed, 0.19, 219, 153) * 0.19, *leaves)


@recipe('android.sweep', level=-24, variants=3)
def sweep(d, seed):
    # 8 tick 間隔。低いピッチで鳴っても次の一掃きにかぶらない。
    r = rng(seed)
    strokes = _air(seed, 0.32, r.uniform(700, 1100), 2730, r.uniform(0.29, 0.62), 0.78)
    grains = highpass(crackle(0.32, 217, seed + 1), 600) * np.hanning(len(strokes))
    return strokes * 0.37 + grains * 0.85


@recipe('android.chatter', level=-22, variants=3)
def chatter(d, seed):
    # 母音に似た二つの共鳴帯で、短い電子声の口の開き具合を変える。
    r = rng(seed)
    syllables = []
    start = 0
    for i in range(r.integers(3, 6)):
        dur = r.uniform(0.075, 0.156)
        root = r.choice((294, 330, 392, 440, 494))
        f = glide(root, root * r.uniform(0.77, 1.33), dur)
        voice = fm(f, 1, 1.76 + 0.32 * lfo(8, dur)) + 0.08 * pink(dur, seed + i)
        tone = bandpass(voice, r.uniform(510, 940), 2) + bandpass(voice, 1620, 3) * 0.43
        syllables.append((fade(tone, 0.012, 0.033), start))
        start += dur + r.uniform(0.009, 0.045)
    return mix(*syllables)


@recipe('android.hum', level=-25)
def hum_note(d, seed):
    # 鼻歌の1音。口を閉じた「ん」: 倍音を絞った丸い声に、遅れて入るビブラートと、少しの息。高さは鳴らす側が決める。
    dur = 0.52
    vibrato = 1 + 0.007 * lfo(5.4, dur) * env([(0, 0), (0.16, 0), (0.34, 1), (dur, 1)], dur)
    f = glide(424, 440, dur, 0.35) * vibrato
    voice = sine(f) + 0.34 * sine(f * 2) + 0.11 * sine(f * 3) + 0.03 * sine(f * 5)
    breath = lowpass(pink(dur, seed), 900) * 0.05
    return (voice + breath) * env([(0, 0), (0.05, 0.85), (0.14, 1), (0.3, 0.72), (dur, 0)], dur)


# 銃型。小型銃の連射とレールガンで反動の重さを分ける。

@recipe('android.gunner_shot')
def pistol(d, seed):
    pulse = fm(glide(1370, 157, 0.124, 0.43), 1.64, 0.92) * perc(0.124, 0.001, 0.109)
    gas = noise(0.147, seed, 291, 3700) * perc(0.147, 0.002, 0.091)
    return mix(pulse, gas * 0.52, thump(118, 0.16, 0.3, seed), (_catch(seed + 1, 412) * 0.41, 0.064))


@recipe('android.railgun_assemble', level=-19)
def rail_assemble(d, seed):
    # AndroidRenderer の各部品の delay と飛行時間（6 tick）に合わせ、先台から銃口まで順に噛み合わせる。
    parts = [(0, 178), (2, 259), (3, 372), (4, 525), (5, 322), (6, 471), (7, 417), (8, 359), (9, 152)]
    locks = [(_catch(seed + i, f) * (0.48 if i < 9 else 1), (i + 6) / 20) for i, f in parts]
    return mix(_catch(seed + 10, 316) * 0.42, _air(seed, 0.39, 256, 1590, 0.57) * 0.24,
               (_motor(seed, 0.52, 196, 115) * 0.33, 0.19), *locks, (thump(76, 0.24, 0.2, seed), 0.775))


@recipe('android.railgun_charge', level=BOSS)
def rail_charge(d, seed):
    # コイルが灯るのは 6・12・19 tick、通常の照準固定は 17 tick。発射直前に磁場だけを絞る。
    dur = 1.30
    f = glide(74, 303, dur, 1.17)
    field = fm(f, 2.01, 1.5) + 0.66 * sine(f * 0.498) + 0.31 * sine(f * 4.04)
    field *= env([(0, 0), (0.26, 0.23), (0.81, 0.51), (1.18, 0.61), (1.25, 0)], dur)
    coils = [(_ring(seed + i, f, 0.29) * 0.49, tick / 20)
             for i, (tick, f) in enumerate(((6, 308), (12, 460), (19, 612)))]
    return mix(field, *coils, _air(seed, 1.26, 183, 1920, 0.89) * 0.28,
               (_signal(1232, 0.111) * 0.57, 0.85))


@recipe('android.railgun_fire', level=BIG, punch_db=2.4)
def rail_fire(d, seed):
    # 白い閃光と遅れて膨らむ低音。レールの長い鳴りを残す。
    t = t_axis(0.69)
    dart = fm(93 + 1220 * np.exp(-t / 0.043), 1.5, 1.08) * perc(0.69, 0.001, 0.53)
    report = noise(0.39, seed, 162, 4750) * perc(0.39, 0.002, 0.246)
    roll = noise(1.48, seed + 1, 43, 224) * perc(1.48, 0.056, 1.35)
    return mix(dart, report * 0.9, thump(54, 0.95, 0.21, seed) * 1.46, (roll * 0.81, 0.036),
               (_ring(seed, 232, 1.13, _EDGE) * 0.67, 0.016), (_ring(seed + 1, 348, 1.26, _EDGE) * 0.52, 0.038),
               (_air(seed + 3, 0.64, 1740, 131, 0.18) * 0.34, 0.06))


# 刀型。刃の薄い鋼は、わずかにずれた二つの高さで鳴らす。

def _cut(seed, dur, pitch):
    body = _air(seed, dur, 1230 * pitch, 181 * pitch, 0.21, 1.16)
    edge = _air(seed + 1, dur, 4030 * pitch, 770 * pitch, 0.15, 3.1)
    tail = noise(dur, seed + 2, 970, 3920) * perc(dur, dur * 0.104, dur)
    return lowpass(body * 0.48 + edge * 0.28 + tail * 0.35, 5600)


@recipe('android.katana_draw')
def draw(d, seed):
    # 抜ける瞬間は DRAW_CLEAR の5 tick目。
    return mix(_catch(seed, 512) * 0.43, _air(seed, 0.268, 630, 2900, 0.78, 4.2) * 0.28,
               (_ring(seed, 1344, 0.83, _EDGE), 0.25), (_cut(seed, 0.21, 0.77) * 0.57, 0.215))


@recipe('android.katana_sheathe', level=-20, variants=2)
def sheathe(d, seed):
    # 手入れ、勝利の所作、居合ともに、納刀の8 tick前に再生する。
    blade = _air(seed, 0.4, 1950, 810, 0.68, 3.5)
    return mix(blade * 0.215, (_catch(seed, 345), 0.38),
               (_ring(seed + 1, 1133, 0.23, _EDGE) * 0.42, 0.4))


@recipe('android.katana_swing', variants=3)
def swing(d, seed):
    pitch = rng(seed).uniform(0.86, 1.10)
    return mix(_cut(seed, 0.25, pitch), (_ring(seed, 1180 * pitch, 0.302, _EDGE) * 0.19, 0.047))


@recipe('android.katana_step')
def step(d, seed):
    sole = noise(0.158, seed, 130, 1870) * perc(0.158, 0.004, 0.093)
    return mix(sole * 0.53, thump(89, 0.21, 0.12, seed), (_air(seed, 0.23, 1038, 175) * 0.34, 0.019),
               (_catch(seed, 302) * 0.3, 0.142))


@recipe('android.katana_iai_charge', level=BOSS)
def stance(d, seed):
    # 向きが固まる26 tick目から斬り抜ける34 tick目まで、高い刃鳴りだけが残る。
    grip = _ring(seed, 689, 1.29, _EDGE)[::-1]
    draw_in = _air(seed, 1.30, 178, 1632, 0.92, 2.4)
    pressure = hum(59, 1.30, seed=seed) * env([(0, 0), (1.16, 1.1), (1.30, 0)], 1.30)
    return mix(_catch(seed, 285) * 0.53, grip, pressure, draw_in * 0.31,
               (_ring(seed, 1383, 0.38, _EDGE) * 0.58, 1.30))


@recipe('android.katana_iai_flash', level=BOSS)
def flash(d, seed):
    # 二刀の軌跡はわずかに時間差をつける。残心で別に鳴る斬撃へ音を持ち越さない。
    return mix(_cut(seed, 0.24, 1.18), (_cut(seed + 2, 0.28, 0.72), 0.034),
               _ring(seed, 1396, 0.71, _EDGE) * 0.51, (_ring(seed, 1046, 0.82, _EDGE) * 0.55, 0.044),
               (thump(78, 0.39, 0.09, seed) * 0.92, 0.05))


@recipe('android.katana_iai_release', level=BIG, punch_db=2)
def release(d, seed):
    slashes = [(_cut(seed + i * 2, 0.21, 1.33 - 0.17 * i) * (0.81 - i * 0.08), i * 0.044) for i in range(5)]
    crash = noise(0.76, seed + 10, 56, 339) * perc(0.76, 0.017, 0.53)
    return mix(*slashes, _ring(seed, 934, 1.13, _EDGE), (crash * 0.8, 0.06),
               (thump(56, 0.79, 0.05, seed) * 1.46, 0.055))


@recipe('android.blade_cast')
def pillars(d, seed):
    # 光柱は22 tick予告してから立つ。床の輪が縮むところまでを鳴らす。
    f = glide(235, 704, 1.10, 1.64)
    halo = (sine(f) + 0.4 * sine(f * 1.503)) * env([(0, 0), (0.26, 0.23), (1.04, 0.43), (1.1, 0)], 1.1)
    return mix(_ring(seed, 469, 0.56, _EDGE), halo, _air(seed, 1.1, 390, 2110, 0.93) * 0.28)

# 放電型。放電路に沿う乾いた破裂、磁場の唸り、残留火花を分ける。

def _spark(seed, f, dur):
    t = t_axis(dur)
    fall = f * (0.11 + 0.89 * np.exp(-11 * t / dur))
    ion = fm(fall, 1.63, 0.88) * np.exp(-6 * t / dur)
    flash = noise(dur, seed, 820, 6580) * perc(dur, 0.001, dur * 0.37)
    return fade(ion + flash * 0.82 + crackle(dur, 128, seed + 1) * 0.86, 0.0006, 0.018)


@recipe('android.spark_arc')
def arc(d, seed):
    # 最大3回まで跳ねる。電荷が抜けるにつれて音が軽くなる。
    hops = [(_spark(seed + 2 * i, 1710 + i * 170, 0.135) * 0.72 ** i, at)
            for i, at in enumerate((0, 0.045, 0.107, 0.189))]
    return mix(*hops, thump(108, 0.28, 0.18, seed), _ring(seed, 442, 0.29) * 0.31)


@recipe('android.spark_palm')
def palm(d, seed):
    slap = noise(0.23, seed, 148, 1786) * perc(0.23, 0.003, 0.133)
    return mix(slap * 0.8, thump(76, 0.37, 0.32, seed) * 1.32, (_spark(seed + 1, 1358, 0.19), 0.009))


@recipe('android.spark_field', level=-20)
def field(d, seed):
    # 電場は4秒。0.5秒刻みで弱く脈打ち、広がりきったら遠のく。
    dur = 4
    pulse = np.maximum(0, lfo(2, dur, phase=np.pi / 2)) ** 4
    field = fm(98, 2.02, 1.1 + 0.31 * pulse, dur) + 0.56 * noise(dur, seed, 194, 1038)
    field *= (0.24 + 0.18 * pulse) * perc(dur, 0.057, 2.68)
    return mix(field, _spark(seed + 1, 1230, 0.24), thump(71, 0.49, 0.1, seed),
               (_air(seed + 2, 0.59, 810, 123, 0.19) * 0.25, 0.038))


@recipe('android.spark_tenrai_charge', level=BOSS)
def tenrai_charge(d, seed):
    # 36 tick。枝分かれする細い放電が、落雷の直前に一本の高い音に収束する。
    dur = 1.8
    u = t_axis(dur) / dur
    f = 61 * (1 + 5 * u ** 2)
    buildup = fm(f, 1.52, 1.86 - u) + 0.24 * sine(f * 3.02)
    buildup += noise(dur, seed, 180, 1810) * 0.64 + crackle(dur, 99, seed + 1) * 1.3
    snaps = [(_spark(seed + 3 * i, 1190 + i * 132, 0.111) * (0.27 + i * 0.067), at)
             for i, at in enumerate((0.038, 0.54, 0.98, 1.24, 1.43, 1.57, 1.64))]
    return mix(fade(buildup * (0.068 + 0.58 * u), 0.03, 0.14), *snaps)


@recipe('android.spark_tenrai_strike', level=BIG, punch_db=1.6)
def tenrai(d, seed):
    # 閃光のすぐ後ろに雷鳴が重なり、低い反射だけが少し遅れて届く。
    split = [_spark(seed, 1490, 0.217), (_spark(seed + 2, 2350, 0.16) * 0.61, 0.053)]
    rolls = []
    for i, (at, freq, dur) in enumerate(((0, 1215, 0.63), (0.113, 490, 1.06), (0.312, 233, 1.48), (0.79, 137, 1.63))):
        thunder = noise(dur, seed + 4 + i, 39, freq) * perc(dur, 0.006 + i * 0.034, dur)
        rolls.append((thunder * 0.73 ** i, at))
    return drive(mix(*split, *rolls, thump(41, 1.06, 0.11, seed) * 1.2), 0.85)


@recipe('android.spark_supply', level=-24)
def supply(d, seed):
    pulse = fm(glide(278, 556, 0.205), 2.02, 0.39) * perc(0.205, 0.044, 0.17)
    return mix(pulse, _spark(seed, 1049, 0.123) * 0.47)


@recipe('android.spark_link', level=-21)
def boost(d, seed):
    # 連携相手が放つ大技の音へ早めに席を譲る。
    line = fm(glide(196, 594, 0.269), 1.51, 0.71) * np.hanning(len(t_axis(0.269)))
    return mix(_spark(seed, 1630, 0.17) * 0.61, line, (_signal(593, 0.20), 0.169))


@recipe('android.spark_play', level=-25)
def play(d, seed):
    return mix(_spark(seed, 1980, 0.109), (_signal(689, 0.084) * 0.38, 0.023))


# 支援型。透明な立ち上がりと丸い終わり。同じ音程を使って合図を聞き分けやすくする。

@recipe('android.medic_repair', level=-23, variants=2)
def repair(d, seed):
    # 2機の修理ドローンが毎秒繰り返すので、ごく短い和音にする。
    return mix(_signal(440, 0.26), (_signal(660, 0.29) * 0.68, 0.048),
               _air(seed, 0.14, 730, 1987, 0.38) * 0.13)


@recipe('android.medic_barrier')
def barrier(d, seed):
    shell = sum(sine(f * (1 - 0.17 * np.exp(-t_axis(0.94) / 0.127))) * (220 / f)
                for f in (220, 330, 440, 660))
    surface = _air(seed, 0.78, 195, 1840, 0.32)
    return mix(fade(shell, 0.084, 0.65), surface * 0.38,
               (_ring(seed, 661, 0.66, CERAMIC) * 0.46, 0.252))


@recipe('android.medic_drone', level=-22)
def helper_launch(d, seed):
    fan = glide(157, 574, 0.508, 0.66)
    whirr = fm(fan, 0.5, 0.78) + 0.7 * noise(0.508, seed, 390, 1290)
    return mix(_catch(seed, 391), (fade(whirr * 0.41, 0.062, 0.29), 0.019))


@recipe('android.medic_rally')
def rally(d, seed):
    calls = [(_signal(f, 0.49), gap) for f, gap in ((330, 0), (440, 0.143), (660, 0.26))]
    return mix(*calls, (_ring(seed, 880, 0.82, CERAMIC) * 0.48, 0.268),
               (_air(seed, 0.67, 1280, 220, 0.41) * 0.25, 0.02))


@recipe('android.medic_prod')
def prod(d, seed):
    return mix(_spark(seed, 987, 0.157) * 0.81, thump(113, 0.236, 0.16, seed),
               (_ring(seed, 660, 0.26, CERAMIC) * 0.36, 0.016))


# シフト型。白い節には九尾と同じ磁器の響きを残す。

@recipe('android.shift_slash')
def tail_slash(d, seed):
    return mix(_cut(seed, 0.335, 0.71), _ring(seed, 832, 0.26, CERAMIC) * 0.56,
               (_ring(seed + 1, 627, 0.24, CERAMIC) * 0.47, 0.042))


@recipe('android.shift_thrust')
def tail_thrust(d, seed):
    segments = [(_ring(seed + i, 859 - i * 132, 0.14, CERAMIC) * 0.55, i * 0.018) for i in range(4)]
    return mix(*segments, _air(seed, 0.255, 2100, 226, 0.18) * 0.46, thump(94, 0.21, 0.13, seed))


@recipe('android.shift_shot')
def tail_shot(d, seed):
    # 改造した砲の3 tick間隔の追撃には尾を引かせない。
    shot = fm(glide(1161, 179, 0.14, 0.59), 2.0, 0.62) * perc(0.14, 0.002, 0.146)
    return mix(shot, _ring(seed, 833, 0.211, CERAMIC) * 0.6,
               noise(0.118, seed, 330, 1780) * perc(0.118, 0.004, 0.077) * 0.49)


@recipe('android.shift_change', level=-20)
def change(d, seed):
    # 通常は1 tick目に鳴り始め、4 tick目に先端が切り替わる。
    return mix(_catch(seed, 446) * 0.38, _motor(seed, 0.18, 307, 502) * 0.34,
               (_ring(seed, 556, 0.214, CERAMIC), 0.151), (_catch(seed + 1, 385) * 0.45, 0.17))


@recipe('android.shift_sanpen', level=-16)
def three_forms(d, seed):
    # 刃・槍・砲は各命中時に別に鳴る。ここでは最初の踏み込みに狐火が集まる音だけ。
    f = glide(207, 831, 0.35)
    flame = fade(fm(f, 1.51, 0.42) + 0.34 * sine(f * 2.005), 0.106, 0.08)
    return mix(flame, _air(seed, 0.35, 309, 1993, 0.65) * 0.43,
               (_ring(seed, 831, 0.261, CERAMIC) * 0.53, 0.234))


@recipe('android.shift_tend', level=-26)
def grooming(d, seed):
    taps = [(_ring(seed + i, 831 + 43 * i, 0.121, CERAMIC) * 0.19, i * 0.047) for i in range(5)]
    return mix(_air(seed, 0.362, 1470, 720, 0.41, 0.91) * 0.37, *taps)

# 大鎌型。長い刃の低い風切りに、内へ吸い込まれる重い音を合わせる。

@recipe('android.scythe_reap', variants=2)
def reap(d, seed):
    # 刃は2 tick目に当たる。長い刃なので、刀より低く、遅れて鳴り終わる。
    return mix(_air(seed, 0.44, 1420, 168, 0.29, 1.2), _cut(seed, 0.34, 0.52) * 0.62,
               (_ring(seed, 512, 0.46, _EDGE) * 0.42, 0.07), (thump(72, 0.3, 0.12, seed) * 0.55, 0.06))


@recipe('android.scythe_hook')
def hook(d, seed):
    # 8 tick目（0.4秒）に引く。そこまでは内へ吸い上げ、引いた所で重く締まる。
    draw = glide(68, 214, 0.42, 1.6)
    pull = fm(draw, 1.01, 0.7) * env([(0, 0), (0.36, 1), (0.42, 0)], 0.42)
    return mix(pull * 0.72, _air(seed, 0.44, 210, 1720, 0.9, 1.9) * 0.6, (thump(52, 0.42, 0.14, seed) * 1.15, 0.4),
               (_ring(seed, 436, 0.42, _EDGE) * 0.42, 0.41))


@recipe('android.scythe_totality', level=BOSS)
def totality(d, seed):
    # 開く（0.4秒）→ 引き込みが続く → 2.2秒の一閃の手前で息をのむ。改造でのびた分は余韻でつなぐ。
    dur = 2.6
    u = t_axis(dur) / dur
    body = hum(43, dur, seed=seed) * env([(0, 0), (0.4, 1), (2.0, 0.9), (dur, 0)], dur)
    fall = sine(glide(311, 104, dur, 0.7)) * (0.2 + 0.1 * lfo(3.1, dur)) * env([(0, 0), (0.3, 1), (dur, 0)], dur)
    swirl = noise(dur, seed, 120, 940) * (0.16 + 0.26 * u) * (0.75 + 0.25 * lfo(2.3, dur)) * env([(0, 0), (0.5, 1), (2.1, 1), (dur, 0)], dur)
    halo = _ring(seed, 622, 1.9, CERAMIC) * 0.4
    return mix(body, fall, swirl, halo, thump(47, 0.62, 0.1, seed) * 0.95, (_ring(seed + 1, 933, 1.2, _EDGE)[::-1] * 0.22, 0.95))


@recipe('android.scythe_totality_cut', level=BIG, punch_db=2)
def totality_cut(d, seed):
    crush = noise(0.7, seed + 7, 48, 420) * perc(0.7, 0.01, 0.46)
    return mix(_cut(seed, 0.36, 0.6), (_air(seed, 0.5, 1900, 130, 0.2, 1.1) * 0.7, 0.01), (_ring(seed, 466, 1.25, _EDGE) * 0.8, 0.04),
               (crush * 0.8, 0.05), (thump(44, 0.85, 0.06, seed) * 1.5, 0.045), (_ring(seed + 3, 1244, 0.9, CERAMIC) * 0.26, 0.1))


@recipe('android.scythe_rise')
def rise(d, seed):
    # 5 tick目（0.25秒）に当たる。刃を返す短い間のあと、下から上へ抜ける。
    lift = sine(glide(148, 412, 0.3, 0.8)) * perc(0.3, 0.02, 0.24) * 0.2
    return mix((_catch(seed, 214) * 0.24, 0.02), (_air(seed, 0.42, 230, 1840, 0.42, 1.3), 0.09), (_cut(seed, 0.28, 0.46) * 0.6, 0.2),
               (lift, 0.2), (_ring(seed, 587, 0.52, _EDGE) * 0.4, 0.26))


@recipe('android.scythe_rings')
def rings(d, seed):
    # 投げる → 0.5秒で折り返す → 1秒で手に戻る。2枚の円刃は、わずかに違う速さで空気を刻む。
    dur = 1.02
    far = env([(0, 1), (0.5, 0.42), (dur, 1)], dur)
    whirl = sum(noise(dur, seed + i, 620 + 160 * i, 2900 + 420 * i) * (0.5 + 0.5 * sine(np.full_like(far, 17.5 + 1.9 * i), phase=1.4 * i)) ** 2
                for i in range(2))
    hum_ = sine(glide(702, 628, dur)) * 0.08 + sine(glide(711, 640, dur)) * 0.07
    return mix(_cut(seed, 0.22, 0.4) * 0.55, (whirl * 0.42 + hum_) * far * env([(0, 0), (0.05, 1), (0.97, 1), (dur, 0)], dur),
               (_ring(seed, 698, 0.5, _EDGE) * 0.3, 0.01), (_catch(seed + 2, 262) * 0.62, 0.99), (_ring(seed + 3, 784, 0.42, _EDGE) * 0.26, 1.0))


@recipe('android.scythe_shadow')
def shadow_sink(d, seed):
    # 0.55秒で沈みきる。明るい音から順に、足元の円へ飲まれて消える。
    dur = 0.62
    fall = sine(glide(466, 58, dur, 1.5)) * env([(0, 0), (0.08, 1), (0.5, 0.8), (dur, 0)], dur) * 0.5
    drawn = noise(dur, seed, 90, 760) * env([(0, 0), (0.45, 1), (0.55, 0)], dur) * 0.55
    return mix(fall, drawn, _air(seed, 0.55, 2300, 150, 0.7, 1.6) * 0.45, (thump(49, 0.36, 0.1, seed) * 0.9, 0.5),
               _ring(seed, 622, 0.5, CERAMIC) * 0.2)


@recipe('android.scythe_shadow_cut')
def shadow_cut(d, seed):
    return mix(_air(seed, 0.4, 310, 2150, 0.2, 1.2) * 0.8, _cut(seed, 0.32, 0.55) * 0.75, (_ring(seed, 554, 0.72, _EDGE) * 0.5, 0.03),
               (thump(61, 0.4, 0.09, seed) * 0.85, 0.03), (_ring(seed + 1, 1108, 0.5, CERAMIC) * 0.16, 0.06))


@recipe('android.scythe_grand_call', level=BIG)
def grand_call(d, seed):
    # 仲間を呼ぶ4つの音。最後の音は残り、そろうのを待つ。
    tones = [(_ring(seed + i, f, 1.15 - 0.16 * i, CERAMIC) * (0.34 + 0.06 * i), 0.16 * i) for i, f in enumerate((311, 392, 466, 622))]
    swell = hum(78, 1.3, seed=seed) * env([(0, 0), (0.7, 0.7), (1.3, 0)], 1.3)
    return mix(swell, *tones)


@recipe('android.scythe_grand', level=BOSS)
def grand(d, seed):
    # 2.8秒。3つの光が順に加わって和音になり、一閃の手前で息をのむ。
    dur = 2.95
    u = t_axis(dur) / dur
    body = hum(37, dur, seed=seed) * env([(0, 0), (0.6, 1), (2.6, 1), (2.8, 0.1), (dur, 0)], dur)
    chord = sum(sine(np.full_like(u, f)) * env([(0, 0), (0.15 + 0.3 * i, 0), (0.55 + 0.3 * i, 1), (2.6, 1), (2.8, 0), (dur, 0)], dur) * (0.12 + 0.05 * lfo(2.3 + i, dur))
                for i, f in enumerate((155.6, 233.1, 311.1, 466.2)))
    swirl = noise(dur, seed, 95, 1050) * (0.14 + 0.36 * u ** 1.5) * env([(0, 0), (0.5, 1), (2.65, 1), (2.8, 0), (dur, 0)], dur)
    rising = sine(glide(104, 415, dur, 1.6)) * 0.14 * u * env([(0, 0), (2.65, 1), (2.8, 0), (dur, 0)], dur)
    return mix(body, chord, swirl, rising, thump(41, 0.8, 0.1, seed) * 0.9)


@recipe('android.scythe_grand_cut', level=BOSS, punch_db=2)
def grand_cut(d, seed):
    # 0.15秒に当たる。4本の刃が続けて走り、黒い太陽がつぶれる。
    blades = [(_cut(seed + i, 0.3, 0.5) * (0.7 - 0.08 * i), 0.045 * i) for i in range(4)]
    rings_ = [(_ring(seed + 5 + i, f, 1.5 - 0.15 * i, _EDGE) * 0.34, 0.06 + 0.045 * i) for i, f in enumerate((311, 392, 466, 622))]
    crush = noise(1.1, seed + 9, 38, 390) * perc(1.1, 0.01, 0.7)
    return mix(*blades, *rings_, (crush, 0.12), (thump(36, 1.15, 0.05, seed) * 1.7, 0.13), (_air(seed, 0.8, 1700, 90, 0.15, 1.1) * 0.6, 0.1))


@recipe('android.scythe_play', level=-26)
def palm_eclipse(d, seed):
    return mix(_ring(seed, 622, 0.7, CERAMIC) * 0.5, (_ring(seed + 1, 933, 0.62, CERAMIC) * 0.32, 0.12),
               _air(seed, 0.6, 340, 1100, 0.6, 1.4) * 0.16)


# 飛行音。アンドロイドの左右のノズル、荷物を運ぶローター、ジェット、反重力。

@machine('android.thruster')
def thruster(d, seed):
    left = noise(d, seed, 124, 821) * (0.89 + 0.11 * lfo(0.5, d))
    right = noise(d, seed + 1, 169, 992) * (0.89 + 0.11 * lfo(2 / 3, d, phase=1.3))
    return left + right + 0.52 * hum(145, d, seed=seed) + 0.26 * noise(d, seed + 2, 1320, 2820)


@machine('drone.rotor')
def rotor(d, seed):
    # 四隅で回転を少しずつ変え、二枚の羽根が空気を切るたびに風圧が変わる。
    blades = []
    for i, rate in enumerate((42, 42.5, 43, 43.5)):
        freq = rate + 0.31 * lfo((i + 1) / 6, d, phase=i)
        pressure = 0.76 + 0.22 * sine(2 * freq, phase=i) + 0.12 * sine(freq, phase=1.3 * i)
        wind = noise(d, seed + i, 110, 834)
        blades.append(pressure * wind + 0.48 * fm(2 * freq, 2, 0.63) + 0.17 * sine(6 * freq))
    return sum(blades)


@machine('drone.jet')
def jet(d, seed):
    core = noise(d, seed, 54, 286) * (0.96 + 0.096 * lfo(1 / 3, d))
    air = noise(d, seed + 1, 196, 1060) * (0.63 + 0.066 * lfo(18, d))
    spindle = fm(102 + 1.3 * lfo(0.5, d), 3.01, 0.45)
    return core + air + spindle * 0.64 + noise(d, seed + 2, 1150, 3840) * 0.23


@machine('drone.hover', level=-28)
def hover(d, seed):
    f = 76 + 0.57 * lfo(1 / 3, d)
    coils = sine(f) + 0.58 * sine(f * 2.007) + 0.28 * sine(f * 3.02)
    ripple = noise(d, seed, 106, 490) * (0.36 + 0.08 * lfo(5 / 6, d))
    return coils * (0.77 + 0.14 * lfo(0.5, d)) + ripple


# 輸送ドローンの印刷と発着ポート

@recipe('drone.print_start', level=-22)
def print_start(d, seed):
    return mix(_catch(seed, 239), (_motor(seed, 0.24, 129, 365) * 0.47, 0.021))


@recipe('drone.print', level=-26, variants=3)
def print_layer(d, seed):
    # 4 tickごとに1層。ヘッドの折り返しで減速し、次の層はゲーム側でピッチが上がる。
    r = rng(seed)
    f = r.uniform(248, 293) * (1 + 0.68 * np.sin(np.pi * t_axis(0.173) / 0.173))
    return fade(fm(f, 2.06, 0.63) * 0.69 + noise(0.173, seed, 488, 2021) * 0.42, 0.019, 0.032)


@recipe('drone.printed', level=-21)
def printed(d, seed):
    return mix(_ring(seed, 393, 0.278), (_signal(698, 0.33), 0.071), (_signal(1046, 0.29) * 0.63, 0.157))


@recipe('drone.arm_retract', level=-23)
def retract(d, seed):
    # RETRACT_TICKS の20 tick。先端を畳んで腕を引き込み、最後の爪で留める。
    return mix(_motor(seed, 0.39, 294, 159) * 0.48, (_catch(seed, 348) * 0.54, 0.345),
               (_motor(seed + 1, 0.585, 199, 82) * 0.57, 0.364), (_catch(seed + 1, 193), 0.93))


@recipe('drone.dismantle', level=-20)
def dismantle(d, seed):
    return mix(_catch(seed, 233), _motor(seed, 0.404, 226, 68) * 0.73,
               (_air(seed, 0.39, 2810, 346, 0.21) * 0.37, 0.14), (_catch(seed + 1, 135), 0.431))


@recipe('drone.phase', level=-21, variants=2)
def phase(d, seed):
    # 壁の通過は反重力の音が一度沈み、逆側へ抜ける。
    inward = _air(seed, 0.274, 1687, 123, 0.37, 2.8)
    outward = _air(seed + 1, 0.312, 145, 1358, 0.37, 2.6)
    f = env([(0, 311), (0.241, 76), (0.53, 314)], 0.53)
    return mix(inward * 0.48, (outward * 0.34, 0.238), fade(fm(f, 2, 0.58), 0.174, 0.225))


@recipe('drone_port.hatch_open', level=-22)
def hatch_open(d, seed):
    # 扉を8 tickで起こし、6 tickで奥に引っ込める。
    return mix(_catch(seed, 189), _motor(seed, 0.39, 93, 154) * 0.55, (_catch(seed + 1, 231) * 0.6, 0.38),
               (_air(seed, 0.29, 1580, 518, 0.24, 0.98) * 0.45, 0.39), (_catch(seed + 2, 154) * 0.63, 0.654))


@recipe('drone_port.hatch_close', level=-22)
def hatch_close(d, seed):
    return mix(_air(seed, 0.31, 507, 1610, 0.36, 1.09) * 0.51, (_motor(seed, 0.38, 167, 81) * 0.52, 0.292),
               (_catch(seed, 154), 0.649), (_ring(seed + 1, 137, 0.24) * 0.62, 0.682))


@recipe('drone_port.lift', level=-23)
def lift(d, seed):
    # 上り・下りの両方で再生。扉や受け渡しの音の手前で主な駆動音を落とす。
    turn = _motor(seed, 0.46, 89, 141)
    slide = _air(seed, 0.538, 520, 211, 0.42, 0.99)
    return mix(_catch(seed, 204) * 0.46, turn * 0.56, slide * 0.36)


@recipe('drone_port.clamp', level=-21)
def clamp(d, seed):
    return mix(_catch(seed, 301), (_catch(seed + 1, 393) * 0.73, 0.031), (thump(118, 0.18, 0.14, seed), 0.046))


@recipe('drone_port.pack', level=-22)
def pack(d, seed):
    fold = _air(seed, 0.237, 1950, 480, 0.23, 0.68)
    return mix(fold * 0.47, (fold[::-1] * 0.38, 0.151), (_catch(seed, 228), 0.342),
               (thump(85, 0.27, 0.18, seed), 0.351))


@recipe('drone_port.arrive', level=-19)
def arrive(d, seed):
    return mix(_catch(seed, 286) * 0.57, (_signal(784, 0.242), 0.03), (_signal(587, 0.38), 0.155))


@recipe('security_drone.sputter', level=-20)
def sputter(d, seed):
    # 電圧が落ちてモーターが時々失速する。
    motor = _motor(seed, 0.47, 190, 92) * env([(0, 0.67), (0.11, 0.1), (0.24, 0.51), (0.47, 0)], 0.47)
    pops = [(_spark(seed + i, 1923 - 235 * i, 0.086), gap) for i, gap in enumerate((0, 0.062, 0.219, 0.34))]
    return mix(motor, *pops)


@recipe('anti_air.fire', level=-20)
def anti_air(d, seed):
    # 砲台側で1.7倍速。発光の短さに合わせ、高域の強すぎない短いパルスにする。
    pulse = fm(glide(648, 91, 0.29, 0.57), 1.52, 0.89) * perc(0.29, 0.006, 0.253)
    discharge = noise(0.178, seed, 180, 1750) * perc(0.178, 0.002, 0.149)
    return mix(pulse, discharge * 0.49, (_catch(seed, 208) * 0.48, 0.064))
