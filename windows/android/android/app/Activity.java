package android.app;

import android.content.*;
import android.net.Uri;
import android.os.Bundle;
import android.view.*;
import android.window.*;
import java.io.File;
import java.util.*;
public class Activity extends Context {
    public static final int RESULT_OK = -1, RESULT_CANCELED = 0, TRIM_MEMORY_UI_HIDDEN = 20;
    /** What only the window can do: ask for files, and show where one lies. */
    public interface Host { void pick(boolean pictures, boolean many, java.util.function.Consumer<List<File>> got); void show(File f); void minimize(); }
    public static Host host; private final Window window = new Window(); private OnBackInvokedCallback back; private Intent intent = new Intent(Intent.ACTION_MAIN);
    protected void onCreate(Bundle b) {} protected void onStart() {} protected void onResume() {} protected void onPause() {} protected void onStop() {} protected void onDestroy() {} public void onTrimMemory(int l) {} public void onWindowFocusChanged(boolean on) {} protected void onNewIntent(Intent i) {} protected void onActivityResult(int code, int result, Intent i) {} public boolean onKeyDown(int k, KeyEvent e) { return false; } public void onBackPressed() {}
    public Window getWindow() { return window; } public void setContentView(View v) { ViewRoot.now.setContent(v); } public View getCurrentFocus() { return ViewRoot.now.getFocus(); } public OnBackInvokedDispatcher getOnBackInvokedDispatcher() { return (p, c) -> back = c; } public Intent getIntent() { return intent; } public void setIntent(Intent i) { intent = i; } public boolean moveTaskToBack(boolean any) { return true; } public void finish() {} public final void runOnUiThread(Runnable r) { new android.os.Handler(android.os.Looper.getMainLooper()).post(r); }
    public void startActivity(Intent i) { Intent s = Intent.ACTION_CHOOSER.equals(i.getAction()) ? i.getParcelableExtra(Intent.EXTRA_INTENT, Intent.class) : i; Uri u = s == null ? null : s.getParcelableExtra(Intent.EXTRA_STREAM, Uri.class); if (u == null || u.file() == null) throw new UnsupportedOperationException("nothing on Windows for " + i.getAction()); host.show(u.file()); }
    public void startActivityForResult(Intent i, int code) { if (!Intent.ACTION_OPEN_DOCUMENT.equals(i.getAction())) throw new UnsupportedOperationException(i.getAction()); host.pick("image/*".equals(i.getType()), i.getBooleanExtra(Intent.EXTRA_ALLOW_MULTIPLE, false), l -> { if (l == null || l.isEmpty()) { onActivityResult(code, RESULT_CANCELED, null); return; } Intent r = new Intent(); List<Uri> u = new ArrayList<>(); for (File f : l) u.add(Uri.fromFile(f)); if (u.size() == 1) r.setData(u.get(0)); else r.setClipData(new ClipData(u)); onActivityResult(code, RESULT_OK, r); }); }
    // what Android would do
    public final void create() { onCreate(null); onStart(); onResume(); onWindowFocusChanged(true); } public final void pause() { onPause(); } public final void resume() { onResume(); } public final void stop() { onStop(); Context.flush(); } public boolean isDestroyed() { return false; } public boolean isFinishing() { return false; } public final void goBack() { if (back != null) back.onBackInvoked(); else onBackPressed(); } public final void take(Intent i) { onNewIntent(i); }
}
