package android.graphics;

public class SweepGradient extends Shader {
    private final float x, y; private final int[] c; private final float[] at;
    public SweepGradient(float x, float y, int[] c, float[] at) { this.x = x; this.y = y; this.c = c.clone(); this.at = places(c.length, at == null ? null : at.clone()); }
    @Override protected io.github.humbleui.skija.Shader make(boolean s) { return io.github.humbleui.skija.Shader.makeSweepGradient(x, y, c, at, style(TileMode.CLAMP, matrix())); }
}
