"""Check the real client screenshots from nine-tails-depth.gradle -PnineTailsRays (Pillow)."""

import argparse
import csv
import math
from collections import defaultdict
from pathlib import Path
from statistics import mean

from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageStat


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
                  *(f"{name}-{t}" for name in ("pursuit", "fallback_pursuit") for t in (0, 1, 4))):
        background = scene.split("-")[0]
        gaps, pores = shaft_defects(folder, mode, scene, background, load)
        samples[scene] = (gaps.histogram()[255], pores.histogram()[255])
    assert not any(g or p for g, p in samples.values()), (mode, "dark gaps / open coverage pixels inside jets", samples)
    print(f"{mode}: no dark gaps or open coverage samples in {len(samples)} unobstructed shaft views")


def verify(folder, mode):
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
    for stage in ("rise", "lock", "cutoff", "exposed"):
        remaining = energy(stage, paired=False)
        assert max(remaining) < min(clear) * 0.4, (mode, stage, "shaft visible outside firing ticks", remaining)
    for stage in ("ignition", "last"):
        assert min(energy(stage, paired=False)) > 25, (mode, stage, "shaft missing during active contact")

    back, front = energy("glass_back"), energy("glass_front")
    assert mean(back) > mean(clear) * 0.55, (mode, "rear glass covered foreground rays", back, clear)
    # Like the forge beam, the jets are added after glass, so front glass neither hides nor tints them.
    assert mean(front) > mean(clear) * 0.55, (mode, "front glass covered the shafts", front, clear)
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
    assert min(mean(fallback_back), mean(fallback_front)) > 25, (mode, "glass erases fallback core", fallback_back, fallback_front)
    assert max(energy("fallback_wall")) < 5, (mode, "fallback penetrated a solid wall")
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
    check_salvos(folder, mode, load)
    check_floor_impact(folder, mode, load)
    check_continuity(folder, mode, load)
    print(f"{mode}: five core signals {[round(v) for v in clear]}, "
          f"front/rear glass {mean(front):.1f}/{mean(back):.1f}, "
          f"fallback front/rear {mean(fallback_front):.1f}/{mean(fallback_back):.1f}, "
          f"cutoff {max(energy('cutoff', False)):.1f}, near-axis clipped white {white:.1%}")


if __name__ == "__main__":
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("folder", nargs="?", type=Path)
    parser.add_argument("--seams", action="store_true", help="check the Fast subset from -PnineTailsRaySeams")
    args = parser.parse_args()
    default_folder = "screenshots-seams" if args.seams else "screenshots"
    folder = args.folder or Path("build/nine-tails-rays-review") / default_folder
    for graphics in (("fast",) if args.seams else ("fast", "fancy", "fabulous")):
        if args.seams:
            def load(scene, lit=True):
                with Image.open(folder / f"{graphics}-{scene}-{'on' if lit else 'empty'}.png") as image:
                    return image.convert("RGB")
            check_continuity(folder, graphics, load)
        else:
            verify(folder, graphics)
