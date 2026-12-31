#!/usr/bin/env python3
"""Собирает картинки для README и магазинов из сырых снимков (store/shots.sh) и снимков телефона (store/phone).

Выход: fastlane/metadata/android/<язык>/images/. Нужен Pillow. Номера снимков постоянны: 7 это «Карта», её можно
снять только с телефона (store/phone/<ru|de|en>-map.png); пока файла нет, номер пропускается.
"""
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parent.parent
RAW = ROOT / "app/build/launch"
PHONE = ROOT / "store/phone"
OUT = ROOT / "fastlane/metadata/android"
FONT = ROOT / "app/src/main/res/font/manrope.ttf"
LANGUAGES = {"ru": "ru-RU", "de": "de-DE", "en": "en-US"}
SCREENS = {1: "rain", 2: "sunset", 3: "snow", 4: "details", 5: "sunmoon", 6: "forecast", 7: "map"}
CANVAS = (1080, 1920)
SCREEN_HEIGHT = 1800
CORNER = 52


def rounded(picture, radius):
    mask = Image.new("L", (picture.width * 4, picture.height * 4), 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, mask.width - 1, mask.height - 1), radius * 4, fill=255)
    result = picture.convert("RGBA")
    result.putalpha(mask.resize(picture.size, Image.LANCZOS))
    return result


def place(canvas, picture, x, y):
    """Кладёт картинку с прозрачными углами и мягкой тенью под ней."""
    shadow = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    alpha = picture.getchannel("A").point(lambda a: a * 100 // 255)
    shadow.paste((0, 0, 0, 255), (x, y + 14), alpha)
    canvas.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(24)))
    canvas.alpha_composite(picture, (x, y))


def sky(name):
    return Image.open(RAW / f"sky-{name}.png").convert("RGBA")


def save(canvas, path):
    path.parent.mkdir(parents=True, exist_ok=True)
    canvas.convert("RGB").save(path, "JPEG", quality=90, optimize=True, progressive=True)


def screen(source):
    picture = Image.open(source).convert("RGB")
    height = SCREEN_HEIGHT
    width = round(picture.width * height / picture.height)
    return rounded(picture.resize((width, height), Image.LANCZOS), CORNER)


def screenshot(source, target):
    canvas = sky("phone")
    picture = screen(source)
    place(canvas, picture, (CANVAS[0] - picture.width) // 2, (CANVAS[1] - picture.height) // 2)
    save(canvas, target)


def widgets(language, target):
    """Три размера виджета (картинки самого приложения) на его же небе."""
    canvas = sky("phone")
    wide, strip, square = (Image.open(RAW / f"{language}-widget-{name}.png").convert("RGBA") for name in ("wide", "strip", "square"))
    gap = 60
    top = (CANVAS[1] - wide.height - strip.height - square.height - 2 * gap) // 2
    for picture in (wide, strip, square):
        place(canvas, picture, (CANVAS[0] - picture.width) // 2, top)
        top += picture.height + gap
    save(canvas, target)


def feature(language, target):
    """Обложка 1024×500: название и два экрана."""
    canvas = sky("feature")
    for name, x, y in (("rain", 520, 56), ("sunset", 760, 96)):
        picture = Image.open(RAW / f"{language}-{name}.png").convert("RGB")
        picture = rounded(picture.resize((216, round(picture.height * 216 / picture.width)), Image.LANCZOS), 18)
        place(canvas, picture, x, y)
    font = ImageFont.truetype(str(FONT), 72)
    font.set_variation_by_axes([600])
    text = "PogodaApp"
    layer = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
    ImageDraw.Draw(layer).text((56, 252), text, font=font, fill=(0, 0, 0, 150), anchor="lm")
    canvas.alpha_composite(layer.filter(ImageFilter.GaussianBlur(8)))
    ImageDraw.Draw(canvas).text((56, 250), text, font=font, fill=(255, 255, 255, 255), anchor="lm")
    save(canvas, target)


def main():
    for language, locale in LANGUAGES.items():
        images = OUT / locale / "images"
        shots = images / "phoneScreenshots"
        for number, name in SCREENS.items():
            source = PHONE / f"{language}-map.png" if name == "map" else RAW / f"{language}-{name}.png"
            if name == "map" and not source.exists():
                print(f"{language}: нет снимка карты, {number} пропущен")
                continue
            screenshot(source, shots / f"{number}.jpg")
        widgets(language, shots / "8.jpg")
        feature(language, images / "featureGraphic.jpg")


if __name__ == "__main__":
    main()
