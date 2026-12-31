package android.graphics.drawable;

import android.graphics.*;
public abstract class Drawable {
    public interface Callback { void invalidateDrawable(Drawable d); void scheduleDrawable(Drawable d, Runnable r, long when); void unscheduleDrawable(Drawable d, Runnable r); }
    private Rect bounds = new Rect(); private int[] state = new int[0]; private Callback host;
    public abstract void draw(Canvas c);
    public abstract void setAlpha(int a);
    public abstract void setColorFilter(ColorFilter f);
    public abstract int getOpacity();
    public int getAlpha() { return 255; }
    public void setBounds(int l, int t, int r, int b) { if (l != bounds.left || t != bounds.top || r != bounds.right || b != bounds.bottom) { bounds = new Rect(l, t, r, b); onBoundsChange(bounds); invalidateSelf(); } }
    public void setBounds(Rect r) { setBounds(r.left, r.top, r.right, r.bottom); }
    public final Rect getBounds() { return bounds; }
    protected void onBoundsChange(Rect r) {}
    public int getIntrinsicWidth() { return -1; }
    public int getIntrinsicHeight() { return -1; }
    public int getMinimumWidth() { return Math.max(0, getIntrinsicWidth()); }
    public int getMinimumHeight() { return Math.max(0, getIntrinsicHeight()); }
    public Drawable mutate() { return this; }
    public void setTint(int c) {}
    public boolean isStateful() { return false; }
    public boolean setState(int[] s) { if (java.util.Arrays.equals(s, state)) return false; state = s; return onStateChange(s); }
    public int[] getState() { return state; }
    protected boolean onStateChange(int[] s) { return false; }
    public boolean getPadding(Rect r) { r.setEmpty(); return false; }
    public void getOutline(Outline o) { o.setRect(bounds.left, bounds.top, bounds.right, bounds.bottom); o.setAlpha(0); }
    public final void setCallback(Callback c) { host = c; }
    public Callback getCallback() { return host; }
    public void invalidateSelf() { if (host != null) host.invalidateDrawable(this); }
    public static boolean has(int[] s, int what) { for (int x : s) if (x == what) return true; return false; }
}
