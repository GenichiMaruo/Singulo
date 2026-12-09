"""Synthesize the trailer music to fit the cut list (called by edit.py).

The beat grid starts at 0 s. Cuts in cuts.json are multiples of a beat apart, so every cut lands on a beat.
Sections follow the edit:
  intro   (until "section": "action")   pad, soft bass pulse, a whoosh into each cut
  action  (action .. wonder)            drums, 16th arpeggio, a low hit on each cut marked "boss": true
  wonder  ("section": "wonder" .. genesis)  half-time drums, brighter pad
  rise    (genesis .. its hit)        pad and a noise riser, a short silence
  finale  (hit .. logo)               impact, full chords, half-time drums
  logo                                last chord rings out and fades
"""
import numpy as np
import soundfile as sf
from scipy import signal

SR = 48000
NOTE = {'C': 0, 'C#': 1, 'D': 2, 'D#': 3, 'E': 4, 'F': 5, 'F#': 6, 'G': 7, 'G#': 8, 'A': 9, 'A#': 10, 'Bb': 10, 'B': 11}


def hz(name, octave):
    return 440.0 * 2 ** ((NOTE[name] + 12 * (octave + 1) - 69) / 12)


# 1小節ごとのコード（根音, 構成音）。前半は暗め、創世炉のあとは明るく開く
DARK = [('D', ['D', 'F', 'A']), ('Bb', ['Bb', 'D', 'F']), ('F', ['F', 'A', 'C']), ('C', ['C', 'E', 'G'])]
BRIGHT = [('Bb', ['Bb', 'D', 'F', 'C']), ('F', ['F', 'A', 'C', 'G']), ('C', ['C', 'E', 'G', 'D']), ('D', ['D', 'F#', 'A', 'E'])]


class Track:
    def __init__(self, seconds):
        self.n = int(seconds * SR) + SR
        self.mix = np.zeros((self.n, 2))
        self.verb = np.zeros((self.n, 2))

    def add(self, t, mono, gain=1.0, pan=0.0, send=0.2):
        i = int(t * SR)
        if i >= self.n or len(mono) == 0:
            return
        j = min(self.n, i + len(mono))
        part = mono[:j - i] * gain
        left, right = np.cos((pan + 1) * np.pi / 4), np.sin((pan + 1) * np.pi / 4)
        self.mix[i:j, 0] += part * left
        self.mix[i:j, 1] += part * right
        self.verb[i:j, 0] += part * left * send
        self.verb[i:j, 1] += part * right * send


def env(n, attack, release, hold=None):
    t = np.arange(n) / SR
    a = np.clip(t / max(attack, 1e-4), 0, 1)
    end = n / SR
    r = np.clip((end - t) / max(release, 1e-4), 0, 1)
    return a * r


def saw(f, n, phase=0.0):
    return 2 * ((np.arange(n) * f / SR + phase) % 1.0) - 1


def lowpass(x, cutoff, order=2):
    b, a = signal.butter(order, min(cutoff, SR * 0.45) / (SR / 2), 'low')
    return signal.lfilter(b, a, x)


def bandpass(x, lo, hi, order=2):
    b, a = signal.butter(order, [lo / (SR / 2), min(hi, SR * 0.45) / (SR / 2)], 'band')
    return signal.lfilter(b, a, x)


def highpass(x, cutoff, order=2):
    b, a = signal.butter(order, cutoff / (SR / 2), 'high')
    return signal.lfilter(b, a, x)


rng = np.random.default_rng(20261205)


def pad_chord(notes, seconds, octave, brightness):
    n = int(seconds * SR)
    out = np.zeros(n)
    for k, name in enumerate(notes):
        f = hz(name, octave + (1 if k == 3 else 0))
        for d in (-0.08, 0.0, 0.08):
            out += saw(f * 2 ** (d / 12), n, rng.random())
    out = lowpass(out, brightness, 2) / (len(notes) * 3)
    return out * env(n, 0.5, 0.8)


def pluck(f, seconds=0.25, cutoff=5000):
    n = int(seconds * SR)
    t = np.arange(n) / SR
    tone = 0.6 * np.sin(2 * np.pi * f * t) + 0.4 * saw(f, n) * 0.5
    return lowpass(tone, cutoff) * np.exp(-t * 14)


def bass(f, seconds):
    n = int(seconds * SR)
    t = np.arange(n) / SR
    tone = np.sin(2 * np.pi * f * t) + 0.3 * lowpass(saw(f, n), 400)
    return tone * env(n, 0.005, 0.08) * np.exp(-t * 3)


def kick(level=1.0):
    n = int(0.45 * SR)
    t = np.arange(n) / SR
    freq = 45 + 85 * np.exp(-t * 30)
    phase = 2 * np.pi * np.cumsum(freq) / SR
    return level * (np.sin(phase) * np.exp(-t * 7) + 0.15 * rng.standard_normal(n) * np.exp(-t * 200))


def snare():
    n = int(0.25 * SR)
    t = np.arange(n) / SR
    noise = bandpass(rng.standard_normal(n), 1200, 7000) * np.exp(-t * 18)
    tone = np.sin(2 * np.pi * 185 * t) * np.exp(-t * 25)
    return 0.7 * noise + 0.5 * tone


def hat():
    n = int(0.06 * SR)
    t = np.arange(n) / SR
    return highpass(rng.standard_normal(n), 7000) * np.exp(-t * 60) * 0.35


def whoosh(seconds=0.6):
    n = int(seconds * SR)
    x = rng.standard_normal(n)
    sweep = np.linspace(400, 6000, n)
    out = np.zeros(n)
    block = 2048
    for i in range(0, n, block):
        out[i:i + block] = bandpass(x[i:i + block], sweep[i] * 0.6, sweep[i] * 1.4, 1)
    return out * np.linspace(0, 1, n) ** 2 * 0.5


def boom(seconds=1.5, level=1.0):
    n = int(seconds * SR)
    t = np.arange(n) / SR
    freq = 30 + 60 * np.exp(-t * 6)
    phase = 2 * np.pi * np.cumsum(freq) / SR
    return level * np.sin(phase) * np.exp(-t * 2.2)


def riser(seconds):
    n = int(seconds * SR)
    x = rng.standard_normal(n)
    out = np.zeros(n)
    sweep = np.geomspace(300, 9000, n)
    block = 2048
    for i in range(0, n, block):
        out[i:i + block] = bandpass(x[i:i + block], sweep[i] * 0.7, sweep[i] * 1.3, 1)
    tone_f = np.geomspace(110, 880, n)
    tone = np.sin(2 * np.pi * np.cumsum(tone_f) / SR) * 0.25
    return (out * 0.6 + tone) * np.linspace(0, 1, n) ** 3


def crash(seconds=3.0):
    n = int(seconds * SR)
    t = np.arange(n) / SR
    return highpass(rng.standard_normal(n), 3000) * np.exp(-t * 1.6) * 0.5


def reverb(x, seconds=2.6):
    n = int(seconds * SR)
    t = np.arange(n) / SR
    out = np.zeros_like(x)
    for c in range(2):
        ir = rng.standard_normal(n) * np.exp(-t * 3.2)
        ir = lowpass(ir, 6000)
        ir /= np.sqrt(np.sum(ir ** 2))
        out[:, c] = signal.fftconvolve(x[:, c], ir)[:len(x)]
    return out


def render(spec, starts, logo_start, total, path):
    beat = 60.0 / spec['tempo']
    bar = beat * 4
    scenes = [c.get('scene', '') for c in spec['cuts']]

    def at(section, default):
        # 区切りは cuts.json の "section"（action・wonder）で決める
        for cut, start in zip(spec['cuts'], starts):
            if cut.get('section') == section:
                return start
        return default

    action = at('action', 20.0)
    wonder = at('wonder', action + 30)
    genesis_index = scenes.index('genesis') if 'genesis' in scenes else len(scenes) - 1
    genesis = starts[genesis_index]
    hit = genesis + spec['cuts'][genesis_index].get('hit', 3.0)
    track = Track(total + 4)

    # パッド（1小節ごと）
    t = 0.0
    k = 0
    while t < total:
        bright = t >= hit
        root, notes = (BRIGHT if bright else DARK)[k % 4]
        if hit - 0.6 <= t < hit:
            t += bar
            k += 1
            continue
        cutoff = 900 if t < action else 1600 if t < wonder else 2200 if t < genesis else 1200 if t < hit else 3200
        length = bar + 0.8 if t + bar < total else total - t + 2.5
        level = 0.55 if not bright else 0.75
        if genesis <= t < hit:
            level = 0.45
        track.add(t, pad_chord(notes, length, 3 if not bright else 4, cutoff), level, -0.3 + 0.6 * (k % 2), 0.5)
        # 根音のベース（8分の脈動）
        if not (genesis <= t < hit) and t < logo_start:
            pulse = beat / 2 if action <= t < genesis or t >= hit else beat
            for i in range(int(bar / pulse)):
                track.add(t + i * pulse, bass(hz(root, 2), pulse * 0.95), 0.55 if t >= action else 0.35, 0, 0.05)
        t += bar
        k += 1

    # 16分のアルペジオ（戦いから創世炉の前まで、創世炉のあと）
    step = beat / 4
    t = action
    while t < logo_start:
        if genesis <= t < hit:
            t += step
            continue
        bar_index = int(t // bar)
        root, notes = (BRIGHT if t >= hit else DARK)[bar_index % 4]
        i = int(round(t / step))
        pattern = [0, 1, 2, 1, 0, 2, 1, 2]
        name = notes[pattern[i % 8] % len(notes)]
        octave = 5 if (i // 8) % 2 == 0 else 6
        level = 0.22 if t < wonder else 0.17 if t < genesis else 0.2
        track.add(t, pluck(hz(name, octave), 0.22, 4500 if t < hit else 6500), level, 0.5 if i % 2 else -0.5, 0.35)
        t += step

    # ドラム
    t = action
    while t < logo_start:
        if genesis - 0.01 <= t < hit + bar * 2 - 0.01 and t < hit:
            t += beat
            continue
        i = int(round(t / beat))
        half = t >= wonder
        if not half or i % 2 == 0:
            track.add(t, kick(1.0), 0.9, 0, 0.05)
        if (i % 4 == 2) if half else (i % 2 == 1):
            track.add(t, snare(), 0.45, 0.1, 0.25)
        if not half:
            track.add(t + beat / 2, hat(), 0.5, 0.4, 0.05)
        t += beat

    # 場面の切り替え: 前半はシュッという音、ボスは低い一撃
    for cut, start in zip(spec['cuts'], starts):
        if start <= 0.01 or start >= genesis:
            continue
        if cut.get('boss'):
            track.add(start, boom(1.0, 0.8), 0.7, 0, 0.3)
        elif start < action:
            w = whoosh(0.6)
            track.add(start - 0.6, w, 0.35, 0, 0.3)

    # 創世炉: 上昇してから、閃光で一撃
    rise = min(hit - genesis - 0.25, 3.0)
    track.add(hit - 0.25 - rise, riser(rise), 0.55, 0, 0.3)
    track.add(hit, boom(3.5, 1.3), 1.0, 0, 0.4)
    track.add(hit, crash(4.0), 0.6, 0, 0.6)
    track.add(hit, kick(1.2), 1.0, 0, 0.2)
    root, notes = BRIGHT[0]
    stab = pad_chord(notes, 3.0, 4, 5000)
    track.add(hit, stab, 0.6, 0, 0.6)

    mix = track.mix + reverb(track.verb) * 0.9
    mix = mix[:int((total + 0.05) * SR)]
    # 最後の 2 秒で消える
    fade = int(2.0 * SR)
    mix[-fade:] *= np.linspace(1, 0, fade)[:, None] ** 2
    mix = np.tanh(mix * 0.9)
    mix /= np.max(np.abs(mix)) / 0.89
    sf.write(str(path), mix.astype(np.float32), SR, subtype='PCM_24')
