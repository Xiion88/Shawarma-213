#!/usr/bin/env python3
"""Icone Windows Caisse Shawarma +213, style iOS 3D.

Squircle iOS (superellipse, comme generate-icons.py), fond verre emeraude
du theme Verre iOS, embleme broche/flamme du logo redessine en degrade
avec reflets et ombre (effet 3D), pastille orange « +213 » lisible.
Aucun petit texte (SHAWARMA / ORIGINAL TASTE illisibles a 32px).
Master 1024 supersample x2, .ico multi-tailles 16..256, apercu bureau
clair/sombre, PNG ressource pour l'icone de fenetre JavaFX.
"""
import math, os
from PIL import Image, ImageDraw, ImageFilter, ImageFont

SS = 2
M = 1024            # master
N = M * SS          # canvas de travail
HERE = os.path.dirname(os.path.abspath(__file__))
PACK = os.path.join(HERE, "packaging")
RES = os.path.join(HERE, "src", "main", "resources", "images")
FONT_BLACK = "/usr/share/fonts/truetype/noto/NotoSans-Black.ttf"
FONT_BOLD = "/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf"

def s(v):
    return v * SS

def pts(p):
    return [(s(x), s(y)) for x, y in p]

# ---------- formes douces ----------
def squircle_mask(inset=44, exponent=5.0):
    m = Image.new("L", (N, N), 0)
    d = ImageDraw.Draw(m)
    c, a = N / 2.0, N / 2.0 - s(inset)
    poly = []
    for i in range(720):
        t = 2 * math.pi * i / 720
        ct, st = math.cos(t), math.sin(t)
        poly.append((c + a * math.copysign(abs(ct) ** (2.0 / exponent), ct),
                     c + a * math.copysign(abs(st) ** (2.0 / exponent), st)))
    d.polygon(poly, fill=255)
    return m

def smooth_closed(p, samples=14):
    """Catmull-Rom ferme : contour organique (flammes, tranches)."""
    out, n = [], len(p)
    for i in range(n):
        p0, p1, p2, p3 = p[i - 1], p[i], p[(i + 1) % n], p[(i + 2) % n]
        for j in range(samples):
            t = j / samples
            t2, t3 = t * t, t * t * t
            out.append(tuple(
                0.5 * ((2 * p1[k]) + (-p0[k] + p2[k]) * t
                       + (2 * p0[k] - 5 * p1[k] + 4 * p2[k] - p3[k]) * t2
                       + (-p0[k] + 3 * p1[k] - 3 * p2[k] + p3[k]) * t3)
                for k in (0, 1)))
    return out

def vgradient(size, stops):
    """stops: [(pos0..1, (r,g,b)), ...] degrade vertical."""
    w, h = size
    col = Image.new("RGBA", (1, h))
    for y in range(h):
        t = y / max(1, h - 1)
        for (p1, c1), (p2, c2) in zip(stops, stops[1:]):
            if p1 <= t <= p2:
                k = 0 if p2 == p1 else (t - p1) / (p2 - p1)
                col.putpixel((0, y), tuple(
                    round(c1[i] + (c2[i] - c1[i]) * k) for i in range(3)) + (255,))
                break
    return col.resize((w, h))

def fill_shape(layer, polygon, stops, outline=None, outline_w=0):
    mask = Image.new("L", layer.size, 0)
    ImageDraw.Draw(mask).polygon(pts(polygon), fill=255)
    layer.paste(vgradient(layer.size, stops), (0, 0), mask)
    if outline:
        ImageDraw.Draw(layer).line(pts(polygon) + [pts(polygon)[0]],
                                   fill=outline, width=int(s(outline_w)),
                                   joint="curve")
    return mask

def glow(layer, cx, cy, r, color, alpha):
    g = Image.new("RGBA", layer.size, (0, 0, 0, 0))
    ImageDraw.Draw(g).ellipse([s(cx - r), s(cy - r), s(cx + r), s(cy + r)],
                              fill=color + (alpha,))
    layer.alpha_composite(g.filter(ImageFilter.GaussianBlur(s(r * 0.55))))

# ---------- embleme broche + flammes ----------
def emblem():
    layer = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    # Flammes laterales (comme le logo), degrade jaune -> orange -> rouge
    flame_stops = [(0.0, (255, 196, 64)), (0.45, (247, 127, 0)),
                   (1.0, (214, 48, 0))]
    left = smooth_closed([(428, 112), (492, 262), (468, 372), (512, 492),
                          (462, 652), (352, 616), (282, 462), (300, 312),
                          (392, 228)])
    right = smooth_closed([(618, 164), (692, 300), (732, 452), (692, 606),
                           (574, 656), (536, 486), (566, 356), (548, 252)])
    fill_shape(layer, left, flame_stops)
    fill_shape(layer, right, flame_stops)
    # Coeur clair des flammes
    inner = [(0.0, (255, 224, 130)), (1.0, (255, 145, 0))]
    fill_shape(layer, smooth_closed([(442, 268), (466, 368), (492, 482),
                                     (462, 578), (402, 540), (372, 438),
                                     (388, 336)]), inner)
    fill_shape(layer, smooth_closed([(608, 312), (638, 428), (618, 548),
                                     (572, 578), (556, 462), (574, 364)]),
               inner)
    # Broche metal : crochet, tige, pointe (derriere la viande)
    d = ImageDraw.Draw(layer)
    d.arc([s(474), s(96), s(550), s(172)], start=300, end=210,
          fill=(225, 232, 238, 255), width=int(s(15)))
    d.line([(s(512), s(150)), (s(512), s(712))],
           fill=(70, 80, 88, 255), width=int(s(21)))
    d.line([(s(512), s(150)), (s(512), s(712))],
           fill=(205, 216, 224, 255), width=int(s(13)))
    d.line([(s(508), s(156)), (s(508), s(700))],
           fill=(255, 255, 255, 255), width=int(s(4)))
    # Viande : tranches empilees, profil bombe, degrade roti + reflet
    widths = [196, 242, 278, 296, 284, 252, 210]
    y = 238
    for i, w in enumerate(widths):
        h = 62
        cx = 512
        slice_pts = smooth_closed([
            (cx - w / 2, y + 14), (cx - w / 4, y - 6), (cx + w / 4, y - 6),
            (cx + w / 2, y + 14), (cx + w / 2 - 16, y + h - 12),
            (cx + w / 5, y + h + 8), (cx, y + h - 6),
            (cx - w / 5, y + h + 8), (cx - w / 2 + 16, y + h - 12)])
        top = (226, 138, 52) if i % 2 == 0 else (214, 120, 40)
        mask = fill_shape(layer, slice_pts,
                          [(0.0, top), (0.55, (176, 84, 26)),
                           (1.0, (122, 52, 14))],
                          outline=(92, 38, 8, 255), outline_w=5)
        # reflet 3D sur la gauche de chaque tranche
        hl = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        ImageDraw.Draw(hl).ellipse(
            [s(cx - w / 2 + 8), s(y - 2), s(cx - w / 6), s(y + h - 8)],
            fill=(255, 214, 160, 110))
        hl = hl.filter(ImageFilter.GaussianBlur(s(10)))
        layer.paste(hl, (0, 0), Image.composite(
            mask, Image.new("L", (N, N), 0), hl.getchannel("A")))
        y += 60
    # Pointe de la broche sous la viande
    d = ImageDraw.Draw(layer)
    d.polygon(pts([(498, 646), (526, 646), (512, 724)]),
              fill=(205, 216, 224, 255), outline=(70, 80, 88, 255))
    # Inclinaison comme le logo (haut vers la droite)
    return layer.rotate(-13, resample=Image.BICUBIC, center=(s(512), s(430)))

def shadow_of(layer, blur=18, dy=16, alpha=150):
    sh = Image.new("RGBA", layer.size, (0, 0, 0, 0))
    sh.paste((0, 0, 0, alpha), (0, int(s(dy))), layer.getchannel("A"))
    return sh.filter(ImageFilter.GaussianBlur(s(blur)))

# ---------- icone complete ----------
def build_icon():
    img = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    mask = squircle_mask(inset=44)
    # Ombre portee douce dans le padding (Windows n'en ajoute pas)
    sh = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    sh.paste((0, 0, 0, 120), (0, int(s(18))), mask)
    img.alpha_composite(sh.filter(ImageFilter.GaussianBlur(s(22))))
    # Fond verre emeraude (theme Verre iOS)
    bg = vgradient((N, N), [(0.0, (18, 138, 124)), (0.45, (7, 96, 84)),
                            (1.0, (3, 48, 44))])
    glow(bg, 512, 420, 360, (247, 127, 0), 70)      # halo chaud derriere
    glow(bg, 250, 180, 300, (120, 230, 210), 46)    # lumiere haut-gauche
    img.paste(bg, (0, 0), mask)
    # Embleme 3D + ombre
    emb = emblem()
    img.alpha_composite(Image.composite(
        shadow_of(emb), Image.new("RGBA", (N, N), (0, 0, 0, 0)), mask))
    img.alpha_composite(emb)
    # Pastille « +213 » orange, degrade de la pastille prix
    pill = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    box = [s(252), s(700), s(772), s(890)]
    pmask = Image.new("L", (N, N), 0)
    ImageDraw.Draw(pmask).rounded_rectangle(box, radius=s(82), fill=255)
    pill.paste(vgradient((N, N), [(0.0, (255, 176, 102)),
                                  (0.55, (247, 127, 0)),
                                  (1.0, (232, 93, 0))]), (0, 0), pmask)
    gloss = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    ImageDraw.Draw(gloss).ellipse([s(300), s(690), s(724), s(800)],
                                  fill=(255, 255, 255, 84))
    gloss = gloss.filter(ImageFilter.GaussianBlur(s(16)))
    pill.paste(gloss, (0, 0), Image.composite(
        pmask, Image.new("L", (N, N), 0), gloss.getchannel("A")))
    font = ImageFont.truetype(FONT_BLACK, int(s(176)))
    d = ImageDraw.Draw(pill)
    d.text((s(512), s(800)), "+213", font=font, anchor="mm",
           fill=(255, 255, 255, 255), stroke_width=int(s(3)),
           stroke_fill=(160, 64, 0, 160))
    # Reflet superieur verre + ombre interne basse (sous la pastille,
    # pour garder le « +213 » blanc pur et lisible)
    gloss = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    ImageDraw.Draw(gloss).ellipse([s(-260), s(-640), s(1284), s(520)],
                                  fill=(255, 255, 255, 66))
    gloss = gloss.filter(ImageFilter.GaussianBlur(s(46)))
    fade = Image.new("L", (1, N))
    for yy in range(N):
        t = yy / N
        fade.putpixel((0, yy), 255 if t < 0.16 else
                      max(0, int(255 * (1 - (t - 0.16) / 0.40))))
    gloss.putalpha(Image.composite(gloss.getchannel("A"),
                                   Image.new("L", (N, N), 0),
                                   fade.resize((N, N))))
    img.paste(gloss, (0, 0), Image.composite(
        mask, Image.new("L", (N, N), 0), gloss.getchannel("A")))
    shade = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    ImageDraw.Draw(shade).ellipse([s(-300), s(600), s(1324), s(1500)],
                                  fill=(0, 0, 0, 52))
    shade = shade.filter(ImageFilter.GaussianBlur(s(52)))
    img.paste(shade, (0, 0), Image.composite(
        mask, Image.new("L", (N, N), 0), shade.getchannel("A")))
    img.alpha_composite(shadow_of(pill, blur=14, dy=12, alpha=130))
    img.alpha_composite(pill)
    edge = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    outer, inner = squircle_mask(inset=43), squircle_mask(inset=47)
    ring = Image.composite(Image.new("L", (N, N), 120),
                           Image.new("L", (N, N), 0), outer)
    ring = Image.composite(Image.new("L", (N, N), 0), ring, inner)
    edge.paste((255, 255, 255, 255), (0, 0), ring)
    img.alpha_composite(edge)
    return img.resize((M, M), Image.LANCZOS)

def preview(master):
    sizes = [256, 128, 64, 48, 32, 24, 16]
    W, row_h = 1180, 470
    sheet = Image.new("RGB", (W, row_h * 2), (255, 255, 255))
    d = ImageDraw.Draw(sheet)
    for row, (top, bottom, label_col) in enumerate([
            ((238, 243, 247), (205, 216, 226), (30, 41, 52)),
            ((26, 42, 56), (10, 20, 30), (240, 246, 250))]):
        bg = vgradient((W, row_h), [(0.0, top), (1.0, bottom)]).convert("RGB")
        sheet.paste(bg, (0, row * row_h))
        d = ImageDraw.Draw(sheet)
        x, base = 110, row * row_h + 330
        for sz in sizes:
            icon = master.resize((sz, sz), Image.LANCZOS)
            sheet.paste(icon, (x, base - sz), icon)
            f = ImageFont.truetype(FONT_BOLD, 19)
            d.text((x + sz / 2, base + 16), "%d" % sz, font=f, anchor="ma",
                   fill=label_col)
            x += sz + 44
        f = ImageFont.truetype(FONT_BOLD, 27)
        d.text((110 + 128, base + 52), "Caisse Shawarma +213", font=f,
               anchor="ma", fill=label_col)
    return sheet

def main():
    master = build_icon()
    master.save(os.path.join(PACK, "caisse-icon-1024.png"))
    sizes = [(sz, sz) for sz in (16, 24, 32, 48, 64, 128, 256)]
    master.save(os.path.join(PACK, "caisse.ico"), format="ICO", sizes=sizes)
    master.resize((256, 256), Image.LANCZOS).save(
        os.path.join(RES, "caisse-icon.png"))
    preview(master).save(os.path.join(PACK, "apercu-icone-windows.png"))
    ico = Image.open(os.path.join(PACK, "caisse.ico"))
    print("ico sizes:", sorted(ico.info.get("sizes", [])))
    print("OK master + ico + ressource + apercu")

if __name__ == "__main__":
    main()
