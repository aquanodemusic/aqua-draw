package android.widget;

import android.content.Context;
import android.view.*;
import java.util.*;
public class FrameLayout extends ViewGroup {
    public static class LayoutParams extends ViewGroup.MarginLayoutParams { public int gravity = -1; public LayoutParams(int w, int h) { super(w, h); } public LayoutParams(int w, int h, int g) { super(w, h); gravity = g; } public LayoutParams(ViewGroup.LayoutParams o) { super(o); if (o instanceof LayoutParams l) gravity = l.gravity; } }
    public FrameLayout(Context c) { super(c); }
    @Override protected LayoutParams generateDefaultLayoutParams() { return new LayoutParams(-1, -1); } @Override protected ViewGroup.LayoutParams generateLayoutParams(ViewGroup.LayoutParams p) { return new LayoutParams(p); } @Override protected boolean checkLayoutParams(ViewGroup.LayoutParams p) { return p instanceof LayoutParams; }
    @Override protected void onMeasure(int w, int h) {
        boolean open = MeasureSpec.getMode(w) != MeasureSpec.EXACTLY || MeasureSpec.getMode(h) != MeasureSpec.EXACTLY; int mw = 0, mh = 0; List<View> match = new ArrayList<>();
        for (int i = 0; i < getChildCount(); i++) { View v = getChildAt(i); if (v.getVisibility() == GONE) continue; measureChildWithMargins(v, w, 0, h, 0); LayoutParams p = (LayoutParams) v.getLayoutParams(); mw = Math.max(mw, v.getMeasuredWidth() + p.leftMargin + p.rightMargin); mh = Math.max(mh, v.getMeasuredHeight() + p.topMargin + p.bottomMargin); if (open && (p.width == -1 || p.height == -1)) match.add(v); }
        mw = Math.max(mw + getPaddingLeft() + getPaddingRight(), getSuggestedMinimumWidth()); mh = Math.max(mh + getPaddingTop() + getPaddingBottom(), getSuggestedMinimumHeight()); setMeasuredDimension(resolveSize(mw, w), resolveSize(mh, h));
        if (match.size() > 1) for (View v : match) { LayoutParams p = (LayoutParams) v.getLayoutParams(); int pw = getPaddingLeft() + getPaddingRight() + p.leftMargin + p.rightMargin, ph = getPaddingTop() + getPaddingBottom() + p.topMargin + p.bottomMargin;
            v.measure(p.width == -1 ? MeasureSpec.makeMeasureSpec(Math.max(0, getMeasuredWidth() - pw), MeasureSpec.EXACTLY) : getChildMeasureSpec(w, pw, p.width), p.height == -1 ? MeasureSpec.makeMeasureSpec(Math.max(0, getMeasuredHeight() - ph), MeasureSpec.EXACTLY) : getChildMeasureSpec(h, ph, p.height)); }
    }
    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        int x0 = getPaddingLeft(), y0 = getPaddingTop(), x1 = r - l - getPaddingRight(), y1 = b - t - getPaddingBottom();
        for (int i = 0; i < getChildCount(); i++) { View v = getChildAt(i); if (v.getVisibility() == GONE) continue; LayoutParams p = (LayoutParams) v.getLayoutParams(); int w = v.getMeasuredWidth(), h = v.getMeasuredHeight(), g = p.gravity == -1 ? Gravity.TOP | Gravity.START : p.gravity;
            int x = switch (g & 7) { case 1 -> x0 + (x1 - x0 - w) / 2 + p.leftMargin - p.rightMargin; case 5 -> x1 - w - p.rightMargin; default -> x0 + p.leftMargin; }, y = switch (g & 0x70) { case 0x10 -> y0 + (y1 - y0 - h) / 2 + p.topMargin - p.bottomMargin; case 0x50 -> y1 - h - p.bottomMargin; default -> y0 + p.topMargin; }; v.layout(x, y, x + w, y + h); }
    }
}
