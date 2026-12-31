package android.content;

import android.content.res.*;
import android.graphics.drawable.*;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.nio.file.*;
import java.util.*;
import java.util.concurrent.*;
public class Context {
    public static final int MODE_PRIVATE = 0; private static final Context APP = new Context(); private static final Map<String, Prefs> PREFS = new HashMap<>(); private static final ExecutorService DISK = Executors.newSingleThreadExecutor(r -> { Thread t = new Thread(r, "settings"); t.setDaemon(true); return t; });
    /** The folder with everything that belongs to the user. */
    public static File home() { return new File(System.getProperty("aqua.home", System.getProperty("user.home") + "/.aquadraw")); }
    private static File made(File f) { f.mkdirs(); return f; }
    public Context getApplicationContext() { return APP; } public String getPackageName() { return "com.wavecurve.aquadraw"; } public File getFilesDir() { return made(new File(home(), "files")); } public File getCacheDir() { return made(new File(home(), "cache")); }
    public AssetManager getAssets() { return AssetManager.ONE; } public Resources getResources() { return Resources.ONE; } public ContentResolver getContentResolver() { return new ContentResolver(); } public Drawable getDrawable(int id) { return Resources.ONE.getDrawable(id); } public String getString(int id) { return Resources.ONE.getString(id); }
    @SuppressWarnings("unchecked") public <T> T getSystemService(Class<T> c) { try { return c.getDeclaredConstructor().newInstance(); } catch (ReflectiveOperationException e) { return null; } }
    public synchronized SharedPreferences getSharedPreferences(String n, int mode) { synchronized (PREFS) { return PREFS.computeIfAbsent(n, Prefs::new); } }
    /** Waits until everything has been written. */
    public static void flush() { try { DISK.submit(() -> {}).get(10, TimeUnit.SECONDS); } catch (Exception e) { android.util.Log.e("AquaDraw", "settings", e); } }

    private static final class Prefs implements SharedPreferences {
        private final Path file; private final Map<String, String> m = new HashMap<>();
        Prefs(String n) { file = made(new File(home(), "settings")).toPath().resolve(n + ".json"); for (Path p : List.of(file, file.resolveSibling(n + ".old"))) try { org.json.JSONObject o = new org.json.JSONObject(Files.readString(p)); for (String k : o.keySet()) m.put(k, o.getString(k)); break; } catch (Exception e) { if (Files.exists(p)) android.util.Log.w("AquaDraw", "settings can't be read: " + e); } }
        @Override public synchronized String getString(String k, String d) { return m.getOrDefault(k, d); } @Override public synchronized boolean contains(String k) { return m.containsKey(k); }
        @Override public Editor edit() { Map<String, String> put = new HashMap<>(); return new Editor() {
            @Override public Editor putString(String k, String v) { put.put(k, v); return this; } @Override public Editor remove(String k) { put.put(k, null); return this; }
            @Override public void apply() { String s = take(); DISK.execute(() -> write(s)); } @Override public boolean commit() { return write(take()); }
            private String take() { synchronized (Prefs.this) { put.forEach((k, v) -> { if (v == null) m.remove(k); else m.put(k, v); }); org.json.JSONObject o = new org.json.JSONObject(); m.forEach(o::put); return o.toString(); } } }; }
        /** First next to it, so that there always is one that is whole. */
        private boolean write(String s) { try { Path t = file.resolveSibling(file.getFileName() + ".new"); Files.write(t, s.getBytes(StandardCharsets.UTF_8)); if (Files.exists(file)) Files.copy(file, file.resolveSibling(file.getFileName().toString().replace(".json", ".old")), StandardCopyOption.REPLACE_EXISTING); Files.move(t, file, StandardCopyOption.REPLACE_EXISTING); return true; } catch (IOException e) { android.util.Log.e("AquaDraw", "settings", e); return false; } }
    }
}
