package android.content;

import android.database.Cursor;
import android.net.Uri;
import java.io.*;
public class ContentResolver {
    public InputStream openInputStream(Uri u) throws FileNotFoundException { return new BufferedInputStream(new FileInputStream(u.file())); }
    public OutputStream openOutputStream(Uri u) throws FileNotFoundException { return new BufferedOutputStream(new FileOutputStream(u.file()), 1 << 16); }
    /** A new file where Android would have put it. */
    public Uri insert(Uri u, ContentValues v) { File d = android.os.Environment.place(v.getAsString("relative_path")); if (!d.isDirectory() && !d.mkdirs()) return null; String n = v.getAsString("_display_name"); File f = new File(d, n); int dot = n.lastIndexOf('.'); for (int i = 2; f.exists(); i++) f = new File(d, n.substring(0, dot) + " (" + i + ")" + n.substring(dot)); return Uri.fromFile(f); }
    public int update(Uri u, ContentValues v, String w, String[] a) { return 1; } public int delete(Uri u, String w, String[] a) { return u.file() != null && u.file().delete() ? 1 : 0; } public Cursor query(Uri u, String[] p, String s, String[] a, String o) { return null; }
}
