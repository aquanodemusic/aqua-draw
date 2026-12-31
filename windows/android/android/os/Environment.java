package android.os;

import java.io.File;
public class Environment {
    public static final String DIRECTORY_PICTURES = "Pictures", DIRECTORY_DOWNLOADS = "Download";
    public static File getExternalStorageDirectory() { return new File(System.getProperty("user.home")); }
    /** There is no need for a browser of our own: Windows has a dialog for that. */
    public static boolean isExternalStorageManager() { return false; } public static boolean isExternalStorageManager(File f) { return false; }
    /** Where Windows keeps such files; [first] is the first folder of a path that Android uses. */
    public static File place(String path) { String p = path.replace('\\', '/'); int i = p.indexOf('/'); String a = i < 0 ? p : p.substring(0, i), b = i < 0 ? "" : p.substring(i + 1); boolean pics = a.equals(DIRECTORY_PICTURES); File f = new File(System.getProperty(pics ? "aqua.pictures" : "aqua.downloads", System.getProperty("user.home") + (pics ? "/Pictures" : "/Downloads"))); return b.isEmpty() ? f : new File(f, b); }
}
