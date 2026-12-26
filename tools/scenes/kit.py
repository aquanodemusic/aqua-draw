"""A small easel for AquaDraw: collects strokes, lassos and gradients and writes them down for SceneTest to paint.

Everything is given in the units of a sketch; [Scene.k] says how many canvas pixels one of them is.
"""
import json, math, os, random, sys

OUT = os.environ.get("SCENES", os.path.join(os.path.dirname(os.path.abspath(__file__)), "out"))


def spline(pts, closed=False, step=3.0):
    """A soft curve through all points. A point with a third value stays a corner."""
    n = len(pts)
    if n < 3 and not closed:
        return [(p[0], p[1]) for p in pts]
    corner = [len(p) > 2 and bool(p[2]) for p in pts]
    out = []
    last = n if closed else n - 1

    def at(i):
        return pts[i % n] if closed else pts[max(0, min(n - 1, i))]

    for i in range(last):
        p1, p2 = at(i), at(i + 1)
        c1, c2 = corner[i % n], corner[(i + 1) % n]
        p0 = p1 if c1 or (not closed and i == 0) else at(i - 1)
        p3 = p2 if c2 or (not closed and i + 1 == n - 1) else at(i + 2)

        def d(a, b): return max(math.hypot(a[0] - b[0], a[1] - b[1]) ** .5, 1e-4)
        t01, t12, t23 = d(p0, p1), d(p1, p2), d(p2, p3)

        def tangent(k):
            m1 = p2[k] - p1[k]
            m2 = m1
            if p0 is not p1:
                m1 = (p1[k] - p0[k]) / t01 - (p2[k] - p0[k]) / (t01 + t12) + (p2[k] - p1[k]) / t12
                m1 *= t12
            if p3 is not p2:
                m2 = (p2[k] - p1[k]) / t12 - (p3[k] - p1[k]) / (t12 + t23) + (p3[k] - p2[k]) / t23
                m2 *= t12
            return m1, m2
        mx, my = tangent(0), tangent(1)
        l = math.hypot(p2[0] - p1[0], p2[1] - p1[1])
        m = max(1, int(l / step))
        for q in range(m):
            t = q / m
            a, b, c, e = 2*t**3 - 3*t*t + 1, t**3 - 2*t*t + t, -2*t**3 + 3*t*t, t**3 - t*t
            out.append((a*p1[0] + b*mx[0] + c*p2[0] + e*mx[1], a*p1[1] + b*my[0] + c*p2[1] + e*my[1]))
    if not closed:
        out.append((pts[-1][0], pts[-1][1]))
    return out


def lerp(a, b, t): return a + (b - a) * t
def mix(p, q, t): return (lerp(p[0], q[0], t), lerp(p[1], q[1], t))


def rgb(c): return tuple(int(c[i:i + 2], 16) for i in (1, 3, 5))
def hexa(c): return "#%02x%02x%02x" % tuple(max(0, min(255, round(v))) for v in c)
def blend(a, b, t): return hexa([lerp(x, y, t) for x, y in zip(rgb(a), rgb(b))])
def clear(c, a): return "#%02x%s" % (round(a * 255), c[1:])


def meet(a, b, c, d):
    """Where the line through a and b meets the one through c and d."""
    r = (b[0] - a[0], b[1] - a[1]); s = (d[0] - c[0], d[1] - c[1]); q = r[0]*s[1] - r[1]*s[0]
    t = ((c[0] - a[0])*s[1] - (c[1] - a[1])*s[0]) / q
    return a[0] + r[0]*t, a[1] + r[1]*t


class Layer:
    def __init__(self, scene, name, **more):
        self.scene, self.name, self.more, self.ops = scene, name, more, []
        self.dice = random.Random(name)

    # ------------------------------------------------ choosing where to paint
    def _poly(self, pts): return [round(v * self.scene.k, 2) for p in pts for v in (p[0], p[1])]

    def sel(self, *shapes, soft=False, way="", holes=False):
        """Lasso: each shape is a list of points; with soft, curves run through them."""
        self.ops.append(["sel", [self._poly(spline(s, True) if soft else s) for s in shapes], way, holes])
        return self

    def free(self): self.ops.append(["sel", None]); return self

    # ------------------------------------------------ paint
    def fill(self, color, o=1.0, at=None, reach=None, **more):
        """Pours a color over everything that is selected."""
        w, h = self.scene.w, self.scene.h
        if at is None: at, reach = (w / 2, h / 2), math.hypot(w, h) * 1.05
        k = self.scene.k; size = reach * k
        if size <= 1990: self.ops.append(["s", "round", color, round(size, 1), {"o": o, **more}, [round(at[0]*k, 1), round(at[1]*k, 1), 1]])
        else: self.ops.append(["s", "round", color, 1990, {"o": o}, [v for t in (0, .25, .5, .75, 1) for v in (round(w*k*t, 1), round(h*k/2, 1), 1)]])
        return self

    def shape(self, pts, color, soft=False, o=1.0, **more):
        """Lasso around it and fill. With line=True it counts as part of the outlines."""
        q = spline(pts, True) if soft else pts
        xs = [p[0] for p in q]; ys = [p[1] for p in q]; c = ((min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2)
        self.sel(q); self.fill(color, o, c, math.hypot(max(xs) - min(xs), max(ys) - min(ys)) * 1.03 + 6, **more); return self.free()

    def inside(self, outer, pts, color, soft=True, o=1.0):
        """Fills only what both shapes share, and leaves the outer one selected."""
        q = spline(pts, True) if soft else pts; xs = [p[0] for p in q]; ys = [p[1] for p in q]
        self.sel(outer); self.sel(q, way="and"); self.fill(color, o, ((min(xs) + max(xs)) / 2, (min(ys) + max(ys)) / 2), math.hypot(max(xs) - min(xs), max(ys) - min(ys)) * 1.03 + 6); return self.sel(outer)

    def grad(self, p0, p1, colors, at=None, round_=False, o=1.0):
        k = self.scene.k; g = {"c": colors, "l": [p0[0]*k, p0[1]*k, p1[0]*k, p1[1]*k]}
        if at: g["at"] = at
        if round_: g["round"] = True
        self.ops.append(["grad", g, o]); return self

    def tint(self, pts, p0, p1, colors, soft=False, **more):
        self.sel(pts, soft=soft); self.grad(p0, p1, colors, **more); return self.free()

    def lock(self, on=True): self.ops.append(["lock", on]); return self
    def tone(self, h=0, s=0, b=0): self.ops.append(["tone", h, s, b]); return self

    def s(self, pen, color, size, pts, press=None, **o):
        """A stroke. Points are (x, y) or (x, y, pressure); [press] is one value or a function of how far along."""
        k = self.scene.k; out = []; n = len(pts)
        if press is not None and callable(press):
            run = [0.0]
            for a, b in zip(pts, pts[1:]): run.append(run[-1] + math.hypot(b[0] - a[0], b[1] - a[1]))
            t = [r / max(run[-1], 1e-6) for r in run]
        for i, p in enumerate(pts):
            pr = p[2] if press is None and len(p) > 2 else 1 if press is None else press(t[i]) if callable(press) else press
            out += [round(p[0]*k, 2), round(p[1]*k, 2), round(max(0, min(1, pr)), 3)]
        if "level" in o: o["level"] = o["level"] * k
        if "mirror" in o: o["mirror"] = o["mirror"] * k
        self.ops.append(["s", pen, color, round(size * k, 2), o, out]); return self

    def c(self, pen, color, size, pts, press=None, **o): return self.s(pen, color, size, spline(pts), press, **o)
    def l(self, pen, color, size, x0, y0, x1, y1, p0=1, p1=None, n=8, **o):
        p1 = p0 if p1 is None else p1
        return self.s(pen, color, size, [(lerp(x0, x1, i/n), lerp(y0, y1, i/n), lerp(p0, p1, i/n)) for i in range(n + 1)], **o)

    def edge(self, pen, color, size, pts, closed=True, press=1, **o):
        """Draws along straight edges, one stroke each, so that corners stay sharp."""
        for a, b in zip(pts, pts[1:] + (pts[:1] if closed else [])): self.l(pen, color, size, a[0], a[1], b[0], b[1], press, **o)
        return self

    def json(self): return {"name": self.name, "ops": self.ops, **self.more}


def thin(a=.0, b=.0, mid=1.0, rise=.25):
    """Pressure that swells from [a] to [mid] and sinks to [b]."""
    def f(t):
        u = min(1, t / rise) if rise > 0 else 1; v = min(1, (1 - t) / rise) if rise > 0 else 1
        return min(lerp(a, mid, math.sin(u * math.pi / 2)), lerp(b, mid, math.sin(v * math.pi / 2)))
    return f


def fade(a=1.0, b=0.0, bend=1.0): return lambda t: lerp(a, b, t ** bend)


class Scene:
    def __init__(self, name, title, w, h, k, **more):
        self.name, self.title, self.w, self.h, self.k, self.more, self.layers = name, title, w, h, k, more, []

    def layer(self, name, **more):
        if "fill" in more: more["fill"]["l"] = [v * self.k for v in more["fill"]["l"]]
        l = Layer(self, name, **more); self.layers.append(l); return l

    def write(self, save=False):
        os.makedirs(OUT, exist_ok=True); o = {"title": self.title, "w": round(self.w*self.k), "h": round(self.h*self.k), "save": save, "layers": [l.json() for l in self.layers], **self.more}
        if "perspective" in o: o["perspective"] = {**o["perspective"], "points": [v * self.k for v in o["perspective"]["points"]]}
        f = os.path.join(OUT, self.name + ".json")
        for e in (".done",):
            if os.path.exists(f[:-5] + e): os.remove(f[:-5] + e)
        open(f + ".part", "w").write(json.dumps(o)); os.replace(f + ".part", f); print(self.name, sum(len(l.ops) for l in self.layers), "ops")


def wait(name, secs=280):
    import time
    f = os.path.join(OUT, name + ".done"); t = time.time()
    while not os.path.exists(f):
        if time.time() - t > secs: print("still painting"); return
        time.sleep(.2)
    time.sleep(.1); print(name, open(f).read())
