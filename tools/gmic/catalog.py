"""Reads what G'MIC says about its filters (the #@gui lines of gmic_stdlib.gmic, which G'MIC-Qt builds its dialogs from).

    python3 catalog.py gmic_stdlib.gmic out_dir

writes out_dir/filters.json, the list AquaDraw shows, and out_dir/commands.gmic, the commands themselves without any comments.
"""
import html, json, re, sys

# Not about pictures, or in need of things AquaDraw does not have: several layers or frames at once, a mouse, a window, the internet.
SKIP_FOLDERS = {"About", "Layers", "Sequences"}
SKIP = {
    # want a second layer
    "Drawn Montage", "Montage", "Stylize", "CLUT from After - Before Layers", "Transfer Colors [Multi]", "Morph [Interactive]", "Blend [Average All]",
    # want a window and a mouse of their own
    "Colorize [Interactive]", "Color Mask [Interactive]", "Curves", "Extract Foreground [Interactive]", "Warp [Interactive]", "Games & Demos",
    # fetch large files from the internet, which AquaDraw never uses
    "Color Presets", "Simulate Film", "Add Grain", "Light Leaks", "Generate Random Portrait", "Denoise [CNN]", "Upscale [CNN2x]", "Visible Watermark", "Quick Copyright",
    # read or write files, or make something that is no picture to look at
    "Apply External CLUT", "Apply From CLUT Set", "Customize CLUT", "Colormap", "Decompose Channels", "Channels to Layers", "Export RGB-565 File", "Import RGB-565 File", "Import Data",
    "Intarsia", "Sample Image", "Pack Sprites", "Fourier Watermark", "Solve Maze", "Make Seamless [Patch-Based]",
    "Custom Code [Full]", "Custom Code [Global]", "Custom Code [Local]", "Red-Eye Attenuation",
    # takes minutes even on a computer
    "Smooth [Patch-PCA]",
    # one stroke in AquaDraw, or its own way of doing it
    "Upscale [DCCI2x]", "Upscale [Diffusion]", "Upscale [Scale2x]", "Zoom",
}
# Two slips in G'MIC 4.1.1: a value fewer is handed on than there are names for
MEND = [("mirror,boundary,ocenterx,ocentery=${1-11}", "mirror,boundary,ocenterx,ocentery=${1-12}"), ('=$1,"$2",${3-20}', '=$1,"$2",${3-21}')]
OPEN = {"(": ")", "[": "]", "{": "}"}
TYPES = "bool|button|choice|color|const|filein|fileout|file|float|folder|int|link|note|point|separator|text|value"
HEAD = re.compile(r"^\s*(?:,\s*)?([^=]*?)\s*=\s*[~_]*(" + TYPES + r")\s*([(\[{])", re.S)


def clean(s):
    s = html.unescape(re.sub(r"<[^>]*>", "", s)).replace("\\n", " ").replace('\\"', '"')
    return re.sub(r"\s+", " ", s).strip()


def split(s):
    """Splits at commas, but not inside quotes."""
    out, cur, quoted, i = [], "", False, 0
    while i < len(s):
        c = s[i]
        if c == "\\" and i + 1 < len(s): cur += s[i:i + 2]; i += 2; continue
        if c == '"': quoted = not quoted
        if c == "," and not quoted: out.append(cur.strip()); cur = ""
        else: cur += c
        i += 1
    out.append(cur.strip())
    return out


def unquote(s):
    s = s.strip()
    return s[1:-1] if len(s) > 1 and s[0] == s[-1] == '"' else s


def parameters(text, about):
    out = []
    while text.strip(" ,\t\n"):
        m = HEAD.match(text)
        if not m: raise ValueError("cannot read: " + text[:80].replace("\n", " "))
        name, kind, end = clean(m[1]), m[2], text.find(OPEN[m[3]], m.end())
        if end < 0: raise ValueError("does not end: " + name)
        body, rest = text[m.end():end], text[end + 1:]
        v = re.match(r"_([012])[*+-]?", rest); seen = 2 if not v else int(v[1]); rest = rest[v.end():] if v else rest
        text = rest
        if kind == "note" and name == "Description" and not out: about.append(re.sub(r"^Description: ?", "", clean(unquote(body.strip()))))
        if kind in ("note", "separator", "link"): continue
        a = split(body)
        q = {"t": kind, "n": name}
        if seen != 2: q["h"] = 1
        if kind in ("int", "float"): q.update(v=float(a[0]), a=float(a[1]), b=float(a[2]))
        elif kind == "bool": q["v"] = 1 if a[0] in ("1", "true") else 0
        elif kind == "button": q["v"] = 0; q["h"] = 1
        elif kind == "choice":
            q["v"] = 0
            if a and re.fullmatch(r"\d+", a[0]): q["v"] = int(a.pop(0))
            q["o"] = [clean(unquote(x)) for x in a]
        elif kind == "color":
            if a[0].startswith("#"): x = a[0][1:]; a = [str(int(x[i:i + 2], 16)) for i in range(0, len(x), 2)]
            q["v"] = [int(float(x)) for x in a]
        elif kind == "text":
            if len(a) > 1 and a[0] in ("0", "1"): a.pop(0)
            q["v"] = unquote(",".join(a))
        elif kind in ("const", "value"): q["v"] = unquote(body); q["t"] = "value"; q["h"] = 1
        elif kind == "point": q["v"] = [float(a[0]) if a[0] else 50, float(a[1]) if len(a) > 1 and a[1] else 50]
        else: q["v"] = unquote(a[-1]) if a else ""; q["t"] = "file"
        out.append(q)
    return out


def read(path):
    lines = open(path, encoding="utf8", errors="replace").read().split("\n")
    folders, cur, raw = [], None, None
    more = False
    for l in lines:
        m = re.match(r"^\s*#@gui[ ](.*)$", l)
        if not m:
            # the text of a note may run on over plain comment lines
            if raw is not None and more: raw["p"] += "\n" + l.lstrip("# ")
            more = more and l.endswith("\\"); continue
        more = l.endswith("\\")
        s = m[1]
        if s.startswith(":"):
            if raw is not None: raw["p"] += "\n" + s[1:]
            continue
        raw = None
        f = re.match(r"^([^:]+?)\s*:\s*(.*)$", s)
        if not f:
            # deeper folders ("Silhouettes / Nature") count as the one they lie in
            n = clean(s.lstrip("_"))
            if n and s.startswith("____"): cur = [n, []]; folders.append(cur)
            continue
        raw = {"n": clean(f[1].lstrip("_")), "c": f[2].split(",")[0].strip(), "p": ""}
        if cur: cur[1].append(raw)
    return lines, folders


def main():
    lines, folders = read(sys.argv[1]); out = sys.argv[2]; res = []
    for name, all_ in folders:
        if name in SKIP_FOLDERS: continue
        fs = []
        for f in all_:
            if f["c"] in ("_none_", "") or f["n"] in SKIP: continue
            text = re.sub(r"\\\n", "\n", f["p"])
            about = []
            try: p = parameters(text, about)
            except Exception as e: print("left out", name, "/", f["n"], e, file=sys.stderr); continue
            fs.append({"n": f["n"], "c": f["c"], "d": about[0].strip(' "') if about else "", "p": p})
        if fs: res.append({"n": name, "f": fs})
    json.dump(res, open(out + "/filters.json", "w"), ensure_ascii=False, separators=(",", ":"))
    text = "\n".join(l.rstrip() for l in lines if l.strip() and not l.startswith("#")) + "\n"
    for a, b in MEND:
        if text.count(a) == 1: text = text.replace(a, b)
        else: print("nothing to mend any more:", a, file=sys.stderr)
    open(out + "/commands.gmic", "w").write(text)
    unknown = SKIP - {f["n"] for _, all_ in folders for f in all_}
    if unknown: print("not there any more:", unknown, file=sys.stderr)
    print(sum(len(x["f"]) for x in res), "filters in", len(res), "folders")


if __name__ == "__main__": main()
