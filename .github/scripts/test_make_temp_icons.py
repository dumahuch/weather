import re
import unittest
from pathlib import Path

import make_temp_icons as icons

ROOT = Path(__file__).resolve().parents[2]


class MakeTempIconsTest(unittest.TestCase):
    """Правила раскладки и готовые значки; шрифт для этого не нужен."""

    def test_text(self):
        self.assertEqual("8°", icons.text_of(8))
        self.assertEqual("−9°", icons.text_of(-9))
        self.assertEqual("−10", icons.text_of(-10))
        self.assertEqual("0°", icons.text_of(0))

    def test_digits_keep_height_and_degree_hangs_from_the_top(self):
        placed, _ = icons.place([("8", (10, 0, 60, 100)), ("°", (0, 60, 40, 100))], cap=100)
        kx, ky, dx, dy = placed[1]
        self.assertAlmostEqual(icons.CAP / 100, placed[0][1])
        self.assertAlmostEqual(icons.CAP, 100 * ky + dy)
        self.assertAlmostEqual(50 * icons.CAP / 100 + icons.GAP, 0 * kx + dx)

    def test_widest_that_fits(self):
        self.assertEqual(icons.WDTH_MAX, icons.widest_fitting(lambda w: 1))
        self.assertEqual(47, icons.widest_fitting(lambda w: icons.WIDTH + (w - 47)))
        self.assertEqual(icons.WDTH_MIN, icons.widest_fitting(lambda w: 99))

    def test_ready_icons_have_one_digit_height(self):
        """Как у часов: ни один значок не ниже и не выше другого (раньше «−12°» был вдвое ниже «8°»)."""
        for t in range(icons.LO, icons.HI + 1):
            name = f"ic_temp_m{-t}" if t < 0 else f"ic_temp_{t}"
            text = (ROOT / f"app/src/main/res/drawable/{name}.xml").read_text(encoding="utf-8")
            low, high = vertical_extent(re.search(r'pathData="([^"]*)"', text).group(1))
            self.assertAlmostEqual(icons.CAP, high - low, delta=0.8, msg=name)
            self.assertGreaterEqual(low, 0, name)
            self.assertLessEqual(high, icons.VIEW, name)


def vertical_extent(path):
    """Наименьший и наибольший y контура из команд M, L, H, V, Q, C, Z (их пишет SVGPathPen)."""
    ys = []
    for command, body in re.findall(r"([MLHVQCZ])([^MLHVQCZ]*)", path):
        numbers = [float(n) for n in re.findall(r"-?\d*\.?\d+", body)]
        if command == "V":
            ys += numbers
        elif command != "H":
            ys += numbers[1::2]
    return min(ys), max(ys)


if __name__ == "__main__":
    unittest.main()
