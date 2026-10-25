"""Makes the Google Play feature graphic (1024 x 500): title and tagline on the left, three real screenshots fanned on the right.

usage: python make_feature_graphic.py <out.png> <screenshot-left> <screenshot-center> <screenshot-right> [icon.png]
"""
import math
import sys

from PIL import Image, ImageDraw, ImageFilter, ImageFont

out, left_png, center_png, right_png = sys.argv[1:5]
icon_png = sys.argv[5] if len(sys.argv) > 5 else None

W, H = 1024, 500
S = 2                                   # draw at twice the size, then shrink: smoother edges and text
CW, CH = W * S, H * S

NAVY = (0x1B, 0x1F, 0x2A)
TEAL = (0x7F, 0xD6, 0xC8)
CORAL = (0xFF, 0x6B, 0x5E)
WHITE = (0xFF, 0xFF, 0xFF)

FONTS = r"C:\Windows\Fonts"


def font(name, size):
    return ImageFont.truetype(FONTS + "\\" + name, size * S)


# ---- background: navy with a soft teal glow low on the right and a coral one high on the left ---------------------------------------
bg = Image.new("RGB", (CW, CH), NAVY)


def glow(img, cx, cy, radius, color, alpha):
    layer = Image.new("RGBA", img.size, (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    d.ellipse([cx - radius, cy - radius, cx + radius, cy + radius], fill=color + (alpha,))
    layer = layer.filter(ImageFilter.GaussianBlur(radius * 0.55))
    img.paste(layer, (0, 0), layer)


glow(bg, int(860 * S), int(470 * S), 330 * S, TEAL, 70)
glow(bg, int(120 * S), int(40 * S), 260 * S, CORAL, 55)
canvas = bg.convert("RGBA")


# ---- a screenshot as a phone: rounded corners, a thin bezel, a soft shadow ----------------------------------------------------------
def phone(path, height, angle):
    shot = Image.open(path).convert("RGB")
    w = int(shot.width * height * S / shot.height)
    shot = shot.resize((w, height * S), Image.LANCZOS)
    bezel = 5 * S
    radius = 30 * S
    card = Image.new("RGBA", (w + 2 * bezel, height * S + 2 * bezel), (0, 0, 0, 0))
    mask = Image.new("L", card.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, card.width - 1, card.height - 1], radius=radius + bezel, fill=255)
    frame = Image.new("RGBA", card.size, (0x0E, 0x10, 0x16, 255))
    card.paste(frame, (0, 0), mask)
    inner = Image.new("L", card.size, 0)
    ImageDraw.Draw(inner).rounded_rectangle([bezel, bezel, card.width - 1 - bezel, card.height - 1 - bezel], radius=radius, fill=255)
    card.paste(shot.convert("RGBA"), (bezel, bezel), inner.crop((bezel, bezel, bezel + w, bezel + height * S)))
    # a hairline highlight on the edge
    ImageDraw.Draw(card).rounded_rectangle([0, 0, card.width - 1, card.height - 1], radius=radius + bezel, outline=(255, 255, 255, 60), width=S)
    if angle:
        card = card.rotate(angle, resample=Image.BICUBIC, expand=True)
    return card


def place(card, cx, cy, shadow=True):
    x, y = int(cx * S - card.width / 2), int(cy * S - card.height / 2)
    if shadow:
        sh = Image.new("RGBA", canvas.size, (0, 0, 0, 0))
        alpha = card.split()[3].point(lambda v: int(v * 0.55))
        sh.paste(Image.new("RGBA", card.size, (0, 0, 0, 255)), (x + 6 * S, y + 14 * S), alpha)
        sh = sh.filter(ImageFilter.GaussianBlur(14 * S))
        canvas.alpha_composite(sh)
    canvas.alpha_composite(card, (x, y))


place(phone(left_png, 372, 8), 596, 268)       # behind, to the left, leaning out
place(phone(right_png, 372, -8), 893, 268)     # behind, to the right
place(phone(center_png, 440, 0), 746, 262)     # in front

# ---- the words ------------------------------------------------------------------------------------------------------------------------
d = ImageDraw.Draw(canvas)
x = 58 * S
if icon_png:
    ic = Image.open(icon_png).convert("RGBA").resize((92 * S, 92 * S), Image.LANCZOS)
    m = Image.new("L", ic.size, 0)
    ImageDraw.Draw(m).rounded_rectangle([0, 0, ic.width - 1, ic.height - 1], radius=22 * S, fill=255)
    canvas.paste(ic, (x, 78 * S), m)
d.text((x, 190 * S), "Pocket", font=font("segoeuib.ttf", 74), fill=WHITE)
d.text((x, 262 * S), "Studio", font=font("segoeuib.ttf", 74), fill=WHITE)
d.text((x + 2 * S, 354 * S), "Record. Layer. Write it down.", font=font("segoeuil.ttf", 27), fill=TEAL)
d.text((x + 2 * S, 400 * S), "Mixer  ·  Song builder  ·  Piano & drums", font=font("segoeui.ttf", 19), fill=(255, 255, 255, 170))
d.text((x + 2 * S, 428 * S), "Chords & theory  ·  Tuner  ·  Lyrics", font=font("segoeui.ttf", 19), fill=(255, 255, 255, 170))

final = canvas.convert("RGB").resize((W, H), Image.LANCZOS)
final.save(out, "PNG", optimize=True)
print("wrote", out, final.size)
