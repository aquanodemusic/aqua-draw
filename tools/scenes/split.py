"""Builds the layers an illustrator would have: outlines on top, then light and shading that are masked by flat color.

SceneTest has sorted every stroke into outlines and flat colors (python3 hall.py --save). What is still missing between
these and the finished picture is worked out here, pixel by pixel: darker is shading (Multiply), brighter is light (Add).
The app's own renderer then puts it all together, and whatever is off by a shade is corrected until it is the same picture.
"""
import json, os, shutil, sys, time
import numpy as np
from PIL import Image
from scipy.ndimage import distance_transform_edt

OUT = os.environ.get("SCENES", os.path.join(os.path.dirname(os.path.abspath(__file__)), "out"))


def load(p):
    """Premultiplied, as whole numbers."""
    a = np.asarray(Image.open(p).convert("RGBA")).astype(np.int32); c = a[..., :3]; q = a[..., 3:]; return (c * q + 127) // 255, a[..., 3]


def store(p, rgb, a):
    q = np.maximum(a, 1)[..., None]; c = np.clip((rgb * 255 + q // 2) // q, 0, 255); c[a == 0] = 0
    Image.fromarray(np.dstack([c, a]).astype(np.uint8), "RGBA").save(p, compress_level=1)


def div(v): return (v + 127) // 255
# how Android's renderer rounds: products of two colors, and one thing over another
def times(v): return (v + 255) >> 8
def over(top, under, a): return top + ((under * (256 - a)) >> 8)
def straight(rgb, a): q = np.maximum(a, 1)[..., None]; return np.clip((rgb * 255 + q // 2) // q, 0, 255)


def solve(want, below, whole, lines, paint, flats):
    """[want]: the picture up to this group. [below]: what lies under it, or None. [whole]: how much the group covers."""
    L, la = lines; P, pa = paint; Fl, fa = flats; free = (255 - la)[..., None] / 255
    if below is None: ca = np.full_like(la, 255)
    else:
        t = 1 - (1 - whole / 255) / np.maximum(1 - la / 255, 1e-3); w = np.clip(((255 - la) / 255 - .06) / .2, 0, 1); ca = np.clip(np.rint(255 * (np.clip(t, 0, 1) * w + pa / 255 * (1 - w))), 0, 255).astype(np.int32); ca[la == 0] = whole[la == 0]; ca[(la >= 250) & (whole >= 250)] = 255   # color goes on beneath the lines
    k = ca[..., None] / 255; under = 0 if below is None else below * (1 - k)
    # what the paint must look like beneath the lines; where they cover it, what was painted there decides
    guess = straight(P, pa).astype(float); need = ((want - L) / np.maximum(free, 1e-3) - under) / np.maximum(k, 1e-3); w = np.clip((free * k - .06) / .25, 0, 1)
    paintcolor = np.clip(need * w + guess * (1 - w), 0, 255)
    base = np.where((fa > 70)[..., None], straight(Fl, fa), np.rint(paintcolor)).astype(np.int32)
    # where only a line was drawn, the nearest color reaches under it
    far, (yy, xx) = distance_transform_edt(fa <= 70, return_indices=True); gap = (fa <= 70) & (far < 7) & (la > 0); base[gap] = base[yy[gap], xx[gap]]; hidden = gap & (la >= 250); paintcolor[hidden] = base[hidden]
    basep = div(base * ca[..., None]); base = straight(basep, ca)
    return {"L": L, "la": la, "ca": ca, "base": base, "basep": basep, "color": np.rint(paintcolor).astype(np.int32)}


def tones(g):
    """Shading and light that turn the flat color into the painted one."""
    b, c = g["base"], np.clip(g["color"], 0, 255); n = np.maximum(b, 1)
    # of all strengths that land exactly on the wanted shade, the one in the middle
    low, high = -((255 - 256 * c) // n), (256 * c) // n; t = np.where(c < b, np.clip(np.clip((c * 255 + n // 2) // n, low, high), 0, 255), 255)
    m = times(b * t); light = np.clip(c - m, 0, 255); sa = 255 - t.min(2); shade = t - (255 - sa)[..., None]; la = light.max(2); on = g["ca"] > 0; sa = sa * on; la = la * on
    return (shade * on[..., None], sa), (light * on[..., None], la)


def compose(g, below):
    (s, sa), (l, la) = tones(g); c = np.clip(times(g["base"] * (s + 255 - sa[..., None])) + l, 0, 255); k = g["ca"][..., None]; c = c if below is None else over(times(c * k), below, k); return np.clip(over(g["L"], c, g["la"][..., None]), 0, 255)


def correct(g, off, calm=1.0):
    """[off]: how much is missing. A line takes it on itself, elsewhere the tones do; [calm] below 1 keeps them from hopping over the answer."""
    line = (g["la"] > 0)[..., None]; L = np.clip(g["L"] + np.where(line, off, 0), 0, g["la"][..., None]); rest = off - (L - g["L"]); g["L"] = L
    f = np.maximum(g["ca"] / 255 * (255 - g["la"]) / 255, .02)[..., None]; step = np.where(rest == 0, 0, np.sign(rest) * np.maximum(1, np.rint(abs(rest) * calm / f))); g["color"] = np.clip(g["color"] + step.astype(np.int32), 0, 255)


def catch(g, off):
    """For the few soft edges where no shade lands on the wanted one: the faintest possible line, 1 of 255, takes a single step off."""
    bad = abs(off).max(2) > 0; L, la, f = g["L"], g["la"], np.maximum(g["ca"] / 255, .02)[..., None]; bare = bad & (la == 0); high = bare & (off <= 0).all(2); low = bare & ~high
    la[high] = 1; L[high] = np.clip(1 + off[high], 0, 1); g["color"][low] = np.clip(g["color"][low] + np.where(off[low] > 0, np.ceil(.5 / np.broadcast_to(f, off.shape)[low]), 0).astype(np.int32), 0, 255)
    lined = bad & ~bare; tight = lined & (((L + off) < 0) | ((L + off) > la[..., None])).any(2); la[tight] = np.minimum(la[tight] + 1, 255); L[lined] = np.clip(L[lined] + off[lined], 0, la[lined][:, None])


def run(name):
    d = os.path.join(OUT, name); plan = json.load(open(os.path.join(d, "plan.json"))); f = lambda n: os.path.join(d, n); rgb = lambda n: np.asarray(Image.open(f(n)).convert("RGB")).astype(np.int32)
    n = len(plan["groups"]); wants = [rgb(f"upto{i}.png") for i in range(n)]; groups = []
    for i in range(n):
        below = wants[i - 1] if i else None; whole = load(f(f"group{i}.png"))[1] if i else None
        g = solve(wants[i], below, whole, load(f(f"lines{i}.png")), load(f(f"paint{i}.png")), load(f(f"flats{i}.png"))); groups.append(g)
        for k in range(16):
            off = wants[i] - compose(g, below)
            if not off.any(): break
            correct(g, off, 1 if k < 3 else .5 if k < 8 else .2)
    # layers, from the bottom up
    to = os.path.join(OUT, name + "_sorted"); shutil.rmtree(to, ignore_errors=True); os.makedirs(to); layers = []; at = [None] * n
    def add(title, pic, **more): layers.append({"id": len(layers) + 1, "name": title, "visible": True, "locked": False, "clip": False, "alphaLock": False, "opacity": 1, "blend": "NORMAL", **more}); return pic
    files = []
    for i, (title, _, _) in enumerate(plan["groups"]):
        for o in plan["over"]:
            if o["after"] == i: files.append((add(o["name"], o["file"], visible=o["visible"], opacity=o["opacity"], blend=o["blend"])))
        at[i] = len(layers); files += [add(f"{title}: colors", (i, "colors")), add(f"{title}: shading", (i, "shading"), clip=True, blend="MULTIPLY"), add(f"{title}: light", (i, "light"), clip=True, blend="ADD"), add(f"{title}: outlines", (i, "lines"))]
    for o in plan["over"]:
        if o["after"] == n: files.append(add(o["name"], o["file"], visible=o["visible"], opacity=o["opacity"], blend=o["blend"]))
    g = plan["guides"]; w, h = plan["w"], plan["h"]
    # what the outlines lie on stays selected: that is where one would try a color first
    json.dump({"name": plan["name"], "paper": plan["paper"], "grain": False, "nextLayerId": len(layers) + 1, "active": at[-1], "unseen": True, "view": {"cx": w / 2, "cy": h / 2, "zoom": .5, "angle": 0},
               "perspective": {"count": 0, "kept": g["kept"], "snap": False, "spacing": .5, "strength": g["strength"], "points": g["points"]}, "layers": layers}, open(os.path.join(to, "drawing.json"), "w"))
    shutil.copy(f("thumb.png"), to)
    def write():
        for l, x in zip(layers, files):
            p = os.path.join(to, f"{l['id']}.png")
            if isinstance(x, str): shutil.copy(f(x), p); continue
            q = groups[x[0]]; shade, light = tones(q); store(p, *{"colors": (q["basep"], q["ca"]), "shading": shade, "light": light, "lines": (q["L"], q["la"])}[x[1]])
    for turn in range(12):
        write(); done = os.path.join(OUT, name + "_check.done")
        if os.path.exists(done): os.remove(done)
        o = {"title": "check", "w": w, "h": h, "layers": [], "check": {"dir": to, "turn": turn}}; j = os.path.join(OUT, name + "_check.json"); open(j + ".part", "w").write(json.dumps(o)); os.replace(j + ".part", j); t = time.time()
        while not os.path.exists(done):
            time.sleep(.2)
            if time.time() - t > 200: raise SystemExit("no easel?")
        time.sleep(.1); text = open(done).read()
        if not text.startswith("ok"): raise SystemExit(text)
        off = [wants[i] - np.asarray(Image.open(os.path.join(to, f"check{at[i] + 3}.png")).convert("RGB")).astype(np.int32) for i in range(n)]; final = rgb("all.png") - np.asarray(Image.open(os.path.join(to, "check.png")).convert("RGB")).astype(np.int32)
        print(f"{name} {turn}: " + ", ".join(f"{plan['groups'][i][0]} max {abs(o).max()} in {(abs(o).max(2) > 0).mean() * 100:.3f}%" for i, o in enumerate(off)) + f", whole max {abs(final).max()} in {(abs(final).max(2) > 0).mean() * 100:.4f}%", flush=True)
        if not final.any(): break
        for i, o in enumerate(off):
            # what is under this group is not its fault
            if i and off[i - 1].any(): o = o - (off[i - 1] * (255 - load(f(f"group{i}.png"))[1])[..., None]) // 255
            if turn < 4: correct(groups[i], o, .4)
            else: catch(groups[i], o)
    os.remove(j)


for x in sys.argv[1:] or ["hall", "city", "florist"]: run(x)
