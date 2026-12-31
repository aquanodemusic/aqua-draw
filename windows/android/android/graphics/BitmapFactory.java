package android.graphics;

import io.github.humbleui.skija.*;
import java.io.*;
import java.nio.file.*;
public class BitmapFactory {
    public static class Options {
        public android.graphics.Bitmap.Config inPreferredConfig = android.graphics.Bitmap.Config.ARGB_8888; public boolean inPremultiplied = true, inScaled = true, inJustDecodeBounds, inMutable; public int inSampleSize = 1, outWidth = -1, outHeight = -1;
    }
    public static android.graphics.Bitmap decodeByteArray(byte[] b, int off, int n) { return decodeByteArray(b, off, n, null); }
    public static android.graphics.Bitmap decodeByteArray(byte[] b, int off, int n, Options o) {
        if (off != 0 || n != b.length) b = java.util.Arrays.copyOfRange(b, off, off + n); boolean pre = o == null || o.inPremultiplied;
        try (Data d = Data.makeFromBytes(b); Codec c = Codec.makeFromData(d)) {
            int w = c.getSize().getX(), h = c.getSize().getY(); if (o != null) { o.outWidth = w; o.outHeight = h; if (o.inJustDecodeBounds) return null; } int s = o == null ? 1 : Math.max(1, o.inSampleSize);
            android.graphics.Bitmap r = pre ? android.graphics.Bitmap.createBitmap(w, h, android.graphics.Bitmap.Config.ARGB_8888) : android.graphics.Bitmap.raw(w, h);
            try (io.github.humbleui.skija.Bitmap t = new io.github.humbleui.skija.Bitmap()) { t.allocPixels(new ImageInfo(w, h, ColorType.RGBA_8888, pre ? ColorAlphaType.PREMUL : ColorAlphaType.UNPREMUL)); c.readPixels(t); r.copyPixelsFromBuffer(t.peekPixels().getBuffer()); }
            if (o != null && o.inPreferredConfig == android.graphics.Bitmap.Config.ALPHA_8) { var a = r.copy(android.graphics.Bitmap.Config.ALPHA_8, true); r.recycle(); r = a; }
            if (s > 1) { var q = android.graphics.Bitmap.of(r.image(), Math.max(1, w / s), Math.max(1, h / s), pre); r.recycle(); return q; } return r;
        } catch (Exception e) { return null; }
    }
    public static android.graphics.Bitmap decodeStream(InputStream s) { return decodeStream(s, null, null); }
    public static android.graphics.Bitmap decodeStream(InputStream s, android.graphics.Rect pad, Options o) { try { byte[] b = s.readAllBytes(); return decodeByteArray(b, 0, b.length, o); } catch (IOException e) { return null; } }
    public static android.graphics.Bitmap decodeFile(String f) { return decodeFile(f, null); }
    public static android.graphics.Bitmap decodeFile(String f, Options o) { try { byte[] b = Files.readAllBytes(new File(f).toPath()); return decodeByteArray(b, 0, b.length, o); } catch (IOException e) { return null; } }
}
