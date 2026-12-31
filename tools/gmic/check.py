"""Runs every filter of filters.json once with the values it starts with, and notes how it went.

    python3 check.py filters.json commands.gmic ./check picture.png result.json [folder for pictures] [seconds]

./check is bridge.cpp and gmic.cpp compiled for this computer with -DAQUA_CHECK, see build.sh.
"""
import json, os, subprocess, sys, tempfile, time
from concurrent.futures import ThreadPoolExecutor
from PIL import Image


def quoted(s): return '"' + s.replace("\\", "\\\\").replace('"', '\\"') + '"'


def argument(p):
    t, v = p["t"], p["v"]
    if t in ("text", "file"): return quoted(v)
    if t in ("color", "point"): return ",".join("%g" % x for x in v)
    if t in ("int", "float", "bool", "choice", "button"): return "%g" % v
    return v


def main():
    folders = json.load(open(sys.argv[1])); cmds, check, pic, result = sys.argv[2:6]
    shots = sys.argv[6] if len(sys.argv) > 6 else None; limit = float(sys.argv[7]) if len(sys.argv) > 7 else 60
    im = Image.open(pic).convert("RGBA"); raw = tempfile.mktemp(); open(raw, "wb").write(im.convert("RGBa").tobytes())

    def one(x):
        i, f = x; home = tempfile.mkdtemp(); out = os.path.join(home, "out"); t = time.time()
        line = f["c"] + (" " + ",".join(map(argument, f["p"])) if f["p"] else "")
        try: r = subprocess.run([check, cmds, home, raw, str(im.width), str(im.height), out, line], capture_output=True, timeout=limit, errors="replace")
        except subprocess.TimeoutExpired: return dict(ok=False, ms=int(limit * 1000), why="too slow")
        l = [a for a in r.stdout.split("\n") if a.startswith(("ok\t", "bad\t"))]
        if not l: return dict(ok=False, ms=int((time.time() - t) * 1000), why="crashed %d %s" % (r.returncode, r.stderr[-200:]))
        a = l[0].split("\t"); d = dict(ok=a[0] == "ok", ms=int(a[1]), w=int(a[2]), h=int(a[3]), why=a[4])
        if d["ok"]:
            o = Image.frombytes("RGBa", (d["w"], d["h"]), open(out, "rb").read()); d["same"] = o.size == im.size and o.tobytes() == im.convert("RGBa").tobytes(); d["empty"] = o.getchannel("a").getextrema()[1] == 0
            if shots: o.convert("RGBA").save(os.path.join(shots, "%03d.png" % i))
        return d

    flat = [f for g in folders for f in g["f"]]
    with ThreadPoolExecutor(os.cpu_count()) as e: res = list(e.map(one, enumerate(flat)))
    json.dump([dict(name=f["n"], cmd=f["c"], **r) for f, r in zip(flat, res)], open(result, "w"), indent=0)
    print(sum(r["ok"] for r in res), "of", len(res), "work")


if __name__ == "__main__": main()
