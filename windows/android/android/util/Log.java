package android.util;

public final class Log {
    private static int put(String k, String tag, String s, Throwable e) { System.err.println(k + " " + tag + ": " + s); if (e != null) e.printStackTrace(); return 0; }
    public static int e(String t, String s) { return put("E", t, s, null); } public static int e(String t, String s, Throwable e) { return put("E", t, s, e); } public static int w(String t, String s) { return put("W", t, s, null); } public static int w(String t, String s, Throwable e) { return put("W", t, s, e); } public static int i(String t, String s) { return put("I", t, s, null); } public static int d(String t, String s) { return 0; }
}
