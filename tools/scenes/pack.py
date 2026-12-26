"""Packs the sorted layers of a scene (python3 hall.py --save, then python3 split.py hall) into app/src/main/assets/examples, exact to the pixel."""
import io, os, sys, zipfile
from PIL import Image

OUT = os.environ.get("SCENES", os.path.join(os.path.dirname(os.path.abspath(__file__)), "out"))
INTO = os.path.join(os.path.dirname(os.path.abspath(__file__)), "../../app/src/main/assets/examples"); os.makedirs(INTO, exist_ok=True)
for name in sys.argv[1:] or ["hall", "city", "florist"]:
    src = os.path.join(OUT, name + "_sorted"); to = os.path.join(INTO, name + ".zip")
    with zipfile.ZipFile(to, "w", zipfile.ZIP_STORED) as z:
        for f in sorted(os.listdir(src)):
            p = os.path.join(src, f)
            if f == "drawing.json": z.write(p, f, zipfile.ZIP_DEFLATED); continue
            if not f.endswith(".png") or f.startswith("check"): continue
            im = Image.open(p); b = io.BytesIO()
            if f == "thumb.png": im.convert("RGB").save(b, "JPEG", quality=90); z.writestr("thumb.jpg", b.getvalue()); continue
            im.save(b, "WEBP", lossless=True, quality=100, method=6); z.writestr(f[:-4] + ".webp", b.getvalue()); print("  ", f, im.size, len(b.getvalue()) // 1024, "KB")
    print(name, os.path.getsize(to) // 1024, "KB")
