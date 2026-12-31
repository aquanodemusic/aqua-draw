package android.graphics.drawable;

import android.graphics.*;
import java.util.*;
/** Shows one drawable or another, and fades between them. */
public class StateListDrawable extends Drawable implements Drawable.Callback {
    private final List<int[]> when = new ArrayList<>(); private final List<Drawable> what = new ArrayList<>(); private int now = -1, was = -1; private long since; private int in, out;
    public void addState(int[] s, Drawable d) { when.add(s); what.add(d); if (d != null) d.setCallback(this); onStateChange(getState()); }
    public void setEnterFadeDuration(int ms) { in = ms; } public void setExitFadeDuration(int ms) { out = ms; }
    @Override public boolean isStateful() { return true; }
    @Override protected boolean onStateChange(int[] s) {
        int n = -1; for (int i = 0; i < when.size() && n < 0; i++) { boolean ok = true; for (int w : when.get(i)) ok &= w < 0 ? !has(s, -w) : has(s, w); if (ok) n = i; } if (n == now) return false; boolean seen = !getBounds().isEmpty() && getCallback() != null;
        was = now; now = n; since = seen ? android.os.SystemClock.uptimeMillis() : 0; if (n >= 0 && what.get(n) != null) what.get(n).setBounds(getBounds()); invalidateSelf(); return true;
    }
    private Drawable at(int i) { return i < 0 ? null : what.get(i); }
    @Override protected void onBoundsChange(Rect b) { if (at(now) != null) at(now).setBounds(b); }
    @Override public void draw(Canvas c) {
        long t = android.os.SystemClock.uptimeMillis() - since; Drawable a = at(was), b = at(now); Rect r = getBounds(); boolean go = false;
        if (a != null && t < out) { a.setBounds(r); go = true; c.saveLayerAlpha(r.left, r.top, r.right, r.bottom, (int) (255 * (1 - t / (float) out))); a.draw(c); c.restore(); }
        if (b != null) { if (t < in) { go = true; c.saveLayerAlpha(r.left, r.top, r.right, r.bottom, (int) (255 * t / in)); b.draw(c); c.restore(); } else b.draw(c); } if (go) invalidateSelf();
    }
    @Override public int getIntrinsicWidth() { return at(now) == null ? -1 : at(now).getIntrinsicWidth(); } @Override public int getIntrinsicHeight() { return at(now) == null ? -1 : at(now).getIntrinsicHeight(); }
    @Override public void getOutline(Outline o) { if (at(now) != null) at(now).getOutline(o); } @Override public void setAlpha(int a) {} @Override public void setColorFilter(ColorFilter f) {} @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public void invalidateDrawable(Drawable x) { invalidateSelf(); } @Override public void scheduleDrawable(Drawable x, Runnable q, long w) {} @Override public void unscheduleDrawable(Drawable x, Runnable q) {}
}
