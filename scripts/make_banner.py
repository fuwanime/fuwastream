#!/usr/bin/env python3
"""Generate docs/brand/banner-v485.webp — the README hero banner.

Run from the repo root:  python3 scripts/make_banner.py

PIL only (no numpy — it SIGILLs on this CPU). Layout is computed from measured
text widths and the report at the end proves no element bleeds off-canvas.
"""
import os
import random

from PIL import Image, ImageDraw, ImageFilter, ImageFont

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SHOTS = os.path.expanduser("~/.hermes/cache/scratch/shots")

W, H = 1600, 720

# Brand: lavender (anime) / sakura (manga) from ui/theme. The wordmark stays
# mostly white so it outranks the CTA; lavender only tints the first word.
LAVENDER = (216, 194, 255)
WHITE = (250, 249, 253)
BODY = (228, 222, 240)      # value prop must read second, not third
FAINT = (198, 188, 214)

# Trakteer coral, desaturated toward the warm plum already in the background so
# it reads as part of the palette instead of a foreign sticker.
CORAL = (206, 104, 124)
CORAL_INK = (255, 244, 246)

FONT_TTC = "/usr/share/fonts/inter/Inter.ttc"
IDX = {"regular": 0, "medium": 10, "semibold": 12, "bold": 14, "extrabold": 16, "black": 1}

WORDMARK_SIZE = 104          # 654 px wide — clears the front phone at x≈831
MARK_TOP = 146
TAG_SIZE = 30
TAG_TOP = 300
CTA_TOP = 436
PHONE_H = 560
CROP_TOP = 176               # emulator status bar
CROP_BOTTOM = 44             # system nav bar (back/home/recents)
PHONE_CY = 352          # a touch higher so both phones clear the bottom edge
FRONT_X, BACK_X = 988, 1374     # ~60px gap from the wordmark, ~48px right margin


def font(size, weight="regular"):
    return ImageFont.truetype(FONT_TTC, size, index=IDX[weight])


def dither(img, amount=3):
    """Break up gradient banding: PIL's blur is 8-bit and stair-steps on dark fields."""
    px = img.load()
    rnd = random.Random(7)
    for y in range(img.height):
        for x in range(img.width):
            n = rnd.randint(-amount, amount)
            r, g, b = px[x, y]
            px[x, y] = (max(0, min(255, r + n)), max(0, min(255, g + n)), max(0, min(255, b + n)))
    return img


def background():
    """Dark field with two soft light sources, dithered so the gradient cannot band."""
    base = Image.new("RGB", (W, H), (11, 10, 15))

    light = Image.new("RGB", (W, H), (11, 10, 15))
    d = ImageDraw.Draw(light)
    d.ellipse([-430, -240, 760, 960], fill=(48, 36, 82))     # lavender wash, left
    d.ellipse([840, -280, 1800, 780], fill=(64, 30, 52))     # sakura wash, right
    light = light.filter(ImageFilter.GaussianBlur(170))

    out = Image.blend(base, light, 0.95)

    # vignette keeps the corners from washing out
    vig = Image.new("L", (W, H), 0)
    ImageDraw.Draw(vig).ellipse([-200, -280, W + 200, H + 280], fill=255)
    vig = vig.filter(ImageFilter.GaussianBlur(200))
    out = Image.composite(out, Image.new("RGB", (W, H), (8, 7, 11)), vig)

    return dither(out, 6)


def phone(src, height, radius=32, pad=8):
    im = Image.open(src).convert("RGB")
    im = im.crop((0, CROP_TOP, im.width, im.height - CROP_BOTTOM))
    im = im.resize((round(im.width * height / im.height), height), Image.LANCZOS)

    body = Image.new("RGB", (im.width + pad * 2, im.height + pad * 2), (16, 14, 21))
    mask = Image.new("L", im.size, 0)
    ImageDraw.Draw(mask).rounded_rectangle([0, 0, im.width - 1, im.height - 1], radius=radius, fill=255)
    body.paste(im, (pad, pad), mask)

    outer = Image.new("L", body.size, 0)
    ImageDraw.Draw(outer).rounded_rectangle([0, 0, body.width - 1, body.height - 1], radius=radius + pad, fill=255)

    shaped = Image.new("RGBA", body.size, (0, 0, 0, 0))
    shaped.paste(body, (0, 0), outer)
    ImageDraw.Draw(shaped).rounded_rectangle(
        [0, 0, shaped.width - 1, shaped.height - 1], radius=radius + pad, outline=(76, 68, 96, 255), width=2
    )
    return shaped


def place(canvas, img, center, angle=0.0):
    if angle:
        img = img.rotate(angle, expand=True, resample=Image.BICUBIC)

    # Contact shadow: a tight core under the device plus a wider soft falloff,
    # both offset the same way so the light source stays consistent.
    alpha = img.split()[3].point(lambda v: int(v * 210 / 255))
    core = Image.new("RGBA", img.size, (0, 0, 0, 255))
    core.putalpha(alpha.filter(ImageFilter.GaussianBlur(5)))
    wide = Image.new("RGBA", img.size, (0, 0, 0, 255))
    wide.putalpha(alpha.filter(ImageFilter.GaussianBlur(28)).point(lambda v: int(v * 0.55)))

    x = round(center[0] - img.width / 2)
    y = round(center[1] - img.height / 2)
    canvas.alpha_composite(wide, (x + 10, y + 26))
    canvas.alpha_composite(core, (x + 4, y + 10))
    canvas.alpha_composite(img, (x, y))


def heart(d, cx, cy, r, fill):
    """Two lobes + a V, proportioned so it reads as a heart and not a pin at 20px."""
    lobe = r * 0.62
    for dx in (-0.55, 0.55):
        x = cx + dx * r
        d.ellipse([x - lobe, cy - r * 0.45 - lobe, x + lobe, cy - r * 0.45 + lobe], fill=fill)
    d.polygon(
        [(cx - r * 1.15, cy - r * 0.28), (cx + r * 1.15, cy - r * 0.28), (cx, cy + r * 0.95)],
        fill=fill,
    )


def main():
    canvas = background().convert("RGBA")
    d = ImageDraw.Draw(canvas)
    x = 96

    # ---- wordmark ----
    f_mark = font(WORDMARK_SIZE, "black")
    fuwa = d.textlength("Fuwa", font=f_mark)
    d.text((x, MARK_TOP), "Fuwa", font=f_mark, fill=LAVENDER)
    d.text((x + fuwa, MARK_TOP), "Stream", font=f_mark, fill=WHITE)
    mark_right = x + d.textlength("FuwaStream", font=f_mark)

    # ---- tagline ----
    f_tag = font(TAG_SIZE, "medium")
    d.text((x, TAG_TOP), "Nonton anime & baca manga", font=f_tag, fill=BODY)
    d.text((x, TAG_TOP + 44), "di Android dan Desktop, tanpa iklan.", font=f_tag, fill=BODY)

    # ---- Trakteer CTA: outlined, so the wordmark stays the first read ----
    label = "Dukung lewat Trakteer"   # matches leaderboard_support_cta
    f_btn = font(24, "semibold")
    pad_x, gap, h_r = 26, 22, 5
    btn_w = round(d.textlength(label, font=f_btn)) + pad_x + 30 + gap + h_r * 4
    btn_h = 54
    bx, by = x, CTA_TOP

    wash = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    ImageDraw.Draw(wash).rounded_rectangle(
        [bx, by, bx + btn_w, by + btn_h], radius=btn_h // 2, fill=CORAL + (86,)
    )
    canvas.alpha_composite(wash)

    d = ImageDraw.Draw(canvas)
    d.rounded_rectangle([bx, by, bx + btn_w, by + btn_h], radius=btn_h // 2, outline=CORAL + (255,), width=3)
    heart(d, bx + pad_x + h_r * 2 - 6, by + btn_h / 2, h_r, CORAL + (255,))
    d.text((bx + pad_x + h_r * 4 + gap, by + (btn_h - 24) // 2 - 1), label, font=f_btn, fill=CORAL_INK)

    f_url = font(19, "regular")
    d.text((x + 2, by + btn_h + 16), "trakteer.id/fuwanime", font=f_url, fill=FAINT)

    # ---- phones ----
    watch = phone(os.path.join(SHOTS, "11-home.png"), PHONE_H)
    manga = phone(os.path.join(SHOTS, "21-manga-explore.png"), PHONE_H)

    place(canvas, manga, (BACK_X, PHONE_CY), angle=5)
    place(canvas, watch, (FRONT_X, PHONE_CY - 6), angle=-4)

    out = os.path.join(ROOT, "docs/brand/banner-v485.webp")
    canvas.convert("RGB").save(out, "WEBP", quality=94, method=6)

    # ---- geometry report ----
    print(f"wordmark: x {x} -> {mark_right:.0f}")
    for name, img, cx, cy, ang in (
        ("front", watch, FRONT_X, PHONE_CY - 6, -4),
        ("back", manga, BACK_X, PHONE_CY, 5),
    ):
        r = img.rotate(ang, expand=True, resample=Image.BICUBIC)
        left, right = cx - r.width // 2, cx + r.width // 2
        top, bottom = cy - r.height // 2, cy + r.height // 2
        state = "BLEEDS" if left < 0 or right > W or top < 0 or bottom > H else "inside"
        print(f"{name}: x {left}..{right}  y {top}..{bottom}  {state}")
        if name == "front":
            print(f"  gap from wordmark: {left - mark_right:.0f}px")
    print(out, canvas.size, os.path.getsize(out) // 1024, "KB")


if __name__ == "__main__":
    main()
