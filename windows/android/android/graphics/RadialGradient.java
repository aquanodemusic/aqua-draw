package android.graphics;

public class RadialGradient extends Shader {
    private final float x, y, r; private final int[] c; private final float[] at; private final TileMode t;
    public RadialGradient(float x, float y, float r, int[] c, float[] at, TileMode t) { if (r <= 0) throw new IllegalArgumentException("radius must be > 0"); this.x = x; this.y = y; this.r = r; this.c = c.clone(); this.at = places(c.length, at == null ? null : at.clone()); this.t = t; }
    public RadialGradient(float x, float y, float r, int a, int b, TileMode t) { this(x, y, r, new int[]{a, b}, null, t); }
    @Override protected io.github.humbleui.skija.Shader make(boolean s) { return io.github.humbleui.skija.Shader.makeRadialGradient(x, y, r, c, at, style(t, matrix())); }
}
