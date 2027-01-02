#!/usr/bin/env python3
"""Genera los gráficos de la ficha de Google Play a partir del icono adaptativo de la aplicación
(mipmap-xxxhdpi/ic_launcher_foreground.png sobre el color de fondo de values/ic_launcher.xml):

  fastlane/metadata/android/<idioma>/images/icon.png            512 × 512
  fastlane/metadata/android/<idioma>/images/featureGraphic.png  1024 × 500 (sin texto traducible)

Uso: python3 build-aux/store-graphics.py   (necesita Pillow y la fuente Adwaita Sans)
"""
import re
from pathlib import Path

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / 'app' / 'src' / 'main' / 'res'
METADATA = ROOT / 'fastlane' / 'metadata' / 'android'
FONT = '/usr/share/fonts/truetype/adwaita/AdwaitaSans-Regular.ttf'


def hex_color(value: str) -> tuple[int, int, int]:
    value = value.lstrip('#')
    return tuple(int(value[i:i + 2], 16) for i in (0, 2, 4))


def icon(size: int) -> Image.Image:
    """El icono adaptativo a sangre (Google Play aplica su propia máscara)."""
    background = re.search(r'name="ic_launcher_background">(#[0-9A-Fa-f]{6})<', (RES / 'values' / 'ic_launcher.xml').read_text())
    canvas = Image.new('RGBA', (size, size), hex_color(background.group(1)) + (255,))
    foreground = Image.open(RES / 'mipmap-xxxhdpi' / 'ic_launcher_foreground.png').convert('RGBA')
    # La figura está encajada en el círculo de 72 dp de los 108 de la capa: se recorta a los 72 dp centrales, los que
    # enseña un lanzador, para que en la ficha no se quede pequeña.
    margin = round(foreground.width * 18 / 108)
    foreground = foreground.crop((margin, margin, foreground.width - margin, foreground.height - margin))
    canvas.alpha_composite(foreground.resize((size, size), Image.LANCZOS))
    return canvas


def rounded(image: Image.Image, radius: int) -> Image.Image:
    mask = Image.new('L', image.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle((0, 0, image.width - 1, image.height - 1), radius, fill=255)
    out = image.copy()
    out.putalpha(mask)
    return out


def feature_graphic() -> Image.Image:
    width, height = 1024, 500
    top, bottom = hex_color('#faf8f0'), hex_color('#ded7c3')
    graphic = Image.new('RGBA', (width, height))
    draw = ImageDraw.Draw(graphic)
    for y in range(height):
        t = y / (height - 1)
        draw.line([(0, y), (width, y)], fill=tuple(round(a + (b - a) * t) for a, b in zip(top, bottom)) + (255,))

    size = 280
    badge = rounded(icon(size), round(size * 0.22))
    x, y = 150, (height - size) // 2
    shadow = Image.new('RGBA', graphic.size, (0, 0, 0, 0))
    shadow.paste((0, 0, 0, 90), (x, y + 10, x + size, y + size + 10), badge)
    graphic.alpha_composite(shadow.filter(ImageFilter.GaussianBlur(16)))
    graphic.alpha_composite(badge, (x, y))

    font = ImageFont.truetype(FONT, 112)
    font.set_variation_by_name('Bold')
    text = 'Aediles'
    box = draw.textbbox((0, 0), text, font=font)
    draw.text((x + size + 70, (height - (box[3] - box[1])) // 2 - box[1]), text, font=font, fill=hex_color('#22361f') + (255,))
    return graphic.convert('RGB')


def main() -> None:
    graphics = {'icon.png': icon(512), 'featureGraphic.png': feature_graphic()}
    for locale in sorted(p for p in METADATA.iterdir() if p.is_dir()):
        (locale / 'images').mkdir(parents=True, exist_ok=True)
        for name, image in graphics.items():
            image.save(locale / 'images' / name, optimize=True)
            print(locale.relative_to(ROOT) / 'images' / name)


if __name__ == '__main__':
    main()
