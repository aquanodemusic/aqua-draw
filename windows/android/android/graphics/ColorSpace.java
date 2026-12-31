package android.graphics;

public class ColorSpace {
    public enum Named { SRGB }
    private static final ColorSpace ONE = new ColorSpace();
    public static ColorSpace get(Named n) { return ONE; }
}
