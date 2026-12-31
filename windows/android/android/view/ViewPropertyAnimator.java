package android.view;

import android.animation.TimeInterpolator;
import android.os.SystemClock;
public class ViewPropertyAnimator {
    private final View v; private float[] to = new float[5], from = new float[5]; private boolean[] on = new boolean[5]; private long time = 300, since; private Runnable end; private TimeInterpolator curve = t -> (float) (Math.cos((t + 1) * Math.PI) / 2 + .5); private boolean asked, runs; private int turn;
    ViewPropertyAnimator(View v) { this.v = v; }
    private float get(int i) { return switch (i) { case 0 -> v.getAlpha(); case 1 -> v.getTranslationX(); case 2 -> v.getTranslationY(); case 3 -> v.getScaleX(); default -> v.getScaleY(); }; } private void set(int i, float x) { switch (i) { case 0 -> v.setAlpha(x); case 1 -> v.setTranslationX(x); case 2 -> v.setTranslationY(x); case 3 -> v.setScaleX(x); default -> v.setScaleY(x); } }
    private ViewPropertyAnimator go(int i, float x) { to[i] = x; from[i] = get(i); on[i] = true; if (!asked) { asked = true; int t = ++turn; Choreographer.next(() -> { if (t == turn && asked) start(); }); } return this; }
    public ViewPropertyAnimator alpha(float x) { return go(0, x); } public ViewPropertyAnimator translationX(float x) { return go(1, x); } public ViewPropertyAnimator translationY(float x) { return go(2, x); } public ViewPropertyAnimator scaleX(float x) { return go(3, x); } public ViewPropertyAnimator scaleY(float x) { return go(4, x); } public ViewPropertyAnimator setDuration(long ms) { time = ms; return this; } public ViewPropertyAnimator setStartDelay(long ms) { return this; } public ViewPropertyAnimator setInterpolator(TimeInterpolator c) { curve = c; return this; } public ViewPropertyAnimator withEndAction(Runnable r) { end = r; return this; }
    public void cancel() { runs = asked = false; turn++; on = new boolean[5]; end = null; }
    public void start() { asked = false; runs = true; since = SystemClock.uptimeMillis(); int t = ++turn; step(t); }
    private void step(int t) { if (!runs || t != turn) return; float k = time <= 0 ? 1 : Math.min(1, (SystemClock.uptimeMillis() - since) / (float) time), q = curve.getInterpolation(k); for (int i = 0; i < 5; i++) if (on[i]) set(i, from[i] + (to[i] - from[i]) * q); if (k < 1) Choreographer.next(() -> step(t)); else { runs = false; on = new boolean[5]; Runnable e = end; end = null; if (e != null) e.run(); } }
}
