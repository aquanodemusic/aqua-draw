"""Reads the brush tips Krita comes with: .gbr, .gih, .png. Each frame becomes (how much paint, how light), both 0..1."""
import io, struct
import numpy as np
from PIL import Image


def picture(a, as_mask):
    """[a] is h x w x 4, 0..1. Either its dark parts are paint, or its cover is paint and its colors are light and shade."""
    l = a[..., 0] * .299 + a[..., 1] * .587 + a[..., 2] * .114
    return (a[..., 3] * (1 - l), np.full(l.shape, .5)) if as_mask else (a[..., 3], l)


def gbr(b, at=0, as_mask=True):
    head, ver, w, h, n = struct.unpack(">5I", b[at:at + 20]); i = at + head
    d = np.frombuffer(b, np.uint8, w * h * n, i).reshape(h, w, n) / 255.
    f = (d[..., 0], np.full((h, w), .5)) if n == 1 else picture(d, as_mask)
    return f, i + w * h * n


def frames(path, as_mask=True):
    b = open(path, "rb").read()
    if path.endswith(".gih"):
        i = b.index(b"\n") + 1; j = b.index(b"\n", i); count = int(b[i:j].split()[0]); i = j + 1; out = []
        while len(out) < count and i < len(b) - 28: f, i = gbr(b, i, as_mask); out.append(f)
        return out
    if path.endswith(".gbr"): return [gbr(b, 0, as_mask)[0]]
    return [picture(np.asarray(Image.open(io.BytesIO(b)).convert("RGBA")) / 255., as_mask)]
