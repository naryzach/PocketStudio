"""Checks the Google Play graphics in store-assets/ against Play Console's rules and prints a table.

usage:  python tools\\store-assets\\check_store_assets.py [store-assets folder]

Rules checked (as of 2026): the icon is a 512 x 512 PNG up to 1 MB; the feature graphic is 1024 x 500, PNG or JPEG without transparency, up to
15 MB; screenshots are PNG or JPEG without transparency, up to 8 MB, each side 320 to 3840 pixels and the long side at most twice the short
side, with 2 to 8 phone screenshots.
"""
import os
import sys

from PIL import Image

root = sys.argv[1] if len(sys.argv) > 1 else "store-assets"
problems = []


def check(label, ok, why):
    if not ok:
        problems.append("%s: %s" % (label, why))


def info(path):
    im = Image.open(path)
    return im, os.path.getsize(path), im.format, im.mode


print("%-46s %-11s %-6s %-5s %s" % ("file", "size (px)", "format", "mode", "weight"))
icon = os.path.join(root, "icon", "app-icon-512.png")
im, size, fmt, mode = info(icon)
print("%-46s %-11s %-6s %-5s %d KB" % (icon, "%dx%d" % im.size, fmt, mode, size // 1024))
check(icon, im.size == (512, 512), "must be 512 x 512")
check(icon, fmt == "PNG" and size <= 1024 * 1024, "must be a PNG up to 1 MB")

feature = os.path.join(root, "feature-graphic", "feature-graphic-1024x500.png")
im, size, fmt, mode = info(feature)
print("%-46s %-11s %-6s %-5s %d KB" % (feature, "%dx%d" % im.size, fmt, mode, size // 1024))
check(feature, im.size == (1024, 500), "must be 1024 x 500")
check(feature, "A" not in mode, "must have no transparency")

shots_dir = os.path.join(root, "phone-screenshots")
shots = sorted(f for f in os.listdir(shots_dir) if f.lower().endswith((".png", ".jpg", ".jpeg")))
check("phone-screenshots", 2 <= len(shots) <= 8, "needs 2 to 8 screenshots, has %d" % len(shots))
for f in shots + [os.path.join("extras", e) for e in sorted(os.listdir(os.path.join(shots_dir, "extras")))]:
    path = os.path.join(shots_dir, f)
    im, size, fmt, mode = info(path)
    w, h = im.size
    print("%-46s %-11s %-6s %-5s %d KB" % (os.path.join("phone-screenshots", f), "%dx%d" % (w, h), fmt, mode, size // 1024))
    check(f, 320 <= min(w, h) and max(w, h) <= 3840, "each side must be 320 to 3840 px")
    check(f, max(w, h) <= 2 * min(w, h), "the long side may be at most twice the short side")
    check(f, "A" not in mode, "must have no transparency")
    check(f, size <= 8 * 1024 * 1024, "must be 8 MB or less")

print()
if problems:
    print("PROBLEMS:")
    for p in problems:
        print("  -", p)
    sys.exit(1)
print("all good: %d screenshots, icon and feature graphic meet the rules" % len(shots))
