package android.widget;

import android.content.Context;
import android.view.*;
public class ScrollView extends Rolling {
    private boolean fill; public ScrollView(Context c) { super(c, true); } public void setFillViewport(boolean on) { fill = on; }
    @Override int range() { return getChildCount() == 0 ? 0 : Math.max(0, getChildAt(0).getHeight() - (getHeight() - getPaddingTop() - getPaddingBottom())); }
    @Override protected void measureChildWithMargins(View v, int w, int a, int h, int b) { MarginLayoutParams p = (MarginLayoutParams) v.getLayoutParams(); v.measure(getChildMeasureSpec(w, getPaddingLeft() + getPaddingRight() + p.leftMargin + p.rightMargin + a, p.width), MeasureSpec.makeMeasureSpec(Math.max(0, MeasureSpec.getSize(h) - getPaddingTop() - getPaddingBottom()), MeasureSpec.UNSPECIFIED)); if (fill && MeasureSpec.getMode(h) == MeasureSpec.EXACTLY && v.getMeasuredHeight() < MeasureSpec.getSize(h)) v.measure(getChildMeasureSpec(w, getPaddingLeft() + getPaddingRight(), p.width), h); }
    @Override protected void onLayout(boolean c, int l, int t, int r, int b) { super.onLayout(c, l, t, r, b); if (mScrollY > range()) scrollTo(mScrollX, range()); }
}
