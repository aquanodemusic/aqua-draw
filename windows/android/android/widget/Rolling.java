package android.widget;

import android.content.Context;
import android.view.*;
/** What everything that scrolls has in common: it follows a finger, goes on by itself, and listens to the wheel. */
abstract class Rolling extends FrameLayout {
    private final boolean down; private final OverScroller run; private VelocityTracker pace; private float last, x0, y0; private boolean drags;
    Rolling(Context c, boolean down) { super(c); this.down = down; run = new OverScroller(c); }
    /** How far it can go. */
    abstract int range(); int at() { return down ? mScrollY : mScrollX; } private void go(int p) { p = Math.max(0, Math.min(range(), p)); if (down) super.scrollTo(mScrollX, p); else super.scrollTo(p, mScrollY); }
    @Override public void scrollTo(int x, int y) { super.scrollTo(down ? x : Math.max(0, Math.min(x, range())), down ? Math.max(0, Math.min(y, range())) : y); }
    public final void smoothScrollTo(int x, int y) { int to = Math.max(0, Math.min(range(), down ? y : x)); run.startScroll(mScrollX, mScrollY, down ? 0 : to - mScrollX, down ? to - mScrollY : 0, 260); invalidate(); } public final void smoothScrollBy(int x, int y) { smoothScrollTo(mScrollX + x, mScrollY + y); }
    @Override public void computeScroll() { if (run.computeScrollOffset()) { go(down ? run.getCurrY() : run.getCurrX()); invalidate(); } }
    @Override public boolean shouldDelayChildPressedState() { return range() > 0; } @Override protected int[] beyond() { int a = at(), b = Math.max(0, range() - a); return down ? new int[]{0, a, 0, b} : new int[]{a, 0, b, 0}; }
    @Override public boolean canScrollVertically(int d) { return down && (d < 0 ? at() > 0 : at() < range()); } @Override public boolean canScrollHorizontally(int d) { return !down && (d < 0 ? at() > 0 : at() < range()); }
    private float along(MotionEvent e) { return down ? e.getY() : e.getX(); }
    private boolean starts(MotionEvent e) { if (drags) return true; float s = ViewConfiguration.get(null).getScaledTouchSlop(), dx = Math.abs(e.getX() - x0), dy = Math.abs(e.getY() - y0); if (range() > 0 && (down ? dy : dx) > s && (down ? dy : dx) > (down ? dx : dy) * .8f) { drags = true; last = along(e); if (getParent() != null) getParent().requestDisallowInterceptTouchEvent(true); } return drags; }
    @Override public boolean onInterceptTouchEvent(MotionEvent e) { switch (e.getActionMasked()) { case MotionEvent.ACTION_DOWN -> { x0 = e.getX(); y0 = e.getY(); last = along(e); drags = !run.isFinished(); run.abortAnimation(); pace = VelocityTracker.obtain(); pace.addMovement(e); } case MotionEvent.ACTION_MOVE -> { if (pace != null) pace.addMovement(e); return starts(e); } case MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> drags = false; default -> {} } return drags; }
    @Override public boolean onTouchEvent(MotionEvent e) {
        if (getChildCount() == 0) return false; if (pace == null) pace = VelocityTracker.obtain();
        switch (e.getActionMasked()) { case MotionEvent.ACTION_DOWN -> { x0 = e.getX(); y0 = e.getY(); last = along(e); pace.clear(); pace.addMovement(e); run.abortAnimation(); } case MotionEvent.ACTION_MOVE -> { pace.addMovement(e); if (starts(e)) { float p = along(e); int d = Math.round(last - p); go(at() + d); last -= d; } }
            case MotionEvent.ACTION_UP -> { if (drags) { pace.computeCurrentVelocity(1000); float v = down ? pace.getYVelocity() : pace.getXVelocity(); if (Math.abs(v) > ViewConfiguration.get(null).getScaledMinimumFlingVelocity()) { run.fling(mScrollX, mScrollY, down ? 0 : -(int) v, down ? -(int) v : 0, 0, down ? 0 : range(), 0, down ? range() : 0); invalidate(); } } else tapped(e.getX(), e.getY()); drags = false; } case MotionEvent.ACTION_CANCEL -> drags = false; default -> {} } return true;
    }
    void tapped(float x, float y) {}
    @Override public boolean onGenericMotionEvent(MotionEvent e) {
        if (e.getActionMasked() != MotionEvent.ACTION_SCROLL || range() <= 0) return false; float v = e.getAxisValue(MotionEvent.AXIS_VSCROLL), h = e.getAxisValue(MotionEvent.AXIS_HSCROLL), by = down ? -v : h != 0 ? h : (e.getMetaState() & KeyEvent.META_SHIFT_ON) != 0 || !below(v) ? -v : 0; if (by == 0) return false; int was = at(), to = Math.max(0, Math.min(range(), (run.isFinished() ? was : was) + Math.round(by * 56 * getResources().getDisplayMetrics().density))); if (to == was) return down; run.abortAnimation(); go(to); return true;
    }
    /** Whether something around it can still go up or down, which the wheel is for in the first place. */
    private boolean below(float v) { for (ViewParent p = getParent(); p instanceof View q; p = p.getParent()) if (q.canScrollVertically(-1) || q.canScrollVertically(1)) return true; return false; }
}
