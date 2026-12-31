package android.text;

/** Says what may be typed: null for all of it, or what comes instead. */
public interface InputFilter {
    CharSequence filter(CharSequence s, int from, int to, CharSequence in, int at, int until);
    class LengthFilter implements InputFilter { public final int max; public LengthFilter(int n) { max = n; } @Override public CharSequence filter(CharSequence s, int a, int b, CharSequence in, int c, int d) { return null; } }
}
