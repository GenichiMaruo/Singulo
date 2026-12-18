"""The panels share a full celestial sphere, including both poles and the horizon."""
from pathlib import Path
import unittest

from PIL import Image, ImageOps


SKIES = Path(__file__).resolve().parents[1] / 'src/generated/resources/assets/singulo/textures/artificial_sky'


class ArtificialSkyTests(unittest.TestCase):
    def test_space_sun_and_lit_planet(self):
        with Image.open(SKIES / 'space.png') as image:
            sky = ImageOps.grayscale(image.convert('RGB'))

        def brightness(azimuth, elevation):
            x = round(sky.width * azimuth / 360)
            y = round(sky.height * (90 - elevation) / 180)
            return sky.crop((x - 6, y - 6, x + 6, y + 6)).getextrema()

        # A full patch of sunlight distinguishes the solar disk from a lone bright star.
        self.assertGreater(brightness(297, 32)[0], 230)
        # Sample the two sides of the planet clear of the rings.
        lit, _ = brightness(7, 66)
        _, dark = brightness(60, 51)
        self.assertGreater(lit, dark + 30)

    def test_black_hole_at_eye_level_facing_north(self):
        with Image.open(SKIES / 'black_hole.png') as image:
            sky = image.convert('RGB')
        # North is the wrap seam. Both sides must show the shadow straight ahead
        # and the warm arcs above and below the horizon.
        horizon = sky.height // 2
        for x in (0, sky.width - 1):
            self.assertLess(max(sky.getpixel((x, horizon))), 25)
        for x in (6, sky.width - 7):
            shadow = sky.crop((x - 6, horizon - 8, x + 7, horizon + 8))
            self.assertLess(ImageOps.grayscale(shadow).getextrema()[1], 25)
            for y in (horizon - 135, horizon + 150):
                red, green, blue = sky.getpixel((x, y))
                self.assertGreater(red, 180)
                self.assertGreater(green, blue + 40)

    def test_panorama_seams_and_poles(self):
        for name in ('dawn', 'sunset', 'night', 'space', 'black_hole'):
            with self.subTest(name=name), Image.open(SKIES / f'{name}.png') as image:
                w, h = image.size
                self.assertEqual((w, h), (2048, 1024))
                self.assertEqual(image.crop((0, 0, 1, h)).tobytes(), image.crop((w - 1, 0, w, h)).tobytes())
                for y in (0, h - 1):
                    self.assertEqual(len(image.crop((0, y, w, y + 1)).getcolors()), 1)
                upper = image.crop((0, 0, w, h // 2))
                lower = ImageOps.flip(image.crop((0, h // 2, w, h)))
                # At the equator the black hole uses one continuous image. Only the
                # outermost projected texel is shared, so the disk can cross at an angle.
                guard = 2 if name == 'black_hole' else 8
                band = (0, h // 2 - guard, w, h // 2)
                self.assertEqual(upper.crop(band).tobytes(), lower.crop(band).tobytes())
                if name == 'black_hole':
                    # The two source hemispheres now meet at east and west.
                    for x in (w // 4, 3 * w // 4):
                        west = image.crop((x - 8, 0, x, h))
                        east = image.crop((x, 0, x + 8, h))
                        self.assertEqual(west.tobytes(), ImageOps.mirror(east).tobytes())
                self.assertNotEqual(upper.tobytes(), lower.tobytes())
