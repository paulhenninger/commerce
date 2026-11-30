"""Generate Commerce's feature graphic: a 1920x1080 card for the Third Stone site
(thirdstone-astro's Projects page), in the same family as Bastion's: the wordmark and
tagline on the left, the product's own picture on the right.

The picture is Commerce's architecture: six event-driven services around Kafka, talking
only through events. One bad event is diverted to the dead-letter topic instead of
blocking its partition. Three cards call out real behaviour from docs/architecture.md.

Palette is emerald on a deep green-black, chosen to stand apart on the Projects page,
where Bastion, Ndurance, Ptolemy and Rolehike are blue and kindjams is amber. (The
storefront itself shares Bastion's blue, so the card does not follow it.) The type is
Inter, vendored in brand/fonts/ under the OFL, as in Bastion.

Needs Pillow (pip install pillow).

Usage: python brand/generate-feature-graphic.py
  -> brand/out/feature-graphic-1920x1080.png and .webp
"""
import math
import os

from PIL import Image, ImageDraw, ImageFilter, ImageFont

BRAND = os.path.dirname(os.path.abspath(__file__))
OUT = os.path.join(BRAND, "out")
FONTS = os.path.join(BRAND, "fonts")
FONT_REG = os.path.join(FONTS, "Inter-Regular.ttf")
FONT_SEMI = os.path.join(FONTS, "Inter-SemiBold.ttf")
FONT_XB = os.path.join(FONTS, "Inter-ExtraBold.ttf")

BG_TOP = (13, 28, 23)
BG_BOT = (6, 14, 11)
SURFACE = (18, 38, 31)
SURFACE2 = (26, 52, 43)
BORDER = (40, 76, 63)
TEXT = (230, 243, 237)
DIM = (146, 178, 164)
ACCENT = (46, 204, 135)
ACCENT_HI = (108, 228, 172)
DANGER = (240, 96, 80)
SUCCESS = ACCENT

SS = 2
W, H = 1920, 1080


def font(path, px):
    return ImageFont.truetype(path, round(px * SS))


def s(points):
    return [(x * SS, y * SS) for x, y in points]


def background():
    bg = Image.new("RGB", (W * SS, H * SS))
    d = ImageDraw.Draw(bg)
    for y in range(H * SS):
        t = y / (H * SS - 1)
        d.line([(0, y), (W * SS, y)], fill=tuple(round(BG_TOP[i] + (BG_BOT[i] - BG_TOP[i]) * t) for i in range(3)))
    return bg.convert("RGBA")


def glow(cx, cy, r, color, alpha):
    layer = Image.new("RGBA", (W * SS, H * SS), (0, 0, 0, 0))
    ImageDraw.Draw(layer).ellipse([(cx - r) * SS, (cy - r) * SS, (cx + r) * SS, (cy + r) * SS], fill=color + (alpha,))
    return layer.filter(ImageFilter.GaussianBlur(r * SS * 0.5))


def card_width(title, sub):
    tf, sf = font(FONT_SEMI, 29), font(FONT_REG, 23)
    return 22 + 44 + 18 + max(tf.getlength(title), sf.getlength(sub)) / SS + 30


def card(d, box, title, sub, icon):
    x0, y0, x1, y1 = box
    d.rounded_rectangle(s([(x0, y0), (x1, y1)]), 14 * SS, fill=SURFACE + (240,), outline=BORDER + (255,), width=2 * SS)
    tf, sf = font(FONT_SEMI, 29), font(FONT_REG, 23)
    dia, icy, ix = 44, (y0 + y1) / 2, x0 + 22
    color = {"check": SUCCESS, "dlt": DANGER}.get(icon, ACCENT)
    d.ellipse(s([(ix, icy - dia / 2), (ix + dia, icy + dia / 2)]), fill=color + (255,))
    c = (ix + dia / 2, icy)
    ink = BG_BOT + (255,)
    if icon == "check":
        d.line(s([(c[0] - 10, c[1] + 1), (c[0] - 3, c[1] + 8), (c[0] + 11, c[1] - 8)]), fill=ink, width=5 * SS, joint="curve")
    elif icon == "dlt":  # an arrow turning aside
        d.line(s([(c[0] - 12, c[1] - 6), (c[0] + 1, c[1] - 6), (c[0] + 1, c[1] + 8)]), fill=ink, width=4 * SS, joint="curve")
        d.polygon(s([(c[0] - 6, c[1] + 5), (c[0] + 8, c[1] + 5), (c[0] + 1, c[1] + 13)]), fill=ink)
    else:  # trace: three linked dots
        pts = [(c[0] - 11, c[1] + 7), (c[0], c[1] - 7), (c[0] + 11, c[1] + 5)]
        d.line(s(pts), fill=ink, width=3 * SS)
        for px, py in pts:
            d.ellipse(s([(px - 4.5, py - 4.5), (px + 4.5, py + 4.5)]), fill=ink)
    tx = ix + dia + 18
    d.text((tx * SS, (icy - 5) * SS), title, font=tf, fill=TEXT + (255,), anchor="ls")
    d.text((tx * SS, (icy + 27) * SS), sub, font=sf, fill=DIM + (255,), anchor="ls")


def render():
    img = background()
    cx, cy = 1440, 575
    R = 280  # service ring
    hub = 105
    img.alpha_composite(glow(cx, cy, 300, ACCENT, 40))

    services = ["inventory", "order", "billing", "shipping", "notification", "catalog"]
    angles = [60, 0, -60, -120, 180, 120]
    nodes = [(cx + R * math.cos(math.radians(a)), cy - R * math.sin(math.radians(a))) for a in angles]

    # Faint orbit, then spokes carrying events.
    lines = Image.new("RGBA", img.size, (0, 0, 0, 0))
    ld = ImageDraw.Draw(lines)
    ld.ellipse(s([(cx - R, cy - R), (cx + R, cy + R)]), outline=ACCENT_HI + (45,), width=2 * SS)
    ld.ellipse(s([(cx - R - 120, cy - R - 120), (cx + R + 120, cy + R + 120)]), outline=ACCENT_HI + (18,), width=2 * SS)
    for nx, ny in nodes:
        ld.line(s([(cx, cy), (nx, ny)]), fill=ACCENT_HI + (95,), width=3 * SS)
    img.alpha_composite(lines)

    # Events in flight on each spoke: small dots, brighter toward the head.
    ev = Image.new("RGBA", img.size, (0, 0, 0, 0))
    ed = ImageDraw.Draw(ev)
    for i, (nx, ny) in enumerate(nodes):
        for k, t in enumerate((0.42, 0.58, 0.74) if i % 2 else (0.5, 0.66)):
            px, py = cx + (nx - cx) * t, cy + (ny - cy) * t
            r = 6.5
            ed.ellipse(s([(px - r, py - r), (px + r, py + r)]), fill=ACCENT_HI + (150 + 35 * k,))
    img.alpha_composite(ev.filter(ImageFilter.GaussianBlur(5 * SS)))
    img.alpha_composite(ev)

    # The hub: Kafka, as concentric partition rings.
    d = ImageDraw.Draw(img)
    for i, r in enumerate((hub, hub - 26, hub - 52)):
        d.ellipse(s([(cx - r, cy - r), (cx + r, cy + r)]), fill=(ACCENT if i == 0 else SURFACE2) + (255,) if i != 1 else BG_BOT + (255,),
                  outline=ACCENT_HI + (255,), width=2 * SS)
    d.ellipse(s([(cx - (hub - 52), cy - (hub - 52)), (cx + hub - 52, cy + hub - 52)]), fill=ACCENT + (255,))
    d.text((cx * SS, cy * SS), "Kafka", font=font(FONT_XB, 30), fill=BG_BOT + (255,), anchor="mm")
    # partition ticks in the dark ring
    for k in range(18):
        a = math.radians(k * 20)
        r0, r1 = hub - 22, hub - 4
        d.line(s([(cx + r0 * math.cos(a), cy + r0 * math.sin(a)), (cx + r1 * math.cos(a), cy + r1 * math.sin(a))]),
               fill=BG_BOT + (200,), width=2 * SS)

    # Service nodes: a pill with the name and a small database under it (one per service).
    nf = font(FONT_SEMI, 24)
    for (nx, ny), name in zip(nodes, services):
        tw = nf.getlength(name) / SS
        w, h = tw + 48, 54
        d.rounded_rectangle(s([(nx - w / 2, ny - h / 2), (nx + w / 2, ny + h / 2)]), 27 * SS,
                            fill=SURFACE + (255,), outline=ACCENT_HI + (220,), width=2 * SS)
        d.text((nx * SS, ny * SS), name, font=nf, fill=TEXT + (255,), anchor="mm")

    # A poison event, turned aside from the order spoke to the dead-letter topic.
    ox, oy = nodes[0]
    bx, by = cx + (ox - cx) * 0.5, cy + (oy - cy) * 0.5
    dlt = (cx, cy - 265)
    trail = Image.new("RGBA", img.size, (0, 0, 0, 0))
    td = ImageDraw.Draw(trail)
    steps = 40
    for k in range(steps):
        t0, t1 = k / steps, (k + 1) / steps
        # quadratic curve bending out of the spoke
        def q(t):
            mx, my = bx - 10, by - 90
            return ((1 - t) ** 2 * bx + 2 * (1 - t) * t * mx + t * t * (dlt[0] + 30),
                    (1 - t) ** 2 * by + 2 * (1 - t) * t * my + t * t * (dlt[1] + 22))
        td.line(s([q(t0), q(t1)]), fill=DANGER + (int(30 + 190 * t1 ** 1.5),), width=3 * SS)
    img.alpha_composite(trail)
    d = ImageDraw.Draw(img)
    # the dead-letter topic: a small stacked queue
    qx, qy = dlt
    for k in range(3):
        y = qy - 22 + k * 15
        d.rounded_rectangle(s([(qx - 42, y), (qx + 42, y + 11)]), 4 * SS, fill=(DANGER if k == 0 else SURFACE2) + (255,),
                            outline=DANGER + (230,), width=SS)
    d.text((qx * SS, (qy - 44) * SS), "DEAD-LETTER", font=font(FONT_SEMI, 18), fill=DANGER + (240,), anchor="mm")

    # Call-outs.
    callouts = [
        # card box anchor (x, y, x-anchor), point on the picture, title, sub, icon, leader side
        ((1640, 60, 1), (dlt[0], dlt[1] - 58), "A bad event, set aside", "Dead-letter topic  ·  the partition keeps moving", "dlt", "bottom", 0.68),
        ((1880, 925, 1), (nodes[1][0], nodes[1][1] + 27), "Checkout answered at once", "202 after one local transaction", "check", "top", 0.68),
        ((1355, 925, 1), (nodes[3][0], nodes[3][1] + 27), "Every request traced", "Logs  ·  metrics  ·  traces  ·  alerts", "trace", "top", 0.5),
    ]
    for (bx0, by0, xa), (px, py), title, sub, icon, side, frac in callouts:
        cw = card_width(title, sub)
        x0 = bx0 - cw * xa
        x1, y0, y1 = x0 + cw, by0, by0 + 100
        if side == "bottom":
            ax, ay = x0 + (x1 - x0) * frac, y1
        elif side == "left":
            ax, ay = x0, (y0 + y1) / 2
        else:
            ax, ay = x0 + (x1 - x0) * frac, y0
        d.line(s([(px, py), (ax, ay)]), fill=TEXT + (120,), width=SS)
        card(d, (x0, y0, x1, y1), title, sub, icon)

    wx, wy = 115, 505
    d.text((wx * SS, wy * SS), "Commerce", font=font(FONT_XB, 140), fill=ACCENT + (255,), anchor="ls")
    tag = font(FONT_REG, 54)
    for i, line in enumerate(["A web store built for traffic.", "Watch it hold up."]):
        d.text((wx * SS, (wy + 102 + i * 74) * SS), line, font=tag, fill=TEXT + (225,), anchor="ls")
    d.text((wx * SS, (wy + 290) * SS), "SPRING BOOT 4  ·  KAFKA  ·  REACT 19  ·  OPEN SOURCE",
           font=font(FONT_SEMI, 25), fill=ACCENT_HI + (220,), anchor="ls")

    return img.resize((W, H), Image.LANCZOS).convert("RGB")


def main():
    os.makedirs(OUT, exist_ok=True)
    img = render()
    img.save(os.path.join(OUT, "feature-graphic-1920x1080.png"), optimize=True)
    img.save(os.path.join(OUT, "feature-graphic-1920x1080.webp"), quality=86, method=6)
    print("wrote", OUT)


if __name__ == "__main__":
    main()
