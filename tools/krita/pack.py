"""Packs brush tips from Krita's resource bundles (CC-0) for AquaDraw: one small WebP per tip, frames side by side,
and for thick paint a second row with light and shade.

    mkdir k4 rgba; unzip Krita_4_Default_Resources.bundle -d k4; unzip RGBA_brushes.bundle -d rgba
    python3 pack.py k4/brushes rgba/brushes ../../app/src/main/assets/tips
"""
import os, sys
import numpy as np
from PIL import Image
from tips import frames

# name: file, which frames, size of a frame, thick paint
TIPS = {
    "chalk": ("rock_pitted.gih", 4, 192), "roller": ("square_eroded.png", 1, 160), "charcoal": ("chalk_chisel_random.gih", 4, 160), "graphite": ("graphite_grain.gih", 5, 128),
    "streaks": ("chisel_streaks.png", 1, 150), "dense": ("bristles_circle_dense.png", 1, 192), "glaze": ("random_particles.png", 1, 192), "scratch": ("scratches_rough.gih", 4, 192),
    "creases": ("abominable_snowman.png", 1, 224), "pastel": ("oil_bristle.png", 1, 160),
    "thick": ("Craig_02.png", 1, 128, True), "impasto": ("RGBA anim 01.gih", 5, 178, True), "rake": ("DA_RGBA bluegreen_small1.png", 1, 122, True), "rock": ("Mountain_Brush_01.png", 1, 256, True),
    "blots": ("watercolor.gih", 5, 192), "eroded": ("circle_hard_eroded.gih", 3, 192), "knife": ("chisel_knife.gbr", 1, 160),
    "grass": ("grass.gih", 6, 192), "patch": ("grass_patch.gih", 4, 128), "herbs": ("random-vegetal.gih", 3, 169), "bamboo": ("bamboo_leaves_random.gih", 3, 169), "twigs": ("leaves.png", 1, 224), "tufts": ("vegetal_stylised.gih", 5, 128),
    "peaks": ("mountains_distant.gih", 4, 224), "snow": ("snow.gih", 3, 112), "smoke": ("smoke.png", 1, 160),
    "brick": ("brick.gih", 3, 168), "crackle": ("crackles.gbr", 1, 128), "spines": ("spines.png", 1, 256), "scales": ("scales.png", 1, 224), "crag": ("rock_light.gih", 5, 192), "scrape": ("rock_scraped.gih", 4, 192), "floor": ("floor.gih", 4, 192),
    "splats": ("splats_large.gih", 5, 192), "hearts": ("hearts.gih", 7, 96), "mecha": ("shapes_mech_random.gih", 12, 144), "blobs": ("shapes_round_random.gih", 9, 128), "spikes": ("shapes_spiked_random.gih", 8, 128), "stars": ("starfield.png", 1, 169),
}


def main():
    dirs, out = sys.argv[1:-1], sys.argv[-1]; os.makedirs(out, exist_ok=True); total = 0
    for name, (file, count, size, *thick) in TIPS.items():
        path = next(os.path.join(d, file) for d in dirs if os.path.exists(os.path.join(d, file)))
        fs = [f for f in frames(path, not thick) if (f[0] > .3).sum() > 20]; count = min(count, len(fs)); fs = [fs[i * len(fs) // count] for i in range(count)]
        # the part all frames use, made square, so that the pen's width is what one sees
        h = max(a.shape[0] for a, _ in fs); w = max(a.shape[1] for a, _ in fs); s = max(h, w)
        def square(a, fill):
            b = np.full((s, s), fill, float); y = (s - a.shape[0]) // 2; x = (s - a.shape[1]) // 2; b[y:y + a.shape[0], x:x + a.shape[1]] = a; return b
        fs = [(square(a, 0), square(l, .5)) for a, l in fs]
        used = np.max([a for a, _ in fs], axis=0) > .08; ys, xs = np.where(used.any(1))[0], np.where(used.any(0))[0]
        cy, cx = (ys[0] + ys[-1] + 1) / 2, (xs[0] + xs[-1] + 1) / 2; r = max(ys[-1] + 1 - ys[0], xs[-1] + 1 - xs[0]) / 2 * 1.02
        box = (cx - r, cy - r, cx + r, cy + r); n = min(size, round(2 * r)); n += n % 2; edge = 2
        def small(a, fill):
            # with a clear margin, so that nothing is cut off hard when the print is turned
            i = Image.fromarray(np.uint8(a * 255 + .5)).transform((n - 2 * edge, n - 2 * edge), Image.EXTENT, box, Image.BICUBIC, fillcolor=int(fill * 255)) if 2 * r <= size * 1.05 else Image.fromarray(np.uint8(np.pad(a, s // 2, constant_values=fill) * 255 + .5)).resize((n - 2 * edge,) * 2, Image.LANCZOS, tuple(v + s // 2 for v in box))
            o = Image.new("L", (n, n), int(fill * 255)); o.paste(i, (edge, edge)); return o
        sheet = Image.new("L", (n * count, n * (2 if thick else 1)))
        for i, (a, l) in enumerate(fs):
            sheet.paste(small(a, 0), (i * n, 0))
            if thick:
                mean = (a * l).sum() / a.sum(); l = np.where(a > .02, l, mean); lo, hi = np.percentile(l[a > .3], (2, 98)); l = np.clip(.5 + (l - mean) / max(hi - mean, mean - lo) * .5, 0, 1)
                sheet.paste(small(l, .5), (i * n, n))
        f = os.path.join(out, name + ".webp"); sheet.convert("RGB").save(f, quality=62, method=6); total += os.path.getsize(f); print(name, count, n, os.path.getsize(f))
    print("all together", total)


if __name__ == "__main__": main()
