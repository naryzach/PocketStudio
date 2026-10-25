"""Draws the Pocket Studio launcher icon (the same shapes as res/drawable/ic_launcher_foreground.xml on res/values/colors.xml's background)
as a full-bleed square PNG for the Play listing. usage: python make_icon.py <out.png> [size]"""
import sys

from PIL import Image, ImageDraw

out = sys.argv[1]
size = int(sys.argv[2]) if len(sys.argv) > 2 else 512
SS = 4                      # supersampling, for smooth edges
W = size * SS
# the launcher shows the middle 72 of the 108-unit canvas; the store icon shows that same area edge to edge
x0 = y0 = 18.0
span = 72.0
k = W / span

BG = (0x1B, 0x1F, 0x2A)
CAPSULE = (0xFF, 0x6B, 0x5E)
STAND = (0xFF, 0xFF, 0xFF)
WAVES = (0x7F, 0xD6, 0xC8)


def P(x, y):
    return ((x - x0) * k, (y - y0) * k)


img = Image.new("RGB", (W, W), BG)
d = ImageDraw.Draw(img)


def line(a, b, width, color):
    (ax, ay), (bx, by) = P(*a), P(*b)
    w = width * k
    d.line([(ax, ay), (bx, by)], fill=color, width=int(round(w)))
    for (cx, cy) in ((ax, ay), (bx, by)):  # round caps
        d.ellipse([cx - w / 2, cy - w / 2, cx + w / 2, cy + w / 2], fill=color)


# microphone capsule: a pill, x 46..62, y 30..60
(l, t), (r, b) = P(46, 30), P(62, 60)
d.rounded_rectangle([l, t, r, b], radius=8 * k, fill=CAPSULE)

# the cradle (a half circle under the capsule), the stem and the foot
cx, cy = P(54, 50)
rad = 12 * k
w = 3.2 * k
d.arc([cx - rad, cy - rad, cx + rad, cy + rad], start=0, end=180, fill=STAND, width=int(round(w)))
for ang in ((42, 50), (66, 50)):
    ex, ey = P(*ang)
    d.ellipse([ex - w / 2, ey - w / 2, ex + w / 2, ey + w / 2], fill=STAND)
line((54, 62), (54, 72), 3.2, STAND)
line((46, 72), (62, 72), 3.2, STAND)

# sound waves
for a, b2 in (((33, 42), (33, 56)), ((27, 46), (27, 52)), ((75, 42), (75, 56)), ((81, 46), (81, 52))):
    line(a, b2, 2.6, WAVES)

img = img.resize((size, size), Image.LANCZOS)
img.save(out, "PNG", optimize=True)
print("wrote", out, img.size)
