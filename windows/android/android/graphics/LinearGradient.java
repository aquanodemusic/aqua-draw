package android.graphics;

public class LinearGradient extends Shader {
    private final float x0, y0, x1, y1; private final int[] c; private final float[] at; private final TileMode t;
    public LinearGradient(float x0, float y0, float x1, float y1, int[] c, float[] at, TileMode t) { this.x0 = x0; this.y0 = y0; this.x1 = x1; this.y1 = y1; this.c = c.clone(); this.at = places(c.length, at == null ? null : at.clone()); this.t = t; }
    public LinearGradient(float x0, float y0, float x1, float y1, int a, int b, TileMode t) { this(x0, y0, x1, y1, new int[]{a, b}, null, t); }
    @Override protected io.github.humbleui.skija.Shader make(boolean s) { return io.github.humbleui.skija.Shader.makeLinearGradient(x0, y0, x1, y1, c, at, style(t, matrix())); }
}
