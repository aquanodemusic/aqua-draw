package android.text;

public class SpannableString implements CharSequence { private final String s; public Object span; public SpannableString(CharSequence s) { this.s = s.toString(); } public void setSpan(Object o, int a, int b, int f) { span = o; } @Override public int length() { return s.length(); } @Override public char charAt(int i) { return s.charAt(i); } @Override public CharSequence subSequence(int a, int b) { return s.substring(a, b); } @Override public String toString() { return s; } }
