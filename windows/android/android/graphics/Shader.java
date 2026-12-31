package android.graphics;

import io.github.humbleui.skija.*;
public class Shader {
    public enum TileMode {
        CLAMP(FilterTileMode.CLAMP), REPEAT(FilterTileMode.REPEAT), MIRROR(FilterTileMode.MIRROR), DECAL(FilterTileMode.DECAL);
        final FilterTileMode sk;
        TileMode(FilterTileMode t) { sk = t; }
    }
    private Matrix local; protected io.github.humbleui.skija.Shader made; int version;
    public void setLocalMatrix(Matrix m) { local = m == null ? null : new Matrix(m); made = null; version++; }
    public boolean getLocalMatrix(Matrix m) { if (local == null) { m.reset(); return false; } m.set(local); return !local.isIdentity(); }
    protected Matrix33 matrix() { return local == null ? null : local.sk(); }
    protected io.github.humbleui.skija.Shader make(boolean smooth) { return null; }
    /** Whether it has to be made anew because what it shows has changed. */
    protected boolean old(boolean smooth) { return false; }
    io.github.humbleui.skija.Shader sk(boolean smooth) { if (made == null || old(smooth)) made = make(smooth); return made; }
    static GradientStyle style(TileMode t, Matrix33 m) { return new GradientStyle(t.sk, true, m); }
    /** Colors want places; without them, they lie evenly. */
    static float[] places(int n, float[] at) { if (at != null) return at; float[] p = new float[n]; for (int i = 0; i < n; i++) p[i] = i / (float) (n - 1); return p; }
}
