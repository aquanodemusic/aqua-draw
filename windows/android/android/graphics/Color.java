package android.graphics;

public class Color {
    public static final int BLACK = 0xFF000000, DKGRAY = 0xFF444444, GRAY = 0xFF888888, LTGRAY = 0xFFCCCCCC, WHITE = 0xFFFFFFFF, RED = 0xFFFF0000, GREEN = 0xFF00FF00, BLUE = 0xFF0000FF, YELLOW = 0xFFFFFF00, CYAN = 0xFF00FFFF, MAGENTA = 0xFFFF00FF, TRANSPARENT = 0;
    public static int alpha(int c) { return c >>> 24; }
    public static int red(int c) { return c >> 16 & 255; }
    public static int green(int c) { return c >> 8 & 255; }
    public static int blue(int c) { return c & 255; }
    public static int rgb(int r, int g, int b) { return 0xFF000000 | r << 16 | g << 8 | b; }
    public static int argb(int a, int r, int g, int b) { return a << 24 | r << 16 | g << 8 | b; }
    public static int parseColor(String s) {
        if (s.charAt(0) == '#') { long c = Long.parseLong(s.substring(1), 16); if (s.length() == 7) c |= 0xFF000000L; else if (s.length() != 9) throw new IllegalArgumentException("Unknown color"); return (int) c; }
        throw new IllegalArgumentException("Unknown color");
    }
    public static void colorToHSV(int c, float[] hsv) { RGBToHSV(red(c), green(c), blue(c), hsv); }
    public static void RGBToHSV(int r, int g, int b, float[] o) {
        int lo = Math.min(r, Math.min(g, b)), hi = Math.max(r, Math.max(g, b)), d = hi - lo; o[2] = hi / 255f; if (d == 0) { o[0] = 0; o[1] = 0; return; }
        o[1] = (float) d / hi; float h = r == hi ? (float) (g - b) / d : g == hi ? 2 + (float) (b - r) / d : 4 + (float) (r - g) / d; h *= 60; if (h < 0) h += 360; o[0] = h;
    }
    public static int HSVToColor(float[] v) { return HSVToColor(255, v); }
    public static int HSVToColor(int a, float[] v) {
        float s = Math.max(0, Math.min(1, v[1])), x = Math.max(0, Math.min(1, v[2])); int b = Math.round(x * 255); if (s <= 1f / 4096) return argb(a, b, b, b);
        float h = v[0] < 0 || v[0] >= 360 ? 0 : v[0] / 60; int w = (int) Math.floor(h); float f = h - w; int p = Math.round((1 - s) * x * 255), q = Math.round((1 - s * f) * x * 255), t = Math.round((1 - s * (1 - f)) * x * 255);
        return switch (w) { case 0 -> argb(a, b, t, p); case 1 -> argb(a, q, b, p); case 2 -> argb(a, p, b, t); case 3 -> argb(a, p, q, b); case 4 -> argb(a, t, p, b); default -> argb(a, b, p, q); };
    }
}
