"""Genera íconos, banner de TV y pantallas de inicio de FrancoFlix para Android.
Uso: python3 scripts/android-assets.py   (desde la carpeta francoflix, después de npx cap add android)"""
from pathlib import Path
from PIL import Image, ImageDraw, ImageFont

ROOT = Path(__file__).resolve().parent.parent
RES = ROOT / 'android/app/src/main/res'
FONT = ROOT / 'node_modules/@fontsource/bebas-neue/files/bebas-neue-latin-400-normal.woff2'
BG = (11, 11, 15)
RED = (229, 9, 20)
WHITE = (255, 255, 255)


def font(size):
    return ImageFont.truetype(str(FONT), size)


def draw_logo(img, height_ratio=0.22):
    """Escribe FRANCO (rojo) + FLIX (blanco) centrado."""
    w, h = img.size
    d = ImageDraw.Draw(img)
    size = int(min(h * height_ratio * 1.25, w / 4.2))
    f = font(size)
    a, b = 'FRANCO', 'FLIX'
    wa = d.textlength(a, font=f)
    wb = d.textlength(b, font=f)
    x = (w - wa - wb) / 2
    box = d.textbbox((0, 0), a + b, font=f)
    y = (h - (box[3] - box[1])) / 2 - box[1]
    d.text((x, y), a, font=f, fill=RED)
    d.text((x + wa, y), b, font=f, fill=WHITE)


def letter_f(size, scale=0.78, bg=BG, rounded=True, circle=False):
    img = Image.new('RGBA', (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    if bg is not None:
        if circle:
            d.ellipse((0, 0, size - 1, size - 1), fill=bg)
        elif rounded:
            d.rounded_rectangle((0, 0, size - 1, size - 1), radius=int(size * 0.18), fill=bg)
        else:
            d.rectangle((0, 0, size, size), fill=bg)
    f = font(int(size * scale))
    box = d.textbbox((0, 0), 'F', font=f)
    x = (size - (box[2] - box[0])) / 2 - box[0]
    y = (size - (box[3] - box[1])) / 2 - box[1]
    d.text((x, y), 'F', font=f, fill=RED)
    return img


def main():
    for png in RES.glob('mipmap-*/ic_launcher.png'):
        s = Image.open(png).size[0]
        letter_f(s).save(png)
    for png in RES.glob('mipmap-*/ic_launcher_round.png'):
        s = Image.open(png).size[0]
        letter_f(s, circle=True).save(png)
    for png in RES.glob('mipmap-*/ic_launcher_foreground.png'):
        s = Image.open(png).size[0]
        # Íconos adaptables: el contenido debe quedar dentro del 66% central.
        letter_f(s, scale=0.5, bg=None).save(png)
    for png in list(RES.glob('drawable*/splash.png')):
        w, h = Image.open(png).size
        img = Image.new('RGB', (w, h), BG)
        draw_logo(img, 0.12 if h > w else 0.16)
        img.save(png)
    # Banner para el menú de Android TV / Google TV (320x180 en xhdpi).
    out = RES / 'drawable-xhdpi'
    out.mkdir(exist_ok=True)
    banner = Image.new('RGB', (320, 180), BG)
    d = ImageDraw.Draw(banner)
    for i in range(180):  # leve brillo rojo de fondo
        t = max(0, 1 - i / 180)
        d.line([(0, i), (320, i)], fill=(int(11 + 40 * t), 11, 15))
    draw_logo(banner, 0.3)
    banner.save(out / 'banner.png')
    # Ícono de la web
    letter_f(512).save(ROOT / 'public/icon-512.png')
    letter_f(192).save(ROOT / 'public/icon-192.png')
    # Color de fondo del ícono adaptable
    bgxml = RES / 'values/ic_launcher_background.xml'
    bgxml.write_text('<?xml version="1.0" encoding="utf-8"?>\n<resources>\n    <color name="ic_launcher_background">#0B0B0F</color>\n</resources>\n')
    print('Listo')


main()
