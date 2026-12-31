package android.widget;

import android.content.Context;
import android.view.*;
public class HorizontalScrollView extends Rolling {
    private boolean fill; public HorizontalScrollView(Context c) { super(c, false); } public void setFillViewport(boolean on) { fill = on; }
    @Override int range() { return getChildCount() == 0 ? 0 : Math.max(0, getChildAt(0).getWidth() - (getWidth() - getPaddingLeft() - getPaddingRight())); }
    @Override protected void measureChildWithMargins(View v, int w, int a, int h, int b) { MarginLayoutParams p = (MarginLayoutParams) v.getLayoutParams(); v.measure(MeasureSpec.makeMeasureSpec(Math.max(0, MeasureSpec.getSize(w) - getPaddingLeft() - getPaddingRight()), MeasureSpec.UNSPECIFIED), getChildMeasureSpec(h, getPaddingTop() + getPaddingBottom() + p.topMargin + p.bottomMargin + b, p.height)); }
    @Override protected void onLayout(boolean c, int l, int t, int r, int b) { super.onLayout(c, l, t, r, b); if (mScrollX > range()) scrollTo(range(), mScrollY); }
}
