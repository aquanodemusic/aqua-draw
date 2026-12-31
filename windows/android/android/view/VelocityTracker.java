package android.view;

import java.util.*;
public final class VelocityTracker {
    private final ArrayDeque<float[]> seen = new ArrayDeque<>(); private final ArrayDeque<Long> when = new ArrayDeque<>(); private float vx, vy; public static VelocityTracker obtain() { return new VelocityTracker(); } public void recycle() {} public void clear() { seen.clear(); when.clear(); }
    public void addMovement(MotionEvent e) { for (int h = 0; h < e.getHistorySize(); h++) add(e.getHistoricalX(h), e.getHistoricalY(h), e.getHistoricalEventTime(h)); add(e.getX(), e.getY(), e.getEventTime()); }
    private void add(float x, float y, long t) { seen.addLast(new float[]{x, y}); when.addLast(t); while (when.size() > 2 && t - when.peekFirst() > 100) { seen.removeFirst(); when.removeFirst(); } }
    public void computeCurrentVelocity(int per) { vx = vy = 0; if (when.size() < 2) return; long t = when.peekLast() - when.peekFirst(); if (t <= 0) return; vx = (seen.peekLast()[0] - seen.peekFirst()[0]) * per / t; vy = (seen.peekLast()[1] - seen.peekFirst()[1]) * per / t; } public float getXVelocity() { return vx; } public float getYVelocity() { return vy; }
}
