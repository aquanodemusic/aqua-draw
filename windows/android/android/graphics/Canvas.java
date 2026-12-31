package android.graphics;

import io.github.humbleui.skija.*;
import io.github.humbleui.types.RRect;
import io.github.humbleui.types.Rect;
public class Canvas {
    private io.github.humbleui.skija.Canvas c; private android.graphics.Bitmap to; private int w, h;
    public Canvas() {}
    public Canvas(android.graphics.Bitmap b) { setBitmap(b); }
    /** For the window. */
    public Canvas(io.github.humbleui.skija.Canvas c, int w, int h) { this.c = c; this.w = w; this.h = h; }
    public void setBitmap(android.graphics.Bitmap b) { to = b; if (b == null) { c = null; return; } c = new io.github.humbleui.skija.Canvas(b.sk); w = b.getWidth(); h = b.getHeight(); }
    public io.github.humbleui.skija.Canvas sk() { return c; }
    private void hit() { if (to != null) to.changed(); }
    public int getWidth() { return w; }
    public int getHeight() { return h; }
    public boolean isHardwareAccelerated() { return to == null; }

    public int save() { return c.save(); }
    public void restore() { c.restore(); }
    public int getSaveCount() { return c.getSaveCount(); }
    public void restoreToCount(int n) { c.restoreToCount(n); }
    public int saveLayer(RectF r, android.graphics.Paint p) { hit(); return r == null ? c.saveLayer((Rect) null, p == null ? null : p.sk()) : c.saveLayer(r.left, r.top, r.right, r.bottom, p == null ? null : p.sk()); }
    public int saveLayer(float l, float t, float r, float b, android.graphics.Paint p) { hit(); return c.saveLayer(l, t, r, b, p == null ? null : p.sk()); }
    public int saveLayerAlpha(float l, float t, float r, float b, int a) { hit(); return c.saveLayerAlpha(new Rect(l, t, r, b), a); }
    public void translate(float x, float y) { if (x != 0 || y != 0) c.translate(x, y); }
    public void scale(float x, float y) { c.scale(x, y); }
    public void scale(float x, float y, float px, float py) { c.translate(px, py); c.scale(x, y); c.translate(-px, -py); }
    public void rotate(float d) { c.rotate(d); }
    public void rotate(float d, float px, float py) { c.translate(px, py); c.rotate(d); c.translate(-px, -py); }
    public void concat(Matrix m) { c.concat(m.sk()); }
    public void setMatrix(Matrix m) { if (m == null) c.resetMatrix(); else c.setMatrix(m.sk()); }

    // like Android's own, cuts of paths have smooth edges only on the screen
    private boolean soft() { return true; }
    public boolean clipRect(float l, float t, float r, float b) { if (r < l || b < t) { r = l; b = t; } c.clipRect(new Rect(l, t, r, b), false); return true; }
    public boolean clipRect(int l, int t, int r, int b) { return clipRect((float) l, t, r, b); }
    public boolean clipRect(RectF r) { return clipRect(r.left, r.top, r.right, r.bottom); }
    public boolean clipRect(android.graphics.Rect r) { return clipRect((float) r.left, r.top, r.right, r.bottom); }
    public boolean clipPath(android.graphics.Path p) { c.clipPath(p.sk(), ClipMode.INTERSECT, soft()); return true; }
    public boolean clipOutPath(android.graphics.Path p) { c.clipPath(p.sk(), ClipMode.DIFFERENCE, soft()); return true; }
    public boolean clipOutRect(float l, float t, float r, float b) { c.clipRect(new Rect(l, t, r, b), ClipMode.DIFFERENCE, false); return true; }
    public void clipRound(android.graphics.Rect r, float q) { c.clipRRect(RRect.makeXYWH(r.left, r.top, r.width(), r.height(), q), ClipMode.INTERSECT, true); }
    public boolean quickReject(float l, float t, float r, float b) { return l >= r || t >= b || c.quickReject(new Rect(l, t, r, b)); }
    public boolean quickReject(RectF r) { return quickReject(r.left, r.top, r.right, r.bottom); }
    public boolean getClipBounds(android.graphics.Rect o) { Rect r = c.getLocalClipBounds(); o.set((int) Math.floor(r.getLeft()), (int) Math.floor(r.getTop()), (int) Math.ceil(r.getRight()), (int) Math.ceil(r.getBottom())); return !o.isEmpty(); }

    public void drawColor(int k) { hit(); c.drawColor(k, io.github.humbleui.skija.BlendMode.SRC_OVER); }
    public void drawColor(int k, PorterDuff.Mode m) { hit(); c.drawColor(k, m.blend.sk); }
    public void drawColor(int k, android.graphics.BlendMode m) { hit(); c.drawColor(k, m.sk); }
    public void drawPaint(android.graphics.Paint p) { hit(); c.drawPaint(p.sk()); }
    public void drawPoint(float x, float y, android.graphics.Paint p) { hit(); c.drawPoint(x, y, p.sk()); }
    public void drawLine(float x0, float y0, float x1, float y1, android.graphics.Paint p) { hit(); c.drawLine(x0, y0, x1, y1, p.sk()); }
    public void drawLines(float[] a, android.graphics.Paint p) { drawLines(a, 0, a.length, p); }
    public void drawLines(float[] a, int off, int n, android.graphics.Paint p) { n &= ~3; if (n <= 0) return; hit(); c.drawLines(off == 0 && n == a.length ? a : java.util.Arrays.copyOfRange(a, off, off + n), p.sk()); }
    public void drawRect(float l, float t, float r, float b, android.graphics.Paint p) { hit(); c.drawRect(new Rect(Math.min(l, r), Math.min(t, b), Math.max(l, r), Math.max(t, b)), p.sk()); }
    public void drawRect(RectF r, android.graphics.Paint p) { drawRect(r.left, r.top, r.right, r.bottom, p); }
    public void drawRect(android.graphics.Rect r, android.graphics.Paint p) { drawRect(r.left, r.top, r.right, r.bottom, p); }
    public void drawRoundRect(float l, float t, float r, float b, float x, float y, android.graphics.Paint p) { if (!(r > l && b > t)) return; hit(); x = Math.max(0, Math.min(x, (r - l) / 2)); y = Math.max(0, Math.min(y, (b - t) / 2)); if (x == 0 || y == 0) c.drawRect(new Rect(l, t, r, b), p.sk()); else c.drawRRect(RRect.makeLTRB(l, t, r, b, x, y), p.sk()); }
    public void drawRoundRect(RectF r, float x, float y, android.graphics.Paint p) { drawRoundRect(r.left, r.top, r.right, r.bottom, x, y, p); }
    public void drawCircle(float x, float y, float r, android.graphics.Paint p) { if (!(r > 0)) return; hit(); c.drawCircle(x, y, r, p.sk()); }
    public void drawOval(RectF r, android.graphics.Paint p) { hit(); c.drawOval(android.graphics.Path.rect(r), p.sk()); }
    public void drawOval(float l, float t, float r, float b, android.graphics.Paint p) { hit(); c.drawOval(new Rect(l, t, r, b), p.sk()); }
    public void drawArc(float l, float t, float r, float b, float from, float by, boolean middle, android.graphics.Paint p) { if (!(r > l && b > t)) return; hit(); c.drawArc(l, t, r, b, from, by, middle, p.sk()); }
    public void drawArc(RectF r, float from, float by, boolean middle, android.graphics.Paint p) { drawArc(r.left, r.top, r.right, r.bottom, from, by, middle, p); }
    public void drawPath(android.graphics.Path q, android.graphics.Paint p) { hit(); c.drawPath(q.sk(), p.sk()); }

    public void drawPath(io.github.humbleui.skija.Path q, android.graphics.Paint p) { hit(); c.drawPath(q, p.sk()); }

    private static final android.graphics.Paint PLAIN = new android.graphics.Paint(); static { PLAIN.setFilterBitmap(false); }
    public void drawBitmap(android.graphics.Bitmap b, float x, float y, android.graphics.Paint p) { put(b, null, new Rect(x, y, x + b.getWidth(), y + b.getHeight()), p); }
    public void drawBitmap(android.graphics.Bitmap b, Matrix m, android.graphics.Paint p) { c.save(); c.concat(m.sk()); put(b, null, new Rect(0, 0, b.getWidth(), b.getHeight()), p); c.restore(); }
    public void drawBitmap(android.graphics.Bitmap b, android.graphics.Rect from, RectF at, android.graphics.Paint p) { if (at.right > at.left && at.bottom > at.top) put(b, from, new Rect(at.left, at.top, at.right, at.bottom), p); }
    public void drawBitmap(android.graphics.Bitmap b, android.graphics.Rect from, android.graphics.Rect at, android.graphics.Paint p) { if (!at.isEmpty()) put(b, from, new Rect(at.left, at.top, at.right, at.bottom), p); }
    private void put(android.graphics.Bitmap b, android.graphics.Rect from, Rect at, android.graphics.Paint p) {
        hit(); if (p == null) p = PLAIN; Rect s = from == null ? new Rect(0, 0, b.getWidth(), b.getHeight()) : new Rect(from.left, from.top, from.right, from.bottom);
        synchronized (b) { c.drawImageRect(b.image(), s, at, b.sampling(p.isFilterBitmap()), p == PLAIN ? null : p.sk(), true); }
    }

    public void drawText(String s, float x, float y, android.graphics.Paint p) {
        if (s.isEmpty()) return; hit(); TextLine l = p.look().line(s); if (p.getTextAlign() != android.graphics.Paint.Align.LEFT) x -= l.getWidth() * (p.getTextAlign() == android.graphics.Paint.Align.CENTER ? .5f : 1); c.drawTextLine(l, x, y, p.sk());
    }
    public void drawText(String s, int a, int b, float x, float y, android.graphics.Paint p) { drawText(s.substring(a, b), x, y, p); }
    public void drawText(CharSequence s, int a, int b, float x, float y, android.graphics.Paint p) { drawText(s.subSequence(a, b).toString(), x, y, p); }
}
