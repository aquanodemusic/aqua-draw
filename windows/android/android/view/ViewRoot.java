package android.view;

import android.graphics.*;
import android.os.*;
/** Between the window and what is in it: measures, draws, and hands on what the mouse, the pen, fingers and keys do. */
public final class ViewRoot implements ViewParent {
    public static ViewRoot now; private static volatile boolean dirty = true; private static Runnable wakes = () -> {}; private View content; private boolean lay = true; private int w = 1, h = 1; private View focus, over; boolean keys; private MotionEvent seen; private final Handler main = new Handler(Looper.getMainLooper());
    public ViewRoot(Runnable wake) { now = this; wakes = wake; }
    public void redrawAll() { redraw(); }
    static void redraw() { dirty = true; if (Looper.myLooper() == null) wakes.run(); }
    public View getContent() { return content; } public int width() { return w; } public int height() { return h; }
    public void setContent(View v) { if (content != null) { content.detach(); content.parent = null; } content = v; v.parent = this; lay = true; dirty = true; }
    public void resize(int w, int h) { this.w = Math.max(1, w); this.h = Math.max(1, h); var m = android.content.res.Resources.ONE.getDisplayMetrics(); m.widthPixels = this.w; m.heightPixels = this.h; lay = true; dirty = true; }
    @Override public ViewParent getParent() { return null; } @Override public void requestDisallowInterceptTouchEvent(boolean on) {} @Override public void requestLayout() { lay = true; redraw(); } @Override public void bringChildToFront(View v) {}
    void insets() { if (content != null) content.insets(new WindowInsets()); }
    public boolean wantsFrame() { return dirty || lay || Choreographer.waits(); }
    /** Everything up to drawing. */
    public void prepare() { Choreographer.run(); if (content == null) return; boolean first = !content.isAttachedToWindow(); if (first) { content.attach(); insets(); } for (int i = 0; i < 4 && lay; i++) { lay = false; content.measure(View.MeasureSpec.makeMeasureSpec(w, View.MeasureSpec.EXACTLY), View.MeasureSpec.makeMeasureSpec(h, View.MeasureSpec.EXACTLY)); content.layout(0, 0, w, h); } }
    public void draw(Canvas c) { dirty = false; c.drawColor(0xFFFFFFFF); if (content != null) content.drawIn(c, true); tip(c); }

    View focused() { return focus; } public View getFocus() { return focus; } void focus(View v) { if (v == focus) return; View o = focus; focus = v; if (o != null) o.focusIs(false); if (v != null) v.focusIs(true); }

    // -- the pointer
    public void touch(MotionEvent e) { keys = false; if (e.getActionMasked() == MotionEvent.ACTION_DOWN) { away(); if (over != null) leave(); } if (content != null) content.dispatchTouchEvent(e); if (e.getActionMasked() == MotionEvent.ACTION_UP && e.getToolType(0) != MotionEvent.TOOL_TYPE_FINGER) { seen = e; hover(e.as(MotionEvent.ACTION_HOVER_MOVE)); } }
    private MotionEvent local(View v, MotionEvent e, int action) { MotionEvent q = e.as(action); java.util.ArrayDeque<View> up = new java.util.ArrayDeque<>(); for (View x = v; x != null; x = x.parent instanceof View p ? p : null) up.push(x); float sx = 0, sy = 0; for (View x : up) { q.move(sx - x.left, sy - x.top); if (x.moved()) { Matrix i = new Matrix(); if (x.matrix().invert(i)) q.through(i); } sx = x.mScrollX; sy = x.mScrollY; } return q; }
    private void leave() { if (over != null && seen != null) over.onHoverEvent(local(over, seen, MotionEvent.ACTION_HOVER_EXIT)); over = null; }
    /** Moves above the window without touching it; null: it has left. */
    public void hover(MotionEvent e) {
        if (content == null) return; if (e == null) { leave(); away(); seen = null; return; } boolean moved = seen == null || Math.hypot(seen.getX() - e.getX(), seen.getY() - e.getY()) > 2; seen = e; View v = content.hovered(e.as(MotionEvent.ACTION_HOVER_MOVE)); if (v != over) { View o = over; over = null; if (o != null && o.isAttachedToWindow()) o.onHoverEvent(local(o, e, MotionEvent.ACTION_HOVER_EXIT)); over = v; if (v != null) v.onHoverEvent(local(v, e, MotionEvent.ACTION_HOVER_ENTER)); away(); }
        if (moved && note == null) { main.removeCallbacks(shows); if (over != null && over.getTooltipText() != null && e.getToolType(0) == MotionEvent.TOOL_TYPE_MOUSE) main.postDelayed(shows, 550); }
    }
    public void wheel(float x, float y, float v, float s, int meta) { away(); if (content != null) content.dispatchGenericMotionEvent(MotionEvent.scroll(x, y, v, s, meta)); }
    /** What the pointer should look like, one of [PointerIcon]'s types. */
    public int pointer() { for (View v = over; v != null; v = v.parent instanceof View p ? p : null) if (v.getPointerIcon() != null) return v.getPointerIcon().type; return PointerIcon.TYPE_ARROW; }

    // -- a word about what a button does
    private String note; private final Rect at = new Rect(); private final Runnable shows = () -> { if (over == null || over.getTooltipText() == null || !over.isShown()) return; note = over.getTooltipText().toString(); int[] p = new int[2]; over.getLocationInWindow(p); at.set(p[0], p[1], p[0] + over.getWidth(), p[1] + over.getHeight()); redraw(); };
    private void away() { main.removeCallbacks(shows); if (note != null) { note = null; redraw(); } }
    private void tip(Canvas c) {
        if (note == null) return; Paint p = new Paint(Paint.ANTI_ALIAS_FLAG); p.setTextSize(View.dp(12.5f)); float tw = p.measureText(note), b = View.dp(8), bh = View.dp(26), bw = tw + 2 * b; float x = Math.max(View.dp(4), Math.min(w - bw - View.dp(4), at.exactCenterX() - bw / 2)), y = at.top - bh - View.dp(6); if (y < View.dp(4)) y = at.bottom + View.dp(6);
        p.setColor(0xF0123A57); c.drawRoundRect(x, y, x + bw, y + bh, View.dp(8), View.dp(8), p); p.setColor(0xFFFFFFFF); c.drawText(note, x + b, y + View.dp(17.5f), p);
    }

    // -- keys
    public boolean key(int code, int meta) { keys = true; KeyEvent e = new KeyEvent(KeyEvent.ACTION_DOWN, code, meta); away(); for (View v = focus; v != null; v = v.parent instanceof View p ? p : null) if (v.onKeyDown(code, e)) return true; return false; } public boolean typed(String s) { return focus != null && focus.onTyped(s); }
}
