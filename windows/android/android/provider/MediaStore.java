package android.provider;

import android.net.Uri;
public final class MediaStore {
    public static final String VOLUME_EXTERNAL_PRIMARY = "external_primary";
    public interface MediaColumns { String DISPLAY_NAME = "_display_name", MIME_TYPE = "mime_type", RELATIVE_PATH = "relative_path", IS_PENDING = "is_pending"; }
    public static final class Images { public static final class Media implements MediaColumns { public static Uri getContentUri(String v) { return Uri.parse("content://media/images"); } } }
    public static final class Downloads implements MediaColumns { public static Uri getContentUri(String v) { return Uri.parse("content://media/downloads"); } }
}
