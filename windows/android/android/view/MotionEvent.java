package android.view;

import android.graphics.Matrix;
import java.util.*;
public final class MotionEvent {
    public static final int ACTION_DOWN = 0, ACTION_UP = 1, ACTION_MOVE = 2, ACTION_CANCEL = 3, ACTION_OUTSIDE = 4, ACTION_POINTER_DOWN = 5, ACTION_POINTER_UP = 6, ACTION_HOVER_MOVE = 7, ACTION_SCROLL = 8, ACTION_HOVER_ENTER = 9, ACTION_HOVER_EXIT = 10, ACTION_MASK = 255, ACTION_POINTER_INDEX_SHIFT = 8;
    public static final int TOOL_TYPE_UNKNOWN = 0, TOOL_TYPE_FINGER = 1, TOOL_TYPE_STYLUS = 2, TOOL_TYPE_MOUSE = 3, TOOL_TYPE_ERASER = 4, BUTTON_PRIMARY = 1, BUTTON_SECONDARY = 2, BUTTON_TERTIARY = 4, BUTTON_STYLUS_PRIMARY = 32, BUTTON_STYLUS_SECONDARY = 64, AXIS_X = 0, AXIS_Y = 1, AXIS_PRESSURE = 2, AXIS_ORIENTATION = 8, AXIS_VSCROLL = 9, AXIS_HSCROLL = 10, AXIS_TILT = 25;
    /** Where one pointer is, and how it is held. */
    public static final class Point { public float x, y, pressure = 1, tilt, orientation; public Point() {} public Point(float x, float y, float p) { this.x = x; this.y = y; pressure = p; } Point(Point o) { x = o.x; y = o.y; pressure = o.pressure; tilt = o.tilt; orientation = o.orientation; } }
    private int action, buttons, meta; private long down; private int[] ids, tools; private Point[] raw; private float wheel, side;
    // the newest sample comes last; all before it are history
    private final List<Point[]> samples = new ArrayList<>(); private final List<Long> times = new ArrayList<>();
    public static MotionEvent of(int action, long down, long time, int[] ids, int[] tools, Point[] at, int buttons, int meta) { MotionEvent e = new MotionEvent(); e.action = action; e.down = down; e.ids = ids; e.tools = tools; e.buttons = buttons; e.meta = meta; e.samples.add(at); e.times.add(time); e.raw = copy(at); return e; }
    public static MotionEvent scroll(float x, float y, float v, float h, int meta) { long t = android.os.SystemClock.uptimeMillis(); MotionEvent e = of(ACTION_SCROLL, t, t, new int[]{0}, new int[]{TOOL_TYPE_MOUSE}, new Point[]{new Point(x, y, 0)}, 0, meta); e.wheel = v; e.side = h; return e; }
    private static Point[] copy(Point[] p) { Point[] q = new Point[p.length]; for (int i = 0; i < p.length; i++) q[i] = new Point(p[i]); return q; }
    /** Puts what came before in front of it, so that nothing the pen did is lost. */
    public void before(Point[] at, long time) { int n = samples.size() - 1; samples.add(n, at); times.add(n, time); }
    public MotionEvent copy() { MotionEvent e = new MotionEvent(); e.action = action; e.buttons = buttons; e.meta = meta; e.down = down; e.ids = ids; e.tools = tools; e.raw = raw; e.wheel = wheel; e.side = side; for (Point[] s : samples) e.samples.add(copy(s)); e.times.addAll(times); return e; }
    public static MotionEvent obtain(MotionEvent e) { return e.copy(); }
    public MotionEvent as(int a) { MotionEvent e = copy(); e.action = a; return e; }
    void move(float dx, float dy) { for (Point[] s : samples) for (Point p : s) { p.x += dx; p.y += dy; } }
    void through(Matrix m) { float[] f = new float[2]; for (Point[] s : samples) for (Point p : s) { f[0] = p.x; f[1] = p.y; m.mapPoints(f); p.x = f[0]; p.y = f[1]; } }
    private Point p(int i) { return samples.get(samples.size() - 1)[i]; } private Point p(int i, int h) { return samples.get(h)[i]; }
    public int getAction() { return action; } public void setAction(int a) { action = a; } public int getActionMasked() { return action & 255; } public int getActionIndex() { return action >> 8 & 255; } public int getButtonState() { return buttons; } public int getMetaState() { return meta; } public long getDownTime() { return down; } public long getEventTime() { return times.get(times.size() - 1); }
    public int getPointerCount() { return ids.length; } public int getPointerId(int i) { return ids[i]; } public int findPointerIndex(int id) { for (int i = 0; i < ids.length; i++) if (ids[i] == id) return i; return -1; } public int getToolType(int i) { return tools[i]; } public int getSource() { return 0; }
    public float getX() { return p(0).x; } public float getY() { return p(0).y; } public float getX(int i) { return p(i).x; } public float getY(int i) { return p(i).y; } public float getPressure() { return p(0).pressure; } public float getPressure(int i) { return p(i).pressure; } public float getRawX() { return raw[0].x; } public float getRawY() { return raw[0].y; }
    public float getAxisValue(int a) { return getAxisValue(a, 0); } public float getAxisValue(int a, int i) { return a == AXIS_VSCROLL ? wheel : a == AXIS_HSCROLL ? side : axis(p(i), a); } private static float axis(Point p, int a) { return a == AXIS_X ? p.x : a == AXIS_Y ? p.y : a == AXIS_PRESSURE ? p.pressure : a == AXIS_TILT ? p.tilt : a == AXIS_ORIENTATION ? p.orientation : 0; }
    public int getHistorySize() { return samples.size() - 1; } public float getHistoricalX(int h) { return p(0, h).x; } public float getHistoricalY(int h) { return p(0, h).y; } public float getHistoricalX(int i, int h) { return p(i, h).x; } public float getHistoricalY(int i, int h) { return p(i, h).y; } public float getHistoricalPressure(int h) { return p(0, h).pressure; } public float getHistoricalPressure(int i, int h) { return p(i, h).pressure; } public float getHistoricalAxisValue(int a, int i, int h) { return axis(p(i, h), a); } public long getHistoricalEventTime(int h) { return times.get(h); } public void recycle() {}
}
