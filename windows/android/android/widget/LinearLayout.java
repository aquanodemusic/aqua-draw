package android.widget;

import android.content.Context;
import android.view.*;
public class LinearLayout extends ViewGroup {
    public static final int HORIZONTAL = 0, VERTICAL = 1; private int way, gravity = Gravity.START | Gravity.TOP, total; private boolean aligned = true; private int up;
    public static class LayoutParams extends ViewGroup.MarginLayoutParams { public float weight; public int gravity = -1; public LayoutParams(int w, int h) { super(w, h); } public LayoutParams(int w, int h, float q) { super(w, h); weight = q; } public LayoutParams(ViewGroup.LayoutParams o) { super(o); if (o instanceof LayoutParams l) { weight = l.weight; gravity = l.gravity; } } }
    public LinearLayout(Context c) { super(c); }
    @Override protected LayoutParams generateDefaultLayoutParams() { return new LayoutParams(way == HORIZONTAL ? -2 : -1, -2); } @Override protected ViewGroup.LayoutParams generateLayoutParams(ViewGroup.LayoutParams p) { return new LayoutParams(p); } @Override protected boolean checkLayoutParams(ViewGroup.LayoutParams p) { return p instanceof LayoutParams; }
    public int getOrientation() { return way; } public void setOrientation(int o) { if (o != way) { way = o; requestLayout(); } } public int getGravity() { return gravity; } public void setGravity(int g) { if ((g & 0x00800007) == 0) g |= Gravity.START; if ((g & 0x70) == 0) g |= Gravity.TOP; if (g != gravity) { gravity = g; requestLayout(); } } public void setBaselineAligned(boolean on) { aligned = on; } public void setWeightSum(float s) {}
    private static LayoutParams lp(View v) { return (LayoutParams) v.getLayoutParams(); } private static int beside(LayoutParams p) { return p.leftMargin + p.rightMargin; } private static int above(LayoutParams p) { return p.topMargin + p.bottomMargin; }
    // along: the way its children follow each other; across: the other one
    @Override protected void onMeasure(int w, int h) {
        boolean ver = way == VERTICAL; int alongSpec = ver ? h : w, acrossSpec = ver ? w : h, mode = MeasureSpec.getMode(alongSpec), padAlong = ver ? getPaddingTop() + getPaddingBottom() : getPaddingLeft() + getPaddingRight(), padAcross = ver ? getPaddingLeft() + getPaddingRight() : getPaddingTop() + getPaddingBottom(); boolean exact = mode == MeasureSpec.EXACTLY, free = MeasureSpec.getMode(acrossSpec) != MeasureSpec.EXACTLY; float weights = 0; int taken = 0; total = 0; boolean skipped = false; int n = getChildCount();
        for (int i = 0; i < n; i++) {
            View v = getChildAt(i); if (v.getVisibility() == GONE) continue; LayoutParams p = lp(v); weights += p.weight; int size = ver ? p.height : p.width; boolean rest = size == 0 && p.weight > 0; int margin = ver ? above(p) : beside(p); if (exact && rest) { total += margin; skipped = true; continue; }
            if (rest) { if (ver) p.height = -2; else p.width = -2; } int used = weights == 0 ? total : 0; if (ver) measureChildWithMargins(v, w, 0, h, used); else measureChildWithMargins(v, w, used, h, 0); int s = ver ? v.getMeasuredHeight() : v.getMeasuredWidth(); if (rest) { if (ver) p.height = 0; else p.width = 0; taken += s; } total += s + margin;
        }
        total += padAlong; int size = resolveSize(Math.max(total, ver ? getSuggestedMinimumHeight() : getSuggestedMinimumWidth()), alongSpec), left = size - total + taken;
        if (skipped || (left != 0 && weights > 0)) {
            float sum = weights; total = 0;
            for (int i = 0; i < n; i++) {
                View v = getChildAt(i); if (v.getVisibility() == GONE) continue; LayoutParams p = lp(v);
                if (p.weight > 0) { int share = (int) (p.weight * left / sum); left -= share; sum -= p.weight; int s = (ver ? p.height : p.width) == 0 ? share : (ver ? v.getMeasuredHeight() : v.getMeasuredWidth()) + share; int along = MeasureSpec.makeMeasureSpec(Math.max(0, s), MeasureSpec.EXACTLY); if (ver) v.measure(getChildMeasureSpec(w, padAcross + beside(p), p.width), along); else v.measure(along, getChildMeasureSpec(h, padAcross + above(p), p.height)); }
                total += (ver ? v.getMeasuredHeight() + above(p) : v.getMeasuredWidth() + beside(p));
            } total += padAlong;
        }
        int most = 0, others = 0, below = 0; up = 0; boolean fill = true, match = false;
        for (int i = 0; i < n; i++) {
            View v = getChildAt(i); if (v.getVisibility() == GONE) continue; LayoutParams p = lp(v); int s = ver ? v.getMeasuredWidth() + beside(p) : v.getMeasuredHeight() + above(p); boolean m = (ver ? p.width : p.height) == -1; fill &= m; match |= m && free; most = Math.max(most, s); others = Math.max(others, m && free ? (ver ? beside(p) : above(p)) : s);
            if (!ver && aligned && !m) { int q = v.getBaseline(); if (q >= 0) { up = Math.max(up, q + p.topMargin); below = Math.max(below, s - q - p.topMargin); } }
        }
        if (!ver && aligned) most = Math.max(most, up + below); if (!fill && free) most = match ? Math.max(others, up + below) : most; most = Math.max(most + padAcross, ver ? getSuggestedMinimumWidth() : getSuggestedMinimumHeight()); int across = resolveSize(most, acrossSpec); if (ver) setMeasuredDimension(across, size); else setMeasuredDimension(size, across);
        // those who want all of the room get as much as the largest one
        if (match) for (int i = 0; i < n; i++) { View v = getChildAt(i); if (v.getVisibility() == GONE) continue; LayoutParams p = lp(v); if ((ver ? p.width : p.height) != -1) continue; int a = MeasureSpec.makeMeasureSpec(Math.max(0, across - padAcross - (ver ? beside(p) : above(p))), MeasureSpec.EXACTLY), b = MeasureSpec.makeMeasureSpec(ver ? v.getMeasuredHeight() : v.getMeasuredWidth(), MeasureSpec.EXACTLY); if (ver) v.measure(a, b); else v.measure(b, a); }
    }
    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int w = r - l, h = b - t, g = gravity; if (way == VERTICAL) {
            int y = switch (g & 0x70) { case 0x50 -> getPaddingTop() + h - total; case 0x10 -> getPaddingTop() + (h - total) / 2; default -> getPaddingTop(); }, room = w - getPaddingLeft() - getPaddingRight();
            for (int i = 0; i < getChildCount(); i++) { View v = getChildAt(i); if (v.getVisibility() == GONE) continue; LayoutParams p = lp(v); int cw = v.getMeasuredWidth(), ch = v.getMeasuredHeight(), k = p.gravity < 0 ? g : p.gravity; int x = switch (k & 7) { case 1 -> getPaddingLeft() + (room - cw) / 2 + p.leftMargin - p.rightMargin; case 5 -> w - getPaddingRight() - cw - p.rightMargin; default -> getPaddingLeft() + p.leftMargin; }; y += p.topMargin; v.layout(x, y, x + cw, y + ch); y += ch + p.bottomMargin; }
        } else {
            int x = switch (g & 7) { case 5 -> getPaddingLeft() + w - total; case 1 -> getPaddingLeft() + (w - total) / 2; default -> getPaddingLeft(); }, room = h - getPaddingTop() - getPaddingBottom();
            for (int i = 0; i < getChildCount(); i++) { View v = getChildAt(i); if (v.getVisibility() == GONE) continue; LayoutParams p = lp(v); int cw = v.getMeasuredWidth(), ch = v.getMeasuredHeight(), k = p.gravity < 0 ? g : p.gravity, q = aligned && p.height != -1 ? v.getBaseline() : -1; int y = switch (k & 0x70) { case 0x10 -> getPaddingTop() + (room - ch) / 2 + p.topMargin - p.bottomMargin; case 0x50 -> h - getPaddingBottom() - ch - p.bottomMargin; default -> getPaddingTop() + p.topMargin + (q >= 0 ? up - q - p.topMargin : 0); }; x += p.leftMargin; v.layout(x, y, x + cw, y + ch); x += cw + p.rightMargin; }
        }
    }
    public boolean isBaselineAligned() { return aligned; }
}
