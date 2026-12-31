package android.graphics.drawable;

import android.graphics.*;
public class InsetDrawable extends Drawable implements Drawable.Callback {
    private final Drawable d; private final int l, t, r, b;
    public InsetDrawable(Drawable d, int i) { this(d, i, i, i, i); } public InsetDrawable(Drawable d, int l, int t, int r, int b) { this.d = d; this.l = l; this.t = t; this.r = r; this.b = b; if (d != null) d.setCallback(this); }
    @Override public void draw(Canvas c) { d.draw(c); } @Override protected void onBoundsChange(Rect q) { d.setBounds(q.left + l, q.top + t, q.right - r, q.bottom - b); }
    @Override public boolean isStateful() { return d.isStateful(); } @Override protected boolean onStateChange(int[] s) { return d.setState(s); }
    @Override public int getIntrinsicWidth() { int w = d.getIntrinsicWidth(); return w < 0 ? w : w + l + r; } @Override public int getIntrinsicHeight() { int h = d.getIntrinsicHeight(); return h < 0 ? h : h + t + b; }
    @Override public boolean getPadding(Rect q) { q.set(l, t, r, b); return (l | t | r | b) != 0; }
    @Override public void getOutline(Outline o) { d.getOutline(o); } @Override public void setAlpha(int a) { d.setAlpha(a); } @Override public void setColorFilter(ColorFilter f) { d.setColorFilter(f); } @Override public int getOpacity() { return PixelFormat.TRANSLUCENT; }
    @Override public void invalidateDrawable(Drawable x) { invalidateSelf(); } @Override public void scheduleDrawable(Drawable x, Runnable q, long w) {} @Override public void unscheduleDrawable(Drawable x, Runnable q) {}
}
