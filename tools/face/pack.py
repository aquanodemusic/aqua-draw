"""
Cuts the heads out of two avatars and packs them small, for the face helper.

    python3 tools/face/pack.py HairSample_Female.vrm HairSample_Male.vrm app/src/main/assets

The avatars are samples of VRoid Studio by pixiv, which are free to use under CC0 1.0; the file says so itself, and so does
https://vroid.pixiv.help/hc/en-us/articles/4402614652569. A copy of both lies in https://github.com/madjin/vrm-samples, in
the folder vroid/beta. Needs numpy and Pillow. The app makes the skin finer while loading, see Heads in engine/Face.kt.
"""
import io, json, struct, sys
import numpy as np
from PIL import Image, ImageFilter

PARTS = {'Face_00_SKIN': 0, 'EyeWhite': 1, 'FaceEyeline': 2, 'FaceEyelash': 3, 'FaceBrow': 4, 'EyeIris': 5, 'FaceMouth': 7}; NECK = 8
MOODS = ['ALL_Fun', 'ALL_Joy', 'ALL_Angry', 'ALL_Sorrow', 'ALL_Surprised', 'EYE_Close_L', 'EYE_Close_R', 'MTH_Up', 'MTH_A', 'MTH_I', 'MTH_U', 'MTH_E', 'MTH_O']
TURN = np.array([-1, 1, -1]); FINE = 1e5   # x to the viewer's right, y up, z to the viewer; in hundredths of a millimetre


class Avatar:
    def __init__(self, path):
        b = open(path, 'rb').read(); n = struct.unpack('<I', b[12:16])[0]; self.j = json.loads(b[20:20 + n]); self.b = b[20 + n + 8:]
        if self.j['extensions']['VRM']['meta']['licenseName'] != 'CC0': raise SystemExit(path + ' is not under CC0')

    def data(self, i):
        a = self.j['accessors'][i]; v = self.j['bufferViews'][a['bufferView']]; t = {5126: '<f4', 5123: '<u2', 5125: '<u4', 5121: 'u1'}[a['componentType']]; n = {'SCALAR': 1, 'VEC2': 2, 'VEC3': 3, 'VEC4': 4}[a['type']]
        return np.frombuffer(self.b, t, a['count'] * n, v.get('byteOffset', 0) + a.get('byteOffset', 0)).reshape(-1, n).astype(float if t == '<f4' else int)

    def mesh(self, name): return next(m for m in self.j['meshes'] if name in m['name'])['primitives']
    def name(self, p): return self.j['materials'][p['material']]['name']

    def picture(self, p):
        t = self.j['materials'][p['material']]['pbrMetallicRoughness']['baseColorTexture']['index']; v = self.j['bufferViews'][self.j['images'][self.j['textures'][t]['source']]['bufferView']]; o = v.get('byteOffset', 0)
        return Image.open(io.BytesIO(self.b[o:o + v['byteLength']])).convert('RGBA')

    def bone(self, name):
        nodes = self.j['nodes']; up = {c: k for k, n in enumerate(nodes) for c in n.get('children', [])}; i = next(k for k, n in enumerate(nodes) if n['name'] == name); p = np.zeros(3)
        while i is not None: p = p + nodes[i].get('translation', [0, 0, 0]); i = up.get(i)
        return p


def steps(a): a = np.asarray(a).astype(np.int64); return np.diff(a, prepend=0)
def short(a): return (np.asarray(a).astype(np.int64) & 0xFFFF).astype('>u2').tobytes()


def head(a):
    face = a.mesh('Face'); body = a.mesh('Body'); P = a.data(face[0]['attributes']['POSITION']); U = a.data(face[0]['attributes']['TEXCOORD_0']); B = a.data(body[0]['attributes']['POSITION']); chin = P[:, 1].min(); tri = {}
    for p in face:
        for k, v in PARTS.items():
            if k in a.name(p): tri.setdefault(v, []).append(a.data(p['indices']).reshape(-1, 3))
    # the back of the head is a piece of the body, and so is the neck
    neck = a.data(body[0]['indices']).reshape(-1, 3); c = B[neck].mean(1); neck = neck[(c[:, 1] > chin - .10) & (abs(c[:, 0]) < .125)]
    tri[0].append(a.data(body[3]['indices']).reshape(-1, 3) + len(P)); tri[NECK] = [neck + len(P)]; tri = {k: np.concatenate(v) for k, v in sorted(tri.items())}
    Q = np.concatenate([P, B]) * TURN; W = np.concatenate([U, np.zeros((len(B), 2))]); used = np.unique(np.concatenate(list(tri.values()))); to = np.full(len(Q), -1); to[used] = np.arange(len(used)); mid = np.array([0, (Q[used, 1].max() + chin) / 2, 0]); Q = (Q - mid)[used]; W = W[used]
    tri = {k: to[t] for k, t in tri.items()}; part = np.zeros(len(Q), int)
    for k, t in tri.items(): part[t] = k

    # where things are
    x, y, z = Q.T; skin = part == 0
    def box(k, side=0): s = (part == k) & (x * side >= 0 if side else True); return Q[s].min(0), Q[s].max(0)
    eye = [np.mean(box(1, s), 0) for s in (-1, 1)]; iris = box(5, 1); level = eye[0][1]; low = y[skin & (z > .02)].min(); nose = max(Q[skin & (abs(x) < .004) & (y < level)], key=lambda q: q[2])
    inside = Q[(part == 7) & (abs(x) < .003)]; lips = [q for q in Q[skin & (abs(x) < .003) & (z > .03) & (y < nose[1] - .008) & (y > low + .012)] if len(inside) and np.hypot(inside[:, 1] - q[1], inside[:, 2] - q[2]).min() < .0025]
    lips = min(lips, key=lambda q: abs(q[1] - (nose[1] + low) / 2)) if lips else np.array([0, (np.mean(box(7), 0)[1] + nose[1]) / 2, 0])
    s = skin & (abs(y - level) < .02) & (z > .03) & (abs(x) < .06); curve = max(0, -np.polyfit(x[s] ** 2, z[s], 1)[0]); wide = abs(x[skin]).max(); ear = Q[skin & (abs(x) > wide * .86)].mean(0); above = skin & (y > level + .03)
    brow = np.mean(box(4), 0)[1]; back = z[skin].min(); front = z[above & (abs(x) < .01)].max(); bones = [a.bone(n) * TURN - mid for n in ('J_Adj_L_FaceEye', 'J_Adj_R_FaceEye')]; bones.sort(key=lambda q: q[0])
    marks = [*eye[0], *eye[1], (iris[1][0] - iris[0][0]) / 2, (iris[1][1] - iris[0][1]) / 2, low, *nose, y[skin].max(), back, front, lips[1], curve, wide, ear[1], abs(x[above]).max(), brow, *bones[0], *bones[1]]
    out = struct.pack('>%df' % len(marks), *marks) + struct.pack('>H', len(Q))
    for c in range(3): out += short(steps(np.round(Q[:, c] * FINE)))
    for c in range(2): out += short(steps(np.round(W[:, c].clip(0, 1) * 65535)))
    out += struct.pack('>B', len(tri))
    for k, t in tri.items(): t = t[np.argsort(t[:, 0], kind='stable')]; out += struct.pack('>BH', k, len(t)) + short(steps(t[:, 0])) + short(t[:, 1] - t[:, 0]) + short(t[:, 2] - t[:, 0])
    names = [n.split('Fcl_')[-1] for n in face[0]['extras']['targetNames']]
    for m in MOODS:
        d = np.concatenate([a.data(face[0]['targets'][names.index(m)]['POSITION']), np.zeros_like(B)])[used] * TURN; i = np.where(abs(d).max(1) > 1e-4)[0]; out += struct.pack('>H', len(i)) + short(steps(i))
        for c in range(3): out += short(np.round(d[i, c] * FINE))
    print(len(Q), 'points,', sum(map(len, tri.values())), 'triangles,', len(out), 'bytes,', len(marks), 'marks'); return out


def ink(avatars):
    """What is painted on the skin, lashes, brows and irises: red says how dark, green how solid."""
    A = Image.new('RGB', (1024, 1152)); none = lambda s, v=0: Image.new('L', s, v)
    for n, a in enumerate(avatars):
        for p in a.mesh('Face'):
            m = a.name(p); im = a.picture(p); gray = im.convert('RGB').convert('L'); solid = im.getchannel('A')
            if 'Face_00_SKIN' in m:   # the fine marks of nose and mouth, and only those
                g = np.asarray(gray, float); d = ((np.asarray(gray.filter(ImageFilter.GaussianBlur(14)), float) - g - 7) / 40).clip(0, 1); d[int(.5 * 1024):int(.62 * 1024)] = 0
                c = Image.fromarray((d * 255).astype(np.uint8)).crop((307, 430, 717, 840)).resize((512, 512), Image.BICUBIC); A.paste(Image.merge('RGB', (c, none(c.size, 255), none(c.size))), (n * 512, 0))
            for k, row in (('FaceEyeline', 512), ('FaceEyelash', 640), ('FaceBrow', 768)):
                if k in m: c = solid.resize((512, 128), Image.LANCZOS); A.paste(Image.merge('RGB', (c, c, none(c.size))), (n * 512, row))
            if 'EyeIris' in m: c = Image.fromarray(255 - np.asarray(gray)).resize((512, 256), Image.LANCZOS); A.paste(Image.merge('RGB', (c, solid.resize(c.size, Image.LANCZOS), none(c.size))), (n * 512, 896))
    return A


if __name__ == '__main__':
    avatars = [Avatar(p) for p in sys.argv[1:-1]]
    with open(sys.argv[-1] + '/face.bin', 'wb') as f: f.write(b'FACE' + struct.pack('>B', len(avatars)) + b''.join(map(head, avatars)))
    ink(avatars).save(sys.argv[-1] + '/face.webp', quality=86, method=6)
