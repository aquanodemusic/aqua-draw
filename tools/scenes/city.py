"""Water City: seen from high above, so that everything upright runs down to a third vanishing point. Thick oil for the water, blocks of broken concrete, and a glow from below."""
import sys
from kit import *

A, B, C = (405, -60), (-1400, -60), (313, 1973)
s = Scene("city", "Water City", 712, 786, 1.8, paper="#5f9dc0", perspective={"points": [*A, *B, *C], "snap": False, "strength": .3},
          split={"groups": [["Water", "Water, first coat", "Clouds in the water"], ["Buildings", "Far towers and their reflections", "Paving"]], "soft": ["Water, first coat"]})
R = random.Random(8); W = "#ffffff"
FULL = [(-4, -4), (716, -4), (716, 790), (-4, 790)]
# colors picked from the sketch, and where
PICKS = [(20, 60, "#7fb9dc"), (100, 60, "#93c4e1"), (150, 100, "#9bc4dc"), (250, 60, "#a4d2e3"), (600, 60, "#6aa9c6"), (650, 100, "#7cb2cb"), (680, 40, "#a3cada"), (700, 120, "#6b9fba"), (430, 20, "#e9fbfc"), (430, 70, "#d9f6f8"), (430, 120, "#c0e8ee"), (380, 20, "#c1f2f6"), (100, 300, "#5a8eb1"), (60, 320, "#4e8cb0"),
         (200, 280, "#4b86ae"), (330, 140, "#93c6dc"), (420, 250, "#8cc0dc"), (400, 320, "#4b98ca"), (300, 300, "#6fadcf"), (480, 300, "#569ac7"), (560, 330, "#5e9dc4"), (600, 340, "#5b93b6"), (60, 420, "#4a86a8"), (30, 480, "#3a7899"), (230, 420, "#4a90bd"), (250, 500, "#4a92bd"), (60, 520, "#21769d"), (180, 520, "#0a80b4"),
         (300, 520, "#2d7ba8"), (370, 500, "#22739e"), (380, 600, "#2a739c"), (450, 520, "#2f789f"), (560, 420, "#4a86a8"), (650, 400, "#3f7ca1"), (580, 600, "#458ab1"), (150, 600, "#0f9be6"), (200, 640, "#1194de"), (230, 700, "#0f6ea6"), (150, 730, "#0584e0"), (40, 740, "#0a5f9c"), (260, 770, "#156b97"), (480, 680, "#347498"), (450, 640, "#2e7095"), (560, 720, "#5b9cc0"), (640, 760, "#5a96b8"), (300, 680, "#24719a")]


def sea(x, y):
    a = [0, 0, 0]; n = 0
    for px, py, c in PICKS:
        w = 1 / ((px - x) ** 2 + (py - y) ** 2 + 160) ** 1.7; n += w; v = rgb(c)
        for i in range(3): a[i] += v[i] * w
    return hexa([v / n for v in a])


def to(p, v, d): l = math.hypot(v[0]-p[0], v[1]-p[1]) or 1; return p[0] + (v[0]-p[0])/l*d, p[1] + (v[1]-p[1])/l*d
def ln(l, u, v, c, w=1.2, p0=1, p1=1, pen="fineliner", **o): return l.l(pen, c, w, u[0], u[1], v[0], v[1], p0, p1, **({"line": True} if pen == "fineliner" else {}), **o)
def path(l, pts, c, w=1.2, **o):
    for a, b in zip(pts, pts[1:]): ln(l, a, b, c, w, **o)


# ------------------------------------------------------------------ the water, in thick paint
l = s.layer("Water, first coat")
l.grad((0, 0), (0, 786), ["#a9d6e6", "#5f9fc6", "#2b7199"], at=[0, .42, 1])
for y in range(-10, 810, 34):   # soft first, so that the colors run into each other
    for x in range(-10, 740, 34): l.s("airbrush", sea(x, y), 96, [(x, y), (x + 6, y)], 1, o=.75)
l = s.layer("Water, thick paint")
pts = [(x + R.uniform(-15, 15), y + R.uniform(-9, 9)) for y in range(-6, 800, 17) for x in range(-10, 730, 34)]; R.shuffle(pts)
for x, y in pts:
    c = sea(x, y); c = blend(c, "#ffffff" if R.random() < .55 else "#0a4a78", .03 + .09 * R.random()); d = (22 + 46 * R.random()) * (.6 + y / 900)
    street = 60 < x < 500 and y > 190 and R.random() < .62
    if street: u, v = to((x, y), A, d), to((x, y), A, -d)
    else: g = R.uniform(-.05, .05); u, v = (x - d, y + d * g), (x + d, y - d * g)
    if R.random() < .5: u, v = v, u
    m = ((u[0] + v[0]) / 2 + R.uniform(-2, 2), (u[1] + v[1]) / 2 + R.uniform(-3, 3)); l.c("oil", c, 7 + 17 * R.random() * (.5 + y / 800), [u, m, v], thin(.45, .15, .95, .35), a=.24, f=.6, o=.42)
for y, z in ((70, 70), (140, 60), (330, 70), (560, 80)): l.s("smudge", W, z, [(x, y + 9 * math.sin(x / 47 + y)) for x in range(20, 700, 24)], .7, a=.45, o=.45)

# ------------------------------------------------------------------ what lies below
l = s.layer("Drowned streets", o=.85)
def flat(x, y, t): return to((x, y), A, t)
l.tint([(28, 250), (330, 180), (300, 300), (170, 560), (10, 520)], (300, 200), (60, 520), [clear("#3d6f93", 0), clear("#335f85", .55), clear("#1f5f86", .25)])
for q, o in (([(125, 286), (152, 288), (218, 204), (196, 202)], .95), ([(200, 226), (216, 228), (236, 214), (222, 211)], .85), ([(56, 402), (76, 404), (96, 378), (78, 376)], .25)): l.shape(q, "#bcdcec", o=o * .8)
l.sel([(125, 286), (152, 288), (218, 204), (196, 202)]).s("concrete", "#c9e4f0", 60, [(140, 284), (175, 245), (208, 206)], 1, a=.35, o=.5).free(); l.s("blur", W, 40, [(138, 290), (175, 245), (210, 200)], .8, a=.10, o=.7)
ln(l, (160, 246), (196, 236), "#7fa9c4", 1.2); ln(l, (110, 232), (150, 236), "#6fa3c4", 1)
for i in range(9):   # rails and wires that sweep towards the light
    x = 28 + i * 17; q = [(x + 20, 800), (x + 78 + i * 3, 640), (x + 122 + i * 2, 500), (228 + i * 7, 400), (278 + i * 4, 290), (318 + i * 2, 190), (356 + i, 90)]; l.c("fineliner", ["#1d5a8a", "#2f74a4", "#0d4a7c"][i % 3], 1.2 + (i % 3) * .5, q, fade(1, .25), o=.42, line=True)
for y, x0, x1 in ((222, 118, 205), (330, 10, 84), (346, 20, 130), (300, 180, 262), (500, 196, 246)): ln(l, (x0, y), (x1, y + 8), "#79b2d3", 1, .8, .2, o=.6)
for i in range(16): x = 150 + i * 8; ln(l, (x, 330 - i * 4), (x + 32, 262 - i * 5), "#33678f", 1.4, .7, .1, o=.4)
l.tint([(500, 800), (560, 560), (600, 470), (716, 470), (716, 800)], (520, 700), (690, 600), [clear("#9fcbe0", .45), clear("#6fa9c8", .25)])
for q in ([(520, 648), (570, 582), (606, 610), (560, 690)], [(545, 640), (576, 600), (596, 616), (566, 662)]): path(l, q + q[:1], "#8fc0d8", 1.2, o=.5)
ln(l, (520, 560), (516, 700), "#7fb4cf", 1, o=.4); ln(l, (508, 562), (492, 616), "#19a0f4", 4, .2, .8, "round", o=.75); ln(l, (504, 622), (494, 658), "#1f9ae6", 2, .2, .7, "round", o=.6)
for i in range(7): l.c("round", "#e2b85a", 2.6, [(500 + i * 9, 722 + (i * 7) % 18), (512 + i * 9, 726 + (i * 5) % 14), (520 + i * 8, 716 + (i * 11) % 20)], thin(.1, .1), o=.42)

l = s.layer("Shadows on the water")
def crowd(spots, n, z):
    """The outline of a heap of leaves or clouds: many round lumps around a few places (x, y, how far they spread)."""
    out = []
    for x, y, w in spots:
        for i in range(n): t = R.random() * 6.2832; d = w * (.55 + .45 * R.random()); q = z * w * (.25 + .30 * R.random()); cx, cy = x + d * math.cos(t), y + d * .85 * math.sin(t); out.append([(cx + q * math.cos(k * .524), cy + q * math.sin(k * .524)) for k in range(12)])
        out.append([(x + w * .8 * math.cos(k * .524), y + w * .72 * math.sin(k * .524)) for k in range(12)])
    return out
# a great shadow that begins like the crown of a tree and loses itself in the deep
CROWN = crowd([(352, 440, 48), (392, 424, 38), (322, 474, 34), (430, 470, 40), (330, 520, 50), (400, 520, 66), (290, 540, 28), (460, 540, 46)], 15, .8)
l.sel(*CROWN); l.grad((380, 380), (350, 610), [clear("#1f6c99", .95), clear("#23719c", .75), clear("#2a739c", 0)], at=[0, .45, 1])
for i in range(46): x, y = R.uniform(270, 480), R.uniform(400, 590); u, v = to((x, y), A, 30), to((x, y), A, -34); l.l("oil", R.choice(["#1a648f", "#2f7fab", "#17597f"]), 9 + 10 * R.random(), *u, *v, .8, .1, a=.25, f=.6, o=.30)
l.free(); l.s("blur", W, 90, [(300, 600), (380, 590), (480, 590)], .9, a=.8)
for i in range(26): x, y, w = R.choice([(352, 392, 40), (400, 388, 26), (304, 430, 22), (436, 430, 26), (278, 506, 18)]); l.s("round", "#23719e", 2 + 6 * R.random(), [(x + R.gauss(0, w * .7), y + R.gauss(0, 9))], 1, o=.45 + .4 * R.random())
BLOCK = crowd([(446, 440, 22), (478, 470, 26)], 9, .8) + [[(462, 440), (480, 422), (536, 428), (548, 438), (640, 452), (668, 446), (716, 452), (716, 520), (640, 528), (612, 566), (586, 574), (566, 566), (548, 552), (524, 520), (520, 508), (478, 498)]] + crowd([(576, 548, 22), (540, 520, 20), (668, 468, 20)], 8, .7)
l.sel(*BLOCK); l.grad((480, 420), (600, 580), [clear("#2a6d92", .85), clear("#1b5779", .95), clear("#174f72", .9)]); l.s("airbrush", "#10425f", 120, [(560, 500), (620, 500)], .9, o=.6)
for i in range(26): x, y = R.uniform(470, 700), R.uniform(436, 560); l.l("oil", R.choice(["#12486a", "#2a7196", "#0f3f5e"]), 6 + 8 * R.random(), x, y, x + 34, y + 13, .8, .1, a=.3, f=.5, o=.35)
l.free(); l.s("blur", W, 40, [(500, 520), (560, 566), (610, 560)], .8, a=.25, o=.8); ln(l, (556, 530), (584, 548), "#1a86c8", 2.4, .3, .7, "round", o=.7); ln(l, (566, 476), (580, 484), "#1a7ab8", 2.4, .3, .7, "round", o=.6)
# a glass front mirrored upside down
l.tint([(552, 345), (600, 352), (716, 440), (716, 470), (640, 452), (536, 436)], (560, 340), (640, 460), [clear("#7fa9c0", .15), clear("#7fa9c0", .5), clear("#3f7492", .6)])
l.sel([(552, 345), (600, 352), (716, 440), (716, 470), (640, 452), (536, 436)]); l.l("windows", "#6f9fb8", 12, 556, 372, 700, 442, n=20, a=.5, o=.20); l.l("windows", "#6f9fb8", 12, 552, 392, 690, 452, n=20, a=.5, o=.20); l.l("windows", "#6f9fb8", 12, 548, 412, 660, 452, n=20, a=.5, o=.20); l.free(); l.s("blur", W, 110, [(560, 390), (640, 420), (700, 450)], .9, a=.12); l.s("blur", W, 34, [(550, 350), (540, 430)], .8, a=.2); l.s("blur", W, 34, [(560, 346), (610, 354), (716, 440)], .8, a=.2)
for x, y, z in ((438, 335, 5), (440, 378, 6), (470, 352, 4), (426, 344, 3)): l.s("round", "#2a7db0", z, [(x, y), (x + 4, y + 1)], .9, o=.6)
l.c("round", "#2a7db0", 1.6, [(402, 390), (408, 370), (418, 354)], thin(.1, .1), o=.5)

# ------------------------------------------------------------------ clouds that lie on the surface
l = s.layer("Clouds in the water", o=.9)
for c, z, q, k, o in (("#d6eef6", 34, [(x, 142 + 4 * math.sin(x / 21)) for x in range(190, 450, 8)], .6, .7), ("#cbe9f4", 34, [(x, 217 + 5 * math.sin(x / 17)) for x in range(236, 300, 6)], .6, .85), ("#c5e5f2", 40, [(x, 298 + 5 * math.sin(x / 14)) for x in range(262, 380, 6)], .6, .7), ("#b9dff0", 34, [(x, 234 + 4 * math.sin(x / 20)) for x in range(330, 600, 8)], .6, .4),
                      ("#a5d3ea", 110, [(436 + 22 * math.sin(i / 2.2), 206 + i * 6) for i in range(17)], 1, .75), ("#c5e6f3", 60, [(424 + i * 5, 226 + 6 * math.sin(i)) for i in range(9)], .4, .5), ("#9fd0e8", 90, [(286 + i * 3, 366 + i * 6) for i in range(14)], 1, .7), ("#8fc8e6", 120, [(520 + i * 8, 300) for i in range(14)], 1, .5)): l.s("cloud", c, z, q, .85, a=k, o=o)
l.s("blur", W, 90, [(420, 210), (460, 240), (440, 300)], .9, a=.3)
def lump(spots, c0, c1, y0, y1):
    q = crowd(spots, 13, .9); l.s("airbrush", c1, 90, [(spots[0][0], spots[0][1]), (spots[-1][0], spots[-1][1])], .9, o=.45); l.sel(*q); l.grad((0, y0), (0, y1), [c0, c1])
    for i in range(16): x, y, w = R.choice(spots); x += R.gauss(0, w * .5); y += R.gauss(0, w * .5); l.c("oil", R.choice([W, "#d5fdff", "#8fe6fa"]), 5 + 8 * R.random(), [(x - 12, y), (x, y - 4), (x + 14, y + 2)], thin(.4, .05), o=.45, a=.35, f=.4)
    l.free()
lump([(196, 570, 21), (214, 578, 15), (184, 604, 18), (204, 616, 19), (178, 578, 10)], "#e2feff", "#6fe3f8", 545, 640)
lump([(116, 640, 15), (124, 668, 17), (146, 678, 13), (164, 684, 8), (118, 694, 12), (132, 710, 7), (100, 626, 8)], "#c5f6fe", "#5fcef2", 618, 718)
lump([(112, 572, 8), (130, 574, 10), (150, 578, 7)], "#9fdff2", "#4fb2dd", 560, 590)
lump([(278, 474, 9), (290, 466, 8), (268, 480, 6)], "#c9eff4", "#8fcbe4", 456, 486)

# ------------------------------------------------------------------ towers far away, each with its mirror image
l = s.layer("Far towers and their reflections")
def mirrorimage(q, c, o, y0, y1):
    l.sel(q); l.grad((0, y0), (0, y1), [clear(c, o), clear(c, o * .75), clear(c, 0)], at=[0, .7, 1])
    for i in range(6): y = y0 + (y1 - y0) * R.random(); x0, x1 = min(p[0] for p in q), max(p[0] for p in q); ln(l, (x0, y), (x1, y - 2), blend(c, W, .35), 1.6, .5, .3, "round", o=.5)
    l.free()
mirrorimage([(502, 52), (574, 56), (566, 204), (534, 198), (496, 188)], "#4f8dac", .85, 52, 210); mirrorimage([(264, 34), (302, 34), (320, 22), (313, 100), (310, 114), (274, 114)], "#5f9dba", .85, 34, 122); mirrorimage([(203, 48), (229, 48), (240, 60), (228, 82), (208, 86)], "#7faac4", .7, 48, 92)
mirrorimage([(366, 52), (402, 52), (401, 84), (364, 84)], "#7fb4c9", .6, 50, 96); mirrorimage([(650, 10), (690, 10), (676, 150), (662, 184), (648, 120)], "#d6edf2", .55, 10, 190); mirrorimage([(120, 26), (138, 26), (142, 170), (124, 170)], "#c7dcee", .45, 26, 180); mirrorimage([(150, 30), (166, 30), (178, 140), (160, 140)], "#8fb7d4", .45, 30, 150)
def far(q, c0, c1, side=None, sc=None):
    l.tint(q, q[0], q[2], [c0, c1]); path(l, q + q[:1], "#2f6885", 1, o=.7)
    if side: l.tint(side, side[0], side[2], sc); path(l, side + side[:1], "#2f6885", .9, o=.6)
far([(505, -4), (577, -4), (577, 14), (576, 55), (505, 52)], "#7fb6cc", "#4f8ba8"); l.sel([(505, 12), (576, 55), (505, 52)]).grad((520, 20), (520, 55), ["#4a86a2", "#8cc3d4"]).free()
for i in range(12): ln(l, (508 + i * 6, -2), (508 + i * 6, 52), "#4a829e", 1, .7, .4, o=.45)
l.tint([(576, 12), (606, 24), (662, 56), (640, 76), (600, 66), (575, 55)], (576, 30), (650, 66), [clear("#2f7a9c", .8), clear("#4a92b4", .25)])
far([(262, -4), (302, -4), (302, 34), (262, 34)], "#6fa9c2", "#4a859f", [(302, -4), (318, -4), (318, 20), (302, 34)], ["#d9f1f1", "#8fc0d2"]); l.l("windows", "#5fa0bd", 9, 306, 6, 318, 1, a=.5); l.l("windows", "#5fa0bd", 9, 306, 20, 318, 13, a=.5)
far([(198, 6), (226, 6), (228, 47), (202, 48)], "#c9eaf1", "#a5d3e2"); l.shape([(206, 6), (226, 6), (226, 26)], "#4a7f9b")
far([(38, -4), (58, -4), (59, 20), (42, 23)], "#d2e6f0", "#a9cbdf"); far([(78, -4), (93, -4), (94, 11), (80, 14)], "#a9cbdf", "#7fb0cc"); far([(690, -4), (716, -4), (716, 58), (693, 50)], "#5f9bb8", "#8fc0d2")
ln(l, (580, 6), (716, 10), "#5f98b4", 5, o=.7); ln(l, (580, 18), (690, 32), "#4f8aa8", 1, o=.6); ln(l, (28, 34), (148, 28), "#3f7898", 1.4); l.s("round", "#2f5f80", 5, [(147, 28)], .9)
for i in range(30): x = 584 + i * 4.4; ln(l, (x, 0), (x + 1, 8 + (i * 7) % 5), R.choice(["#7fb2c8", "#a9d3e0", "#5a93b0"]), 2.6, o=.7)
exec(open(__file__.replace("city.py", "city2.py")).read())
