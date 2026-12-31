package android.graphics;

import android.util.DisplayMetrics;
import io.github.humbleui.skija.ColorAlphaType;
import io.github.humbleui.skija.ColorType;
import io.github.humbleui.skija.FilterMipmap;
import io.github.humbleui.skija.FilterMode;
import io.github.humbleui.skija.Image;
import io.github.humbleui.skija.ImageInfo;
import io.github.humbleui.skija.MipmapMode;
import io.github.humbleui.skija.Pixmap;
import io.github.humbleui.skija.SamplingMode;
import java.nio.Buffer;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.util.concurrent.atomic.AtomicLong;

/** Pixels in memory of their own, red first, as Android keeps them. */
public final class Bitmap {
    public enum Config { ALPHA_8, RGB_565, ARGB_4444, ARGB_8888, RGBA_F16, HARDWARE }
    public enum CompressFormat { JPEG, PNG, WEBP, WEBP_LOSSY, WEBP_LOSSLESS }

    final io.github.humbleui.skija.Bitmap sk; private final int w, h, row; private final boolean alpha, premul; private ByteBuffer px; private volatile int version; private Image shown; private int shownAs = -1; private boolean mips, gone;

    // Java doesn't see how much memory pictures take, so it is reminded to clean up now and then
    private static final AtomicLong fresh = new AtomicLong();

    private Bitmap(int w, int h, boolean alpha, boolean premul) {
        if (w <= 0 || h <= 0) throw new IllegalArgumentException("width and height must be > 0"); this.w = w; this.h = h; this.alpha = alpha; this.premul = premul; row = alpha ? w : w * 4;
        sk = new io.github.humbleui.skija.Bitmap(); long size = (long) row * h; if (fresh.addAndGet(size) > (384L << 20)) { fresh.set(0); System.gc(); }
        ImageInfo i = info(); if (!sk.allocPixels(i, row)) { System.gc(); if (!sk.allocPixels(i, row)) throw new OutOfMemoryError("picture of " + w + " x " + h); }
        Pixmap m = sk.peekPixels(); px = m.getBuffer().order(ByteOrder.LITTLE_ENDIAN); clear(0); sk.setImmutable();   // so that drawing it needs no copy
    }
    private ImageInfo info() { return new ImageInfo(w, h, alpha ? ColorType.ALPHA_8 : ColorType.RGBA_8888, premul ? ColorAlphaType.PREMUL : ColorAlphaType.UNPREMUL); }
    private void clear(int c) { sk.erase(c); }

    public static Bitmap createBitmap(int w, int h, Config c) { return new Bitmap(w, h, c == Config.ALPHA_8, true); }
    static Bitmap raw(int w, int h) { return new Bitmap(w, h, false, false); }
    public static Bitmap createBitmap(DisplayMetrics m, int w, int h, Config c) { return createBitmap(w, h, c); }
    public static Bitmap createBitmap(int[] c, int w, int h, Config k) { Bitmap b = createBitmap(w, h, k); b.setPixels(c, 0, w, 0, 0, w, h); return b; }
    public static Bitmap createBitmap(Bitmap s, int x, int y, int w, int h) {
        if (x < 0 || y < 0 || x + w > s.w || y + h > s.h) throw new IllegalArgumentException("not inside the picture"); Bitmap b = new Bitmap(w, h, s.alpha, s.premul); int n = s.alpha ? 1 : 4;
        for (int i = 0; i < h; i++) b.px.put(i * b.row, s.px, (y + i) * s.row + x * n, w * n); b.changed(); return b;
    }
    public static Bitmap createBitmap(Bitmap s) { return createBitmap(s, 0, 0, s.w, s.h); }
    public static Bitmap createScaledBitmap(Bitmap s, int w, int h, boolean smooth) {
        if (w == s.w && h == s.h) return s; Bitmap b = new Bitmap(w, h, s.alpha, true); Paint p = new Paint(); p.setFilterBitmap(smooth); p.setBlendMode(BlendMode.SRC); new Canvas(b).drawBitmap(s, null, new RectF(0, 0, w, h), p); return b;
    }
    public Bitmap copy(Config c, boolean mutable) { Bitmap b = createBitmap(w, h, c); if ((c == Config.ALPHA_8) == alpha && premul) { b.px.put(0, px, 0, row * h); b.changed(); } else new Canvas(b).drawBitmap(this, 0, 0, null); return b; }

    public int getWidth() { return w; }
    public int getHeight() { return h; }
    public int getRowBytes() { return row; }
    public int getByteCount() { return row * h; }
    public int getAllocationByteCount() { return row * h; }
    public Config getConfig() { return alpha ? Config.ALPHA_8 : Config.ARGB_8888; }
    public boolean isMutable() { return true; }
    public boolean isRecycled() { return gone; }
    public static final int DENSITY_NONE = 0; public int getDensity() { return DENSITY_NONE; }
    public void setDensity(int d) {}
    public void setHasMipMap(boolean on) { mips = on; }
    public void prepareToDraw() {}
    public synchronized void recycle() { if (gone) return; gone = true; if (shown != null) { shown.close(); shown = null; } sk.close(); px = null; }

    public void eraseColor(int c) { clear(c); changed(); }
    public int getPixel(int x, int y) { if (alpha) return px.get(y * row + x) << 24; int[] o = new int[1]; getPixels(o, 0, 1, x, y, 1, 1); return o[0]; }
    public void setPixel(int x, int y, int c) { setPixels(new int[]{c}, 0, 1, x, y, 1, 1); }

    public void getPixels(int[] o, int off, int stride, int x, int y, int cw, int ch) {
        if (cw <= 0 || ch <= 0) return; if (x < 0 || y < 0 || x + cw > w || y + ch > h) throw new IllegalArgumentException("not inside the picture"); ByteBuffer px = this.px;
        if (alpha) { for (int j = 0; j < ch; j++) for (int i = 0, a = (y + j) * row + x, b = off + j * stride; i < cw; i++) o[b + i] = px.get(a + i) << 24; return; }
        IntBuffer q = px.duplicate().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer();
        for (int j = 0; j < ch; j++) { int b = off + j * stride; q.get((y + j) * w + x, o, b, cw); for (int i = b, e = b + cw; i < e; i++) { int c = o[i], a = c >>> 24; if (a == 0) { o[i] = 0; continue; } int r = c & 255, g = c >> 8 & 255, l = c >> 16 & 255; if (a != 255 && premul) { int k = BACK[a]; r = Math.min(255, r * k + 0x8000 >>> 16); g = Math.min(255, g * k + 0x8000 >>> 16); l = Math.min(255, l * k + 0x8000 >>> 16); } o[i] = a << 24 | r << 16 | g << 8 | l; } }
    }
    private static final int[] BACK = new int[256];
    static { for (int a = 1; a < 256; a++) BACK[a] = Math.round(255 * 65536f / a); }

    public void setPixels(int[] s, int off, int stride, int x, int y, int cw, int ch) {
        if (cw <= 0 || ch <= 0) return; if (x < 0 || y < 0 || x + cw > w || y + ch > h) throw new IllegalArgumentException("not inside the picture"); ByteBuffer px = this.px;
        if (alpha) { for (int j = 0; j < ch; j++) for (int i = 0, a = (y + j) * row + x, b = off + j * stride; i < cw; i++) px.put(a + i, (byte) (s[b + i] >>> 24)); changed(); return; }
        IntBuffer q = px.duplicate().order(ByteOrder.LITTLE_ENDIAN).asIntBuffer(); int[] line = new int[cw];
        for (int j = 0; j < ch; j++) { int b = off + j * stride; for (int i = 0; i < cw; i++) { int c = s[b + i], a = c >>> 24, r = c >> 16 & 255, g = c >> 8 & 255, l = c & 255; if (a != 255 && premul) { r = part(r, a); g = part(g, a); l = part(l, a); } line[i] = a << 24 | l << 16 | g << 8 | r; } q.put((y + j) * w + x, line); }
        changed();
    }
    private static int part(int c, int a) { int p = c * a + 128; return p + (p >> 8) >> 8; }

    public void copyPixelsToBuffer(Buffer to) {
        if (to instanceof ByteBuffer b) { b.put(b.position(), px, 0, row * h); b.position(b.position() + row * h); } else if (to instanceof IntBuffer b) { b.put(px.duplicate().order(ByteOrder.LITTLE_ENDIAN).clear().asIntBuffer()); } else throw new UnsupportedOperationException();
    }
    public void copyPixelsFromBuffer(Buffer from) {
        if (from instanceof ByteBuffer b) { if (b.remaining() < row * h) throw new RuntimeException("Buffer not large enough for pixels"); px.put(0, b, b.position(), row * h); b.position(b.position() + row * h); }
        else if (from instanceof IntBuffer b) { IntBuffer q = px.duplicate().order(ByteOrder.LITTLE_ENDIAN).clear().asIntBuffer(); int n = w * h; q.put(0, b, b.position(), n); b.position(b.position() + n); } else throw new UnsupportedOperationException(); changed();
    }

    /** What is seen has changed. */
    void changed() { version++; }
    int version() { return version; }
    boolean isAlpha() { return alpha; }
    SamplingMode sampling(boolean smooth) { return smooth ? (mips ? new FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR) : SamplingMode.LINEAR) : SamplingMode.DEFAULT; }
    /** The pixels as something to draw; made anew whenever they have changed, but never copied. */
    synchronized Image image() { int v = version; if (shown == null || shownAs != v) { if (gone) throw new RuntimeException("Canvas: trying to use a recycled bitmap"); if (shown != null) shown.close(); sk.notifyPixelsChanged(); shown = Image.makeRasterFromBitmap(sk); shownAs = v; } return shown; }

    public boolean compress(CompressFormat f, int q, java.io.OutputStream out) {
        var d = image().encodeToData(f == CompressFormat.PNG ? io.github.humbleui.skija.EncodedImageFormat.PNG : f == CompressFormat.JPEG ? io.github.humbleui.skija.EncodedImageFormat.JPEG : io.github.humbleui.skija.EncodedImageFormat.WEBP, q); if (d == null) return false;
        try (d) { out.write(d.getBytes()); return true; } catch (java.io.IOException e) { return false; }
    }
    public boolean sameAs(Bitmap o) { if (o.w != w || o.h != h || o.alpha != alpha) return false; return px.duplicate().clear().equals(o.px.duplicate().clear()); }

    /** A picture out of a file, no larger than wanted. */
    static Bitmap of(Image i, int w, int h, boolean premul) {
        Bitmap b = new Bitmap(w, h, false, premul); Pixmap to = b.sk.peekPixels(); boolean ok = w == i.getWidth() && h == i.getHeight() ? i.readPixels(to, 0, 0, false) : i.scalePixels(to, new FilterMipmap(FilterMode.LINEAR, MipmapMode.LINEAR), false); if (!ok) return null; b.changed(); return b;
    }
}
