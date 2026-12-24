"""遺構の音色。単位は秒と Hz。部材の響き、空気、床に伝わる振動を別々に組む。"""
import numpy as np
from scipy import signal

from dsp import SR, t_axis, rng, sine, fm, fade, mix, glide, lfo


STEEL = (1, 1.46, 2.35, 2.73, 3.71, 5.13, 6.92)
CERAMIC = (1, 1.674, 2.342, 3.961, 5.08, 6.42)
CRYSTAL = (1, 1.013, 1.614, 2.563, 4.17)
HALO = (1, 1.502, 2.003, 3.001, 4.007, 5.006, 6.007, 7.995, 10.01)


def noise(d, seed, lo, hi):
    """幅の違う帯域を重ねるので、通した後の実効値をそろえる。"""
    sos = signal.butter(2, [lo, hi], btype='bandpass', fs=SR, output='sos')
    x = signal.sosfilt(sos, rng(seed).standard_normal(int(d * SR)))
    return x / max(1e-9, np.mean(x * x) ** .5)


def decay(t, release, attack=.001):
    return (1 - np.exp(-t / attack)) * np.exp(-t / release)


def hiss(d, seed, lo, hi, release):
    return noise(d, seed, lo, hi) * decay(t_axis(d), release, .003)


def strike(seed, freq, release=.12, ratios=STEEL):
    """素材の固有振動。硬い表面を打った直後だけ少し高く、上の部分音ほど速く消える。"""
    d = min(2.8, 5 * release)
    t = t_axis(d)
    r = rng(seed)
    f = freq * (1 + .015 * np.exp(-t / .036))
    out = hiss(d, seed, 980, 5500, min(.019, release / 2)) * .24
    for i, m in enumerate(ratios):
        if freq * m >= 9800:
            break
        out += sine(f * m, phase=r.uniform(0, 2 * np.pi)) * m ** -.7 * decay(t, release / (1 + i * .34), .00045)
    return fade(out, .0006, .009)


def shards(seed, count, span, lo, hi, ratios=STEEL):
    """砕けた破片。大きな塊が先、時間がたつと小片だけが跳ねる。"""
    r = rng(seed)
    parts = []
    for i in range(count):
        u = r.random() ** 1.55
        x = strike(seed + i, r.uniform(lo, hi), r.uniform(.022, .094), ratios)
        parts.append((x * (1 - .7 * u) * r.uniform(.35, 1), span * u))
    return mix(*parts)


def blow(seed, freq=52, release=.23):
    """衝突。最初の鋭い割れと、低音を出せないスピーカーにも残る胴鳴り。"""
    d = 5 * release
    t = t_axis(d)
    x = sine(freq * (.86 + 1.51 * np.exp(-t / .043) + .37 * np.exp(-t / .21)))
    body = np.tanh(x * 1.9 + noise(d, seed, 42, 240) * .36)
    return ((x + .57 * body) * decay(t, release, .002)
            + hiss(d, seed + 1, 105, 470, .067) * .46 + hiss(d, seed + 2, 900, 6200, .014) * .17)


def rush(d, seed, start, end):
    """風切り。動く中心周波数に不規則な振幅の帯を重ねる。"""
    r = rng(seed)
    t = t_axis(d)
    phi = 2 * np.pi / SR * np.cumsum(glide(start, end, d))
    wind = np.zeros_like(t)
    for i in range(4):
        step = max(2, round(SR / (.8 * max(start, end) * (i * .45 + 1))))
        grid = np.arange(0, len(t) + step, step)
        amp = np.interp(np.arange(len(t)), grid, r.normal(size=len(grid)))
        wind += amp * np.sin(phi * (1 + (i - 1.5) * .176) + r.uniform(0, 6))
    edge = noise(d, seed + 1, 170, 1250) * .22 + noise(d, seed + 2, 1500, 6850) * .13
    return (.54 * wind + edge) * np.sin(np.pi * t / d) ** 1.65


def focus(d, seed, start, octaves=2, ratio=1.502):
    """光が集まる音。直前に引いて、別イベントの着弾音が埋もれないようにする。"""
    u = t_axis(d) / d
    f = start * 2 ** (octaves * u)
    x = fm(f, ratio, 1.2) * .21 + sine(f * 2.003) * .135
    x += noise(d, seed, 450, 3400) * .165 + noise(d, seed + 1, 72, 240) * .205
    return fade(x * (.28 + .72 * u), .045, .066)


def jet(d, seed, freq, flutter):
    """照射中の空気。電源の倍音、焦点の揺れ、接触面の焼ける音を分ける。"""
    f = freq * (1 + .012 * lfo(flutter, d) + .006 * noise(d, seed, .4, 5.2))
    buzz = sine(f, phase=1.25 * sine(f * 2.004) + .14 * noise(d, seed + 1, 530, 2170))
    grain = noise(d, seed + 2, 92, 456) * .34
    return ((np.tanh(.98 * buzz + grain) * .48 + sine(4 * f) * .09)
            * (.91 + .13 * lfo(1.8, d) + .065 * lfo(13, d))
            + noise(d, seed + 3, 770, 4060) * .09 + noise(d, seed + 4, 45, 208) * .17)


def coil(d, seed, base, rate, ratio):
    """ボスの低いうなり。言葉や攻撃の合図にかぶらない帯域で揺らす。"""
    drift = base * (1 + .009 * lfo(.5, d) + .005 * lfo(1 / 3, d))
    body = sine(drift) * .66 + fm(drift * 2, ratio, .57) * .38 + sine(drift * 3.012) * .13
    return body * (.76 + .16 * lfo(rate, d)) + noise(d, seed, 54, 206) * .17


def pitched(x, pitch):
    """既存の再生ピッチで設計どおりの長さ・高さになるように収録する。"""
    return signal.resample_poly(x, round(100 * pitch), 100)
