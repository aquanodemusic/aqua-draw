package android.content;

import android.net.Uri;
import android.os.Parcelable;
import java.util.*;
public class Intent implements Parcelable {
    public static final String ACTION_SEND = "android.intent.action.SEND", ACTION_MAIN = "android.intent.action.MAIN", ACTION_VIEW = "android.intent.action.VIEW", ACTION_OPEN_DOCUMENT = "android.intent.action.OPEN_DOCUMENT", ACTION_CHOOSER = "android.intent.action.CHOOSER", CATEGORY_OPENABLE = "android.intent.category.OPENABLE", EXTRA_STREAM = "android.intent.extra.STREAM", EXTRA_ALLOW_MULTIPLE = "android.intent.extra.ALLOW_MULTIPLE", EXTRA_MIME_TYPES = "android.intent.extra.MIME_TYPES", EXTRA_INTENT = "android.intent.extra.INTENT";
    public static final int FLAG_GRANT_READ_URI_PERMISSION = 1; private String action, type; private Uri data; private ClipData clip; private final Map<String, Object> extra = new HashMap<>();
    public Intent() {} public Intent(String a) { action = a; } public Intent(String a, Uri u) { action = a; data = u; }
    public String getAction() { return action; } public Intent setAction(String a) { action = a; return this; } public String getType() { return type; } public Intent setType(String t) { type = t; return this; } public Uri getData() { return data; } public Intent setData(Uri u) { data = u; return this; } public ClipData getClipData() { return clip; } public void setClipData(ClipData c) { clip = c; }
    public Intent addCategory(String c) { return this; } public Intent addFlags(int f) { return this; } public Intent putExtra(String k, boolean v) { extra.put(k, v); return this; } public Intent putExtra(String k, String[] v) { extra.put(k, v); return this; } public Intent putExtra(String k, String v) { extra.put(k, v); return this; } public Intent putExtra(String k, Parcelable v) { extra.put(k, v); return this; }
    public boolean getBooleanExtra(String k, boolean d) { return extra.get(k) instanceof Boolean b ? b : d; } @SuppressWarnings("unchecked") public <T extends Parcelable> T getParcelableExtra(String k) { return (T) extra.get(k); } public <T> T getParcelableExtra(String k, Class<T> c) { Object o = extra.get(k); return c.isInstance(o) ? c.cast(o) : null; }
    public static Intent createChooser(Intent i, CharSequence title) { return new Intent(ACTION_CHOOSER).putExtra(EXTRA_INTENT, i); }
}
