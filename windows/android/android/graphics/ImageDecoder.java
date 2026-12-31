package android.graphics;

import android.content.ContentResolver;
import android.net.Uri;
import android.util.Size;
import java.io.*;
import java.nio.file.Files;
public final class ImageDecoder {
    public static final int ALLOCATOR_DEFAULT = 0, ALLOCATOR_SOFTWARE = 1, ALLOCATOR_SHARED_MEMORY = 2, ALLOCATOR_HARDWARE = 3;
    public static abstract class Source { abstract byte[] read() throws IOException; }
    public static final class ImageInfo { private final Size s; ImageInfo(Size s) { this.s = s; } public Size getSize() { return s; } public String getMimeType() { return "image/*"; } }
    public interface OnHeaderDecodedListener { void onHeaderDecoded(ImageDecoder d, ImageInfo i, Source s); }
    private int w, h, allocator;
    public static Source createSource(File f) { return new Source() { @Override byte[] read() throws IOException { return Files.readAllBytes(f.toPath()); } }; }
    public static Source createSource(ContentResolver r, Uri u) { return new Source() { @Override byte[] read() throws IOException { try (InputStream i = r.openInputStream(u)) { return i.readAllBytes(); } } }; }
    public void setTargetSize(int w, int h) { this.w = w; this.h = h; }
    public void setAllocator(int a) { allocator = a; }
    public int getAllocator() { return allocator; }
    public void setTargetColorSpace(ColorSpace c) {}
    public void setMutableRequired(boolean on) {}
    public static Bitmap decodeBitmap(Source s, OnHeaderDecodedListener l) throws IOException {
        io.github.humbleui.skija.Image i; try { i = io.github.humbleui.skija.Image.makeFromEncoded(s.read()); } catch (RuntimeException e) { throw new IOException("not a picture", e); } if (i == null) throw new IOException("not a picture");
        try (i) { ImageDecoder d = new ImageDecoder(); d.w = i.getWidth(); d.h = i.getHeight(); l.onHeaderDecoded(d, new ImageInfo(new Size(d.w, d.h)), s); Bitmap b = Bitmap.of(i, d.w, d.h, true); if (b == null) throw new IOException("broken picture"); return b; }
    }
}
