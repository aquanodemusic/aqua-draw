package android.content.res;

import android.graphics.Typeface;
import android.graphics.drawable.*;
import android.util.DisplayMetrics;
import java.io.*;
import java.nio.charset.StandardCharsets;
import java.util.*;
public class Resources {
    public static final Resources ONE = new Resources(); private final DisplayMetrics m = new DisplayMetrics(); private final Map<Integer, String> names = new HashMap<>(); private final Map<Integer, Drawable> drawn = new HashMap<>(); private final Map<Integer, Typeface> fonts = new HashMap<>();
    private Resources() { try { for (Class<?> c : Class.forName("com.wavecurve.draw.R").getClasses()) for (var f : c.getFields()) names.put(f.getInt(null), c.getSimpleName() + "/" + f.getName()); } catch (ReflectiveOperationException e) { throw new IllegalStateException(e); } }
    public DisplayMetrics getDisplayMetrics() { return m; }
    private static byte[] read(String n) { try (InputStream i = Resources.class.getResourceAsStream("/res/" + n)) { if (i == null) throw new FileNotFoundException(n); return i.readAllBytes(); } catch (IOException e) { throw new IllegalArgumentException("no such resource: " + n, e); } }
    public synchronized Drawable getDrawable(int id) { Drawable d = drawn.get(id); if (d == null) { d = VectorDrawable.read(new String(read(names.get(id) + ".xml"), StandardCharsets.UTF_8), m.density); drawn.put(id, d); } return d.mutate(); }
    public synchronized Typeface getFont(int id) { return fonts.computeIfAbsent(id, i -> Typeface.of(read(names.get(i) + ".ttf"))); } public String getString(int id) { return names.get(id); }
    /** Icons come in the size that the screen needs. */
    public synchronized void forget() { drawn.clear(); }
}
