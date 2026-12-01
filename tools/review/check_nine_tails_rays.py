"""Check the real client screenshots from nine-tails-depth.gradle -PnineTailsRays (Pillow)."""

import argparse
import csv
import math
from collections import defaultdict
from pathlib import Path
from statistics import mean, median

from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageStat


def check_output(folder, mode):
    """Measure the resolved shafts in screen space while only the cast clock advances."""
    probes = defaultdict(list)
    with (folder / f"{mode}-pulse.csv").open() as file:
        for row in csv.DictReader(file):
            x, y = round(float(row["x"])), round(float(row["y"]))
            probes[int(row["ray"]), int(row["section"]), int(row["side"])].append((x - 1, y - 1, x + 2, y + 2))
    assert len(probes) == 5 * 33 * 3 and all(len(boxes) == (1 if side == 0 else 3) for (_, _, side), boxes in probes.items())
    samples = {}
    for half in (0, 1, 2, 4, 6, 8, 12, 16):
        with Image.open(folder / f"{mode}-pulse-{half}-on.png") as shot:
            light = shot.convert("L")
            samples[half / 2] = {
                pos: mean(ImageStat.Stat(light.crop(box)).mean[0] for box in boxes) for pos, boxes in probes.items()
            }
    check_progression(mode, samples)


def check_progression(mode, samples):
    # Check both blue shoulders separately so a filament moving off one flank and onto the
    # other still registers, while the white core remains continuously lit at a steady level.
    positions = [p for p in samples[0] if p[2] != 0]
    span = {p: max(s[p] for s in samples.values()) - min(s[p] for s in samples.values()) for p in positions}
    amplitude = [mean(span[ray, s, side] for s in range(33) for side in (-1, 1)) for ray in range(5)]
    assert min(amplitude) > 6, (mode, "weak or stationary outflow", amplitude)
    assert max(amplitude) < 55, (mode, "whole shaft flashes with each packet", amplitude)
    cores = [max(f[p] for f in samples.values()) - min(f[p] for f in samples.values()) for p in samples[0] if p[2] == 0]
    core95 = sorted(cores)[int(.95 * len(cores))]
    assert core95 < 13, (mode, "white core flashes", core95)
    asymmetry = []
    for ray in range(5):
        for s in range(33):
            contrast = [f[ray, s, -1] - f[ray, s, 1] for f in samples.values()]
            asymmetry.append(max(contrast) - min(contrast))
    assert mean(asymmetry) > .25 * mean(amplitude), (mode, "both flanks pulse as one bright band", mean(asymmetry))

    # Average nearby slices before checking time interpolation. Their span is half a block,
    # enough to suppress single-pixel dither while leaving the multi-block wave intact.
    smoothed = {t: {(ray, s, side): mean(frame[ray, k, side] for k in range(s - 2, s + 3))
                    for ray, s, side in positions if 2 <= s <= 30} for t, frame in samples.items()}
    step = mean(abs(smoothed[1][p] - value) for p, value in smoothed[0].items())
    midpoint = mean(abs(smoothed[.5][p] - (smoothed[1][p] + value) / 2) for p, value in smoothed[0].items())
    assert step > .45 and midpoint < .41 * step, (mode, "jet flicker advanced in whole ticks", midpoint, step)

    # If all cannons flash in unison their slopes have the same sign at the same distance from the lenses.
    split = []
    phase_floor = max(.7, .04 * mean(amplitude))
    for t in (0, 2, 4, 6):
        for s in range(33):
            for side in (-1, 1):
                delta = [samples[t + 2][r, s, side] - samples[t][r, s, side] for r in range(5)]
                split.append(min(delta) < -phase_floor and max(delta) > phase_floor)
    assert mean(split) > .42, (mode, "all five cannons pulsed together", mean(split))

    # At the chosen 0.5 block/tick, a two-tick change moves eight 1/8-block samples downstream.
    # Compare temporal differences so a static mask, barrel or backdrop cannot masquerade as a moving crest.
    errors = {}
    for shift in (-8, 0, 8):
        difference = []
        for t in (0, 2, 4):
            for ray, s, side in positions:
                if 8 <= s <= 24:
                    before = samples[t + 2][ray, s, side] - samples[t][ray, s, side]
                    after = samples[t + 4][ray, s + shift, side] - samples[t + 2][ray, s + shift, side]
                    difference.append(abs(before - after))
        errors[shift] = mean(difference)
    assert errors[8] < .65 * min(errors[0], errors[-8]), (mode, "no downstream crest", errors)
    print(f"{mode}: inner shoulder luminance swing {[round(a) for a in amplitude]}, core p95 {core95:.1f}, "
          f"left/right difference swing {mean(asymmetry):.1f}, "
          f"half-tick error {midpoint:.1f}/{step:.1f}, travel error downstream/static/upstream "
          f"{errors[8]:.1f}/{errors[0]:.1f}/{errors[-8]:.1f}, opposite-phase samples {mean(split):.0%}")


def check_contrast(folder, mode, load, quick=False):
    with (folder / f"{mode}-checker_a.csv").open() as f:
        probes = [(int(row["ray"]), int(row["section"]), float(row["offset"]), float(row["x"]), float(row["y"]))
                  for row in csv.DictReader(f)]
    axes = {i: [(x, y) for r, _, offset, x, y in probes if r == i and offset == 0] for i in (3, 4)}
    a, end_a = axes[3][0], axes[3][-1]
    b, end_b = axes[4][0], axes[4][-1]
    dx, dy = end_a[0] - a[0], end_a[1] - a[1]
    ex, ey = end_b[0] - b[0], end_b[1] - b[1]
    t = ((b[0] - a[0]) * ey - (b[1] - a[1]) * ex) / (dx * ey - dy * ex)
    assert 0 < t < 1, (mode, "fixture rays do not cross")
    cross_x, cross_y = math.floor(a[0] + t * dx), math.floor(a[1] + t * dy)

    collar = defaultdict(list)
    for prefix in (("",) if quick else ("", "fallback_")):
        first, inverse = load(prefix + "checker_a"), load(prefix + "checker_b")
        back_a, back_b = load(prefix + "checker_a", False), load(prefix + "checker_b", False)

        def transmission(p):
            back = max(abs(a - b) for a, b in zip(back_a.getpixel(p), back_b.getpixel(p)))
            assert back >= 45, (mode, prefix, "checker failed to change the rear scene", p, back)
            lit = max(abs(a - b) for a, b in zip(first.getpixel(p), inverse.getpixel(p)))
            return lit / back

        core, rim, outer = [], [], []
        brightness = []
        for ray, _, offset, sx, sy in probes:
            p = math.floor(sx), math.floor(sy)
            if abs(offset) < .10:
                core.append(transmission(p))
                if ray < 3 and offset == 0:  # interior shoulders are graded but still fully opaque
                    brightness.append(min(*first.getpixel(p), *inverse.getpixel(p)))
            elif ray == 0 and abs(offset) == .41:
                rim.append(transmission(p))
            elif ray == 0 and abs(offset) == .68:
                outer.append(transmission(p))
            elif ray < 3 and abs(offset) in (.15, .24):
                # Reversing the checker puts the same edge pixel in front of a dark or light material.
                # A purely additive fallback can agree over black but bleach the light board almost white.
                samples = [(back.getpixel(p), lit.getpixel(p)) for back, lit in ((back_a, first), (back_b, inverse))]
                for shade, (_, pixel) in zip(("dark", "light"), sorted(samples, key=lambda sample: sum(sample[0]))):
                    collar[prefix, abs(offset), shade].append(.299 * pixel[0] + .587 * pixel[1] + .114 * pixel[2])
        worst = sorted(core)[int(.99 * len(core))]
        assert worst < .04 and max(core) < .12, (mode, prefix, "rear board visible through the white core", worst, max(core))
        assert median(brightness) >= 241 and min(brightness) >= 225, (mode, prefix, "axis is dim or tinted", median(brightness))
        assert .50 < mean(rim) <= 1.03 and mean(outer) > .96, (mode, prefix, "wide or opaque feather", mean(rim), mean(outer))
        crossing = [transmission((cross_x + x, cross_y + y)) for x in (-1, 0, 1) for y in (-1, 0, 1)]
        assert max(crossing) < .04, (mode, prefix, "crossing shafts revealed their background", crossing)
        crossing_pixels = [im.getpixel((cross_x + dx, cross_y + dy)) for im in (first, inverse)
                           for dx in (-1, 0, 1) for dy in (-1, 0, 1)]
        assert min(min(pixel) for pixel in crossing_pixels) >= 225, (mode, prefix, "dark crossbar across white axes", crossing_pixels)
        print(f"{mode} {prefix or 'normal'}: core checker transmission p99 {worst:.1%}, "
              f"crossing max {max(crossing):.1%}, sheath {mean(rim):.1%}, exterior {mean(outer):.1%}")
    if not quick:
        for radius in (.15, .24):
            errors = [median(abs(a - b) for a, b in zip(collar["", radius, shade], collar["fallback_", radius, shade]))
                      for shade in ("dark", "light")]
            assert max(errors) < 18, (mode, radius, "fallback plasma diverges over the rear checker", errors)
            print(f"{mode}: regular/fallback median luminance error at {radius} blocks "
                  f"on dark/light materials {errors[0]:.1f}/{errors[1]:.1f} per 255")


def compare_output(folder, baseline, mode):
    def measurements(path):
        def load(scene, lit=True):
            with Image.open(path / f"{mode}-{scene}-{'on' if lit else 'empty'}.png") as image:
                return image.convert("RGB")
        # This part of the front view includes all five shafts, clear of boss, floor and muzzle VFX.
        gain = ImageChops.subtract(load("sustain").convert("L"), load("sustain", False).convert("L"))
        energy = ImageStat.Stat(gain.crop((40, 350, 760, 445))).sum[0]
        return energy, radial_luminance(path, mode, "sustain", load)[1]

    (old, old_width), (new, new_width) = measurements(baseline), measurements(folder)
    assert new > old * 1.05, (mode, "jet gained too little light", old, new)
    print(f"{mode}: integrated midshaft light {new / old:.2f}x; 95% diameter {old_width[0]:.3f} -> "
          f"{new_width[0]:.3f} blocks, half maximum {old_width[1]:.3f} -> {new_width[1]:.3f}")


def check_salvos(folder, mode, load):
    for scene, count in (("salvo_seven", 7), ("salvo_nine", 9), ("salvo_shed", 6)):
        diff = ImageChops.subtract(load(scene).convert("L"), load(scene, False).convert("L"))
        with (folder / f"{mode}-{scene}.csv").open() as file:
            samples = list(csv.DictReader(file))
        assert len(samples) == 9 and sum(int(s["active"]) for s in samples) == count
        for s in samples:
            x, y = round(float(s["x"])), round(float(s["y"]))
            energy = ImageStat.Stat(diff.crop((x - 1, y - 1, x + 2, y + 2))).mean[0]
            if int(s["active"]):
                assert energy > 90, (mode, scene, "authorized beam missing", s["ray"], energy)
            else:
                assert energy < 35, (mode, scene, "beam from inactive port", s["ray"], energy)


def check_floor_impact(folder, mode, load):
    with (folder / f"{mode}-impact-0.csv").open() as file:
        sample = [(float(s["radius"]), (round(float(s["x"])), round(float(s["y"]))))
                  for s in csv.DictReader(file)]
    # This mask includes the whole footprint of the ground wave. Outlying orange pixels above its
    # projected upper edge come from ejecta leaving the floor, not the contact light or beam shaft.
    disk = Image.new("L", (800, 600))
    ImageDraw.Draw(disk).polygon([p for r, p in sample if abs(r - 1.25) < 1e-5], fill=255)
    expanded = disk.filter(ImageFilter.MaxFilter(7))
    left, top, right, bottom = expanded.getbbox()
    rings, sparks, diffs = [], [], []
    for half in (0, 8, 16):
        before, after = load(f"free_jet-{half}"), load(f"impact-{half}")
        diff = ImageChops.difference(after, before).convert("L")
        diffs.append(diff)
        rings.append(sum(diff.getpixel(p) > 15 for r, p in sample if .62 < r < 1.25))
        sparks.append(sum(expanded.getpixel((x, y)) == 0 and diff.getpixel((x, y)) > 16
                          for y in range(max(0, top - 100), (top + bottom) // 2)
                          for x in range(left, right)))
    assert max(rings) > 15, (mode, "no expanding light beyond the old contact mark", rings)
    assert max(sparks) > 3, (mode, "no airborne light above the impact footprint", sparks)
    travel = ImageStat.Stat(ImageChops.difference(diffs[0], diffs[1]).crop((left, top, right, bottom))).sum[0]
    assert travel > 5000, (mode, "static impact at a sustained hit", travel)
    print(f"{mode}: 7/9/6 visible shafts, outer shockwave samples {rings}, airborne impact pixels {sparks}")


def shaft_mask(folder, mode, scene):
    mask = Image.new("L", (800, 600))
    path = folder / f"{mode}-{scene}-beam-edges.csv"
    samples = defaultdict(dict)
    with path.open() as f:
        for r in csv.DictReader(f):
            samples[int(r["ray"])][float(r["t"]), float(r["radius"])] = (float(r["x"]), float(r["y"]))
    lo, hi, width = .15, .88, .44
    for ray in samples.values():
        # Start beyond the caster and tail armor, which can legitimately occlude a translucent flank.
        def leading(r):
            start, end = ray[lo, r], ray[hi, r]
            return tuple(a + .54 * (b - a) for a, b in zip(start, end))
        ImageDraw.Draw(mask).polygon([leading(-width), leading(width), ray[hi, width], ray[hi, -width]], fill=255)
    return mask


def shaft_defects(folder, mode, scene, blank, load):
    background = load(blank, False).convert("L")
    gain = ImageChops.subtract(load(scene).convert("L"), background)
    mask = shaft_mask(folder, mode, scene)
    # A backdrop edge or the edge of cover is allowed to introduce local contrast. Elsewhere
    # a narrow trench that is darker than *both* sides cannot be the jet's smooth radial slope.
    backdrop_span = ImageChops.subtract(background.filter(ImageFilter.MaxFilter(3)), background.filter(ImageFilter.MinFilter(3)))
    smooth = backdrop_span.point(lambda v: 255 if v <= 10 else 0)
    mask = ImageChops.darker(mask, smooth)
    notch = Image.new("L", gain.size)
    for dx, dy in ((1, 0), (0, 1), (1, 1), (1, -1), (2, 0), (0, 2)):
        sides = ImageChops.darker(ImageChops.offset(gain, dx, dy), ImageChops.offset(gain, -dx, -dy))
        notch = ImageChops.lighter(notch, ImageChops.subtract(sides, gain))
    dark_gap = gain.point(lambda v: 255 if v <= 25 else 0)
    gaps = ImageChops.darker(dark_gap, ImageChops.darker(mask, notch.point(lambda v: 255 if v >= 70 else 0)))
    # The weaker signature is an open Bayer sample that lets the backdrop through on a lit flank.
    dark = gain.point(lambda v: 255 if v <= 6 else 0)
    pores = ImageChops.darker(dark, ImageChops.darker(mask, notch.point(lambda v: 255 if v >= 12 else 0)))
    return gaps, pores


def check_continuity(folder, mode, load):
    samples = {}
    for scene in ("sustain", "profile_oblique", "fallback_clear", "fallback_profile_oblique",
                  *(f"pulse-{t}" for t in (0, 1, 2, 4, 6, 8, 12, 16)),
                  *(f"{name}-{t}" for name in ("pursuit", "fallback_pursuit") for t in (0, 1, 4))):
        background = "sustain" if scene.startswith("pulse-") else scene.split("-")[0]
        gaps, pores = shaft_defects(folder, mode, scene, background, load)
        samples[scene] = (gaps.histogram()[255], pores.histogram()[255])
    assert not any(g or p for g, p in samples.values()), (mode, "dark gaps / open coverage pixels inside jets", samples)
    print(f"{mode}: no dark gaps or open coverage samples in {len(samples)} unobstructed shaft views and flow phases")


def check_particles(folder, mode, load):
    with (folder / f"{mode}-sustain-beam-edges.csv").open() as f:
        edge = {(float(s["t"]), float(s["radius"])): (float(s["x"]), float(s["y"]))
                for s in csv.DictReader(f) if s["ray"] == "2"}
    start, end = edge[.15, 0], edge[.88, 0]
    dx, dy = end[0] - start[0], end[1] - start[1]
    length = math.hypot(dx, dy)
    # A billboard's footprint scales with the distance from the camera. Compare only samples
    # covered by the red interior in BOTH placements, using the matching two empty-scene controls.
    clean, jet = load("sustain", False), load("sustain")
    back_control, back = load("particle_back", False), load("particle_back")
    front_control, front = load("particle_front", False), load("particle_front")
    bands = (("core", 0, .109), ("inner", .128, .154), ("bright", .154, .195),
             ("feather", .31, .42), ("exterior", .64, .80))
    losses, exterior = defaultdict(list), []
    for y in range(math.floor(start[1]), math.ceil(end[1])):
        for x in range(math.floor(min(start[0], end[0])) - 55, math.ceil(max(start[0], end[0])) + 55):
            offset_x, offset_y = x + .5 - start[0], y + .5 - start[1]
            t = (offset_x * dx + offset_y * dy) / (length * length)
            if not .2 < t < .9:
                continue
            diameter = math.hypot(*((1 - t) * (edge[.15, .44][i] - edge[.15, -.44][i])
                                     + t * (edge[.88, .44][i] - edge[.88, -.44][i]) for i in (0, 1)))
            radius = .88 * abs(dx * offset_y - dy * offset_x) / (length * diameter)
            zone = next((name for name, lo, hi in bands if lo <= radius < hi), None)
            if zone is None:
                continue
            xy = x, y
            controls = back_control.getpixel(xy), front_control.getpixel(xy)
            if any(r - clean.getpixel(xy)[0] < 80 or r - g < 117 for r, g, _ in controls):
                continue
            lit = jet.getpixel(xy)[1]
            losses[zone].append((lit - back.getpixel(xy)[1], lit - front.getpixel(xy)[1]))
            if zone == "exterior":
                exterior.append(max(abs(a - b) for im, c in zip((back, front), controls)
                                    for a, b in zip(im.getpixel(xy), c)))
    assert all(len(losses[name]) > 90 for name, _, _ in bands), (mode, "smoke missed its reference jet")
    drop = {name: tuple(mean(v) for v in zip(*samples)) for name, samples in losses.items()}
    assert abs(drop["core"][0]) < 2 and drop["core"][1] > 140, (mode, "smoke/core order", drop["core"])
    assert drop["inner"][0] < 12 and drop["inner"][1] > 100, (mode, "smoke/inner shoulder order", drop["inner"])
    assert drop["bright"][0] < 40 and drop["bright"][1] > 85, (mode, "smoke/bright shoulder order", drop["bright"])
    assert drop["feather"][0] < drop["feather"][1] and median(exterior) < 3, (mode, "smoke/feather order", drop, median(exterior))
    print(f"{mode}: green lost to rear/front smoke on the white core {drop['core'][0]:.1f}/{drop['core'][1]:.1f}, "
          f"inner shoulder {drop['inner'][0]:.1f}/{drop['inner'][1]:.1f}, bright shoulder "
          f"{drop['bright'][0]:.1f}/{drop['bright'][1]:.1f}, exterior median color delta {median(exterior):.0f}")


def radial_luminance(folder, mode, scene, load):
    with (folder / f"{mode}-{scene}-radii.csv").open() as file:
        sections = defaultdict(dict)
        for row in csv.DictReader(file):
            sections[int(row["ray"]), int(row["section"])][int(row["offset"])] = (float(row["x"]), float(row["y"]))
    gain = ImageChops.subtract(load(scene).convert("L"), load(scene, False).convert("L"))

    def read(position):
        # Projected screen positions refer to pixel edges. Interpolate the four pixel centers.
        x, y = position[0] - .5, position[1] - .5
        ix, iy = math.floor(x), math.floor(y)
        x, y = x - ix, y - iy
        a, b = gain.getpixel((ix, iy)), gain.getpixel((ix + 1, iy))
        c, d = gain.getpixel((ix, iy + 1)), gain.getpixel((ix + 1, iy + 1))
        return (1 - y) * ((1 - x) * a + x * b) + y * ((1 - x) * c + x * d)

    profiles = []
    for points in sections.values():
        center = read(points[0])
        if center < 80:
            continue
        for sign in (-1, 1):
            profile = [read(points[i * sign]) / center for i in range(45)]
            # A different jet or the illuminated body crossing the outer probe is not this shaft's profile.
            if max(profile[38:]) < .30:
                profiles.append(profile)
    assert len(profiles) >= 35, (mode, scene, "insufficient isolated cross sections", len(profiles))
    curve = [median(levels) for levels in zip(*profiles)]

    def diameter(level):
        i = next((i for i in range(1, len(curve)) if curve[i] < level), len(curve) - 1)
        fraction = (curve[i - 1] - level) / max(1e-6, curve[i - 1] - curve[i])
        return .02 * (i - 1 + min(1, max(0, fraction)))

    return curve, (diameter(.95), diameter(.50), diameter(.10))


def interpolate_profile(curve, radius):
    # The perpendicular rulers sample the shaft every .01 world block.
    index = min(max(radius * 100, 0), len(curve) - 1)
    lo, hi = math.floor(index), math.ceil(index)
    return curve[lo] + (curve[hi] - curve[lo]) * (index - lo)


def compare_white_jet(folder, baseline, mode, quick=False):
    def measurements(path, scene):
        def load(name, lit=True):
            with Image.open(path / f"{mode}-{name}-{'on' if lit else 'empty'}.png") as shot:
                return shot.convert("RGB")
        _, (peak, half, feather) = radial_luminance(path, mode, scene, load)
        colors = load(scene)
        # Compare color at 70% of each jet's half-maximum radius. Sampling the same fixed
        # distance would report a whiter sheath even if the effect were only scaled up.
        radius = .70 * half / 2
        columns = [round(radius * 100) - 1, round(radius * 100), round(radius * 100) + 1]
        ratios = defaultdict(list)
        with (path / f"{mode}-{scene}-radii.csv").open() as f:
            for sample in csv.DictReader(f):
                offset = abs(int(sample["offset"]))
                if offset in columns:
                    xy = math.floor(float(sample["x"])), math.floor(float(sample["y"]))
                    rgb = colors.getpixel(xy)
                    if max(rgb):
                        ratios[offset].append(min(rgb) / max(rgb))
        collar = interpolate_profile([median(ratios[k]) for k in columns], radius - columns[0] / 100)
        return peak, half, feather, collar

    scenes = ("sustain", "profile_oblique")
    if not quick:
        scenes += ("fallback_clear", "fallback_profile_oblique")
    for scene in scenes:
        old_peak, old_half, old_feather, old_collar = measurements(baseline, scene)
        peak, half, feather, collar = measurements(folder, scene)
        assert old_half * 1.04 < half < old_half * 1.30, (mode, scene, "change in jet caliber", old_half, half)
        assert peak > old_peak * 1.025 and feather < old_feather * 1.25, (mode, scene, "jet peak/feather widths", peak, feather)
        assert collar - old_collar > .045, (mode, scene, "collar did not become whiter at equivalent radius", old_collar, collar)
        print(f"{mode} {scene}: half-maximum {old_half:.3f} -> {half:.3f} blocks, bright peak {old_peak:.3f} -> "
              f"{peak:.3f}, outer feather {old_feather:.3f} -> {feather:.3f}; inner collar RGB min/max "
              f"{old_collar:.0%} -> {collar:.0%}")


def check_radial_luminance(folder, mode, scene, load):
    curve, (bright, half, _) = radial_luminance(folder, mode, scene, load)
    assert bright < .15 and bright < half * .54, (mode, scene, "flat white tube", bright, half)
    # Test the shape independently of caliber. The white peak, collar and transparent feather
    # should remain distinct when the whole shaft scales, including in the fallback material.
    near, mid, far, shoulder, edge = [interpolate_profile(curve, ratio * half / 2) for ratio in (.36, .59, .78, 1.44, 2.09)]
    assert .66 < near < .96 and .45 < mid < .84 and .33 < far < .73, (
        mode, scene, "center-to-edge falloff of the solid core", near, mid, far)
    assert far > shoulder + .13 and shoulder > edge + .04, (mode, scene, "hard or flat shoulders", shoulder, edge)
    assert all(curve[i + 2] < curve[i] + .045 for i in range(30)), (mode, scene, "bright annulus around the axis")
    print(f"{mode} {scene}: white plateau {bright:.3f} blocks; half-maximum {half:.3f}; "
          "relative gain at .36/.59/.78/1.44/2.09 half-maximum radii "
          + "/".join(f"{value:.0%}" for value in (near, mid, far, shoulder, edge)))


def check_player_width(eye, spans):
    # Measure across the projected axis in pixels, so a jet pointing towards the
    # player has to pass the same check as a jet crossing the view sideways.
    widths = {205: [], 230: []}
    for corners in spans.values():
        start, end = [tuple((p + q) / 2 for p, q in zip(a, b))
                      for a, b in ((corners[0], corners[1]), (corners[2], corners[3]))]
        dx, dy = end[0] - start[0], end[1] - start[1]
        length = math.hypot(dx, dy)
        nx, ny = -dy / length, dx / length
        per_ray = {cut: [] for cut in widths}
        for t in (.24, .34, .44, .54, .64, .74):
            x, y = start[0] + t * dx, start[1] + t * dy
            if not (32 <= x < eye.width - 32 and 32 <= y < eye.height - 32):
                continue
            profile = [min(eye.getpixel((math.floor(x + d * nx), math.floor(y + d * ny))))
                       for d in range(-32, 33)]
            for cut, slices in per_ray.items():
                assert profile[32] >= cut, ("jet axis missing", t, profile[32])
                left = next(i for i in range(32, -1, -1) if profile[i] < cut)
                right = next(i for i in range(32, 65) if profile[i] < cut)
                slices.append(right - left - 1)
        for cut, slices in per_ray.items():
            assert len(slices) >= 2, ("not enough unobstructed jet samples", slices)
            widths[cut].extend(slices)
    for cut, values in widths.items():
        lo, hi = min(values), max(values)
        print(f"Player-eye width at {cut}/255: {lo}–{hi} px")
        assert hi - lo <= 2, ("uneven player-eye jet width", cut, lo, hi)


def verify(folder, mode, quick=False):
    def load(scene, lit=True):
        with Image.open(folder / f"{mode}-{scene}-{'on' if lit else 'empty'}.png") as image:
            return image.convert("RGB")

    with (folder / f"{mode}-sustain.csv").open() as file:
        centers = [(round(float(row["x"])), round(float(row["y"]))) for row in csv.DictReader(file)]
    assert len(centers) == 5
    clear_background = load("sustain", False)

    def energy(scene, paired=True):
        image = load(scene)
        background = load(scene, False) if paired else clear_background
        values = []
        for x, y in centers:
            box = (x - 2, y - 2, x + 3, y + 3)
            rgb = ImageStat.Stat(image.crop(box)).mean
            base = ImageStat.Stat(background.crop(box)).mean
            values.append((rgb[1] + rgb[2] - base[1] - base[2]) / 2)
        return values

    clear = energy("sustain")
    assert min(clear) > 35, (mode, "a physical shaft is missing at a projected contact line", clear)
    # Sample the actual feathered edge of the third beam, which is slanted in the split fan.
    wide = load("sustain")
    x, y = centers[2]
    delta = ImageChops.difference(wide, clear_background)
    # Locate the feather by its brightness relative to the measured core; a thinner jet moves it inward.
    def signal(box):
        return ImageStat.Stat(delta.crop(box)).mean[1]
    bands = [(x - dx - 3, y - 8, x - dx + 3, y + 8) for dx in range(8, 33)]
    band = min(bands, key=lambda box: abs(signal(box) - .38 * clear[2]))
    halo_signal = signal(band)
    assert 15 < halo_signal < clear[2] * .85, (mode, "stipple probe missed the halo", halo_signal)
    left, top, right, bottom = band
    rows_above = wide.crop((left, top - 1, right, bottom - 1))
    rows_below = wide.crop((left, top + 1, right, bottom + 1))
    # Subtract the linear slope of a slanted feather. A dotted coverage mask alternates around that slope.
    ripple = ImageStat.Stat(ImageChops.difference(wide.crop(band), Image.blend(rows_above, rows_below, .5))).mean[1]
    assert ripple < 10, (mode, "stippled ray halo", ripple)
    # A polygonal core can leave a subpixel slit against the ribbon's inner border. A scan
    # across the seam then has a background pixel between the hot cylinder and bright rim.
    with (folder / f"{mode}-checker_a.csv").open() as f:
        rulers = defaultdict(list)
        for row in csv.DictReader(f):
            offset = float(row["offset"])
            if row["ray"] == "2" and offset in (0, .15):
                rulers[offset].append((float(row["x"]), float(row["y"])))

    def line_x(offset, screen_y):
        (x1, y1), (x2, y2) = rulers[offset][0], rulers[offset][-1]
        return x1 + (screen_y - y1) * (x2 - x1) / (y2 - y1)

    holes = []
    for sy in range(y - 40, y + 40):
        for sx in range(x - 24, x + 24):
            center_g = wide.getpixel((sx, sy))[1]
            if abs(center_g - clear_background.getpixel((sx, sy))[1]) > 6:
                continue
            neighbours = [wide.getpixel((sx + step, sy)) for step in (-1, 1)]
            if min(c[1] for c in neighbours) > center_g + 35:
                axis_x = line_x(0, sy + .5)
                radius = abs(.15 * (sx + .5 - axis_x) / (line_x(.15, sy + .5) - axis_x))
                if radius < .15:
                    holes.append(radius)
    # Occasional open coverage samples belong to the translucent feather. A regular dotted
    # line, or a single clear background sample in the solid core/rim, is a regression.
    assert all(radius > .125 for radius in holes) and len(holes) <= 4, (mode, "pinholes at solid edge", holes)
    if quick:
        print(f"{mode}: detrended halo ripple {ripple:.2f}, sparse exterior samples {len(holes)}")
        check_contrast(folder, mode, load, quick=True)
        for scene in ("sustain", "profile_oblique"):
            check_radial_luminance(folder, mode, scene, load)
        return

    # Each full-bright core is (255,255,252); specular hits on the pale hair can reach (255,255,255).
    eye = load("player_eye")
    spans = defaultdict(list)
    with (folder / f"{mode}-player_eye-shafts.csv").open() as f:
        for row in csv.DictReader(f):
            spans[int(row["ray"])].append((float(row["x"]), float(row["y"])))
    footprint = Image.new("L", eye.size)
    check_player_width(eye, spans)
    pen = ImageDraw.Draw(footprint)
    for corners in spans.values():
        pen.polygon(corners, fill=255)
    with (folder / f"{mode}-player_eye.csv").open() as file:
        for row in csv.DictReader(file):
            x, y = round(float(row["x"])), round(float(row["y"]))
            box = (x - 16, y - 12, x + 16, y + 12)
            region = eye.crop(box)
            assert not footprint.crop(box).getbbox(), (mode, "graded shaft crosses projected " + row["part"])
            colors = region.getcolors(maxcolors=region.width * region.height)
            solid = sum(count for count, (r, g, b) in colors if r >= 254 and g >= 254 and 250 <= b <= 253)
            assert solid / (region.width * region.height) < .025, (mode, "shaft covers frontal " + row["part"], solid)
    for stage in ("rise", "lock", "cutoff", "exposed"):
        remaining = energy(stage, paired=False)
        assert max(remaining) < min(clear) * 0.4, (mode, stage, "shaft visible outside firing ticks", remaining)
    for stage in ("ignition", "last"):
        assert min(energy(stage, paired=False)) > 25, (mode, stage, "shaft missing during active contact")

    back, front = energy("glass_back"), energy("glass_front")
    assert mean(back) > mean(clear) * 0.55, (mode, "rear glass covered foreground rays", back, clear)
    assert 2 < mean(front) < mean(back) * 0.85, (mode, "front glass should transmit and tint the shafts", front, back)
    assert min(energy("wall_back")) > 25, (mode, "background wall obscured foreground rays")
    wall_diff = ImageChops.difference(load("wall_front"), load("wall_front", False))
    assert max(c[1] for c in wall_diff.crop((160, 180, 640, 440)).getextrema()) <= 5, (mode, "solid wall leaked rays")
    edge = energy("wall_edge")
    assert min(edge[:2]) > 25 and max(edge[3:]) < 5, (mode, "foreground wall did not cut just its half of the fan", edge)

    for stage in ("face_lock", "face_hit"):
        wall = ImageChops.difference(load(stage), load(stage, False)).convert("L")
        with (folder / f"{mode}-{stage}.csv").open() as file:
            samples = list(csv.DictReader(file))
        def changed(supported):
            points = {(round(float(row["x"])), round(float(row["y"]))) for row in samples if (row["supported"] == "1") == supported}
            return sum(wall.getpixel(p) >= 22 for p in points)
        assert changed(True) > 18, (mode, stage, "no mark on the vertical face")
        if stage == "face_lock":
            assert changed(False) <= 3, (mode, "warning decal floating off the support")

    fallback = energy("fallback_clear")
    fallback_back = energy("fallback_glass_back")
    fallback_front = energy("fallback_glass_front")
    assert min(fallback) > 25, (mode, "fallback core missing", fallback)
    assert mean(fallback_back) > 25, (mode, "rear glass erases fallback core")
    assert 2 < mean(fallback_front) < 0.90 * mean(fallback_back), (mode, "fallback glass ordering", fallback_front, fallback_back)
    assert max(energy("fallback_wall")) < 5, (mode, "fallback penetrated a solid wall")
    for scene, prefix in (("sustain", ""), ("fallback_clear", "fallback_")):
        plain = load(scene)
        behind = load(prefix + "glass_back")
        ahead = load(prefix + "glass_front")
        for p in centers:
            core = plain.getpixel(p)
            assert max(abs(a - b) for a, b in zip(core, behind.getpixel(p))) <= 4, (mode, prefix, "rear glass tinted core", p)
            through = ahead.getpixel(p)
            assert through[0] > through[2] + 15 and through[2] + 15 < core[2], (mode, prefix, "front red glass failed to tint core", p)

    # The oblique camera is centered on the outer muzzle. Read the two copper intake ribbons
    # on either side of it, outside the bright white star and the cyan shaft.
    intake = []
    for half in (0, 8):
        muzzle = load(f"nozzle-{half}")
        cx, cy = muzzle.width // 2, muzzle.height // 2
        ribbons = set()
        for sign in (-1, 1):
            flank = set()
            for dx in range(30, 91):
                for dy in range(-90, 91):
                    if dx * dx + dy * dy > 90 ** 2:
                        continue
                    point = (cx + sign * dx, cy + dy)
                    r, g, b = muzzle.getpixel(point)
                    if r - b > 18 and g - b > 4 and r - g > 5 and b < 220:
                        flank.add(point)
            assert 15 < len(flank) < 800, (mode, "missing or oversized copper intake", sign, len(flank))
            ribbons.update(flank)
        intake.append(ribbons)
    assert len(intake[0] ^ intake[1]) > 20, (mode, "stationary light on both intake strands")

    axis = ImageChops.difference(load("down_axis"), load("down_axis", False))
    center = ImageStat.Stat(axis.crop((350, 250, 450, 350))).mean
    assert mean(center) > 8, (mode, "near-axial view lost its core", center)
    axial = load("down_axis")
    axial_empty = load("down_axis", False)
    filled = 0
    for bx in range(385, 415):
        for by in range(285, 315):
            pixel, backdrop = axial.getpixel((bx, by)), axial_empty.getpixel((bx, by))
            filled += min(pixel) > 170 and max(abs(a - b) for a, b in zip(pixel, backdrop)) > 30
    assert filled > .30 * 900, (mode, "near-axial cap looked hollow", filled)
    red, green, blue = axial.split()
    minimum = ImageChops.darker(ImageChops.darker(red, green), blue)
    white = sum(minimum.histogram()[245:]) / (minimum.width * minimum.height)
    assert white < 0.65, (mode, "near-camera view washed out", white)
    check_contrast(folder, mode, load)
    check_output(folder, mode)
    check_salvos(folder, mode, load)
    check_floor_impact(folder, mode, load)
    check_continuity(folder, mode, load)
    check_particles(folder, mode, load)
    for scene in ("sustain", "profile_oblique", "fallback_clear", "fallback_profile_oblique"):
        check_radial_luminance(folder, mode, scene, load)
    print(f"{mode}: five core signals {[round(v) for v in clear]}, "
          f"front/rear glass {mean(front):.1f}/{mean(back):.1f}, "
          f"fallback front/rear {mean(fallback_front):.1f}/{mean(fallback_back):.1f}, "
          f"halo scanline delta {ripple:.2f}, sparse exterior samples {len(holes)}, "
          f"cutoff {max(energy('cutoff', False)):.1f}, near-axis clipped white {white:.1%}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", nargs="?", type=Path)
    subset = parser.add_mutually_exclusive_group()
    subset.add_argument("--quick", action="store_true", help="check the Fast subset from -PnineTailsRayQuick")
    subset.add_argument("--seams", action="store_true", help="check the Fast subset from -PnineTailsRaySeams")
    parser.add_argument("--baseline", type=Path, help="compare light output with a pre-salvo capture of the same view")
    parser.add_argument("--white-baseline", type=Path, help="compare shaft caliber and color with the previous jet")
    args = parser.parse_args()
    default_folder = "screenshots-quick" if args.quick else "screenshots-seams" if args.seams else "screenshots"
    folder = args.folder or Path("build/nine-tails-rays-review") / default_folder
    for graphics in (("fast",) if args.quick or args.seams else ("fast", "fancy", "fabulous")):
        if args.seams:
            def load(scene, lit=True):
                with Image.open(folder / f"{graphics}-{scene}-{'on' if lit else 'empty'}.png") as image:
                    return image.convert("RGB")
            check_continuity(folder, graphics, load)
        else:
            verify(folder, graphics, args.quick)
        if args.baseline:
            compare_output(folder, args.baseline, graphics)
        if args.white_baseline:
            compare_white_jet(folder, args.white_baseline, graphics, args.quick)
