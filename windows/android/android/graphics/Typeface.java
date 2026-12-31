package android.graphics;

import io.github.humbleui.skija.*;
import java.io.File;
import java.util.*;
public class Typeface {
    public static final int NORMAL = 0, BOLD = 1, ITALIC = 2, BOLD_ITALIC = 3;
    final io.github.humbleui.skija.Typeface sk; private final int style; private final String family;
    /** What the letters lack is made up for: thicker, or slanted. */
    final boolean thick, slant;
    private Typeface(io.github.humbleui.skija.Typeface t, int style, String family) { sk = t; this.style = style; this.family = family; thick = (style & BOLD) != 0 && t.getFontStyle().getWeight() < 600; slant = (style & ITALIC) != 0 && !t.isItalic(); }
    // what Windows has for the names that Android knows; the first one found is taken
    private static final Map<String, String[]> NAMES = Map.of("sans-serif", new String[]{"Segoe UI", "Arial", "DejaVu Sans", "Liberation Sans"}, "serif", new String[]{"Georgia", "Cambria", "Times New Roman", "DejaVu Serif", "Liberation Serif"}, "monospace", new String[]{"Consolas", "Courier New", "DejaVu Sans Mono", "Liberation Mono"},
        "casual", new String[]{"Segoe Print", "Ink Free", "Comic Sans MS"}, "cursive", new String[]{"Segoe Script", "Gabriola", "Monotype Corsiva"}, "sans-serif-condensed", new String[]{"Bahnschrift SemiCondensed", "Arial Narrow", "Franklin Gothic Medium", "Segoe UI Semilight"});
    private static io.github.humbleui.skija.Typeface find(String n, int style) {
        FontMgr m = FontMgr.getDefault(); FontStyle s = new FontStyle((style & BOLD) != 0 ? 700 : 400, FontWidth.NORMAL, (style & ITALIC) != 0 ? FontSlant.ITALIC : FontSlant.UPRIGHT);
        for (String f : NAMES.getOrDefault(n, new String[]{n})) { var t = m.matchFamilyStyle(f, s); if (t != null) return t; }
        if (!n.equals("sans-serif")) return find("sans-serif", style); var t = m.matchFamilyStyle(null, s); if (t == null && m.getFamiliesCount() > 0) t = m.matchFamilyStyle(m.getFamilyName(0), s); return t;
    }
    public static final Typeface DEFAULT = named("sans-serif", 0), DEFAULT_BOLD = named("sans-serif", 1), SANS_SERIF = DEFAULT, SERIF = named("serif", 0), MONOSPACE = named("monospace", 0);
    private static Typeface named(String n, int style) { return new Typeface(find(n, style), style, n); }
    public static Typeface create(String n, int style) { return named(n == null ? "sans-serif" : n, style); }
    public static Typeface create(Typeface t, int style) { if (t == null) t = DEFAULT; if (t.style == style) return t; return t.family != null ? named(t.family, style) : new Typeface(t.sk, style, null); }
    public static Typeface defaultFromStyle(int style) { return create(DEFAULT, style); }
    public static Typeface createFromFile(File f) { return new Builder(f).build(); }
    /** Out of the app itself. */
    public static Typeface of(byte[] b) { return new Typeface(FontMgr.getDefault().makeFromData(Data.makeFromBytes(b)), 0, null); }
    public boolean isBold() { return (style & BOLD) != 0; }
    public boolean isItalic() { return (style & ITALIC) != 0; }
    public int getStyle() { return style; }
    public static final class Builder {
        private final File f;
        public Builder(File f) { this.f = f; }
        public Typeface build() { try { var t = FontMgr.getDefault().makeFromData(Data.makeFromBytes(java.nio.file.Files.readAllBytes(f.toPath()))); return t == null ? null : new Typeface(t, 0, null); } catch (Exception e) { return null; } }
    }
}
