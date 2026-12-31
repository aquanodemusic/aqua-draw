package android.net;

import java.io.File;
public class Uri implements android.os.Parcelable {
    private final String s; private final File f; private Uri(String s, File f) { this.s = s; this.f = f; } public static Uri parse(String s) { return new Uri(s, null); } public static Uri fromFile(File f) { return new Uri(f.toURI().toString(), f); }
    public File file() { return f; } public String getLastPathSegment() { if (f != null) return f.getName(); int i = s.lastIndexOf('/'); return i < 0 ? s : s.substring(i + 1); } @Override public String toString() { return s; }
}
