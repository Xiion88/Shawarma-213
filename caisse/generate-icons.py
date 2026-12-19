#!/usr/bin/env python3
"""Icones destinations Caisse Shawarma +213, style iOS.

Squircle (coins continus facon iOS, superellipse), degrade vertical riche
par destination, reflet superieur (gloss) et ombrage interne doux, glyphe
blanc a trait constant avec ombre portee legere, bord clair tres subtil
pour la lisibilite sur le verre. PNG 192x192 dans
src/main/resources/icons/ (supersampling x4). Aucune police emoji (Win7).
"""
import math, os
from PIL import Image, ImageDraw, ImageFilter

SS = 4              # supersampling
OUT_PX = 192        # taille finale
N = OUT_PX * SS     # canvas de travail
G = 96              # grille de dessin des glyphes
W = 7               # epaisseur trait glyphe (grille 96)
WHITE = (255, 255, 255, 255)
OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)),
                   "src", "main", "resources", "icons")

def s(v):  # coordonnee grille 96 -> canvas
    return v * N / G

# ---------------- squircle iOS ----------------
def squircle_mask(inset=2.0, exponent=5.0):
    """Masque superellipse : coins continus comme les icones iOS."""
    m = Image.new("L", (N, N), 0)
    d = ImageDraw.Draw(m)
    c = N / 2.0
    a = c - s(inset)
    pts = []
    steps = 360
    for i in range(steps):
        t = 2 * math.pi * i / steps
        ct, st = math.cos(t), math.sin(t)
        x = c + a * math.copysign(abs(ct) ** (2.0 / exponent), ct)
        y = c + a * math.copysign(abs(st) ** (2.0 / exponent), st)
        pts.append((x, y))
    d.polygon(pts, fill=255)
    return m

def vgradient(top, mid, bottom):
    img = Image.new("RGBA", (N, N))
    px = img.load()
    for y in range(N):
        t = y / (N - 1)
        if t < 0.5:
            k, c1, c2 = t * 2, top, mid
        else:
            k, c1, c2 = (t - 0.5) * 2, mid, bottom
        col = tuple(round(c1[i] + (c2[i] - c1[i]) * k) for i in range(3)) + (255,)
        for x in range(N):
            px[x, y] = col
    return img

def badge(top, mid, bottom):
    img = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    mask = squircle_mask()
    img.paste(vgradient(top, mid, bottom), (0, 0), mask)
    # Reflet superieur : ellipse claire qui s'estompe vers le bas (gloss iOS)
    gloss = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    gd = ImageDraw.Draw(gloss)
    gd.ellipse([-N * 0.25, -N * 0.62, N * 1.25, N * 0.52],
               fill=(255, 255, 255, 92))
    gloss = gloss.filter(ImageFilter.GaussianBlur(N * 0.045))
    # fondu vertical du reflet
    fade = Image.new("L", (1, N))
    for y in range(N):
        t = y / N
        fade.putpixel((0, y), 255 if t < 0.18 else
                      max(0, int(255 * (1 - (t - 0.18) / 0.42))))
    gloss.putalpha(Image.composite(
        gloss.getchannel("A"), Image.new("L", (N, N), 0),
        fade.resize((N, N))))
    img.paste(gloss, (0, 0), Image.composite(
        mask, Image.new("L", (N, N), 0), gloss.getchannel("A")))
    # Ombre interne basse : assombrit doucement le bas du squircle
    shade = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    sd = ImageDraw.Draw(shade)
    sd.ellipse([-N * 0.3, N * 0.55, N * 1.3, N * 1.45],
               fill=(0, 0, 0, 56))
    shade = shade.filter(ImageFilter.GaussianBlur(N * 0.05))
    img.paste(shade, (0, 0), Image.composite(
        mask, Image.new("L", (N, N), 0), shade.getchannel("A")))
    # Bord clair tres subtil (lisibilite sur verre / bouton actif orange)
    edge = Image.new("RGBA", (N, N), (0, 0, 0, 0))
    outer, inner = squircle_mask(inset=1.2), squircle_mask(inset=3.4)
    ring = Image.composite(Image.new("L", (N, N), 110),
                           Image.new("L", (N, N), 0), outer)
    ring = Image.composite(Image.new("L", (N, N), 0), ring, inner)
    edge.paste((255, 255, 255, 255), (0, 0), ring)
    img.alpha_composite(edge)
    return img

# ---------------- glyphes (grille 96, zone utile ~24..72) ----------------
def line(d, pts, w=W):
    d.line([(s(x), s(y)) for x, y in pts], fill=WHITE, width=int(s(w)),
           joint="curve")
    for x, y in (pts[0], pts[-1]):
        r = s(w) / 2
        d.ellipse([s(x) - r, s(y) - r, s(x) + r, s(y) + r], fill=WHITE)

def rrect(d, box, r=6, w=W, fill=None):
    d.rounded_rectangle([s(box[0]), s(box[1]), s(box[2]), s(box[3])],
                        radius=s(r), outline=WHITE, width=int(s(w)), fill=fill)

def circ(d, cx, cy, r, w=W, fill=None):
    d.ellipse([s(cx - r), s(cy - r), s(cx + r), s(cy + r)],
              outline=WHITE, width=int(s(w)), fill=fill)

def g_vente(d):  # ticket de caisse
    pts = [(32, 22), (64, 22), (64, 70), (58, 64), (52, 70), (46, 64),
           (40, 70), (34, 64), (32, 66)]
    line(d, pts + [(32, 22)])
    line(d, [(39, 34), (57, 34)], w=5)
    line(d, [(39, 44), (57, 44)], w=5)
    line(d, [(39, 54), (50, 54)], w=5)

def g_journal(d):  # liste / registre
    rrect(d, (28, 20, 68, 76), r=6)
    for y in (34, 48, 62):
        circ(d, 37, y, 3, fill=WHITE)
        line(d, [(45, y), (60, y)], w=5)

def g_produits(d):  # etiquette prix
    line(d, [(28, 28), (50, 28), (70, 48), (48, 70), (28, 50), (28, 28)])
    circ(d, 38, 38, 4)

def g_stock(d):  # cartons empiles
    rrect(d, (26, 48, 70, 74), r=4)
    line(d, [(26, 58), (70, 58)], w=5)
    rrect(d, (34, 24, 62, 48), r=4)
    line(d, [(34, 34), (62, 34)], w=5)

def g_rapport(d):  # barres
    line(d, [(28, 22), (28, 72), (72, 72)])
    for x, h in ((38, 22), (50, 36), (62, 28)):
        d.rounded_rectangle([s(x - 4), s(72 - h), s(x + 4), s(72)],
                            radius=s(3), fill=WHITE)

def g_calcul(d):  # calculatrice
    rrect(d, (32, 20, 64, 76), r=7)
    rrect(d, (39, 28, 57, 40), r=3, w=5)
    for yy in (50, 60, 70):
        for xx in (41, 48, 55):
            circ(d, xx, yy, 2.6, fill=WHITE)

def g_reglages(d):  # engrenage (trou perce apres coup sur le calque)
    cx = cy = 48
    pts = []
    for i in range(8):
        a = i * math.pi / 4
        for da, r in ((-0.16, 17), (-0.16, 24), (0.16, 24), (0.16, 17)):
            pts.append((cx + r * math.cos(a + da), cy + r * math.sin(a + da)))
    d.polygon([(s(x), s(y)) for x, y in pts], fill=WHITE)

def g_recu(d):  # billet
    rrect(d, (20, 32, 76, 64), r=6)
    circ(d, 48, 48, 10)
    circ(d, 29, 41, 2.6, fill=WHITE)
    circ(d, 67, 55, 2.6, fill=WHITE)

def g_remise(d):  # pourcent
    circ(d, 36, 36, 9)
    circ(d, 60, 60, 9)
    line(d, [(64, 28), (32, 68)])

def g_attente(d):  # horloge
    circ(d, 48, 48, 24)
    line(d, [(48, 48), (48, 34)])
    line(d, [(48, 48), (59, 54)])

def g_info(d):  # i dans un cercle
    circ(d, 48, 48, 25)
    circ(d, 48, 35, 4.2, fill=WHITE)
    line(d, [(48, 46), (48, 64)], w=8)

def g_cat_sandwich(d):  # sandwich / wrap
    d.pieslice([s(24), s(26), s(72), s(62)], start=180, end=360, fill=WHITE)
    line(d, [(24, 56), (72, 56)], w=6)
    line(d, [(28, 66), (68, 66)], w=6)

def g_cat_poutine(d):  # bol + frites
    for x, y in ((36, 26), (48, 20), (60, 26)):
        line(d, [(x, y), (x + (48 - x) // 3, 44)], w=6)
    d.pieslice([s(24), s(34), s(72), s(82)], start=0, end=180, fill=WHITE)
    line(d, [(22, 48), (74, 48)], w=6)

def g_cat_plats(d):  # cloche
    d.pieslice([s(24), s(30), s(72), s(78)], start=180, end=360, fill=WHITE)
    circ(d, 48, 28, 4, fill=WHITE)
    line(d, [(20, 66), (76, 66)], w=6)

def g_cat_boissons(d):  # gobelet + paille
    line(d, [(56, 20), (48, 38)], w=6)
    line(d, [(34, 36), (62, 36), (58, 74), (38, 74), (34, 36)])
    line(d, [(36, 50), (60, 50)], w=5)

def g_cat_pack(d):  # cadeau (pack & promotion)
    rrect(d, (28, 44, 68, 76), r=4)
    rrect(d, (24, 32, 72, 46), r=4)
    line(d, [(48, 32), (48, 76)], w=6)
    circ(d, 38, 26, 8, w=6)
    circ(d, 58, 26, 8, w=6)

# nom: ((clair, base, fonce), glyphe) — identite couleur de chaque destination
ICONS = {
    "vente":    (((255, 166, 77), (242, 109, 0),   (204, 72, 0)),   g_vente),
    "journal":  (((56, 178, 205), (14, 116, 144),  (8, 84, 110)),   g_journal),
    "produits": (((74, 199, 120), (22, 140, 78),   (13, 102, 56)),  g_produits),
    "stock":    (((235, 170, 80), (190, 116, 22),  (146, 84, 12)),  g_stock),
    "rapport":  (((156, 130, 235), (108, 82, 196), (78, 56, 152)),  g_rapport),
    "calcul":   (((130, 148, 170), (80, 96, 118),  (54, 66, 84)),   g_calcul),
    "reglages": (((150, 150, 162), (96, 96, 108),  (64, 64, 76)),   g_reglages),
    "recu":     (((70, 195, 110), (24, 143, 68),   (16, 108, 50)),  g_recu),
    "remise":   (((245, 105, 105), (214, 48, 49),  (172, 30, 34)),  g_remise),
    "attente":  (((96, 165, 245), (42, 108, 196),  (28, 78, 152)),  g_attente),
    "info":     (((92, 205, 250), (0, 138, 218),   (0, 98, 172)),   g_info),
    "cat-sandwichs": (((248, 176, 84), (224, 126, 10), (182, 94, 4)),  g_cat_sandwich),
    "cat-poutines":  (((232, 150, 84), (190, 92, 14),  (148, 66, 8)),  g_cat_poutine),
    "cat-plats":     (((64, 190, 160), (16, 122, 98),  (10, 92, 74)),  g_cat_plats),
    "cat-boissons":  (((80, 190, 245), (8, 140, 210),  (4, 106, 168)), g_cat_boissons),
    "cat-pack":      (((245, 130, 190), (205, 45, 130), (158, 24, 96)),  g_cat_pack),
}

def main():
    os.makedirs(OUT, exist_ok=True)
    for name, ((top, mid, bottom), glyph) in ICONS.items():
        img = badge(top, mid, bottom)
        # glyphe sur calque separe : ombre douce + blanc net
        layer = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        glyph(ImageDraw.Draw(layer))
        if name == "reglages":  # trou central perce dans le glyphe
            ImageDraw.Draw(layer).ellipse(
                [s(40), s(40), s(56), s(56)], fill=(0, 0, 0, 0))
        shadow = Image.new("RGBA", (N, N), (0, 0, 0, 0))
        shadow.paste((0, 0, 0, 110), (0, 0), layer.getchannel("A"))
        shadow = shadow.filter(ImageFilter.GaussianBlur(N * 0.006))
        img.alpha_composite(shadow, (0, int(s(1.6))))
        img.alpha_composite(layer)
        img = img.resize((OUT_PX, OUT_PX), Image.LANCZOS)
        img.save(os.path.join(OUT, name + ".png"), optimize=True)
        print(name + ".png")

if __name__ == "__main__":
    main()
