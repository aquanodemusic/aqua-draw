package android.text;

import android.graphics.*;
import java.util.*;
/** Text in lines, broken where it gets too wide. */
public class StaticLayout extends Layout {
    private final TextPaint p; private final int width; private final Alignment al; private final List<int[]> lines = new ArrayList<>(); private final String s; private final int[] base, top; private final int height; private final String[] shown;
    private StaticLayout(Builder b) {
        p = b.p; width = b.width; al = b.al; s = b.s.toString().substring(b.from, b.to); int a = 0; while (true) { int e = s.indexOf('\n', a); boolean last = e < 0; if (last) e = s.length(); wrap(a, e); if (last) break; a = e + 1; }
        boolean cut = b.max > 0 && lines.size() > b.max; while (cut && lines.size() > b.max) lines.remove(lines.size() - 1); int n = lines.size(); shown = new String[n]; for (int i = 0; i < n; i++) shown[i] = s.substring(lines.get(i)[0], lines.get(i)[1]).stripTrailing();
        if (b.dots != null && n > 0) { int k = n - 1; if (cut) shown[k] = TextUtils.ellipsize(s.substring(lines.get(k)[0]).replace('\n', ' '), p, width, b.dots).toString(); else if (p.measureText(shown[k]) > width) shown[k] = TextUtils.ellipsize(shown[k], p, width, b.dots).toString(); }
        Paint.FontMetrics m = p.getFontMetrics(); int up = Math.round(-m.ascent), down = Math.round(m.descent), t = Math.round(-m.top), d = Math.round(m.bottom); base = new int[n]; top = new int[n + 1]; int y = 0;
        for (int i = 0; i < n; i++) { top[i] = y; y += i == 0 && b.pad ? t : up; base[i] = y; y += i == n - 1 && b.pad ? d : down; if (i < n - 1) y += Math.round(m.leading); } top[n] = y; height = y;
    }
    private void wrap(int a, int e) {
        if (a == e) { lines.add(new int[]{a, e}); return; }
        while (a < e) {
            if (p.measureText(s.substring(a, e).stripTrailing()) <= width) { lines.add(new int[]{a, e}); return; } int lo = a + 1, hi = e; while (lo < hi) { int m = (lo + hi + 1) / 2; if (p.measureText(s.substring(a, m).stripTrailing()) <= width) lo = m; else hi = m - 1; }
            int c = lo; for (int i = lo; i > a; i--) if (i < e && (s.charAt(i) == ' ' || s.charAt(i - 1) == ' ' || s.charAt(i - 1) == '-')) { c = i; break; } while (c < e && s.charAt(c) == ' ') c++; if (Character.isLowSurrogate(s.charAt(Math.min(c, e - 1))) && c > a + 1 && c < e) c--; lines.add(new int[]{a, c}); a = c;
        }
    }
    public int getHeight() { return height; } public int getWidth() { return width; } public int getLineCount() { return lines.size(); } public int getLineBaseline(int i) { return base[i]; } public int getLineTop(int i) { return top[i]; } public int getLineBottom(int i) { return top[i + 1]; } public int getLineStart(int i) { return lines.get(i)[0]; } public int getLineEnd(int i) { return lines.get(i)[1]; }
    public float getLineWidth(int i) { return p.measureText(shown[i]); } public float getLineLeft(int i) { float w = getLineWidth(i); return al == Alignment.ALIGN_CENTER ? (width - w) / 2 : al == Alignment.ALIGN_OPPOSITE ? width - w : 0; }
    public int getLineForOffset(int o) { for (int i = lines.size() - 1; i > 0; i--) if (o >= lines.get(i)[0]) return i; return 0; }
    /** Where a letter begins, from the left. */
    public float getPrimaryHorizontal(int o) { int i = getLineForOffset(o); return getLineLeft(i) + p.measureText(s.substring(lines.get(i)[0], Math.max(lines.get(i)[0], Math.min(o, s.length())))); }
    public int getOffsetForHorizontal(int i, float x) { int a = lines.get(i)[0], e = lines.get(i)[1], best = a; float d = Float.MAX_VALUE, l = getLineLeft(i); for (int k = a; k <= e; k++) { if (k > a && k < e && Character.isLowSurrogate(s.charAt(k))) continue; float q = Math.abs(l + p.measureText(s.substring(a, k)) - x); if (q < d) { d = q; best = k; } } return best; }
    public void draw(Canvas c) { for (int i = 0; i < shown.length; i++) c.drawText(shown[i], getLineLeft(i), base[i], p); }
    public static final class Builder {
        private CharSequence s; private int from, to, width, max; private TextPaint p; private Alignment al = Alignment.ALIGN_NORMAL; private boolean pad = true; private TextUtils.TruncateAt dots;
        public static Builder obtain(CharSequence s, int a, int b, TextPaint p, int w) { Builder x = new Builder(); x.s = s; x.from = a; x.to = b; x.p = p; x.width = w; return x; }
        public Builder setAlignment(Alignment a) { al = a; return this; } public Builder setIncludePad(boolean on) { pad = on; return this; } public Builder setMaxLines(int n) { max = n; return this; } public Builder setEllipsize(TextUtils.TruncateAt t) { dots = t; return this; } public StaticLayout build() { return new StaticLayout(this); }
    }
}
