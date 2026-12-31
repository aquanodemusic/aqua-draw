/*
 * What AquaDraw.exe carries inside: Java and the libraries that draw. Windows can start libraries only from files, so the
 * first start lays them down in a folder of their own, and every later one finds them there.
 *
 * The parts are a tar archive, packed with LZMA (xz --format=lzma). In front of it are its CRC-32 and its size.
 */
#include <windows.h>
#include <stdio.h>

typedef struct { const BYTE *p, *end; UINT32 range, code; } Coder;
typedef UINT16 Prob;
typedef struct { Prob choice, more, low[16][8], mid[16][8], high[256]; } Lengths;
typedef struct { Prob match[12][16], rep[12], rep0[12], rep1[12], rep2[12], twice[12][16], slot[4][64], special[128], align[16]; Lengths len, again; } Model;

static inline void next(Coder *c) { if (c->range < 1u << 24) { c->range <<= 8; c->code = c->code << 8 | (c->p < c->end ? *c->p++ : 0); } }
static inline unsigned bit(Coder *c, Prob *p) {
    UINT32 b = (c->range >> 11) * *p; unsigned v = c->code >= b;
    if (v) { c->range -= b; c->code -= b; *p -= *p >> 5; } else { c->range = b; *p += (2048 - *p) >> 5; }
    next(c); return v;
}
static unsigned tree(Coder *c, Prob *p, int bits) { unsigned m = 1; for (int i = 0; i < bits; i++) m = m << 1 | bit(c, p + m); return m - (1u << bits); }
static unsigned back(Coder *c, Prob *p, int bits) { unsigned m = 1, v = 0; for (int i = 0; i < bits; i++) { unsigned b = bit(c, p + m); m = m << 1 | b; v |= b << i; } return v; }
static unsigned length(Coder *c, Lengths *l, unsigned at) { if (!bit(c, &l->choice)) return tree(c, l->low[at], 3); if (!bit(c, &l->more)) return 8 + tree(c, l->mid[at], 3); return 16 + tree(c, l->high, 8); }
static UINT32 distance(Coder *c, Model *m, unsigned len) {
    unsigned s = tree(c, m->slot[len < 4 ? len : 3], 6); if (s < 4) return s;
    int n = (s >> 1) - 1; UINT32 d = (2 | (s & 1)) << n; if (s < 14) return d + back(c, m->special + d - s, n);
    UINT32 r = 0; for (int i = 0; i < n - 4; i++) { c->range >>= 1; c->code -= c->range; UINT32 t = 0 - (c->code >> 31); c->code += c->range & t; next(c); r = (r << 1) + t + 1; }
    return d + (r << 4) + back(c, m->align, 4);
}

static BOOL lzma(const BYTE *in, size_t n, BYTE *out, size_t size, void (*tell)(int)) {
    if (n < 18 || in[0] >= 225) return FALSE; int lc = in[0] % 9, lp = in[0] / 9 % 5, pb = in[0] / 45; in += 13; n -= 13; if (in[0]) return FALSE;
    size_t probs = (size_t) 0x300 << (lc + lp); Prob *lit = malloc(probs * sizeof(Prob)); Model *m = malloc(sizeof *m); if (!lit || !m) { free(lit); free(m); return FALSE; }
    for (size_t i = 0; i < probs; i++) lit[i] = 1024; for (size_t i = 0; i < sizeof *m / sizeof(Prob); i++) ((Prob *) m)[i] = 1024;
    Coder k = {in + 5, in + n, ~0u, (UINT32) in[1] << 24 | in[2] << 16 | in[3] << 8 | in[4]}, *c = &k; size_t pos = 0, told = 0; UINT32 r0 = 0, r1 = 0, r2 = 0, r3 = 0; unsigned state = 0; BOOL ok = FALSE;
    for (;;) {
        if (pos - told >= 1 << 20) { told = pos; tell((int) (pos * 60 / size)); }
        unsigned at = pos & ((1 << pb) - 1), len;
        if (!bit(c, &m->match[state][at])) {
            if (pos >= size) break; unsigned was = pos ? out[pos - 1] : 0, s = 1; Prob *q = lit + (size_t) 0x300 * (((pos & ((1 << lp) - 1)) << lc) + (was >> (8 - lc)));
            if (state >= 7) { unsigned o = out[pos - r0 - 1]; do { unsigned a = o >> 7 & 1, b; o <<= 1; b = bit(c, q + ((1 + a) << 8) + s); s = s << 1 | b; if (a != b) break; } while (s < 256); }
            while (s < 256) s = s << 1 | bit(c, q + s);
            out[pos++] = (BYTE) s; state = state < 4 ? 0 : state < 10 ? state - 3 : state - 6; continue;
        }
        if (bit(c, &m->rep[state])) {
            if (!pos) break;
            if (!bit(c, &m->rep0[state])) { if (!bit(c, &m->twice[state][at])) { if (r0 >= pos || pos >= size) break; state = state < 7 ? 9 : 11; out[pos] = out[pos - r0 - 1]; pos++; continue; } }
            else { UINT32 d; if (!bit(c, &m->rep1[state])) d = r1; else { if (!bit(c, &m->rep2[state])) d = r2; else { d = r3; r3 = r2; } r2 = r1; } r1 = r0; r0 = d; }
            len = length(c, &m->again, at); state = state < 7 ? 8 : 11;
        } else {
            r3 = r2; r2 = r1; r1 = r0; len = length(c, &m->len, at); state = state < 7 ? 7 : 10; r0 = distance(c, m, len);
            if (r0 == 0xFFFFFFFF) { ok = pos == size; break; }   /* the mark at the end */
        }
        len += 2; if (r0 >= pos || len > size - pos) break;
        const BYTE *from = out + pos - r0 - 1; BYTE *to = out + pos; pos += len; do *to++ = *from++; while (--len);
    }
    free(lit); free(m); return ok;
}

static UINT32 crc(const BYTE *p, size_t n) { UINT32 t[256], c = ~0u; for (UINT32 i = 0; i < 256; i++) { UINT32 v = i; for (int k = 0; k < 8; k++) v = v & 1 ? v >> 1 ^ 0xEDB88320 : v >> 1; t[i] = v; } while (n--) c = c >> 8 ^ t[(c ^ *p++) & 255]; return ~c; }

/* Removes a folder with everything in it. */
void sweep(const wchar_t *dir) {
    wchar_t p[4200]; WIN32_FIND_DATAW f; swprintf(p, 4200, L"%ls\\*", dir); HANDLE h = FindFirstFileW(p, &f);
    if (h != INVALID_HANDLE_VALUE) { do { if (!wcscmp(f.cFileName, L".") || !wcscmp(f.cFileName, L"..")) continue; swprintf(p, 4200, L"%ls\\%ls", dir, f.cFileName); if (f.dwFileAttributes & FILE_ATTRIBUTE_DIRECTORY && !(f.dwFileAttributes & FILE_ATTRIBUTE_REPARSE_POINT)) sweep(p); else { SetFileAttributesW(p, FILE_ATTRIBUTE_NORMAL); DeleteFileW(p); } } while (FindNextFileW(h, &f)); FindClose(h); }
    RemoveDirectoryW(dir);
}

/* Lays all parts down in [dir]. False when they are damaged, or when there is no room. */
BOOL unpack(const BYTE *p, size_t n, const wchar_t *dir, void (*tell)(int)) {
    UINT32 sum, size; if (n < 8) return FALSE; memcpy(&sum, p, 4); memcpy(&size, p + 4, 4); BYTE *a = VirtualAlloc(NULL, size, MEM_COMMIT | MEM_RESERVE, PAGE_READWRITE); if (!a) return FALSE;
    BOOL ok = lzma(p + 8, n - 8, a, size, tell) && crc(a, size) == sum; CreateDirectoryW(dir, NULL);
    for (size_t at = 0; ok && at + 512 <= size && a[at]; ) {
        char name[101]; memcpy(name, a + at, 100); name[100] = 0; size_t long_ = strtoul((char *) a + at + 124, NULL, 8); char kind = a[at + 156]; at += 512;
        wchar_t to[4200]; int k = swprintf(to, 4200, L"%ls\\%hs", dir, name); for (wchar_t *c = to; *c; c++) if (*c == L'/') *c = L'\\'; if (k > 0 && to[k - 1] == L'\\') to[k - 1] = 0;
        if (strstr(name, "..")) ok = FALSE;
        else if (kind == '5') CreateDirectoryW(to, NULL);
        else { DWORD w = 0; HANDLE f = CreateFileW(to, GENERIC_WRITE, 0, NULL, CREATE_ALWAYS, FILE_ATTRIBUTE_NORMAL, NULL); ok = f != INVALID_HANDLE_VALUE && at + long_ <= size && WriteFile(f, a + at, (DWORD) long_, &w, NULL) && w == long_; if (f != INVALID_HANDLE_VALUE) CloseHandle(f); }
        at += (long_ + 511) & ~(size_t) 511; tell(60 + (int) (at * 25 / size));
    }
    VirtualFree(a, 0, MEM_RELEASE); return ok;
}
