package android.graphics;

public class ColorMatrixColorFilter extends ColorFilter {
    public ColorMatrixColorFilter(float[] a) { float[] m = a.clone(); for (int i = 4; i < 20; i += 5) m[i] /= 255f; sk = io.github.humbleui.skija.ColorFilter.makeMatrix(new io.github.humbleui.skija.ColorMatrix(m)); }
}
