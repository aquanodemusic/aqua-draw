package android.view.animation;

public class DecelerateInterpolator implements android.animation.TimeInterpolator { private final float f; public DecelerateInterpolator() { this(1); } public DecelerateInterpolator(float f) { this.f = f; } @Override public float getInterpolation(float t) { return f == 1 ? 1 - (1 - t) * (1 - t) : (float) (1 - Math.pow(1 - t, 2 * f)); } }
