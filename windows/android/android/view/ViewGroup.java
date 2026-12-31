package android.view;

import android.content.Context;
import android.graphics.*;
import java.util.*;
public abstract class ViewGroup extends View implements ViewParent {
    public static class LayoutParams { public static final int MATCH_PARENT = -1, WRAP_CONTENT = -2, FILL_PARENT = -1; public int width, height; public LayoutParams(int w, int h) { width = w; height = h; } public LayoutParams(LayoutParams o) { this(o.width, o.height); } }
    public static class MarginLayoutParams extends LayoutParams { public int leftMargin, topMargin, rightMargin, bottomMargin; public MarginLayoutParams(int w, int h) { super(w, h); } public MarginLayoutParams(LayoutParams o) { super(o); if (o instanceof MarginLayoutParams m) setMargins(m.leftMargin, m.topMargin, m.rightMargin, m.bottomMargin); } public void setMargins(int l, int t, int r, int b) { leftMargin = l; topMargin = t; rightMargin = r; bottomMargin = b; } }
    private final List<View> kids = new ArrayList<>(); private boolean clipKids = true, clipPad = true, attached, let; private View target;
    public ViewGroup(Context c) { super(c); }
    @Override protected abstract void onLayout(boolean changed, int l, int t, int r, int b);
    protected LayoutParams generateDefaultLayoutParams() { return new LayoutParams(-2, -2); } protected LayoutParams generateLayoutParams(LayoutParams p) { return p; } protected boolean checkLayoutParams(LayoutParams p) { return p != null; }
    public int getChildCount() { return kids.size(); } public View getChildAt(int i) { return i < 0 || i >= kids.size() ? null : kids.get(i); } public int indexOfChild(View v) { return kids.indexOf(v); }
    public void addView(View v) { addView(v, -1); } public void addView(View v, int i) { addView(v, i, v.getLayoutParams() != null ? v.getLayoutParams() : generateDefaultLayoutParams()); } public void addView(View v, LayoutParams p) { addView(v, -1, p); } public void addView(View v, int w, int h) { LayoutParams p = generateDefaultLayoutParams(); p.width = w; p.height = h; addView(v, -1, p); }
    public void addView(View v, int i, LayoutParams p) { if (v.parent != null) throw new IllegalStateException("The specified child already has a parent. You must call removeView() on the child's parent first."); if (!checkLayoutParams(p)) p = generateLayoutParams(p); kids.add(i < 0 ? kids.size() : i, v); v.parent = this; v.setLayoutParams(p); if (attached) v.attach(); requestLayout(); invalidate(); onViewAdded(v); } protected void onViewAdded(View v) {}
    public void removeView(View v) { int i = kids.indexOf(v); if (i >= 0) removeViewAt(i); } public void removeViewAt(int i) { View v = kids.remove(i); if (v == target) { target = null; MotionEvent e = last == null ? null : last.as(MotionEvent.ACTION_CANCEL); if (e != null) v.dispatchTouchEvent(e); } if (attached) v.detach(); v.parent = null; requestLayout(); invalidate(); } public void removeAllViews() { while (!kids.isEmpty()) removeViewAt(kids.size() - 1); } public void removeViewInLayout(View v) { removeView(v); }
    @Override public void bringChildToFront(View v) { if (kids.remove(v)) { kids.add(v); requestLayout(); invalidate(); } }
    @Override void attach() { if (attached) return; attached = true; super.attach(); for (View v : new ArrayList<>(kids)) v.attach(); } @Override void detach() { if (!attached) return; attached = false; for (View v : new ArrayList<>(kids)) v.detach(); super.detach(); } @Override void insets(WindowInsets i) { super.insets(i); for (View v : new ArrayList<>(kids)) v.insets(i); }
    public void setClipChildren(boolean on) { clipKids = on; } public void setClipToPadding(boolean on) { clipPad = on; } public boolean shouldDelayChildPressedState() { return false; } @Override public void setSelected(boolean on) { super.setSelected(on); } public void setMotionEventSplittingEnabled(boolean on) {} public void setDescendantFocusability(int f) {} public void setLayoutTransition(Object o) {}

    public static int getChildMeasureSpec(int spec, int pad, int want) {
        int m = MeasureSpec.getMode(spec), s = Math.max(0, MeasureSpec.getSize(spec) - pad); if (want >= 0) return MeasureSpec.makeMeasureSpec(want, MeasureSpec.EXACTLY); if (want == -1) return MeasureSpec.makeMeasureSpec(s, m); return MeasureSpec.makeMeasureSpec(s, m == MeasureSpec.UNSPECIFIED ? m : MeasureSpec.AT_MOST);
    }
    protected void measureChild(View v, int w, int h) { LayoutParams p = v.getLayoutParams(); v.measure(getChildMeasureSpec(w, getPaddingLeft() + getPaddingRight(), p.width), getChildMeasureSpec(h, getPaddingTop() + getPaddingBottom(), p.height)); }
    protected void measureChildWithMargins(View v, int w, int usedW, int h, int usedH) { MarginLayoutParams p = (MarginLayoutParams) v.getLayoutParams(); v.measure(getChildMeasureSpec(w, getPaddingLeft() + getPaddingRight() + p.leftMargin + p.rightMargin + usedW, p.width), getChildMeasureSpec(h, getPaddingTop() + getPaddingBottom() + p.topMargin + p.bottomMargin + usedH, p.height)); }

    /** From the back to the front: what floats higher comes later. */
    private List<View> order() { boolean z = false; for (View v : kids) z |= v.getZ() != 0; if (!z) return kids; List<View> l = new ArrayList<>(kids); l.sort((a, b) -> Float.compare(a.getZ(), b.getZ())); return l; }
    @Override protected void dispatchDraw(Canvas c) {
        boolean cut = clipPad && (getPaddingLeft() | getPaddingTop() | getPaddingRight() | getPaddingBottom()) != 0 && clipKids; if (cut) { c.save(); c.clipRect(mScrollX + getPaddingLeft(), mScrollY + getPaddingTop(), mScrollX + getWidth() - getPaddingRight(), mScrollY + getHeight() - getPaddingBottom()); }
        long t = android.os.SystemClock.uptimeMillis(); for (View v : new ArrayList<>(order())) drawChild(c, v, t); if (cut) c.restore();
    }
    protected boolean drawChild(Canvas c, View v, long t) { if (!v.moved() && v.getZ() == 0 && clipKids && c.quickReject(v.left, v.top, v.right, v.bottom)) { return false; } v.drawIn(c, clipKids && !(v instanceof ViewGroup g && !g.clipKids)); return false; }

    @Override public void requestDisallowInterceptTouchEvent(boolean on) { let = on; if (parent != null) parent.requestDisallowInterceptTouchEvent(on); } public boolean onInterceptTouchEvent(MotionEvent e) { return false; }
    private MotionEvent to(View v, MotionEvent e) { MotionEvent q = e.copy(); q.move(mScrollX - v.left, mScrollY - v.top); if (v.moved()) { Matrix i = new Matrix(); if (v.matrix().invert(i)) q.through(i); } return q; } private static boolean in(View v, MotionEvent q, int i) { return q.getX(i) >= 0 && q.getY(i) >= 0 && q.getX(i) < v.getWidth() && q.getY(i) < v.getHeight(); }
    private MotionEvent last;
    @Override public boolean dispatchTouchEvent(MotionEvent e) {
        int a = e.getActionMasked(); last = e; if (a == MotionEvent.ACTION_DOWN) { target = null; let = false; } boolean take = target == null && a != MotionEvent.ACTION_DOWN; if (!take && !let) take = onInterceptTouchEvent(e); boolean done = false;
        if (a == MotionEvent.ACTION_DOWN && !take) { List<View> l = new ArrayList<>(order()); for (int i = l.size() - 1; i >= 0; i--) { View v = l.get(i); if (v.getVisibility() != VISIBLE || v.getAlpha() <= 0 && v.getVisibility() != VISIBLE) continue; MotionEvent q = to(v, e); if (in(v, q, 0) && v.dispatchTouchEvent(q)) { target = v; done = true; break; } } }
        if (target == null) done = super.dispatchTouchEvent(e); else if (!done) { View v = target; if (take) { target = null; v.dispatchTouchEvent(to(v, e).as(MotionEvent.ACTION_CANCEL)); done = true; } else done = v.dispatchTouchEvent(to(v, e)); }
        if (a == MotionEvent.ACTION_UP || a == MotionEvent.ACTION_CANCEL) { target = null; let = false; last = null; } return done;
    }
    @Override View hovered(MotionEvent e) { List<View> l = new ArrayList<>(order()); for (int i = l.size() - 1; i >= 0; i--) { View v = l.get(i); if (v.getVisibility() != VISIBLE) continue; MotionEvent q = to(v, e); if (in(v, q, 0)) { View h = v.hovered(q); if (h != null) return h; } } return super.hovered(e); }
    @Override public boolean dispatchGenericMotionEvent(MotionEvent e) { List<View> l = new ArrayList<>(order()); for (int i = l.size() - 1; i >= 0; i--) { View v = l.get(i); if (v.getVisibility() != VISIBLE) continue; MotionEvent q = to(v, e); if (in(v, q, 0) && (v.dispatchGenericMotionEvent(q) || v instanceof ViewGroup && v.isClickable())) return true; } return super.dispatchGenericMotionEvent(e); }
    public boolean getClipChildren() { return clipKids; } public boolean getClipToPadding() { return clipPad; }
}
