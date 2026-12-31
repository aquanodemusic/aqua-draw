package android.animation;

import android.view.Choreographer;
import java.util.*;
public class ValueAnimator {
    public interface AnimatorUpdateListener { void onAnimationUpdate(ValueAnimator a); }
    private final float[] v; private long time = 300, from; private TimeInterpolator curve = t -> (float) (Math.cos((t + 1) * Math.PI) / 2 + .5); private float now; private final List<AnimatorUpdateListener> heard = new ArrayList<>(); private boolean on;
    private ValueAnimator(float[] v) { this.v = v; now = v[0]; }
    public static ValueAnimator ofFloat(float... v) { return new ValueAnimator(v.length == 1 ? new float[]{0, v[0]} : v); }
    public ValueAnimator setDuration(long ms) { time = ms; return this; }
    public void setInterpolator(TimeInterpolator c) { curve = c; }
    public void addUpdateListener(AnimatorUpdateListener l) { heard.add(l); }
    public Object getAnimatedValue() { return now; }
    public boolean isRunning() { return on; }
    public void start() { from = android.os.SystemClock.uptimeMillis(); on = true; step(); }
    public void cancel() { on = false; }
    private void step() {
        if (!on) return; float t = time <= 0 ? 1 : Math.min(1, (android.os.SystemClock.uptimeMillis() - from) / (float) time), k = curve.getInterpolation(t) * (v.length - 1); int i = Math.max(0, Math.min(v.length - 2, (int) k)); now = v[i] + (v[i + 1] - v[i]) * (k - i);
        for (AnimatorUpdateListener l : heard) l.onAnimationUpdate(this); if (t < 1) Choreographer.next(this::step); else on = false;
    }
    public long getDuration() { return time; }
    public TimeInterpolator getInterpolator() { return curve; }
}
