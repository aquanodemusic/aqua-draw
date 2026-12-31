package android.graphics;

public class Matrix {
    final float[] v = {1, 0, 0, 0, 1, 0, 0, 0, 1};
    public Matrix() {}
    public Matrix(Matrix o) { set(o); }
    public void set(Matrix o) { if (o == null) reset(); else System.arraycopy(o.v, 0, v, 0, 9); }
    public void reset() { put(1, 0, 0, 0, 1, 0, 0, 0, 1); }
    private void put(float... a) { System.arraycopy(a, 0, v, 0, 9); }
    public boolean isIdentity() { return v[0] == 1 && v[1] == 0 && v[2] == 0 && v[3] == 0 && v[4] == 1 && v[5] == 0 && v[6] == 0 && v[7] == 0 && v[8] == 1; }
    public void setValues(float[] a) { System.arraycopy(a, 0, v, 0, 9); }
    public void getValues(float[] a) { System.arraycopy(v, 0, a, 0, 9); }
    public void setTranslate(float x, float y) { put(1, 0, x, 0, 1, y, 0, 0, 1); }
    public void setScale(float x, float y) { put(x, 0, 0, 0, y, 0, 0, 0, 1); }
    public void setScale(float x, float y, float px, float py) { put(x, 0, px - x * px, 0, y, py - y * py, 0, 0, 1); }
    public void setRotate(float deg) { setRotate(deg, 0, 0); }
    public void setRotate(float deg, float px, float py) {
        double r = Math.toRadians(deg); float s = (float) Math.sin(r), c = (float) Math.cos(r); if (Math.abs(s) < 1e-7f) s = 0; if (Math.abs(c) < 1e-7f) c = 0;
        put(c, -s, s * py + (1 - c) * px, s, c, -s * px + (1 - c) * py, 0, 0, 1);
    }
    /** this = a * b */
    private boolean concat(float[] a, float[] b) {
        float[] o = new float[9];
        for (int i = 0; i < 3; i++) for (int j = 0; j < 3; j++) o[i * 3 + j] = (float) ((double) a[i * 3] * b[j] + (double) a[i * 3 + 1] * b[3 + j] + (double) a[i * 3 + 2] * b[6 + j]);
        System.arraycopy(o, 0, v, 0, 9); return true;
    }
    private static Matrix t(float x, float y) { Matrix m = new Matrix(); m.setTranslate(x, y); return m; }
    public boolean setConcat(Matrix a, Matrix b) { return concat(a.v, b.v); }
    public boolean preConcat(Matrix o) { return concat(v, o.v); }
    public boolean postConcat(Matrix o) { return concat(o.v, v); }
    public boolean preTranslate(float x, float y) { return preConcat(t(x, y)); }
    public boolean postTranslate(float x, float y) { return postConcat(t(x, y)); }
    public boolean preScale(float x, float y) { Matrix m = new Matrix(); m.setScale(x, y); return preConcat(m); }
    public boolean preScale(float x, float y, float px, float py) { Matrix m = new Matrix(); m.setScale(x, y, px, py); return preConcat(m); }
    public boolean postScale(float x, float y) { Matrix m = new Matrix(); m.setScale(x, y); return postConcat(m); }
    public boolean postScale(float x, float y, float px, float py) { Matrix m = new Matrix(); m.setScale(x, y, px, py); return postConcat(m); }
    public boolean preRotate(float d) { Matrix m = new Matrix(); m.setRotate(d); return preConcat(m); }
    public boolean postRotate(float d) { Matrix m = new Matrix(); m.setRotate(d); return postConcat(m); }
    public boolean postRotate(float d, float px, float py) { Matrix m = new Matrix(); m.setRotate(d, px, py); return postConcat(m); }
    public boolean invert(Matrix o) {
        double a = v[0], b = v[1], c = v[2], d = v[3], e = v[4], f = v[5], g = v[6], h = v[7], i = v[8]; double det = a * (e * i - f * h) - b * (d * i - f * g) + c * (d * h - e * g);
        if (det == 0 || Double.isNaN(det) || Double.isInfinite(1 / det)) return false;
        if (o != null) { double k = 1 / det; o.put((float) ((e * i - f * h) * k), (float) ((c * h - b * i) * k), (float) ((b * f - c * e) * k), (float) ((f * g - d * i) * k), (float) ((a * i - c * g) * k), (float) ((c * d - a * f) * k), (float) ((d * h - e * g) * k), (float) ((b * g - a * h) * k), (float) ((a * e - b * d) * k));
            if (g == 0 && h == 0 && i == 1) { o.v[6] = 0; o.v[7] = 0; o.v[8] = 1; } }
        return true;
    }
    public void mapPoints(float[] dst, float[] src) {
        for (int i = 0; i + 1 < src.length; i += 2) { float x = src[i], y = src[i + 1]; float w = v[6] * x + v[7] * y + v[8]; if (w != 1 && w != 0) w = 1 / w; else if (w == 0) w = 0; float a = v[0] * x + v[1] * y + v[2], b = v[3] * x + v[4] * y + v[5]; dst[i] = w == 1 ? a : a * w; dst[i + 1] = w == 1 ? b : b * w; }
    }
    public void mapPoints(float[] p) { mapPoints(p, p); }
    public boolean mapRect(RectF r) {
        float[] p = {r.left, r.top, r.right, r.top, r.right, r.bottom, r.left, r.bottom}; mapPoints(p);
        r.set(Math.min(Math.min(p[0], p[2]), Math.min(p[4], p[6])), Math.min(Math.min(p[1], p[3]), Math.min(p[5], p[7])), Math.max(Math.max(p[0], p[2]), Math.max(p[4], p[6])), Math.max(Math.max(p[1], p[3]), Math.max(p[5], p[7])));
        return v[1] == 0 && v[3] == 0 && v[6] == 0 && v[7] == 0;
    }
    /** The matrix that brings up to four points to where they should be. */
    public boolean setPolyToPoly(float[] src, int si, float[] dst, int di, int n) {
        if (n == 0) { reset(); return true; }
        if (n == 1) { setTranslate(dst[di] - src[si], dst[di + 1] - src[si + 1]); return true; }
        Matrix a = new Matrix(), b = new Matrix(), i = new Matrix(); if (!unit(src, si, n, a) || !unit(dst, di, n, b) || !a.invert(i)) return false;
        return setConcat(b, i);
    }
    /** From the unit square (or its corner, or its upper edge) to these points. */
    private static boolean unit(float[] p, int o, int n, Matrix m) {
        double x0 = p[o], y0 = p[o + 1], x1 = p[o + 2], y1 = p[o + 3];
        if (n == 2) { double dx = x1 - x0, dy = y1 - y0; m.put((float) dx, (float) -dy, (float) x0, (float) dy, (float) dx, (float) y0, 0, 0, 1); return dx != 0 || dy != 0; }
        double x2 = p[o + 4], y2 = p[o + 5];
        if (n == 3) { m.put((float) (x1 - x0), (float) (x2 - x0), (float) x0, (float) (y1 - y0), (float) (y2 - y0), (float) y0, 0, 0, 1); return true; }
        double x3 = p[o + 6], y3 = p[o + 7]; double dx1 = x1 - x2, dx2 = x3 - x2, sx = x0 - x1 + x2 - x3, dy1 = y1 - y2, dy2 = y3 - y2, sy = y0 - y1 + y2 - y3; double g = 0, h = 0;
        if (Math.abs(sx) > 1e-9 || Math.abs(sy) > 1e-9) { double d = dx1 * dy2 - dx2 * dy1; if (d == 0) return false; g = (sx * dy2 - dx2 * sy) / d; h = (dx1 * sy - sx * dy1) / d; }
        m.put((float) (x1 - x0 + g * x1), (float) (x3 - x0 + h * x3), (float) x0, (float) (y1 - y0 + g * y1), (float) (y3 - y0 + h * y3), (float) y0, (float) g, (float) h, 1); return true;
    }
    io.github.humbleui.skija.Matrix33 sk() { return new io.github.humbleui.skija.Matrix33(v.clone()); }
    @Override public boolean equals(Object o) { return o instanceof Matrix m && java.util.Arrays.equals(m.v, v); }
    @Override public int hashCode() { return java.util.Arrays.hashCode(v); }
    @Override public String toString() { return "Matrix" + java.util.Arrays.toString(v); }
}
