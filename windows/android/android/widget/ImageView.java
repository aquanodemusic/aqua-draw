package android.widget;

import android.content.Context;
import android.graphics.*;
import android.graphics.drawable.*;
import android.view.View;
public class ImageView extends View {
    public enum ScaleType { MATRIX, FIT_XY, FIT_START, FIT_CENTER, FIT_END, CENTER, CENTER_CROP, CENTER_INSIDE } private Drawable d; private ScaleType how = ScaleType.FIT_CENTER; public ImageView(Context c) { super(c); } public Drawable getDrawable() { return d; } public void setScaleType(ScaleType t) { how = t; invalidate(); }
    public void setImageDrawable(Drawable n) { if (n == d) return; int w = d == null ? -1 : d.getIntrinsicWidth(), h = d == null ? -1 : d.getIntrinsicHeight(); if (d != null) d.setCallback(null); d = n; if (n != null) n.setCallback(this); if (n == null || n.getIntrinsicWidth() != w || n.getIntrinsicHeight() != h) requestLayout(); invalidate(); } public void setImageBitmap(Bitmap b) { setImageDrawable(b == null ? null : new BitmapDrawable(null, b)); } public void setImageResource(int id) { setImageDrawable(getContext().getDrawable(id)); } public void setImageTintList(Object o) {} public void setAdjustViewBounds(boolean on) {}
    @Override protected void onMeasure(int w, int h) { int iw = d == null ? 0 : Math.max(0, d.getIntrinsicWidth()), ih = d == null ? 0 : Math.max(0, d.getIntrinsicHeight()); setMeasuredDimension(resolveSize(Math.max(iw + getPaddingLeft() + getPaddingRight(), getSuggestedMinimumWidth()), w), resolveSize(Math.max(ih + getPaddingTop() + getPaddingBottom(), getSuggestedMinimumHeight()), h)); }
    @Override protected void onDraw(Canvas c) {
        if (d == null) return; int l = getPaddingLeft(), t = getPaddingTop(), w = getWidth() - l - getPaddingRight(), h = getHeight() - t - getPaddingBottom(), iw = d.getIntrinsicWidth(), ih = d.getIntrinsicHeight(); if (w <= 0 || h <= 0) return; if (iw <= 0 || ih <= 0 || how == ScaleType.FIT_XY) { d.setBounds(l, t, l + w, t + h); d.draw(c); return; }
        float a = w / (float) iw, b = h / (float) ih, k = switch (how) { case CENTER, MATRIX -> 1; case CENTER_CROP -> Math.max(a, b); case CENTER_INSIDE -> Math.min(1, Math.min(a, b)); default -> Math.min(a, b); }; float x = (w - iw * k) / 2, y = (h - ih * k) / 2; if (how == ScaleType.FIT_START) x = y = 0; c.save(); c.clipRect(l, t, l + w, t + h); c.translate(l + (k == 1 ? Math.round(x) : x), t + (k == 1 ? Math.round(y) : y)); c.scale(k, k); d.setBounds(0, 0, iw, ih); d.draw(c); c.restore();
    }
    public ScaleType getScaleType() { return how; }
}
