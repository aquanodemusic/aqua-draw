package android.widget;

import android.content.Context;
import android.os.SystemClock;
public class OverScroller {
    private float x0, y0, dx, dy; private long from; private int time; private boolean on, fling; private int x, y, lx, hx, ly, hy; public OverScroller(Context c) {}
    private static double far(float v, double[] t) { float ppi = android.content.res.Resources.ONE.getDisplayMetrics().density * 160; double f = .015, k = 9.80665 * 39.37 * ppi * .84, d = Math.log(.78) / Math.log(.9), l = Math.log(.35 * Math.abs(v) / (f * k)); t[0] = 1000 * Math.exp(l / (d - 1)); return f * k * Math.exp(d / (d - 1) * l); }
    public void fling(int x, int y, int vx, int vy, int lx, int hx, int ly, int hy) { double[] t = new double[1]; float v = (float) Math.hypot(vx, vy); if (v < 1) { on = false; return; } double s = far(v, t); x0 = this.x = x; y0 = this.y = y; dx = (float) (s * vx / v); dy = (float) (s * vy / v); time = (int) t[0]; this.lx = lx; this.hx = hx; this.ly = ly; this.hy = hy; from = SystemClock.uptimeMillis(); on = fling = true; }
    public void startScroll(int x, int y, int dx, int dy, int ms) { x0 = this.x = x; y0 = this.y = y; this.dx = dx; this.dy = dy; time = ms; from = SystemClock.uptimeMillis(); on = true; fling = false; lx = ly = Integer.MIN_VALUE; hx = hy = Integer.MAX_VALUE; }
    public boolean computeScrollOffset() { if (!on) return false; float t = Math.min(1, (SystemClock.uptimeMillis() - from) / (float) Math.max(1, time)); float k = (float) (1 - Math.pow(1 - t, fling ? 2.6 : 3)); x = Math.max(lx, Math.min(hx, Math.round(x0 + dx * k))); y = Math.max(ly, Math.min(hy, Math.round(y0 + dy * k))); if (t >= 1 || fling && (dx != 0 && (x == lx && dx < 0 || x == hx && dx > 0) || dy != 0 && (y == ly && dy < 0 || y == hy && dy > 0))) on = false; return true; }
    public void abortAnimation() { on = false; } public void forceFinished(boolean f) { on = !f; } public boolean isFinished() { return !on; } public int getCurrX() { return x; } public int getCurrY() { return y; }
}
