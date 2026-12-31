package android.text;

public class TextUtils {
    public enum TruncateAt { START, MIDDLE, END, MARQUEE }
    public static boolean isEmpty(CharSequence s) { return s == null || s.length() == 0; }
    public static CharSequence ellipsize(CharSequence t, TextPaint p, float w, TruncateAt where) {
        String s = t.toString(); if (p.measureText(s) <= w) return t; if (p.measureText("…") > w) return ""; int lo = 0, hi = s.length(); while (lo < hi) { int m = (lo + hi + 1) / 2; if (p.measureText(cut(s, m, where)) <= w) lo = m; else hi = m - 1; } return cut(s, lo, where);
    }
    private static String cut(String s, int n, TruncateAt w) { int l = s.length(); return w == TruncateAt.START ? "…" + s.substring(l - n) : w == TruncateAt.MIDDLE ? s.substring(0, (n + 1) / 2) + "…" + s.substring(l - n / 2) : s.substring(0, n) + "…"; }
}
