#!/usr/bin/env python3
"""Значки строки состояния с числом температуры: векторные ресурсы из цифр Google Sans Flex (шрифт часов Pixel).

Часы Android стоят рядом, поэтому главное правило: высота цифр у всех значков одна и та же ([CAP] из 24, на Pixel
это высота цифр часов), меняется только ширина начертания. Раньше надпись растягивали до краёв, и «8°» выходила вдвое
выше «−12°». От −10 и ниже знака градуса нет: с ним двузначное число с минусом в квадрат не помещается.

Запуск (нужен fonttools): python3 .github/scripts/make_temp_icons.py . GoogleSansFlex.ttf
Шрифт в репозиторий не кладём, в приложение попадают только контуры цифр. Файл шрифта (OFL 1.1):
https://github.com/google/fonts/tree/main/ofl/googlesansflex, проверяется по сумме FONT_SHA256.
"""
import hashlib
import sys
from pathlib import Path

LO, HI = -50, 55
VIEW = 24.0
CAP = 17.0  # высота цифр
WIDTH = 23.6  # надпись не шире
WEIGHT, ROUND = 620, 100
WDTH_MAX, WDTH_MIN = 100, 25
# Знак градуса и минус мельче цифр (по ширине, по высоте): у минуса толщина черты убавлена меньше длины, чтобы не терялась.
SMALLER = {"°": (0.72, 0.72), "−": (0.56, 0.80)}
GAP = 1.0  # просвет между соседними знаками
FONT_SHA256 = "a9ac770798857d5e8ac593ced42b22e40a7c08cec98319f92b0eccc2783a77ba"


def text_of(t: int) -> str:
    """«8°», «−7°», «−12»."""
    return ("−" if t < 0 else "") + str(abs(t)) + ("°" if t > -10 else "")


def place(boxes, cap):
    """Раскладка знаков: для каждого (масштаб x, масштаб y, сдвиг x, сдвиг y) в клетках значка и ширина всей надписи.

    boxes: (знак, (x0, y0, x1, y1)) в единицах шрифта, cap: высота цифры там же. Просветы заданы между краями
    контуров, а не полями шрифта: иначе у узкой «1» и круглой «0» они разные.
    """
    unit = CAP / cap
    x, out = 0.0, []
    for char, (x0, y0, x1, y1) in boxes:
        kx, ky = (unit * k for k in SMALLER.get(char, (1.0, 1.0)))
        # Градус висит у верха цифр, минус стоит посередине их высоты, цифры на общей линии.
        if char == "°":
            dy = cap * unit - y1 * ky
        elif char == "−":
            dy = cap * unit / 2 - (y0 + y1) / 2 * ky
        else:
            dy = 0.0
        out.append((kx, ky, x - x0 * kx, dy))
        x += (x1 - x0) * kx + GAP
    return out, x - GAP


def widest_fitting(measure):
    """Самое широкое начертание (ось ширины), при котором надпись помещается; measure(wdth) это её ширина.

    Не помещается и самое узкое («44°», «−44»): берётся оно, остаток [outline] поджимает по ширине, высота прежняя.
    """
    for wdth in range(WDTH_MAX, WDTH_MIN - 1, -1):
        if measure(wdth) <= WIDTH:
            return wdth
    return WDTH_MIN


class Digits:
    """Контуры цифр в нужном начертании; начертания запоминаются, каждое считается около секунды."""

    def __init__(self, path: Path):
        data = path.read_bytes()
        if hashlib.sha256(data).hexdigest() != FONT_SHA256:
            raise SystemExit("файл шрифта не тот: сумма не совпала")
        from fontTools import subset
        from fontTools.ttLib import TTFont
        from fontTools.varLib import instancer

        font = TTFont(path)
        options = subset.Options(layout_features=[])
        keep = subset.Subsetter(options)
        keep.populate(text="0123456789−°")
        keep.subset(font)
        fixed = {"wght": WEIGHT, "ROND": ROUND, "slnt": 0, "opsz": 18, "GRAD": 0}
        axes = {a.axisTag for a in font["fvar"].axes}
        self._font = instancer.instantiateVariableFont(font, {k: v for k, v in fixed.items() if k in axes})
        self._cache = {}

    def at(self, wdth: int):
        from copy import deepcopy
        from fontTools.varLib import instancer

        if wdth not in self._cache:
            font = instancer.instantiateVariableFont(deepcopy(self._font), {"wdth": wdth})
            self._cache[wdth] = (font.getGlyphSet(), font.getBestCmap())
        return self._cache[wdth]

    def boxes(self, text: str, wdth: int):
        from fontTools.pens.boundsPen import BoundsPen

        glyphs, cmap = self.at(wdth)
        out = []
        for char in text:
            pen = BoundsPen(glyphs)
            glyphs[cmap[ord(char)]].draw(pen)
            out.append((char, pen.bounds))
        return out

    def cap(self, wdth: int) -> float:
        # «1» без круглых выступов сверху и снизу: по ней меряется высота цифр.
        return self.boxes("1", wdth)[0][1][3]


def outline(digits: Digits, text: str) -> str:
    from fontTools.pens.svgPathPen import SVGPathPen
    from fontTools.pens.transformPen import TransformPen

    wdth = widest_fitting(lambda w: place(digits.boxes(text, w), digits.cap(w))[1])
    placed, width = place(digits.boxes(text, wdth), digits.cap(wdth))
    glyphs, cmap = digits.at(wdth)
    squeeze = min(1.0, WIDTH / width)
    left, base = (VIEW - width * squeeze) / 2, (VIEW + CAP) / 2
    pen = SVGPathPen(glyphs, ntos=lambda v: ("%.2f" % v).rstrip("0").rstrip("."))
    for char, (kx, ky, dx, dy) in zip(text, placed):
        glyphs[cmap[ord(char)]].draw(TransformPen(pen, (kx * squeeze, 0, 0, -ky, left + dx * squeeze, base - dy)))
    return pen.getCommands()


def main() -> None:
    root = Path(sys.argv[1])
    digits = Digits(Path(sys.argv[2]))
    out = root / "app/src/main/res/drawable"
    for old in out.glob("ic_temp_*.xml"):
        old.unlink()
    names = []
    for t in range(LO, HI + 1):
        name = f"ic_temp_m{-t}" if t < 0 else f"ic_temp_{t}"
        names.append(name)
        (out / f"{name}.xml").write_text(f'''<?xml version="1.0" encoding="utf-8"?>
<!-- Создано make_temp_icons.py: «{text_of(t)}» цифрами Google Sans Flex для строки состояния. -->
<vector xmlns:android="http://schemas.android.com/apk/res/android"
    android:width="24dp"
    android:height="24dp"
    android:viewportWidth="24"
    android:viewportHeight="24">
    <path
        android:fillColor="#FFFFFFFF"
        android:pathData="{outline(digits, text_of(t))}" />
</vector>
''', encoding="utf-8")

    ids = "\n".join(f"        R.drawable.{n}," for n in names)
    (root / "app/src/main/kotlin/io/github/dumahuch/pogodaapp/notify/TemperatureIcons.kt").write_text(f'''package io.github.dumahuch.pogodaapp.notify

import io.github.dumahuch.pogodaapp.R

// Создано .github/scripts/make_temp_icons.py, руками не править.

/**
 * Значки строки состояния «{text_of(LO)}» … «{text_of(HI)}»: векторные ресурсы, а не картинка на лету. Картинку в значке
 * строки состояния Android 16 не принял («Bad notification»), и приложение падало (0.7.0). За пределами берётся крайний.
 */
object TemperatureIcons {{
    private const val LOWEST = {LO}

    private val ids = intArrayOf(
{ids}
    )

    /** Значок для округлённой температуры. */
    fun of(rounded: Int): Int = ids[(rounded - LOWEST).coerceIn(0, ids.size - 1)]
}}
''', encoding="utf-8")
    print(len(names))


if __name__ == "__main__":
    main()
