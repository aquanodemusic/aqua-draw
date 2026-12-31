package android.graphics;

import io.github.humbleui.skija.*;
import java.util.*;
/** Lines of text, laid out once and kept for a while. */
final class Text {
    static final class Look {
        final Typeface face; final float size, wide, skew; final boolean bold; private Font font;
        Look(Typeface f, float size, float wide, float skew, boolean bold) { face = f; this.size = size; this.wide = wide; this.skew = skew + (f.slant ? -.25f : 0); this.bold = bold || f.thick; }
        synchronized Font font() { if (font == null) { font = new Font(face.sk, Math.max(.01f, size), wide, skew); font.setSubpixel(true); font.setEdging(FontEdging.ANTI_ALIAS); font.setHinting(FontHinting.NONE); font.setEmboldened(bold); } return font; }
        float ascent() { return font().getMetrics().getAscent(); }
        float descent() { return font().getMetrics().getDescent(); }
        TextLine line(String s) { Key k = new Key(s, face, size, wide, skew, bold); synchronized (kept) { TextLine l = kept.get(k); if (l == null) { l = TextLine.make(s, font()); kept.put(k, l); } return l; } }
        float width(String s) { if (s.isEmpty()) return 0; return line(s).getWidth(); }
    }
    private record Key(String s, Typeface f, float size, float wide, float skew, boolean bold) {}
    private static final LinkedHashMap<Key, TextLine> kept = new LinkedHashMap<>(256, .75f, true) { @Override protected boolean removeEldestEntry(Map.Entry<Key, TextLine> e) { return size() > 1500; } };
}
